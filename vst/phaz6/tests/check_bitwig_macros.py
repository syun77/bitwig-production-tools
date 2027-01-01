"""Audition three macro positions and revert on a fresh, selected PHAZ6."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import time

cli = Path(__file__).resolve().parents[3] / "bitwig-mcp/tools/bitwig-mcp.py"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("project")
parser.add_argument("track",type=int)
parser.add_argument("--play-and-revert",action="store_true")
args = parser.parse_args()
address = dict(project_name=args.project,track_index=args.track,device_index=0)


def call(op, **params):
    response = json.loads(subprocess.check_output(
        [sys.executable,str(cli),"--timeout","15","call",op,json.dumps(params)],text=True))
    message = response["content"][0]["text"]
    if response.get("isError"):
        raise RuntimeError(message)
    return json.loads(message)["data"]


def raw():
    rows = call("plugin_parameters",track_index=args.track,device_index=0)["parameters"]
    return {r["parameter"]:r["value"] for r in rows}


def ids(state):
    return {k:state[k] for k in ("target_id","revision")}


def edit(key,old,new):
    return {"key":key,"from":old,"to":new}


history = []


def apply(state,rows):
    plan = call("phaz6_plan",**ids(state),changes=rows)
    result = call("phaz6_apply",plan_id=plan["plan_id"])
    if result["status"] != "verified":
        raise RuntimeError(result)
    history.append(result["change_id"])
    print("Applied",history[-1],flush=True)
    return result


before = call("phaz6_inspect",**address)
assert before["macros_available"] and len(before["macro_targets"])==54 and len(before["values"].keys() - {"pluck"}) == 86
print("PASS 4 macros, 54 targets, 86 base values",flush=True)
if not args.play_and_revert:
    sys.exit()
if not __debug__:
    sys.exit("Do not use -O for live tests")
project = call("project_snapshot")
assert project["project_name"]==args.project and project["selected_track"]["index"]==args.track
assert project["audio_engine_active"] and not project["transport"]["playing"] and not project["transport"]["recording"]
assert all(m["value"]==0 and not any(m["routes"].values()) for m in before["macros"].values())
assert before["macros"]["macro1"]["name"]=="M1"
original = raw()
base = {"algorithm":5,"op1.level":80,"op2.level":52,"op3.level":76,"op4.level":40,
        "op5.level":65,"op6.level":38,"op2.rate2":60}
rows = [edit(k,before["values"][k],v) for k,v in base.items() if before["values"][k]!=v]
routes = [{"target":key,"depth":d} for key,d in [("op2.level",18),("op4.level",10),("op2.rate2",8)]]
rows += [edit("macro1.name","M1","Glass")]
rows += [edit(f"macro1.route{i}",None,r) for i,r in enumerate(routes,1)]
try:
    state = apply(before,rows)
    for position in (0,50,100):
        if position:
            changes = [edit("macro1.value",position-50,position)]
            if position==100:
                changes.append(edit("macro1.route2",routes[1],{"target":"op4.level","depth":-10}))
            state = apply(state,changes)
        observed = call("phaz6_inspect",**address)
        assert observed["macros"]==state["macros"]
        m = observed["macros"]["macro1"]
        assert m["levels"]["op2.level"]["effective"]==52+18*position//100
        assert m["levels"]["op4.level"]["effective"]=={0:40,50:45,100:30}[position]
        time.sleep(.3)
        played = call("phaz6_audition",**ids(state),note=64,velocity=64,duration_ms=800)
        print(position,m["levels"],played,flush=True)
        assert played["status"]=="note_off_sent" and played.get("track_meter_peak",0)>0
        time.sleep(.7)
    selected = call("phaz6_preset_select",**ids(state),preset_id="SynprezFM_24.syx#14")
    try:
        assert call("phaz6_inspect",**address)["macros"]==before["macros"]
    finally:
        call("phaz6_preset_restore",**ids(selected),restore_id=selected["restore_id"])
    assert call("phaz6_inspect",**address)["macros"]==state["macros"]
    print("PASS factory selection and restore with active macros",flush=True)
finally:
    for change in reversed(history):
        result = call("phaz6_revert",change_id=change)
        assert result["status"]=="verified",result
after = call("phaz6_inspect",**address)
assert after["macros"]==before["macros"] and after["values"]==before["values"]
actual = raw()
assert actual.keys()==original.keys() and all(abs(actual[k]-v)<1e-6 for k,v in original.items())
print("PASS all",len(actual),"host values restored")
