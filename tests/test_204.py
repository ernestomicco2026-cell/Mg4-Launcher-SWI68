# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""2.0.4: tabella della levetta, buchi nel grafico dei consumi, titoli turchi USB, gomme in marcia."""
import os
import re
import unittest

from javarun import ROOT, run

S = "com/mg4/launcher/svc/"


class Prove204(unittest.TestCase):
    def test_svc(self):
        code, out = run([S + n + ".java" for n in ("LeverRoute", "ConsumptionMath", "TurkishText", "TyreTempSchedule", "TyreTempHold",
                                                   "Check204")], "com.mg4.launcher.svc.Check204")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_fari(self):
        code, out = run(["com/mg4/launcher/ui/FigureRule.java", "com/mg4/launcher/ui/Check204Ui.java"], "com.mg4.launcher.ui.Check204Ui")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_copertine_usb(self):
        code, out = run(["com/mg4/launcher/svc/UsbCover.java", "com/mg4/launcher/svc/Check204Cover.java"], "com.mg4.launcher.svc.Check204Cover")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_nessun_297_298_come_avanti(self):
        """Nessun punto del progetto deve dire 297/298 = avanti/indietro."""
        trovati = []
        for base in ("app", "tests"):
            for d, _, fs in os.walk(os.path.join(ROOT, base)):
                for f in fs:
                    if not f.endswith((".java", ".py", ".md")) or f in ("test_204.py",):
                        continue
                    t = open(os.path.join(d, f), encoding="utf-8", errors="ignore").read()
                    if re.search(r"29[78][^0-9]{0,12}(avanti|indietro)|case 29[78]:", t):
                        trovati.append(f)
        self.assertEqual(trovati, [])


if __name__ == "__main__":
    unittest.main()
