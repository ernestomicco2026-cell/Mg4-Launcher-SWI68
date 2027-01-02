# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""2.0.5, studio dei dati 4G: protezione dei log, una richiesta al giorno, contatori, solo letture."""
import os
import re
import unittest

from javarun import ROOT, run

S = "com/mg4/launcher/svc/"
JAVA = os.path.join(ROOT, "app/java/com/mg4/launcher")


def codice(f):
    """Testo del file senza commenti."""
    t = open(f, encoding="utf-8").read()
    t = re.sub(r"/\*.*?\*/", "", t, flags=re.S)
    return re.sub(r"(?<![:\"])//.*", "", t)


def tutti():
    for d, _, fs in os.walk(JAVA):
        for f in fs:
            if f.endswith(".java"):
                yield os.path.join(d, f)


class Prove205Dati(unittest.TestCase):
    def test_regole(self):
        code, out = run([S + n + ".java" for n in ("LogGuard", "DataDay", "NetCounters", "DataGate", "Check205Dati")],
                        "com.mg4.launcher.svc.Check205Dati", [os.path.join(ROOT, "tests/righe-vere-205.txt")])
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_solo_letture(self):
        """I due servizi dello studio si nominano solo in DataGate e si chiamano solo da StudioDati con i codici permessi."""
        for f in tutti():
            t, n = codice(f), os.path.basename(f)
            if n != "DataGate.java":
                self.assertNotIn("IVehicleAidlInterface", t, n)
                self.assertNotIn("sdk.systemsettings.IDataUsageService", t, n)
            for vietato in ("switchAPN2(", "apnAllowedRequest", "isAgree", "resetTbox", "getIMSI", "queryCurIMSI", "queryAllInfo",
                            "queryTboxDetailInfo", "getAesKey", "decryptMessage", "aesClipe", "getMobileNetworkInfoBean",
                            "libtbox_jni", "com.yfve.tbox", "networkTrafficInfo", "ITboxService", "IVehicleTboxService"):
                self.assertNotIn(vietato, t, n)
        g = codice(os.path.join(JAVA, "svc/DataGate.java"))
        self.assertIn("DATA_GET = 4;", g)
        self.assertIn("VEHICLE_ACTIVATED = 3, VEHICLE_EXPAND = 27, EXPAND_TRAFFIC = 2;", g)
        s = codice(os.path.join(JAVA, "svc/StudioDati.java"))
        chiamate = re.findall(r"Rpc\.call\w*\(b, (DataGate\.\w+), (DataGate\.\w+)", s)
        self.assertEqual(sorted(chiamate), sorted([("DataGate.DATA_DESC", "DataGate.DATA_GET"), ("DataGate.VEHICLE_DESC", "DataGate.VEHICLE_ACTIVATED"),
                                                   ("DataGate.VEHICLE_DESC", "DataGate.VEHICLE_EXPAND")]))
        self.assertEqual(len(re.findall(r"Rpc\.call", s)), 3)
        self.assertEqual(s.count("DataGate.allowed("), 3)
        self.assertNotIn("transact(", s.replace("onTransact(", ""))
        self.assertNotIn("BIND_AUTO_CREATE", s)
        self.assertNotIn("startService", s)
        self.assertNotIn("getMessage", s)

    def test_logcat_solo_nostro(self):
        """logcat: solo il processo del launcher, le righe della patch radio (tag fisso) e il registro degli arresti."""
        trovati = []
        for f in tutti():
            for m in re.finditer(r'\{"logcat"[^}]*\}', codice(f)):
                trovati.append((os.path.basename(f), re.sub(r"\s+", " ", m.group(0))))
        for n, c in trovati:
            self.assertTrue('"--pid=" + android.os.Process.myPid()' in c or '"-b", "crash"' in c or '"-s", "RadioFix:*"' in c, (n, c))
        self.assertTrue(any("--pid=" in c for _, c in trovati))
        for f in tutti():
            if '"logcat' in codice(f):
                self.assertIn(os.path.basename(f), [n for n, _ in trovati])

    def test_uscite_protette(self):
        """Tutto quello che esce passa dalla funzione unica."""
        d = codice(os.path.join(JAVA, "svc/Diag.java"))
        self.assertIn("return outgoing(sb.toString());", d)
        self.assertIn("outgoing(dump())", d)
        u = codice(os.path.join(JAVA, "svc/LogUploader.java"))
        put = u[u.index("private int put(String path"):]
        self.assertLess(put.index("Diag.outgoing(text)"), put.index("encodeToString(data"))
        self.assertEqual(u.count("encodeToString("), 1)


if __name__ == "__main__":
    unittest.main()
