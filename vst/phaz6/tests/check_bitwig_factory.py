"""Check factory search and optional selection on a disposable Bitwig track."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import time

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("project")
parser.add_argument("track", type=int)
parser.add_argument("--device", type=int, default=0)
parser.add_argument("--select-and-play", action="store_true")
parser.add_argument("--bells", action="store_true", help="Repeat the five-bell restore regression with audio")
args = parser.parse_args()
cli = Path(__file__).resolve().parents[3] / "bitwig-mcp/tools/bitwig-mcp.py"
address = dict(project_name=args.project, track_index=args.track, device_index=args.device)


def call(tool, **params):
    result = subprocess.run([sys.executable, str(cli), "--timeout", "15", "call", tool, json.dumps(params)],
                            capture_output=True, text=True)
    if not result.stdout:
        raise RuntimeError(result.stderr)
    response = json.loads(result.stdout)
    text = response["content"][0]["text"]
    if response.get("isError"):
        raise RuntimeError(text)
    return json.loads(text)["data"]


def ids(state):
    return {key: state[key] for key in ("target_id", "revision")}


def raw():
    rows = call("plugin_parameters", track_index=args.track, device_index=args.device)["parameters"]
    return {row["parameter"]: row["value"] for row in rows}


voices = []
for offset in range(0, 1056, 100):
    page = call("phaz6_preset_search", offset=offset, limit=100)
    assert page["total"] == 1056
    voices.extend(page["results"])
assert len(voices) == len({v["preset_id"] for v in voices}) == 1056
assert len({v["bank"] for v in voices}) == 33
for i, voice in enumerate(voices):
    assert voice["slot"] == i % 32 + 1
assert call("phaz6_preset_search", bank="SynprezFM_32")["total"] == 32
assert call("phaz6_preset_search", query="bell", category="Bell")["total"] > 0
print("PASS search, 33 banks, 1056 unique IDs, bank/category filters", flush=True)
state = call("phaz6_inspect", **address)
assert state["editable"] and state["factory_available"]
if not (args.select_and_play or args.bells):
    sys.exit(0)
if not __debug__:
    sys.exit("Do not use -O for live tests")
project = call("project_snapshot")
assert project["project_name"] == args.project and project["audio_engine_active"]
assert not project["transport"]["playing"] and not project["transport"]["recording"]
assert project["selected_track"]["index"] == args.track
original = raw()
before = state["values"]
old = before["op2.level"]
plan = call("phaz6_plan", **ids(state), changes=[dict(key="op2.level", **{"from": old}, to=(old + 5) % 100)])
edit = call("phaz6_apply", plan_id=plan["plan_id"])
assert edit["status"] == "verified"
try:
    state = edit
    baseline = raw()
    indices = [31, 32, 1055, 0]
    if args.bells:
        names = ["glassbell", "Glockensp", "TineChimes", "Lunar.Bell", "Space*bell"]
        indices = [next(i for i, v in enumerate(voices) if v["name"] == name) for name in names]
    for i in indices:
        voice = voices[i]
        selected = call("phaz6_preset_select", **ids(state), preset_id=voice["preset_id"])
        print("Selected", voice, flush=True)
        try:
            assert selected["status"] == "verified" and selected["preset"] == voice
            assert selected["values"]["algorithm"] == voice["algorithm"]
            assert call("phaz6_inspect", **address)["preset"] == voice
            if args.bells or i in [32, 1055]:
                note, velocity, duration = (72, 75, 1050) if args.bells else (60, 64, 650)
                played = call("phaz6_audition", **ids(selected), note=note, velocity=velocity, duration_ms=duration)
                if args.bells:
                    time.sleep(2)
                print("Audition", played, flush=True)
                assert played["status"] == "note_off_sent" and played.get("track_meter_peak", 0) > 0
        finally:
            state = call("phaz6_preset_restore", **ids(selected), restore_id=selected["restore_id"])
        assert state["values"] == edit["values"]
        if args.bells:
            time.sleep(.5)
            assert call("phaz6_inspect", **address)["values"] == edit["values"]
        after = raw()
        assert after.keys() == baseline.keys()
        assert all(abs(after[k] - v) < 1e-6 for k, v in baseline.items())
finally:
    current = call("phaz6_inspect", **address)
    if current["values"] == edit["values"]:
        undone = call("phaz6_revert", change_id=edit["change_id"])
        assert undone["status"] == "verified"
assert call("phaz6_inspect", **address)["values"] == before
after = raw()
assert after.keys() == original.keys() and all(abs(after[k] - v) < 1e-6 for k, v in original.items())
print("PASS", "five bells" if args.bells else "boundary slots", "audition, restore edited voice and all host values")
