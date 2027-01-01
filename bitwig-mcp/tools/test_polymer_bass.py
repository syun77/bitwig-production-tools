import unittest
from unittest.mock import patch

import polymer_bass as bass


class PolymerBassTest(unittest.TestCase):
    def test_uses_live_paths_and_choice_ids(self):
        modules = {"Wavetable": ["PHASE_MOD", "TABLE_INDEX", "UNISON", "UNISON_SPREAD"],
                   "XP": ["FILTER_TYPE", "RESONANCE", "CUTOFF"],
                   "Random": ["AMOUNT", "RATE", "TIMEBASE", "SMOOTH"], "Macro": ["VALUE"]}
        state = {"modules": [{"module": "X/8/" + name, "controls": {k: "/" + k for k in keys}}
                             for name, keys in modules.items()],
                 "parameters": [{"parameter": "/FILTER_TYPE", "labels": {"19": "Notch"}}],
                 "sources": ["MOD/8/Macro/SOURCE", "MOD/9/Random/RANDOM"], "routes": []}
        values = {}

        def write(tool, **args):
            if tool == "polymer_parameters":
                values.update(args["values"])
            else:
                state["routes"].append(dict(args, enabled=True))

        self.assertEqual("/VALUE", bass.program(state, write, lambda: state))
        self.assertEqual(19, values["/FILTER_TYPE"])
        self.assertEqual(0, values["/AMOUNT"])
        self.assertEqual(["/AMOUNT", "/PHASE_MOD", "/TABLE_INDEX"],
                         [r["target"] for r in state["routes"]])

    def test_project_mismatch_stops_before_insert(self):
        with patch.object(bass, "call", return_value={"project_name": "Other"}) as call:
            with self.assertRaises(RuntimeError):
                bass.build("Test", 0)
            call.assert_called_once_with("project_snapshot")

    def test_duplicate_modules_fail_closed(self):
        with self.assertRaises(RuntimeError):
            bass.module({"modules": [{"module": "MOD/2/Random"}, {"module": "MOD/3/Random"}]}, "Random")
