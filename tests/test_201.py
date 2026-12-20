# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""2.0.1: tasti del menu Guida, margini, retroAvvio per versione, stazioni di homeRadio, righe SPDX."""
import os
import subprocess
import unittest

from javarun import ROOT, run

U = "com/mg4/launcher/ui/"
S = "com/mg4/launcher/svc/"
SPDX = "SPDX-License-Identifier: GPL-3.0-or-later"
# File di terzi o generati: niente riga SPDX (oggi nessuno è nel repository; LogConfig si crea in compilazione)
ESCLUSI = {"app/java/com/mg4/launcher/svc/LogConfig.java"}
# nome e cognome da non usare mai, scritto a pezzi così la prova non trova sé stessa
NOME = "ernesto" + " " + "micco"


class Prove201(unittest.TestCase):
    def test_guida_margini(self):
        code, out = run([U + "GuidaChoice.java", U + "MarginRule.java", U + "GuidaMarginiCheck.java"], "com.mg4.launcher.ui.GuidaMarginiCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_diagnostica(self):
        code, out = run([S + "RetroAvvioCount.java", S + "StationIdentity.java", S + "DiagnosticaCheck.java"], "com.mg4.launcher.svc.DiagnosticaCheck")
        print(out)
        self.assertEqual(code, 0, out)
        self.assertIn("TUTTE OK", out)

    def test_spdx(self):
        """Ogni file di codice del progetto ha la riga SPDX nelle prime righe (dopo #! se c'è)."""
        files = subprocess.run(["git", "ls-files", "-co", "--exclude-standard", "*.java", "*.kt", "*.py", "*.sh"],
                               cwd=ROOT, capture_output=True, text=True).stdout.split()
        mancano = []
        for f in files:
            p = os.path.join(ROOT, f)
            if f in ESCLUSI or not os.path.exists(p):
                continue
            with open(p, encoding="utf-8") as h:
                head = [next(h, "") for _ in range(4)]
            if not any(SPDX in l for l in head):
                mancano.append(f)
        print(len(files), "file di codice;", "riga SPDX mancante in:", mancano or "nessuno")
        self.assertEqual(mancano, [])
        print("TUTTE OK")

    def test_nessun_nome(self):
        """Nel codice e nei testi dell'app non compare nome e cognome: al massimo l'account ernestomicco2026-cell.
        Escluso solo CLAUDE.md (lo nomina come persona che decide). Il file LICENSE della GPL non lo contiene."""
        files = subprocess.run(["git", "ls-files", "-co", "--exclude-standard"], cwd=ROOT, capture_output=True, text=True).stdout.split()
        testo = (".java", ".kt", ".py", ".sh", ".xml", ".md", ".json", ".txt", ".properties", ".yml")
        trovati = []
        for f in files:
            p = os.path.join(ROOT, f)
            if f == "CLAUDE.md" or not f.endswith(testo) or not os.path.exists(p):
                continue
            with open(p, encoding="utf-8", errors="ignore") as h:
                for n, l in enumerate(h, 1):
                    if NOME in l.lower():
                        trovati.append(f + ":" + str(n))
        print("nome e cognome trovato in:", trovati or "nessun file")
        self.assertEqual(trovati, [])
        print("TUTTE OK")


if __name__ == "__main__":
    unittest.main()
