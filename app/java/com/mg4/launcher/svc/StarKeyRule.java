// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.2 (punto 9, solo studio): significato dei valori dei tasti ★ del volante, ricavato leggendo il firmware R69
 * (SystemUI). Senza Android: provata da tests/test_202.py.
 * <ul>
 *   <li>★ sinistro: codice grezzo 17, funzione da IVehicleSettingService 41 (getSteeringWheelDefine);</li>
 *   <li>★ destro: codice grezzo 286, funzione da IVehicleSettingService 43 (getHvacCustomSwitch).</li>
 * </ul>
 * Valori: 0 nessuna funzione, 2 recupero (0→1→2→3), 3 modalità di guida (6→2→3→4→7), 4 telecamera 360°.
 * SystemUI non li ripete nel broadcast com.android.systemui.ACTION_HARD_KEY_EVENT (quello porta solo i tasti 297–301 e
 * 291), quindi un'app non riceve il ★ da lì.
 */
public final class StarKeyRule {
    public static final int RAW_LEFT = 17, RAW_RIGHT = 286;
    public static final int GET_LEFT = 41, GET_RIGHT = 43;

    private StarKeyRule() {}

    public static String meaning(int v) {
        switch (v) {
            case 0: return "nessuna funzione";
            case 2: return "recupero (0→1→2→3)";
            case 3: return "modalità di guida (6→2→3→4→7)";
            case 4: return "telecamera 360°";
            case Integer.MIN_VALUE: return "non letto";
            default: return "valore " + v + " non noto";
        }
    }

    /** Lato del ★ dal codice grezzo: "sinistro", "destro" o null se non è un ★. */
    public static String side(int raw) {
        return raw == RAW_LEFT ? "sinistro" : raw == RAW_RIGHT ? "destro" : null;
    }
}
