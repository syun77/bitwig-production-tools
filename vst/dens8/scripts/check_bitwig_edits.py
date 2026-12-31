"""Test one stopped, selected DENS8 track. Explicitly opt in to editing and audition."""
import argparse
import json
import math
from pathlib import Path
import subprocess
import sys
import time

cli = Path(__file__).resolve().parents[3] / "bitwig-mcp/tools/bitwig-mcp.py"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("project")
parser.add_argument("track", type=int)
parser.add_argument("--device", type=int, default=0)
parser.add_argument("--play-and-revert", action="store_true", required=True)
args = parser.parse_args()
if not __debug__:
    sys.exit("Run without -O")
address = dict(track_index=args.track, device_index=args.device)


def call(tool, **params):
    result = subprocess.run([sys.executable, str(cli), "--timeout", "20", "call", tool,
                             json.dumps(params)], capture_output=True, text=True)
    if not result.stdout:
        raise RuntimeError(result.stderr)
    response = json.loads(result.stdout)
    body = json.loads(response["content"][0]["text"])
    if response.get("isError") or result.returncode:
        raise RuntimeError(body)
    return body["data"]


def ids(state):
    return {key: state[key] for key in ("target_id", "revision")}


def values():
    rows = call("plugin_parameters", **address)["parameters"]
    return {row["parameter"]: row["value"] for row in rows}


def audition(state):
    result = call("dens8_audition", **ids(state), note=60, velocity=80, duration_ms=600)
    print("Audition", result, flush=True)
    assert result["status"] == "note_off_sent"
    assert result["track_meter_peak"] > 0, "No meter signal on the selected track"


project = call("project_snapshot")
assert project["project_name"] == args.project and project["audio_engine_active"]
assert not project["transport"]["playing"] and not project["transport"]["recording"]
assert project["selected_track"]["index"] == args.track
state = call("dens8_inspect", project_name=args.project, **address)
assert state["editable"] and not state["unsupported"] and len(state["values"]) == 12 + int(state.get("edge_available", False))
before = values()
release = state["values"]["AmpEnvRelease"]
x = release["normalized"]
y = round(x * .65, 5) if x > .1 else .18
plan = call("dens8_plan", **ids(state), changes=[{"key": "AmpEnvRelease", "from": x, "to": y}])
print("Plan", plan, flush=True)
assert before == values()
audition(state)
time.sleep(1.2)
try:
    result = call("dens8_apply", plan_id=plan["plan_id"])
except (RuntimeError, ValueError):
    # Retry the same plan only. A successful response is cached by the session.
    result = call("dens8_apply", plan_id=plan["plan_id"])
if result["status"] != "verified":
    raise RuntimeError(result)
print("Applied", result["change_id"], flush=True)
try:
    assert call("dens8_apply", plan_id=plan["plan_id"]) == result
    time.sleep(.25)
    expected = dict(before, **{release["path"]: y})
    actual = values()
    assert actual.keys() == expected.keys()
    assert all(math.isclose(actual[k], v, abs_tol=1e-6) for k, v in expected.items())
    audition(result)
finally:
    restored = call("dens8_revert", change_id=result["change_id"])
    if restored["status"] != "verified":
        raise RuntimeError(restored)
time.sleep(.5)
after = values()
assert after.keys() == before.keys()
assert all(math.isclose(after[k], v, abs_tol=1e-6) for k, v in before.items())
final = call("dens8_inspect", project_name=args.project, **address)
assert final["values"].keys() == state["values"].keys()
assert all(math.isclose(v["normalized"], final["values"][k]["normalized"], abs_tol=1e-6)
           for k, v in state["values"].items())
print("PASS", len(after), "parameters restored, max error", max(abs(after[k]-v) for k,v in before.items()))
