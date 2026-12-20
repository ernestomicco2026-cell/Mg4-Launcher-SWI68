// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * 1.4.4 (punto 4): regole di Android Auto nel riquadro mappe con MG4 Link, senza Android (prove in tests/test_riquadro.py).
 * <ul>
 * <li>si usa solo con MG4 Link e il suo servizio del riquadro installati, la voce accesa e un telefono Android Auto
 * collegato (con CarPlay mai);</li>
 * <li>se MG4 Link non risponde: un solo nuovo tentativo, poi si torna alla scheda della musica (niente schermo nero) e
 * si riprova al prossimo collegamento del telefono;</li>
 * <li>migrazione delle scelte vecchie: «launcher» o «mg4link» diventano «acceso» se MG4 Link c'è, altrimenti
 * «spento»; uno «spento» esplicito resta; senza scelte salvate vale acceso.</li>
 * </ul>
 */
public final class AaTileLogic {
    /** Dopo il prestito della superficie, senza immagine entro questo tempo il tentativo è fallito. */
    public static final long PICTURE_WAIT_MS = 8000;
    /** Tentativi per collegamento del telefono: il primo più un solo nuovo tentativo. */
    public static final int MAX_TRIES = 2;

    public static final int OK = 0, RETRY = 1, GIVE_UP = 2;

    private int fails;
    private boolean gaveUp;

    /** Si usa il riquadro adesso? */
    public static boolean use(boolean on, boolean mg4LinkInstalled, boolean androidAuto, boolean gaveUp) {
        return on && mg4LinkInstalled && androidAuto && !gaveUp;
    }

    /** Un tentativo è fallito: RETRY (un solo nuovo tentativo) oppure GIVE_UP (scheda della musica fino al prossimo telefono). */
    public int failed() {
        if (gaveUp) return GIVE_UP;
        fails++;
        if (fails < MAX_TRIES) return RETRY;
        gaveUp = true;
        return GIVE_UP;
    }

    /** L'immagine di Android Auto è arrivata: i fallimenti di questo collegamento ripartono da zero. */
    public void pictureOk() {
        fails = 0;
    }

    /** Telefono collegato di nuovo: si riprova da capo. */
    public void phoneConnected() {
        fails = 0;
        gaveUp = false;
    }

    public boolean gaveUp() {
        return gaveUp;
    }

    public int fails() {
        return fails;
    }

    /** Valori salvati della voce «Android Auto nel riquadro mappe (MG4 Link)». */
    public static final String ON = "acceso", OFF = "spento";

    /**
     * Migrazione e lettura. saved = valore della voce nuova (null se mai salvata); old = vecchia scelta «aaRiquadro»
     * (spento, launcher, mg4link o null); oldMapAa / oldWindow = opzioni ancora più vecchie. Restituisce {valore, da
     * salvare ("" = niente da salvare)}.
     */
    public static String[] migrate(String saved, String old, boolean oldMapAa, boolean oldWindow, boolean mg4LinkInstalled) {
        if (ON.equals(saved) || OFF.equals(saved)) return new String[]{saved, ""};
        boolean wasOn = "launcher".equals(old) || "mg4link".equals(old) || old == null && (oldMapAa || oldWindow);
        if (wasOn) {
            String v = mg4LinkInstalled ? ON : OFF;
            return new String[]{v, v};
        }
        if ("spento".equals(old)) return new String[]{OFF, OFF};   // spento scelto a mano: resta
        return new String[]{ON, ""};   // mai scelto: acceso di serie (non salvato)
    }
}
