"""Exercise the built VST3 using a single synthetic MIDI note."""
from pathlib import Path

import numpy as np
from mido import Message
from pedalboard import load_plugin

bundle = Path(__file__).resolve().parents[1] / "build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3"
synth = load_plugin(str(bundle))
assert synth.name == "PHAZ6" and synth.is_instrument
print(synth.name, len(synth.parameters), "parameters")
for rate, block in [(44100, 512), (48000, 128)]:
    events = [Message("note_on", note=60, velocity=100),
              Message("note_off", note=60, time=0.35)]
    audio = synth(events, duration=1, sample_rate=rate, buffer_size=block)
    assert np.isfinite(audio).all() and np.max(np.abs(audio)) > 1e-5
    print(rate, block, audio.shape, "peak", np.max(np.abs(audio)))

key = next(name for name in synth.parameters if "cutoff" in name)
synth.parameters[key].raw_value = 0.35
expected = synth.parameters[key].raw_value
state = synth.raw_state
restored = load_plugin(str(bundle))
restored.parameters[key].raw_value = 0.9
assert abs(restored.parameters[key].raw_value - expected) > 0.1
restored.raw_state = state
assert abs(restored.parameters[key].raw_value - expected) < 1e-5
print(key, "restored", expected)
