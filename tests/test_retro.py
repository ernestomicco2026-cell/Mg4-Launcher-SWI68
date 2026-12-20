# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""1.4.2 (punto 1): nuovo sistema della retromarcia (RetroLogic), senza Android."""
import unittest

from javarun import run


class RetroLogicTest(unittest.TestCase):
    def test_regole(self):
        code, out = run(["com/mg4/launcher/svc/RetroLogic.java", "com/mg4/launcher/svc/RetroLogicCheck.java"],
                        "com.mg4.launcher.svc.RetroLogicCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


class CameraGuardLogicTest(unittest.TestCase):
    def test_sicurezza(self):
        code, out = run(["com/mg4/launcher/svc/CameraGuardLogic.java", "com/mg4/launcher/svc/CameraGuardLogicCheck.java"],
                        "com.mg4.launcher.svc.CameraGuardLogicCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


class IgnitionCycleTest(unittest.TestCase):
    def test_accensione(self):
        """1.4.4 (punto 2): «una volta per accensione» sulla vera accensione dell'auto."""
        code, out = run(["com/mg4/launcher/svc/IgnitionCycle.java", "com/mg4/launcher/svc/IgnitionCycleCheck.java"],
                        "com.mg4.launcher.svc.IgnitionCycleCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


class ProfileAccTest(unittest.TestCase):
    def test_acc_profili(self):
        """1.4.4 (punto 1): ACC/TJA nei profili automatici e manuali."""
        code, out = run(["com/mg4/launcher/svc/RetroLogic.java", "com/mg4/launcher/svc/ProfileAccLogic.java",
                         "com/mg4/launcher/svc/ProfileAccLogicCheck.java"], "com.mg4.launcher.svc.ProfileAccLogicCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


if __name__ == "__main__":
    unittest.main()
