"""Build a synthesis study on a selected empty instrument track, without playback or saving."""
import argparse
import time

from check_synth import call


def controls(state, module, **values):
    row, = [m for m in state["modules"] if m["module"] == module]
    return {row["controls"][key]: value for key, value in values.items()}


def contents(**values):
    return {"CONTENTS/" + key: value for key, value in values.items()}


def bass_motion(edit, style):
    """Use live control paths because remote page numbers change with the patch."""
    module = edit("phase4", "modulator", source="random", target="append")["module"]
    state = edit("phase4")
    values = controls(state, module, TIMEBASE="Half note", RATE=0, SMOOTH=.82, BIPOLAR=1, AMOUNT=1)
    edit("phase4", "set", values=values)
    edit("phase4", "route", source=module+"/RANDOM",
         target="CONTENTS/SHAPE_AMOUNT_2" if style == "reese" else "CONTENTS/PM21", amount=.14)
    if style == "donk":
        edit("phase4", "route", source="CONTENTS/FEG", target="CONTENTS/PM32", amount=.28)


def stack_study(edit, where, kind):
    """Set output before adding voices. Use a dedicated Stack Spread for each destination."""
    peaks = kind == "peaks"
    call("phase4_insert", **where)
    edit("phase4", "set", values=contents(
        OUTPUT=.56 if peaks else .48, PM31=0, PM21=0 if peaks else .48,
        SHAPE1=0, SHAPE_AMOUNT_1=.92, NUMERATOR_2=1, DENOMINATOR_2=1,
        SHAPE2=4, MIX_2=0, FILTER_TYPE=12 if peaks else 0,
        FILTER_FREQ=79 if peaks else 86, FILTER_RESO=.48 if peaks else .18,
        FCFM2=0 if peaks else "420 Hz", AEG_RELEASE="280 ms"))
    spread = edit("phase4", "modulator", source="stack_spread", target="append")["module"]
    target = "CONTENTS/FILTER_FREQ" if peaks else "CONTENTS/NUMERATOR_2"
    offsets = [-18, -9, 0, 8, 15] if peaks else [0, 1, 2, 3, 4]
    result = call("phase4_stack", **where, device_index=0, action="apply", module=spread,
                  target=target, offsets=offsets)
    if not result["verified"]:
        raise RuntimeError("Check Stack Spread settings")
    if peaks:
        macro = edit("phase4", "modulator", source="macro", target="append")["module"]
        state = edit("phase4")
        edit("phase4", "set", values=controls(state, macro, VALUE=.4))
        for i, amount in enumerate([.55, -.25, .38, -.45, .16], 1):
            path, = controls(state, spread, **{f"VOICE_STACK_MAP_{i}": 0})
            edit("phase4", "route", source=macro+"/SOURCE", target=path, amount=amount)


def build(project, track, kind):
    if kind not in ("fm", "phase", "grid", "layer", "reese", "donk", "peaks", "harmonics"):
        raise ValueError("Unknown study")
    snapshot = call("project_snapshot")
    tracks = call("list_tracks")
    if not any(t["index"] == track and t["type"] == "instrument" and t["is_selected"] for t in tracks):
        raise RuntimeError("Select the target instrument track")
    if (snapshot["project_name"] != project or not snapshot["audio_engine_active"]
            or any(snapshot["transport"][k] for k in ("playing", "recording"))
            or call("device_chain_list", track_index=track)["devices"]):
        raise RuntimeError("Check project, engine, transport and empty track")
    where = dict(project_name=project, track_index=track)
    at = dict(track_index=track, device_index=0)

    def edit(tool, action="list", **args):
        result = call(tool + "_patch", **at, action=action,
                      **({} if action == "list" else {"project_name": project}), **args)
        if action != "list" and not result["verified"]:
            raise RuntimeError(f"Unverified {tool} {action}")
        return result

    def nested(component, name):
        devices = call("plugin_inventory", query=name, format="bitwig")["devices"]
        uid, = [d["id"] for d in devices if d["name"] == name]
        call("device_nested_insert", **where, parent_device_index=0, component=component,
             position="end", device_uuid=uid)

    def modulator(name):
        call("device_modulators", **where, device_index=0, action="insert", modulator=name)
        time.sleep(.25)

    if kind in ("peaks", "harmonics"):
        return stack_study(edit, where, kind)
    if kind == "fm":
        call("fm4_insert", **where)
        for _ in range(2):
            modulator("adsr")
        for component, name in [("NOTE_FX", "Note Transpose"), ("NOTE_FX", "Note Repeats"),
                                ("FX", "Filter"), ("FX", "Delay+")]:
            nested(component, name)
        state = edit("fm4")
        values = contents(OUTPUT=.58, AEG_ATTACK=.001, AEG_DECAY=.19, AEG_SUSTAIN=.56, AEG_RELEASE=.08)
        for i, depth in enumerate([.01, .43, .09, 0], 1):
            for k, v in dict(MIX=int(i == 1), MOD=depth, ENABLE=1, RATIO=4*i).items():
                values[f"CONTENTS/OP{i}_{k}"] = v
        for i, env in enumerate([(.001, .024, 0, .02), (.026, .15, .72, .05)], 2):
            values.update(controls(state, f"MOD/{i}/ADSR", ATTACK=env[0], DECAY=env[1],
                                   SUSTAIN=env[2], RELEASE=env[3], DEPTH=1))
        for name, params in [("Note Transpose", dict(OCTAVES=1)),
                             ("Note Repeats", dict(MODE=2, TIMEBASE=7, FILL=.62, ROTATE=.1)),
                             ("Filter", dict(CUTOFF=65, RESONANCE=.22)), ("Delay+", dict(MIX=.17))]:
            path, = [m["module"] for m in state["modules"] if m["module"].endswith("/" + name)]
            prefix = path.rsplit("/", 1)[0] + "/"
            values.update({prefix+k: v for k, v in contents(**params).items()})
            if name == "Filter":
                cutoff = prefix + "CONTENTS/CUTOFF"
        edit("fm4", "set", values=values)
        matrix = {("OP1", 1): 1, ("OP2", 1): .4, ("OP3", 2): .35}
        for cell in call("fm4_matrix", **at, action="list")["cells"]:
            key = cell["source"], cell["destination"]
            depth = matrix.get(key, 0)
            if abs(depth - cell["amount"]) > 1e-6:
                call("fm4_matrix", **at, project_name=project, action="set",
                     source=key[0], destination=key[1], amount=depth)
        for src, dst, amount in [("MOD/2/ADSR/EG", "CONTENTS/OP1_MOD", .97),
                                 ("MOD/3/ADSR/EG", "CONTENTS/OP3_MOD", .58),
                                 ("MOD/3/ADSR/EG", "CONTENTS/OP2_RATIO", -3),
                                 ("CONTENTS/AEG", cutoff, .32)]:
            edit("fm4", "route", source=src, target=dst, amount=amount)
        return
    if kind in ("reese", "donk"):
        call("phase4_insert", **where)
        result = call("phase4_bass", **where, device_index=0, action="apply", style=kind)
        if not result["verified"]:
            raise RuntimeError("Check Phase-4 bass settings")
        bass_motion(edit, kind)
        return
    if kind == "phase":
        call("phase4_insert", **where)
        edit("phase4", "set", values=contents(
            NUMERATOR_2=3, DENOMINATOR_2=2, FORMANT1=2, SHAPE1=2, SHAPE2=1, SHAPE3=3,
            SHAPE_AMOUNT_1=.42, SHAPE_AMOUNT_2=.32, PM21=.56, PM32=.45, PM31=.09,
            FILTER_FREQ=86, FILTER_RESO=.21, FCFM2="520 Hz", GLOBAL_MODULATION=.85,
            GLOBAL_SHAPE=.66, OUTPUT=.56, AEG_RELEASE=.45))
        return

    layer = kind == "layer"
    call("device_insert", **where, format="bitwig", name="Instrument Layer" if layer else "Poly Grid")
    time.sleep(.35)
    if layer:
        for i, name in enumerate(["Poly Grid", "Phase-4"]):
            edit("grid", "layer", "reese", "donk", "peaks", "harmonics", target=str(i))
            nested(f"LAYER/{i}", name)
        nested("LAYER/0", "Tool")
        nested("FX", "Reverb")
        for slot, i, values in [("LAYER/0", 1, contents(VOLUME=0)), ("FX", 0, contents(MIX=.24))]:
            call("device_nested_parameters", **where, parent_device_index=0, component=slot,
                 device_index=i, action="set", values=values)
        for _ in range(2):
            modulator("macro")
    units = ["Wavetable"] + (["Attenuate"] if layer else ["Phase-1", "XP"])
    paths = [edit("grid", "add", source=name, target=f"{i*6},4")["module"]
             for i, name in enumerate(units)]
    state = edit("grid")
    env, = [m["module"] for m in state["modules"] if m["module"].endswith("/ADSR")
            and m["module"].startswith("GRID/")]

    def cable(src, dst, port="IN"):
        edit("grid", "connect", source=src+"/out/OUT", target=dst+"/in/"+port)

    wave, osc = paths[:2]
    if not layer:
        xp = paths[2]
        cable(wave, osc, "PHASE_IN")
        cable(wave, xp, "MOD_IN")
        cable(osc, xp)
        cable(xp, env)
        edit("grid", "set", values={
            "CONTENTS/OUTPUT": "-20 dB",
            **controls(state, wave, TABLE_INDEX=.42, NUMERATOR=2),
            **controls(state, osc, PHASE_MOD=.45, FORMANT=2, TIMBRE=.36, ALGORITHM=2),
            **controls(state, xp, CUTOFF_MOD=.3, CUTOFF=83, RESONANCE=.2)})
        return
    cable(wave, osc)
    cable(osc, env)
    for i, (module, key, depth) in enumerate([(wave, "TABLE_INDEX", .78), (osc, "VALUE", .55)]):
        target, = controls(state, module, **{key: 0})
        edit("grid", "route", source=f"LAYER/MOD/{i}/Macro/SOURCE", target=target, amount=depth)
    edit("grid", "set", values={**controls(state, osc, VALUE=.28), "LAYER/MOD/0/Macro/VALUE": .55,
                                "LAYER/MOD/1/Macro/VALUE": .65})
    audio = edit("phase4", "modulator", source="audio_rate", target="append")["module"]
    edit("phase4", "audio_rate", source="Poly Grid", target=audio)
    edit("phase4", "set", values=contents(OUTPUT=.60, SHAPE1=4, PM31=0, PM41=0,
                                          AEG_ATTACK="250 ms", AEG_RELEASE="850 ms"))
    edit("phase4", "route", source=audio+"/MODSOURCE", target="CONTENTS/PHASE_1", amount=160)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project")
    parser.add_argument("track", type=int)
    parser.add_argument("kind", choices=["fm", "phase", "grid", "layer", "reese", "donk", "peaks", "harmonics"])
    build(**vars(parser.parse_args()))
