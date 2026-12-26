"""Validate Reanalyze output, then publish a backed-up SQLite index, catalog and compact agent JSONL."""
import argparse
import hashlib
import json
import math
import os
from pathlib import Path
import shutil
import sqlite3
import tempfile

def encode(value):
    return json.dumps(value, ensure_ascii=False, allow_nan=False, separators=(",", ":"))

def require(ok, message):
    if not ok:
        raise ValueError(message)

def publish(home, source, apply):
    catalog = home / "category-auditions/auditions.json"
    agent = catalog.with_name("preset-agent.jsonl")
    db = home / "preset-index.sqlite3"
    original = catalog.read_bytes()
    rows = json.loads(original)
    results = [json.loads(line) for line in source.read_text().splitlines()]
    require(len(rows) == len(results) == len({r["id"] for r in rows}) > 0, "Incomplete analysis")
    require(len({r["wav"] for r in rows}) == len(rows), "Duplicate WAV")
    updates, lines = [], []
    mode = "rw" if apply else "ro"
    conn = sqlite3.connect(db.as_uri() + "?mode=" + mode, uri=True)
    try:
        previews = {}
        for key, raw in conn.execute("SELECT source, preview FROM preset_previews"):
            item = json.loads(raw)
            require(item["wav"] not in previews, "Duplicate preview")
            previews[item["wav"]] = (key, raw, item)
        for row, result in zip(rows, results):
            key, raw, item = previews[row["wav"]]
            require(row["id"] == result["id"] and row["wavSha256"] == result["sha"], "ID or hash mismatch")
            require(all(row[k] == item[k] for k in item), "Preview catalog differs from index")
            with open(row["wav"], "rb") as wav:
                require(hashlib.file_digest(wav, "sha256").hexdigest() == result["sha"], "WAV changed")
            m = result["measurements"]
            require(all(m[k] == v for k,v in row["measurements"].items() if k != "acoustics"), "Legacy measurement mismatch")
            require(len(m["acoustics"]) == 11 and all(x is None or math.isfinite(x)
                    for x in m["acoustics"].values()), "Invalid measurements")
            tone = result["tone"]
            require(tone["tags"] and all(0 <= v <= 100 for v in tone["scores"].values()), "Invalid tone")
            item["measurements"] = row["measurements"] = m
            updates.append((encode(item), key, raw))
            row["tone"] = tone["scores"]
            row["audio_tags"] = [t for t in row["audio_tags"] if t not in row.get("tone_tags", [])] + tone["tags"]
            row["tone_tags"] = tone["tags"]
            lines.append(encode({k: row[k] for k in ("id","plugin","name","category","audio_tags","tone")}))
        print("verified", len(lines), flush=True)
        if not apply:
            return
        backup = Path(tempfile.mkdtemp(prefix="before-acoustics-", dir=home))
        print("backup", backup, flush=True)
        with sqlite3.connect(backup / db.name) as copy:
            conn.backup(copy)
        files = {catalog: encode(rows), agent: "\n".join(lines)+"\n"}
        for path in files:
            if path.exists():
                shutil.copy2(path, backup / path.name)
        with tempfile.TemporaryDirectory(dir=catalog.parent) as tmp:
            for path, text in files.items():
                (Path(tmp) / path.name).write_text(text, encoding="utf8")
            changed = []
            try:
                with conn:
                    conn.execute("BEGIN IMMEDIATE")
                    require(catalog.read_bytes() == original, "Catalog changed")
                    cursor = conn.executemany("UPDATE preset_previews SET preview=? WHERE source=? AND preview=?", updates)
                    require(cursor.rowcount == len(rows), "Index changed")
                    for path in files:
                        os.replace(Path(tmp) / path.name, path)
                        changed.append(path)
            except BaseException:
                for path in changed:
                    if (backup / path.name).exists():
                        shutil.copy2(backup / path.name, path)
                    else:
                        path.unlink()
                raise
    finally:
        conn.close()

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    publish(Path.home()/".bitwig-mcp", args.source, args.apply)
