#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
"""MG4 Store: versione per il tema chiaro delle icone del catalogo.

Le icone delle app MG4 sono riquadri scuri (15171B) con il simbolo chiaro (F2F3F5) e una barretta colorata.
Per il tema chiaro si scambiano solo i grigi: fondo -> E3E8F0 (fondo icone del tema chiaro), simbolo -> 111318
(testo del tema chiaro). Tutto quello che ha colore (barrette, puntini, cerchi) resta com'e', e i dettagli chiari
dentro un'area colorata (es. la X bianca nel cerchio rosso del Task Manager) restano chiari.
Nessun colore nuovo: sono tutti della palette MG4.

Uso: python3 tools/icone_giorno.py icone/            -> scrive icone/<id>-giorno.png per ogni icone/<id>.png
"""
import os, sys
import numpy as np
from PIL import Image, ImageFilter

NOTTE_FONDO = np.array([0x15, 0x17, 0x1B], float)
NOTTE_SIMBOLO = np.array([0xF2, 0xF3, 0xF5], float)
GIORNO_FONDO = np.array([0xE3, 0xE8, 0xF0], float)
GIORNO_SIMBOLO = np.array([0x11, 0x13, 0x18], float)


def giorno(img):
    a = np.array(img.convert("RGBA")).astype(float)
    rgb = a[..., :3]
    v = NOTTE_SIMBOLO - NOTTE_FONDO
    t = np.clip(((rgb - NOTTE_FONDO) @ v) / (v @ v), 0, 1)          # 0 = fondo, 1 = simbolo
    proj = NOTTE_FONDO + t[..., None] * v
    dist = np.linalg.norm(rgb - proj, axis=-1)
    sat = rgb.max(-1) - rgb.min(-1)
    grigio = (dist < 28) & (sat < 40) & (a[..., 3] > 0)
    # un chiaro dentro un'area colorata (la X bianca nel cerchio rosso del Task Manager) resta chiaro:
    # si protegge se ha del colore vicino e su almeno 3 lati, cosi' i simboli accanto alle barrette si scambiano lo stesso
    col = (sat > 90) & (a[..., 3] > 0)
    vicino = np.array(Image.fromarray(col.astype("uint8") * 255).filter(ImageFilter.MaxFilter(9))) > 0

    def raggio(dy, dx):
        r = np.zeros_like(col)
        for k in range(1, 14):
            r |= np.roll(np.roll(col, -dy * k, 0), -dx * k, 1)
        return r

    lati = raggio(1, 0).astype(int) + raggio(-1, 0) + raggio(0, 1) + raggio(0, -1)
    proteggi = (t > 0.55) & (lati >= 3) & vicino
    cambia = grigio & ~proteggi
    nuovo = GIORNO_FONDO + t[..., None] * (GIORNO_SIMBOLO - GIORNO_FONDO)
    rgb[cambia] = nuovo[cambia]
    a[..., :3] = rgb
    return Image.fromarray(a.clip(0, 255).astype("uint8"), "RGBA")


def main(cartella):
    n = 0
    for f in sorted(os.listdir(cartella)):
        if not f.endswith(".png") or f.endswith("-giorno.png"):
            continue
        dst = os.path.join(cartella, f[:-4] + "-giorno.png")
        giorno(Image.open(os.path.join(cartella, f))).save(dst)
        n += 1
        print("  " + f[:-4] + "-giorno.png")
    print(f"icone per il tema chiaro: {n}")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "icone")
