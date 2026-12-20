# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""Home: regole senza Android, e nessuna schermata del launcher come home prima dello sblocco."""
import os
import unittest
import xml.etree.ElementTree as ET

from javarun import ROOT, run

A = "{http://schemas.android.com/apk/res/android}"
P = "com/mg4/launcher/svc/"


class HomeTest(unittest.TestCase):
    def test_regole(self):
        code, out = run([P + "HomeRule.java", P + "ViteBrevi.java", P + "HomeRuleCheck.java"], "com.mg4.launcher.svc.HomeRuleCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_una_sola_home(self):
        """Due home attive prima dello sblocco (la nostra e quella di un altro launcher) possono bloccare l'accensione."""
        homes = []
        root = ET.parse(os.path.join(ROOT, "app", "AndroidManifest.xml")).getroot()
        app_aware = root.find("application").get(A + "directBootAware") == "true"
        for act in root.iter("activity"):
            if any(c.get(A + "name") == "android.intent.category.HOME" for c in act.iter("category")):
                homes.append(act.get(A + "name"))
                # 2.0.0 (revisione): l'attività eredita directBootAware dall'application (qui "true") se non lo dice lei
                aware = act.get(A + "directBootAware")
                self.assertEqual(aware if aware is not None else ("true" if app_aware else "false"), "false",
                                 "home attiva prima dello sblocco")
        self.assertEqual(homes, [".MainActivity"])


if __name__ == "__main__":
    unittest.main()
