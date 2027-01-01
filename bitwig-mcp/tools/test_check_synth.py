import unittest
from unittest.mock import patch
from check_synth import check, verify


class Fake:
    def __init__(self, product):
        self.product = product
        self.project = "Test"
        self.calls = []
        self.values = {f"p{i}": 0 for i in range(1, 5)}
        self.values["other"] = .45
        self.switch = self.side_effect = False

    def __call__(self, name, **args):
        self.calls.append(name)
        if name == "project_snapshot":
            return dict(project_name=self.project, selected_track=dict(index=0), audio_engine_active=True,
                        transport=dict(playing=False, recording=False))
        if name == "plugin_status":
            return dict(parameter_count=5, transport_blocks_write=False)
        if name == "plugin_parameters":
            return dict(parameters=[dict(parameter=k, value=v, name=k) for k, v in self.values.items()])
        op = name.removeprefix(self.product + "_")
        if op == "inspect":
            if self.product == "morph":
                keys = ("Osc1Pos", "Osc1Bend", "FilterCutoff", "AmpRelease")
                return dict(values={k: dict(normalized=0, path=f"p{i}") for i,k in enumerate(keys,1)},
                            editable=True, unsupported=[], target_id="t", revision="r")
            if self.product == "dens8":
                if not args["include_macros"]:
                    raise ValueError()
                macros = {f"M{i}": dict(normalized=0, path=f"p{i}") for i in range(1, 5)}
            else:
                macros = {f"macro{i}": dict(value=0) for i in range(1, 5)}
            return dict(macros=macros, macros_available=True, editable=True, unsupported=[],
                        paths={f"macro{i}.value": f"p{i}" for i in range(1, 5)}, target_id="t", revision="r")
        if op == "plan":
            self.changes = args["changes"]
            if self.switch:
                self.project = "Other"
            return dict(plan_id="p")
        if op == "apply":
            for i, edit in enumerate(self.changes, 1):
                self.values[f"p{i}"] = edit["to"] / (100 if self.product == "phaz6" else 1)
            if self.side_effect:
                self.values["other"] = .7
            return dict(status="verified", target_id="t", revision="r2", change_id="c")
        if op == "audition":
            return dict(status="note_off_sent", track_meter_peak=60)
        if op == "revert":
            for i in range(1, 5):
                self.values[f"p{i}"] = 0
            return dict(status="verified")
        raise ValueError(name)


class TestCheck(unittest.TestCase):
    def test_read_only(self):
        fake = Fake("dens8")
        self.assertTrue(check("dens8", "Test", 0, invoke=fake)["ready"])
        self.assertEqual(fake.calls, ["project_snapshot", "plugin_status", "dens8_inspect"])

    def test_busy_lab_is_read_only(self):
        fake = Fake("dens8")

        def invoke(name, **args):
            data = fake(name, **args)
            if name == "dens8_inspect":
                data.update(view="analog_lab", view_busy=True, editor_state="preview",
                            routes_available=True, routes=[dict(assigned=False), dict(assigned=True, depth=-40)])
            return data

        report = check("dens8", "Test", 0, invoke=invoke)
        self.assertEqual(report["editor_state"], "preview")
        self.assertEqual(report["assigned_routes"], [dict(assigned=True, depth=-40)])
        with self.assertRaises(RuntimeError):
            check("dens8", "Test", 0, round_trip=True, invoke=invoke)
        self.assertNotIn("dens8_plan", fake.calls)

    def test_all_products(self):
        for product in ("dens8", "phaz6", "morph"):
            fake = Fake(product)
            report = check(product, "Test", 0, round_trip=True, invoke=fake)
            self.assertEqual(report["restored"]["max_error"], 0)
            self.assertEqual(fake.changes[-1]["to"], 80 if product == "phaz6" else .8)

    @patch("check_synth.time.sleep")
    def test_failed_second_audition_still_restores_all_products(self, _sleep):
        for product in ("dens8", "phaz6", "morph"):
            with self.subTest(product=product):
                fake = Fake(product)
                before = fake.values.copy()

                def invoke(name, **args):
                    result = fake(name, **args)
                    if name == product + "_audition" and args["revision"] == "r2":
                        result["track_meter_peak"] = 0
                    return result

                with self.assertRaisesRegex(RuntimeError, "track_meter_peak"):
                    check(product, "Test", 0, round_trip=True, audition=True, invoke=invoke)
                self.assertEqual(fake.calls.count(product + "_audition"), 2)
                self.assertEqual(fake.calls.count(product + "_revert"), 1)
                self.assertEqual(fake.values, before)

    def test_switch_stops_apply(self):
        fake = Fake("dens8")
        fake.switch = True
        with self.assertRaisesRegex(RuntimeError, "Project changed"):
            check("dens8", "Test", 0, round_trip=True, invoke=fake)
        self.assertNotIn("dens8_apply", fake.calls)

    def test_unrelated_change_reports_failure_and_reverts_macros_only(self):
        fake = Fake("phaz6")
        fake.side_effect = True
        with self.assertRaisesRegex(RuntimeError, "other"):
            check("phaz6", "Test", 0, round_trip=True, invoke=fake)
        self.assertIn("phaz6_revert", fake.calls)
        self.assertEqual(fake.values["other"], .7)
        self.assertEqual(fake.values["p4"], 0)

    def test_replaced_path(self):
        with self.assertRaisesRegex(RuntimeError, "missing"):
            verify({"old": {}}, {"new": {}})


if __name__ == "__main__":
    unittest.main()
