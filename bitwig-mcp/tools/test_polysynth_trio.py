import unittest
from unittest.mock import patch
import polysynth_trio as trio


class TrioTest(unittest.TestCase):
    def test_plans(self):
        modules = []
        for name, keys in [("ADSR", "ATTACK DECAY SUSTAIN RELEASE DEPTH"),
                           ("Classic LFO", "RATE_MODE RATE_BEAT RATE SHAPE BIPOLAR DEPTH")]:
            modules.append(dict(module="MOD/2/" + name, controls={k: name + "/" + k for k in keys.split()}))
        for kind, target in zip(("bass", "pluck", "pad"), ("NOISE", "OSCMIX", "F1FREQ")):
            values, routes, modes = trio.plan(kind, dict(modules=modules))
            self.assertEqual(routes[0][1], "CONTENTS/" + target)
            self.assertEqual(values["CONTENTS/OSC1_UNISON_VOICES"], 5)
            self.assertEqual(modes["MOD/2/ADSR"], kind == "pad")
            self.assertEqual(len(routes), 1 if kind == "bass" else 4)
            self.assertEqual(len(trio.effects(kind)), 4)

    @patch("polysynth_trio.call")
    def test_occupied_track(self, call):
        call.side_effect = [dict(project_name="Test", audio_engine_active=True,
                                 transport=dict(playing=False, recording=False)),
                            [dict(index=0, type="instrument", is_selected=True)], dict(devices=[{}])]
        with self.assertRaises(RuntimeError):
            trio.build("Test", 0, "bass")
        self.assertEqual(call.call_count, 3)

    @patch("polysynth_trio.call")
    def test_wrong_project(self, call):
        call.return_value = dict(project_name="Other")
        with self.assertRaises(RuntimeError):
            trio.program("Test", 0, "pad", True)
        call.assert_called_once_with("project_snapshot")
