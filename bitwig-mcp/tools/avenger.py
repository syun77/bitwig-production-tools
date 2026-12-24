#!/usr/bin/env python3
"""Control Avenger sections through the local Bitwig MCP server."""

import argparse
from contextlib import ExitStack
import json
import math
import os
import re
import sys
import struct
import tempfile
import urllib.request
import wave
from pathlib import Path


class BitwigMcp:
    def __init__(self):
        self.headers = {
            "Content-Type": "application/json",
            "Accept": "application/json, text/event-stream",
        }
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        self.rpc("initialize", {
            "protocolVersion": "2025-03-26", "capabilities": {},
            "clientInfo": {"name": "avenger-parts", "version": "1"},
        })
        self.rpc("notifications/initialized", notification=True)

    def rpc(self, method, params=None, notification=False):
        request = {"jsonrpc": "2.0", "method": method}
        if params is not None:
            request["params"] = params
        if not notification:
            request["id"] = 1
        url = "http://localhost:61169/mcp"
        timeout = 120 if method == "tools/call" and params["name"] == "arrangement_export_audio" else 10
        with self.opener.open(urllib.request.Request(
            url, json.dumps(request).encode(), self.headers
        ), timeout=timeout) as response:
            if session := response.headers.get("Mcp-Session-Id"):
                self.headers["Mcp-Session-Id"] = session
            if notification:
                return
            for line in response:
                if line.startswith(b"data:"):
                    line = line[5:].strip()
                if line.startswith(b"{"):
                    reply = json.loads(line)
                    if "error" in reply:
                        raise RuntimeError(reply["error"])
                    if "result" in reply:
                        return reply["result"]
        raise RuntimeError(f"No MCP response for {method}")

    def call(self, name, **arguments):
        result = self.rpc("tools/call", {"name": name, "arguments": arguments})
        payload = json.loads(result["content"][0]["text"])
        if result.get("isError") or payload.get("status") != "success":
            raise RuntimeError(payload.get("error", payload))
        return payload["data"]


def close(left, right):
    return math.isclose(left, right, abs_tol=1e-6)


def run(args):
    mcp = BitwigMcp()
    address = {"track_index": args.track, "device_index": args.device}
    target = {"project_name": args.project, **address}
    snapshot = mcp.call("project_snapshot")
    if snapshot["project_name"] != args.project:
        raise RuntimeError("Active project does not match --project")

    parameters = mcp.call("plugin_parameters", **address)["parameters"]
    names = {"OSC Volume", "DRM Volume", "DrumSQ Enabled"}
    by_name = {}
    for p in parameters:
        name = p["name"]
        if name in names or re.fullmatch(r"ARP[1-8] Enabled", name):
            if name in by_name:
                raise RuntimeError(f"Ambiguous parameter: {name}")
            by_name[name] = p
    if not names <= by_name.keys() or "ARP1 Enabled" not in by_name:
        raise RuntimeError("Expected Avenger parameters are missing")

    current = {name: p["value"] for name, p in by_name.items()}
    if args.action == "render-hit":
        return render_hit(mcp, args, address, snapshot, by_name)
    if args.action == "status":
        return {**target, "values": current}

    if args.action == "restore":
        saved = json.loads(args.record.read_text())
        if saved["target"] != target:
            raise RuntimeError("Restore record belongs to a different target")
        for name, change in saved["changes"].items():
            if by_name[name]["parameter"] != change["path"] or not any(
                close(current[name], change[key]) for key in ("before", "after")
            ):
                raise RuntimeError(f"Parameter changed outside this command: {name}")
        desired = {name: v["before"] for name, v in saved["changes"].items()}
    elif args.action in ("mute", "solo"):
        selected = {"osc": "OSC Volume", "drum": "DRM Volume"}[args.part]
        other = "DRM Volume" if args.part == "osc" else "OSC Volume"
        if args.action == "solo" and close(current[selected], 0):
            raise RuntimeError(f"{selected} is zero. Restore its prior mute before soloing.")
        desired = {selected if args.action == "mute" else other: 0}
    else:
        name = "DrumSQ Enabled" if args.part == "drumsq" else f"{args.part.upper()} Enabled"
        desired = {name: int(args.action == "enable")}

    changes = {
        name: {"path": by_name[name]["parameter"], "before": current[name], "after": value}
        for name, value in desired.items() if not close(current[name], value)
    }
    if args.action != "restore" and changes:
        with args.record.open("x") as file:
            json.dump({"target": target, "changes": changes}, file, indent=2)
            file.write("\n")
    for name, change in changes.items():
        path = change["path"]
        mcp.call("plugin_parameters", **address, parameter=path, value=change["after"])
        value = mcp.call("plugin_parameters", **address, parameter=path)["parameters"][0]["value"]
        if not close(value, change["after"]):
            raise RuntimeError(f"Readback mismatch for {name}: {value}")
    return {**target, "changes": changes, "record": str(args.record) if changes else None}


def write_hit_midi(path, note, velocity, channel):
    # 480 PPQ: place the hit at 0.25 beat and hold it for one beat.
    status = channel - 1
    track = bytes([120, 0x90 | status, note, velocity,
                   0x83, 0x60, 0x80 | status, note, 0, 0, 0xFF, 0x2F, 0])
    header = b"MThd" + struct.pack(">IHHH", 6, 0, 1, 480)
    path.write_bytes(header + b"MTrk" + struct.pack(">I", len(track)) + track)


def measure_hit(path):
    with wave.open(str(path), "rb") as wav:
        if wav.getsampwidth() != 3 or not wav.getnframes():
            raise RuntimeError("Expected a nonempty 24-bit PCM render")
        peak = 0
        while block := wav.readframes(8192):
            peak = max(peak, max(abs(int.from_bytes(block[i:i+3], "little", signed=True))
                                 for i in range(0, len(block), 3)))
        if peak < 266:  # approximately -90 dBFS
            raise RuntimeError("No audible drum hit in the render (peak below -90 dBFS)")
        if peak >= 8388607:
            raise RuntimeError("Drum render reached full scale")
        return {"peak_dbfs": round(20 * math.log10(peak / 8388608), 2),
                "duration_seconds": wav.getnframes() / wav.getframerate()}


def render_hit(mcp, args, address, snapshot, parameters):
    if not snapshot["audio_engine_active"] or snapshot["transport"]["playing"]:
        raise RuntimeError("The audio engine must be active and transport stopped")
    output = args.output.resolve()
    if output.suffix.lower() != ".wav" or output.exists():
        raise RuntimeError("Choose a new .wav output path")
    tracks = [t for t in mcp.call("list_tracks") if t["type"] not in ("effect", "master")]
    if len(tracks) != 1 or tracks[0]["type"] != "instrument":
        raise RuntimeError("Use a render project containing one instrument track")
    track = address["track_index"]
    if tracks[0]["index"] != track:
        raise RuntimeError("The selected track is not the single instrument track")
    devices = mcp.call("device_chain_list", track_index=track)["devices"]
    device = mcp.call("get_device_details", device_target="device", **address)
    if (len(devices) != 1 or devices[0]["device_index"] != address["device_index"]
            or "avenger" not in device["name"].lower()):
        raise RuntimeError("Use a track with Avenger as its only device")

    start, end = args.start_beat, args.start_beat + args.length_beats
    controls = {"OSC Volume": 0, "DrumSQ Enabled": 0}
    drum = parameters["DRM Volume"]
    volume = drum["value"]
    for name in (*controls, "DRM Volume"):
        parameter = parameters[name]["parameter"]
        lane = mcp.call("arrangement_track_automation", **address, action="list",
                        parameter=parameter)["points"]
        if not lane:
            continue
        before = [p for p in lane if p["beat"] <= start]
        inside = [p for p in lane if start < p["beat"] < end]
        after = [p for p in lane if p["beat"] >= end]
        if (not before or inside or (after and before[-1]["shape"] != "hold"
                                    and not close(before[-1]["value"], after[0]["value"]))):
            raise RuntimeError(f"Choose a range with constant automation for {name}")
        value = before[-1]["value"]
        if name == "DRM Volume":
            volume = value
        elif not close(value, controls.pop(name)):
            raise RuntimeError(f"Automation must set {name} to 0 in the render range")
    if close(volume, 0):
        raise RuntimeError("DRM Volume is zero in the render range")

    def ensure_project():
        if mcp.call("project_snapshot")["project_name"] != args.project:
            raise RuntimeError("The active project changed during rendering")

    def set_parameter(path, value):
        ensure_project()
        mcp.call("plugin_parameters", **address, parameter=path, value=value)
        actual = mcp.call("plugin_parameters", **address, parameter=path)["parameters"][0]["value"]
        if not close(actual, value):
            raise RuntimeError(f"Readback mismatch for {path}: {actual}")

    placed_start = start

    def remove_hit(name):
        ensure_project()
        summary = mcp.call("arrangement_get_note_clips", track_index=track)
        for target in summary["tracks"]:
            for clip in target["clips"]:
                if clip["name"] == name and close(clip["start_beat"], start):
                    mcp.call("arrangement_manage_clip", action="delete", track_index=track,
                             clip_start_beat=placed_start)
                    return

    with tempfile.TemporaryDirectory(prefix="avenger-hit-", dir=output.parent) as directory:
        temp = Path(directory)
        midi = temp / (temp.name + ".mid")
        wav = temp / "render.wav"
        write_hit_midi(midi, args.note, args.velocity, args.channel)
        with ExitStack() as undo:
            for name, value in controls.items():
                parameter = parameters[name]
                if not close(parameter["value"], value):
                    undo.callback(set_parameter, parameter["parameter"], parameter["value"])
                    set_parameter(parameter["parameter"], value)
            undo.callback(remove_hit, midi.stem)
            ensure_project()
            clip = mcp.call("arrangement_import_midi_notes", midi_path=str(midi),
                            track_index=track, start_beat=start,
                            clip_length_beats=args.length_beats)
            placed_start = clip["start_beat"]
            if clip["note_count"] != 1 or not close(clip["start_beat"], start):
                raise RuntimeError("Unexpected result when placing the drum note")
            mcp.call("arrangement_export_audio", project_name=args.project, mode="master",
                     start_beat=start, end_beat=end, output_path=str(wav))
            metrics = measure_hit(wav)
        os.link(wav, output)
    return {"wav": str(output), "midi_note": args.note, "velocity": args.velocity,
            "channel": args.channel, "hit_beat": start + 0.25, **metrics}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", required=True)
    parser.add_argument("--track", type=int, required=True, help="zero-based arranger track")
    parser.add_argument("--device", type=int, required=True, help="zero-based main-chain device")
    commands = parser.add_subparsers(dest="action", required=True)
    commands.add_parser("status")
    for action in ("solo", "mute", "enable", "disable", "restore"):
        command = commands.add_parser(action)
        if action in ("solo", "mute"):
            command.add_argument("part", choices=("osc", "drum"))
        if action in ("enable", "disable"):
            command.add_argument("part", choices=("drumsq", *(f"arp{i}" for i in range(1, 9))))
        command.add_argument("record", type=Path, help="path to the JSON restore record")
    render = commands.add_parser("render-hit")
    render.add_argument("output", type=Path)
    render.add_argument("--note", required=True, type=int, choices=range(128), metavar="0-127")
    render.add_argument("--velocity", type=int, default=110, choices=range(1, 128), metavar="1-127")
    render.add_argument("--channel", type=int, default=1, choices=range(1, 17), metavar="1-16")
    render.add_argument("--start-beat", required=True, type=float)
    render.add_argument("--length-beats", type=float, default=4)
    args = parser.parse_args()
    if args.action == "render-hit" and (not math.isfinite(args.start_beat) or args.start_beat < 0
                                        or not 1.25 <= args.length_beats <= 64):
        parser.error("render-hit requires a finite nonnegative start and 1.25–64 beats of length")
    if min(args.track, args.device) < 0:
        parser.error("track and device indices must be non-negative")
    try:
        print(json.dumps(run(args), indent=2, ensure_ascii=False))
    except (OSError, ValueError, KeyError, RuntimeError, wave.Error, EOFError) as error:
        sys.exit(str(error))


if __name__ == "__main__":
    main()
