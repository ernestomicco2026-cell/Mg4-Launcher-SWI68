// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * 2.0.1 (punto 3a, MG4-Energy #3): se MG4 Energia (com.mg4.energia) sostituisce l'app Energia originale, il launcher la
 * apre direttamente (azione com.mg4.energia.APRI con l'extra "scheda"), senza far comparire per un attimo la schermata
 * SAIC che MG4 Energia poi copre. Altrimenti si apre l'originale come prima.
 * <p>
 * «Sostituisce l'originale»: MG4 Energia non scrive una chiave di sistema (come mg4_radio_attiva di MG4 Radio); dal
 * launcher si vede solo il suo servizio di accessibilità (com.mg4.energia/.Guardiano), che è quello che copre l'originale.
 * Quindi: installata, abilitata, azione APRI presente e Guardiano acceso. Se l'apertura non riesce, si apre l'originale.
 */
public final class EnergyApp {
    public static final String PKG = "com.mg4.energia";
    public static final String ACTION = "com.mg4.energia.APRI";
    static final String GUARD = PKG + "/";

    /** Schermate originali che MG4 Energia sostituisce: {classe, scheda di MG4 Energia}. */
    private static final String[][] ORIGINAL = {
            {"com.saicmotor.hmi.vehiclesettings.chargemanagement.ui.ChargeManagementActivity", "ricarica"},
            {"com.saicmotor.hmi.vehiclesettings.energyconsumption.ui.EnergyConsumptionActivity", "consumi"},
    };
    static final String ORIG_PKG = "com.saicmotor.hmi.vehiclesettings";

    private static volatile String lastLog = "";

    private EnergyApp() {}

    /** Modulo del launcher (come la home originale) → scheda di MG4 Energia. */
    public static String tabFor(String module) {
        if ("DischargeManagementFragment".equals(module)) return "v2l";
        return "ricarica";
    }

    /** Scheda per una schermata originale, null se MG4 Energia non la sostituisce. */
    public static String tabForComponent(String pkg, String cls) {
        if (!ORIG_PKG.equals(pkg) || cls == null) return null;
        for (String[] o : ORIGINAL) if (o[0].equals(cls)) return o[1];
        return null;
    }

    /** Intent di MG4 Energia sulla scheda, se sostituisce l'originale; why[0] = motivo per il log. */
    public static Intent intent(Context c, String tab, String[] why) {
        PackageManager pm = c.getPackageManager();
        ApplicationInfo ai;
        try {
            ai = pm.getApplicationInfo(PKG, 0);
        } catch (PackageManager.NameNotFoundException e) {
            why[0] = "MG4 Energia non installata";
            return null;
        }
        if (!ai.enabled) {
            why[0] = "MG4 Energia disabilitata";
            return null;
        }
        Intent i = new Intent(ACTION).setPackage(PKG).putExtra("scheda", tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (pm.resolveActivity(i, 0) == null) {
                why[0] = "MG4 Energia senza apertura diretta (versione vecchia)";
                return null;
            }
        } catch (Throwable e) {
            why[0] = "MG4 Energia non leggibile";
            return null;
        }
        if (!guardOn(c)) {
            why[0] = "sostituzione spenta (servizio di MG4 Energia non attivo)";
            return null;
        }
        why[0] = "sostituisce l'originale";
        return i;
    }

    static boolean guardOn(Context c) {
        try {
            String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (s == null) return false;
            for (String part : s.split(":")) {
                ComponentName cn = ComponentName.unflattenFromString(part.trim());
                if (cn != null && PKG.equals(cn.getPackageName())) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Prova ad aprire MG4 Energia; false = si apre l'originale (chi chiama). Log energia.apertura solo se cambia. */
    public static boolean open(Context c, String tab, String from) {
        String[] why = {""};
        Intent i = intent(c, tab, why);
        String res;
        boolean ok = false;
        if (i != null) {
            try {
                c.startActivity(i);
                ok = true;
                res = "MG4 Energia (scheda " + tab + ")";
            } catch (Throwable e) {
                res = "originale: apertura di MG4 Energia non riuscita (" + e.getClass().getSimpleName() + ")";
            }
        } else res = "originale: " + why[0];
        String line = res + " · da " + from;
        if (!line.equals(lastLog)) {
            lastLog = line;
            Diag.put("energia.apertura", line);
        }
        return ok;
    }

    /** Testo per verifica.energia: cosa aprirebbe il launcher adesso. */
    public static String checkText(Context c) {
        String[] why = {""};
        Intent i = intent(c, "ricarica", why);
        return (i != null ? "il launcher apre MG4 Energia direttamente" : "il launcher apre l'Energia originale") + " (" + why[0] + ")";
    }
}
