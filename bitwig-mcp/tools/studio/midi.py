"""MIDI transforms and role-based arranger plans."""

import random
from collections import Counter
from itertools import groupby
from typing import Optional

from .core import bounded, require, rollback, tool

CHORDS = {
    "major": {0, 4, 7},
    "minor": {0, 3, 7},
    "dim": {0, 3, 6},
    "sus4": {0, 5, 7},
    "maj7": {0, 4, 7, 11},
    "min7": {0, 3, 7, 10},
    "7": {0, 4, 7, 10},
}
STEPS = {"1/4": 1, "1/8": 0.5, "1/16": 0.25, "1/32": 0.125}


def note(t, k, d, v):
    return {
        "start_beat": round(t, 6),
        "key": k,
        "duration_beats": round(d, 6),
        "velocity": max(1, min(127, round(v))),
    }


def tidy(notes):
    end = {}
    out = []
    for n in sorted(notes, key=lambda x: x["start_beat"], reverse=True):
        k = (n.get("channel", 0), n["key"])
        t = n["start_beat"]
        require(
            type(k[1]) is int and 0 <= k[1] <= 127 and t >= 0 and n["duration_beats"] > 0,
            "Invalid MIDI range",
        )
        if k in end:
            if end[k] == t:
                continue
            n = dict(n, duration_beats=min(n["duration_beats"], end[k] - t))
        end[k] = t
        out.append(n)
    return out[::-1]


@tool(
    "midi_variation",
    "midi_note_density",
    "midi_velocity_curve",
    "midi_octave_layer",
    "midi_gate_pattern",
    "midi_arpeggiate",
    "midi_chord_detect",
    "midi_voice_leading",
    "midi_scale_validate",
)
def transform(
    ctx,
    notes: list,
    seed: int = 0,
    density: Optional[float] = None,
    jitter_beats: Optional[float] = None,
    velocity_jitter: Optional[int] = None,
    velocity_start: int = 75,
    velocity_end: int = 112,
    semitones: int = 0,
    octaves: int = 1,
    gate: Optional[list] = None,
    step_beats: float = 0.25,
    scale: Optional[list] = None,
    low: int = 48,
    high: int = 84,
    length_beats: Optional[float] = None,
):
    """Transform clip note rows (key,velocity,start_beat,duration_beats). Returns MIDI for arrangement_batch_create. Scale is a list of absolute pitch classes."""
    op = ctx.name[5:]
    require(notes and len(notes) <= 16384, "Expected 1..16384 notes")
    ordered = sorted(notes, key=lambda n: (n["start_beat"], n["key"]))
    stop = length_beats or max(n["start_beat"] + n["duration_beats"] for n in notes)
    require(
        0 < stop <= 65536 and 0.01 <= step_beats and 0 <= low <= high <= 127,
        "Invalid length, step or pitch range",
    )
    rng = random.Random(seed)
    density = bounded(
        (0.8 if op == "note_density" else 0.92 if op == "variation" else 1)
        if density is None
        else density,
        0,
        1,
    )
    jitter = bounded(0 if jitter_beats is None else jitter_beats, 0, 1)
    vel = bounded((6 if op == "variation" else 0) if velocity_jitter is None else velocity_jitter, 0, 127)
    if op == "scale_validate":
        require(scale and all(0 <= x < 12 for x in scale), "Supply pitch classes")
        return {"out_of_scale": [n for n in ordered if n["key"] % 12 not in scale]}
    out = []
    previous = []
    gate = gate or [1, 0, 1, 1, 0, 1, 0, 1]
    for t, rows in groupby(ordered, key=lambda n: n["start_beat"]):
        group = list(rows)
        if op == "chord_detect":
            pcs = {n["key"] % 12 for n in group}
            matches = [
                {"root": r, "quality": q}
                for r in sorted(pcs)
                for q, intervals in CHORDS.items()
                if {(p - r) % 12 for p in pcs} == intervals
            ]
            out.append({"beat": t, "candidates": matches})
            continue
        if rng.random() >= density:
            continue
        start = max(0, t + rng.uniform(-jitter, jitter))
        if start >= stop:
            continue
        if op in ("arpeggiate", "gate_pattern"):
            last = min(stop, max(t + n["duration_beats"] for n in group))
            index = 0
            while start < last - 1e-5:
                if op == "arpeggiate" or gate[index % len(gate)]:
                    chosen = [group[index % len(group)]] if op == "arpeggiate" else group
                    out.extend(
                        dict(n, start_beat=start, duration_beats=min(last - start, step_beats * 0.82))
                        for n in chosen
                    )
                require(len(out) <= 16384 and index < 65536, "Split MIDI request")
                start += step_beats
                index += 1
            continue
        voicing = []
        for j, n in enumerate(group):
            key = n["key"] + semitones
            if op == "voice_leading":
                target = previous[j] if j < len(previous) else key
                choices = [p for p in range(low, high + 1) if p % 12 == key % 12 and p not in voicing]
                require(choices, "Widen voicing range")
                key = min(choices, key=lambda p: abs(p - target))
                voicing.append(key)
            v = n.get("velocity", 100) + rng.randint(-vel, vel)
            if op == "velocity_curve":
                span = ordered[-1]["start_beat"] - ordered[0]["start_beat"]
                v = velocity_start + (velocity_end - velocity_start) * (t - ordered[0]["start_beat"]) / (
                    span or 1
                )
            row = dict(
                n,
                key=key,
                start_beat=start,
                velocity=max(1, min(127, round(v))),
                duration_beats=min(stop - start, n["duration_beats"]),
            )
            out.append(row)
            if op == "octave_layer":
                out.append(
                    dict(row, key=key + 12 * octaves, velocity=max(1, round(row["velocity"] * 0.78)))
                )
        previous = sorted(voicing)
    return {"chords": out} if op == "chord_detect" else {"notes": tidy(out)}


@tool()
def midi_drum_pattern(
    ctx,
    pattern: str,
    bars: int = 4,
    note_number: int = 38,
    divisions: Optional[list] = None,
    velocity_start: int = 48,
    velocity_end: int = 118,
    rest_before_drop_beats: float = 1,
    seed: int = 0,
):
    """Generate snare_build, classic_909, progressive, rolling_bass, offbeat_bass, hats, ride, break_fill, dj_intro or dj_outro."""
    length = 4 * bounded(bars, 1, 128)
    rng = random.Random(seed)
    out = []
    if pattern in ("snare_build", "break_fill"):
        steps = divisions or ["1/4", "1/8", "1/16", "1/32"]
        last = length - bounded(rest_before_drop_beats, 0, length - 0.125)
        t = 0
        while t < last:
            step = STEPS[steps[int(t / length * len(steps))]]
            out.append(
                note(
                    t,
                    note_number,
                    min(last - t, 0.74 * step),
                    velocity_start + (velocity_end - velocity_start) * t / last,
                )
            )
            t += step
    elif pattern in ("rolling_bass", "offbeat_bass"):
        for q in range(length):
            for t in [0.25, 0.5, 0.75] if pattern == "rolling_bass" else [0.5]:
                out.append(
                    note(
                        q + t,
                        note_number,
                        0.19 if pattern == "rolling_bass" else 0.39,
                        112 if t == 0.5 else 72,
                    )
                )
    else:
        require(
            pattern in ("classic_909", "progressive", "hats", "ride", "dj_intro", "dj_outro"),
            "Unknown pattern",
        )
        for q in range(length):
            if pattern == "ride":
                out.append(note(q, 51, 0.35, 82 if q % 2 else 70))
                continue
            energy = (q + 0.5) / length
            if pattern == "dj_outro":
                energy = 1 - energy
            if pattern not in ("dj_intro", "dj_outro"):
                energy = 1
            if pattern != "hats":
                out.append(note(q, 36, 0.36, 121))
                if q % 2 and energy > 0.45:
                    out.append(note(q + 0.008, 39, 0.23, 103))
            if energy > 0.3:
                out.append(note(q + 0.5, 46, 0.26, 90 + rng.randint(-4, 4)))
            if energy > 0.15:
                for t in (0.25, 0.75):
                    out.append(note(q + t, 42, 0.1, rng.randint(48, 71)))
            if pattern == "progressive" and q % 4 == 3:
                out.append(note(q + 0.75, 38, 0.13, 68))
    return {"length_beats": length, "notes": tidy(out)}


def summary(ctx):
    return ctx.call("arrangement_get_note_clips")


def detail(ctx, i, j):
    clip = ctx.call(
        "arrangement_get_note_clips", detail="notes", track_index=i, clip_index=j, max_notes=2000
    )["tracks"][0]["clips"][0]
    require(len(clip["notes"]) == clip["content_note_count"], "Clip exceeds 2000-note inspection limit")
    return clip


def markers(ctx):
    return ctx.call("arrangement_get_cue_markers")["markers"]


@tool()
def arrangement_build_song(
    ctx,
    project_name: str,
    source: dict,
    sections: list,
    roles: dict,
    beats_per_bar: float = 4,
    destination_beat: Optional[float] = None,
    seed: int = 0,
    create_cue_markers: bool = True,
    dry_run: bool = True,
):
    """Expand an exact phrase into empty space. roles maps role to indices. Sections accept name,bars,roles,energy,density,velocity_scale,semitones,rest_beats. Source remains in place."""
    start = source["start_bar"] - 1
    cursor = (start + source["bars"]) * beats_per_bar if destination_beat is None else destination_beat
    parts = []
    cues = []
    existing = {m["beat"] for m in markers(ctx)}
    for row in sections:
        selected = row["roles"]
        require(isinstance(selected, list) and selected, "Expected section roles")
        selected = list(roles) if selected == ["all"] else selected
        tracks = list(dict.fromkeys(i for key in selected for i in roles[key]))
        energy = bounded(row.get("energy", 1), 0, 1)
        parts.append(
            {
                "name": row["name"],
                "tracks": tracks,
                "bars": row["bars"],
                "density": row.get("density", 1),
                "velocity_scale": row.get("velocity_scale", 0.58 + 0.42 * energy),
                "semitones": row.get("semitones", 0),
                "rest_beats": row.get("rest_beats", 0),
            }
        )
        if create_cue_markers:
            require(cursor not in existing, "Existing cue at destination")
            cues.append({"beat": cursor, "name": row["name"]})
        cursor += row["bars"] * beats_per_bar
    args = {"source": source, "parts": parts, "beats_per_bar": beats_per_bar, "seed": seed}
    if destination_beat is not None:
        args.update(destination_beat=destination_beat)
    snap = summary(ctx)
    plan = ctx.edit("arrangement_compose_sections", dry_run=True, **args)
    if not dry_run:
        with rollback() as undo:
            for cue in cues:
                ctx.guard()
                ctx.call("arrangement_edit_cue_marker", action="add", **cue)

                def revert(cue=cue):
                    ctx.guard()
                    ctx.call("arrangement_edit_cue_marker", action="delete", **cue)

                undo.append(revert)
            require(summary(ctx) == snap, "MIDI changed during planning")
            plan = ctx.edit("arrangement_compose_sections", dry_run=False, **args)
        actual = {
            (t["index"], x["start_beat"]): x["content_note_count"]
            for t in summary(ctx)["tracks"]
            for x in t["clips"]
        }
        require(
            all(
                actual.get((x["track_index"], x["start_beat"])) == x["note_count"] for x in plan["clips"]
            ),
            "MIDI readback mismatch. Inspect the created clips",
        )
    return {"end_beat": cursor, "cues": cues, "parts": parts, "placement": plan}


@tool()
def arrangement_validate_song(
    ctx,
    project_name: str,
    bars: int,
    beats_per_bar: float = 4,
    check_notes: bool = True,
    pitch_ranges: Optional[dict] = None,
    lanes: Optional[list] = None,
    low_note: int = 48,
    max_low_voices: int = 2,
    drum_tracks: Optional[list] = None,
):
    """Check clip extents, coverage, notes, pitch, low-end density, marker alignment and selected automation lanes. Reports clip-local note timing."""
    from .automation import read

    end = bounded(bars, 1, 100000) * bounded(beats_per_bar, 0.125, 64)
    state = summary(ctx)
    if check_notes and drum_tracks is None:
        mixer = ctx.call("mixer_inspect", project_name=project_name, include_devices=True)
        drum_tracks = [
            t["index"]
            for t in mixer["tracks"]
            if any(d["name"] == "Drum Machine" for d in t.get("devices", []))
        ]
    issues = []
    spans = []
    bass = []
    total = 0
    for track in state["tracks"]:
        i = track["index"]
        prev = 0
        for x in sorted(track["clips"], key=lambda x: x["start_beat"]):
            start, stop = x["start_beat"], x["end_beat"]
            spans.append((start, stop))
            if start < prev:
                issues.append(["clip_overlap", i, start])
            if stop > end:
                issues.append(["past_end", i, stop])
            prev = max(prev, stop)
            total += x["content_note_count"]
            if not check_notes:
                continue
            clip = detail(ctx, i, x["index"])
            require(clip["content_ref"] == x["content_ref"], "Clip changed")
            limits = (pitch_ranges or {}).get(str(i), [0, 127])
            ends = {}
            for n in sorted(clip["notes"], key=lambda n: n["content_beat"]):
                k = n["midi_note"]
                t = start + n["content_beat"]
                off = t + n["duration_beats"]
                key = (n["channel"], k)
                if t < ends.get(key, -1) - 1e-5:
                    issues.append(["note_overlap", i, t, k])
                if off > stop + 1e-5 or t < start:
                    issues.append(["boundary", i, t, k])
                if not limits[0] <= k <= limits[1]:
                    issues.append(["pitch", i, t, k])
                ends[key] = off
                if i not in drum_tracks and k < low_note:
                    bass.extend([(t, 1), (off, -1)])
    count = 0
    for t, delta in sorted(bass):
        count += delta
        if delta > 0 and count == max_low_voices + 1:
            issues.append(["low_density", t, count])
    cursor = 0
    for left, right in sorted(spans) + [(end, end)]:
        if left > cursor:
            issues.append(["uncovered", cursor, left])
        cursor = max(cursor, right)
    for m in markers(ctx):
        if m["beat"] > end or m["beat"] % beats_per_bar:
            issues.append(["cue", m])
    for loc in lanes or []:
        pts = read(ctx, loc)
        for j, p in enumerate(pts):
            if p["beat"] > end or (j and abs(p["value"] - pts[j - 1]["value"]) > 0.65):
                issues.append(["automation", loc, p])
    require(state == summary(ctx), "Arrangement changed during validation")
    return {
        "clip_count": len(spans),
        "notes": total,
        "issue_count": len(issues),
        "by_type": dict(Counter(i[0] for i in issues)),
        "excluded_from_pitch_density": drum_tracks,
        "issues": issues[:500],
    }
