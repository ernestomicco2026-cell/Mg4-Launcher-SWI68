// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import com.mg4.launcher.svc.Diag;

/**
 * 1.0.0: cosa apre il tasto 360 della barra. Scelte: 360 originale (predefinito), MG4 360 (solo se installata),
 * un'altra app installata, nascosto. Se l'auto non ha la telecamera 360 il predefinito è "nascosto".
 */
public final class Cam360 {
    public static final String ORIG_PKG = "com.saicmotor.hmi.aroundview";
    public static final String ORIG_CLS = "com.saicmotor.hmi.aroundview.AVMActivity";

    public static final int ORIGINAL = 0, MG4 = 1, APP = 2, HIDDEN = 3;

    /** Cosa fare: tipo, pacchetto e attività da aprire (cls null = attività principale del pacchetto). */
    public static final class Target {
        public final int kind;
        public final String pkg, cls, label;

        Target(int kind, String pkg, String cls, String label) {
            this.kind = kind;
            this.pkg = pkg;
            this.cls = cls;
            this.label = label;
        }
    }

    private static String lastDiag = "";

    /**
     * 1.3.7 (issue #62 di Bootino): app 360 sostitutive note, nell'ordine in cui compaiono nelle impostazioni. Nomi
     * propri (non si traducono). MG4 Vista è la preferita per "Automatica" se ce n'è più d'una.
     */
    public static final String VISTA_PKG = "com.mg4.cam360";
    public static final String[][] KNOWN = {
            {"com.drivehub.kamera", "MG4-360-Camera-App"},
            {VISTA_PKG, "MG4 Vista"},
            {"com.mg4mod.view360", "MG4 Camera Mod"},
    };

    private Cam360() {}

    /** 1.4.2: nome di un'app 360 nota ({@link #KNOWN}), altrimenti il pacchetto. */
    public static String nameOf(String pkg) {
        for (String[] k : KNOWN) if (k[0].equals(pkg)) return k[1];
        return pkg == null ? "" : pkg;
    }

    /** 1.3.7: app 360 note installate e apribili (pacchetto, nome), nell'ordine di {@link #KNOWN}. */
    public static java.util.List<String[]> knownInstalled(Context c) {
        java.util.List<String[]> l = new java.util.ArrayList<>();
        for (String[] k : KNOWN) if (installed(c, k[0]) && launchable(c, k[0])) l.add(k);
        return l;
    }

    /** 1.3.7: scelta "Automatica": l'app sostitutiva installata (MG4 Vista se più d'una), null = nessuna (originale). */
    public static String autoPackage(Context c) {
        java.util.List<String[]> l = knownInstalled(c);
        if (l.isEmpty()) return null;
        if (l.size() > 1) for (String[] k : l) if (VISTA_PKG.equals(k[0])) return k[0];
        return l.get(0)[0];
    }

    /** True se c'è l'app originale della telecamera 360 (l'auto ha la telecamera). */
    public static boolean hasOriginal(Context c) {
        return installed(c, ORIG_PKG);
    }

    /** Pacchetto di MG4 360 se installata (com.mg4.* con "360" nel nome o nell'etichetta), altrimenti null. */
    public static String mg4Package(Context c) {
        PackageManager pm = c.getPackageManager();
        try {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (!pkg.startsWith("com.mg4.") || pkg.equals(c.getPackageName())) continue;
                String label = String.valueOf(ri.loadLabel(pm));
                if (pkg.contains("360") || label.contains("360")) return pkg;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** 1.1.0: per il log: app 360 sostitutiva installata (MG4 360, MG4 Camera Mod, app scelta) o "nessuna". */
    private static String subName(Context c) {
        String s = com.mg4.launcher.svc.OrigCamera.substitute(c);
        return s == null ? "nessuna" : s;
    }

    public static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean launchable(Context c, String pkg) {
        try {
            return c.getPackageManager().getLaunchIntentForPackage(pkg) != null;
        } catch (Exception e) {
            return false;
        }
    }

    static String label(Context c, String pkg) {
        if (com.mg4.launcher.svc.SimCar.on() && "com.allgo.app.androidauto".equals(pkg)) return "MG4Link";
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return pkg;
        }
    }

    /** Scelta effettiva; se l'app scelta non c'è più si torna al predefinito (e lo si scrive nella diagnostica). */
    public static Target resolve(Context c, Prefs p) {
        String v = p.cam360();
        boolean orig = hasOriginal(c);
        Target t;
        String note = "";
        if (Prefs.CAM_HIDDEN.equals(v)) {
            t = new Target(HIDDEN, null, null, "");
        } else if (Prefs.CAM_AUTO.equals(v) || v.isEmpty()) {   // 1.4.2: Automatica è la scelta di serie
            // 1.3.7: automatica
            String pkg = autoPackage(c);
            if (pkg != null) t = new Target(APP, pkg, null, label(c, pkg));
            else {
                t = def(orig);
                note = " (automatica: nessuna app 360 sostitutiva installata, " + (orig ? "originale)" : "originale assente: nascosto)");
            }
        } else if (Prefs.CAM_MG4.equals(v)) {
            String pkg = mg4Package(c);
            if (pkg != null) t = new Target(MG4, pkg, null, label(c, pkg));
            else {
                t = def(orig);
                note = " (MG4 360 non installata: predefinito)";
            }
        } else if (v.startsWith(Prefs.CAM_APP)) {
            String pkg = v.substring(Prefs.CAM_APP.length());
            // 1.0.3: se l'app scelta non c'è più (o non si può aprire) torna il tasto predefinito, senza crash
            if (!pkg.isEmpty() && installed(c, pkg) && launchable(c, pkg)) t = new Target(APP, pkg, null, label(c, pkg));
            else {
                t = def(orig);
                note = " (" + (pkg.isEmpty() ? "app vuota" : pkg) + " non installata o non apribile: predefinito)";
            }
        } else if (Prefs.CAM_ORIGINAL.equals(v)) {
            t = orig ? new Target(ORIGINAL, ORIG_PKG, ORIG_CLS, "") : def(false);
            if (!orig) note = " (360 originale assente: nascosto)";
        } else {
            t = def(orig);
        }
        String kind = t.kind == ORIGINAL ? "360 originale" : t.kind == MG4 ? "MG4 360 " + t.pkg
                : t.kind == APP ? "app " + t.pkg : "nascosto";
        // 1.0.9: lo stato vero dell'originale (attiva / SPENTA), non solo "il pacchetto c'è"
        String d = "scelta " + (v.isEmpty() ? "predefinita" : Prefs.CAM_AUTO.equals(v) ? "automatica" : v) + " → " + kind + note + " · telecamera originale "
                + com.mg4.launcher.svc.OrigCamera.read(c).text() + " · app 360 sostitutiva " + subName(c);
        if (!d.equals(lastDiag)) {
            lastDiag = d;
            Diag.put("barra.tasto360", d);
        }
        return t;
    }

    private static Target def(boolean orig) {
        return orig ? new Target(ORIGINAL, ORIG_PKG, ORIG_CLS, "") : new Target(HIDDEN, null, null, "");
    }
}
