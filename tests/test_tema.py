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


if __name__ == "__main__":
    unittest.main()
