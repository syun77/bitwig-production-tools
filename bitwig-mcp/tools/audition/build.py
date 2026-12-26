"""Build a self-contained browser UI alongside the measured WAV library."""
import argparse
import json
import os
from pathlib import Path
from urllib.parse import quote

HERE = Path(__file__).resolve().parent
DEFAULT = Path.home() / ".bitwig-mcp/category-auditions/auditions.json"


def render(rows, directory, port=61169):
    if not 1 <= port <= 65535:
        raise ValueError("Invalid MCP port")
    items = []
    for row in rows:
        wav = Path(row["wav"])
        if not wav.is_file() or wav.suffix.lower() != ".wav":
            raise ValueError(f"Missing WAV: {wav}")
        item = {key: row[key] for key in (
            "id", "name", "plugin", "bank", "description_ja", "audio_tags",
            "revision", "noteOffSeconds", "measurements")}
        if row.get("tone"):
            item["tone"] = row["tone"]
        item["wavSha256"] = row.get("wavSha256")
        item["category"] = row["category"] or "未分類"
        item["wav"] = quote(os.path.relpath(wav.resolve(), directory))
        items.append(item)
    if not items or len({i["id"] for i in items}) != len(items):
        raise ValueError("Expected a nonempty list of unique preset IDs")
    items.sort(key=lambda i: (i["plugin"], i["category"], i["name"].casefold()))
    data = json.dumps(items, ensure_ascii=False, allow_nan=False, separators=(",", ":"))
    template = (HERE / "index.html").read_text(encoding="utf8")
    script = "\n".join((HERE / name).read_text(encoding="utf8") for name in ("similarity.js", "favorites.js", "collections.js", "language.js"))
    dictionary = json.loads((HERE.parent.parent / "src/main/resources/preset-language.json").read_text(encoding="utf8"))
    template = template.replace("/*LANGUAGE*/", json.dumps(dictionary, ensure_ascii=False).replace("<", "\\u003c"))
    template = template.replace("/*PORT*/", str(port))
    return template.replace("/*SCRIPTS*/", script).replace("/*DATA*/", data.replace("<", "\\u003c"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, nargs="?", default=DEFAULT)
    parser.add_argument("--port", type=int, default=61169)
    args = parser.parse_args()
    source = args.source.resolve()
    destination = source.with_suffix(".html")
    rows = json.loads(source.read_text(encoding="utf8"))
    output = render(rows, destination.parent, args.port)
    tmp = destination.with_suffix(".html.part")
    tmp.write_text(output, encoding="utf8")
    tmp.replace(destination)
    print(destination, len(rows))
