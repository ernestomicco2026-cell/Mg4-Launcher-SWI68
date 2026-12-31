// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.3 (Regola tema dal launcher, punto 4): valore di Settings.Global «mg4_tema» che il launcher scrive per le altre app
 * MG4. Senza Android: provata da tests/test_203.py.
 */
public final class ThemeKeyRule {
    private ThemeKeyRule() {
    }

    public static final String KEY = "mg4_tema";
    public static final String DAY = "giorno", NIGHT = "notte", NONE = "";

    /**
     * deciding = il launcher decide il tema (home predefinita attiva: niente officina, interruttore della home acceso,
     * nessuna disinstallazione in corso); day = tema deciso (automatico, sole, fari, sensore o scelta manuale), null se
     * non ancora deciso. Ritorna «giorno», «notte» oppure «» (il launcher non decide: le app seguono il sistema).
     */
    public static String value(boolean deciding, Boolean day) {
        if (!deciding || day == null) return NONE;
        return day ? DAY : NIGHT;
    }

    /** Si scrive solo quando cambia (ogni scrittura avvisa tutte le app che seguono la chiave). */
    public static boolean shouldWrite(String current, String wanted) {
        String c = current == null ? NONE : current;
        return !c.equals(wanted);
    }
}
