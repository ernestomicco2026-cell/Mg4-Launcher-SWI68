// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 1.4.4 (punto 1): ACC/TJA nei profili di guida, senza Android (prove in tests/test_profili.py).
 * <ul>
 * <li>in marcia ACC/TJA cambia solo dal pulsante del gruppo Guida e dai profili scelti a mano;</li>
 * <li>i profili automatici (accensione, collegamento del telefono) in marcia lo rimandano alla prima sosta in P, se il
 * profilo è ancora quello attivo;</li>
 * <li>mai in R; marcia non leggibile (fuori da 1–4) solo da fermi (nel dubbio no).</li>
 * </ul>
 */
public final class ProfileAccLogic {
    public static final int NOW = 0, AT_P_AUTO = 1, AT_P_REVERSE = 2, AT_P_UNREADABLE = 3;
    public static final int GEAR_P = 1, GEAR_R = 2;

    private ProfileAccLogic() {}

    /** Ferma in P: velocità letta sotto 1 km/h e marcia letta P. */
    public static boolean stoppedInP(float speed, int gear) {
        return !Float.isNaN(speed) && speed < 1f && gear == GEAR_P;
    }

    /**
     * Cosa fare con ACC/TJA adesso. manual = profilo scelto a mano; speed in km/h (NaN = non letta); gear = marcia letta
     * (Integer.MIN_VALUE = non letta).
     */
    public static int decide(boolean manual, float speed, int gear) {
        if (gear == GEAR_R) return AT_P_REVERSE;
        boolean still = !Float.isNaN(speed) && speed < 1f;
        if (!RetroLogic.validGear(gear) && !still) return AT_P_UNREADABLE;   // marcia non leggibile: solo da fermi
        if (!manual && !stoppedInP(speed, gear)) return AT_P_AUTO;
        return NOW;
    }

    /** Testo per il log profilo.accTja. */
    public static String why(int d) {
        switch (d) {
            case AT_P_REVERSE: return "leva in R";
            case AT_P_UNREADABLE: return "marcia non leggibile";
            case AT_P_AUTO: return "profilo automatico in marcia";
            default: return "";
        }
    }
}
