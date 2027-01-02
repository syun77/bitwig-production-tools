import io
import json
import math
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import studio
from studio import automation, master, midi, mix, project, synth
from studio.core import invoke, rollback


class RegistryTest(unittest.TestCase):
    def test_schema_safe_defaults(self):
        self.assertEqual(len(studio.schemas()), 51)
        for k, s in studio.schemas().items():
            self.assertEqual(s["name"], k)
            p = s["inputSchema"]["properties"]
            if "dry_run" in p:
                self.assertIs(p["dry_run"]["default"], True)

    def test_reject_untyped_and_unknown(self):
        for kw in [{"pattern": "ride", "bars": True}, {"pattern": "ride", "junk": 1}, {}]:
            with self.assertRaises(ValueError):
                invoke(None, "midi_drum_pattern", kw)

    def test_rollback_order(self):
        seen = []
        with self.assertRaisesRegex(ValueError, "test"), rollback() as undo:
            undo.extend([lambda: seen.append(1), lambda: seen.append(2)])
            raise ValueError("test")
        self.assertEqual(seen, [2, 1])

    def test_rollback_failure_reported(self):
        with self.assertRaisesRegex(RuntimeError, "Rollback incomplete"), rollback(always=True) as undo:
            undo.append(lambda: 1 / 0)

    def test_stdio(self):
        client = Mock(workflows=set(studio.TOOLS))
        commands = [
            {"id": 0, "method": "initialize"},
            {"method": "notifications/initialized"},
            {"id": 1, "method": "tools/list"},
            {
                "id": 2,
                "method": "tools/call",
                "params": {"name": "midi_drum_pattern", "arguments": {"pattern": "hats"}},
            },
        ]
        out = io.StringIO()
        with (
            patch("sys.stdin", io.StringIO("\n".join(map(json.dumps, commands)))),
            patch("sys.stdout", out),
        ):
            studio.serve(lambda *args: (client, studio.schemas()), 0, 0, 0)
        rows = [json.loads(x) for x in out.getvalue().splitlines()]
        self.assertEqual([x["id"] for x in rows], [0, 1, 2])
        self.assertFalse(rows[-1]["result"]["isError"])
        client.close.assert_called_once()


class SynthTest(unittest.TestCase):
    def test_all_recipes(self):
        self.assertEqual(len(synth.RECIPES), 12)
        for key, (instrument, *_) in synth.RECIPES.items():
            osc, values, mat = synth.recipe(instrument, key)
            self.assertTrue(values)
            if instrument == "FM-4":
                self.assertTrue(mat)
            if instrument == "Polymer":
                self.assertTrue(osc)

    def test_resolve_amp_by_module_identity(self):
        s = {
            "device_name": "Polymer",
            "modules": [
                {"module": "GRID/1/ADSR", "controls": {"ATTACK": "REMOTE/1/4/Attack"}},
                {"module": "GRID/3/ADSR", "controls": {"ATTACK": "REMOTE/1/0/Attack"}},
            ],
        }
        self.assertEqual(synth.aliases(s)["amp.attack"], "REMOTE/1/4/Attack")

    def test_synth_wav_omits_live_fields(self):
        ctx = Mock()
        synth.native_synth_validate(ctx, wav_path="/tmp/example.wav", expected_pitch=69)
        self.assertNotIn("end_beat", ctx.call.call_args.kwargs)
        ctx.edit.assert_not_called()

    def test_automated_control_refusal(self):
        ctx = Mock()
        state = {
            "device_name": "Polysynth",
            "parameters": [{"parameter": "CONTENTS/F1FREQ", "automated": True}],
        }
        with (
            patch.object(synth, "inspect_synth", return_value=state),
            self.assertRaisesRegex(ValueError, "Automated"),
        ):
            synth.program(ctx, "Lab", 1, filter={"cutoff_hz": 2000}, dry_run=False)
        ctx.edit.assert_not_called()


class AutomationTest(unittest.TestCase):
    def test_units(self):
        r = {
            "parameter": "CONTENTS/F1FREQ",
            "control": {"minimum": 0, "maximum": 120, "display_value": "440 Hz"},
        }
        self.assertAlmostEqual(automation.normalize(0.44, "kHz", r), 69 / 120)
        with self.assertRaises(ValueError):
            automation.normalize(0, "dB", r)
        r = {
            "parameter": "CONTENTS/ATTACK",
            "control": {"minimum": -4, "maximum": -1, "display_value": "10 ms"},
            "bpm": 120,
        }
        self.assertAlmostEqual(automation.normalize(0.02, "beats", r), 2 / 3)

    def test_collision_preflight(self):
        ctx = Mock(name="move")
        ctx.name = "arrangement_move_with_automation"
        ctx.call.return_value = {
            "tracks": [{"index": 0, "clips": [{"start_beat": 0, "end_beat": 4, "content_note_count": 3}]}]
        }
        with (
            patch.object(automation, "read", return_value=[{"beat": 6}]),
            self.assertRaisesRegex(ValueError, "occupied"),
        ):
            automation.relocate(ctx, "Lab", [0], [{"track_index": 0, "parameter": "pan"}], 0, 4, 4, False)
        ctx.edit.assert_not_called()

    def test_undo_first_move(self):
        ctx = Mock()
        ctx.name = "arrangement_move_with_automation"
        ctx.call.return_value = {
            "tracks": [
                {"index": i, "clips": [{"start_beat": 0, "end_beat": 4, "content_note_count": 3}]}
                for i in [0, 1]
            ]
        }
        with (
            patch.object(automation, "move_clip", side_effect=[None, ValueError("busy"), None]) as move,
            self.assertRaisesRegex(ValueError, "busy"),
        ):
            automation.relocate(ctx, "Lab", [0, 1], [], 0, 4, 4, False)
        self.assertEqual(move.call_args.args, (ctx, 0, 4, 0))


class MidiTest(unittest.TestCase):
    def setUp(self):
        self.notes = [midi.note(t, k, 1, 90) for t in (0, 1) for k in (60, 64, 67)]

    def test_chord_and_scale(self):
        chords = invoke(None, "midi_chord_detect", {"notes": self.notes})["chords"]
        self.assertEqual(chords[0]["candidates"], [{"root": 0, "quality": "major"}])
        self.assertEqual(
            len(
                invoke(None, "midi_scale_validate", {"notes": self.notes, "scale": [0, 7]})[
                    "out_of_scale"
                ]
            ),
            2,
        )

    def test_variation_reproducible(self):
        opts = {"notes": self.notes, "seed": 43}
        for op in (
            "note_density",
            "velocity_curve",
            "octave_layer",
            "gate_pattern",
            "arpeggiate",
            "voice_leading",
            "variation",
        ):
            a = invoke(None, "midi_" + op, opts)["notes"]
            self.assertEqual(a, invoke(None, "midi_" + op, opts)["notes"])
            self.assertTrue(all(n["duration_beats"] > 0 and n["start_beat"] >= 0 for n in a))

    def test_snare_build(self):
        r = invoke(None, "midi_drum_pattern", {"pattern": "snare_build", "bars": 16})
        self.assertEqual(r["length_beats"], 64)
        self.assertLessEqual(max(n["start_beat"] + n["duration_beats"] for n in r["notes"]), 63)
        self.assertGreater(r["notes"][-1]["velocity"], r["notes"][0]["velocity"])

    def test_song_plan(self):
        ctx = Mock()
        ctx.call.return_value = {"markers": []}
        m = midi.arrangement_build_song(
            ctx,
            "Lab",
            {"start_bar": 1, "bars": 16},
            [{"name": "A", "roles": ["all"], "bars": 208}],
            {"lead": [1], "bass": [2]},
        )
        self.assertEqual(m["end_beat"], 896)
        self.assertTrue(ctx.edit.call_args.kwargs["dry_run"])


class MixingTest(unittest.TestCase):
    def test_fft_band(self):
        with patch.object(
            mix, "pcm", return_value=[math.sin(i * 440 * math.tau / 44100) for i in range(8192)]
        ):
            d = mix.mix_spectrum(None, "test")
            self.assertGreater(d["ratios"][6], 0.99)
            self.assertAlmostEqual(sum(d["ratios"]), 1)

    def test_decay_overlap(self):
        d = mix.low_stats([1] * 441 + [0] * 441, [0] * 441 + [1] * 441)
        self.assertEqual(d["overlap_seconds"], 0)
        self.assertEqual(d["kick_decay_ms"], 10)

    def test_dynamics(self):
        d = mix.dynamics(ratio=4, release_ms=100)
        self.assertEqual(d["HIGH_RATIO"], 0.75)
        self.assertAlmostEqual(d["RELEASE"], -1)

    def test_isolate_restore_failure(self):
        p = {
            36: {"active": True, "solo": False, "mute": True},
            42: {"active": True, "solo": False, "mute": False},
        }
        ctx = Mock()
        ctx.edit.side_effect = ValueError("render failed")
        with (
            patch.object(mix, "drum", return_value=p),
            patch.object(mix, "pad_switch") as switch,
            self.assertRaises(ValueError),
        ):
            mix.isolate(ctx, 0, 0, 36, 0, 8, "x")
        self.assertEqual(switch.call_count, 4)
        self.assertEqual(switch.call_args.args[-2:], (True, False))

    def test_master_restore_on_failure(self):
        ctx = Mock()
        state = {
            "WIDTH": 1.12,
            "PAN": 0,
            "AMPLITUDE": 0,
            "VOLUME": 1,
            "INVERT_LEFT": 0,
            "INVERT_RIGHT": 0,
            "PAN_SWAP": 0,
        }

        def edit(name, **kw):
            if name == "master_chain_list":
                return {"devices": ["Tool"]}
            if name == "master_device_parameters":
                for k, v in kw.get("values", {}).items():
                    state[k[9:]] = v
                return {
                    "device_name": "Tool",
                    "parameters": [{"parameter": "CONTENTS/" + k, "value": v} for k, v in state.items()],
                }
            self.assertEqual(state["WIDTH"], 1)
            raise ValueError("render failure")

        ctx.edit.side_effect = edit
        with tempfile.TemporaryDirectory() as temp, self.assertRaisesRegex(ValueError, "render failure"):
            master.master_bypass_render(ctx, "Lab", str(Path(temp) / "x.wav"), 0, 8, False)
        self.assertEqual(state["WIDTH"], 1.12)

    def test_peak_overshoot(self):
        rating = master.score(
            {"lra_lu": 7, "integrated_lufs": -14, "true_peak_dbtp": -0.4}, -14, -1, 6, []
        )
        self.assertAlmostEqual(rating["penalty"], 6)

    def test_project_diff(self):
        self.assertEqual(
            project.differences({"a": 1, "b": 1}, {"a": 1, "b": 2}), {"b": {"before": 1, "after": 2}}
        )


class SafetyTest(unittest.TestCase):
    def test_master_enable_state(self):
        ctx = Mock()
        enabled = [1, 0]

        def edit(name, **kw):
            if name == "master_chain_list":
                return {"devices": ["Limiter", "Other"]}
            if name == "master_device_parameters":
                i = kw["device_index"]
                if "values" in kw:
                    enabled[i] = kw["values"]["DEVICE/ENABLED"]
                return {
                    "device_name": ["Limiter", "Other"][i],
                    "parameters": [{"parameter": "DEVICE/ENABLED", "value": enabled[i]}],
                }
            self.assertEqual(enabled, [0, 0])
            raise ValueError("failed")

        ctx.edit.side_effect = edit
        with tempfile.TemporaryDirectory() as d, self.assertRaisesRegex(ValueError, "failed"):
            master.master_bypass_render(ctx, "Lab", str(Path(d) / "t.wav"), 0, 4, False)
        self.assertEqual(enabled, [1, 0])

    def test_mix_transaction_rejects_peak(self):
        ctx = Mock()
        ctx.edit.side_effect = [
            {"plan_id": "p"},
            {"status": "complete", "tracks": {"0": {"peak_dbfs": -0.2}}},
        ]
        ctx.call.side_effect = [{"status": "verified", "change_id": "c"}, {"status": "restored"}]
        with self.assertRaisesRegex(ValueError, "peak"):
            mix.mix_transaction(
                ctx, "Lab", [{"track_index": 0, "values": {"volume_db": -10}}], 0, 4, False, False, -1
            )
        ctx.call.assert_called_with("batch_revert", change_id="c")

    def test_restore_conflict_does_not_overwrite(self):
        ctx = Mock()
        ctx.edit.return_value = {
            "device_name": "Tool",
            "parameters": [{"parameter": "CONTENTS/WIDTH", "value": 1.05}],
        }
        with self.assertRaisesRegex(ValueError, "Conflicting"):
            master.set_checked(ctx, 0, "Tool", {"WIDTH": 1.1}, {"WIDTH": 1})
        self.assertEqual(ctx.edit.call_count, 1)

    def test_neutral_synth_settings(self):
        for instrument in synth.READ:
            _, edits, _ = synth.recipe(instrument, "init")
            self.assertIn("amp.attack", edits)
            self.assertIn("amp.release", edits)

    def test_protect_existing_file(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "mix.wav"
            p.write_bytes(b"keep")
            with self.assertRaisesRegex(ValueError, "new absolute"):
                studio.core.output(p)
            self.assertEqual(p.read_bytes(), b"keep")

    def test_drum_keys_not_counted_as_low_pitches(self):
        ctx = Mock()
        clip = {
            "start_beat": 0,
            "end_beat": 4,
            "content_note_count": 3,
            "index": 0,
            "content_ref": "phrase",
        }
        state = {"tracks": [{"index": 0, "clips": [clip]}]}
        ctx.call.side_effect = [{"tracks": [{"index": 0, "devices": [{"name": "Drum Machine"}]}]}]
        with (
            patch.object(midi, "summary", return_value=state),
            patch.object(midi, "markers", return_value=[]),
            patch.object(
                midi,
                "detail",
                return_value={
                    **clip,
                    "notes": [
                        {"content_beat": 0, "duration_beats": 1, "channel": 0, "midi_note": k}
                        for k in (36, 38, 42)
                    ],
                },
            ),
        ):
            self.assertEqual(midi.arrangement_validate_song(ctx, "Lab", 1)["issue_count"], 0)
            self.assertEqual(
                midi.arrangement_validate_song(ctx, "Lab", 1, drum_tracks=[])["by_type"],
                {"low_density": 1},
            )
