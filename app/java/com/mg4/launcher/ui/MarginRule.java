// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * 2.0.1 (punto 1d, SWI68 #74, SWI133 #5): margini della home. Senza Android, provata da tests/test_margini.py.
 * Normali: bordo 20, spazio tra auto e riquadro di destra 16, spazio sopra la barra 14.
 * Ridotti (opzione, spenta di serie, scelta di Ernesto del 20/12): 8 / 10 / 8.
 */
public final class MarginRule {
    public static final int[] NORMAL = {20, 16, 14};
    public static final int[] REDUCED = {8, 10, 8};
    /** Larghezza minima del riquadro di destra (mappa/media) perché nulla resti tagliato. */
    public static final int MIN_RIGHT = 900;

    private MarginRule() {}

    /** {bordo, spazio tra i riquadri, spazio sopra la barra}. */
    public static int[] values(boolean reduced) {
        return (reduced ? REDUCED : NORMAL).clone();
    }

    /**
     * Rettangoli della home {x, y, w, h}: [0] auto, [1] riquadro di destra, [2] barra. rhd = guida a destra
     * (auto a destra). Tutte le misure in px.
     */
    public static int[][] layout(int screenW, int screenH, int carW, int barH, boolean reduced, boolean rhd) {
        int[] m = values(reduced);
        int pad = m[0], gap = m[1], barGap = m[2];
        int innerW = screenW - 2 * pad;
        int topH = screenH - 2 * pad - barGap - barH;
        int rightW = innerW - carW - gap;
        int carX = rhd ? pad + rightW + gap : pad;
        int rightX = rhd ? pad : pad + carW + gap;
        int barY = pad + topH + barGap;
        return new int[][]{{carX, pad, carW, topH}, {rightX, pad, rightW, topH}, {pad, barY, innerW, barH}};
    }

    /** null se la disposizione va bene (tutto dentro lo schermo, niente sovrapposto, nessuna misura troppo piccola). */
    public static String problem(int screenW, int screenH, int carW, int barH, boolean reduced, boolean rhd) {
        int[][] r = layout(screenW, screenH, carW, barH, reduced, rhd);
        String[] names = {"auto", "destra", "barra"};
        for (int i = 0; i < r.length; i++) {
            int[] a = r[i];
            if (a[2] <= 0 || a[3] <= 0) return names[i] + " senza spazio";
            if (a[0] < 0 || a[1] < 0 || a[0] + a[2] > screenW || a[1] + a[3] > screenH) return names[i] + " fuori dallo schermo";
            for (int j = i + 1; j < r.length; j++) {
                int[] b = r[j];
                boolean over = a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
                if (over) return names[i] + " sopra " + names[j];
            }
        }
        if (r[1][2] < MIN_RIGHT) return "riquadro di destra stretto (" + r[1][2] + ")";
        return null;
    }

    /** Testo per verifica.margini. */
    public static String describe(int screenW, int screenH, int carW, int barH, boolean reduced, boolean rhd) {
        int[][] r = layout(screenW, screenH, carW, barH, reduced, rhd);
        int[] m = values(reduced);
        String p = problem(screenW, screenH, carW, barH, reduced, rhd);
        return (p == null ? "✓ " : "✗ " + p + " · ") + "margini " + (reduced ? "ridotti" : "normali") + " " + m[0] + "/" + m[1] + "/" + m[2]
                + " · auto " + r[0][2] + "×" + r[0][3] + " · destra " + r[1][2] + "×" + r[1][3] + " · barra " + r[2][2] + "×" + r[2][3]
                + " · schermo " + screenW + "×" + screenH + (rhd ? " · guida a destra" : "");
    }
}
