"""Check the macOS DENS8 build, optionally alongside an original OB-Xf bundle."""
import os
import plistlib
import re
import sys
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
from mido import Message
from pedalboard import load_plugin

root = Path(__file__).resolve().parents[1]
bundle = root / "ignore/dens8/OB-Xf_artefacts/Release/VST3/DENS8.vst3"
info = plistlib.loads((bundle / "Contents/Info.plist").read_bytes())
assert info["CFBundleIdentifier"] == "audio.phaz6.dens8"
assert info["CFBundleName"] == "DENS8"
source = root / "assets/installer/Surge Synth Team/OB-Xf/Patches"
factory = bundle / "Contents/Resources/DENS8/Patches"
patches = list(source.rglob("*.fxp"))
assert patches
for patch in patches:
    assert patch.read_bytes() == (factory / patch.relative_to(source)).read_bytes()

with TemporaryDirectory() as tmp:
    os.environ["DENS8_DOCUMENT_FOLDER"] = tmp
    os.environ["OBXF_DOCUMENT_FOLDER"] = tmp
    user = Path(tmp) / "PHAZ6 Audio/DENS8"
    old = Path(tmp) / "Surge Synth Team/OB-Xf"
    synth = load_plugin(str(bundle))
    assert synth.name == "DENS8" and synth.is_instrument
    assert (user / "Patches").is_dir() and not old.exists()
    default = (factory / "Basses/A Modern Day Warrior.fxp").read_bytes()
    cutoff = float(re.search(rb' FilterCutoff="([^"]+)"', default)[1])
    assert abs(synth.parameters["filter_cutoff_hz"].raw_value - cutoff) < 1e-5
    macro_keys = [f"dens8_m{i}_{name}" for i, name in enumerate(("brightness", "detune", "attack", "tail"),1)]
    assert all(synth.parameters[key].raw_value == 0 for key in macro_keys)
    for i, key in enumerate(macro_keys,1):
        synth.parameters[key].raw_value = i / 4
    macro_state = synth.raw_state
    for key in macro_keys:
        synth.parameters[key].raw_value = 0
    synth.raw_state = macro_state
    for i, key in enumerate(macro_keys,1):
        assert synth.parameters[key].raw_value == i / 4
        synth.parameters[key].raw_value = 0
    print("PASS four host macro levels and VST3 state")
    edge = synth.parameters["dens8_edge"]
    assert edge.raw_value == 0
    edge.raw_value = .73
    edge_state = synth.raw_state
    synth.raw_state = macro_state
    assert edge.raw_value == 0
    synth.raw_state = edge_state
    assert abs(edge.raw_value - .73) < 1e-6
    edge.raw_value = 0
    print("PASS EDGE default and host recall")
    bridge = {"dens8_edge", "dens8_editor_state", "dens8_view"} | {
        f"dens8_m{m}_route_{j}" for m in range(1, 5) for j in range(1, 9)}
    assert bridge <= set(synth.parameters)
    assert synth.parameters["dens8_editor_state"].raw_value == 0
    for value in (.5, 1, 0):
        synth.parameters["dens8_view"].raw_value = value
        assert synth.parameters["dens8_view"].raw_value == value
    print("PASS view selector and 32 route outputs")
    if len(sys.argv) > 1:
        original = load_plugin(str(Path(sys.argv[1]).resolve()))
        assert original.name == "OB-Xf" and (old / "Patches").is_dir()
        assert set(original.parameters) == set(synth.parameters) - set(macro_keys) - bridge
        before = original.parameters["filter_cutoff_hz"].raw_value
    key = "filter_cutoff_hz"
    synth.parameters[key].raw_value = 0.46
    state = synth.raw_state
    synth.parameters[key].raw_value = 0.85
    synth.raw_state = state
    assert abs(synth.parameters[key].raw_value - 0.46) < 1e-4
    if len(sys.argv) > 1:
        assert original.parameters[key].raw_value == before
    for rate, block in [(44100, 512), (48000, 128)]:
        audio = synth([Message("note_on", note=60, velocity=90),
                       Message("note_off", note=60, time=0.35)],
                      duration=1, sample_rate=rate, buffer_size=block)
        assert audio.shape == (2, rate) and np.isfinite(audio).all()
        assert np.abs(audio).max() > 1e-5
        print(rate, audio.shape, np.abs(audio).max())
    print(synth.name, len(synth.parameters), "parameters,", len(patches), "patches")
