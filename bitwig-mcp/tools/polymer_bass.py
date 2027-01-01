"""Build a moving wavetable bass on a selected empty instrument track. No playback or save."""
import argparse
import json
from pathlib import Path
import time

from check_synth import call


def unique(rows, description):
    if len(rows) != 1:
        raise RuntimeError(f"Expected one {description}, got {len(rows)}")
    return rows[0]


def module(state, name):
    return unique([m for m in state["modules"] if m["module"].endswith("/" + name)], name)


def program(state, write, read):
    osc = module(state, "Wavetable")["controls"]
    xp = module(state, "XP")["controls"]
    macro = module(state, "Macro")["controls"]
    random = module(state, "Random")["controls"]
    mode = unique([p for p in state["parameters"] if p["parameter"] == xp["FILTER_TYPE"]], "XP mode")
    notch = unique([int(k) for k, v in mode["labels"].items() if v == "Notch"], "Notch")
    values = {
        "CONTENTS/OUTPUT": "-12 dB", osc["TABLE_INDEX"]: "32 %", osc["PHASE_MOD"]: "8 %",
        osc["UNISON"]: 3, osc["UNISON_SPREAD"]: "22 %", xp["FILTER_TYPE"]: notch,
        xp["CUTOFF"]: "530 Hz", xp["RESONANCE"]: "45 %", random["AMOUNT"]: 0,
        random["RATE"]: -0.5, random["TIMEBASE"]: 0, random["SMOOTH"]: "60 %",
        macro["VALUE"]: 0.65,
    }
    write("polymer_parameters", action="set", values=values)
    routes = [("Macro/SOURCE", random["AMOUNT"], 0.8),
              ("Random/RANDOM", osc["PHASE_MOD"], 0.15),
              ("Random/RANDOM", osc["TABLE_INDEX"], 0.22)]
    expected = {}
    for suffix, target, amount in routes:
        source = unique([s for s in state["sources"] if s.endswith("/" + suffix)], suffix)
        write("polymer_patch", action="route", source=source, target=target, amount=amount)
        expected[source, target] = amount
    actual = {(r["source"], r["target"]): r["amount"] for r in read()["routes"] if r["enabled"]}
    if any(abs(actual.get(k, 9) - v) > 1e-6 for k, v in expected.items()):
        raise RuntimeError("Modulation readback mismatch")
    return macro["VALUE"]


BANDS = [
    ("LOW_CHAIN", "Tool", {"WIDTH": 0}),
    ("MID_CHAIN", "Distortion", {"DRIVE": 12, "PRE_EQ_GAIN": 4, "LEVEL": -6, "MIX": 0.4}),
    ("HIGH_CHAIN", "Amp", {"DRIVE": 12, "MIX": 0.3}),
    ("HIGH_CHAIN", "Reverb", {"MIX": 0.12}),
]


def configure_fx(project, track):
    location = dict(project_name=project, track_index=track)
    call("device_insert", **location, format="bitwig", name="Multiband FX-3")
    devices = call("device_chain_list", track_index=track)["devices"]
    if [d["name"] for d in devices] != ["Polymer", "Multiband FX-3"]:
        raise RuntimeError("Chain changed before FX setup")
    call("native_device_parameters", **location, device_index=1, action="set",
         values={"CONTENTS/LOW_MID_SPLIT": "140 Hz", "CONTENTS/MID_HIGH_SPLIT": "2.8 kHz"})
    for component, name, settings in BANDS:
        slot = dict(parent_device_index=1, component=component)
        current = call("device_chain_list", track_index=track)["devices"][1]["chains"]
        band = unique([c for c in current if c["component"] == component], component)
        matches = [d for d in band["devices"] if d["name"] == name]
        if matches:
            index = unique(matches, name)["device_index"]
        else:
            items = call("plugin_inventory", query=name, format="bitwig")["devices"]
            uid = unique([d for d in items if d["name"] == name], name)["id"]
            index = call("device_nested_insert", **location, **slot, position="end", device_uuid=uid)["device_index"]
        call("device_nested_parameters", **location, **slot, device_index=index, action="set",
             values={"CONTENTS/" + k: v for k, v in settings.items()})


def build(project, track, wave=None, fx=False):
    if wave and (not wave.is_file() or wave.suffix.lower() not in {".wt", ".wav"}
                 or not 0 < wave.stat().st_size <= 64 * 1024 * 1024):
        raise ValueError("Select a local wavetable file (.wt or .wav)")
    state = call("project_snapshot")
    if state["project_name"] != project or not state["audio_engine_active"] or any(
            state["transport"][k] for k in ("playing", "recording")):
        raise RuntimeError("Check project name and stop transport with the engine active")
    location = dict(project_name=project, track_index=track)
    device = dict(track_index=track, device_index=0)

    def read():
        return call("polymer_parameters", **device, action="list")

    def write(tool, **args):
        return call(tool, **device, project_name=project, **args)

    call("polymer_insert", **location)
    for target in ("Wavetable", "XP"):
        choice = unique([m for m in read()["modules"] if target in m.get("choices", [])], target)
        write("polymer_patch", action="swap", source=choice["module"], target=target)
    if wave:
        write("polymer_patch", action="wavetable", source=module(read(), "Wavetable")["module"],
              target=str(wave.resolve()))
    for name in ("Macro", "Random"):
        write("device_modulators", action="insert", modulator=name.lower())
        for _ in range(25):
            if any(m["module"].endswith("/" + name) for m in read()["modules"]):
                break
            time.sleep(0.1)
        else:
            raise RuntimeError(f"Inspect {name} insertion before retrying")
    macro = program(read(), write, read)
    if fx:
        configure_fx(project, track)
    return {"macro": macro, "wavetable": module(read(), "Wavetable").get("wavetable"), "fx": fx}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project")
    parser.add_argument("track", type=int)
    parser.add_argument("--wavetable", type=Path)
    parser.add_argument("--fx", action="store_true")
    args = parser.parse_args()
    print(json.dumps(build(args.project, args.track, args.wavetable, args.fx), ensure_ascii=False))
