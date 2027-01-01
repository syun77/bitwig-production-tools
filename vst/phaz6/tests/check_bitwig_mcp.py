"""Exercise an explicitly selected PHAZ6 in a disposable, stopped Bitwig project."""
import argparse
import json
from pathlib import Path
import subprocess
import sys

cli = Path(__file__).resolve().parents[3] / "bitwig-mcp/tools/bitwig-mcp.py"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("project_name")
parser.add_argument("track_index", type=int)
parser.add_argument("device_index", type=int)
parser.add_argument("--other-track", type=int, help="Second PHAZ6 at the same device index")
parser.add_argument("--edit-and-revert", action="store_true")
args = parser.parse_args()
address = vars(args).copy()
write = address.pop("edit_and_revert")
other = address.pop("other_track")


def call(name, **params):
    output = subprocess.check_output([sys.executable, str(cli), "--timeout", "12", "call",
                                      name, json.dumps(params)], text=True)
    result = json.loads(output)
    body = json.loads(result["content"][0]["text"])
    if result.get("isError"):
        raise RuntimeError(body)
    return body["data"]


def snapshot(track=args.track_index):
    rows = call("plugin_parameters", track_index=track, device_index=args.device_index)
    return {r["parameter"]: r["value"] for r in rows["parameters"]}


state = call("phaz6_inspect", **address)
values = state["values"]
assert state["editable"] and len(values.keys() - {"pluck"}) == 86, state["unsupported"]
before = snapshot()
print("Mapped", len(values), "of", len(before), "parameters")
if not write:
    sys.exit(0)

if other is not None:
    assert other != args.track_index
    call("phaz6_inspect", **{**address, "track_index": other})
    untouched = snapshot(other)
edits = {"algorithm": 5, "op2.level": 72, "op2.detune": -3, "op4.enabled": 0, "op6.rate2": 99, "op2.rate2": 62}
if "pluck" in values:
    edits["pluck"] = 35 if values["pluck"] != 35 else 80
changes = [{"key": k, "from": values[k], "to": v} for k, v in edits.items() if values[k] != v]
assert changes, "Choose a different test patch"
plan = call("phaz6_plan", target_id=state["target_id"], revision=state["revision"], changes=changes)
after = snapshot()
assert before == after, [(k, v, after.get(k)) for k, v in before.items() if after.get(k) != v]
print("Plan left all values unchanged")
result = call("phaz6_apply", plan_id=plan["plan_id"])
if result["status"] != "verified":
    raise RuntimeError(result)
print("Applied", result["change_id"], flush=True)
try:
    assert call("phaz6_inspect", **address)["values"] == {**values, **edits}
    assert call("phaz6_apply", plan_id=plan["plan_id"]) == result
    if other is not None:
        assert snapshot(other) == untouched
finally:
    restored = call("phaz6_revert", change_id=result["change_id"])
    assert restored["status"] == "verified", restored
assert call("phaz6_inspect", **address)["values"] == values
after = snapshot()
assert before == after, [(k, v, after.get(k)) for k, v in before.items() if after.get(k) != v]
if other is not None:
    assert snapshot(other) == untouched
print("PASS verified edits, repeated apply, restoration of all host values")

# Two independent edits on the same key. The first revert must preserve the second.
def change_feedback(state, value):
    preview = call("phaz6_plan", target_id=state["target_id"], revision=state["revision"],
                   changes=[{"key": "feedback", "from": state["values"]["feedback"], "to": value}])
    change = call("phaz6_apply", plan_id=preview["plan_id"])
    assert change["status"] == "verified", change
    return change["change_id"]


original = values["feedback"]
first = change_feedback(call("phaz6_inspect", **address), (original + 1) % 8)
try:
    second = change_feedback(call("phaz6_inspect", **address), (original + 2) % 8)
    try:
        conflict = call("phaz6_revert", change_id=first)
        assert conflict["conflicts"] == ["feedback"], conflict
        assert conflict["values"]["feedback"] == (original + 2) % 8
    finally:
        undone = call("phaz6_revert", change_id=second)
        assert undone["status"] == "verified", undone
finally:
    undone = call("phaz6_revert", change_id=first)
    assert undone["status"] == "verified", undone
assert before == snapshot()
print("PASS conflicting edit preserved, both edits reverted")
