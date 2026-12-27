import tempfile
import time
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from unittest.mock import patch

from bridge import sv2


class InstallTests(unittest.TestCase):
    def test_two_modes_and_preflight(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            manual = folder / "BitwigReceiver.lua"
            panel = folder / "BitwigReceiverPanel.lua"
            with patch.object(sv2, "ROOT", folder / "mail"), patch.object(sv2, "SCRIPTS", folder):
                panel.write_text("unrelated")
                with self.assertRaises(ValueError):
                    sv2.install()
                self.assertFalse(manual.exists())
                self.assertEqual(panel.read_text(), "unrelated")
                panel.unlink()
                with patch("builtins.print"):
                    sv2.install()
                    sv2.install()
                self.assertIn('local panel = "manual"', manual.read_text())
                self.assertIn('local panel = "panel"', panel.read_text())
                for path in (manual, panel):
                    self.assertNotIn("__MAILBOX__", path.read_text())
                    self.assertIn(str(folder / "mail"), path.read_text())


class ClipTests(unittest.TestCase):
    def setUp(self):
        self.attrs = dict(start_beat=12, end_beat=16, name="合成", loop_enabled=False,
                          play_start_offset_beats=0)
        self.clip = dict(self.attrs, content_note_count=2, notes=[
            dict(content_beat=.5, duration_beats=.25, midi_note=61),
            dict(content_beat=0, duration_beats=.5, midi_note=60),
        ])

    def test_placement_and_order(self):
        lines = sv2.clip_body(self.clip, self.attrs).splitlines()
        self.assertEqual(lines[:2], ["12", "合成"])
        self.assertEqual(lines[2:], ["60 0.000000000 0.500000000", "61 0.500000000 0.250000000"])
        self.assertTrue(sv2.clip_body(self.clip, self.attrs, 0).startswith("0\n"))

    def test_invalid_source(self):
        for changes in (dict(loop_enabled=True), dict(play_start_offset_beats=1),
                        dict(name="other"), dict(start_beat=14)):
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                sv2.clip_body(self.clip, dict(self.attrs, **changes))
        for changes in (dict(content_note_count=3), dict(notes=[])):
            with self.assertRaises(ValueError):
                sv2.clip_body(dict(self.clip, **changes), self.attrs)

    def test_bad_notes(self):
        for changes in (dict(content_beat=.25), dict(midi_note=128),
                        dict(duration_beats=5), dict(duration_beats=float("nan"))):
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                sv2.clip_body(dict(self.clip, notes=[dict(self.clip["notes"][0], **changes),
                                                    self.clip["notes"][1]]), self.attrs)


class MailboxTests(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        root = Path(folder.name)
        mailbox = patch.object(sv2, "ROOT", root)
        mailbox.start()
        self.addCleanup(mailbox.stop)
        self.session = "b" * 32
        path = root / self.session
        path.with_suffix(".ready").touch()
        self.pending = path.with_suffix(".request")
        self.reply = path.with_suffix(".reply")

    def test_matching_reply_only(self):
        self.reply.write_text("old OK stale\n")
        with ThreadPoolExecutor(max_workers=1) as pool:
            future = pool.submit(sv2.request, self.session, "ping")
            deadline = time.monotonic() + 2
            while not self.pending.exists() and time.monotonic() < deadline:
                time.sleep(.01)
            key, action, _ = self.pending.read_text().split()
            self.assertEqual(action, "ping")
            self.reply.write_text(f"{key} OK groups=1\n")
            self.assertEqual(future.result(), "groups=1")
        self.assertFalse(self.pending.exists())

    def test_timeout_withdraws_request(self):
        with self.assertRaises(TimeoutError):
            sv2.request(self.session, "ping", timeout=.05)
        self.assertFalse(self.pending.exists())

    def test_bad_session(self):
        with self.assertRaises(ValueError):
            sv2.request("../session", "ping")
