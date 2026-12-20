// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.provider.Settings;

/**
 * 1.0.8 (punto 14): colore dell'auto per le altre app MG4 (per esempio MG4 Energia). Si scrive in Settings.Global
 * "mg4_car_color" il nome inglese del colore, come in Prefs.CAR_COLORS ("Arctic White", "Piccadilly Blue"…). Serve
 * WRITE_SECURE_SETTINGS (firma platform). Si scrive solo se il valore nel sistema è diverso: all'avvio e a ogni cambio
 * del colore nelle impostazioni. Il colore resta anche nelle impostazioni del launcher. Log auto.colore.
 */
public final class CarColorShare {
    public static final String KEY = "mg4_car_color";

    private CarColorShare() {}

    /** 1.4.4 (punto 8C): cerchio per le altre app MG4 (MG4 Energia): nero16 / aero17 / luxury18 / xpower18. */
    public static final String KEY_WHEEL = "mg4_car_wheel";

    public static void publishWheel(Context ctx, String wheel) {
        Context c = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                String cur = Settings.Global.getString(c.getContentResolver(), KEY_WHEEL);
                if (wheel.equals(cur)) {
                    Diag.putSettled("auto.cerchio", wheel + " (già nel sistema)");
                    return;
                }
                boolean ok = Settings.Global.putString(c.getContentResolver(), KEY_WHEEL, wheel);
                Diag.put("auto.cerchio", ok ? wheel + " scritto nel sistema" : "scrittura di " + wheel + " non riuscita");
            } catch (Throwable e) {
                Diag.put("auto.cerchio", "errore: " + e.getClass().getSimpleName());
            }
        }, "mg4-cerchio").start();
    }

    /** Valore di {@link #KEY_WHEEL} nel sistema adesso (null se non leggibile). */
    public static String wheelInSystem(Context c) {
        try {
            return Settings.Global.getString(c.getContentResolver(), KEY_WHEEL);
        } catch (Throwable e) {
            return null;
        }
    }

    public static void publish(Context ctx, String name) {
        Context c = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                String cur = Settings.Global.getString(c.getContentResolver(), KEY);
                if (name.equals(cur)) return;
                boolean ok = Settings.Global.putString(c.getContentResolver(), KEY, name);
                Diag.put("auto.colore", ok ? name + " scritto nel sistema" : "scrittura di " + name + " non riuscita");
            } catch (Throwable e) {
                Diag.put("auto.colore", "errore: " + e.getClass().getSimpleName());
            }
        }, "mg4-colore").start();
    }
}
