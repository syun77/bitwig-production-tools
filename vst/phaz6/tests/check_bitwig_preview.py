"""Live v0.7 test. Use a disposable project with a selected PHAZ6 and a second scratch PHAZ6."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import time

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("project")
parser.add_argument("source", type=int)
parser.add_argument("--replace-scratch-track", type=int, required=True)
args = parser.parse_args()
cli = Path(__file__).resolve().parents[3] / "bitwig-mcp/tools/bitwig-mcp.py"
source = dict(project_name=args.project, track_index=args.source, device_index=0)
scratch = dict(source, track_index=args.replace_scratch_track)
if source == scratch or not __debug__:
    sys.exit("Choose a separate scratch PHAZ6 and run without -O")


def call(name, expect_error=None, **params):
    proc = subprocess.run([sys.executable, str(cli), "--timeout", "30", "call", name, json.dumps(params)],
                          check=False, capture_output=True, text=True)
    if not proc.stdout:
        raise RuntimeError(proc.stderr)
    result = json.loads(proc.stdout)
    body = json.loads(result["content"][0]["text"])
    if expect_error:
        assert result["isError"] and expect_error in body["error"]["message"], body
        return
    if result.get("isError"):
        raise RuntimeError(body)
    return body["data"]


def ids(state):
    return {k: state[k] for k in ("target_id", "revision")}


def raw(address):
    rows = call("plugin_parameters", track_index=address["track_index"], device_index=0)
    return {r["parameter"]: r["value"] for r in rows["parameters"]}


def play(state):
    result = call("phaz6_audition", **ids(state), note=60, velocity=60, duration_ms=650)
    print("Audition", result, flush=True)
    assert result["status"] == "note_off_sent"
    return result.get("track_meter_peak")


project = call("project_snapshot")
assert project["project_name"] == args.project and project["audio_engine_active"]
assert not project["transport"]["playing"] and not project["transport"]["recording"]
assert project["selected_track"]["index"] == args.source
original = call("phaz6_inspect", **source)
other = call("phaz6_inspect", **scratch)
assert original["editable"] and other["editable"]
before = raw(source)
preset = Path(tempfile.mkdtemp(prefix="phaz6-test-")) / "PHAZ6 Test.bwpreset"
edits = {"algorithm": 5, "op2.detune": -4, "op2.level": 57, "op4.enabled": 0}
changes = [{"key": k, "from": original["values"][k], "to": v} for k, v in edits.items()
           if original["values"][k] != v]
assert changes and any(other["values"][k] != v for k, v in edits.items())
peak_a = play(original)
plan = call("phaz6_plan", **ids(original), changes=changes)
edit = call("phaz6_apply", plan_id=plan["plan_id"])
assert edit["status"] == "verified", edit
try:
    peak_b = play(edit)
    expected = raw(source)
    call("phaz6_save_preset", expect_error="revision", **ids(original), output_path=str(preset))
    assert not preset.exists()
    saved = call("phaz6_save_preset", **ids(edit), output_path=str(preset))
    data = preset.read_bytes()
    print("Saved", saved, len(data), flush=True)
    assert data and saved["path"] == str(preset)
    call("phaz6_save_preset", expect_error="exists", **ids(edit), output_path=str(preset))
    assert data == preset.read_bytes()
finally:
    restored = call("phaz6_revert", change_id=edit["change_id"])
    assert restored["status"] == "verified", restored
assert raw(source) == before
assert call("phaz6_inspect", **scratch)["values"] == other["values"]
call("device_manage", **scratch, action="replace_preset", preset_path=str(preset))
actual = {}
for _ in range(25):
    time.sleep(.4)
    try:
        actual = raw(scratch)
        if actual.keys() == expected.keys() and all(abs(actual[k] - v) < 1e-6 for k, v in expected.items()):
            break
    except RuntimeError:
        continue
else:
    raise RuntimeError("Preset reload mismatch", {k: (v, actual.get(k)) for k, v in expected.items()
                                                if abs(actual.get(k, -1) - v) >= 1e-6})
reloaded = call("phaz6_inspect", **scratch)
assert reloaded["values"] == edit["values"]
print("PASS reloaded all", len(reloaded["values"]), "FM parameters, max normalized error",
      max(abs(actual[k] - v) for k, v in expected.items()))
play(reloaded)
assert raw(source) == before
print("PASS edit, save, no overwrite, restore, reload", len(expected), "parameters")
assert peak_a and peak_b, "No meter activity on the selected track"
print("PASS track meter activity during both notes")
