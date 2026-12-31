"""Read-only verification on a loaded DENS8 with static parameters."""
import argparse
import json
import math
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


def call(tool, **params):
    result = json.loads(subprocess.check_output(
        [sys.executable, str(cli), "call", tool, json.dumps(params)], text=True))
    message = result["content"][0]["text"]
    if result.get("isError"):
        raise RuntimeError(message)
    return json.loads(message)["data"]


def snapshot():
    assert call("project_snapshot")["project_name"] == args.project
    return {p["parameter"]: p for p in call("plugin_parameters", **address)["parameters"]}


def check_display(entry, text):
    number, unit = text.replace("%", " %").split()
    factor = {"s": 1000, "kHz": 1000}.get(unit, 1)
    assert {"s": "ms", "kHz": "Hz"}.get(unit, unit) == entry["unit"]
    precision = len(number.partition(".")[2])
    assert math.isclose(entry["display_value"] / factor, float(number),
                        abs_tol=0.51 * 10 ** -precision), (entry, text)


before = snapshot()
state = call("dens8_inspect", project_name=args.project, **address)
assert state["editable"] and not state["unsupported"] and len(state["values"]) == 12 + int(state.get("edge_available", False))
for key, entry in state["values"].items():
    row = before[entry["path"]]
    assert row["name"] == entry["name"] and row["value"] == entry["normalized"]
    detail = call("plugin_parameters", parameter=entry["path"], **address)["parameters"][0]
    check_display(entry, detail["display_value"])
    print(key, detail["display_value"])
assert before == snapshot()
print("PASS", len(before), "published parameters unchanged")
