#!/usr/bin/env python3
"""Import numbered WAVs into empty pads on a Bitwig Drum Machine via MCP."""

import argparse
import json
from pathlib import Path
import re
import sys
import time
import wave

from avenger import BitwigMcp


def read_kit(directory, start_note):
    assignments = {}
    for path in sorted(directory.iterdir()):
        if path.suffix.lower() != ".wav":
            continue
        match = re.fullmatch(r"(\d+)\s+(.+)", path.stem)
        if not match:
            raise ValueError(f"Expected a numbered WAV (for example '01 BD.wav'): {path.name}")
        order, name = int(match[1]), match[2].strip()
        note = start_note + order - 1
        if order < 1 or not name or not 0 <= note <= 127 or note in assignments:
            raise ValueError(f"Invalid or duplicate pad assignment: {path.name}")
        with wave.open(str(path), "rb") as wav:
            if wav.getnframes() == 0:
                raise ValueError(f"Empty WAV: {path.name}")
        assignments[note] = {"note": note, "name": name, "sample_path": str(path.resolve())}
    if not assignments:
        raise ValueError("No numbered WAV files found")
    return [assignments[note] for note in sorted(assignments)]


def import_kit(mcp, project, track, device, assignments, preview=False):
    target = {"track_index": track, "device_index": device}

    def ensure_project():
        if mcp.call("project_snapshot")["project_name"] != project:
            raise RuntimeError("The active project does not match the requested project")

    def pad_call(action, **kwargs):
        return mcp.call("drum_machine", action=action, **target, **kwargs)

    def wait_for_pad(note, predicate):
        for _ in range(12):
            pads = pad_call("list", note=note)["pads"]
            if len(pads) == 1 and predicate(pads[0]):
                return pads[0]
            time.sleep(0.15)
        raise RuntimeError(f"Bitwig did not confirm the change to MIDI {note}")

    ensure_project()
    occupied = {p["note"] for p in pad_call("list")["pads"] if p["occupied"]}
    conflicts = sorted(occupied.intersection(p["note"] for p in assignments))
    if preview:
        return {"assignments": assignments, "occupied_notes": conflicts}
    if conflicts:
        raise RuntimeError(f"Destination pads are occupied: {conflicts}")
    confirmed = []
    for item in assignments:
        note, name = item["note"], item["name"]
        try:
            ensure_project()
            pad_call("load_sample", project_name=project, note=note, sample_path=item["sample_path"])
            wait_for_pad(note, lambda p: p["occupied"] and p.get("device_count", 0) > 0)
            pad_call("set_pad", project_name=project, note=note, control="name", value=name)
            pad = wait_for_pad(note, lambda p: p["occupied"] and p["name"] == name)
            confirmed.append({**item, "first_device": pad.get("first_device")})
        except (OSError, ValueError, KeyError, RuntimeError) as exc:
            done = [p["note"] for p in confirmed]
            raise RuntimeError(f"Stopped at MIDI {note}. Confirmed pads: {done}. {exc}") from exc
    return {"project": project, **target, "registered": confirmed}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--project", required=True)
    parser.add_argument("--track", type=int, required=True)
    parser.add_argument("--device", type=int, required=True)
    parser.add_argument("--start-note", type=int, required=True)
    parser.add_argument("--preview", action="store_true")
    args = parser.parse_args()
    if min(args.track, args.device, args.start_note) < 0 or args.start_note > 127:
        parser.error("Track and device must be nonnegative and start note must be 0–127")
    try:
        kit = read_kit(args.directory, args.start_note)
        print(json.dumps(import_kit(BitwigMcp(), args.project, args.track, args.device, kit, args.preview),
                         indent=2, ensure_ascii=False))
    except (OSError, ValueError, KeyError, RuntimeError, wave.Error, EOFError) as error:
        sys.exit(str(error))


if __name__ == "__main__":
    main()
