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
    extraPluck=0
    if "phaz6_pluck" in params:
        addedPluck=["phaz6_pluck"]+[f"phaz6_depth_m{m}_pluck" for m in range(1,5)]+["phaz6_bypass_pluck"]
        extraPluck=len(addedPluck)
        assert list(params)[-8:-2]==addedPluck
        for k in addedPluck:
            assert params.pop(k).raw_value==(.5 if "depth" in k else 0)
    stages=[k for k in params if k.startswith("phaz6_bypass_")]
    if stages:
        assert len(stages)==8 and stages==list(params)[-10:-2]
        for k in stages:
            assert params.pop(k).raw_value==0
    bypass=params.pop("phaz6_fx_bypass",None)
    if bypass is not None:
        assert bypass.raw_value==0 and list(plugin.parameters)[-3-len(stages)-extraPluck]=="phaz6_fx_bypass"
    added = list(params)[-18:-2] if "phaz6_harm_amount" in params else []
    if added:
        assert added[:4]==["phaz6_harm_"+k for k in ("amount","width","strength","type")]
        for i,k in enumerate(added):
            if i>=4: assert k.startswith("phaz6_depth_")
            assert params.pop(k).raw_value==(0 if i in (0,3) else .5)
    depths = [k for k in params if k.startswith("phaz6_depth_")]
    if depths:
        assert len(depths)==36 and depths==list(params)[-38:-2]
        for key in depths:
            assert params.pop(key).raw_value==.5
    fx = [k for k in params if k.startswith("phaz6_fx_")]
    if fx:
        assert len(fx) in (4,9) and fx==list(params)[-len(fx)-2:-2]
        assert fx[:4]==["phaz6_fx_"+k for k in ("distortion","chorus","delay","reverb")]
        for key in fx:
            assert params.pop(key).raw_value==(.5 if "_eq_" in key else 0)
    view = params.pop("phaz6_expert_view", None)
    if view is not None:
        assert view.raw_value == 0 and list(plugin.parameters)[-3-len(fx)-len(depths)-len(added)-int(bypass is not None)-len(stages)-extraPluck] == "phaz6_expert_view"
        view.raw_value = 1
    extra = [k for k in params if k.startswith("phaz6_m")]
    if extra:
        assert len(extra)==40 and extra==list(params)[-42:-2] and list(params)[-2:]==["bypass","program"]
        for key in extra:
            assert params.pop(key).raw_value==0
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
