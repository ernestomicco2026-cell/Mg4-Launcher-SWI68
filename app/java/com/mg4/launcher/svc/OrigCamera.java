// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import com.mg4.launcher.ui.Cam360;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.0.9: la telecamera 360 originale (com.saicmotor.hmi.aroundview) sempre disponibile.
 * <p>
 * Successo sulla SWI68 di Ernesto: dopo aver disinstallato MG4 360 né la retromarcia né il tasto 360 aprivano più la
 * telecamera. MG4 360 aveva spento qualcosa dell'app originale e lo stato era rimasto. Il launcher diceva comunque
 * "presente", perché controllava solo che il pacchetto ci fosse.
 * <p>
 * Rete di sicurezza: all'avvio, a ogni PACKAGE_REMOVED / PACKAGE_CHANGED e prima di aprire la 360 dal tasto si guarda se
 * l'app originale è davvero attiva: getApplicationEnabledSetting e getComponentEnabledSetting di tutti i componenti
 * (attività, servizi, receiver, provider). Se MG4 360 NON è installata e l'originale è spenta, in tutto o in parte, si
 * riaccende (stato DEFAULT, permesso dato dalla firma platform). Si riaccende soltanto: non si spegne mai niente. Se
 * MG4 360 è installata non si tocca niente: decide lei. Log barra.tasto360 con lo stato vero, solo quando cambia.
 * <p>
 * 1.1.0 (decisione di Ernesto): non solo MG4 360. Se c'è QUALSIASI app 360 sostitutiva installata (MG4 360, MG4 Camera
 * Mod com.mg4mod.view360, o l'app scelta nel tasto 360 se non è l'originale) non si riaccende niente, solo log: quelle
 * app spengono apposta dei pezzi dell'originale (MG4 Camera Mod spegne .car.CarBroadcastReceiver) e riaccenderli
 * faceva "la guerra" tra le due app. Si riaccende solo quando non c'è nessuna app sostitutiva.
 */
public final class OrigCamera {
    public static final String PKG = Cam360.ORIG_PKG;

    private static String lastLog = "";

    private OrigCamera() {}

    /** 1.1.0: app 360 sostitutive conosciute (oltre a MG4 360, che si trova da Cam360.mg4Package). */
    public static final String[] KNOWN_SUBSTITUTES = {"com.mg4mod.view360", "com.drivehub.kamera"};   // 1.2.0: + DriveHub Kamera

    /**
     * 1.1.0: pacchetto di un'app 360 sostitutiva installata (MG4 360, quelle conosciute, l'app scelta nel tasto 360 se
     * non è l'originale), altrimenti null.
     */
    public static String substitute(Context ctx) {
        Context c = ctx.getApplicationContext();
        String mg4 = Cam360.mg4Package(c);
        if (mg4 != null) return mg4;
        PackageManager pm = c.getPackageManager();
        for (String k : KNOWN_SUBSTITUTES) {
            try {
                pm.getPackageInfo(k, 0);
                return k;
            } catch (Exception ignored) {
            }
        }
        String chosen = chosenApp(c);
        if (chosen != null) {
            try {
                pm.getPackageInfo(chosen, 0);
                return chosen;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /** 1.1.0: pacchetto dell'app scelta nel tasto 360 ("un'altra app"), se non è l'originale; altrimenti null. */
    private static String chosenApp(Context c) {
        try {
            String v = new com.mg4.launcher.ui.Prefs(c).cam360();
            if (v == null || !v.startsWith(com.mg4.launcher.ui.Prefs.CAM_APP)) return null;
            String pkg = v.substring(com.mg4.launcher.ui.Prefs.CAM_APP.length());
            return pkg.isEmpty() || PKG.equals(pkg) ? null : pkg;
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * 1.1.0: true se pkg è una telecamera: quelle di sistema (RetroReturn.isCamera), MG4 360, le sostitutive conosciute e
     * l'app scelta nel tasto 360. Per retro.nessunaTelecamera e per il ripiego del tasto 360.
     */
    public static boolean isAnyCamera(Context c, String pkg) {
        if (pkg == null) return false;
        if (Cameras.isCamera(c, pkg)) return true;   // 1.4.0: elenco unico
        if (RetroReturn.isCamera(pkg)) return true;
        for (String k : KNOWN_SUBSTITUTES) if (k.equals(pkg)) return true;
        if (pkg.equals(Cam360.mg4Package(c))) return true;
        return pkg.equals(chosenApp(c));
    }

    /** Stato dell'app originale: assente, attiva, o spenta con l'elenco di cosa è spento. */
    public static final class State {
        public boolean installed;
        /** Stato dell'app intera (PackageManager.COMPONENT_ENABLED_STATE_*). */
        public int appSetting = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
        /** Componenti spenti apposta (stato DISABLED o DISABLED_USER), nome breve. */
        public final List<ComponentName> disabled = new ArrayList<>();
        /** Tutti i componenti con il loro stato, per la diagnostica completa. */
        public final List<String> all = new ArrayList<>();

        public boolean appOff() {
            return appSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    || appSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    || appSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED;
        }

        public boolean active() {
            return installed && !appOff() && disabled.isEmpty();
        }

        /** "attiva" oppure "SPENTA (app spenta, 2 componenti: AVMActivity, …)". */
        public String text() {
            if (!installed) return "assente";
            if (active()) return "attiva";
            StringBuilder sb = new StringBuilder("SPENTA (");
            if (appOff()) sb.append("app spenta, stato ").append(appSetting);
            if (!disabled.isEmpty()) {
                if (appOff()) sb.append(", ");
                sb.append(disabled.size()).append(disabled.size() == 1 ? " componente: " : " componenti: ");
                for (int i = 0; i < disabled.size() && i < 6; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(shortName(disabled.get(i)));
                }
                if (disabled.size() > 6) sb.append(", …");
            }
            return sb.append(')').toString();
        }
    }

    private static String shortName(ComponentName cn) {
        String c = cn.getClassName();
        return c.startsWith(PKG) ? c.substring(PKG.length()) : c;
    }

    private static String settingName(int s) {
        switch (s) {
            case PackageManager.COMPONENT_ENABLED_STATE_DEFAULT: return "predefinito";
            case PackageManager.COMPONENT_ENABLED_STATE_ENABLED: return "acceso";
            case PackageManager.COMPONENT_ENABLED_STATE_DISABLED: return "SPENTO";
            case PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER: return "SPENTO (utente)";
            case PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED: return "SPENTO finché non si usa";
            default: return String.valueOf(s);
        }
    }

    /** Legge lo stato (chiamate al PackageManager: meglio da un thread di lavoro, ma sono veloci). */
    public static State read(Context c) {
        State st = new State();
        PackageManager pm = c.getPackageManager();
        PackageInfo pi;
        try {
            pi = pm.getPackageInfo(PKG, PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS
                    | PackageManager.GET_PROVIDERS | PackageManager.MATCH_DISABLED_COMPONENTS);
        } catch (Exception e) {
            return st;   // non installata
        }
        st.installed = true;
        try {
            st.appSetting = pm.getApplicationEnabledSetting(PKG);
        } catch (Exception ignored) {
        }
        addAll(pm, st, pi.activities, "attività");
        addAll(pm, st, pi.services, "servizio");
        addAll(pm, st, pi.receivers, "receiver");
        addAll(pm, st, pi.providers, "provider");
        return st;
    }

    private static void addAll(PackageManager pm, State st, ComponentInfo[] list, String kind) {
        if (list == null) return;
        for (ComponentInfo ci : list) {
            ComponentName cn = new ComponentName(PKG, ci.name);
            int s;
            try {
                s = pm.getComponentEnabledSetting(cn);
            } catch (Exception e) {
                continue;
            }
            boolean off = s == PackageManager.COMPONENT_ENABLED_STATE_DISABLED || s == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER;
            if (off) st.disabled.add(cn);
            st.all.add(kind + " " + shortName(cn) + ": " + settingName(s) + (ci.enabled ? "" : " (spento nel manifest)"));
        }
    }

    /**
     * Controlla e, se serve e si può, riaccende. why: chi lo chiede (avvio, pacchetto tolto/cambiato, tasto 360).
     * Restituisce lo stato dopo. Da un thread di lavoro.
     */
    public static synchronized State ensure(Context ctx, String why) {
        Context c = ctx.getApplicationContext();
        State st = read(c);
        if (!st.installed) {
            log("telecamera originale assente", why);
            return st;
        }
        if (st.active()) {
            log("telecamera originale attiva", why);
            return st;
        }
        String sub = substitute(c);
        // 1.4.2 (punto 1b): con «Telecamera» = Originale scelta si riaccende anche con un'app esterna installata
        boolean origChosen = com.mg4.launcher.ui.Prefs.CAM_ORIGINAL.equals(new com.mg4.launcher.ui.Prefs(c).cam360());
        if (sub != null && !origChosen) {   // 1.1.0: c'è un'app 360 sostitutiva: decide lei, non si tocca niente
            log("telecamera originale " + st.text() + " · non toccata: c'è " + sub, why);
            return st;
        }
        // 1.4.3 (punto 2c): niente battaglia. Se un'app 360 la rispegne dopo una nostra riaccensione non si riaccende più,
        // finché l'utente non cambia la scelta «Telecamera» o l'app non viene tolta (lo decide CameraGuard)
        com.mg4.launcher.ui.Prefs pr = new com.mg4.launcher.ui.Prefs(c);
        String blocked = pr.camBlockedBy();
        if (!blocked.isEmpty() && com.mg4.launcher.ui.Cam360.installed(c, blocked)) {
            log("telecamera originale " + st.text() + " · rispenta da " + blocked + ": non la riaccendo", why);
            return st;
        }
        String before = st.text();
        PackageManager pm = c.getPackageManager();
        String err = null;
        try {
            if (st.appOff()) pm.setApplicationEnabledSetting(PKG, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, 0);
            for (ComponentName cn : st.disabled) {
                pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
            }
        } catch (Throwable e) {
            err = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        }
        State after = read(c);
        // 1.4.3 (punto 2c): riaccesa da noi con un'app 360 installata: se la si ritrova spenta, è la battaglia
        if (err == null && after.active() && sub != null) CameraGuard.markRelit(c);
        if (err == null && after.active()) log("telecamera originale " + before + " · riattivata dal launcher", why);
        else log("telecamera originale " + before + " · non riattivabile: " + (err != null ? err : "ancora " + after.text()), why);
        return after;
    }

    /** Riga nel log solo quando lo stato cambia (il motivo da solo non basta: niente righe a ogni app installata). */
    private static void log(String state, String why) {
        if (state.equals(lastLog)) return;
        lastLog = state;
        Diag.put("barra.tasto360", state + " · " + why);
    }

    /** Controllo in sottofondo (avvio, pacchetti). */
    public static void ensureAsync(Context ctx, String why) {
        Context c = ctx.getApplicationContext();
        new Thread(() -> ensure(c, why), "mg4-telecamera").start();
    }
}
