// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * 2.0.2 (punto 3, issue #78): cosa si disegna sulla figura dell'auto. Senza Android: provata da tests/test_202.py.
 * <ul>
 *   <li>opzione «Luci e gomme sulla figura» SPENTA (di serie): niente fari, niente frecce, niente stop;</li>
 *   <li>ACCESA: fari secondo le letture (posizione 1, anabbaglianti 2, abbaglianti 3) e, se i fari risultano accesi ma
 *       le letture separate dicono «spento», almeno le luci di posizione; frecce dalla leva; stop in recupero.</li>
 * </ul>
 * Prima della 2.0.2 la home disegnava i fari anche con l'opzione spenta, e con l'opzione accesa le letture separate
 * potevano spegnerli: per questo l'interruttore sembrava invertito.
 * Lo stop è solo un effetto estetico (scelta di Ernesto del 20/12): si accende quando il consumo istantaneo è negativo
 * (recupero/frenata) oltre una soglia, per non sfarfallare intorno allo zero. Nessun comando all'auto.
 */
public final class FigureRule {
    /** Nessuna luce da disegnare. */
    public static final int NONE = -1;
    /** Recupero (kW negativi) oltre cui si accende lo stop. */
    public static final float BRAKE_KW = 2f;

    private FigureRule() {}

    /** Livello dei fari da disegnare: NONE, 1 posizione, 2 anabbaglianti, 3 abbaglianti. lights = stato «fari accesi». */
    public static int beam(boolean option, int beamRead, int lights) {
        if (!option) return NONE;
        if (lights == 1 && beamRead < 1) return 1;
        return beamRead < 1 ? NONE : beamRead;
    }

    /** Frecce da disegnare (0 nessuna, 1 sx, 2 dx, 3 emergenza). */
    public static int lever(boolean option, int leverRead) {
        return option && leverRead > 0 && leverRead <= 3 ? leverRead : 0;
    }

    /** Stop acceso sulla figura? */
    public static boolean brake(boolean option, float kw) {
        return option && !Float.isNaN(kw) && kw <= -BRAKE_KW;
    }
}
