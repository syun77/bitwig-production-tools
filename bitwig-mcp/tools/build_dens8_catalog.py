"""Export the same IDs, display names and normalized patch values as the bundled synth."""
import json
import re
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[2] / "vst/dens8"
source = root / "src/parameter"
ids, labels = [dict(re.findall(r'string (\w+)\{"(.*?)"', part))
               for part in (source / "SynthParam.h").read_text().split("namespace Name", 1)]
steps = dict(Polyphony=31, UnisonVoices=31, EnvLegatoMode=3, NotePriority=2, NoiseColor=2,
             BendUpRange=48, BendDownRange=48, FilterXpanderMode=14)
names = {}
for key, line in re.findall(r'\{ID::(\w+),([^\n]+)', (source / "ParameterList.h").read_text()):
    names[key] = labels[key]
    if "Bool()" in line:
        steps[key] = 1
    if "tristateLFOTo()" in line:
        steps[key] = 2
patches = {}
folder = root / "assets/installer/Surge Synth Team/OB-Xf/Patches"
for path in sorted(folder.rglob("*.fxp")):
    attrs = dict(re.findall(r'(\w+)="([^"]*)"', path.read_bytes()[68:].decode("utf8", "replace")))
    values = {key: float(attrs[ids[key]]) for key in names if ids[key] in attrs}
    if len(values) < 90 or not all(0 <= x <= 1 for x in values.values()):
        raise ValueError(path)
    patches["dens8:" + str(path.relative_to(folder).with_suffix("").as_posix())] = values
assert len(names) == 104 and patches, (len(names), len(patches))
out = Path(sys.argv[1])
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(json.dumps(dict(labels=names, steps=steps, patches=patches), separators=(",", ":")))
