import unittest
from unittest.mock import patch
import fm4_voices as fm


class Fm4VoicesTest(unittest.TestCase):
    def test_live_control_paths_and_routes(self):
        for kind, spec in fm.VOICES.items():
            mods = [{"module": "MOD/5/ADSR", "controls": {k: "a/" + k for k in
                     ("ATTACK", "DECAY", "SUSTAIN", "RELEASE", "DEPTH")}},
                    {"module": "MOD/8/Classic LFO", "controls": {k: "b/" + k for k in
                     ("RATE_MODE", "RATE_BEAT", "RATE", "SHAPE", "PHASE", "RETRIGGER", "BIPOLAR", "DEPTH")}}]
            mods.extend({"module": f"FX/{i}/uuid/{name}"} for i, (name, _) in enumerate(spec[-1]))
            values, routes, modes, stack, matrix = fm.plan(kind, {"modules": mods})
            self.assertLessEqual(len(values), 64)
            self.assertEqual(stack, 4 if kind in ("keys", "pads") else 1)
            self.assertTrue(all(0 <= v <= 1 for v in matrix.values()))
            if kind == "pads":
                self.assertIn(("MOD/5/ADSR/EG", "b/DEPTH", .7), routes)
                self.assertFalse(modes["MOD/8/Classic LFO"])
                self.assertEqual(values["b/RETRIGGER"], 1)

    @patch.object(fm, "call")
    def test_wrong_project_before_insert(self, call):
        call.return_value = {"project_name": "Other"}
        with self.assertRaises(RuntimeError):
            fm.build("Lab", 0, "bass")
        call.assert_called_once_with("project_snapshot")

    @patch.object(fm, "call")
    def test_verify_only_detects_changed_matrix_without_writing(self, call):
        state = {"modules": [{"module": "FX/0/id/Filter"}], "voices": 1, "polyphony": 1}
        values, routes, _, _, _ = fm.plan("bass", state)
        state["parameters"] = [dict(parameter=k, value=v) for k, v in values.items()]
        state["routes"] = [dict(source=s, target=t, amount=a, enabled=True) for s, t, a in routes]
        cells = [dict(source=s, destination=d, amount=0) for s in ("OP1","OP2","OP3","OP4","noise")
                 for d in range(1,5)]
        call.side_effect = [state, state, {"cells": cells}]
        with self.assertRaisesRegex(RuntimeError, "mismatch"):
            fm.program("Lab", 0, "bass", verify_only=True)
        self.assertTrue(all(c.kwargs["action"] == "list" for c in call.call_args_list))
