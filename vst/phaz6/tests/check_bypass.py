"""Verify global FX bypass including Harm, macro modulation and host state."""
from pathlib import Path
import sys
import numpy as np
from pedalboard import load_plugin
from mido import Message

bundle = Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]/"build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3"
switch = "phaz6_fx_bypass"


def load():
    return load_plugin(str(bundle))


def render(p):
    events = [Message("note_on", note=60, velocity=80), Message("note_off", note=60, time=.42)]
    y = p(events, duration=1.2, sample_rate=48000, buffer_size=127)
    assert np.isfinite(y).all() and np.abs(y).max()>1e-5
    return y


p=load()
assert p.parameters[switch].raw_value==0
dry=render(p)
for name,param in p.parameters.items():
    if name.startswith("phaz6_fx_") and name!=switch:
        param.raw_value=.75 if "_eq_" in name else .4
p.parameters["phaz6_harm_type"].raw_value=.5
p.parameters["phaz6_pluck"].raw_value=.6
p.parameters["phaz6_m1_value"].raw_value=.5
p.parameters["phaz6_depth_m1_amount"].raw_value=1
p.parameters["phaz6_depth_m1_reverb"].raw_value=.7
wet_state=p.raw_state
wet=render(p)
assert np.max(np.abs(wet-dry))>.001
p.parameters[switch].raw_value=1
off=load()
off.raw_state=p.raw_state
assert off.parameters[switch].raw_value==1
np.testing.assert_array_equal(render(off),dry)
off.parameters[switch].raw_value=0
reference=load()
reference.raw_state=wet_state
np.testing.assert_allclose([v.raw_value for v in off.parameters.values()],
                           [v.raw_value for v in reference.parameters.values()],atol=1e-6)
np.testing.assert_array_equal(render(off),render(reference))
print("PASS bypass matches dry samples, saved switch, FX and macro restoration")

# Each individual switch should sound exactly like neutralising only that stage,
# even when a macro is driving its amount. Keep every other insert active.
stages = {
    "pluck": ["pluck"],
    "drive": ["fx_distortion"],
    "eq": ["fx_eq_low", "fx_eq_mid", "fx_eq_high"],
    "compressor": ["fx_compressor"],
    "phaser": ["fx_phaser"],
    "chorus": ["fx_chorus"],
    "delay": ["fx_delay"],
    "reverb": ["fx_reverb", "depth_m1_reverb"],
    "harmonizer": ["harm_amount", "depth_m1_amount"],
}
for stage,controls in stages.items():
    key="phaz6_bypass_"+stage
    p=load()
    p.raw_state=wet_state
    assert p.parameters[key].raw_value==0
    p.parameters[key].raw_value=1
    p.parameters[switch].raw_value=1
    restored=load()
    restored.raw_state=p.raw_state
    assert restored.parameters[switch].raw_value==1 and restored.parameters[key].raw_value==1
    restored.parameters[switch].raw_value=0
    expected=load()
    expected.raw_state=wet_state
    for control in controls:
        expected.parameters["phaz6_"+control].raw_value=.5 if control.startswith(("fx_eq","depth")) else 0
    actual=render(restored)
    np.testing.assert_array_equal(actual,render(expected),err_msg=stage)
    assert np.max(np.abs(actual-wet))>1e-6
    print("PASS",stage,"alone bypassed, state and global switch",flush=True)
all_off=load()
all_off.raw_state=wet_state
for stage in stages:
    all_off.parameters["phaz6_bypass_"+stage].raw_value=1
np.testing.assert_array_equal(render(all_off),dry)
print("PASS all individual switches together match dry samples")
