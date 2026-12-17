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
        for act in ET.parse(os.path.join(ROOT, "app", "AndroidManifest.xml")).getroot().iter("activity"):
            if any(c.get(A + "name") == "android.intent.category.HOME" for c in act.iter("category")):
                homes.append(act.get(A + "name"))
                self.assertNotEqual(act.get(A + "directBootAware"), "true", "home attiva prima dello sblocco")
        self.assertEqual(homes, [".MainActivity"])


if __name__ == "__main__":
    unittest.main()
