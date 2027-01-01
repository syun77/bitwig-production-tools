"""Offline CPU seconds per second of audio for the installed macOS VST3."""
from pathlib import Path
from statistics import median
from time import process_time

import numpy as np
import pedalboard
from mido import Message


def run():
    path = Path.home() / 'Library/Audio/Plug-Ins/VST3/Prism XT.vst3'
    synth = pedalboard.load_plugin(str(path))
    assert synth.name == 'Prism XT' and synth.parameters['px_engine_prism'].raw_value == 1
    for rate in (48000, 96000):
        for count, voices, smart in [(4, 12, True), (24, 32, True), (24, 32, False)]:
            synth.parameters['px_saw_voices'].raw_value = (voices-1)/31
            synth.parameters['px_smart_unison'].raw_value = float(smart)
            notes = [(Message('note_on', note=i+42, velocity=40).bytes(), 0.)
                     for i in range(count)]
            costs = []
            for repeat in range(4):
                start = process_time()
                audio = synth(notes, duration=1., sample_rate=rate, num_channels=2, buffer_size=256)
                costs.append(100*(process_time()-start))
                assert np.isfinite(audio).all() and np.max(np.abs(audio)) > .001
            print(rate, count, voices, smart, 'CPU median %.1f%%' % median(costs[1:]),
                  'samples', [round(x, 1) for x in costs[1:]], flush=True)


if __name__ == '__main__':
    run()
