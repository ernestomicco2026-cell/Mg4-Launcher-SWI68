# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""1.4.2: compila ed esegue le prove Java senza Android (classi pure del launcher + programma di prova)."""
import os
import subprocess
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "java")
TESTS = os.path.join(ROOT, "tests", "java")


def run(sources, main, args=()):
    """sources: percorsi relativi (da app/java o tests/java). Ritorna (codice, testo)."""
    files = []
    for s in sources:
        a = os.path.join(SRC, s)
        b = os.path.join(TESTS, s)
        files.append(a if os.path.exists(a) else b)
    with tempfile.TemporaryDirectory() as out:
        c = subprocess.run(["javac", "-encoding", "UTF-8", "-nowarn", "-d", out] + files, capture_output=True, text=True)
        if c.returncode != 0:
            return c.returncode, "compilazione non riuscita:\n" + c.stdout + c.stderr
        r = subprocess.run(["java", "-cp", out, main] + list(args), capture_output=True, text=True)
        return r.returncode, r.stdout + r.stderr
