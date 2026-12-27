// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import com.mg4.launcher.ui.Cam360;

/**
 * 1.4.2 (punto 1): retromarcia, SOLO log e controlli. Regola definitiva di Ernesto: il launcher NON apre e NON forza MAI
 * una telecamera. In R la gestisce l'app esterna scelta (MG4 Vista, MG4 Camera Mod, DriveHub) oppure l'auto con la
 * telecamera originale. Tolte per sempre la rete di sicurezza della 1.3.8 → 1.4.1 (apriva una seconda telecamera sopra
 * quella in arrivo e la lasciava aperta senza R) e la riserva della prima 1.4.2.
 * <p>
 * Qui resta: chi ha risposto alla R e dopo quanto (retro.chiRisponde), il launcher che Android rimette davanti in R
 * (MainActivity lo toglie subito; retro.launcherInR), la telecamera delle frecce chiusa all'avviso della R e il
 * controllo «retromarcia». Le regole stanno in {@link RetroLogic}; la sicurezza della telecamera in {@link CameraGuard}.
 */
public final class RetroNet {
    private static volatile Context app;
    private static volatile Handler h;
    private static volatile String lastResponderLogged = "";
    private static volatile boolean shownLogged;

    private RetroNet() {}

    public static synchronized void start(Context c) {
        if (h != null) return;
        app = c.getApplicationContext();
        HandlerThread t = new HandlerThread("mg4-retro");
        t.start();
        h = new Handler(t.getLooper());
        Front.start();   // la marcia degli avvisi del servizio passa da Front.noteGear
        CameraGuard.start(app, h);
    }

    static boolean isSystem(String pkg) {
        return "com.android.systemui".equals(pkg) || "android".equals(pkg) || pkg.contains("inputmethod");
    }

    /** Da Front.noteGear: la R è appena iniziata (true) o finita (false). */
    static void gearChanged(boolean reverse) {
        if (!reverse) {
            // 1.4.4 (dalla SWI132 0.6.4): un ricontrollo rimasto in coda non vale per la R dopo
            MAIN.post(() -> {
                MAIN.removeCallbacks(RECHECK);
                if (recheckQueued) {   // hasCallbacks è solo da Android 10
                    recheckQueued = false;
                    Diag.put("retro.ricontrollo", "R finita: ricontrollo in coda annullato (non vale per la R dopo)");
                }
            });
            return;
        }
        MAIN.post(() -> recheckRounds = 0);
        shownLogged = false;
        windowsLogged = false;
        // 1.4.3 (punto 2a): MG4 Camera Mod e MG4 Vista mostrano la telecamera come FINESTRA sopra le altre: non risultano
        // «davanti». Si guardano le finestre di sistema (sola lettura, permesso DUMP già presente) a 2 e 4 s dalla R.
        Handler hh = h;
        if (hh != null) {
            hh.removeCallbacks(WINDOW_SCAN);
            hh.postDelayed(WINDOW_SCAN, WINDOW_SCAN_MS);
        }
        // la telecamera delle frecce si chiude subito all'avviso della R (non si apre in R)
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                com.mg4.launcher.ui.IndicatorCam.releaseActive("retromarcia (avviso della leva)");
            } catch (Throwable ignored) {
            }
        });
    }

    /** Dal servizio di accessibilità: app davanti cambiata (chi risponde alla R, regola «mai sopra una telecamera»). */
    public static void onForeground(String pkg) {
        Context c = app;
        if (c == null || pkg == null) return;
        boolean cam = Cameras.isCamera(c, pkg), ours = c.getPackageName().equals(pkg), sys = isSystem(pkg);
        String resp;
        long ms;
        boolean rev;
        synchronized (Front.LOGIC) {
            Front.LOGIC.top(pkg, cam, ours, sys, Front.uptime());
            resp = Front.LOGIC.responder;
            ms = Front.LOGIC.responderMs;
            rev = Front.LOGIC.reverse();
        }
        if (rev && cam && !resp.isEmpty() && !resp.equals(lastResponderLogged)) {
            lastResponderLogged = resp;
            Diag.put("retro.chiRisponde", "alla R risponde " + resp + " (dopo " + ms + " ms) · " + receivers(c));
        }
        if (!rev) lastResponderLogged = "";
    }

    /** 1.4.3: in R le finestre si guardano ogni secondo (la lettura dura fino a 1,5 s), finché una telecamera risponde. */
    static final long WINDOW_SCAN_MS = 1000;
    /** Per le prove: finestre visibili finte (null = dumpsys vero). */
    static volatile java.util.function.Supplier<java.util.Set<String>> testWindows;
    private static volatile boolean windowsLogged;

    /** 1.4.3 (punto 2a): in R, telecamere comparse come finestra sopra le altre. */
    private static final Runnable WINDOW_SCAN = new Runnable() {
        @Override
        public void run() {
            Context c = app;
            if (c == null || !Front.reverse()) return;
            int gen;
            long since;
            synchronized (Front.LOGIC) {
                if (!Front.LOGIC.seenInReverse.isEmpty()) return;   // una telecamera ha già risposto: basta letture
                gen = Front.LOGIC.reverses;
                since = Front.uptime() - Front.LOGIC.reverseAt;
            }
            java.util.Set<String> pk;
            java.util.function.Supplier<java.util.Set<String>> t = testWindows;
            if (t != null) pk = t.get();
            else {
                String out = SysWindows.dumpWindows(1500);
                pk = out == null ? null : SysWindows.visiblePackages(out);
            }
            if (pk != null) {
                boolean found = false;
                for (String p : pk) {
                    if (!Cameras.isCamera(c, p)) continue;
                    found = true;
                    String resp;
                    long ms;
                    synchronized (Front.LOGIC) {
                        // vale anche se la R è finita durante la lettura, purché sia la stessa R
                        Front.LOGIC.cameraWindow(p, Front.uptime(), gen, true);
                        resp = Front.LOGIC.responder;
                        ms = Front.LOGIC.responderMs;
                    }
                    if (!resp.isEmpty() && !resp.equals(lastResponderLogged)) {
                        lastResponderLogged = resp;
                        Diag.put("retro.chiRisponde", "alla R risponde " + resp + " (dopo " + ms + " ms, finestra sopra le altre) · " + receivers(c));
                    }
                }
                // per capire dai log chi mostra la telecamera quando non è riconosciuta (solo nomi di pacchetto), una
                // riga per R dopo 4 s
                if (!found && !windowsLogged && since >= 4000) {
                    windowsLogged = true;
                    Diag.put("retro.finestre", "in R da " + since + " ms nessuna telecamera tra le finestre visibili: " + pk);
                }
            }
            Handler hh = h;
            if (hh != null && Front.reverse()) hh.postDelayed(this, WINDOW_SCAN_MS);
        }
    };

    /**
     * 1.4.3 (revisione): fine della R. La sicurezza della telecamera conta la R sullo stesso thread delle letture delle
     * finestre, quindi DOPO una lettura in corso (che può vedere la telecamera di quella R anche a R appena finita).
     */
    static void reverseEnded(RetroLogic.Ended snap) {
        Handler hh = h;
        if (hh == null) {
            CameraGuard.reverseEnded(snap);
            return;
        }
        hh.post(() -> CameraGuard.reverseEnded(snap));
    }

    /** 1.4.3 (punto 3b): in R è già comparsa una telecamera (come app davanti o come finestra). */
    public static boolean cameraSeenInReverse() {
        synchronized (Front.LOGIC) {
            return Front.LOGIC.reverse() && !Front.LOGIC.seenInReverse.isEmpty();
        }
    }

    /** 1.4.4 (revisione): MainActivity.onResume con la leva NON in R: pulisce la telecamera chiusa dall'auto. */
    public static void launcherResumedOutsideReverse() {
        boolean cleaned;
        synchronized (Front.LOGIC) {
            if (Front.LOGIC.reverse() || !Front.LOGIC.lastTopCamera) return;
        }
        boolean inStack = cameraInStack();
        synchronized (Front.LOGIC) {
            cleaned = Front.LOGIC.launcherResumedOutsideReverse(inStack);
        }
        if (cleaned) Diag.put("retro.statoPulito", "launcher davanti dopo la R: telecamera chiusa dall'auto, stato «telecamera davanti» pulito");
    }

    /**
     * 1.4.3 (punto 3): MainActivity.onResume con la leva in R. Restituisce true se il launcher deve togliersi subito da
     * davanti; false se l'auto ha appena chiuso la telecamera (la marcia letta è solo in ritardo): in quel caso si
     * ricontrolla dopo 2 s e, se la leva è ancora in R, il launcher si toglie allora.
     */
    public static boolean shouldLeaveFront() {
        boolean inStack = cameraInStack();
        boolean leave;
        synchronized (Front.LOGIC) {
            leave = Front.LOGIC.launcherResumedInReverse(Front.uptime(), inStack);
        }
        if (!leave) {
            // ricontrollo sul thread principale (quello di «mg4-retro» può essere occupato dalle letture delle finestre)
            MAIN.removeCallbacks(RECHECK);
            recheckRounds = 0;
            recheckQueued = true;
            MAIN.postDelayed(RECHECK, RetroLogic.CLOSED_GRACE_MS);
        }
        return leave;
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Per le prove: telecamera nella pila finta (null = vera). */
    static volatile java.util.function.BooleanSupplier testCameraInStack;

    /** 2.0.2 (aggiunta H): telecamera davvero visibile per il tasto Home (attività telecamera nella pila; nel dubbio sì). */
    public static boolean cameraVisible() {
        return cameraInStack();
    }

    /** 1.4.3 (revisione): c'è un'attività telecamera nella pila delle app (display 0)? Nel dubbio true. */
    static boolean cameraInStack() {
        java.util.function.BooleanSupplier t = testCameraInStack;
        if (t != null) return t.getAsBoolean();
        Context c = app;
        if (c == null) return true;
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            @SuppressWarnings("deprecation")   // con REAL_GET_TASKS (firma platform) vede tutte le attività
            java.util.List<android.app.ActivityManager.RunningTaskInfo> l = am.getRunningTasks(8);
            if (l == null) return true;
            for (android.app.ActivityManager.RunningTaskInfo ti : l) {
                android.content.ComponentName top = ti.topActivity;
                if (top != null && Cameras.isCamera(c, top.getPackageName())) return true;
            }
            return false;
        } catch (Throwable e) {
            return true;
        }
    }

    /** 1.4.3 (punto 3): finita la tolleranza, se la leva è ancora in R e il launcher è davanti, si toglie. */
    /** 1.4.4 (dalla SWI132 0.6.4): giri del ricontrollo in questa R. Solo sul thread principale. */
    static int recheckRounds;
    /** Un ricontrollo è in coda (solo sul thread principale). */
    static boolean recheckQueued;

    private static final Runnable RECHECK = new Runnable() {
        @Override
        public void run() {
            recheck(this);
        }
    };

    private static void recheck(Runnable self) {
        recheckQueued = false;
        // solo se il launcher è ancora davanti: altrimenti non c'è niente da togliere né da contare
        if (!Front.reverse() || !com.mg4.launcher.MainActivity.launcherInFront()) return;
        boolean leave;
        long left;
        boolean inStack = cameraInStack();
        synchronized (Front.LOGIC) {
            long now = Front.uptime();
            leave = Front.LOGIC.launcherResumedInReverse(now, inStack);
            long at = Math.max(Front.LOGIC.cameraGoneAt, Front.LOGIC.closedNoticeAt);
            left = at < 0 ? 0 : at + RetroLogic.CLOSED_GRACE_MS - now;
        }
        int act = RetroLogic.recheckAction(leave, left, recheckRounds);
        if (act == RetroLogic.RECHECK_STOP) return;
        if (act == RetroLogic.RECHECK_AGAIN) {
            // la tolleranza è ripartita (nuovo «chiuse»): si ricontrolla allo scadere, al massimo 3 volte per R
            recheckRounds++;
            Diag.put("retro.ricontrollo", "tolleranza ripartita: nuovo ricontrollo fra " + (left + 50) + " ms (giro " + recheckRounds + "/"
                    + RetroLogic.RECHECK_MAX + ")");
            MAIN.removeCallbacks(self);
            recheckQueued = true;
            MAIN.postDelayed(self, left + 50);
            return;
        }
        if (!leave) Diag.put("retro.ricontrollo", "tolleranza ripartita " + RetroLogic.RECHECK_MAX + " volte con la leva in R · tolto da davanti");
        boolean back = com.mg4.launcher.MainActivity.moveBackIfFront();
        Context c = app;
        if (c != null && back) launcherResumedInReverse(c, true, false);
    }

    /**
     * MainActivity.onResume con la leva in R: il launcher si è già tolto da davanti (moveTaskToBack), oppure no perché
     * l'auto aveva appena chiuso la telecamera (grace). Si registra e basta: il launcher non apre nessuna telecamera.
     */
    public static void launcherResumedInReverse(Context ctx, boolean movedBack) {
        launcherResumedInReverse(ctx, movedBack, false);
    }

    public static void launcherResumedInReverse(Context ctx, boolean movedBack, boolean grace) {
        Context c = ctx.getApplicationContext();
        String resp;
        synchronized (Front.LOGIC) {
            resp = Front.LOGIC.responder;
        }
        if (grace) {
            // 1.4.3 (punto 3): l'auto ha chiuso la telecamera, la marcia letta dice ancora R: non è un errore
            Diag.putSettled("retro.launcherInR", "launcher davanti con la marcia ancora in R ma telecamera appena chiusa dall'auto · non tolto, ricontrollo fra "
                    + RetroLogic.CLOSED_GRACE_MS + " ms");
            return;
        }
        // il launcher è comparso sopra una telecamera che aveva già risposto: si tiene per controllo.retroAvvio
        if (!resp.isEmpty()) Front.noteOverCamera(c, resp);
        if (!shownLogged) {
            shownLogged = true;
            Diag.put("retro.launcherInR", "launcher davanti con la leva in R · " + (movedBack ? "tolto subito da davanti" : "non tolto (Android non l'ha permesso)")
                    + " · il launcher non apre telecamere · " + (resp.isEmpty() ? "nessuna telecamera ancora comparsa" : "telecamera " + resp));
        }
    }

    /**
     * 2.0.0: prima marcia letta = R con il launcher già davanti. All'accensione con la R inserita è Android ad aprire il
     * launcher, di solito prima che la marcia sia letta (onResume non sa ancora della R): vale come onResume in R, ci si
     * toglie da davanti. Non apre nessuna telecamera. Thread principale.
     */
    static void firstGearIsReverse() {
        Context c = app;
        if (c == null || !Front.reverse() || !com.mg4.launcher.MainActivity.launcherInFront()) return;
        Diag.put("retro.primaMarcia", "accensione con la R: launcher già davanti prima che la marcia fosse letta");
        if (shouldLeaveFront()) launcherResumedInReverse(c, com.mg4.launcher.MainActivity.moveBackIfFront(), false);
        else launcherResumedInReverse(c, false, true);
    }

    /** MainActivity.onPause: il launcher non è più davanti. */
    public static void launcherHidden() {
        synchronized (Front.LOGIC) {
            Front.LOGIC.launcherHidden(Front.uptime());
        }
    }

    /** Leva in R adesso (per MainActivity, IndicatorCam). */
    public static boolean reverseNow() {
        return Front.reverse();
    }

    /** Stato dei ricevitori dell'originale e app 360 esterne installate. */
    static String receivers(Context c) {
        String state;
        try {
            state = OrigCamera.read(c).text();
        } catch (Throwable e) {
            state = "non letta";
        }
        StringBuilder subs = new StringBuilder();
        for (String[] k : Cam360.KNOWN) if (Cam360.installed(c, k[0])) subs.append(subs.length() == 0 ? "" : ", ").append(k[0]);
        if (state.startsWith("SPENTA") && Cam360.installed(c, MOD))
            return "telecamera originale spenta da MG4 Camera Mod (" + MOD + ") · app 360 installate: " + subs;
        return "telecamera originale " + state + " · app 360 installate: " + (subs.length() == 0 ? "nessuna" : subs);
    }

    static final String MOD = "com.mg4mod.view360";

    /**
     * controllo.retromarcia: ✓ con «il launcher non apre telecamere» e chi ha risposto alla R; ✗ solo se il launcher è
     * rimasto davanti in R per più di 1 s.
     */
    public static Object[] check(Context c) {
        if (h == null) return new Object[]{false, "non attiva: servizio di accessibilità non ancora partito"};
        RetroLogic L = Front.LOGIC;
        synchronized (L) {
            String over = "launcher davanti in R: " + L.overTimes + " volte, al massimo " + L.overMaxMs + " ms";
            boolean ok = L.overMaxMs <= 1000;
            String resp = L.reverses == 0 ? "nessuna retromarcia vista da questo avvio"
                    : "retromarce " + L.reverses + " · ultima: " + (L.responder.isEmpty() ? "nessuna telecamera vista" : "ha risposto " + L.responder + " dopo " + L.responderMs + " ms");
            return new Object[]{ok, "il launcher non apre telecamere · " + resp + " · " + over + " · " + receivers(c)};
        }
    }

    /** Per le prove. */
    static synchronized void resetForTest(Context c, Handler hh) {
        app = c;
        h = hh;
        lastResponderLogged = "";
        shownLogged = false;
        testWindows = null;
        testCameraInStack = null;
        recheckRounds = 0;
        recheckQueued = false;
        windowsLogged = false;
        synchronized (Front.LOGIC) {
            Front.LOGIC.reset();
        }
    }
}
