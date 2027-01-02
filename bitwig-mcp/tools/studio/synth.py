"""Native instruments. Resolve module controls on every read, including after a swap."""

import json
import math
from pathlib import Path
from typing import Optional

from .core import bounded, output, require, rollback, save, tool

READ = {
    "Polymer": "polymer_parameters",
    "Polysynth": "polysynth_patch",
    "FM-4": "fm4_patch",
    "Phase-4": "phase4_patch",
}
RECIPES = {
    "classic_offbeat_bass": ("Polymer", "Sawtooth", 200, 16, (1, 185, 22, 45)),
    "deep_sub": ("Polymer", "Sine", 175, 3, (3, 230, 78, 42)),
    "acid_303": ("Polymer", "Sawtooth", 325, 66, (1, 160, 10, 50)),
    "classic_supersaw": ("Polymer", "Swarm", 2300, 13, (10, 480, 73, 256)),
    "trance_anthem": ("Polysynth", 1400, 14, (1.8, 45, 72, 28)),
    "gated_pluck": ("Polysynth", 440, 22, (0.2, 32, 3, 21)),
    "analog_strings": ("Polysynth", 622, 13, (54, 62, 86, 54)),
    "dream_keys": ("FM-4", "keys"),
    "glass_bell": ("FM-4", "bells"),
    "metallic_percussion": ("FM-4", "spark"),
    "cosmic_sequence": ("Phase-4", 1244, 17, (2, 170, 8, 85)),
    "digital_choir": ("Phase-4", 659, 17, (520, 1600, 73, 1600)),
}


def inspect_synth(ctx, track, device):
    name = ctx.chain(track)[device]["name"]
    require(name in READ, "Select Polymer, Polysynth, FM-4 or Phase-4")
    state = ctx.call(READ[name], action="list", track_index=track, device_index=device)
    require(state["device_name"] == name, "Instrument changed")
    if name == "FM-4":
        state["matrix"] = ctx.call("fm4_matrix", track_index=track, device_index=device, action="list")[
            "cells"
        ]
    return state


def aliases(state):
    name = state["device_name"]
    if name == "Polymer":
        controls = {
            m["module"].split("/")[1]: m["controls"]
            for m in state["modules"]
            if m["module"].startswith("GRID/")
        }
        return {
            **{
                "amp." + k.lower(): controls.get("1", {}).get(k)
                for k in ("ATTACK", "DECAY", "SUSTAIN", "RELEASE")
            },
            "filter.cutoff": controls.get("4", {}).get("CUTOFF"),
            "filter.resonance": controls.get("4", {}).get("RESONANCE"),
        }
    poly = name == "Polysynth"
    paths = {
        "amp." + k.lower(): "CONTENTS/" + (k[0] if poly else "AEG_" + k)
        for k in ("ATTACK", "DECAY", "SUSTAIN", "RELEASE")
    }
    if name != "FM-4":
        paths.update(
            {
                "filter.cutoff": "CONTENTS/" + ("F1FREQ" if poly else "FILTER_FREQ"),
                "filter.resonance": "CONTENTS/" + ("F1RESO" if poly else "FILTER_RESO"),
            }
        )
    return paths


def initial(name):
    """Reset the main oscillator balance, filter and amp envelope without discarding modulators."""
    values = {}
    osc = None
    matrix = None
    if name == "FM-4":
        matrix = {}
        for i in range(1, 5):
            values.update(
                {
                    f"CONTENTS/OP{i}_{k}": v
                    for k, v in {
                        "RATIO": 1,
                        "MIX": 1 if i == 1 else 0,
                        "MOD": 0,
                        "ENABLE": 1,
                        "FREQ_OFFSET": 0,
                    }.items()
                }
            )
        values.update(
            {"CONTENTS/NOISE_MIX": 0, "CONTENTS/OUTPUT": 0.62, "CONTENTS/PAN": 0, "CONTENTS/PITCH": 0}
        )
    else:
        values.update({"filter.cutoff": 112, "filter.resonance": 0.08})
    if name == "Polymer":
        osc = "Sawtooth"
        values.update({"REMOTE/0/0/Osc/Sub": 0, "REMOTE/0/3/Oscs/Noise": 0, "REMOTE/3/4/Ctf Mod": 0})
    if name == "Polysynth":
        values.update(
            {
                "CONTENTS/" + k: v
                for k, v in {
                    "OSC1OCT": 2,
                    "OSC2OCT": 2,
                    "OSC1_SHAPE": 0,
                    "OSC2_SHAPE": 0,
                    "OSC1_UNISON_VOICES": 1,
                    "OSC2_UNISON_VOICES": 1,
                    "OSCMIX": 0,
                    "NOISE": 0,
                    "PITCH": 0,
                    "FEGDEPTH": 0,
                    "FILTER_TYPE": 0,
                }.items()
            }
        )
    if name == "Phase-4":
        values.update(
            {
                "CONTENTS/" + k: v
                for k, v in {
                    "SHAPE1": 0,
                    "SHAPE_AMOUNT_1": 0.5,
                    "NUMERATOR_1": 1,
                    "DENOMINATOR_1": 1,
                    "PM11": 0,
                    "PM21": 0,
                    "PM31": 0,
                    "PM41": 0,
                    "MIX_1": 1,
                    "MIX_2": 0,
                    "MIX_3": 0,
                    "MIX_4": 0,
                    "FILTER_TYPE": 0,
                }.items()
            }
        )
    times = (
        ("4 ms", "250 ms", 0.8, "120 ms") if name in ("Polymer", "Phase-4") else (0.01, 0.4, 0.8, 0.22)
    )
    values.update({"amp." + key: x for key, x in zip(("attack", "decay", "sustain", "release"), times)})
    return osc, values, matrix


def recipe(name, key):
    if key == "init":
        return initial(name)
    row = RECIPES[key]
    require(row[0] == name, f"{key} requires {row[0]}")
    values = {}
    matrix = {}
    osc = None
    if name == "FM-4":
        from fm4_voices import VOICES

        ratios, levels, depth, env, matrix, _ = VOICES["keys" if row[1] == "keys" else "bells"]
        if row[1] == "spark":
            ratios, env, matrix = (
                (1, 5.73, 2.41, 7.14),
                (0.001, 0.24, 0, 0.105),
                {"21": 0.78, "43": 0.65, "22": 0.18},
            )
        for i, (r, l, d) in enumerate(zip(ratios, levels, depth), 1):
            for k, v in {"RATIO": r, "MIX": l, "MOD": d, "ENABLE": 1, "FREQ_OFFSET": 0}.items():
                values[f"CONTENTS/OP{i}_{k}"] = v
        values.update(
            {"CONTENTS/AEG_" + k: v for k, v in zip(("ATTACK", "DECAY", "SUSTAIN", "RELEASE"), env)}
        )
        values["CONTENTS/OUTPUT"] = 0.62
        return osc, values, matrix
    f, res, env = row[-3:]
    if name == "Polymer":
        osc = row[1]
        values.update(
            {
                "REMOTE/0/0/Osc/Sub": "0 %",
                "REMOTE/0/4/High-pass": f"{[58, 21, 105, 150][list(RECIPES).index(key)]} Hz",
                "REMOTE/3/3/Keytrack": "12 %",
                "REMOTE/3/4/Ctf Mod": f"{[27, 0, 44, 14][list(RECIPES).index(key)]} st",
            }
        )
    if name == "Polysynth":
        pluck = key == "gated_pluck"
        values.update(
            {
                "CONTENTS/" + k: v
                for k, v in {
                    "OSC1OCT": 2,
                    "OSC2OCT": 3 if pluck else 2,
                    "OSCMIX": 0.43,
                    "OSC1_UNISON_VOICES": 2 if pluck else 3,
                    "OSC2_UNISON_VOICES": 2,
                    "OSC1_UNISON_SPREAD": 0.09,
                    "OSC1_SHAPE": -0.62 if pluck else 0,
                    "OSC2_SHAPE": 0 if key == "trance_anthem" else -0.62,
                    "FEGDEPTH": 41 if pluck else 22,
                    "FILTER_TYPE": 0,
                    "NOISE": 0,
                    "PITCH": 0,
                    "OUTPUT": 0.8,
                }.items()
            }
        )
    if name == "Phase-4":
        pad = key == "digital_choir"
        values.update(
            {
                "CONTENTS/" + k: v
                for k, v in {
                    "NUMERATOR_2": 2,
                    "NUMERATOR_3": 3,
                    "SHAPE1": 0,
                    "SHAPE_AMOUNT_1": 0.34 if pad else 0.57,
                    "PM31": 0.035 if pad else 0.08,
                    "PM21": 0.048 if pad else 0.17,
                    "FILTER_TYPE": 0,
                    "OUTPUT": 0.68,
                }.items()
            }
        )
    values.update({"filter.cutoff": 69 + 12 * math.log2(f / 440), "filter.resonance": res / 100})
    for k, x in zip(("attack", "decay", "sustain", "release"), env):
        values["amp." + k] = x / 100 if name == "Polysynth" or k == "sustain" else f"{x} ms"
    return osc, values, matrix


@tool()
def native_synth_inspect(ctx, project_name: str, track_index: int, device_index: int = 0):
    """Read native modules, matrix, controls, aliases and compatible initialization recipes."""
    state = inspect_synth(ctx, track_index, device_index)
    return dict(
        state,
        aliases=aliases(state),
        recipes=["init"] + [k for k, v in RECIPES.items() if v[0] == state["device_name"]],
    )


@tool("native_synth_set", "native_synth_initialize")
def program(
    ctx,
    project_name: str,
    track_index: int,
    device_index: int = 0,
    instrument: Optional[str] = None,
    recipe_name: Optional[str] = None,
    oscillator: Optional[dict] = None,
    filter: Optional[dict] = None,
    amp_envelope: Optional[dict] = None,
    values: Optional[dict] = None,
    dry_run: bool = True,
    backup_dir: Optional[str] = None,
):
    """Set exposed controls or initialize a recipe. Use oscillator.type, filter.cutoff_hz/resonance_percent and amp_envelope.attack_ms or attack_percent. Module changes need backup_dir."""
    state = inspect_synth(ctx, track_index, device_index)
    name = state["device_name"]
    require(not instrument or name == instrument, "Instrument mismatch")
    if ctx.name == "native_synth_initialize" and not recipe_name:
        recipe_name = "init"
    osc, edits, matrix = recipe(name, recipe_name) if recipe_name else (None, {}, None)
    if oscillator:
        require(set(oscillator) == {"type"} and name == "Polymer", "Specify Polymer oscillator.type")
        osc = oscillator["type"]
    for section, group in (("filter", filter), ("amp", amp_envelope)):
        for key, x in (group or {}).items():
            field, unit = key.rsplit("_", 1)
            path = section + "." + field
            require(path in aliases(state), "Unsupported field " + path)
            if unit == "hz" and field == "cutoff":
                edits[path] = 69 + 12 * math.log2(bounded(x, 1, 30000) / 440)
            elif unit == "percent" and field != "cutoff":
                edits[path] = bounded(x, 0, 100) / 100
            elif (
                unit == "ms"
                and name in ("Phase-4", "Polymer")
                and section == "amp"
                and field != "sustain"
            ):
                edits[path] = str(bounded(x, 0, 60000)) + " ms"
            else:
                raise ValueError(
                    "Unsupported unit. Inspect display_value and use *_percent for percentage envelopes"
                )
    edits.update(values or {})
    require(edits or osc, "No edits")
    loc = {"track_index": track_index, "device_index": device_index}

    def resolve(snapshot):
        table = {x["parameter"]: x for x in snapshot["parameters"]}
        paths = aliases(snapshot)
        resolved = {}
        for k, x in edits.items():
            p = paths.get(k, k)
            require(p in table and p not in resolved, "Missing or duplicate control: " + k)
            r = table[p]
            require(not r.get("automated"), "Automated: " + p)
            if not isinstance(x, str):
                bounded(x, r["minimum"], r["maximum"])
            resolved[p] = x
        return resolved, {p: table[p]["value"] for p in resolved}

    mapped, before = resolve(state)
    swap = None
    if osc:
        require(
            osc
            in {
                "Sine",
                "Sawtooth",
                "Swarm",
                "Triangle",
                "Union",
                "Wavetable",
                "Scrawl",
                "Phase-1",
                "Pulse",
            },
            "Unknown Polymer oscillator",
        )
        (current,) = [m["module"] for m in state["modules"] if m["module"].startswith("GRID/14/")]
        if current.split("/")[-1] != osc:
            swap = current
    plan = {
        "instrument": name,
        "recipe": recipe_name,
        "values": mapped,
        "before": before,
        "swap_from": swap,
        "oscillator": osc,
        "matrix": matrix,
        "dry_run": dry_run,
    }
    if dry_run:
        return plan
    require(
        not swap or backup_dir,
        "Provide a new backup_dir for a module swap. Restore the saved chain to an empty track if needed",
    )
    if backup_dir:
        ctx.edit("device_chain_save", track_index=track_index, directory=str(output(backup_dir)))

    def apply(v):
        r = ctx.edit(READ[name], action="set", values=v, **loc)
        require(r.get("verified"), "Unverified settings")

    def cell(src, dst, amt):
        ctx.edit("fm4_matrix", action="set", source=src, destination=dst, amount=amt, **loc)

    with rollback() as undo:
        if swap:
            ctx.edit("polymer_patch", action="swap", source=swap, target=osc, **loc)
            state = inspect_synth(ctx, track_index, device_index)
            mapped, before = resolve(state)
        if mapped:
            require(
                resolve(inspect_synth(ctx, track_index, device_index))[1] == before,
                "Controls changed before write",
            )
            apply(mapped)
            applied = resolve(inspect_synth(ctx, track_index, device_index))[1]

            def revert():
                require(
                    resolve(inspect_synth(ctx, track_index, device_index))[1] == applied,
                    "Controls changed after write",
                )
                apply(before)

            undo.append(revert)
        if matrix is not None:
            for x in state["matrix"]:
                src, dst = x["source"], x["destination"]
                amt = matrix.get(src.removeprefix("OP") + str(dst), 0)
                if abs(x["amount"] - amt) > 1e-6:
                    cell(src, dst, amt)
                    undo.append(lambda x=x: cell(x["source"], x["destination"], x["amount"]))
            check = inspect_synth(ctx, track_index, device_index)
            require(
                all(
                    abs(
                        x["amount"]
                        - matrix.get(x["source"].removeprefix("OP") + str(x["destination"]), 0)
                    )
                    < 1e-6
                    for x in check["matrix"]
                ),
                "Matrix verification failed",
            )
    return dict(plan, backup_dir=backup_dir, values=mapped)


@tool()
def native_synth_validate(
    ctx,
    project_name: Optional[str] = None,
    track_index: Optional[int] = None,
    wav_path: Optional[str] = None,
    expected_pitch: Optional[int] = None,
    gate_seconds: Optional[float] = None,
    role: Optional[str] = None,
    end_beat: float = 8,
    tolerance_cents: float = 35,
):
    """Validate rendered pitch, envelope, stereo and level. Use an existing single note or WAV and expected_pitch."""
    args = {
        "tolerance_cents": tolerance_cents,
        "end_beat": end_beat,
        "role": role,
        "gate_seconds": gate_seconds,
    }
    if wav_path:
        require(expected_pitch is not None and track_index is None, "Provide expected_pitch and WAV only")
        args.pop("end_beat")
        return ctx.call(
            "synth_validate_sound",
            wav_path=wav_path,
            expected_pitch=expected_pitch,
            **{k: v for k, v in args.items() if v is not None},
        )
    else:
        args.update(track_index=track_index, test_note=expected_pitch)
    return ctx.edit("synth_validate_sound", **{k: v for k, v in args.items() if v is not None})


@tool()
def native_synth_compare(
    ctx, project_name: str, track_index: int, other_track_index: int, device_index: int = 0
):
    """Compare exposed native settings and modulation routes on two tracks."""
    a, b = [inspect_synth(ctx, i, device_index) for i in (track_index, other_track_index)]

    def flatten(s):
        return {
            **{x["parameter"]: x["value"] for x in s["parameters"]},
            **{k: s.get(k) for k in ("device_name", "matrix", "routes", "voices", "polyphony")},
        }

    x, y = flatten(a), flatten(b)
    return {k: [x.get(k), y.get(k)] for k in sorted(x.keys() | y.keys()) if x.get(k) != y.get(k)}


@tool("native_synth_bank_save", "native_synth_bank_restore")
def bank(ctx, project_name: str, tracks: list, directory: str, dry_run: bool = True):
    """Save native chains including FX or restore a trusted bank in order to empty chains."""
    root = Path(directory)
    require(
        tracks and len(set(tracks)) == len(tracks) and all(type(i) is int and i >= 0 for i in tracks),
        "Expected distinct tracks",
    )
    restoring = ctx.name.endswith("restore")
    if restoring:
        slots = json.loads((root / "native-bank.json").read_text())
        require(
            len(slots) == len(tracks) and all(x in READ for x in slots), "Unexpected bank size or synth"
        )
        for n, i in enumerate(tracks):
            require(
                not ctx.chain(i) and (root / str(n) / "chain.json").is_file(),
                "Check bank and empty targets",
            )
    else:
        slots = [inspect_synth(ctx, i, 0)["device_name"] for i in tracks]
        output(directory, not dry_run)
    done = []
    if not dry_run:
        for n, i in enumerate(tracks):
            try:
                ctx.edit(
                    "device_chain_restore" if restoring else "device_chain_save",
                    track_index=i,
                    directory=str(root / str(n)),
                )
                if restoring:
                    require(
                        inspect_synth(ctx, i, 0)["device_name"] == slots[n], "Unexpected restored synth"
                    )
                done.append(i)
            except Exception as e:
                raise RuntimeError(f"Completed {done}. Inspect track {i} before retry: {e}") from e
        if not restoring:
            save(root / "native-bank.json", slots)
    return {"slots": slots, "completed": done, "dry_run": dry_run}
