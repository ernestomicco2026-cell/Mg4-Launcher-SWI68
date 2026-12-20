// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Home predefinita (ACTION_MAIN + CATEGORY_HOME): la nostra o quella MG originale. replacePreferredActivity
 * richiede SET_PREFERRED_APPLICATIONS, concesso dalla firma platform. Un aggiornamento del firmware o di un'app
 * di sistema può azzerarla: per questo si riconferma a ogni avvio del launcher.
 */
public final class HomeDefault {
    public static final ComponentName MG = new ComponentName(BootWatcher.MG_HOME, BootWatcher.MG_HOME + ".ui.MainActivity");

    private HomeDefault() {}

    /** Procedura di prima configurazione di Android: su alcune auto resta come home, ma non è la home MG. */
    public static final String PROVISION = "com.android.provision";

    public static boolean isProvision(String pkg) {
        return PROVISION.equals(pkg);
    }

    /** Stato della prima configurazione, per il log: "user_setup_complete=0, device_provisioned=1". */
    public static String provisionState(Context c) {
        String usc, dp;
        try {
            usc = String.valueOf(android.provider.Settings.Secure.getInt(c.getContentResolver(), "user_setup_complete", -1));
        } catch (Throwable e) {
            usc = "?";
        }
        try {
            dp = String.valueOf(android.provider.Settings.Global.getInt(c.getContentResolver(), android.provider.Settings.Global.DEVICE_PROVISIONED, -1));
        } catch (Throwable e) {
            dp = "?";
        }
        return "user_setup_complete=" + usc + ", device_provisioned=" + dp;
    }

    /** Se la home risolta è la prima configurazione di Android, lo scrive nel log (una volta per valore). */
    private static String noteProvision(Context c, String pkg) {
        if (!isProvision(pkg)) return "";
        String st = provisionState(c);
        Diag.put("avvio.homePrimaConfigurazione", "la home risulta " + PROVISION + " (prima configurazione di Android, non la home MG) · " + st);
        return " (prima configurazione di Android, non la home MG · " + st + ")";
    }

    // 1.0.8 (punto 1): ultima cosa che può aver fatto dimenticare la home predefinita (per il log home.scelta)
    private static volatile String lastCause = "sconosciuta";
    private static volatile long lastCauseAt;

    public static void noteCause(String what) {
        lastCause = what;
        lastCauseAt = android.os.SystemClock.elapsedRealtime();
    }

    /** La causa, se è successa negli ultimi 10 minuti. */
    public static String lastCause() {
        long age = android.os.SystemClock.elapsedRealtime() - lastCauseAt;
        return lastCauseAt > 0 && age < 10 * 60_000L ? lastCause + " (" + age / 1000 + " s fa)" : "sconosciuta";
    }

    public static ComponentName ours(Context c) {
        return new ComponentName(c.getPackageName(), "com.mg4.launcher.MainActivity");
    }

    /** Riconferma la nostra home (solo se è attiva, cioè interruttore acceso e niente officina). */
    public static void ensure(Context c) {
        ensure(c, null);
    }

    /**
     * 1.0.8 (punto 1): come {@link #ensure(Context)}, con il motivo nel log. Se la home era già la nostra la riga
     * non si riscrive (succede a ogni installazione di app: niente righe ripetute).
     */
    public static synchronized void ensure(Context c, String why) {
        if (!HomeMode.active(c)) {
            Diag.put("avvio.homePredefinita", "non riconfermata (" + HomeMode.reason(c) + ")");
            return;
        }
        HomeRule.Action a = rule(c);
        if (a == HomeRule.Action.LEAVE || a == HomeRule.Action.ASK) {
            Diag.put("avvio.homePredefinita", a == HomeRule.Action.LEAVE ? "lasciata all'altro launcher scelto dall'utente ("
                    + otherChoice(c) + ")" : "scelta lasciata all'utente (più launcher installati)");
            return;
        }
        String r = set(c, ours(c));
        if (r.startsWith("ok") || r.startsWith("ripristinata")) {
            sp(c).edit().remove(K_REQUESTED).remove(K_REQUESTED_AT).apply();
            noteOurs(c);
        }
        if (why == null) Diag.put("avvio.homePredefinita", r);
        else if (!"ok".equals(r)) Diag.put("avvio.homePredefinita", r + " · motivo: " + why);
    }

    // --- 2.0.0: un altro launcher scelto dall'utente non si sostituisce più -------------------------------------
    private static final String K_OTHER = "homeAltroLauncher", K_REQUESTED = "homeRichiesta", K_REQUESTED_AT = "homeRichiestaAlle",
            K_SEEN = "homeAltriVisti";
    /** 2.0.0: la richiesta dell'utente vale 10 minuti: se non riesce non deve restare valida per sempre. */
    static final long REQUEST_MS = 10 * 60_000L;

    private static android.content.SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
    }

    /** L'utente ha acceso "usa come home predefinita": la prossima volta la home si prende comunque. */
    public static void request(Context c) {
        sp(c).edit().putBoolean(K_REQUESTED, true).putLong(K_REQUESTED_AT, System.currentTimeMillis()).remove(K_OTHER).apply();
    }

    /** Richiesta dell'utente ancora valida; scaduta si toglie. */
    private static boolean requested(Context c) {
        android.content.SharedPreferences s = sp(c);
        if (!s.getBoolean(K_REQUESTED, false)) return false;
        long age = System.currentTimeMillis() - s.getLong(K_REQUESTED_AT, 0);
        if (age >= 0 && age < REQUEST_MS) return true;
        s.edit().remove(K_REQUESTED).remove(K_REQUESTED_AT).apply();
        return false;
    }

    /** 2.0.0: la home è la nostra: si annotano gli altri launcher presenti, perché con questi l'utente ha già scelto noi. */
    private static void noteOurs(Context c) {
        java.util.Set<String> now = new java.util.HashSet<>(others(c));
        if (!now.equals(sp(c).getStringSet(K_SEEN, null))) sp(c).edit().putStringSet(K_SEEN, now).apply();
    }

    private static Intent homeIntent() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
    }

    static String current(Context c) {
        ResolveInfo r = c.getPackageManager().resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY);
        return r == null || r.activityInfo == null ? "" : r.activityInfo.packageName;
    }

    /** Launcher dell'utente installati e attivi, oltre al nostro. */
    private static List<String> others(Context c) {
        List<String> out = new ArrayList<>();
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY))
            if (r.activityInfo != null && HomeRule.thirdParty(r.activityInfo.packageName, c.getPackageName())) out.add(r.activityInfo.packageName);
        return out;
    }

    /** L'altro launcher che l'utente usa come home, o null. Finché la home MG è accesa vale l'ultimo visto. */
    public static String otherChoice(Context c) {
        try {
            if (requested(c)) return null;
            String cur = current(c), saved = sp(c).getString(K_OTHER, null);
            if (HomeRule.thirdParty(cur, c.getPackageName())) {
                if (!cur.equals(saved)) sp(c).edit().putString(K_OTHER, cur).remove(K_SEEN).apply();
                return cur;
            }
            if (saved == null) return null;
            // "android" = Android chiede di nuovo: la scelta di prima non vale più
            if (!c.getPackageName().equals(cur) && !"android".equals(cur) && others(c).contains(saved)) return saved;
            sp(c).edit().remove(K_OTHER).apply();
        } catch (Throwable ignored) {
            // prima dello sblocco le preferenze non si leggono: nessuna scelta nota
        }
        return null;
    }

    static HomeRule.Action rule(Context c) {
        try {
            String cur = current(c);
            if (c.getPackageName().equals(cur)) noteOurs(c);
            // 2.0.0: la domanda di Android si lascia sempre all'utente se c'è un launcher nuovo. Si riprende la home solo se gli
            // altri launcher sono gli stessi con cui la home era già la nostra (scelta azzerata da un aggiornamento)
            boolean ask = HomeRule.newLauncher(others(c), sp(c).getStringSet(K_SEEN, null));
            return HomeRule.decide(cur, c.getPackageName(), otherChoice(c), ask, requested(c));
        } catch (Throwable e) {
            return HomeRule.Action.TAKE;
        }
    }

    /** La home è dell'utente (altro launcher scelto, o scelta ancora da fare): il launcher non si mette davanti da solo. */
    public static boolean leaveAlone(Context c) {
        HomeRule.Action a = rule(c);
        return a == HomeRule.Action.LEAVE || a == HomeRule.Action.ASK;
    }

    /** Rende predefinita la home MG originale. */
    public static void setMg(Context c) {
        Diag.put("avvio.homePredefinita", "MG: " + set(c, MG));
    }

    /** Imposta la home predefinita; restituisce "ok" (già così), "ripristinata" o "errore: …". */
    private static String set(Context c, ComponentName target) {
        try {
            PackageManager pm = c.getPackageManager();
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo cur = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            String curPkg = cur != null && cur.activityInfo != null ? cur.activityInfo.packageName : "";
            if (target.getPackageName().equals(curPkg)) return "ok";
            noteProvision(c, curPkg);
            List<ResolveInfo> all = pm.queryIntentActivities(home, 0);
            List<ComponentName> set = new ArrayList<>();
            int bestMatch = 0;
            for (ResolveInfo ri : all) {
                set.add(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name));
                bestMatch = Math.max(bestMatch, ri.match);
            }
            IntentFilter f = new IntentFilter(Intent.ACTION_MAIN);
            f.addCategory(Intent.CATEGORY_HOME);
            f.addCategory(Intent.CATEGORY_DEFAULT);
            int match = bestMatch != 0 ? bestMatch : IntentFilter.MATCH_CATEGORY_EMPTY;
            // API nascosta in Android 9: si chiama per reflection
            PackageManager.class.getMethod("replacePreferredActivity", IntentFilter.class, int.class, ComponentName[].class, ComponentName.class)
                    .invoke(pm, f, match, set.toArray(new ComponentName[0]), target);
            ResolveInfo now = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            boolean ok = now != null && now.activityInfo != null && target.getPackageName().equals(now.activityInfo.packageName);
            String nowPkg = now != null && now.activityInfo != null ? now.activityInfo.packageName : "nessuna";
            return ok ? "ripristinata (era " + (curPkg.isEmpty() ? "nessuna" : curPkg) + noteProvision(c, curPkg) + ")"
                    : isProvision(nowPkg) ? "non cambiata: davanti c'è " + nowPkg + noteProvision(c, nowPkg)
                    : "errore: ancora " + nowPkg;
        } catch (Throwable e) {
            Throwable t = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            return "errore: " + t;
        }
    }
}
