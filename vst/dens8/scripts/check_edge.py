"""Analyze EDGE on periodic synthetic inputs and time the built DENS8 instrument."""
import os
import statistics
import tempfile
import time
from pathlib import Path

import numpy as np
from mido import Message
from pedalboard import load_plugin


def shape(x):
    # Full EDGE, with circular history to keep the FFT window periodic.
    previous = np.roll(x, 1)
    root = np.sqrt(1 + .36 * x * x)
    residual = (x + previous) * (1 / (root + np.roll(root, 1)) - .5)
    return 1.18 * (x + .6 * residual)


def alias_db(y, fundamental):
    bins = abs(np.fft.rfft(y))
    reference = bins[fundamental]
    bins[fundamental::2 * fundamental] = 0
    return 20 * np.log10(np.linalg.norm(bins) / reference)


def spectrum():
    t = np.arange(65536) * (2 * np.pi / 65536)
    for k in (8003, 12001):
        x = 2 * np.sin(k * t)
        direct = 1.18 * x * (.4 + .6 / np.sqrt(1 + .36 * x * x))
        before, after = alias_db(direct, k), alias_db(shape(x), k)
        print(f"bin {k} direct {before:.2f} dBc EDGE {after:.2f} dBc")
        assert after < before - 8
    # A sum-stage saturator produces a 2f1 - f2 component between unrelated voices.
    a, b = 601, 809
    x, y = np.sin(a * t), np.sin(b * t)
    separate = abs(np.fft.rfft(shape(x) + shape(y)))
    bus = abs(np.fft.rfft(shape(x + y)))
    for name, bins in (("per voice", separate), ("bus", bus)):
        print(name, "IMD", round(20 * np.log10(bins[2*a-b] / bins[a]), 2), "dBc")
    assert separate[2*a-b] < bus[2*a-b] * 1.e-5


def benchmark():
    bundle = Path(__file__).resolve().parents[1] / "ignore/dens8/OB-Xf_artefacts/Release/VST3/DENS8.vst3"
    synth = load_plugin(str(bundle))
    for key, value in dict(polyphony_voices=1, unison=0, amp_env_sustain=1).items():
        synth.parameters[key].raw_value = value
    notes = [Message("note_on", note=i + 36, velocity=86, time=0) for i in range(32)]
    for rate in (44100, 48000, 96000):
        for block in (64, 512):
            timings = [[], []]
            for edge in [0, 1, 1, 0] * 4:
                synth.parameters["dens8_edge"].raw_value = edge
                start = time.process_time()
                audio = synth(notes, duration=.55, sample_rate=rate, buffer_size=block)
                timings[edge].append(time.process_time() - start)
                assert np.isfinite(audio).all() and np.max(abs(audio)) > 0
            off, on = [statistics.median(v) / .55 * 100 for v in timings]
            print(f"{rate} Hz {block} samples, CPU time / duration {off:.2f}% → {on:.2f}%, relative {100*(on/off-1):+.2f}%")


if __name__ == "__main__":
    spectrum()
    with tempfile.TemporaryDirectory() as folder:
        os.environ["DENS8_DOCUMENT_FOLDER"] = folder
        benchmark()
