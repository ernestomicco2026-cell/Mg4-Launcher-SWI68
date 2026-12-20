# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""Regole dei gesti del launcher (SwipeLogic), senza Android: pagine e tendina dall'alto."""
import unittest

from javarun import run


class SwipeLogicTest(unittest.TestCase):
    def test_regole(self):
        code, out = run(["com/mg4/launcher/ui/SwipeLogic.java", "com/mg4/launcher/ui/SwipeLogicCheck.java"],
                        "com.mg4.launcher.ui.SwipeLogicCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


if __name__ == "__main__":
    unittest.main()
