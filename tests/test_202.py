# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""2.0.2: festa del Paese, loghi (abbinamento e alias PT), luci della figura, tasti nuovi del menu Guida, tasti ★."""
import json
import os
import unittest
import zipfile

from javarun import ROOT, run

U = "com/mg4/launcher/ui/"
S = "com/mg4/launcher/svc/"


def alias(country):
    with zipfile.ZipFile(os.path.join(ROOT, "loghi", country + ".zip")) as z:
        out = {}
        for line in z.read("alias.txt").decode("utf-8").splitlines():
            if "=" in line and not line.startswith("#"):
                k, v = line.split("=", 1)
                out[k.strip()] = v.strip()
        names = {os.path.splitext(n)[0] for n in z.namelist() if not n.endswith(".txt")}
        return out, names


class Prove202(unittest.TestCase):
    def test_svc(self):
        code, out = run([S + "CountryRule.java", S + "LogoMatch.java", S + "StarKeyRule.java", S + "OfficinaRule.java", S + "TyreTempHold.java", S + "RetroLogic.java", S + "HoldStore.java", S + "Check202.java"], "com.mg4.launcher.svc.Check202")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_ui(self):
        code, out = run([U + "FigureRule.java", U + "GuidaChoice.java", U + "AirCycle.java", U + "Check202Ui.java"], "com.mg4.launcher.ui.Check202Ui")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_alias_pt(self):
        a, names = alias("PT")
        self.assertEqual(a.get("obsrvdor"), "radioobservador")
        self.assertEqual(a.get("comrcial"), "radiocomercial")
        self.assertEqual(a.get("nov3cinc"), "nove3cinco")
        for wrong in ("antena1main", "antena3", "estacaodiaria", "mrrmaniturockradio"):
            self.assertNotIn(wrong, a, wrong)
        rotti = sorted(k for k, v in a.items() if v not in names)
        self.assertEqual(rotti, [], "alias verso file che non esistono")
        print("PT:", len(a), "alias, tutti verso file presenti · TUTTE OK")

    def test_alias_tutti_validi(self):
        """In ogni pacchetto gli alias puntano a un file vero e l'indice ha sha256 e dimensione giusti."""
        import hashlib
        with open(os.path.join(ROOT, "loghi", "indice.json"), encoding="utf-8") as h:
            items = [(p["codice"], p) for p in json.load(h)["paesi"]]
        errori = []
        for country, p in items:
            f = os.path.join(ROOT, "loghi", p["file"])
            if not os.path.exists(f):
                errori.append(country + " file mancante")
                continue
            data = open(f, "rb").read()
            if p.get("sha256") and p["sha256"] != hashlib.sha256(data).hexdigest():
                errori.append(country + " sha256")
            if p.get("dimensione") and p["dimensione"] != len(data):
                errori.append(country + " dimensione")
            a, names = alias(country)
            errori += [country + ": " + k for k, v in a.items() if v not in names]
            if p.get("alias") is not None and p["alias"] != len(a):
                errori.append(country + " numero alias %d ≠ %d" % (p["alias"], len(a)))
        self.assertEqual(errori, [])
        print(len(items), "pacchetti controllati · TUTTE OK")
