"""Versioned saved files, audit reports and local delivery."""

import json
from pathlib import Path
from typing import Optional

from .core import output, require, save, tool
from .master import chain, master_bypass_render, settings
from .midi import detail, markers, summary
from .mix import mix_spectrum
from .synth import bank


@tool("project_checkpoint", "project_versions", "project_restore")
def version(
    ctx,
    project_name: str,
    project_path: str,
    name: Optional[str] = None,
    output_path: Optional[str] = None,
    dry_run: bool = True,
):
    """Snapshot the last saved project, list checkpoints or open a new copy of a checkpoint. Relative samples remain linked."""
    action = {"project_checkpoint": "save", "project_versions": "list", "project_restore": "restore"}[
        ctx.name
    ]
    args = {"action": action, "project_path": project_path, "dry_run": dry_run}
    if action != "list":
        require(name, "Specify checkpoint name")
        args["name"] = name
    if action == "restore":
        args["output_path"] = str(output(output_path))
    return ctx.edit("mix_snapshot", **args)


@tool()
def project_clone(ctx, project_name: str, output_path: str, dry_run: bool = True):
    """Save the current live document as a new project and switch to it. Does not overwrite an existing file."""
    import time

    path = output(output_path)
    require(
        path.suffix == ".bwproject" and not path.with_suffix("").exists(),
        "Select an unused .bwproject name",
    )
    if dry_run:
        return {"path": str(path), "dry_run": True}
    r = ctx.edit("project_manage", action="save_as", path=str(path))
    actual = Path(r["path"])
    for _ in range(100):
        if (
            actual.is_file()
            and actual.stat().st_size
            and ctx.call("project_snapshot")["project_name"] == path.stem
        ):
            return dict(r, verified=True)
        time.sleep(0.1)
    raise RuntimeError("Save As requested but unconfirmed. Check " + str(actual))


def report(ctx, tracks, include_notes):
    state = summary(ctx)
    data = {"project": ctx.project, "markers": markers(ctx), "midi": {}, "mix": {}, "master": []}
    for t in state["tracks"]:
        if t["index"] not in tracks:
            continue
        for row in t["clips"]:
            key = f"{t['index']}/{row['start_beat']}"
            clip = detail(ctx, t["index"], row["index"]) if include_notes else row
            data["midi"][key] = {k: v for k, v in clip.items() if k not in ("content_ref", "index")}
    if tracks:
        for row in ctx.edit("track_snapshot", tracks=tracks)["tracks"]:
            data["mix"][str(row["track_index"])] = row
    for j, name in enumerate(chain(ctx)):
        data["master"].append({"name": name, "values": settings(ctx, j)[1]})
    require(summary(ctx) == state, "Arrangement changed during report")
    return data


@tool()
def project_verify(
    ctx,
    project_name: str,
    tracks: list,
    output_path: Optional[str] = None,
    include_notes: bool = True,
    samples: Optional[list] = None,
    plugins: Optional[list] = None,
):
    """Verify project dependencies and record a live JSON report for project_diff. Track snapshots cover exposed settings."""
    info = ctx.edit(
        "project_validate", **{k: v for k, v in {"samples": samples, "plugins": plugins}.items() if v}
    )
    data = report(ctx, tracks, include_notes)
    if output_path:
        save(output(output_path), data)
    return {"validation": info, "report": output_path or data}


def differences(a, b):
    if isinstance(a, dict) and isinstance(b, dict):
        return {
            k: differences(a.get(k), b.get(k))
            for k in sorted(a.keys() | b.keys())
            if a.get(k) != b.get(k)
        }
    return {"before": a, "after": b}


@tool()
def project_diff(ctx, before_path: str, after_path: str):
    """Compare two local project_verify report files (not binary .bwproject files)."""
    rows = []
    for path in [before_path, after_path]:
        p = Path(path)
        require(p.is_absolute() and p.suffix == ".json", "Expected absolute JSON report path")
        data = json.loads(p.read_text())
        require({"midi", "mix", "project"} <= data.keys(), "Expected project_verify reports")
        rows.append(data)
    return differences(*rows)


@tool()
def production_audition(
    ctx,
    wav_path: str,
    after_path: str,
    output_dir: str,
    excerpts: list,
    monitors: Optional[list] = None,
    stems: Optional[dict] = None,
    dry_run: bool = True,
):
    """Create a local production.json for Companion and HTML A/B players. Excerpts: name,start_seconds,duration_seconds (1..30). Stems: label to aligned full-length WAV."""
    import subprocess

    modes = monitors or ["stereo", "mono", "bass"]
    require(
        set(modes) <= {"stereo", "mono", "bass", "high"} and len(set(modes)) == len(modes),
        "Choose unique monitor modes",
    )
    require(
        1 <= len(excerpts) <= 16 and len(stems or {}) <= 32, "Expected 1..16 excerpts and up to 32 stems"
    )
    root = output(output_dir, not dry_run)
    if dry_run:
        return {"modes": modes, "excerpts": excerpts, "dry_run": True}
    items = []
    for mode in modes:
        dest = root / mode
        r = ctx.call(
            "mix_compare_sections",
            wav_path=wav_path,
            after_path=after_path,
            output_dir=str(dest),
            excerpts=excerpts,
            monitor=mode,
        )
        for j, row in enumerate(r["sections"], 1):
            files = []
            for side in ["A", "B"]:
                path = dest / f"{j}-{side}.wav"
                files.append(
                    {
                        "path": str(path.relative_to(root)),
                        "label": side,
                        "lufs": row["before_lufs" if side == "A" else "after_lufs"],
                        "bands": mix_spectrum(ctx, str(path), windows=5)["ratios"],
                    }
                )
            if mode == "stereo":
                for label, src in (stems or {}).items():
                    path = dest / f"{j}-stem-{len(files)}.wav"
                    require(
                        Path(src).is_absolute()
                        and Path(src).is_file()
                        and Path(src).suffix.lower() == ".wav",
                        "Expected stem WAV",
                    )
                    subprocess.run(
                        [
                            "ffmpeg",
                            "-v",
                            "error",
                            "-nostdin",
                            "-n",
                            "-ss",
                            str(row["start_seconds"]),
                            "-protocol_whitelist",
                            "file",
                            "-f",
                            "wav",
                            "-i",
                            src,
                            "-t",
                            str(row["duration_seconds"]),
                            "-c:a",
                            "pcm_s16le",
                            str(path),
                        ],
                        check=True,
                    )
                    meta = ctx.call("track_analyze", wav_path=str(path))
                    files.append(
                        {
                            "path": str(path.relative_to(root)),
                            "label": label,
                            "lufs": meta.get("integrated_lufs"),
                            "bands": mix_spectrum(ctx, str(path), windows=5)["ratios"],
                        }
                    )
            items.append({"name": row["name"], "mode": mode, "files": files})
    manifest = root / "production.json"
    save(manifest, {"version": 1, "items": items})
    return {"manifest_path": str(manifest), "count": len(items)}


@tool()
def project_delivery_export(
    ctx,
    project_name: str,
    project_path: str,
    output_dir: str,
    start_beat: float,
    end_beat: float,
    tracks: list,
    preset_tracks: Optional[list] = None,
    formats: Optional[list] = None,
    premaster: bool = False,
    dry_run: bool = True,
):
    """Deliver saved project, WAV, MIDI, samples, stems, optional native banks, preview and JSON reports. Save first. Use matching live and saved projects."""
    import subprocess

    root = output(output_dir)
    src = Path(project_path)
    require(
        src.is_absolute() and src.is_file() and src.name == project_name + ".bwproject",
        "Match active and saved project",
    )
    require(
        0 <= start_beat < end_beat and tracks and len(set(tracks)) == len(tracks),
        "Specify unique tracks and increasing beats",
    )
    formats = formats or ["wav"]
    require("wav" in formats, "Include wav")
    loc = {"start_beat": start_beat, "end_beat": end_beat}
    if dry_run:
        if premaster:
            master_bypass_render(ctx, project_name, str(root.with_suffix(".wav")), **loc)
        return {
            "validation": ctx.edit("project_validate"),
            "tracks": tracks,
            "preset_tracks": preset_tracks,
            "formats": formats,
            "dry_run": True,
        }
    stamp = src.stat().st_mtime_ns
    root.mkdir()
    bundle = ctx.edit(
        "project_export_bundle",
        project_path=project_path,
        output_dir=str(root / "Project"),
        formats=formats,
        **loc,
    )
    wav = root / "Project" / "Master.wav"
    ctx.edit("render_batch", tracks=tracks, output_dir=str(root / "Stems"), **loc)
    if premaster:
        master_bypass_render(ctx, project_name, str(root / "Premaster.wav"), **loc, dry_run=False)
    if preset_tracks:
        bank(ctx, project_name, preset_tracks, str(root / "Presets"), False)
    reports = root / "Reports"
    reports.mkdir()
    save(reports / "project.json", report(ctx, tracks, True))
    save(reports / "mastering.json", ctx.edit("master_analyze", wav_path=str(wav)))
    save(reports / "mix.json", ctx.edit("mix_analyze", tracks=tracks, **loc))
    subprocess.run(
        [
            "ffmpeg",
            "-v",
            "error",
            "-nostdin",
            "-n",
            "-i",
            str(wav),
            "-t",
            "30",
            "-c:a",
            "pcm_s16le",
            str(root / "Preview.wav"),
        ],
        check=True,
    )
    require(src.stat().st_mtime_ns == stamp, "Project file changed during delivery")
    save(root / "delivery.json", bundle)
    return {
        "directory": str(root),
        "files": sorted(str(p.relative_to(root)) for p in root.rglob("*") if p.is_file()),
    }
