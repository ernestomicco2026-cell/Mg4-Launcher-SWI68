# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""1.4.2 (punto 3): misura della parte utile di CarPlay e Android Auto nel riquadro (TileMeasure), senza Android."""
import unittest

from javarun import run


class TileMeasureTest(unittest.TestCase):
    def test_misura(self):
        code, out = run(["com/mg4/launcher/ui/TileMeasure.java", "com/mg4/launcher/ui/TileMeasureCheck.java"],
                        "com.mg4.launcher.ui.TileMeasureCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


class AaTileLogicTest(unittest.TestCase):
    def test_regola(self):
        """1.4.4 (punto 4): Android Auto nel riquadro tramite MG4 Link."""
        code, out = run(['com/mg4/launcher/ui/AaTileLogic.java', 'com/mg4/launcher/ui/AaTileLogicCheck.java'], "com.mg4.launcher.ui.AaTileLogicCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


if __name__ == "__main__":
    unittest.main()
