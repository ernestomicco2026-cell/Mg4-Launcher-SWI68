// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * Regole dei gesti del launcher, senza Android: pagina d'arrivo dello scorrimento orizzontale e decisione di
 * apertura/chiusura della tendina dall'alto al rilascio. Le prove sono in tests/test_gesti.py.
 */
public final class SwipeLogic {
    /** Tendina: frazione del pannello trascinata verso il basso che la apre al rilascio (un quinto). */
    public static final float OPEN_FRAC = 0.20f;
    /** Tendina: frazione del pannello trascinata verso l'alto che la chiude al rilascio. */
    public static final float CLOSE_FRAC = 0.15f;
    /** Velocità del dito (dp/s) oltre la quale il rilascio decide col verso del lancio. */
    public static final float FLING_DP = 500f;

    private SwipeLogic() {}

    public static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /**
     * Pagina su cui posare dopo un trascinamento orizzontale. offset è la posizione attuale (larghezza = una pagina),
     * velocity la velocità orizzontale in px/s (negativa verso sinistra). Senza lancio si va alla pagina più vicina;
     * con un lancio si va alla successiva/precedente dal punto attuale, senza salti oltre i bordi.
     */
    public static int pagerTarget(float offset, float width, int pages, float velocity, float minFling) {
        if (width <= 0 || pages <= 1) return 0;
        float pos = offset / width;
        int nearest = (int) Math.floor(pos + 0.5f);
        if (nearest < 0) nearest = 0;
        else if (nearest > pages - 1) nearest = pages - 1;
        int t = nearest;
        if (velocity <= -minFling) {
            t = (int) Math.ceil(pos);
            if (t < nearest) t = nearest;
        } else if (velocity >= minFling) {
            t = (int) Math.floor(pos);
            if (t > nearest) t = nearest;
        }
        return Math.max(0, Math.min(pages - 1, t));
    }

    /**
     * Al rilascio la tendina resta aperta? shown = parte visibile del pannello (0..1), velocityY px/s (positiva verso il
     * basso). fromEdge: gesto che apre dal bordo alto; altrimenti trascinamento del pannello per chiuderlo. Un lancio
     * deciso decide subito (giù apre, su chiude); altrimenti vale la soglia di posizione.
     */
    public static boolean sheetOpen(float shown, float velocityY, boolean fromEdge, float flingVelocity) {
        float s = clamp(shown, 0f, 1f);
        if (velocityY >= flingVelocity) return true;
        if (velocityY <= -flingVelocity) return false;
        return fromEdge ? s >= OPEN_FRAC : s >= 1f - CLOSE_FRAC;
    }
}
