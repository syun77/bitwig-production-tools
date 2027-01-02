"""Verified native master writes and full-range measurements."""

import math
from pathlib import Path
from typing import Optional

from .core import bounded, output, require, rollback, save, tool
from .mix import dynamics

CHAIN = ["EQ+", "Dynamics", "Tool", "Peak Limiter"]
NEUTRAL = {
    "EQ+": {f"TYPE{i}": 13 for i in range(1, 9)},
    "Dynamics": {"HIGH_RATIO": 0, "LOW_RATIO": 0, "OUTPUT_GAIN": 0, "INPUT_GAIN": 0},
    "Tool": {
        "WIDTH": 1,
        "AMPLITUDE": 0,
        "VOLUME": 1,
        "PAN": 0,
        "INVERT_LEFT": 0,
        "INVERT_RIGHT": 0,
        "PAN_SWAP": 0,
    },
    "Peak Limiter": {"CEILING": 0, "GAIN": 0},
}


def chain(ctx):
    return ctx.edit("master_chain_list")["devices"]


def settings(ctx, index):
    r = ctx.edit("master_device_parameters", device_index=index)
    return r["device_name"], {
        p["parameter"].removeprefix("CONTENTS/"): p["value"]
        for p in r["parameters"]
        if p["parameter"].startswith("CONTENTS/") or p["parameter"] == "DEVICE/ENABLED"
    }


def set_checked(ctx, index, name, values, expected):
    current, actual = settings(ctx, index)
    require(
        current == name and all(abs(actual[k] - x) < 1e-6 for k, x in expected.items()),
        "Conflicting master changes on " + name,
    )
    if all(abs(actual[k] - x) < 1e-7 for k, x in values.items()):
        return
    ctx.edit(
        "master_device_parameters",
        device_index=index,
        dry_run=False,
        values={(k if k == "DEVICE/ENABLED" else "CONTENTS/" + k): v for k, v in values.items()},
    )
    current, actual = settings(ctx, index)
    require(
        current == name and all(abs(actual[k] - x) < 1e-5 for k, x in values.items()),
        "Readback mismatch on " + name,
    )


def change(ctx, index, name, values, undo):
    current, state = settings(ctx, index)
    require(current == name, "Unexpected master device")
    old = {k: state[k] for k in values}
    if old != values:
        set_checked(ctx, index, name, values, old)
        undo.append(lambda: set_checked(ctx, index, name, old, values))
    return old


@tool()
def master_chain_template(
    ctx,
    project_name: str,
    style: str = "90s_trance",
    gain_db: float = 0,
    ceiling_db: float = -1.5,
    release_ms: float = 95,
    width_percent: float = 112,
    dry_run: bool = True,
):
    """Create a conservative 90s_trance chain on an empty master or configure the exact four-device chain. Gain defaults to zero."""
    require(style == "90s_trance", "Supported style: 90s_trance")
    previous = chain(ctx)
    require(not previous or previous == CHAIN, "Expected empty master or " + str(CHAIN))
    values = [
        {
            "TYPE1": 1,
            "FREQ1": 69 + 12 * math.log2(23 / 440),
            "Q1": math.log10(0.707),
            "TYPE2": 3,
            "FREQ2": 69 + 12 * math.log2(245 / 440),
            "GAIN2": -0.68,
            "Q2": math.log10(0.75),
            "TYPE3": 6,
            "FREQ3": 69 + 12 * math.log2(5700 / 440),
            "GAIN3": 1.15,
            "Q3": math.log10(0.71),
        },
        dynamics(-17.5, 1.47, 23.4, 123, 6, 1.15),
        {"WIDTH": bounded(width_percent, 0, 200) / 100},
        {
            "GAIN": bounded(gain_db, -36, 36),
            "CEILING": bounded(ceiling_db, -36, 0),
            "RELEASE": math.log10(bounded(release_ms, 10, 10000) / 1000),
        },
    ]
    if not dry_run:
        if not previous:
            ctx.edit("master_chain_create", devices=CHAIN, dry_run=False)
        require(chain(ctx) == CHAIN, "Check inserted chain")
        with rollback() as undo:
            for i, name in enumerate(CHAIN):
                change(ctx, i, name, values[i], undo)
    return {"create": not previous, "devices": CHAIN, "values": values, "dry_run": dry_run}


def bounce(ctx, path, start, end):
    ctx.edit(
        "arrangement_export_audio",
        mode="master",
        start_beat=start,
        end_beat=end,
        output_path=str(output(path)),
    )
    require(Path(path).stat().st_size > 44, "Empty export")


@tool()
def master_bypass_render(
    ctx, project_name: str, output_path: str, start_beat: float, end_beat: float, dry_run: bool = True
):
    """Temporarily neutralize supported master devices, render and restore. A zero-ceiling limiter still protects peaks above 0 dBFS."""
    devices = chain(ctx)
    controls = [settings(ctx, i)[1] for i in range(len(devices))]
    bypass = all("DEVICE/ENABLED" in row for row in controls)
    require(
        bypass or all(d in NEUTRAL for d in devices), "Unsupported master device, refusing partial bypass"
    )
    output(output_path)
    require(0 <= start_beat < end_beat, "Check beats")
    if not dry_run:
        with rollback(always=True) as undo:
            for i in reversed(range(len(devices))):
                d = devices[i]
                change(ctx, i, d, {"DEVICE/ENABLED": 0} if bypass else NEUTRAL[d], undo)
            bounce(ctx, output_path, start_beat, end_beat)
        require(chain(ctx) == devices, "Master chain changed")
    return {
        "mode": "bypass" if bypass else "neutral",
        "devices": devices,
        "output_path": output_path,
        "restored": not dry_run,
        "dry_run": dry_run,
    }


@tool()
def master_analyze_sections(ctx, project_name: str, ranges: Optional[list] = None):
    """Measure cue-delimited sections or explicit ranges. Return loudness gaps and peak warnings."""
    r = ctx.edit("mix_analyze_sections", **({"ranges": ranges} if ranges else {}))
    return r


def score(metrics, target, ceiling, lra_min, limits):
    deficit = max(0, lra_min - metrics["lra_lu"])
    excess = max(0, metrics["true_peak_dbtp"] - ceiling)
    error = target - metrics["integrated_lufs"]
    return {
        "error": error,
        "excess": excess,
        "lra_deficit": deficit,
        "penalty": abs(error) + 10 * excess + 2 * deficit + sum(limits),
    }


@tool()
def master_optimize(
    ctx,
    project_name: str,
    output_dir: str,
    start_beat: float,
    end_beat: float,
    target_lufs: float = -13.5,
    true_peak: float = -1.2,
    min_lra: float = 0,
    max_iterations: int = 3,
    tolerance_lu: float = 0.5,
    release_ms: Optional[float] = None,
    probes: Optional[list] = None,
    sections: Optional[list] = None,
    apply_best: bool = False,
    dry_run: bool = True,
):
    """Tune the final Peak Limiter. Probes and sections use start_beat,end_beat; sections also min_lufs,max_lufs. Keep WAVs and report. Restore unless apply_best and constraints pass."""
    devices = chain(ctx)
    require(devices and devices[-1] == "Peak Limiter", "Require final Peak Limiter")
    idx = len(devices) - 1
    name, state = settings(ctx, idx)
    original = {k: state[k] for k in ("GAIN", "CEILING", "RELEASE")}
    current = original.copy()
    require(0 <= start_beat < end_beat and len(probes or []) <= 12, "Check beat range or probe count")
    bounded(target_lufs, -40, -5)
    bounded(true_peak, -9, 0)
    bounded(max_iterations, 1, 6)
    if release_ms is not None:
        current["RELEASE"] = math.log10(bounded(release_ms, 10, 10000) / 1000)
    for r in (probes or []) + (sections or []):
        require(start_beat <= r["start_beat"] < r["end_beat"] <= end_beat, "Range outside master")
    root = output(output_dir, not dry_run)
    if dry_run:
        return {
            "initial": original,
            "target_lufs": target_lufs,
            "true_peak": true_peak,
            "iterations": max_iterations,
            "dry_run": True,
        }
    trials = []
    expected = original

    def update(next_values):
        nonlocal expected
        require(chain(ctx) == devices, "Master chain changed")
        set_checked(ctx, idx, name, next_values, expected)
        expected = next_values.copy()

    def analyze(path):
        return ctx.edit("master_analyze", wav_path=str(path))

    with rollback() as undo:
        undo.append(lambda: update(original))
        for step in range(max_iterations):
            update(current)
            peaks = []
            for j, r in enumerate(probes or []):
                p = root / f"probe-{step}-{j}.wav"
                bounce(ctx, p, r["start_beat"], r["end_beat"])
                peaks.append(analyze(p)["true_peak_dbtp"])
            if peaks and max(peaks) > true_peak:
                current["CEILING"] = max(-36, current["CEILING"] + true_peak - max(peaks) - 0.1)
                update(current)
            path = root / f"master-{step}.wav"
            bounce(ctx, path, start_beat, end_beat)
            metrics = analyze(path)
            sections_out = []
            penalties = []
            for j, row in enumerate(sections or []):
                p = root / f"section-{step}-{j}.wav"
                bounce(ctx, p, row["start_beat"], row["end_beat"])
                lu = analyze(p)["integrated_lufs"]
                sections_out.append(lu)
                penalties.append(max(0, row["min_lufs"] - lu, lu - row["max_lufs"]))
            rating = score(metrics, target_lufs, true_peak, min_lra, penalties)
            safe = not any(penalties) and not rating["excess"] and not rating["lra_deficit"]
            trial = dict(
                file=str(path),
                settings=current.copy(),
                metrics=metrics,
                probe_peaks=peaks,
                sections_lufs=sections_out,
                safe=safe,
                **rating,
            )
            save(root / f"iteration-{step}.json", trial)
            trials.append(trial)
            if safe and abs(rating["error"]) <= tolerance_lu:
                break
            current["GAIN"] = max(-36, min(36, current["GAIN"] + max(-8, min(8, rating["error"]))))
            if rating["excess"]:
                current["CEILING"] = max(-36, current["CEILING"] - rating["excess"] - 0.15)
        best = min(trials, key=lambda t: (not t["safe"], t["penalty"]))
        apply = apply_best and best["safe"] and abs(best["error"]) <= tolerance_lu
        update(best["settings"] if apply else original)
        report = {"best": best, "applied": apply, "trials": trials}
        save(root / "report.json", report)
        return report
