// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * 1.3.3 (blocco 3): il tasto Radio del launcher apre MG4 Radio (com.mg4.radio) quando è installata, abilitata e ha la
 * sostituzione attiva su quest'auto; altrimenti l'app radio originale, come prima.
 * <p>
 * MG4 Radio scrive in Settings.Global "mg4_radio_attiva" = "1" con verifica riuscita e sostituzione accesa, "0" quando
 * viene spenta, fallisce o prima della disinstallazione (stessa tecnica di "mg4_car_color"). Il launcher legge la chiave
 * a ogni apertura: assente o diversa da "1" = originale. Se l'apertura di MG4 Radio non riesce si apre l'originale.
 * Log media.radioApp = MG4 Radio | originale (motivo). La radio nella home continua a usare il servizio radio come prima.
 */
public final class RadioApp {
    public static final String PKG = "com.mg4.radio";
    public static final String KEY = "mg4_radio_attiva";
    public static final String ORIG_PKG = "com.saicmotor.hmi.radio";
    public static final String ORIG_CLS = "com.saicmotor.hmi.radio.app.RadioHomeActivity";

    private RadioApp() {}

    /** Intent di MG4 Radio da aprire adesso, oppure null; why[0] = motivo (per il log). */
    static Intent mg4Radio(Context c, String[] why) {
        PackageManager pm = c.getPackageManager();
        ApplicationInfo ai;
        try {
            ai = pm.getApplicationInfo(PKG, 0);
        } catch (PackageManager.NameNotFoundException e) {
            why[0] = "MG4 Radio non installata";
            return null;
        }
        if (!ai.enabled) {
            why[0] = "MG4 Radio disabilitata";
            return null;
        }
        String v;
        try {
            v = Settings.Global.getString(c.getContentResolver(), KEY);
        } catch (Throwable e) {
            v = null;
        }
        if (!"1".equals(v)) {
            why[0] = "sostituzione non attiva (" + KEY + " = " + (v == null ? "assente" : v) + ")";
            return null;
        }
        Intent i = pm.getLaunchIntentForPackage(PKG);
        if (i == null) {
            why[0] = "MG4 Radio senza schermata di avvio";
            return null;
        }
        why[0] = "attiva";
        return i;
    }

    /** È l'app radio originale (quella che il tasto Radio apre oggi)? */
    public static boolean isOriginal(String pkg, String cls) {
        return ORIG_PKG.equals(pkg) && (cls == null || cls.isEmpty() || ORIG_CLS.equals(cls));
    }

    /**
     * Apre MG4 Radio se attiva, altrimenti chiama original (che apre l'app originale come prima).
     * @return true se è stata aperta MG4 Radio
     */
    public static boolean open(Context ctx, Runnable original) {
        Context c = ctx.getApplicationContext();
        if (!Front.canTakeFront(c, "tasto Radio", true)) return false;   // 1.4.0 (punto 1)
        String[] why = {""};
        Intent i = mg4Radio(c, why);
        if (i != null) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                Diag.put("media.radioApp", "MG4 Radio");
                return true;
            } catch (Throwable e) {
                why[0] = "apertura di MG4 Radio non riuscita (" + e.getClass().getSimpleName() + ")";
            }
        }
        Diag.put("media.radioApp", "originale (" + why[0] + ")");
        original.run();
        return false;
    }

    /**
     * 2.0.1 (punto 2a): tocco sul riquadro multimediale con la Radio attiva. Apre MG4 Radio se è installata e abilitata
     * (non serve la sostituzione: è un'apertura voluta dall'utente). Nessun comando alla radio.
     * @return null se MG4 Radio non c'è (chi chiama fa come prima), altrimenti l'esito per il log
     */
    public static String openInstalled(Context ctx, String why) {
        Context c = ctx.getApplicationContext();
        PackageManager pm = c.getPackageManager();
        try {
            ApplicationInfo ai = pm.getApplicationInfo(PKG, 0);
            if (!ai.enabled) return null;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
        Intent i = pm.getLaunchIntentForPackage(PKG);
        if (i == null) return null;
        if (!Front.canTakeFront(c, why, true)) return "MG4 Radio non aperta: davanti c'è una telecamera";
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Diag.put("media.radioApp", "MG4 Radio (" + why + ")");
            return "MG4 Radio aperta";
        } catch (Throwable e) {
            return "apertura di MG4 Radio non riuscita (" + e.getClass().getSimpleName() + ")";
        }
    }

    /** Testo per il Controllo funzioni; [0] = 1 attiva, 0 originale per scelta, -1 non installata. */
    public static Object[] check(Context c) {
        String[] why = {""};
        Intent i = mg4Radio(c, why);
        if (i != null) return new Object[]{1, "il tasto Radio apre MG4 Radio (" + KEY + " = 1)"};
        boolean installed = !why[0].startsWith("MG4 Radio non installata");
        return new Object[]{installed ? 0 : -1, "il tasto Radio apre l'app originale: " + why[0]};
    }
}
