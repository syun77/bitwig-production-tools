"""Check DENS8, PHAZ6 or MORPH in Bitwig. Read-only unless --round-trip is supplied."""
import argparse
import json
import math
from pathlib import Path
import subprocess
import sys
import time


def call(tool, **args):
    result = subprocess.run([sys.executable, str(Path(__file__).with_name("bitwig-mcp.py")),
                             "call", tool, json.dumps(args)], text=True, capture_output=True)
    if not result.stdout:
        raise RuntimeError(result.stderr)
    response = json.loads(result.stdout)
    text = response["content"][0]["text"]
    if result.returncode or response.get("isError"):
        raise RuntimeError(text)
    return json.loads(text)["data"]


def compare(before, after):
    common = before.keys() & after.keys()
    errors = {k: abs(before[k]["value"] - after[k]["value"]) for k in common}
    return dict(added=sorted(after.keys() - before.keys()), missing=sorted(before.keys() - after.keys()),
                changed=sorted(k for k in common if before[k]["name"] != after[k]["name"]
                               or not errors[k] <= 1e-6), max_error=max(errors.values(), default=0))


def verify(before, after):
    diff = compare(before, after)
    if diff["added"] or diff["missing"] or diff["changed"]:
        raise RuntimeError(diff)
    return diff


def check(product, project, track, device=0, round_trip=False, audition=False, invoke=call):
    address = dict(track_index=track, device_index=device)
    target = dict(project_name=project, **address)

    def guard():
        p = invoke("project_snapshot")
        if p["project_name"] != project:
            raise RuntimeError("Project changed")
        if round_trip and (not p["audio_engine_active"] or p["transport"]["playing"]
                           or p["transport"]["recording"] or (p.get("selected_track") or {}).get("index") != track):
            raise RuntimeError("Select the test track, activate audio and stop transport")
        return p

    def read():
        guard()
        rows = invoke("plugin_parameters", **address)["parameters"]
        result = {r["parameter"]: r for r in rows}
        if len(rows) != len(result) or any(not math.isfinite(r["value"]) for r in rows):
            raise RuntimeError("Invalid parameter list")
        return result

    def ids(state):
        return {key: state[key] for key in ("target_id", "revision")}

    def play(state):
        guard()
        result = invoke(product + "_audition", **ids(state), note=60, velocity=80, duration_ms=600)
        if result.get("status") != "note_off_sent" or result.get("track_meter_peak", 0) <= 0:
            raise RuntimeError(result)
        time.sleep(1.3)
        return result

    p = guard()
    for attempt in range(4):
        status = invoke("plugin_status", **target)
        if status["parameter_count"] or attempt == 3:
            break
        time.sleep(.3)
    report = dict(status=status, selected_track=p.get("selected_track"), transport=p["transport"])
    if not status["parameter_count"]:
        if round_trip:
            raise RuntimeError("No published parameters")
        return dict(report, ready=False)
    dens = product == "dens8"
    state = invoke(product + "_inspect", **target, **({"include_macros": True} if dens else {}))
    morph = product == "morph"
    report.update(ready=state["editable"] and (morph or state["macros_available"]), unsupported=state["unsupported"],
                  view=state.get("view", "unknown"), routes_available=state.get("routes_available", not dens and not morph and state["macros_available"]))
    if dens:
        report.update(editor_state=state.get("editor_state", "unknown"),
                      effective_values_available=state.get("effective_values_available", False))
        if report["routes_available"]:
            report["assigned_routes"] = [row for row in state["routes"] if row["assigned"]]
    if not round_trip:
        return report
    if not report["ready"] or status["transport_blocks_write"] or state.get("view_busy"):
        raise RuntimeError(report)
    before = read()
    expected = before.copy()
    changes = []
    scale = 100 if product == "phaz6" else 1
    for i in range(1, 5):
        if morph:
            key = ("Osc1Pos", "Osc1Bend", "FilterCutoff", "AmpRelease")[i - 1]
            control = state["values"][key]
        elif dens:
            key = f"M{i}"
            control = state["macros"][key]
        else:
            key = f"macro{i}.value"
            control = dict(path=state["paths"][key], normalized=state["macros"][f"macro{i}"]["value"] / 100)
        path, old = control["path"], control["normalized"]
        if abs(before[path]["value"] - old) > 1e-6:
            raise RuntimeError("Control changed after inspection")
        new = i / 5 if abs(old - i / 5) > 2e-6 else 0
        changes.append(dict(key=key, **{"from": round(old * 100) if scale == 100 else old},
                            to=round(new * 100) if scale == 100 else new))
        expected[path] = dict(before[path], value=new)
    plan = invoke(product + "_plan", **ids(state), changes=changes)
    verify(before, read())
    if audition:
        report["before_note"] = play(state)
    guard()
    print("plan_id:", plan["plan_id"], file=sys.stderr, flush=True)
    result = invoke(product + "_apply", plan_id=plan["plan_id"])
    if result["status"] != "verified":
        raise RuntimeError(result)
    print("change_id:", result["change_id"], file=sys.stderr, flush=True)
    try:
        report["applied"] = verify(expected, read())
        if audition:
            report["after_note"] = play(result)
    finally:
        guard()
        restored = invoke(product + "_revert", change_id=result["change_id"])
        if restored["status"] != "verified":
            raise RuntimeError(restored)
    report["restored"] = verify(before, read())
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("product", choices=["dens8", "phaz6", "morph"])
    parser.add_argument("project")
    parser.add_argument("track", type=int)
    parser.add_argument("--device", type=int, default=0)
    parser.add_argument("--round-trip", action="store_true", help="Temporarily change and restore four synth controls")
    parser.add_argument("--audition", action="store_true", help="Play a test note before and after editing")
    args = parser.parse_args()
    if args.audition and not args.round_trip:
        parser.error("--audition requires --round-trip")
    try:
        print(json.dumps(check(**vars(args)), indent=2, ensure_ascii=False))
    except (RuntimeError, KeyError, ValueError) as exc:
        sys.exit(str(exc))
