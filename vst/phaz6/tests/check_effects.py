"""Check PHAZ6 effects with isolated synthetic note events, no user presets."""
from pathlib import Path
import sys
import numpy as np
from mido import Message
from pedalboard import load_plugin

bundle = Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1] / "build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3"
keys = ["phaz6_fx_" + effect for effect in ("distortion","chorus","delay","reverb","eq_low","eq_mid","eq_high","compressor","phaser")]
neutral = [0,0,0,0,50,50,50,0,0]


def render(amounts, rate, block, channels=2):
    p = load_plugin(str(bundle))
    for key, amount, default in zip(keys, amounts, neutral):
        assert p.parameters[key].raw_value == default/100, key
        p.parameters[key].raw_value = amount/100
    q = load_plugin(str(bundle))
    q.raw_state = p.raw_state
    assert [round(q.parameters[k].raw_value*100) for k in keys] == amounts
    events = [Message("note_on", note=60, velocity=80), Message("note_off", note=60, time=.17)]
    y = q(events, duration=1.3, sample_rate=rate, buffer_size=block, num_channels=channels)
    assert y.shape[0]==channels and np.isfinite(y).all()
    return y


for rate, block in [(44100,512),(48000,127),(96000,256)]:
    dry = render(neutral,rate,block)
    for i,key in enumerate(keys):
        levels = neutral.copy()
        levels[i] = 25 if i==5 else 75
        wet = render(levels,rate,block)
        assert np.max(np.abs(wet-dry)) > 1e-4, key
        if i in (1,2,3):
            assert np.max(np.abs(wet[0]-wet[1])) > 1e-5, key
        if i==2:
            for ch,ms in enumerate([300,375]):
                d = round(rate*ms/1000)
                np.testing.assert_allclose(wet[ch,d:2*d], .8125*dry[ch,d:2*d]+.4875*dry[ch,:d],atol=1e-6)
    render([100]*9,rate,block)
    print("PASS",rate,block,"seven FX, stereo, delay timing, stereo all on, state recall",flush=True)
