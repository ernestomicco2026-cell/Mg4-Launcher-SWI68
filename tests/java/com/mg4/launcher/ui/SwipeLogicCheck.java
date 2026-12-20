// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/** Prove delle regole dei gesti (SwipeLogic): pagina d'arrivo, soglie e lanci della tendina. */
public class SwipeLogicCheck {
    static int fails;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    static final float W = 1920f;
    static final float FLING = 400f;
    static final float PANEL_FLING = 500f;

    static float off(float pages) {
        return pages * W;
    }

    public static void main(String[] a) {
        // --- pagine: senza lancio vince la più vicina, con lancio la successiva/precedente dal punto attuale
        check("pagina: a riposo resta", SwipeLogic.pagerTarget(off(0), W, 2, 0, FLING) == 0, "");
        check("pagina: 40% verso destra → 0", SwipeLogic.pagerTarget(off(0.4f), W, 2, 0, FLING) == 0, "");
        check("pagina: 60% verso destra → 1", SwipeLogic.pagerTarget(off(0.6f), W, 2, 0, FLING) == 1, "");
        check("pagina: esattamente metà va avanti", SwipeLogic.pagerTarget(off(0.5f), W, 2, 0, FLING) == 1,
                "floor(1.0) = 1");
        check("pagina: lancio a sinistra parte appena mosso", SwipeLogic.pagerTarget(off(0.1f), W, 2, -FLING, FLING) == 1, "");
        check("pagina: lancio a sinistra da fermo non salta", SwipeLogic.pagerTarget(off(0), W, 2, -FLING, FLING) == 0, "");
        check("pagina: lancio a destra annulla il trascinamento", SwipeLogic.pagerTarget(off(0.7f), W, 2, FLING, FLING) == 0, "");
        check("pagina: lancio a destra da pagina 1 non salta indietro da fermo",
                SwipeLogic.pagerTarget(off(1), W, 2, FLING, FLING) == 1, "");
        check("pagina: senza lancio da pagina 1 a 1.4 → 1", SwipeLogic.pagerTarget(off(1.4f), W, 2, 0, FLING) == 1, "");
        check("pagina: lancio veloce a sinistra da 1.2 → 2", SwipeLogic.pagerTarget(off(1.2f), W, 3, -FLING, FLING) == 2, "");
        check("pagina: lancio a sinistra all'ultima pagina resta", SwipeLogic.pagerTarget(off(1.2f), W, 2, -FLING, FLING) == 1, "");
        check("pagina: lancio a destra a pagina 0 resta", SwipeLogic.pagerTarget(off(0.2f), W, 2, FLING, FLING) == 0, "");
        check("pagina: velocità sotto soglia → più vicina", SwipeLogic.pagerTarget(off(0.4f), W, 2, FLING - 1, FLING) == 0, "");
        check("pagina: una sola pagina resta 0", SwipeLogic.pagerTarget(off(0.8f), W, 1, -FLING, FLING) == 0, "");
        check("pagina: larghezza 0 non divide", SwipeLogic.pagerTarget(100, 0, 2, 0, FLING) == 0, "");

        // --- tendina: apertura dal bordo (giù positivo) e chiusura trascinando il pannello (su negativo)
        check("tendina bordo: 10% lenta → chiude", !SwipeLogic.sheetOpen(0.10f, 0, true, PANEL_FLING), "");
        check("tendina bordo: 20% lenta → apre", SwipeLogic.sheetOpen(0.20f, 0, true, PANEL_FLING), "");
        check("tendina bordo: 10% ma lancio giù → apre", SwipeLogic.sheetOpen(0.10f, PANEL_FLING, true, PANEL_FLING), "");
        check("tendina bordo: 90% ma lancio su → chiude", !SwipeLogic.sheetOpen(0.90f, -PANEL_FLING, true, PANEL_FLING), "");
        check("tendina pannello: 90% lenta → resta aperta", SwipeLogic.sheetOpen(0.90f, 0, false, PANEL_FLING), "");
        check("tendina pannello: 85% lenta → resta aperta", SwipeLogic.sheetOpen(0.85f, 0, false, PANEL_FLING), "");
        check("tendina pannello: 80% lenta → chiude", !SwipeLogic.sheetOpen(0.80f, 0, false, PANEL_FLING), "");
        check("tendina pannello: 80% ma lancio giù → resta aperta", SwipeLogic.sheetOpen(0.80f, PANEL_FLING, false, PANEL_FLING), "");
        check("tendina pannello: 90% ma lancio su → chiude", !SwipeLogic.sheetOpen(0.90f, -PANEL_FLING, false, PANEL_FLING), "");
        check("tendina pannello: 50% ma lancio su → chiude", !SwipeLogic.sheetOpen(0.50f, -PANEL_FLING, false, PANEL_FLING), "");
        check("tendina pannello: 50% ma lancio giù → apre", SwipeLogic.sheetOpen(0.50f, PANEL_FLING, false, PANEL_FLING), "");
        check("tendina pannello: lancio sotto soglia → posizione", !SwipeLogic.sheetOpen(0.80f, -(PANEL_FLING - 1), false, PANEL_FLING), "");
        check("tendina: shown fuori scala resta limitato",
                !SwipeLogic.sheetOpen(-0.5f, 0, true, PANEL_FLING) && SwipeLogic.sheetOpen(1.5f, 0, false, PANEL_FLING), "");

        if (fails == 0) System.out.println("TUTTE OK");
        else System.out.println("FALLITE: " + fails);
        if (fails != 0) System.exit(1);
    }
}
