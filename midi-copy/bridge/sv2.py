"""Transfer one monophonic Bitwig arranger clip to a running SV2 receiver."""
import argparse
import fcntl
import json
import math
from pathlib import Path
import re
import runpy
import secrets
import time

BASE = Path(__file__).resolve().parents[1]
ROOT = Path.home() / ".bitwig-mcp" / "sv2"
SCRIPTS = Path.home() / "Library/Application Support/Dreamtonics/Synthesizer V Studio 2/scripts"


def install():
    ROOT.mkdir(mode=0o700, parents=True, exist_ok=True)
    if ROOT.is_symlink() or ROOT.stat().st_mode & 0o077:
        raise ValueError("Expected private mailbox directory")
    template = (BASE / "synthv/BitwigReceiver.lua").read_text()
    source = template.replace('"__MAILBOX__"', json.dumps(str(ROOT) + "/", ensure_ascii=False))
    targets = {SCRIPTS / "BitwigReceiver.lua": "manual", SCRIPTS / "BitwigReceiverPanel.lua": "panel"}
    for path in targets:
        if path.exists() and not path.read_text().startswith("-- Installed with the private mailbox"):
            raise ValueError(f"Existing unrelated receiver script: {path.name}")
    for path, mode in targets.items():
        temp = path.with_suffix(".tmp-" + secrets.token_hex(6))
        temp.write_text(source.replace('"__MODE__"', json.dumps(mode)))
        temp.replace(path)
        print(path)


def request(session, action, body="", timeout=4):
    if not re.fullmatch("[a-fA-F0-9]{32}", session) or not (ROOT / (session + ".ready")).is_file():
        raise ValueError("Unknown session")
    path = ROOT / session
    with path.with_suffix(".lock").open("a") as lock:
        fcntl.lockf(lock, fcntl.LOCK_EX)
        key = secrets.token_hex(12)
        data = f"{key} {action} {int(time.time() + timeout - 1)}\n{body}"
        if len(data.encode()) > 131072:
            raise ValueError("Clip too large")
        pending, reply = path.with_suffix(".request"), path.with_suffix(".reply")
        temp = path.with_suffix(".tmp")
        temp.write_text(data)
        temp.replace(pending)
        try:
            deadline = time.monotonic() + timeout
            while time.monotonic() < deadline:
                if reply.exists():
                    response = reply.read_text()
                    if response.startswith(key + " ") and response.endswith("\n"):
                        _, status, message = response.rstrip().split(" ", 2)
                        if status != "OK":
                            raise ValueError(message)
                        if action == "stop":
                            path.with_suffix(".ready").unlink(missing_ok=True)
                        return message
                time.sleep(.05)
            raise TimeoutError("No reply. Verify receiver state before retrying.")
        finally:
            pending.unlink(missing_ok=True)


def clip_body(clip, attrs, beat=None):
    start = clip["start_beat"]
    if (attrs["loop_enabled"] or attrs["play_start_offset_beats"] != 0
            or any(attrs[k] != clip[k] for k in ("start_beat", "end_beat", "name"))):
        raise ValueError("Loop, offset or clip mismatch")
    notes = clip["notes"]
    if not 1 <= len(notes) <= 2000 or len(notes) != clip["content_note_count"]:
        raise ValueError("Incomplete clip")
    beat = start if beat is None else beat
    name = clip["name"] or "Bitwig MIDI"
    if not math.isfinite(beat) or beat < 0 or "\n" in name or "\r" in name:
        raise ValueError("Invalid position or name")
    lines = [str(beat), name]
    end = 0
    for note in sorted(notes, key=lambda n: n["content_beat"]):
        pos, length, pitch = note["content_beat"], note["duration_beats"], note["midi_note"]
        if not (0 <= pos and end <= pos + 1e-12 and length > 0
                and pos + length <= clip["end_beat"] - start + 1e-12
                and isinstance(pitch, int) and 0 <= pitch <= 127):
            raise ValueError("Polyphonic or out-of-range note")
        lines.append(f"{pitch} {pos:.9f} {length:.9f}")
        end = pos + length
    return "\n".join(lines)+"\n"


def read_mcp(args):
    api = runpy.run_path(str(BASE.parent / "bitwig-mcp/tools/bitwig-mcp.py"))
    client = api["BitwigMcp"](61169, 15)

    def call(name, **arguments):
        result = client.request("tools/call", {"name": name, "arguments": arguments})
        payload = json.loads(result["content"][0]["text"])
        if payload.get("status") != "success":
            raise ValueError(payload.get("error", "MCP error"))
        return payload["data"]

    try:
        client.connect()
        snapshot = call("project_snapshot")
        result = call("arrangement_get_note_clips", detail="notes", track_index=args.track,
                      clip_index=args.clip, max_notes=2000)
        track = result["tracks"][0]
        clip = track["clips"][0]
        if result["truncated"] or track["index"] != args.track or clip["index"] != args.clip:
            raise ValueError("Wrong clip or truncated notes")
        attrs = call("clip_attributes", track_index=args.track, clip_start_beat=clip["start_beat"])
        current = call("project_snapshot")
        if (snapshot["project_name"] != current["project_name"] or not current["audio_engine_active"]
                or current["transport"]["playing"] or current["transport"]["recording"]):
            raise ValueError("Project changed, inactive or playing")
        print(track["name"], clip["name"], clip["content_note_count"], "notes")
        return clip_body(clip, attrs, args.beat)
    except api["McpError"] as error:
        raise ValueError(str(error)) from error
    finally:
        client.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    sub.add_parser("install")
    sub.add_parser("list")
    for action in ("ping", "stop", "probe", "send"):
        item = sub.add_parser(action)
        item.add_argument("session")
        if action in ("probe", "send"):
            item.add_argument("--track", type=int, required=True)
            item.add_argument("--clip", type=int, required=True)
            item.add_argument("--beat", type=float)
    args = parser.parse_args()
    if args.action == "install":
        install()
    elif args.action == "list":
        for ready in ROOT.glob("*.ready"):
            if ready.read_text().strip() == "inactive":
                continue
            try:
                print(ready.stem, request(ready.stem, "ping", timeout=2))
            except TimeoutError:
                continue
            except ValueError as error:
                print(ready.stem, "unavailable", error)
    else:
        body = read_mcp(args) if args.action in ("probe", "send") else ""
        print(request(args.session, args.action, body))


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, IndexError) as error:
        raise SystemExit(str(error))
