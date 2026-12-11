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


if __name__ == "__main__":
    unittest.main()
