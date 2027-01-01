import unittest
from unittest.mock import patch
from phase4_studies import bass_motion, build


class PhaseBassTest(unittest.TestCase):
    def test_paths_follow_inserted_module(self):
        for style in ("reese", "donk"):
            calls = []
            path = "MOD/7/Random"

            def edit(tool, action="list", **args):
                calls.append((action, args))
                if action == "modulator":
                    return {"module": path}
                if action == "list":
                    return {"modules": [{"module": path, "controls": {
                        k: "REMOTE/11/"+k for k in ("TIMEBASE", "RATE", "SMOOTH", "BIPOLAR", "AMOUNT")}}]}

            bass_motion(edit, style)
            self.assertEqual(calls[2][1]["values"]["REMOTE/11/TIMEBASE"], "Half note")
            self.assertEqual(calls[3][1]["source"], path+"/RANDOM")
            self.assertEqual(calls[3][1]["target"], "CONTENTS/PM21" if style == "donk"
                             else "CONTENTS/SHAPE_AMOUNT_2")
            if style == "donk":
                self.assertEqual(calls[4][1]["source"], "CONTENTS/FEG")

    def test_no_insert_on_occupied_track(self):
        with patch("phase4_studies.call", side_effect=[
            dict(project_name="Test", audio_engine_active=True, transport=dict(playing=False, recording=False)),
            [dict(index=0, type="instrument", is_selected=True)], dict(devices=[{}])
        ]) as mock:
            with self.assertRaises(RuntimeError):
                build("Test", 0, "donk")
            self.assertEqual(mock.call_count, 3)
