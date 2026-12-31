"""Synthetic isolated notes and chord, including pitch and bypass regressions."""
from pathlib import Path
import sys
import numpy as np
from mido import Message
from pedalboard import load_plugin

bundle = Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1] / "build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3"
def load():
    return load_plugin(str(bundle))

def render(p, rate=48000, notes=(69,), bend=0):
    events=[Message("note_on",note=note,velocity=82) for note in notes]
    if bend:
        events.append(Message("pitchwheel",pitch=bend,time=.04))
    y=p(events,duration=.65,sample_rate=rate,buffer_size=127)
    assert np.isfinite(y).all()
    return y[0]

def patch(mode=0, amount=1., width=0., strength=.5):
    p=load()
    for key,value in zip(("type","amount","width","strength"),(mode/4,amount,width,strength)):
        p.parameters["phaz6_harm_"+key].raw_value=value
    return p

def spectrum(signal,rate=48000):
    data=signal[-int(rate*.5):]
    return abs(np.fft.rfft(data*np.hanning(len(data))))

dry=render(load())
for mode,ratio in enumerate([2,1.5,3,2.4142,5]):
    p=patch(mode)
    restored=load()
    restored.raw_state=p.raw_state
    assert restored.parameters["phaz6_harm_type"].raw_value==mode/4
    wet=render(restored)
    energy=spectrum(wet-dry)
    peak=2*int(energy.argmax())
    print("mode",mode,"peak",peak,"Hz",flush=True)
    assert energy.max()>1 and abs(peak-440*ratio)<4
    np.testing.assert_array_equal(render(patch(mode,0,1,1)),dry)
print("PASS five modes, recall, bypass",flush=True)
for rate in [44100,48000,96000]:
    notes=(60,64,67)
    mix=render(patch(2),rate,notes)-render(load(),rate,notes)
    energy=spectrum(mix,rate)
    for note in notes:
        k=round(440*2**((note-69)/12)*3/2)
        assert energy[k-1:k+2].max()>.04*energy.max()
    print("PASS polyphony",rate,flush=True)

bent=render(patch(),bend=4096)-render(load(),bend=4096)
assert 2*spectrum(bent).argmax()>900
wide=spectrum(render(patch(width=1,strength=0))-dry)
focused=spectrum(render(patch(width=1,strength=1))-dry)
assert wide[3520]>focused[3520]*1.5
p=patch(2,0,.25,.75)
p.parameters["phaz6_m1_value"].raw_value=.5
for key,v in zip(("amount","width","strength"),(1.,.75,.25)):
    p.parameters["phaz6_depth_m1_"+key].raw_value=v
np.testing.assert_array_equal(render(p),render(patch(2,.5,.5,.5)))
print("PASS pitch bend, width/strength, three macro destinations",flush=True)
