#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""MG4 Launcher (SWI68 1.4.4, dalla SWI132 0.6.4): icona chiara dall'icona scura vettoriale, con lo stesso metodo dello Store 0.4.5.

L'icona del launcher e' vettoriale (app/res/drawable/ic_launcher.xml): ogni colore di riempimento passa da
icone_giorno.giorno() (lo script dello Store, copiato cosi' com'e'), su un pixel solo. Fondo 15171B -> E3E8F0,
simbolo F2F3F5 -> 111318, la barretta colorata resta uguale. Nessun colore nuovo.

Uso: python3 tools/icona_giorno_vettoriale.py   -> scrive app/res/drawable/ic_launcher_giorno.xml
"""
import os, re, sys
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from icone_giorno import giorno  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app/res/drawable/ic_launcher.xml")
DST = os.path.join(ROOT, "app/res/drawable/ic_launcher_giorno.xml")


def chiaro(argb):
    a, r, g, b = (int(argb[i:i + 2], 16) for i in range(0, 8, 2))
    px = giorno(Image.new("RGBA", (1, 1), (r, g, b, a))).getpixel((0, 0))
    return "%02X%02X%02X%02X" % (px[3], px[0], px[1], px[2])


def main():
    s = open(SRC, encoding="utf-8").read()
    out = re.sub(r'android:fillColor="#([0-9A-Fa-f]{8})"', lambda m: 'android:fillColor="#%s"' % chiaro(m.group(1).upper()), s)
    out = out.replace("<vector", "<!-- 1.4.4: versione chiara, generata da tools/icona_giorno_vettoriale.py (non modificare a mano) -->\n<vector", 1)
    open(DST, "w", encoding="utf-8").write(out)
    print("scritto", os.path.relpath(DST, ROOT))


if __name__ == "__main__":
    main()
