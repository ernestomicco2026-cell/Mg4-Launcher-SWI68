# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""1.4.3 (punto 4): posizione del brano di CarPlay / Android Auto (TrackClock), senza Android."""
import unittest

from javarun import run


class TrackClockTest(unittest.TestCase):
    def test_posizione(self):
        code, out = run(["com/mg4/launcher/svc/TrackClock.java", "com/mg4/launcher/svc/TrackClockCheck.java"],
                        "com.mg4.launcher.svc.TrackClockCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


if __name__ == "__main__":
    unittest.main()
