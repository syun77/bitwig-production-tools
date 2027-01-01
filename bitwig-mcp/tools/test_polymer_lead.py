import unittest
from pathlib import Path
from unittest.mock import patch

import polymer_lead


class LeadTest(unittest.TestCase):
    def test_refuses_nonempty_track(self):
        with patch.object(polymer_lead, "call", side_effect=[
                dict(project_name="Lab", audio_engine_active=True, transport=dict(playing=False, recording=False)),
                [dict(index=0, type="instrument", is_selected=True)], dict(devices=["existing"])]) as call:
            with self.assertRaises(RuntimeError):
                polymer_lead.build("Lab", 0, self.wave())
            self.assertEqual(call.call_count, 3)

    def wave(self):
        import tempfile
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        path = Path(directory.name) / "test.wt"
        path.write_bytes(b"test")
        return path

    def test_missing_wave_prevents_insertion(self):
        with patch.object(polymer_lead, "call") as call:
            with self.assertRaises(FileNotFoundError):
                polymer_lead.build("Lab", 1, self.wave().with_name("missing.wt"))
            call.assert_not_called()

    def test_fx_preflight(self):
        root = self.wave().parent
        with patch.object(polymer_lead, "call", side_effect=lambda tool, query, format:
                          {"devices": [{"name": query, "id": query}]}) as call:
            with self.assertRaises(FileNotFoundError):
                polymer_lead.prepare_fx(root)
            call.assert_not_called()
            for _, path, _ in polymer_lead.EFFECTS:
                if path:
                    (root / path).parent.mkdir(parents=True, exist_ok=True)
                    (root / path).touch()
            effects = polymer_lead.prepare_fx(root)
            self.assertEqual([e[1] for e in effects], ["Hi Distortion", None, "Smooth Verb", "Multi-Compression"])
            self.assertEqual(effects[1][2]["CONTENTS/PATTERN"], 2)
            self.assertAlmostEqual(10 ** effects[2][2]["CONTENTS/REVERB_TIME"], 2)

    def test_scope(self):
        events = []

        def row(path, keys):
            return dict(module=path, controls={key: key for key in keys.split()})

        def edit(i, action="list", **kwargs):
            events.append((i, action, kwargs))
            if i:
                return dict(modules=[row("GRID/4/Low-pass MG", "CUTOFF"), row("GRID/14/Wavetable", "UNISON UNISON_DETUNE UNISON_SPREAD")])
            return dict(modules=[row("GRID/4/Low-pass MG", "CUTOFF"), row("GRID/14/Scrawl", "PITCH"), row("GRID/1/ADSR", ""),
                                 row("MOD/3/ADSR", "ATTACK DECAY SUSTAIN RELEASE DEPTH"),
                                 row("MOD/4/LFO", "TIMEBASE RATE TRIGGER DEPTH FORM")],
                        sources=["MOD/3/ADSR/EG", "MOD/4/LFO/LFO"])

        polymer_lead.program(edit, self.wave())
        self.assertEqual([(i, args["amount"]) for i, a, args in events if a == "route"], [(0, .6), (0, 1)])
        self.assertEqual([i for i, a, args in events if a == "wavetable"], [1])
        rate, = [args["values"]["RATE"] for i, a, args in events
                 if i == 0 and a == "set" and "RATE" in args["values"]]
        self.assertAlmostEqual(10**rate, .25)
        self.assertEqual(events[-1][2]["values"]["UNISON"], 7)
