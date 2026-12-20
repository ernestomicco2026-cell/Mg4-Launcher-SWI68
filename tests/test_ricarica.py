# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""1.4.4 (punto 8B): pacchetti dell'animazione di ricarica per colore e cerchio, senza Android."""
import unittest

from javarun import run


class ChargePackLogicTest(unittest.TestCase):
    def test_pacchetti(self):
        code, out = run(["com/mg4/launcher/svc/ChargePackLogic.java", "com/mg4/launcher/svc/ChargePackLogicCheck.java"],
                        "com.mg4.launcher.svc.ChargePackLogicCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)


if __name__ == "__main__":
    unittest.main()
