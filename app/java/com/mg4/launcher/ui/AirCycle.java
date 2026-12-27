// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * 2.0.2 (aggiunta, punto C): giro del tasto «Direzione aria» del menu Clima. Valori SAIC: 0 viso, 1 viso+piedi, 2 piedi,
 * 3 parabrezza+piedi, 4 solo parabrezza (lo stesso valore che usa MG4 Clima per «Parabrezza» e lo sbrinamento rapido).
 * Se l'auto rifiuta il 4 (rilettura diversa), il giro torna a quattro modalità. Senza Android: provata da tests/test_202.py.
 */
public final class AirCycle {
    public static final int[] ALL = {0, 1, 2, 3, 4};
    public static final int WINDSCREEN = 4;

    private AirCycle() {}

    /** Modalità successiva nel giro; con windscreenOk false il 4 non c'è. Un valore fuori dal giro riparte da 0. */
    public static int next(int mode, boolean windscreenOk) {
        int last = windscreenOk ? 4 : 3;
        if (mode < 0 || mode >= last) return 0;
        return mode + 1;
    }

    /** Elenco delle modalità nel giro, per il log. */
    public static String list(boolean windscreenOk) {
        return windscreenOk ? "viso, viso+piedi, piedi, parabrezza+piedi, solo parabrezza" : "viso, viso+piedi, piedi, parabrezza+piedi";
    }
}
