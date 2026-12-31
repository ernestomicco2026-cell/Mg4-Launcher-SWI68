// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.3 (correzione, crash dei pipistrelli): quando un giro di disegno delle feste (pipistrelli, fuochi, aloni) si può
 * fare. Raggio 0 o negativo = RadialGradient chiude il launcher; NaN o infinito = disegno a caso. Con una misura non
 * valida quel giro non disegna niente. Senza Android: provata da tests/test_203.py.
 */
public final class DrawGuard {
    private DrawGuard() {}

    public static boolean okSize(float v) {
        return v > 0 && !Float.isNaN(v) && !Float.isInfinite(v);
    }

    public static boolean okPoint(float x, float y) {
        return !Float.isNaN(x) && !Float.isInfinite(x) && !Float.isNaN(y) && !Float.isInfinite(y);
    }

    /**
     * null = si disegna; altrimenti il motivo per cui questo giro salta (vista a misura zero, densità non valida, raggio
     * non valido, nessuna zona libera).
     */
    public static String frame(int viewW, int viewH, float density, float rad, int freeSpots) {
        if (viewW <= 0 || viewH <= 0) return "vista ancora a misura zero";
        if (!okSize(density)) return "densità non valida (" + density + ")";
        if (!okSize(rad)) return "raggio non valido (" + rad + ")";
        if (freeSpots <= 0) return "nessuna zona libera";
        return null;
    }
}
