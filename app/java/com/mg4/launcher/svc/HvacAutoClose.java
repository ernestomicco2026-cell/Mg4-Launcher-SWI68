// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

/**
 * 1.3.8 (punto 4C, decisione di Ernesto dell'08/12): «Richiudi la tendina del clima quando scende da sola», sperimentale,
 * SPENTA di serie. Solo famiglia A (SWI68: pannello «hvac page» della SystemUI).
 * <p>
 * Quando il clima si accende (avviso 4001 = 1 del servizio clima, oppure la lettura di ripiego) e l'opzione è accesa:
 * si guarda ogni 100 ms, per al massimo 2 s, se la finestra «hvac page» è davvero visibile (dumpsys mirato, solo
 * lettura); SOLO DOPO si manda una volta il comando di chiusura del firmware (closeHvac / stopHVAC, codice 2, con
 * l'interfaccia letta dal servizio). Se dopo 500 ms è ancora visibile, un secondo e ultimo tentativo. Mai prima che sia
 * comparsa.
 * <p>
 * Non si chiude se l'apertura è voluta: tasto clima della barra o del volante, riquadro clima del launcher, MG4 Clima
 * davanti (negli ultimi 3 s). Mai in retromarcia, con una telecamera/360 davanti, durante una chiamata. Il comando
 * chiude anche la tendina dall'alto della SystemUI (va bene); la tendina del launcher non si tocca.
 * Log tendina.clima, controllo verifica.tendinaClima.
 */
public final class HvacAutoClose {
    static final String IPAGE = "com.saicmotor.sdk.external.IPageService", ISTART = "com.android.systemui.IStartActivityService";
    static final long STEP_MS = 100, WAIT_MS = 2000, RETRY_MS = 500, USER_MS = 3000;
    static final String CLIMA_PKG = "com.mg4.clima";

    private static volatile Context app;
    private static volatile Handler h;
    private static volatile long userAt;
    private static volatile String userWhy = "";
    private static volatile int lastPower = -1;
    private static volatile boolean running;
    private static volatile String last = "";
    private static volatile int closedCount, attempts;

    /** Per le prove: comando di chiusura finto (null = vero) e app davanti finta. */
    static volatile java.util.function.BooleanSupplier testClose;
    static volatile java.util.function.Supplier<String> testTop;
    /** Per le prove: interfaccia finta del pannello (null = quella vera letta dal servizio). */
    static volatile String testIface;

    private HvacAutoClose() {}

    public static synchronized void start(Context c) {
        if (h != null) return;
        app = c.getApplicationContext();
        HandlerThread t = new HandlerThread("mg4-tendina-clima");
        t.start();
        h = new Handler(t.getLooper());
        VehicleEvents.add(new VehicleEvents.Listener() {
            @Override
            public void onHvacPower(int power, long at) {
                power(power, at);
            }
        });
    }

    /** Ripiego dal VehicleClient (lettura ogni 2 s, launcher visibile): stesso percorso, un solo avvio per accensione. */
    public static void polled(int power) {
        power(power, System.currentTimeMillis());
    }

    /** Apertura voluta dall'utente (tasto della barra o del volante, riquadro clima del launcher). */
    public static void userOpened(String why) {
        userAt = SystemClock.uptimeMillis();
        userWhy = why;
    }

    /** Interfaccia del pannello: IPageService / IStartActivityService, "" se non letta o sconosciuta. */
    static String iface() {
        String d = testIface != null ? testIface : SysHvacPanel.descriptor();
        return IPAGE.equals(d) || ISTART.equals(d) ? d : "";
    }

    /** L'opzione si mostra solo con il servizio e un'interfaccia riconosciuta. null = disponibile, altrimenti il motivo. */
    public static String unavailable(Context c) {
        if (testIface != null) return iface().isEmpty() ? "interfaccia non riconosciuta (" + testIface + ")" : null;
        if (!SysHvacPanel.supported(c)) return "servizio StartActivityService assente (non famiglia A)";
        String d = SysHvacPanel.descriptor();
        if (d == null) return "interfaccia non ancora letta";
        if (iface().isEmpty()) return "interfaccia non riconosciuta (" + d + ")";
        return null;
    }

    static synchronized void power(int power, long at) {
        int before = lastPower;
        lastPower = power;
        Context c = app;
        Handler hh = h;
        if (c == null || hh == null || before != 0 || power != 1) return;
        if (!new com.mg4.launcher.ui.Prefs(c).hvacAutoClose()) return;
        String no = skipWhy(c);
        if (no != null) {
            log("clima acceso alle " + Studio.ms(at) + " · non chiusa: " + no);
            return;
        }
        if (running) return;
        running = true;
        attempts = 0;
        final long t0 = SystemClock.uptimeMillis();
        hh.post(new Runnable() {
            @Override
            public void run() {
                String why = skipWhy(c);
                if (why != null) {
                    running = false;
                    log("clima acceso alle " + Studio.ms(at) + " · non chiusa: " + why);
                    return;
                }
                SysWindows.Win w;
                try {
                    w = SysWindows.find(SysWindows.HVAC);
                } catch (Throwable e) {
                    w = null;   // lettura lenta o fallita: si riprova al giro dopo, entro i 2 s
                }
                long waited = SystemClock.uptimeMillis() - t0;
                if (w != null && w.visible) {
                    closeNow(c, at, waited, 1);
                    return;
                }
                if (waited >= WAIT_MS) {
                    running = false;
                    log("clima acceso alle " + Studio.ms(at) + " · tendina non comparsa entro 2 s: niente da chiudere");
                    return;
                }
                h.postDelayed(this, STEP_MS);
            }
        });
    }

    /** Motivo per non chiudere adesso, null = si può. */
    static String skipWhy(Context c) {
        String unav = unavailable(c);
        if (unav != null) return unav;
        if (SafetyPause.reverse()) return "retromarcia";
        if (EdgeGestures.inCall(c)) return "chiamata in corso";
        java.util.function.Supplier<String> tt = testTop;
        String top = tt != null ? tt.get() : StartGuard.topPackage(c);
        if (OrigCamera.isAnyCamera(c, top) || BottomSwipe.isKnown360(top)) return "telecamera/360 davanti (" + top + ")";
        if (CLIMA_PKG.equals(top)) return "MG4 Clima davanti (apertura voluta)";
        long u = SystemClock.uptimeMillis() - userAt;
        if (userAt > 0 && u >= 0 && u < USER_MS) return "apertura voluta: " + userWhy + " " + u + " ms prima";
        return null;
    }

    private static void closeNow(Context c, long at, long appearedMs, int n) {
        attempts = n;
        java.util.function.BooleanSupplier tc = testClose;
        boolean sent = tc != null ? tc.getAsBoolean() : SysHvacPanel.close(c);
        if (!sent) {
            running = false;
            log("clima acceso alle " + Studio.ms(at) + " · tendina comparsa dopo " + appearedMs + " ms · comando di chiusura non partito"
                    + " (servizio non collegato): resta aperta");
            return;
        }
        h.postDelayed(() -> {
            SysWindows.Win w;
            try {
                w = SysWindows.find(SysWindows.HVAC);
            } catch (Throwable e) {
                w = null;
            }
            boolean still = w != null && w.visible;
            if (still && n == 1 && skipWhy(c) == null) {
                closeNow(c, at, appearedMs, 2);   // secondo e ultimo tentativo
                return;
            }
            running = false;
            if (!still) closedCount++;
            log("clima acceso alle " + Studio.ms(at) + " · tendina comparsa dopo " + appearedMs + " ms · chiusa " + (still ? "NO" : "sì")
                    + " · tentativi " + n + " · interfaccia " + iface().substring(iface().lastIndexOf('.') + 1));
        }, RETRY_MS);
    }

    private static void log(String s) {
        last = s;
        Diag.put("tendina.clima", s);
    }

    /** verifica.tendinaClima: [ok, testo]. */
    public static Object[] check(Context c) {
        String unav = unavailable(c);
        boolean on = new com.mg4.launcher.ui.Prefs(c).hvacAutoClose();
        if (unav != null) return new Object[]{false, "non disponibile: " + unav + " (opzione nascosta)"};
        if (!on) return new Object[]{true, "opzione spenta (di serie) · interfaccia " + iface()};
        return new Object[]{true, "accesa · interfaccia " + iface() + " · clima: " + VehicleEvents.mode("clima")
                + " · chiusure riuscite " + closedCount + (last.isEmpty() ? "" : " · ultima: " + last)};
    }

    /** Per le prove. */
    static synchronized void resetForTest(Context c, Handler hh) {
        app = c;
        h = hh;
        userAt = 0;
        userWhy = "";
        lastPower = -1;
        running = false;
        last = "";
        closedCount = attempts = 0;
    }
}
