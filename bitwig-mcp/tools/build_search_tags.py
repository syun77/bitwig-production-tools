"""Export the bilingual search vocabulary maintained in .agents/search-tags.md."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT.parent / ".agents/search-tags.md"
TARGET = ROOT / "src/main/resources/search-tags.json"

ALIASES = {
    "Kawaii Future Bass": ["KFB", "Kawaii FB", "カワイイフューチャーベース"],
    "Drum and Bass": ["DnB", "D&B", "Drum n Bass", "ドラムアンドベース"],
    "Lo-Fi": ["Lofi"], "Lo-Fi Hip Hop": ["Lofi Hip Hop"],
    "Electro Swing": ["エレクトロスイング"], "Psytrance": ["サイケトランス", "サイトランス"],
    "J-Pop": ["ジェイポップ"], "EDM": ["ダンスミュージック"],
    "Sparkling": ["Sparkle", "Sparkly", "きらきら"],
    "Cute": ["可愛い", "かわいく", "可愛く"], "Dreamy": ["Dream", "Dreams", "Dreaming"],
    "Chilled": ["Chill", "Chilly"], "Ethereal": ["幻想的"],
    "Bright": ["明るく"], "Dark": ["暗く"], "Soft": ["柔らかく"],
    "Warm": ["暖かい", "あたたかい"], "Wide": ["広い"], "Narrow": ["狭い"],
    "Wistful": ["切なく"], "Transparent": ["透明感のある"], "Late Summer": ["夏の終り"],
    **{f"{y % 100}s": [f"{y % 100}'s", str(y) + "s", str(y) + "年代"] for y in range(1960, 2000, 10)},
}


# Weak, query-only associations. These never become stored facts about a sound.
HINTS = {
    "City Night": ["Night", "Urban", "Neon"],
    "Late Summer": ["Summer", "Bittersweet"],
    "Sparkling": ["Bright", "Glassy"],
    "Transparent": ["Clean", "Airy"],
    "Cute": ["Kawaii", "Playful", "Bouncy"],
    "Kawaii": ["Cute"],
    "Dreamy": ["Ethereal", "Floating"],
    "Magical": ["Magic", "Fantasy"],
    "Magic": ["Magical"],
    "Wistful": ["Melancholic", "Longing"],
    "Cyberpunk": ["Cyber", "Futuristic", "Neon"],
    "Night Drive": ["City Night", "Night"],
}


def export():
    tags, related = [], {}
    group = None
    for line in SOURCE.read_text().splitlines():
        if line.startswith("分類キーは"):
            group = line.split("`")[1]
        elif line.startswith("### 連想に使う補足語"):
            group = "supplement"
        elif line.startswith("| ") and not line.startswith(("| ---", "| 英語タグ |", "| 日本語 |")):
            name, translation = line.strip("| ").split(" | ")
            if group is None:
                related[name] = translation.split(", ")
            else:
                tags.append([group, name, translation, ALIASES.get(name, [])])
    names = {row[1] for row in tags}
    assert set(ALIASES) <= names and all(set(values) <= names for values in related.values())
    assert len({tuple(row[:2]) for row in tags}) == len(tags)
    assert set(HINTS) <= names and all(set(values) <= names for values in HINTS.values())
    lines = [json.dumps(row, ensure_ascii=False) for row in tags]
    return '{\n  "tags": [\n    ' + ',\n    '.join(lines) + '\n  ],\n  "related": ' + json.dumps(
        related, ensure_ascii=False, indent=2).replace("\n", "\n  ") + ',\n  "hints": ' + json.dumps(
        HINTS, ensure_ascii=False, indent=2).replace("\n", "\n  ") + '\n}\n'


if __name__ == "__main__":
    TARGET.write_text(export())
