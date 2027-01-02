"""Pad isolation, Dynamics units, band analysis and guarded mix proposals."""

import array
import cmath
import math
import subprocess
import tempfile
from pathlib import Path
from typing import Optional

from .core import bounded, output, require, rollback, tool

EDGES = [20, 40, 60, 90, 150, 250, 400, 800, 1500, 3000, 5000, 8000, 16000, 22050]


def fft(samples):
    n = len(samples)
    if n == 1:
        return samples
    even, odd = fft(samples[::2]), fft(samples[1::2])
    terms = [cmath.rect(1, -2 * math.pi * i / n) * x for i, x in enumerate(odd)]
    return [a + b for a, b in zip(even, terms)] + [a - b for a, b in zip(even, terms)]


def pcm(path, low=False, seconds=30):
    path = Path(path)
    require(
        path.is_absolute() and path.suffix.lower() == ".wav" and path.is_file(),
        "Supply an absolute WAV path",
    )
    cmd = [
        "ffmpeg",
        "-nostdin",
        "-v",
        "error",
        "-protocol_whitelist",
        "file",
        "-f",
        "wav",
        "-i",
        str(path),
        "-t",
        str(seconds),
    ]
    if low:
        cmd += ["-af", "lowpass=f=150,lowpass=f=150"]
    raw = subprocess.check_output(cmd + ["-ar", "44100", "-ac", "1", "-f", "f32le", "-"])
    x = array.array("f", raw)
    require(len(x) > 0 and all(math.isfinite(v) for v in x), "Missing or invalid audio")
    return x


@tool()
def mix_spectrum(ctx, wav_path: str, seconds: float = 30, windows: int = 20):
    """Hann FFT estimates for 13 bands, sampled across the first seconds (up to 120)."""
    x = pcm(wav_path, seconds=bounded(seconds, 0.01, 120))
    n = 8192
    count = min(bounded(windows, 1, 64), max(1, len(x) // n))
    energy = [0.0] * (n // 2)
    window = [0.5 - 0.5 * math.cos(2 * math.pi * i / n) for i in range(n)]
    for k in range(count):
        start = max(0, (len(x) - n) * k // max(1, count - 1))
        spec = fft([window[i] * x[start + i] if start + i < len(x) else 0 for i in range(n)])
        for i in range(len(energy)):
            energy[i] += abs(spec[i]) ** 2
    edges = [math.ceil(f * n / 44100) for f in EDGES]
    bands = [sum(energy[edges[i] : edges[i + 1]]) for i in range(len(edges) - 1)]
    total = sum(bands)
    return {
        "edges_hz": EDGES,
        "ratios": [v / total if total else 0 for v in bands],
        "windows": count,
        "dominant_hz": energy.index(max(energy)) * 44100 / n if total else None,
    }


def dynamics(threshold_db=-18, ratio=2, attack_ms=12, release_ms=125, knee_db=6, makeup_db=0):
    return {
        "HIGH_THRESHOLD": bounded(threshold_db, -60, 0),
        "HIGH_RATIO": 1 - 1 / bounded(ratio, 1, 100),
        "ATTACK": math.log10(bounded(attack_ms, 0.1, 100) / 1000),
        "RELEASE": math.log10(bounded(release_ms, 1, 2000) / 1000),
        "HIGH_KNEE": bounded(knee_db, 0, 24),
        "OUTPUT_GAIN": bounded(makeup_db, -24, 24),
    }


@tool()
def compressor_set(
    ctx,
    project_name: str,
    device_index: int,
    track_index: Optional[int] = None,
    master: bool = False,
    threshold_db: float = -18,
    ratio: float = 2,
    attack_ms: float = 12,
    release_ms: float = 125,
    knee_db: float = 6,
    makeup_db: float = 0,
    dry_run: bool = True,
):
    """Set Bitwig Dynamics using milliseconds, dB and ratio. Select a track or master=true."""
    require(master == (track_index is None), "Select track_index or master")
    v = dynamics(threshold_db, ratio, attack_ms, release_ms, knee_db, makeup_db)
    loc = {"master": True} if master else {"track_index": track_index}
    return ctx.edit(
        "effect_set", device_name="Dynamics", device_index=device_index, values=v, dry_run=dry_run, **loc
    )


def drum(ctx, track, device):
    state = ctx.call("drum_machine", track_index=track, device_index=device, action="list")
    return {r["note"]: r for r in state["pads"]}


def pad_switch(ctx, track, device, note, key, value, expected):
    state = drum(ctx, track, device)[note]
    require(abs(state[key] - expected) < 1e-5, "Pad changed during operation")
    ctx.edit(
        "drum_machine",
        action="set_pad",
        track_index=track,
        device_index=device,
        note=note,
        control=key,
        value=value,
    )
    require(abs(drum(ctx, track, device)[note][key] - value) < 1e-5, "Pad readback failed")


def isolate(ctx, track, device, note, lo, hi, path):
    pads = drum(ctx, track, device)
    require(note in pads and pads[note]["active"], "Select an active, occupied pad")
    with rollback(always=True) as undo:
        for n, row in pads.items():
            for key, val in (("solo", False), ("mute", n != note)):
                if row[key] != val:
                    pad_switch(ctx, track, device, n, key, val, row[key])
                    undo.append(
                        lambda n=n, key=key, val=val: pad_switch(ctx, track, device, n, key, not val, val)
                    )
        ctx.edit("track_render", track_index=track, start_beat=lo, end_beat=hi, output_path=str(path))
    require(pads == drum(ctx, track, device), "Check pad restoration")


@tool("drum_pad_render", "drum_pad_analyze")
def pad_audio(
    ctx,
    project_name: str,
    track_index: int,
    note: int,
    start_beat: float,
    end_beat: float,
    device_index: int = 0,
    output_path: Optional[str] = None,
    dry_run: bool = True,
):
    """Temporarily isolate a pad, render through the track and restore mute/solo. Render requires output_path."""
    if ctx.name == "drum_pad_render":
        require(output_path, "Supply output_path")
    if output_path:
        output(output_path)
    state = drum(ctx, track_index, device_index)[note]
    require(0 <= start_beat < end_beat, "Invalid beats")
    if dry_run:
        return {"pad": state, "dry_run": True}
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(output_path) if output_path else Path(tmp) / "pad.wav"
        isolate(ctx, track_index, device_index, note, start_beat, end_beat, path)
        return {
            "output_path": output_path,
            "analysis": ctx.call("track_analyze", wav_path=str(path)),
            "restored": True,
        }


@tool()
def drum_pad_send(
    ctx,
    project_name: str,
    track_index: int,
    note: int,
    send_index: int,
    value: float,
    device_index: int = 0,
    dry_run: bool = True,
):
    """Edit an exposed pad send, normalized 0..1. Unavailable sends are rejected."""
    key = f"send/{send_index}"
    row = drum(ctx, track_index, device_index)[note]
    require(key in row, "Send not available on this bank")
    bounded(value, 0, 1)
    if not dry_run:
        pad_switch(ctx, track_index, device_index, note, key, value, row[key])
    return {"before": row[key], "value": value, "dry_run": dry_run}


@tool()
def drum_pad_balance(
    ctx, project_name: str, track_index: int, volumes: dict, device_index: int = 0, dry_run: bool = True
):
    """Set a kit from a map of MIDI note numbers to normalized volumes, with conflict-checked rollback."""
    old = drum(ctx, track_index, device_index)
    changes = {int(k): bounded(v, 0, 1) for k, v in volumes.items()}
    require(changes.keys() <= old.keys(), "Missing pad")
    if not dry_run:
        with rollback() as undo:
            for n, v in changes.items():
                x = old[n]["volume"]
                pad_switch(ctx, track_index, device_index, n, "volume", v, x)
                undo.append(
                    lambda n=n, v=v, x=x: pad_switch(ctx, track_index, device_index, n, "volume", x, v)
                )
    return {"changes": changes, "dry_run": dry_run}


@tool("drum_pad_eq", "drum_pad_compressor")
def pad_fx(
    ctx,
    project_name: str,
    track_index: int,
    note: int,
    device_index: int = 0,
    bands: Optional[list] = None,
    compression: Optional[dict] = None,
    dry_run: bool = True,
):
    """Append or edit one pad EQ+ (bell bands with frequency_hz, gain_db, q) or Dynamics (compression object)."""
    name = "Dynamics" if ctx.name.endswith("compressor") else "EQ+"
    (uid,) = [
        d["id"]
        for d in ctx.call("plugin_inventory", format="bitwig", query=name)["devices"]
        if d["name"] == name
    ]
    (children,) = [
        ch["devices"]
        for ch in ctx.chain(track_index)[device_index]["chains"]
        if ch.get("midi_note") == note
    ]
    indices = [j for j, d in enumerate(children) if d["name"] == name]
    require(len(indices) <= 1, "Ambiguous pad FX")
    if name == "Dynamics":
        values = dynamics(**(compression or {}))
    else:
        require(bands and len(bands) <= 8, "Expected 1..8 bells")
        values = {}
        for j, r in enumerate(bands, 1):
            values["TYPE" + str(j)] = 3
            values["FREQ" + str(j)] = 69 + 12 * math.log2(bounded(r["frequency_hz"], 22, 19000) / 440)
            values["Q" + str(j)] = math.log10(bounded(r.get("q", 1), 0.1, 20))
            values["GAIN" + str(j)] = bounded(r["gain_db"], -24, 24)
    loc = {
        "track_index": track_index,
        "parent_device_index": device_index,
        "component": "PAD/" + str(note),
    }
    values = {"CONTENTS/" + k: v for k, v in values.items()}
    if dry_run:
        return {"device": name, "insert": not indices, "values": values, "dry_run": True}
    j = (
        indices[0]
        if indices
        else ctx.edit("device_nested_insert", **loc, position="end", device_uuid=uid)["device_index"]
    )
    loc["device_index"] = j
    state = ctx.call("device_nested_parameters", action="list", **loc)
    require(state["device_uuid"] == uid, "Unexpected pad effect")
    return ctx.edit("device_nested_parameters", **loc, action="set", values=values)


def low_stats(x, y):
    require(len(x) == len(y) and len(x) > 0, "Use aligned audio")
    xx = sum(t * t for t in x)
    yy = sum(t * t for t in y)
    require(xx * yy > 0, "Silent kick or bass")
    xy = sum(a * b for a, b in zip(x, y))

    def frames(z):
        return [sum(v * v for v in z[i : i + 441]) for i in range(0, len(z), 441)]

    a, b = frames(x), frames(y)
    ax, by = max(a) * 0.01, max(b) * 0.01
    overlap = sum(u > ax and v > by for u, v in zip(a, b))
    peak = a.index(max(a))
    decay = next((j for j in range(peak + 1, len(a)) if a[j] <= ax), None)
    return {
        "correlation": xy / math.sqrt(xx * yy),
        "overlap_seconds": overlap * 0.01,
        "kick_decay_ms": (decay - peak) * 10 if decay else None,
        "sum_change_db": 10 * math.log10(max(1e-12, (xx + yy + 2 * xy) / (xx + yy))),
        "suggested_ratio": 2 if overlap > len(a) * 0.2 else 1,
    }


@tool()
def mix_analyze_low_end(
    ctx,
    project_name: str,
    kick_track: int,
    bass_tracks: list,
    start_beat: float,
    end_beat: float,
    kick_note: Optional[int] = None,
    device_index: int = 0,
    dry_run: bool = True,
):
    """Render a short range (up to 30 s), measure mono low-pass overlap and cancellation. kick_note isolates a Drum Machine pad."""
    seconds = (end_beat - start_beat) * 60 / ctx.guard()["transport"]["current_tempo"]
    require(
        0 < seconds <= 30
        and bass_tracks
        and kick_track not in bass_tracks
        and len(set(bass_tracks)) == len(bass_tracks),
        "Use distinct tracks and up to 30 seconds",
    )
    if dry_run:
        return {"seconds": seconds, "tracks": [kick_track] + bass_tracks, "dry_run": True}
    with tempfile.TemporaryDirectory() as tmp:
        waves = []
        metrics = {}
        for i in [kick_track] + bass_tracks:
            path = Path(tmp) / f"{int(i)}.wav"
            if i == kick_track and kick_note is not None:
                isolate(ctx, i, device_index, kick_note, start_beat, end_beat, path)
            else:
                ctx.edit(
                    "track_render",
                    track_index=i,
                    start_beat=start_beat,
                    end_beat=end_beat,
                    output_path=str(path),
                )
            metrics[i] = ctx.call("track_analyze", wav_path=str(path))
            waves.append(pcm(path, True))
        return {"tracks": metrics, "low_end": low_stats(waves[0], [sum(row) for row in zip(*waves[1:])])}


@tool()
def mix_plan(
    ctx,
    project_name: str,
    tracks: list,
    start_beat: float,
    end_beat: float,
    targets: Optional[dict] = None,
    max_change_db: float = 3,
    changes: Optional[list] = None,
):
    """Measure tracks. Supply per-track LUFS targets or explicit batch changes. Review plan_id before batch_apply, batch_ab or batch_revert."""
    measured = ctx.edit("mix_analyze", tracks=tracks, start_beat=start_beat, end_beat=end_beat)
    snapshot = ctx.edit("track_snapshot", tracks=tracks)
    edits = list(changes or [])
    cap = bounded(max_change_db, 0, 12)
    for r in snapshot["tracks"]:
        i = str(r["track_index"])
        if i in (targets or {}):
            delta = targets[i] - measured["tracks"][i]["integrated_lufs"]
            value = r["values"]["volume_db"] + min(cap, max(-cap, delta))
            edits.append({"track_index": int(i), "values": {"volume_db": min(value, 6)}})
    advice = []
    for i, r in measured["tracks"].items():
        bands = r.get("band_energy_ratios") or []
        if r.get("peak_dbfs") is not None and r["peak_dbfs"] > -1:
            advice.append({"track": i, "reason": "headroom", "suggested_gain_db": -3 - r["peak_dbfs"]})
        if len(bands) >= 2 and bands[1] > 0.75:
            advice.append({"track": i, "reason": "low_mid_concentration", "inspect_hz": [180, 800]})
        if r.get("phase_correlation") is not None and r["phase_correlation"] < 0:
            advice.append({"track": i, "reason": "check_mono_fold"})
    return {
        "analysis": measured,
        "advice": advice,
        "snapshot_id": snapshot["snapshot_id"],
        "changes": edits,
        "plan": ctx.edit("batch_plan", changes=edits) if edits else None,
    }


@tool()
def mix_transaction(
    ctx,
    project_name: str,
    changes: list,
    start_beat: float,
    end_beat: float,
    dry_run: bool = True,
    restore_after: bool = False,
    max_peak_dbfs: float = 0,
):
    """Plan track/device edits, apply, remeasure, revert on error or excessive per-track peaks. Returns change_id for later batch_revert."""
    require(start_beat >= 0 and end_beat > start_beat, "Select an increasing beat range")
    tracks = [x["track_index"] for x in changes]
    require(tracks and len(set(tracks)) == len(tracks), "Use one changes entry per track")
    plan = ctx.edit("batch_plan", changes=changes)
    if dry_run or "plan_id" not in plan:
        return plan
    ctx.guard()
    change = ctx.call("batch_apply", plan_id=plan["plan_id"])
    require(change["status"] == "verified", "Apply did not verify: " + str(change))

    def revert():
        ctx.guard()
        state = ctx.call("batch_revert", change_id=change["change_id"])
        require(state["status"] == "restored", str(state))

    with rollback(always=restore_after) as undo:
        undo.append(revert)
        metrics = ctx.edit("mix_analyze", tracks=tracks, start_beat=start_beat, end_beat=end_beat)
        require(
            metrics["status"] == "complete"
            and all(row["peak_dbfs"] <= max_peak_dbfs for row in metrics["tracks"].values()),
            "Analysis incomplete or per-track peak over limit",
        )
    return {"change": change, "analysis": metrics, "restored": restore_after}
