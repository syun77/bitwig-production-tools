"""Program an initialized Polysynth on track device 0. No playback or project save."""
import argparse
import json
import math
import time
from check_synth import call

# Octave IDs run from 32' (0) to 1' (5). Shape -1 is square, 0 is saw.
PATCHES = {
    "bass": dict(octaves=(1, 0), unison=(5, 1), stack=1, poly=1, amp=(.015, .42, .43, .19),
                 filter_env=(.01, .38, .08, .2), adsr=(.002, .17, 0, .05),
                 tone=dict(OSCMIX=.56, F1FREQ=47, F1RESO=.13, FEGDEPTH=39,
                           FEEDBACK=.13, OUTPUT=.98, FILTER_TYPE=8, OSC1_UNISON_SPREAD=.06)),
    "pluck": dict(octaves=(4, 3), unison=(5, 2), stack=2, poly=1, amp=(.002, .37, .035, .28),
                  filter_env=(0, .35, .04, .22), adsr=(.006, .33, .04, .24),
                  tone=dict(OSCMIX=.29, F1FREQ=79, F1RESO=.2, FEGDEPTH=44, OSC1_SYNC=8,
                            OSC2_SYNC=15, FEEDBACK=.055, OUTPUT=1.02, FILTER_TYPE=0)),
    "pad": dict(octaves=(2, 1), unison=(5, 2), stack=3, poly=12, amp=(.51, .64, 1, .62),
                filter_env=(.56, .68, .67, .58), adsr=(.56, .68, .67, .6),
                tone=dict(OSCMIX=.37, F1FREQ=66, F1RESO=.15, FEGDEPTH=0,
                          OUTPUT=.69, FILTER_TYPE=0, OSC1_UNISON_SPREAD=.16)),
}


def plan(kind, state):
    p = PATCHES[kind]
    body = dict(p["tone"], PW1=.5, PW2=.5, NOISE=0, PITCH=0)
    body["PRE-FITLER_GAIN"] = 4 if kind == "bass" else 0
    for i, (octave, voices) in enumerate(zip(p["octaves"], p["unison"]), 1):
        body[f"OSC{i}OCT"] = octave
        body[f"OSC{i}_UNISON_VOICES"] = voices
        body[f"OSC{i}_SHAPE"] = 0 if kind == "pad" else -1
    for key, amp, env in zip("ADSR", p["amp"], p["filter_env"]):
        body[key] = amp
        body["F1" + key] = env
    values = {"CONTENTS/" + k: v for k, v in body.items()}
    modes = {}

    def configure(name, poly, settings):
        m, = [m for m in state["modules"] if m["module"].startswith("MOD/")
              and m["module"].endswith("/" + name)]
        modes[m["module"]] = poly
        values.update({m["controls"][k]: v for k, v in settings.items()})
        return m["module"]

    env = configure("ADSR", kind == "pad", dict(zip(
        ("ATTACK", "DECAY", "SUSTAIN", "RELEASE", "DEPTH"), (*p["adsr"], 1))))
    target, depth = {"bass": ("NOISE", .085), "pluck": ("OSCMIX", .42), "pad": ("F1FREQ", 29)}[kind]
    routes = [(env + "/EG", "CONTENTS/" + target, depth)]
    if kind != "bass":
        pad = kind == "pad"
        lfo = configure("Classic LFO", False, dict(RATE_MODE=1, RATE_BEAT=4 if pad else 3,
                        RATE=0, SHAPE=0 if pad else 1, BIPOLAR=0 if pad else 1, DEPTH=1))
        routes += [("VOICE/STACK_SPREAD", "CONTENTS/PITCH", .055 if pad else .035),
                   ("VOICE/STACK_SPREAD", "CONTENTS/PAN", .43 if pad else .24),
                   (lfo + "/LFO", "CONTENTS/OUTPUT" if pad else "CONTENTS/PITCH", -.085 if pad else .045)]
    return values, routes, modes


def program(project, track, kind, verify_only=False, fx=False):
    where = dict(track_index=track, device_index=0)
    p = PATCHES[kind]

    def read():
        return call("polysynth_patch", **where, action="list")

    def edit(action, **args):
        result = call("polysynth_patch", **where, project_name=project, action=action, **args)
        if not result["verified"]:
            raise RuntimeError("Check " + action)

    if call("project_snapshot")["project_name"] != project:
        raise RuntimeError("Check project")
    state = read()
    values, routes, modes = plan(kind, state)
    chain = [m["module"] for m in state["modules"] if m["module"].startswith("FX/")]
    if len(chain) != (len(effects(kind)) if fx else 0):
        raise RuntimeError("Check Dry/FX version")
    if fx:
        values.update(effect_values(kind, state))
    actual = {v["parameter"]: v for v in state["parameters"]}
    for k, v in values.items():
        if not actual[k]["minimum"] <= v <= actual[k]["maximum"]:
            raise ValueError((k, v, actual[k]))
    if not verify_only:
        edit("polyphony", voices=p["poly"])
        edit("stack", voices=p["stack"])
        for name, mode in modes.items():
            edit("mode", source=name, polyphonic=mode)
        items = list(values.items())
        for i in range(0, len(items), 64):
            edit("set", values=dict(items[i:i+64]))
        for src, dst, depth in routes:
            edit("route", source=src, target=dst, amount=depth)
        state = read()
    actual = {v["parameter"]: v["value"] for v in state["parameters"]}
    paths = {(r["source"], r["target"]): r["amount"] for r in state["routes"] if r["enabled"]}
    flags = {m["module"]: m.get("polyphonic") for m in state["modules"]}
    if (state["voices"] != p["stack"] or state["polyphony"] != p["poly"]
            or any(flags[k] != v for k, v in modes.items())
            or any(not math.isclose(actual[k], v, abs_tol=1e-6) for k, v in values.items())
            or any(not math.isclose(paths[s, t], a, abs_tol=1e-6) for s, t, a in routes)):
        raise RuntimeError("Polysynth readback mismatch")
    return dict(kind=kind, verified=True, parameters=len(values), routes=len(routes), fx=fx)


def effects(kind):
    # Bitwig native replacements keep the complete chain inside the preset.
    if kind == "pad":
        return [
            ("Dynamics", dict(ATTACK=-1.7, RELEASE=-.75, HIGH_THRESHOLD=-23, HIGH_RATIO=.32)),
            ("Bit-8", dict(MIX=.115, DRIVE_MODE=4, DRIVE=2, NOISEFLOOR=-70, JITTER=.08)),
            ("Chorus", dict(MIX=.31, WIDTH=1.1, MOD=.2)),
            ("Reverb", dict(SHAPE=1, REVERB_TIME=.52, MIX=.245)),
        ]
    bass = kind == "bass"
    eq = (dict(TYPE1=1, FREQ1=22, GAIN2=-1.8, FREQ2=58, TYPE5=6, GAIN5=-3, FREQ5=104)
          if bass else dict(TYPE1=11, FREQ1=57, GAIN4=1.7, TYPE5=6, GAIN5=-2))
    return [
        ("EQ-5", eq),
        ("Compressor", dict(THRESHOLD=-24, RATIO=.4, MAKEUP_GAIN=0, ATTACK=-1.6 if bass else -2.7,
                            RELEASE=-1.24 if bass else -.82)),
        ("Chorus", dict(MIX=.085 if bass else .23, WIDTH=.36 if bass else 1)),
        ("Reverb", dict(SHAPE=0 if bass else 1, MIX=.055 if bass else .22,
                        REVERB_TIME=-.27 if bass else .36)),
    ]


def effect_values(kind, state):
    values = {}
    for i, (name, settings) in enumerate(effects(kind)):
        path, = [m["module"] for m in state["modules"] if m["module"].startswith(f"FX/{i}/")
                 and m["module"].endswith("/" + name)]
        prefix = path.rsplit("/", 1)[0] + "/CONTENTS/"
        values.update({prefix + k: v for k, v in settings.items()})
    return values


def build(project, track, kind, fx=False):
    snapshot = call("project_snapshot")
    if (snapshot["project_name"] != project or not snapshot["audio_engine_active"]
            or any(snapshot["transport"][key] for key in ("playing", "recording"))):
        raise RuntimeError("Check project, engine and transport")
    if not any(t["index"] == track and t["type"] == "instrument" and t["is_selected"]
               for t in call("list_tracks")) or call("device_chain_list", track_index=track)["devices"]:
        raise RuntimeError("Select an empty instrument track")
    where = dict(project_name=project, track_index=track)
    call("device_insert", **where, format="bitwig", name="Polysynth")
    for name in (["adsr"] if kind == "bass" else ["adsr", "classic_lfo"]):
        call("device_modulators", **where, device_index=0, action="insert", modulator=name)
        for _ in range(25):
            state = call("polysynth_patch", track_index=track, device_index=0, action="list")
            if any(m["module"].split("/")[-1].lower().replace(" ", "_") == name for m in state["modules"]):
                break
            time.sleep(.1)
        else:
            raise RuntimeError("Check modulator insertion")
    if fx:
        for name, _ in effects(kind):
            devices = call("plugin_inventory", query=name, format="bitwig")["devices"]
            uid, = [d["id"] for d in devices if d["name"] == name]
            call("device_nested_insert", **where, parent_device_index=0, component="EFFECT_CHAIN",
                 position="end", device_uuid=uid)
    return program(project, track, kind, fx=fx)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project")
    parser.add_argument("track", type=int)
    parser.add_argument("kind", choices=PATCHES)
    parser.add_argument("--fx", action="store_true")
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()
    if args.verify_only:
        print(json.dumps(program(args.project, args.track, args.kind, True, args.fx)))
    else:
        print(json.dumps(build(args.project, args.track, args.kind, args.fx)))
