"""Explicit automation lanes. All ranges are half-open, measured in quarter notes."""

import math
from typing import Optional

from .core import bounded, require, rollback, tool
from .synth import READ, aliases, inspect_synth

CURVES = {
    "trance_build": [0, 0.04, 0.16, 0.42, 1],
    "acid_sweep": [0, 0.55, 0.24, 0.76, 0.35, 1],
    "filter_opening": [0, 0.15, 0.45, 1],
    "filter_closing": [1, 0.45, 0.15, 0],
    "sidechain_pumping": [0, 0.5, 0.79, 0.96, 1],
    "reverb_throw": [0, 0, 0, 1, 0.2, 0],
    "delay_throw": [0, 0, 0, 1, 0],
    "snare_roll_crescendo": [0, 0.18, 0.4, 0.69, 1],
    "breakdown_fade": [1, 0.6, 0.2, 0],
    "dj_outro_fade": [1, 0.94, 0.74, 0.43, 0],
}


def resolve(ctx, track, device, key):
    loc = {"track_index": track}
    if device is None:
        require(key in ("volume", "pan", "mute"), "Specify device_index for device controls")
        return dict(**loc, parameter=key, available=True)
    loc["device_index"] = device
    name = ctx.chain(track)[device]["name"]
    if name in READ:
        state = inspect_synth(ctx, track, device)
        key = aliases(state).get(key, key)
    else:
        state = ctx.call("native_device_parameters", action="list", **loc)
    options = ctx.call("arrangement_track_automation", action="list_parameters", **loc)["parameters"]
    meta = next((r for r in state["parameters"] if r["parameter"] == key), None)
    return dict(
        **loc,
        parameter=key,
        available=bool(key and key in options),
        control=meta,
        alternatives=[]
        if key in options
        else [p for p in options if any(x in p.lower() for x in ("freq", "cutoff", "macro"))],
    )


def addr(resolved):
    require(resolved["available"], "Not automatable on the running extension: " + str(resolved))
    return {k: resolved[k] for k in ("track_index", "device_index", "parameter") if k in resolved}


def normalize(x, unit, r):
    if unit == "normalized":
        return bounded(x, 0, 1)
    m = r.get("control")
    require(m, "Mixer lanes use normalized values")
    label = m["display_value"].lower()
    lo, hi = m["minimum"], m["maximum"]
    key = r["parameter"]
    if unit in ("Hz", "kHz", "note"):
        require(
            "hz" in label and ("FREQ" in key or "CUTOFF" in key or key.endswith("/Cutoff")),
            "Expected a note-scaled filter",
        )
        if unit != "note":
            x = 69 + 12 * math.log2(x * (1000 if unit == "kHz" else 1) / 440)
    elif unit in ("s", "ms", "beats"):
        require(
            key in ("CONTENTS/ATTACK", "CONTENTS/RELEASE") and lo < 0 and "s" in label,
            "Expected log-time control",
        )
        x = math.log10(x * (0.001 if unit == "ms" else 60 / r["bpm"] if unit == "beats" else 1))
    elif unit == "%":
        require("%" in label, "Expected percentage control")
        x /= 100
    elif unit == "dB":
        require(
            "db" in label and lo < 0 and abs(m["value"] - float(label.split()[0])) < 0.11,
            "Expected linear dB control",
        )
    elif unit in ("st", "cent"):
        require("st" in label, "Expected semitone control")
        if unit == "cent":
            x /= 100
    elif unit == "pan":
        require(key.endswith("/PAN") and lo == -1 and hi == 1, "Expected bipolar pan")
    else:
        raise ValueError("Unsupported unit")
    return (bounded(x, lo, hi) - lo) / (hi - lo)


def read(ctx, loc):
    return ctx.call("arrangement_track_automation", action="list", **loc)["points"]


def write(ctx, loc, points, replace):
    return ctx.edit("automation_batch_set", **loc, points=points, replace=replace, dry_run=False)


def remove(ctx, loc, beat):
    ctx.guard()
    ctx.call("arrangement_track_automation", **loc, action="delete", beat=beat)


def restore(ctx, loc, points):
    if points:
        write(ctx, loc, points, True)
    for p in read(ctx, loc):
        if not any(abs(x["beat"] - p["beat"]) < 1e-6 for x in points):
            remove(ctx, loc, p["beat"])
    require(read(ctx, loc) == points, "Could not restore lane " + str(loc))


@tool()
def automation_resolve_parameter(
    ctx, project_name: str, track_index: int, parameter: str, device_index: Optional[int] = None
):
    """Resolve filter.cutoff, filter.resonance, amp.* or an exact native control. Check available before writing."""
    return resolve(ctx, track_index, device_index, parameter)


@tool(
    "automation_snapshot",
    "automation_validate",
    "automation_transform",
    "automation_stretch",
    "automation_repeat",
    "automation_curve",
)
def process(
    ctx,
    project_name: str,
    track_index: int,
    parameter: str,
    device_index: Optional[int] = None,
    start_beat: float = 0,
    end_beat: Optional[float] = None,
    points: Optional[list] = None,
    unit: str = "normalized",
    preset: Optional[str] = None,
    low: float = 0,
    high: float = 1,
    repeat: int = 1,
    time_scale: float = 1,
    gain: float = 1,
    offset: float = 0,
    invert: bool = False,
    replace: bool = False,
    dry_run: bool = True,
    beats_per_bar: float = 4,
    max_jump: float = 0.65,
):
    """Read/restore a lane via snapshot points, validate or edit. Curve accepts points with bar or beat, value and unit, or a preset. Repeat count is additional copies."""
    r = resolve(ctx, track_index, device_index, parameter)
    loc = addr(r)
    old = read(ctx, loc)
    if ctx.name == "automation_validate":
        return {
            "count": len(old),
            "issues": [
                p
                for i, p in enumerate(old)
                if not 0 <= p["value"] <= 1
                or (
                    i
                    and (
                        p["beat"] <= old[i - 1]["beat"]
                        or abs(p["value"] - old[i - 1]["value"]) > max_jump
                    )
                )
            ],
        }
    if ctx.name == "automation_snapshot":
        if points is None:
            return dict(**loc, points=old)
        require(points and len(points) <= 2048, "Supply a nonempty snapshot up to 2048 points")
        if not dry_run:
            with rollback() as undo:
                undo.append(lambda: restore(ctx, loc, old))
                restore(ctx, loc, points)
        return {"before": old, "points": points, "dry_run": dry_run}
    if ctx.name == "automation_curve":
        if preset:
            require(not points and end_beat and end_beat > start_beat, "Provide start and end beats")
            curve = CURVES[preset]
            points = [
                {
                    "beat": start_beat + (end_beat - start_beat) * i / (len(curve) - 1),
                    "value": low + x * (high - low),
                }
                for i, x in enumerate(curve)
            ]
        require(points, "Provide points or preset")
        r["bpm"] = ctx.guard(False)["transport"]["current_tempo"]
        new = []
        for row in points:
            p = dict(row)
            require(("beat" in p) != ("bar" in p), "Use beat or bar")
            if "bar" in p:
                p["beat"] = (p.pop("bar") - 1) * beats_per_bar
            p["value"] = normalize(p["value"], unit, r)
            new.append(p)
    elif ctx.name == "automation_repeat":
        require(end_beat and end_beat > start_beat, "Specify an increasing range")
        new = [
            dict(p, beat=p["beat"] + n * (end_beat - start_beat))
            for n in range(1, bounded(repeat, 1, 128) + 1)
            for p in old
            if start_beat <= p["beat"] < end_beat
        ]
    else:
        require(end_beat and end_beat > start_beat and time_scale > 0, "Specify range and positive scale")
        return ctx.edit(
            "automation_scale",
            **loc,
            start_beat=start_beat,
            end_beat=end_beat,
            time_scale=time_scale,
            gain=-gain if invert else gain,
            offset=offset + gain if invert else offset,
            replace=replace,
            dry_run=dry_run,
        )
    return ctx.edit("automation_batch_set", **loc, points=new, replace=replace, dry_run=dry_run)


def move_clip(ctx, i, start, dest, copy=False):
    ctx.guard()
    ctx.call(
        "arrangement_manage_clip",
        track_index=i,
        action="duplicate" if copy else "move",
        clip_start_beat=start,
        start_beat=dest,
    )


@tool("arrangement_move_with_automation", "arrangement_duplicate_with_automation")
def relocate(
    ctx,
    project_name: str,
    tracks: list,
    lanes: list,
    start_beat: float,
    end_beat: float,
    destination_beat: float,
    dry_run: bool = True,
):
    """Move or copy one exact clip per track plus explicit lanes [{track_index,device_index,parameter}]. Reject occupied ranges."""
    copy = "duplicate" in ctx.name
    length = end_beat - start_beat
    delta = destination_beat - start_beat
    require(
        length > 0
        and destination_beat >= 0
        and abs(delta) >= length
        and tracks
        and len(set(tracks)) == len(tracks),
        "Use separate ranges and unique tracks",
    )
    snap = ctx.call("arrangement_get_note_clips")

    def content(s):
        return {
            (t["index"], x["start_beat"]): (x["end_beat"], x["content_note_count"])
            for t in s["tracks"]
            if t["index"] in tracks
            for x in t["clips"]
        }

    expected = content(snap)
    require(
        all(
            t >= destination_beat + length or e <= destination_beat for (_, t), (e, _) in expected.items()
        ),
        "Destination occupied",
    )
    for i in tracks:
        end, count = expected[i, start_beat]
        require(end == end_beat, "Expected an exact phrase")
        if not copy:
            del expected[i, start_beat]
        expected[i, destination_beat] = (destination_beat + length, count)
    plans = []
    for row in lanes:
        i = row["track_index"]
        require(i in tracks, "Lane outside selected tracks")
        loc = addr(resolve(ctx, i, row.get("device_index"), row["parameter"]))
        require(not any(x[0] == loc for x in plans), "Duplicate lane")
        old = read(ctx, loc)
        require(
            not any(destination_beat <= p["beat"] < destination_beat + length for p in old),
            "Destination lane occupied",
        )
        part = [p for p in old if start_beat <= p["beat"] < end_beat]
        plans.append((loc, old, part, [dict(p, beat=p["beat"] + delta) for p in part]))
    if not dry_run:
        with rollback() as undo:
            require(ctx.call("arrangement_get_note_clips") == snap, "Arrangement changed")
            for i in tracks:
                move_clip(ctx, i, start_beat, destination_beat, copy)

                def revert(i=i):
                    ctx.guard()
                    if copy:
                        ctx.call(
                            "arrangement_manage_clip",
                            track_index=i,
                            action="delete",
                            clip_start_beat=destination_beat,
                        )
                    else:
                        move_clip(ctx, i, destination_beat, start_beat)

                undo.append(revert)
            require(content(ctx.call("arrangement_get_note_clips")) == expected, "Clip readback mismatch")
            for loc, old, part, new in plans:
                if not new:
                    continue
                require(read(ctx, loc) == old, "Lane changed during clip edit")
                undo.append(lambda loc=loc, old=old: restore(ctx, loc, old))
                write(ctx, loc, new, False)
                if not copy:
                    for p in part:
                        remove(ctx, loc, p["beat"])
                actual = read(ctx, loc)
                if not copy:
                    require(
                        not any(start_beat <= x["beat"] < end_beat for x in actual),
                        "Source points still present",
                    )
                require(
                    all(
                        any(
                            abs(q["beat"] - p["beat"]) < 1e-6 and abs(q["value"] - p["value"]) < 1e-5
                            for q in actual
                        )
                        for p in new
                    ),
                    "Lane readback mismatch",
                )
    return {
        "tracks": tracks,
        "lanes": [dict(**loc, before=old, added=new) for loc, old, _, new in plans],
        "dry_run": dry_run,
    }
