# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""2.0.5: frecce sulla figura in marcia, riscaldamento nella Guida, arresti con il nome dell'app, riquadro in fondo."""
import os
import re
import unittest

from javarun import ROOT, run

S = "com/mg4/launcher/svc/"


class Prove205(unittest.TestCase):
    def test_svc(self):
        code, out = run([S + "FigureTurn.java", S + "CrashAge.java", "com/mg4/launcher/ui/GuidaChoice.java", S + "Check205.java"],
                        "com.mg4.launcher.svc.Check205")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_riquadro_in_fondo(self):
        """I primi 8 riquadri della tendina restano quelli di prima; «Spegni la vettura» è l'ultimo."""
        t = open(os.path.join(ROOT, "app/java/com/mg4/launcher/ui/Prefs.java"), encoding="utf-8").read()
        ids = re.search(r"TP_ALL = \{([^}]*)\}", t).group(1).replace(" ", "").split(",")
        self.assertEqual(ids[:8], ["TP_WIFI", "TP_BT", "TP_DATA", "TP_HOTSPOT", "TP_NIGHT", "TP_GESTURE", "TP_NAVVOICE", "TP_SCREEN"])
        self.assertEqual(ids[-1], "TP_POWER")
        self.assertIn("TP_MAX = 8", t)

    def test_un_solo_comando_di_spegnimento(self):
        """Il comando di spegnimento parte solo da VehicleClient.powerOff, chiamato solo da PowerOff."""
        chi = []
        for d, _, fs in os.walk(os.path.join(ROOT, "app/java")):
            for f in fs:
                if f.endswith(".java") and re.search(r"\.powerOff\(", re.sub(r"(//|\*).*", "", open(os.path.join(d, f), encoding="utf-8").read())):
                    chi.append(f)
        self.assertEqual(chi, ["PowerOff.java"])


if __name__ == "__main__":
    unittest.main()
