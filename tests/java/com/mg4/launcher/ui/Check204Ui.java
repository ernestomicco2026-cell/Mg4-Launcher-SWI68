// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/** Prove senza Android (2.0.4, punto 6): fari sulla figura dell'auto. */
public final class Check204Ui {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    public static void main(String[] a) {
        int r = FigureRule.beamRead(0, 0, 0, 3);
        eq("posizione 3, anabbaglianti 0, leva 0: letto «fari»", r, 2);
        eq("posizione 3: fari disegnati", FigureRule.beam(true, r, 1), 2);
        eq("posizione 3 anche senza «fari accesi»: fari disegnati", FigureRule.beam(true, r, 0), 2);
        eq("posizione 0: niente", FigureRule.beam(true, FigureRule.beamRead(0, 0, 0, 0), 0), FigureRule.NONE);
        eq("abbaglianti 1: livello 3", FigureRule.beam(true, FigureRule.beamRead(1, 0, 0, 3), 1), 3);
        eq("valori non letti: niente", FigureRule.beam(true, FigureRule.beamRead(-1, -1, -1, -1), -1), FigureRule.NONE);
        eq("leva su acceso: fari", FigureRule.beamRead(0, 0, 2, 0), 2);
        for (int[] c : new int[][]{{0, 0, 0, 3}, {1, 0, 0, 3}, {0, 1, 0, 0}, {-1, -1, -1, -1}}) {
            eq("voce spenta: niente (" + c[0] + c[1] + c[2] + c[3] + ")", FigureRule.beam(false, FigureRule.beamRead(c[0], c[1], c[2], c[3]), 1), FigureRule.NONE);
        }
        eq("verifica: luci accese e fari disegnati = ok", FigureRule.lightsMissing(true, 2, 1, 2), false);
        eq("verifica: luci accese e fari non disegnati = ✗", FigureRule.lightsMissing(true, 2, 1, 1), true);
        eq("verifica: voce spenta = mai ✗", FigureRule.lightsMissing(false, 2, 1, -1), false);
        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
