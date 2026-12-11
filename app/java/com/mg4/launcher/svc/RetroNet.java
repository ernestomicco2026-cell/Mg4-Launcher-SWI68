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
        if (!reverse) return;
        shownLogged = false;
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

    /**
     * MainActivity.onResume con la leva in R: il launcher si è già tolto da davanti (moveTaskToBack). Si registra e basta:
     * il launcher non apre nessuna telecamera.
     */
    public static void launcherResumedInReverse(Context ctx, boolean movedBack) {
        Context c = ctx.getApplicationContext();
        String resp;
        synchronized (Front.LOGIC) {
            Front.LOGIC.launcherShownInReverse(Front.uptime());
            resp = Front.LOGIC.responder;
        }
        // il launcher è comparso sopra una telecamera che aveva già risposto: si tiene per controllo.retroAvvio
        if (!resp.isEmpty()) Front.noteOverCamera(c, resp);
        if (!shownLogged) {
            shownLogged = true;
            Diag.put("retro.launcherInR", "launcher davanti con la leva in R · " + (movedBack ? "tolto subito da davanti" : "non tolto (Android non l'ha permesso)")
                    + " · il launcher non apre telecamere · " + (resp.isEmpty() ? "nessuna telecamera ancora comparsa" : "telecamera " + resp));
        }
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
        synchronized (Front.LOGIC) {
            Front.LOGIC.reset();
        }
    }
}
