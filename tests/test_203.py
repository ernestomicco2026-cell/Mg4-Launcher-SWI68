# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""2.0.3: levetta, loghi, MG4 Radio, officina comune, mg4_tema, grafico dei consumi, tocchi vicini del clima."""
import os
import re
import unittest

from javarun import ROOT, run

S = "com/mg4/launcher/svc/"


class Prove203(unittest.TestCase):
    def test_svc(self):
        code, out = run([S + n + ".java" for n in ("LeverRoute", "LogoMatch", "RadioLinkRule", "OfficinaRule", "ThemeKeyRule",
                                                   "ConsumptionMath", "HeatTouchGuard", "BootLockFlow", "CrashAge", "DrawGuard", "Check203")], "com.mg4.launcher.svc.Check203")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_manifest(self):
        m = open(os.path.join(ROOT, "app", "AndroidManifest.xml"), encoding="utf-8").read()
        self.assertIn("com.mg4.radio.permission.COLLEGAMENTO", m)
        self.assertRegex(m, r'mg4\.tema_fonte"\s+android:value="1"')

    def test_preferenze_dopo_lo_sblocco(self):
        """Crash della 2.0.2: HomeMode non legge le preferenze prima dello sblocco; BootAccessibility non le apre presto."""
        h = open(os.path.join(ROOT, "app/java/com/mg4/launcher/svc/HomeMode.java"), encoding="utf-8").read()
        sp = h[h.index("private static SharedPreferences sp(Context c)"):]
        sp = sp[:sp.index("}") + 1]
        self.assertIn("StartGuard.unlocked(c)", sp)
        # ogni sp(c) è seguito da un controllo del null
        for m in re.finditer(r"SharedPreferences (\w+) = sp\(c\);", h):
            dopo = h[m.end():m.end() + 160]
            self.assertIn(m.group(1) + " == null", dopo, "sp(c) senza controllo del null: " + dopo[:60])
        self.assertNotRegex(h, r"sp\(c\)\.")
        l = open(os.path.join(ROOT, "app/java/com/mg4/launcher/svc/HomeLock.java"), encoding="utf-8").read()
        u = l[l.index("public static boolean uninstalling"):]
        self.assertIn("StartGuard.unlocked(c)", u[:300])

    def test_niente_simulatore(self):
        """PR #87: il simulatore vive solo nel banco di prova, mai nel repository."""
        trovati = []
        for base in ("app", "tools", "tests", "docs"):
            for d, _, fs in os.walk(os.path.join(ROOT, base)):
                for f in fs:
                    if not f.endswith((".java", ".xml", ".py", ".sh", ".md")):
                        continue
                    p = os.path.join(d, f)
                    if f == "test_203.py":
                        continue
                    t = open(p, encoding="utf-8", errors="ignore").read()
                    if re.search(r"SimCar|SimPanel|\bsim_", t) or f.startswith("sim_"):
                        trovati.append(os.path.relpath(p, ROOT))
        self.assertEqual(trovati, [])


if __name__ == "__main__":
    unittest.main()
