from pathlib import Path
import numpy as np
import pedalboard
from mido import Message

plugin = next(Path("build").glob("src/surge-xt/*artefacts/Release/VST3/Prism XT.vst3"))
p = pedalboard.load_plugin(str(plugin.resolve()))
assert p.name == "Prism XT"
keys = [k for k in p.parameters if k.startswith("px_")]
print(len(keys), "Prism parameters")
state = p.raw_state
p.parameters["px_easy_size"].raw_value = .91
p.parameters["px_engine_prism"].raw_value = 0
p.raw_state = state
assert abs(p.parameters["px_easy_size"].raw_value-.45) < .001
assert p.parameters["px_engine_prism"].raw_value == 1
events = [(Message("note_on", note=note, velocity=84).bytes(), .02) for note in (48, 55, 60, 64)]
events += [(Message("note_off", note=note).bytes(), .35) for note in (48, 55, 60, 64)]
for sr in (44100, 48000, 96000):
    audio = p(events, duration=1.5, sample_rate=sr, num_channels=2, buffer_size=257)
    peak = np.abs(audio).max()
    print(sr, peak, np.std(audio[0]-audio[1]), np.abs(audio[:, -1000:]).max(),flush=True)
    assert np.isfinite(audio).all() and .01 < peak < 1
    assert np.std(audio[0]-audio[1]) > .001
    assert np.max(np.abs(audio[:, -1000:])) < .001
