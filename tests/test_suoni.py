# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""Suoni: sintesi PCM (SoundSynth) e transizioni di blocco/sblocco (DoorLockLogic), senza Android."""
import unittest

from javarun import run


class SoundSynthTest(unittest.TestCase):
    def test_sintesi(self):
        code, out = run(["com/mg4/launcher/ui/SoundSynth.java", "com/mg4/launcher/ui/SoundSynthCheck.java"],
                        "com.mg4.launcher.ui.SoundSynthCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


class DoorLockLogicTest(unittest.TestCase):
    def test_transizioni(self):
        code, out = run(["com/mg4/launcher/svc/DoorLockLogic.java", "com/mg4/launcher/svc/DoorLockLogicCheck.java"],
                        "com.mg4.launcher.svc.DoorLockLogicCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


if __name__ == "__main__":
    unittest.main()
