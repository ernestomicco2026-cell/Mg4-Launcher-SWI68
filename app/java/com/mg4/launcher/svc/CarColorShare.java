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
