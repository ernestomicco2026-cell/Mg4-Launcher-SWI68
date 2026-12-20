// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 1.1.0: leva degli indicatori di direzione.
 * <p>
 * L'AVM dell'auto pubblica lo stato della leva nella proprietà di sistema
 * {@code arcsoft.avm.mCurCarTurnLamp}: 0 = spenta, 1 = sinistra, 2 = destra, 3 = quattro frecce.
 * La classe {@code android.os.SystemProperties} non è nell'SDK: si legge per riflessione, come le
 * altre app di sistema su questa piattaforma.
 */
public final class TurnSignal {

    public static final int OFF = 0, LEFT = 1, RIGHT = 2, HAZARD = 3;

    private static final String PROP = "arcsoft.avm.mCurCarTurnLamp";

    private static java.lang.reflect.Method getter;
    private static boolean probed;

    private TurnSignal() {
    }

    /** Stato corrente della leva; {@link #OFF} se la proprietà non c'è o non si legge. */
    public static int read() {
        String value = value(PROP);
        if (value.isEmpty()) return OFF;
        try {
            int n = Integer.parseInt(value.trim());
            return n == LEFT || n == RIGHT || n == HAZARD ? n : OFF;
        } catch (Throwable e) {
            return OFF;
        }
    }

    /** 1.3.5: la proprietà dell'AVM c'è (auto con la 360°)? Senza, {@link #read()} dà sempre OFF. */
    public static boolean avmPresent() {
        return !value(PROP).isEmpty();
    }

    private static String value(String key) {
        try {
            if (!probed) {
                probed = true;
                Class<?> sp = Class.forName("android.os.SystemProperties");
                getter = sp.getMethod("get", String.class, String.class);
            }
            if (getter == null) return "";
            Object v = getter.invoke(null, key, "");
            return v == null ? "" : (String) v;
        } catch (Throwable e) {
            return "";
        }
    }
}
