# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""1.4.3 (punto 7): regola del tema giorno/notte (DayNightLogic), senza Android."""
import unittest

from javarun import run


class DayNightLogicTest(unittest.TestCase):
    def test_tema(self):
        code, out = run(["com/mg4/launcher/svc/DayNightLogic.java", "com/mg4/launcher/svc/DayNightLogicCheck.java"],
                        "com.mg4.launcher.svc.DayNightLogicCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


class TextureRuleTest(unittest.TestCase):
    def test_regola(self):
        """1.4.4 (dalla SWI132 0.6.4): ricostruzione della home al cambio di tema e di ora."""
        code, out = run(['com/mg4/launcher/ui/TextureRule.java', 'com/mg4/launcher/ui/TextureRuleCheck.java'], "com.mg4.launcher.ui.TextureRuleCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


if __name__ == "__main__":
    unittest.main()
