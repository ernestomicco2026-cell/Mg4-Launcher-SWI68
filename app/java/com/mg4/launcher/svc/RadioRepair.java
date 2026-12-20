// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

/**
 * Riparazione del servizio radio sui firmware SWI68 vecchi (R46/R59, RadioService_eh32_P).
 *
 * Il servizio radio, appena parte, rilegge i promemoria dei programmi DAB salvati nel suo database
 * (ProgramAlarm.resetDabAlarm) e crasha se uno ha l'ora vuota (NullPointerException in setProgramReminder).
 * Il promemoria resta nel database, quindi crasha a ogni avvio. Quando muore con la sessione DAB aperta,
 * system_server chiude la sessione (BroadcastRadioService hal1 Dab.close da binderDied) e va in crash nativo
 * (SIGSEGV in Dab::nativeClose): si riavvia tutto l'infotainment.
 *
 * Se nel buffer crash di logcat c'è questo crash, il launcher cancella i dati del servizio radio
 * (come "pm clear com.saicmotor.service.radio"), solo quando il servizio NON è in esecuzione: così il
 * promemoria rotto sparisce senza far morire il servizio con la sessione DAB aperta.
 * <p>
 * 0.9.2: se il servizio è in <b>crash continuo</b> (1.2.3: almeno {@link #LOOP_CRASHES} crash dei promemoria in questo
 * avvio di Android) non sarà mai "fermo": muore e riparte da solo ogni secondo, e a ogni morte con la sessione
 * DAB aperta può riavviare tutto l'infotainment. In quel caso i dati si cancellano anche col servizio in esecuzione
 * (al massimo un riavvio, poi il giro si ferma). Visto nei log su due auto con radio 3A111 (riavvii ogni 10–15 minuti).
 * 1.2.3 (issue #4): si cancella solo in P e ferma, mai in marcia. Se il promemoria ricompare dopo una riparazione, la
 * riga radio.riparazione.ricomparso dice dopo quanto e quali app/processi si sono visti nel frattempo.
 * <p>
 * 1.3.1: niente più limite di 3 riparazioni al giorno (il 06/12 sulla R40 di Bootino il limite ha lasciato l'auto a
 * riavviarsi: promemoria → crash della radio → crash del servizio DAB di sistema → crash di system_server). Si ripara
 * OGNI volta che c'è un crash dei promemoria non ancora riparato, sempre e solo in P e ferma, anche col servizio in
 * esecuzione e subito dopo l'avvio (se marcia e velocità non sono ancora lette si aspetta la prima lettura valida, al
 * massimo 60 s, controllando ogni 3 s). Protezione dai cicli: più di 3 riparazioni in 10 minuti → si continua a
 * riparare, riga radio.riparazione.ciclo e un avviso una volta sola. In radio.riparazione.ricomparso anche le app
 * installate che possono usare il servizio radio, con la versione.
 */
public final class RadioRepair {
    public static final String PKG = "com.saicmotor.service.radio";
    private static final String PREFS = "radio_repair";
    /** 1.3.1: protezione dai cicli: più di tante riparazioni in CYCLE_MS → riga e avviso (si ripara lo stesso). */
    static final int CYCLE_MAX = 3;
    static final long CYCLE_MS = 10 * 60_000L;
    /** 1.3.1: attesa massima della prima lettura valida di marcia e velocità prima di riparare. */
    static final long STATE_WAIT_MS = 60_000L;
    private static volatile long waitingSince;
    private static volatile Runnable cycleListener;
    /** Solo per le prove: risultato finto della cancellazione (null = vera). */
    static volatile String testClear;
    /** Crash continuo: almeno tanti crash dei promemoria in questo avvio di Android (1.2.3; prima negli ultimi 120 s). */
    static final int LOOP_CRASHES = 3;
    /** Crash dei promemoria di questo avvio di Android trovati nell'ultima lettura del buffer. */
    private static volatile int recentCrashes;

    private RadioRepair() {
    }

    /** Solo per le prove. */
    static int recentCrashesForTest() {
        return recentCrashes;
    }

    /** 1.3.1: true mentre si aspetta la prima lettura valida di marcia e velocità (il controllo si rifà ogni 3 s). */
    public static boolean waitingForState() {
        return waitingSince > 0 && System.currentTimeMillis() - waitingSince < STATE_WAIT_MS;
    }

    /** 1.3.1: testo per il Controllo funzioni (voce radio, firmware vecchi). */
    public static String checkText() {
        String v = Diag.value("radio.riparazione"), cy = Diag.value("radio.riparazione.ciclo");
        return "riparazione automatica (ogni volta che serve, solo in P e ferma): "
                + ("—".equals(v) ? "nessun crash dei promemoria" : v) + ("—".equals(cy) ? "" : " · ciclo: " + cy);
    }

    /** 1.3.1: chi mostra l'avviso dei cicli (MainActivity). */
    public static void setCycleListener(Runnable r) {
        cycleListener = r;
    }

    /**
     * Ultimo crash "promemoria DAB" trovato nel buffer crash (ms), 0 se nessuno.
     * 1.2.3: si legge tutto il buffer (per tempo, non più le ultime 600 righe) e si contano i crash di QUESTO avvio di
     * Android (anche quelli con l'orologio non ancora impostato, "01-01"): sono loro il "crash continuo".
     */
    static long lastAlarmCrash() {
        long last = 0;
        int thisBoot = 0;
        long boot = CrashLog.bootWall();
        try {
            boolean radioBlock = false;
            long stamp = 0;
            for (CrashLog.Line ln : CrashLog.all()) {
                String l = ln.text;
                if (l.contains("FATAL EXCEPTION")) {
                    stamp = ln.at;
                    radioBlock = false;
                } else if (l.contains("Process: " + PKG + ",")) {
                    radioBlock = true;
                } else if (radioBlock && stamp != 0 && l.contains("ProgramAlarm.setProgramReminder")) {
                    // orologio non impostato: è di questo avvio, poco dopo l'avvio del kernel
                    long t = stamp == -1 ? boot + 1000 : stamp;
                    if (t > last) last = t;
                    if (stamp == -1 || t >= boot - 60_000) thisBoot++;
                    radioBlock = false;
                }
            }
        } catch (Exception e) {
            Diag.error("radio.riparazione.log", e.toString());
        }
        recentCrashes = thisBoot;
        return last;
    }

    static boolean serviceRunning(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> list = am.getRunningAppProcesses();
            if (list == null) return true;   // non si sa: meglio non toccare
            for (ActivityManager.RunningAppProcessInfo pi : list) {
                if (PKG.equals(pi.processName) || (pi.processName != null && pi.processName.startsWith(PKG + ":"))) return true;
            }
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** True se c'è un crash del promemoria DAB non ancora riparato (finché è così non si avvia la radio). */
    public static boolean pending(Context ctx) {
        try {
            long crash = lastAlarmCrash();
            return crash > 0 && crash > prefs(ctx).getLong("at", 0);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Controlla e, se serve, ripara. Da chiamare su un thread in background, solo sui firmware vecchi.
     * @return true se il problema c'è ed è ancora da riparare (servizio in esecuzione o riparazione fallita)
     */
    public static boolean check(Context ctx) {
        app = ctx.getApplicationContext();
        long crash = lastAlarmCrash();
        SharedPreferences sp;
        try {
            sp = prefs(ctx);
        } catch (Exception e) {
            Diag.error("radio.riparazione", "preferenze non disponibili: " + e);
            return false;
        }
        long done = sp.getLong("at", 0);
        if (crash == 0) {
            Diag.put("radio.riparazione", done == 0 ? "nessun crash dei promemoria DAB" : "riparata " + clock(done) + ", nessun nuovo crash");
            return false;
        }
        if (crash <= done) {
            Diag.put("radio.riparazione", "riparata " + clock(done) + " (ultimo crash promemoria DAB " + clock(crash) + ")");
            return false;
        }
        long now = System.currentTimeMillis();
        // 1.2.3: il promemoria rotto è tornato dopo una riparazione → chi l'ha riscritto? (una riga per crash)
        if (done > 0 && sp.getLong("ricomparsoPer", 0) != crash) {
            sp.edit().putLong("ricomparsoPer", crash).apply();
            Diag.put("radio.riparazione.ricomparso", "dopo " + Math.max(0, (crash - done) / 60_000) + " min (riparata " + clock(done)
                    + ", crash " + clock(crash) + ") · app davanti nel frattempo: " + nz(sp.getString("fg", ""))
                    + " · processi nuovi: " + nz(newProcesses(ctx, sp.getString("procs", "")))
                    + " · app installate che possono usare la radio: " + nz(radioApps(ctx)));
        }
        // 1.2.3: si cancella solo in P e ferma, mai in marcia; altrimenti si aspetta la prossima P (la radio resta ferma).
        // 1.3.1: se marcia e velocità non sono ancora lette (subito dopo l'avvio) si aspetta la prima lettura valida,
        // al massimo 60 s (controllo ogni 3 s); senza lettura non si ripara mai alla cieca.
        int parked = SafetyPause.parked();
        if (parked != 1) {
            String why;
            if (parked == 0) {
                waitingSince = 0;
                why = "aspetto la P e l'auto ferma (mai in marcia)";
            } else {
                if (waitingSince == 0) waitingSince = now;
                why = now - waitingSince < STATE_WAIT_MS ? "aspetto la prima lettura di marcia e velocità (al massimo 60 s)"
                        : "marcia e velocità non lette in 60 s: non riparo alla cieca, riprovo";
            }
            Diag.put("radio.riparazione", "crash promemoria DAB " + clock(crash) + ": " + why);
            return true;
        }
        waitingSince = 0;
        // 1.3.1: niente limite al giorno e niente attesa che il servizio si fermi: si ripara a ogni crash, in P e ferma
        boolean loop = recentCrashes >= LOOP_CRASHES;
        boolean running = serviceRunning(ctx);
        if (loop) Diag.put("radio.riparazione.crashContinuo", recentCrashes + " crash dei promemoria in questo avvio di Android"
                + " · in P e ferma: cancello i dati anche col servizio in esecuzione");
        String res = clear(ctx);
        boolean ok = res.startsWith("ok");
        int inCycle = 0;
        if (ok) {
            String hist = cycleHistory(sp.getString("storia", ""), now);
            inCycle = hist.isEmpty() ? 0 : hist.split(",").length;
            sp.edit().putLong("at", now).putString("storia", hist)
                    .putString("fg", "").putString("procs", processes(ctx)).apply();
        }
        Diag.put("radio.riparazione", "crash promemoria DAB " + clock(crash) + (loop ? " (crash continuo)" : "")
                + (running ? " · servizio in esecuzione" : "") + " → dati del servizio radio cancellati: " + res);
        if (inCycle > CYCLE_MAX) {
            Diag.put("radio.riparazione.ciclo", inCycle + " riparazioni negli ultimi 10 minuti: continuo a riparare ogni volta"
                    + " (in P e ferma)");
            if (!sp.getBoolean("avvisoCiclo", false)) {
                sp.edit().putBoolean("avvisoCiclo", true).apply();
                Runnable l = cycleListener;
                if (l != null) l.run();
            }
        }
        if (!ok) Diag.error("radio.riparazione", res);
        return !ok;
    }

    /** Riparazioni negli ultimi 10 minuti, compresa questa: "t1,t2,…" (solo istanti, niente altro). */
    static String cycleHistory(String old, long now) {
        StringBuilder sb = new StringBuilder();
        if (old != null) for (String x : old.split(",")) {
            try {
                long t = Long.parseLong(x.trim());
                if (now - t < CYCLE_MS && t <= now) sb.append(sb.length() == 0 ? "" : ",").append(t);
            } catch (NumberFormatException ignored) {
            }
        }
        return sb.append(sb.length() == 0 ? "" : ",").append(now).toString();
    }

    /**
     * 1.3.1: app installate che possono usare il servizio radio, con la versione: le app MG4 (com.mg4.*, tranne il
     * launcher), MG4 Control e le app non di sistema che chiedono permessi SAIC. Solo nomi di pacchetto e versioni.
     */
    static String radioApps(Context ctx) {
        try {
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            java.util.TreeSet<String> out = new java.util.TreeSet<>();
            for (android.content.pm.PackageInfo pi : pm.getInstalledPackages(android.content.pm.PackageManager.GET_PERMISSIONS)) {
                String p = pi.packageName;
                if (p == null || p.equals(ctx.getPackageName())) continue;
                boolean system = pi.applicationInfo != null && (pi.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                boolean saic = false;
                if (pi.requestedPermissions != null) for (String perm : pi.requestedPermissions) if (perm != null && perm.contains("saicmotor")) saic = true;
                if (p.startsWith("com.mg4.") || p.equals("com.mg4.control") || !system && saic) out.add(p + " " + pi.versionName);
            }
            return android.text.TextUtils.join(", ", out);
        } catch (Throwable e) {
            return "";
        }
    }

    private static String nz(String s) {
        return s == null || s.isEmpty() ? "nessuna" : s;
    }

    /** Nomi dei processi in esecuzione (solo nomi di pacchetto/processo, ordinati). */
    static String processes(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> list = am.getRunningAppProcesses();
            java.util.TreeSet<String> names = new java.util.TreeSet<>();
            if (list != null) for (ActivityManager.RunningAppProcessInfo pi : list) if (pi.processName != null) names.add(pi.processName);
            return android.text.TextUtils.join(",", names);
        } catch (Throwable e) {
            return "";
        }
    }

    /** Processi di adesso che non c'erano al momento della riparazione. */
    private static String newProcesses(Context ctx, String before) {
        java.util.Set<String> old = new java.util.HashSet<>(java.util.Arrays.asList(before.split(",")));
        StringBuilder sb = new StringBuilder();
        for (String p : processes(ctx).split(",")) {
            if (p.isEmpty() || old.contains(p)) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(p);
        }
        return sb.toString();
    }

    /** 1.2.3: app arrivata davanti (dalla scatola nera): si ricorda fino alla prossima riparazione, al massimo 30 nomi. */
    static void noteForeground(String pkg) {
        Context c = app;
        if (c == null || pkg == null || pkg.isEmpty()) return;
        try {
            SharedPreferences sp = prefs(c);
            if (sp.getLong("at", 0) == 0) return;   // mai riparata: non serve
            String fg = sp.getString("fg", "");
            for (String x : fg.split(", ")) if (x.equals(pkg)) return;
            if (fg.split(", ").length >= 30) return;
            sp.edit().putString("fg", fg.isEmpty() ? pkg : fg + ", " + pkg).apply();
        } catch (Throwable ignored) {
        }
    }

    private static volatile Context app;

    /** ActivityManager.clearApplicationUserData(pacchetto, null): serve CLEAR_APP_USER_DATA (firma platform). */
    private static String clear(Context ctx) {
        if (testClear != null) return testClear;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            for (java.lang.reflect.Method m : ActivityManager.class.getMethods()) {
                if (m.getName().equals("clearApplicationUserData") && m.getParameterTypes().length == 2
                        && m.getParameterTypes()[0] == String.class) {
                    Object r = m.invoke(am, PKG, null);
                    return Boolean.TRUE.equals(r) ? "ok" : "rifiutata (" + r + ")";
                }
            }
            return "metodo non trovato";
        } catch (Throwable e) {
            Throwable t = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            return "errore: " + t;
        }
    }

    private static String clock(long t) {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new java.util.Date(t));
    }
}
