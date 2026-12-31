"""Check the control map against a local VST3, without Bitwig."""
import sys
import itertools
import json
from pathlib import Path

from pedalboard import load_plugin

root = Path(__file__).resolve().parents[1]
spec = json.loads((root / "docs/mcp-parameters.json").read_text())
bundle = Path(sys.argv[1]) if len(sys.argv) > 1 else root / "build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3"
plugin = load_plugin(str(bundle))
parameters = list(plugin.parameters.values())
before = [p.raw_value for p in parameters]
keys = set()
labels = set()
for row in spec["parameters"]:
    operators = spec["operators"] if "{n}" in row["key"] else [None]
    stages = spec["stages"] if "{s}" in row["key"] else [None]
    for n, s in itertools.product(operators, stages):
        key = row["key"].format(n=n, s=s)
        name = row["label"].format(n=n, s=s)
        matches = [p for p in parameters if p.name == name]
        assert len(matches) == 1 and key not in keys and name not in labels, key
        keys.add(key)
        labels.add(name)
        param = matches[0]
        lo, hi = row["min"], row["max"]
        assert (param.min_value, param.max_value, param.step_size) == (lo, hi, 1), key
        original = param.raw_value
        for x in range(lo, hi + 1):
            normalized = (x - lo) / (hi - lo)
            param.raw_value = normalized
            assert abs(param.raw_value - normalized) < 1e-5, (key, x)
        param.raw_value = original
assert [p.raw_value for p in parameters] == before, "Host state changed after restoration"
assert len(keys) == 86
print(f"PASS {len(keys)} FM Lab controls / {len(parameters)} host parameters")
