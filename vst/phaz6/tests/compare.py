"""Compare two VST3 builds in separate host processes (same class ID)."""
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile

import numpy as np
from mido import Message
from pedalboard import load_plugin

ROOT = Path(__file__).resolve().parents[1]
DEFAULT = ROOT / "build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3"


def render(bundle, dest, restore):
    plugin = load_plugin(str(bundle))
    assert plugin.name == "PHAZ6" and plugin.is_instrument
    params = dict(plugin.parameters)
    request = params.pop("phaz6_factory_request", None)
    if request is not None:
        assert request.raw_value == 0
    assert len(params) == 187
    (dest / "names.json").write_text(json.dumps(list(params)))
    # Use exact DX parameter steps so normalized float rounding is unambiguous.
    for op in range(1, 7):
        for name, val in (("frequency_fine", op * 3), ("output_level", 65 + op),
                          ("eg_rate2", 70 - op), ("eg_level2", 41 + op)):
            params[f"op{op}_{name}"].raw_value = val / 99
    params["algorithm"].raw_value = 4 / 31
    if restore:
        plugin.raw_state = Path(restore).read_bytes()
    (dest / "state.bin").write_bytes(plugin.raw_state)
    np.save(dest / "values.npy", [p.raw_value for p in params.values()])

    for rate, block in ((44100, 512), (48000, 128)):
        for engine in range(3):
            params["engine_type"].raw_value = engine / 2
            for algorithm in range(32):
                params["algorithm"].raw_value = algorithm / 31
                assert round(params["algorithm"].raw_value * 31) == algorithm
                assert round(params["engine_type"].raw_value * 2) == engine
                note = 48 + algorithm % 24
                events = [Message("note_on", note=note, velocity=90),
                          Message("note_off", note=note, time=.17)]
                audio = plugin(events, duration=.3, sample_rate=rate, buffer_size=block)
                assert np.isfinite(audio).all() and np.max(np.abs(audio)) > 1e-7
                np.save(dest / f"{rate}-{engine}-{algorithm+1}.npy", audio)


def compare(old, new):
    def metadata(bundle):
        data = (bundle / "Contents/Resources/moduleinfo.json").read_text()
        return re.sub(r'"Version": "[^"]+"', '"Version": ""', data)

    assert metadata(old) == metadata(new), "VST3 metadata changed"
    with tempfile.TemporaryDirectory() as tmp:
        a, b = (Path(tmp) / n for n in ("before", "after"))
        for bundle, out, restore in [(old, a, ""), (new, b, str(a / "state.bin"))]:
            out.mkdir()
            with (out / "host.log").open("w") as log:
                proc = subprocess.run([sys.executable, __file__, "--render", str(bundle),
                                       str(out), restore], stdout=log, stderr=subprocess.STDOUT)
            if proc.returncode:
                raise RuntimeError((out / "host.log").read_text()[-1500:])
        assert (a / "names.json").read_bytes() == (b / "names.json").read_bytes()
        np.testing.assert_allclose(np.load(a / "values.npy"), np.load(b / "values.npy"),
                                   atol=1e-6, rtol=0)
        print("PASS VST3 metadata, parameter order and 187 restored values")
        files = sorted(a.glob("*-*-*.npy"))
        assert len(files) == 192
        for file in files:
            np.testing.assert_array_equal(np.load(file), np.load(b / file.name),
                                          err_msg=file.name)
        print("PASS 192 sample-exact renders (32 algorithms x 3 engines x 2 rates)")


if __name__ == "__main__":
    if sys.argv[1:2] == ["--render"]:
        render(Path(sys.argv[2]), Path(sys.argv[3]), sys.argv[4])
    elif len(sys.argv) in (2, 3):
        compare(Path(sys.argv[1]).resolve(), Path(sys.argv[2]).resolve() if len(sys.argv)==3 else DEFAULT)
    else:
        raise SystemExit("usage: compare.py OLD.vst3 [NEW.vst3]")
