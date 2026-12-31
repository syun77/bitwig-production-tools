"""Compare the dry and wet fixtures produced by PHAZ6_RENDER."""
from pathlib import Path
import numpy as np

folder = Path(__file__).resolve().parents[1] / "build/test-library"
dry = np.memmap(folder/"factory-dry.f32","f","r").reshape(1056,2,288,1,256)
wet = np.memmap(folder/"factory-wet.f32","f","r").reshape(1056,2,288,2,256)
peaks, gains = [], []
for slot,(before,after) in enumerate(zip(dry,wet),1):
    assert np.isfinite(after).all(), slot
    peak = np.max(np.abs(after))
    assert 1e-7 < peak < 1, (slot,peak)
    assert np.max(np.abs(after-before)) > 1e-7, slot
    # AT&T- RING is silent at MIDI 72 even dry. Preserve keyboard splits.
    sounding = np.max(np.abs(before),axis=(1,2,3)) > 1e-7
    np.testing.assert_array_equal(np.max(np.abs(after),axis=(1,2,3)) > 1e-7, sounding)
    peaks.append(peak)
    gains.append(10*np.log10(np.mean(after**2)/np.mean(before**2)))
print("PASS 1056 stereo presets, peak",max(peaks),"RMS change dB",np.percentile(gains,[0,50,100]))

# Optional reference rendered by v0.9.13 with the same notes and the same FX.
baseline = folder/"factory-0913.f32"
if baseline.is_file():
    reference = np.memmap(baseline,"f","r").reshape(wet.shape)
    changed = 0
    levels = []
    for slot,(old,new) in enumerate(zip(reference,wet),1):
        if np.array_equal(old,new):
            continue
        changed += 1
        delta = 10*np.log10(np.mean(new**2)/np.mean(old**2))
        assert abs(delta) <= 3, (slot,delta)
        levels.append(delta)
    assert changed==543, changed
    print("PASS 543 changed, 513 sample-identical, Pluck RMS delta dB",np.percentile(levels,[0,50,100]))
