"""Build one FM-4 study on a selected empty instrument track. Does not save or play."""
import argparse
import json
import math
import time
from check_synth import call

# Ratios, audible levels, modulation levels, amplitude envelope, matrix and FX.
# These are listening starting points, independent of the user's default FM-4 matrix.
VOICES = {
    "bass": ((1, 2, 1, 3), (1, 0, .25, 0), (.48, .47, .28, .3),
             (.005, .43, .38, .2), {"11": .31, "21": .36, "22": .19, "42": .15},
             [("Filter", dict(CUTOFF=46, RESONANCE=.2, FILTER_TYPE=8))]),
    "bells": ((1, 3.51, 2, 5.43), (.92, 0, .37, 0), (.28, .045, .15, .025),
              (.004, .71, .02, .61), {"11": .08, "21": .41, "43": .32},
              [("Reverb", dict(MIX=.22))]),
    "keys": ((1, 2, 2, 4), (.92, 0, .26, 0), (.24, .08, .17, .065),
             (.018, .59, .24, .39), {"11": .11, "21": .32, "43": .25, "42": .08},
             [("Delay-2", dict(MIX=.12, FEEDBACKL=.4, FEEDBACKR=.46, LBEATTIME=3, RBEATTIME=4)),
              ("Reverb", dict(MIX=.16))]),
    "pads": ((1, 2, .5, 3), (.86, 0, .45, .16), (.29, .09, .18, .09),
             (.53, .64, .76, .65), {"11": .12, "21": .27, "43": .31, "42": .19},
             [("Ladder", dict(FREQUENCY=68, RESONANCE=.28, ENVELOPE_ATTACK=.46,
                              ENVELOPE_DECAY=.6, ENVELOPE_SUSTAIN=.45, ENVELOPE_RELEASE=.6,
                              ENVELOPE_AMOUNT=22, ENVELOPE_FOLLOWER_AMOUNT=6, LFO_AMOUNT=3)),
              ("Reverb", dict(MIX=.32))]),
}
ADSR = {"bells": (.002, .36, 0, .23), "keys": (.012, .35, .08, .23), "pads": (.6, .66, .4, .47)}


def module(state, name):
    match, = [m for m in state["modules"] if m["module"].startswith("MOD/")
              and m["module"].endswith("/" + name)]
    return match


def plan(kind, state):
    ratios, levels, depths, env, matrix, effects = VOICES[kind]
    voices = 4 if kind in ("keys", "pads") else 1
    values = {"CONTENTS/OUTPUT": .65 if voices == 1 else .46,
              "CONTENTS/PITCH": 0, "CONTENTS/NOISE_MIX": 0, "CONTENTS/PAN": 0}
    for i, (ratio, level, depth) in enumerate(zip(ratios, levels, depths), 1):
        for key, value in dict(RATIO=ratio, MIX=level, MOD=depth, ENABLE=1, FREQ_OFFSET=0).items():
            values[f"CONTENTS/OP{i}_{key}"] = value
    for key, v in zip(("ATTACK", "DECAY", "SUSTAIN", "RELEASE"), env):
        values["CONTENTS/AEG_" + key] = v
    routes = []
    modes = {}
    for i, (name, settings) in enumerate(effects):
        path, = [m["module"] for m in state["modules"] if m["module"].startswith(f"FX/{i}/")
                 and m["module"].endswith("/" + name)]
        prefix = path.rsplit("/", 1)[0] + "/CONTENTS/"
        values.update({prefix + k: v for k, v in settings.items()})
        if name == "Filter":
            routes.append(("CONTENTS/AEG", prefix + "CUTOFF", .32))
    if voices > 1:
        routes.extend([("VOICE/STACK_SPREAD", "CONTENTS/PITCH", .004 if kind == "keys" else .007),
                       ("VOICE/STACK_SPREAD", "CONTENTS/PAN", .32)])
    if kind in ADSR:
        adsr = module(state, "ADSR")
        modes[adsr["module"]] = kind == "keys"
        eg = adsr["module"] + "/EG"
        for key, v in zip(("ATTACK", "DECAY", "SUSTAIN", "RELEASE", "DEPTH"), (*ADSR[kind], 1)):
            values[adsr["controls"][key]] = v
        routes.append((eg, "CONTENTS/OP2_MOD", .57 if kind == "bells" else .32))
        if kind != "pads":
            routes.append((eg, "CONTENTS/OP4_MOD", .43))
    if kind == "pads":
        lfo = module(state, "Classic LFO")
        modes[lfo["module"]] = False
        for key, v in dict(RATE_MODE=1, RATE_BEAT=3, RATE=0, SHAPE=0, PHASE=0,
                           RETRIGGER=1, BIPOLAR=0, DEPTH=0).items():
            values[lfo["controls"][key]] = v
        routes.extend([(eg, lfo["controls"]["DEPTH"], .7),
                       (lfo["module"] + "/LFO", "CONTENTS/OP4_MOD", .24),
                       (lfo["module"] + "/LFO", "CONTENTS/OP4_MIX", .18)])
    return values, routes, modes, voices, matrix


def program(project, track, kind, verify_only=False):
    device = dict(track_index=track, device_index=0)

    def read():
        return call("fm4_patch", action="list", **device)

    def edit(action, **args):
        result = call("fm4_patch", project_name=project, action=action, **device, **args)
        if not result["verified"]:
            raise RuntimeError(f"Unverified {action}")

    def cells():
        return call("fm4_matrix", **device, action="list")["cells"]

    def level(cell):
        return matrix.get(cell["source"].removeprefix("OP") + str(cell["destination"]), 0)

    values, routes, modes, voices, matrix = plan(kind, read())
    poly = 1 if kind == "bass" else 12
    if not verify_only:
        edit("polyphony", voices=poly)
        edit("stack", voices=voices)
        for name, mode in modes.items():
            edit("mode", source=name, polyphonic=mode)
        edit("set", values=values)
        for cell in cells():
            if not math.isclose(cell["amount"], level(cell), abs_tol=1e-6):
                call("fm4_matrix", **device, project_name=project, action="set", source=cell["source"],
                     destination=cell["destination"], amount=level(cell))
        for src, dst, depth in routes:
            edit("route", source=src, target=dst, amount=depth)
    state = read()
    actual = {p["parameter"]: p["value"] for p in state["parameters"]}
    paths = {(r["source"], r["target"]): r["amount"] for r in state["routes"] if r["enabled"]}
    flags = {m["module"]: m.get("polyphonic") for m in state["modules"]}
    after = cells()
    if (state["voices"] != voices or state["polyphony"] != poly or len(after) != 20
            or any(flags.get(k) != v for k, v in modes.items())
            or any(abs(actual[k] - v) > 1e-6 for k, v in values.items())
            or any(abs(paths[s, t] - a) > 1e-6 for s, t, a in routes)
            or any(abs(c["amount"] - level(c)) > 1e-6 for c in after)):
        raise RuntimeError("FM-4 readback mismatch")
    return dict(kind=kind, verified=True, parameters=len(values), routes=len(routes), voices=voices)


def build(project, track, kind):
    snapshot = call("project_snapshot")
    if (snapshot["project_name"] != project or not snapshot["audio_engine_active"]
            or any(snapshot["transport"][k] for k in ("playing", "recording"))):
        raise RuntimeError("Check project, engine and transport")
    location = dict(project_name=project, track_index=track)
    call("fm4_insert", **location)
    for name in (["ADSR", "Classic LFO"] if kind == "pads" else ["ADSR"] if kind in ADSR else []):
        call("device_modulators", **location, device_index=0, action="insert",
             modulator=name.lower().replace(" ", "_"))
        for _ in range(25):
            state = call("fm4_patch", track_index=track, device_index=0, action="list")
            if any(m["module"].endswith("/" + name) for m in state["modules"]):
                break
            time.sleep(.1)
        else:
            raise RuntimeError("Check modulator insertion")
    for name, _ in VOICES[kind][-1]:
        devices = call("plugin_inventory", query=name, format="bitwig")["devices"]
        uid, = [d["id"] for d in devices if d["name"] == name]
        call("device_nested_insert", **location, parent_device_index=0, component="FX",
             position="end", device_uuid=uid)
    return program(project, track, kind)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project")
    parser.add_argument("track", type=int)
    parser.add_argument("kind", choices=VOICES)
    parser.add_argument("--verify-only", action="store_true", help="Read and compare an existing FM-4 without editing")
    args = parser.parse_args()
    if args.verify_only:
        if call("project_snapshot")["project_name"] != args.project:
            parser.error("Active project name mismatch")
        print(json.dumps(program(args.project, args.track, args.kind, verify_only=True)))
    else:
        print(json.dumps(build(args.project, args.track, args.kind)))
