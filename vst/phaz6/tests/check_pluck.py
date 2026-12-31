"""Isolated sustained notes and retrigger checks for the per-voice pluck."""
from pathlib import Path
import sys
import numpy as np
from mido import Message
from pedalboard import load_plugin

bundle = Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]/"build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3"


def render(value, rate=48000, second=False, **settings):
    p=load_plugin(str(bundle))
    p.parameters["phaz6_pluck"].raw_value=value
    for key,v in settings.items():
        p.parameters["phaz6_"+key].raw_value=v
    notes=[Message("note_on", note=60, velocity=80)]
    if second:
        notes.append(Message("note_on", note=69, velocity=80, time=.4))
    signal=p(notes,duration=.8,sample_rate=rate,buffer_size=127)[0]
    assert np.isfinite(signal).all()
    return signal


def rms(x):
    return np.mean(x*x)**.5


for rate in (44100,48000,96000):
    dry,short,long=[render(v,rate) for v in (0,.35,.85)]
    attack=slice(0,rate//40)
    held=slice(rate//3,rate//2)
    assert rms(short[attack])>.6*rms(dry[attack])>0
    assert rms(short[held])<.15*rms(long[held])
    print("PASS",rate,"attack and decay",flush=True)
dry=render(0)
np.testing.assert_array_equal(render(.5,bypass_pluck=1),dry)
np.testing.assert_array_equal(render(.5,fx_bypass=1),dry)
np.testing.assert_array_equal(render(0,m1_value=.5,depth_m1_pluck=1),render(.5))
chord=render(.35,second=True)
assert rms(chord[19800:21800])>10*rms(chord[16500:18500])
print("PASS retrigger, global and individual bypass, Pluck macro",flush=True)
