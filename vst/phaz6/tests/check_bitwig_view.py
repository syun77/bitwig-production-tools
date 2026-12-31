"""Round-trip the editor mode on one stopped PHAZ6, leaving its original mode intact."""
import argparse
import json
from pathlib import Path
import subprocess
import sys

cli = Path(__file__).resolve().parents[3] / "bitwig-mcp/tools/bitwig-mcp.py"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("project")
parser.add_argument("track", type=int)
parser.add_argument("--device", type=int, default=0)
args = parser.parse_args()
address = dict(track_index=args.track, device_index=args.device)


def call(op, **params):
    response = json.loads(subprocess.check_output(
        [sys.executable, str(cli), "--timeout", "15", "call", op, json.dumps(params)], text=True))
    message = response["content"][0]["text"]
    if response.get("isError"):
        raise RuntimeError(message)
    return json.loads(message)["data"]


def sound():
    rows = call("plugin_parameters", **address)["parameters"]
    assert sum(row["name"] == "PHAZ6 Expert View" for row in rows) == 1
    return {row["parameter"]: row["value"] for row in rows if row["name"] != "PHAZ6 Expert View"}


state = call("phaz6_inspect", project_name=args.project, **address)
assert state["view_available"] and state["macros_available"] and state["editable"]
target = state["target_id"]
original = call("phaz6_get_view", target_id=target)["view"]
assert original == state["view"]
other = "expert" if original == "fm_lab" else "fm_lab"
before = sound()
try:
    switched = call("phaz6_set_view", target_id=target, view=other)
    assert switched["changed"] and switched["status"] == "verified"
    assert call("phaz6_get_view", target_id=target)["view"] == other
    assert sound() == before
finally:
    call("phaz6_set_view", target_id=target, view=original)
assert call("phaz6_get_view", target_id=target)["view"] == original
assert sound() == before
print("PASS", original, "->", other, "->", original, len(before), "other parameters unchanged")
