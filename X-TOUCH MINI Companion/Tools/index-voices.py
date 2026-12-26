#!/usr/bin/env python3
"""Index the original saved presets. Resume by running the same command again."""
import argparse
import collections
import concurrent.futures
import hashlib
import json
from pathlib import Path
import sqlite3
import struct
import subprocess
import threading
import uuid
import zipfile

BUILD = Path(__file__).resolve().parents[1] / ".build"
ROOT = Path.home() / "Documents/Bitwig Studio/Library/Presets"
DB = Path.home() / ".bitwig-mcp/preset-index.sqlite3"
PLUGINS = ("VPS Avenger", "Serum 2", "Sylenth1", "KORG M1", "ZENOLOGY", "Xpand!2", "Spire", "Hive")


def stamp(path):
    s = path.stat()
    return f"{s.st_size}/{s.st_mtime_ns}"


def preset_id(relative):
    # Same UTF-8 name UUID as PresetIndex.Entry.id().
    return str(uuid.UUID(bytes=hashlib.md5(relative.encode()).digest(), version=3))


def hive_files():
    # Only use native locations understood by PresetIndex. A Hive CLAP state
    # carries the raw h2p payload after the Bitwig class ID.
    roots = {"hive": Path("/Library/Audio/Presets/u-he/Hive"),
             "hive_user": Path.home() / "Library/Audio/Presets/u-he/Hive"}
    with sqlite3.connect(f"file:{DB}?mode=ro", uri=True) as db:
        if not db.execute("SELECT 1 FROM sqlite_master WHERE name='native_presets'").fetchone():
            return
        rows = db.execute("SELECT source,locator FROM native_presets "
                          "WHERE source IN ('hive','hive_user') ORDER BY source,locator").fetchall()
    for source, locator in rows:
        root = roots[source]
        path = root / locator
        if (path.suffix.lower() == ".h2p" and path.is_file()
                and path.resolve().is_relative_to(root.resolve())):
            yield preset_id(f"native/{source}/{locator}"), path


def presets(plugin):
    root = ROOT / plugin
    if plugin == "Hive":
        yield from hive_files()
    if not root.is_dir():
        print("No saved directory:", plugin, flush=True)
        return
    if plugin == "KORG M1":
        manifest = json.loads((root / ".loads.json").read_text())
        ids = {row[0]: key for key, row in manifest.items()}
    for path in sorted(root.rglob("*.bwpreset")):
        if not path.resolve().is_relative_to(root.resolve()) or not path.is_file():
            continue
        if plugin == "KORG M1":
            key = ids.get(path.relative_to(root).as_posix())
            if not key:
                raise ValueError(f"Missing KORG M1 ID for {path.name}")
        else:
            relative = path.relative_to(ROOT).as_posix()
            key = preset_id(relative)
        yield key, path


class Worker:
    def __init__(self, plugin):
        self.plugin = plugin
        self.process = None

    def close(self):
        if self.process:
            try:
                self.process.stdin.close()
            except BrokenPipeError:
                pass
            self.process.wait()
            self.process.stdout.close()
            self.process = None

    def state(self, path):
        if self.plugin == "Hive" and path.suffix.lower() == ".h2p":
            if not 0 < path.stat().st_size < 4 * 1024 * 1024:
                raise ValueError("invalid Hive state size")
            data = path.read_bytes()
            if b"#cm=VCC" not in data:
                raise ValueError("missing Hive VCC")
            return b"clap\0\0\0\rcom.u-he.Hive" + data
        with zipfile.ZipFile(path) as archive:
            members = [m for m in archive.infolist() if m.filename.startswith("plugin-states/")]
            if len(members) != 1 or not 48 <= members[0].file_size <= 64 * 1024 * 1024:
                raise ValueError("unsupported state")
            return archive.read(members[0])

    def inspect(self, path):
        data = self.state(path)
        for attempt in range(2):
            try:
                return self.exchange(data)
            except (BrokenPipeError, RuntimeError):
                self.close()
                if attempt:
                    raise

    def exchange(self, data):
        if self.process and (self.kind != data[:4] or self.count >= (30 if self.plugin == "VPS Avenger" else 400)):
            self.close()
        if not self.process:
            self.count = 0
            self.kind = data[:4]
            self.process = subprocess.Popen([BUILD / "VoiceProbe", self.plugin, "--batch"],
                stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        self.count += 1
        self.process.stdin.write(struct.pack("<I", len(data)))
        self.process.stdin.write(data)
        self.process.stdin.flush()
        line = self.process.stdout.readline()
        if not line:
            raise RuntimeError(f"probe exit {self.process.wait()}")
        return json.loads(line)


def groups(plugins):
    for plugin in dict.fromkeys(plugins):
        files = list(presets(plugin))
        size = 160 if plugin == "VPS Avenger" else max(len(files), 1)
        for start in range(0, len(files), size):
            yield plugin, files[start:start+size]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--plugin", action="append", choices=PLUGINS)
    parser.add_argument("--jobs", type=int, choices=range(1, 5), default=3)
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args()
    if not DB.is_file():
        parser.error("Run preset_index refresh before indexing voices")
    if not all((BUILD / name).is_file() for name in ("VoiceIndex", "VoiceProbe")):
        parser.error("Build VoiceIndex and VoiceProbe with ./build.sh first")
    totals = collections.Counter()
    lock = threading.Lock()
    with subprocess.Popen([BUILD / "VoiceIndex"], stdin=subprocess.PIPE,
                          stdout=subprocess.PIPE, text=True) as writer:
        version = int(writer.stdout.readline())
        with sqlite3.connect(f"file:{DB}?mode=ro",uri=True) as db:
            cached = {key: (path, token) for key, path, token in db.execute(
                "SELECT preset_id,path,stamp FROM preset_voicings WHERE analyzer_version=?", (version,))}

        def index(group):
            plugin, files = group
            counts = collections.Counter()
            worker = Worker(plugin)
            try:
                for key, path in files:
                    try:
                        token = stamp(path)
                        if not args.force and cached.get(key) == (str(path), token):
                            counts["cached"] += 1
                            continue
                        values = worker.inspect(path)
                        entry = dict(plugin=plugin, id=key, path=str(path), stamp=token, values=values)
                        with lock:
                            writer.stdin.write(json.dumps(entry)+"\n")
                            writer.stdin.flush()
                            result = writer.stdout.readline().strip()
                        if result not in ("mono", "poly", "mixed", "unknown"):
                            raise ValueError(result or "writer stopped")
                        counts[result] += 1
                    except (OSError, RuntimeError, ValueError, zipfile.BadZipFile) as exc:
                        counts["failed"] += 1
                        print("FAILED", plugin, key, str(exc), flush=True)
                    if sum(counts.values()) % 100 == 0:
                        print(plugin, dict(counts), flush=True)
            finally:
                worker.close()
            print("DONE",plugin,dict(counts),flush=True)
            return counts
        with concurrent.futures.ThreadPoolExecutor(args.jobs) as pool:
            for counts in pool.map(index, groups(args.plugin or PLUGINS)):
                totals.update(counts)
        writer.stdin.close()
    print("TOTAL",dict(totals),flush=True)
    return int(bool(totals["failed"]))


if __name__ == "__main__":
    raise SystemExit(main())
