# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""1.4.2 (punto 4): periodi dei temi delle feste (FestiveCalendar), senza Android."""
import unittest

from javarun import run


class FestiveCalendarTest(unittest.TestCase):
    def test_periodi(self):
        code, out = run(["com/mg4/launcher/ui/FestiveCalendar.java", "com/mg4/launcher/ui/FestiveCalendarCheck.java"],
                        "com.mg4.launcher.ui.FestiveCalendarCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


if __name__ == "__main__":
    unittest.main()
