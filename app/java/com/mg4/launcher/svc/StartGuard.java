// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.os.SystemClock;

import java.util.List;

/**
 * Logica comune dell'avvio all'accensione, usata dal servizio di accessibilità (eventi di cambio finestra) e,
 * se il servizio non è attivo, dal controllo di riserva ogni 400 ms (BootWatcher).
 * <p>
 * Finestra di avvio: dall'accensione (o dal risveglio dello schermo) fino a 5 s dopo che il nostro launcher è in
 * primo piano. Dalla 0.8.6-beta: se la home MG non è ancora comparsa, la finestra resta aperta finché il firmware
 * non la porta davanti almeno una volta (al massimo 3 minuti), perché su alcune auto arriva dopo il nostro launcher. Dentro la finestra, se compare la home MG, si riapre il nostro launcher (al
 * massimo 3 volte). Non interviene se la home MG è stata aperta apposta, se in primo piano c'è un'altra app
 * (retrocamera, CarPlay, Android Auto, chiamata, avvisi) o se l'interruttore è spento / c'è l'officina.
 */
public final class StartGuard {
    private static final long WINDOW_MS = 60_000, OURS_STABLE_MS = 5000, ORIGINAL_GRACE_MS = 10 * 60_000L;
    /** Attesa massima della home MG, se non è ancora comparsa (0.8.6-beta). */
    private static final long WAIT_MG_MS = 180_000, AFTER_MG_MS = 30_000;
    private static final int MAX_RESTARTS = 3;

    // tempi da SystemClock.elapsedRealtime() (ms dall'accensione), -1 = non ancora
    private static long tProcess = -1, tA11y = -1, tBoot = -1, tMg = -1, tOurs = -1;
    private static long windowStart = -1, oursSince = -1, deadline = -1;
    private static boolean mgInWindow;
    private static int restarts;
    private static String windowWhy = "";
    static volatile boolean a11yConnected;

    private StartGuard() {}

    /**
     * Utente sbloccato? Prima dello sblocco le impostazioni del launcher (credential storage) non sono leggibili e
     * leggerle fa crashare il processo (0.8.7-beta: ogni lavoro dell'avvio aspetta lo sblocco).
     */
    public static boolean unlocked(Context c) {
        try {
            android.os.UserManager um = (android.os.UserManager) c.getSystemService(Context.USER_SERVICE);
            return um == null || um.isUserUnlocked();
        } catch (Throwable e) {
            return true;
        }
    }

    /** Da chiamare quando l'utente apre apposta la home MG: per un po' l'avvio non interviene. */
    public static void userOpenedOriginal(Context c) {
        // 0.9.6: tempo dall'accensione + numero dell'accensione (l'orologio dell'auto all'avvio può essere indietro di ore e
        // il permesso restava valido anche all'accensione successiva)
        sp(c).edit().putLong("homeOriginaleFinoA", SystemClock.elapsedRealtime() + ORIGINAL_GRACE_MS)
                .putInt("homeOriginaleAvvio", bootCount(c)).apply();
    }

    private static int bootCount(Context c) {
        try {
            return android.provider.Settings.Global.getInt(c.getContentResolver(), android.provider.Settings.Global.BOOT_COUNT, -1);
        } catch (Throwable e) {
            return -1;
        }
    }

    /** Home MG aperta apposta da poco, in questa stessa accensione? */
    private static boolean originalGrace(Context c) {
        SharedPreferences s = sp(c);
        return s.getInt("homeOriginaleAvvio", -2) == bootCount(c)
                && SystemClock.elapsedRealtime() < s.getLong("homeOriginaleFinoA", 0);
    }

    // --- home dell'auto da sostituire all'accensione (2.0.0: un altro launcher installato dall'utente non si sostituisce più) ---
    private static final java.util.Map<String, Boolean> homeCache = new java.util.HashMap<>();

    static boolean isHome(Context c, String pkg) {
        if (BootWatcher.MG_HOME.equals(pkg)) return true;
        if (pkg == null) return false;
        Boolean v = homeCache.get(pkg);
        if (v == null) {
            v = HomeLock.isOtherHome(c, pkg);
            homeCache.put(pkg, v);
            if (v) Diag.put("avvio.altraHome", pkg);
        }
        return v;
    }

    /** Solo le home dell'auto (MG): quelle installate dall'utente restano dove sono. */
    private static boolean toReplace(Context c, String pkg) {
        return isHome(c, pkg) && !HomeRule.thirdParty(pkg, c.getPackageName());
    }

    /**
     * App che all'accensione non si coprono: telecamere (1.4.0: elenco unico {@link Cameras}, prima mancavano MG4 Vista,
     * com.saicmotor.evs, com.drivehub.kamera e com.mg4mod.view360), telefonate, CarPlay/Android Auto, navigatore.
     */
    static boolean keepInFront(Context c, String pkg) {
        if (Cameras.isCamera(c, pkg)) return true;
        String p = pkg.toLowerCase(java.util.Locale.ROOT);
        for (String k : new String[]{"aroundview", "avm", "rvc", "camera", "btcall", "phone", "dialer", "incall", "carplay",
                "androidauto", "allgo", "telenav", "navi", "map", "waze"}) {
            if (p.contains(k)) return true;
        }
        return false;
    }

    /**
     * 0.9.6: se dopo qualche secondo dall'accensione la home MG non è comparsa e davanti non c'è un'app da lasciare
     * (es. la proiezione sul quadro), si apre comunque il launcher (una volta). Chiamato dal servizio di accessibilità.
     */
    public static synchronized void lateCheck(Context c) {
        if (windowStart < 0 || !windowOpen() || mgInWindow || tOurs >= 0 && oursSince >= 0) return;
        if (!HomeMode.active(c) || originalGrace(c)) return;
        String top = topPackage(c);
        if (top != null && (c.getPackageName().equals(top) || keepInFront(c, top))) {
            Diag.put("avvio.homeAssente", "home MG non comparsa; davanti " + top + ": lasciata");
            return;
        }
        // 1.4.0 (punto 1): mai sopra una telecamera, né in R né nei 3 s dopo (09/12, auto di Ernesto: launcher aperto
        // sopra MG4 Vista in retromarcia). Il controllo si ripete da solo (servizio di accessibilità): niente ripresa qui.
        String no = Front.blockReason(c, false);
        if (no != null) {
            noteBlocked(c, no, top);
            return;
        }
        if (restarts < MAX_RESTARTS) {
            restarts++;
            HomeMode.openOurs(c);
            Diag.put("avvio.homeRipresa", "aperto il launcher: home MG non comparsa, davanti " + (top == null ? "nessuna app" : top));
        }
    }

    private static String lastBlockedLine = "";
    private static volatile boolean retryQueued;

    /** 1.4.0: «non aperto: leva in R / telecamera davanti (pkg)», una riga per motivo (il controllo si ripete). */
    private static void noteBlocked(Context c, String why, String top) {
        String line = "non aperto: " + why + (top == null || why.contains(top) ? "" : " · davanti " + top) + " (" + windowWhy + ")";
        if (line.equals(lastBlockedLine)) return;
        lastBlockedLine = line;
        Diag.put("avvio.homeRipresa", line);
        Diag.put("front.bloccato", "avvio (StartGuard) · " + why);
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
    }

    public static synchronized void markProcess() {
        if (tProcess < 0) {
            tProcess = Process.getStartElapsedRealtime();
            BootLog.markAt("launcher", tProcess, null);
        }
    }

    public static synchronized void markA11y() {
        markProcess();
        if (tA11y < 0) tA11y = SystemClock.elapsedRealtime();
        times();
    }

    public static synchronized void markBoot() {
        markProcess();
        if (tBoot < 0) tBoot = SystemClock.elapsedRealtime();
        times();
    }

    /** Apre la finestra di avvio (accensione o risveglio dello schermo). */
    public static synchronized void openWindow(Context c, String why) {
        markProcess();
        if (!HomeMode.active(c)) {
            Diag.put("avvio.homeRipresa", "no (" + HomeMode.reason(c) + ")");
            return;
        }
        if (HomeDefault.leaveAlone(c)) {
            windowStart = -1;
            String other = HomeDefault.otherChoice(c);
            Diag.put("avvio.homeRipresa", "no (" + (other == null ? "Android chiede quale launcher usare" : "home scelta dall'utente: " + other) + ")");
            return;
        }
        if (windowOpen()) return;
        windowStart = SystemClock.elapsedRealtime();
        deadline = windowStart + WAIT_MG_MS;
        mgInWindow = false;
        oursSince = -1;
        restarts = 0;
        windowWhy = why;
        Diag.put("avvio.homeRipresa", "controllo in corso (" + why + ")");
    }

    public static synchronized boolean windowOpen() {
        return windowStart >= 0 && SystemClock.elapsedRealtime() < deadline;
    }

    /** true se nella finestra attuale la home MG è già comparsa (o la finestra è chiusa). */
    public static synchronized boolean mgSeenInWindow() {
        return windowStart < 0 || mgInWindow;
    }

    /** Nuova app in primo piano (evento di accessibilità o controllo periodico). */
    public static synchronized void onForeground(Context c, String pkg) {
        if (pkg == null || otherDisplay(pkg)) return;   // 1.0.6: le app del quadro non sono "davanti"
        long now = SystemClock.elapsedRealtime();
        if (BootWatcher.MG_HOME.equals(pkg) && tMg < 0) {
            tMg = now;
            Diag.put("avvio.primoPiano", pkg + " dopo " + (now / 1000) + " s");
            times();
        }
        if (c.getPackageName().equals(pkg) && tOurs < 0) {
            tOurs = now;
            times();
        }
        if (windowStart < 0) return;
        if (now >= deadline) {
            close(restarts > 0 ? "sì (tempo scaduto)" : mgInWindow ? "no (tempo scaduto)" : "no (home MG mai comparsa in 3 min)");
            return;
        }
        if (!HomeMode.active(c)) {
            close("no (" + HomeMode.reason(c) + ")");
            return;
        }
        if (toReplace(c, pkg)) {
            oursSince = -1;
            if (!mgInWindow) {
                mgInWindow = true;
                // da qui bastano i tempi di prima: 60 s dall'inizio, ma almeno 30 s per verificare la riapertura
                deadline = Math.max(windowStart + WINDOW_MS, now + AFTER_MG_MS);
            }
            if (originalGrace(c)) {
                close("no (home MG aperta apposta)");
                return;
            }
            if (RetroReturn.suppressHome()) {
                Diag.put("avvio.homeRipresa", "fermo: ritorno all'app di prima dopo la retromarcia (" + windowWhy + ")");
                return;
            }
            if (restarts < MAX_RESTARTS) {
                String no = Front.blockReason(c, false);   // 1.4.0: in R o subito dopo non si apre niente
                if (no != null) {
                    noteBlocked(c, no, pkg);
                    // la home MG resta davanti e non arrivano altri eventi: si riprova UNA volta a R finita da 3 s
                    if (!retryQueued) {
                        retryQueued = true;
                        final Context app = c.getApplicationContext();
                        Front.canTakeFront(app, "avvio (home MG da sostituire)", false, () -> {
                            retryQueued = false;
                            String t = topPackage(app);
                            if (t != null && toReplace(app, t)) onForeground(app, t);
                        });
                    }
                    return;
                }
                restarts++;
                HomeMode.openOurs(c);
                Diag.put("avvio.homeRipresa", "riaperto il launcher (tentativo " + restarts + ", " + windowWhy + ")");
            }
        } else if (c.getPackageName().equals(pkg)) {
            if (oursSince < 0) oursSince = now;
            if (now - oursSince >= OURS_STABLE_MS) {
                if (mgInWindow) close(restarts > 0 ? "sì" : "no (già in primo piano)");
                else Diag.put("avvio.homeRipresa", "launcher davanti, in attesa della home MG (" + windowWhy + ")");
            }
        } else {
            oursSince = -1;   // un'altra app (retrocamera, CarPlay, chiamata...): non si tocca
        }
    }

    private static void close(String result) {
        Diag.put("avvio.homeRipresa", result + ", tentativi " + restarts + " (" + windowWhy + ")");
        windowStart = -1;
        deadline = -1;
        oursSince = -1;
    }

    /** App che stanno su altri schermi (il quadro, display 1): non sono mai "davanti" sullo schermo centrale. */
    private static final String[] OTHER_DISPLAY_PKGS = {"com.saicmotor.hmi.clusterprojection"};
    /** Per le prove: app davanti finta (null = vera). */
    static volatile java.util.function.Supplier<String> testTop;

    /** Per le prove: stato dell'avvio come a processo appena partito. */
    static synchronized void resetForTest() {
        tProcess = tA11y = tBoot = tMg = tOurs = -1;
        windowStart = oursSince = deadline = -1;
        mgInWindow = false;
        restarts = 0;
        windowWhy = "";
        lastBlockedLine = "";
        retryQueued = false;
        testTop = null;
    }

    private static java.lang.reflect.Method stackInfos;
    private static volatile boolean stacksFailed;
    private static volatile String topHow = "";

    /**
     * App in primo piano sullo schermo centrale (display 0). 1.0.6 (issue #43): la proiezione sul quadro
     * (com.saicmotor.hmi.clusterprojection, display 1) risultava "davanti" e la ripresa dell'avvio si fermava.
     * Prima scelta: getAllStackInfos (MANAGE_ACTIVITY_STACKS, firma platform), il primo stack visibile del display 0.
     * Riserva: getRunningTasks (REAL_GET_TASKS) saltando le app note degli altri schermi.
     */
    public static String topPackage(Context c) {
        java.util.function.Supplier<String> tt = testTop;
        if (tt != null) return tt.get();
        if (!stacksFailed) {
            try {
                if (stackInfos == null) {
                    Object am = ActivityManager.class.getMethod("getService").invoke(null);
                    stackInfos = am.getClass().getMethod("getAllStackInfos");
                }
                Object am = ActivityManager.class.getMethod("getService").invoke(null);
                List<?> l = (List<?>) stackInfos.invoke(am);
                String found = null;
                if (l != null) {
                    for (Object si : l) {
                        Class<?> k = si.getClass();
                        if (k.getField("displayId").getInt(si) != 0 || !k.getField("visible").getBoolean(si)) continue;
                        android.content.ComponentName top = (android.content.ComponentName) k.getField("topActivity").get(si);
                        if (top == null) continue;
                        found = top.getPackageName();
                        break;
                    }
                }
                how("schermo centrale (stack del display 0)");
                return found;
            } catch (Throwable e) {
                stacksFailed = true;
                Throwable t = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
                Diag.put("avvio.primoPianoMetodo", "stack non leggibili (" + t.getClass().getSimpleName() + "): uso l'elenco dei task");
            }
        }
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            @SuppressWarnings("deprecation")
            List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(6);
            if (tasks == null) return null;
            for (ActivityManager.RunningTaskInfo ti : tasks) {
                if (ti.topActivity == null) continue;
                String p = ti.topActivity.getPackageName();
                if (otherDisplay(p)) continue;
                how("elenco dei task, saltate le app del quadro");
                return p;
            }
            return null;
        } catch (Throwable e) {
            return null;
        }
    }

    static boolean otherDisplay(String pkg) {
        for (String p : OTHER_DISPLAY_PKGS) if (p.equals(pkg)) return true;
        return false;
    }

    private static void how(String h) {
        if (h.equals(topHow)) return;
        topHow = h;
        Diag.put("avvio.primoPianoMetodo", h);
    }

    private static String s(long t) {
        return t < 0 ? "—" : String.format(java.util.Locale.US, "%.1fs", t / 1000f);
    }

    private static void times() {
        Diag.put("avvio.tempi", "processo " + s(tProcess) + " · accessibilità " + s(tA11y) + " · boot " + s(tBoot)
                + " · home MG " + s(tMg) + " · nostro launcher " + s(tOurs));
    }
}
