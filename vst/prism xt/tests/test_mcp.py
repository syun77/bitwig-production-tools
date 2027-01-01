import sys
from pathlib import Path
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import prism_mcp as px


class Test(unittest.TestCase):
    def setUp(self):
        self.product = px.PRODUCT + ":1"
        self.value = .5
        self.addr = dict(project_name="Test", track_index=0, device_index=0)
        self.args = dict(**self.addr, page="Easy", name="PX Easy Size", value=.7)
        self.duplicate = False

    def call(self, tool, **kw):
        row = dict(name="PX Easy Size", value=self.value, parameter="P")
        if tool == "plugin_status":
            return dict(plugin_id=self.product, target_id="ticket", transport_blocks_write=False, **row)
        if tool == "plugin_parameters":
            return {"parameters": [dict(name="PX Engine Prism", value=1), row] + [row]*self.duplicate}
        self.assertEqual(tool, "plugin_set_checked")
        self.assertEqual(kw["target_id"], "ticket")
        self.assertEqual(kw["from"], self.value)
        self.value = kw["to"]

    def test_guard(self):
        for v in [2, float("nan"), -1]:
            with self.assertRaises(ValueError):
                px.execute("prism_set_macro", dict(self.args, value=v), self.call)
        self.duplicate = True
        with self.assertRaises(ValueError):
            px.execute("prism_set_macro", self.args, self.call)
        self.duplicate = False
        self.product = "other"
        with self.assertRaises(ValueError):
            px.execute("prism_set_macro", self.args, self.call)
        self.assertEqual(self.value, .5)

    def test_write(self):
        self.assertEqual(px.execute("prism_set_macro", self.args, self.call), {"PX Easy Size": .7})
        gen = lambda: px.execute("prism_generate_variations", dict(self.addr, seed=3), self.call)
        self.assertEqual(gen(), gen())
        self.assertEqual(self.value, .7)


if __name__ == "__main__":
    unittest.main()
