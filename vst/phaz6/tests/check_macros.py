"""VST3 macro contract, host-state round trip and synthetic audio regression."""
from pathlib import Path
import sys
import numpy as np
from mido import Message
from pedalboard import load_plugin

bundle = Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1] / "build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3"


def load():
    return load_plugin(str(bundle))


def render(p):
    events = [Message("note_on", note=60, velocity=80), Message("note_off", note=60, time=.35)]
    audio = p(events, duration=.6, sample_rate=48000, buffer_size=128)
    assert np.isfinite(audio).all() and np.max(np.abs(audio)) > 1e-6
    return audio


p = load()
params = p.parameters
for m in range(1, 5):
    for field, maximum in [("Value",100), ("Name",11)] + [(f"Route {i}",10692) for i in range(1,9)]:
        label = f"PHAZ6 M{m} {field}"
        entry, = [v for v in params.values() if v.name == label]
        assert entry.raw_value == 0 and (entry.min_value,entry.max_value)==(0,maximum), label
        entry.raw_value = 1/maximum
        assert entry.string_value == "1"
        entry.raw_value = 1
        assert entry.raw_value == 1
        entry.raw_value = 0

params["algorithm"].raw_value=4/31
params["op2_output_level"].raw_value=52/99
params["op2_switch"].raw_value=1
params["op1_switch"].raw_value=1
params["op1_output_level"].raw_value=85/99
params["phaz6_m1_name"].raw_value=1/11
params["phaz6_m1_route_1"].raw_value=(1+9*198+98+18)/10692
base = p.raw_state
params["phaz6_m1_value"].raw_value=.5
edited=p.raw_state
expected={k:v.raw_value for k,v in params.items() if k.startswith("phaz6_m")}
q=load()
q.raw_state=edited
assert {k:v.raw_value for k,v in q.parameters.items() if k.startswith("phaz6_m")}==expected
original=load()
original.raw_state=base
dry=render(original)
wet=render(q)
assert not np.array_equal(dry,wet)
assert round(q.parameters["op2_output_level"].raw_value*99)==52
manual=load()
manual.raw_state=base
manual.parameters["op2_output_level"].raw_value=61/99
np.testing.assert_array_equal(render(manual),wet)
reset=load()
reset.raw_state=edited
reset.parameters["phaz6_m1_value"].raw_value=0
np.testing.assert_array_equal(render(reset),dry)
print("PASS 40 macro parameters, VST3 state, OP2 52 + 50% x 18 = 61, zero restores original samples")

# Appended FX routes must not change the original 40 parameters or the dry knobs.
fx = [key for key in params if key.startswith("phaz6_fx_") and key!="phaz6_fx_bypass"]
depth = [key for key in params if key.startswith("phaz6_depth_")]
assert len(fx)==9 and len(depth)==52
for m in range(4):
    for i,key in enumerate(fx):
        d=params[depth[m*9+i]]
        span=24 if "_eq_" in key else 100
        assert (d.min_value,d.max_value,d.raw_value)==(-span,span,.5)
        d.raw_value=.25 if i%2 else .75
for key in depth[36:]:
    assert params[key].raw_value==.5
    params[key].raw_value=.7
r=load()
r.raw_state=p.raw_state
assert [v.raw_value for k,v in r.parameters.items() if k in depth]==[params[k].raw_value for k in depth]
modulated=load()
modulated.raw_state=base
modulated.parameters["phaz6_m2_value"].raw_value=.5
direct=load()
direct.raw_state=base
for i,key in enumerate(fx):
    eq="_eq_" in key
    modulated.parameters[depth[9+i]].raw_value=.25 if eq else .75
    direct.parameters[key].raw_value=.25
result=render(modulated)
assert not np.array_equal(result,dry)
np.testing.assert_array_equal(render(direct),result)
assert all(modulated.parameters[k].raw_value==(.5 if "_eq_" in k else 0) for k in fx)
modulated.parameters["phaz6_m2_value"].raw_value=0
np.testing.assert_array_equal(render(modulated),dry)
print("PASS all 52 FX assignments persist, nine modulated controls match direct rendering and return to dry")
