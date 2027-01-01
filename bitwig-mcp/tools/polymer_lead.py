"""Build two complementary Polymer layers on a selected empty instrument track."""
import argparse
import math
from pathlib import Path
import time

from check_synth import call
from polymer_bass import module, unique

PACKAGES = Path.home() / "Library/Application Support/Bitwig/Bitwig Studio/installed-packages/5.0"
BELL = PACKAGES / "Bitwig/Essentials/Wavetables/Digital/Bell Saw.wt"
SAW = [[0, 0], [.5, 1], [.5, -1], [1, 0]]
EFFECTS = (
    ("Distortion", "Bitwig/Essentials/Presets/Distortion/Hi Distortion.bwpreset", {"CONTENTS/MIX": .15}),
    ("Delay+", None, {"CONTENTS/MIX": .15, "CONTENTS/PATTERN": 2}),
    ("Reverb", "Polarity/Polarity Tools/Smooth Verb.bwpreset", {"CONTENTS/REVERB_TIME": math.log10(2)}),
    ("Multiband FX-3", "Bitwig/Essentials/Presets/Multiband FX-3/Multi-Compression.bwpreset", {}),
)


def prepare_fx(packages=PACKAGES):
    effects = []
    for name, relative, settings in EFFECTS:
        if relative and not (packages / relative).is_file():
            raise FileNotFoundError(packages / relative)
        devices = call("plugin_inventory", query=name, format="bitwig")["devices"]
        uid = unique([d["id"] for d in devices if d["name"] == name], name)
        effects.append((uid, Path(relative).stem if relative else None, settings))
    return effects


def build(project, track, wave=BELL, fx=False):
    wave = wave.expanduser().resolve(strict=True)
    if not wave.is_file() or wave.suffix.lower() not in (".wt", ".wav") or not 0 < wave.stat().st_size <= 64*1024**2:
        raise ValueError("Choose a nonempty .wt or .wav file up to 64 MiB")
    snap = call("project_snapshot")
    if (snap["project_name"] != project or not snap["audio_engine_active"]
            or snap["transport"]["playing"] or snap["transport"]["recording"]):
        raise RuntimeError("Check project, engine and transport")
    if not any(t["index"] == track and t["type"] == "instrument" and t["is_selected"]
               for t in call("list_tracks")) or call("device_chain_list", track_index=track)["devices"]:
        raise RuntimeError("Select an empty instrument track")
    where = dict(project_name=project, track_index=track)

    def edit(layer, action="list", **args):
        result = call("polymer_layer", track_index=track, device_index=0, layer_index=layer,
                      action=action, **({} if action == "list" else {"project_name": project}), **args)
        if result["layer_index"] != layer or (action != "list" and not result["verified"]):
            raise RuntimeError(f"Check layer {layer} after {action}")
        return result

    def nested(component, uid, preset=None):
        result = call("device_nested_insert", **where, parent_device_index=0,
                      component=component, position="end", device_uuid=uid,
                      **({"preset": preset} if preset else {}))
        if not result["verified"] or result["device_uuid"] != uid or (preset and result["device_name"] != preset):
            raise RuntimeError(f"Check {component} after inserting {preset or uid}")
        return result["device_index"]

    effects = prepare_fx() if fx else []
    call("device_insert", **where, format="bitwig", name="Instrument Layer")
    time.sleep(.35)
    for i, name in enumerate(("Scrawl", "Wavetable")):
        slot = call("grid_patch", **where, device_index=0, action="layer", target=str(i))
        if not slot["verified"] or slot["component"] != f"LAYER/{i}":
            raise RuntimeError("Unexpected layer")
        nested(slot["component"], "8f58138b-03aa-4e9d-83bd-a038c99a4ed5")
        edit(i, "swap", source=module(edit(i), "Union")["module"], target=name)
    for kind in ("adsr", "lfo"):
        edit(0, "modulator", source=kind)
    program(edit, wave)
    scrawl = module(edit(0), "Scrawl")["module"]
    result = call("polymer_curve", **where, device_index=0, layer_index=0, action="set",
                  module=scrawl, points=SAW)
    if not result["verified"]:
        raise RuntimeError("Check Scrawl curve")
    for uid, preset, settings in effects:
        index = nested("FX", uid, preset)
        if settings:
            call("device_nested_parameters", **where, parent_device_index=0, component="FX",
                 device_index=index, action="set", values=settings)


def program(edit, wave):
    for i in (0, 1):
        cutoff = module(edit(i), "Low-pass MG")["controls"]["CUTOFF"]
        edit(i, "set", values={"CONTENTS/OUTPUT": "-12 dB", "REMOTE/0/0/Osc/Sub": 0,
                               "REMOTE/0/3/Oscs/Noise": 0, "REMOTE/1/4/Attack": 0,
                               "REMOTE/1/6/Sustain": 1, "REMOTE/1/7/Release": "10 ms",
                               "REMOTE/0/4/High-pass": "20 Hz", cutoff: "18 kHz"})
    first = edit(0)
    osc = module(first, "Scrawl")["controls"]
    env = unique([m for m in first["modules"] if m["module"].startswith("MOD/")
                  and m["module"].endswith("/ADSR")], "modulator ADSR")["controls"]
    lfo = module(first, "LFO")["controls"]
    # The native rate stores log10 of the displayed timebase multiplier.
    edit(0, "set", values={env["ATTACK"]: 0, env["DECAY"]: .4, env["SUSTAIN"]: 0,
                           env["RELEASE"]: 0, env["DEPTH"]: 1, lfo["DEPTH"]: 1,
                           lfo["TIMEBASE"]: "16th note", lfo["RATE"]: math.log10(.25),
                           lfo["TRIGGER"]: "Sync", lfo["FORM"]: 0})
    for suffix, target, depth in (("ADSR/EG", "REMOTE/0/3/Oscs/Noise", .6), ("LFO/LFO", osc["PITCH"], 1)):
        source = unique([s for s in first["sources"] if s.endswith("/" + suffix)], suffix)
        edit(0, "route", source=source, target=target, amount=depth)
    second = module(edit(1), "Wavetable")
    for action, target in (("wavetable", str(wave)), ("unison_model", "flat"), ("phase_mode", "diffused")):
        edit(1, action, source=second["module"], target=target)
    controls = module(edit(1), "Wavetable")["controls"]
    edit(1, "set", values={controls["UNISON"]: 7, controls["UNISON_DETUNE"]: .5,
                           controls["UNISON_SPREAD"]: .7})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project")
    parser.add_argument("track", type=int)
    parser.add_argument("--wave", type=Path, default=BELL)
    parser.add_argument("--fx", action="store_true")
    args = parser.parse_args()
    build(args.project, args.track, args.wave, args.fx)
    print("Created two Polymer layers")
