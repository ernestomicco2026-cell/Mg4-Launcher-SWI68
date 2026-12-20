// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.mg4.launcher.MainActivity;

/**
 * 1.3.7 (punto 8C): Android Auto / CarPlay nel riquadro mappe al collegamento del telefono.
 * <p>
 * Quando il telefono si collega, AllGo apre la proiezione a tutto schermo sopra la home. Con l'opzione «nel riquadro
 * mappe» (spenta di serie) e il riquadro del launcher scelto, il launcher torna davanti UNA volta per collegamento e il
 * riquadro (HomeView.updateAaWindow) sposta la proiezione sul suo schermo virtuale. Se il riquadro non parte entro
 * {@link #TILE_TIMEOUT_MS} o lo rifiuta, la proiezione si riapre a tutto schermo come prima.
 * <p>
 * Non succede mai: se l'utente ha aperto AA/CarPlay lui (icona nella barra, ingrandisci, ritorno dopo la retromarcia),
 * in retromarcia, in chiamata, o oltre {@link #WINDOW_MS} dal collegamento. Log aa.avvio.
 */
public final class AaConnect {
    static final long WINDOW_MS = 20_000, USER_MS = 8_000, TILE_TIMEOUT_MS = 6_000;
    static final String AA_PKG = "com.allgo.app.androidauto", CP_PKG = "com.allgo.carplay.service";

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static volatile int lastType;
    private static volatile long connectedAt, projFrontAt, userOpenAt, pendingAt;
    private static volatile boolean handled, pending;
    private static volatile Context app;
    /** Per le prove: chi riporta davanti il launcher e chi riapre la proiezione (null = quelli veri). */
    static volatile Runnable testBringHome;
    static volatile Runnable testOpenFull;
    /**
     * 1.3.9 (punto 1.6): la home rifà il conto del riquadro (HomeView.updateAaWindow) e restituisce null se lo vuole,
     * altrimenti il motivo per cui non lo apre. Nei log dell'08/12 il riquadro a volte non veniva mai creato: la home
     * aveva fatto il conto una volta sola, prima che il tipo di telefono o il pannello mappe fossero pronti.
     */
    public static volatile java.util.concurrent.Callable<String> homeRetry;
    /** Per le prove: Android Auto / CarPlay già nel riquadro (null = NavWindow.projectionRunning()). */
    static volatile java.util.function.BooleanSupplier testRunning;
    static final long RETRY_MS = 500;
    private static volatile long tileStartAt;
    private static volatile String lastBlock;

    private AaConnect() {}

    /** Dal MediaClient a ogni lettura del dispositivo collegato (0 nessuno, 1 CarPlay, 2 Android Auto). */
    public static void onDevice(Context c, int type) {
        if (c != null) app = c.getApplicationContext();
        int before = lastType;
        lastType = type;
        if (before != type) Studio.projection(type == 0 ? "telefono scollegato" : (type == 1 ? "CarPlay" : "Android Auto") + " collegato");
        if (type == 0) {
            if (before != 0) {
                connectedAt = 0;
                handled = false;
                pending = false;
            }
            return;
        }
        if (before == 0) {
            connectedAt = SystemClock.uptimeMillis();
            handled = false;
            maybe();
        }
    }

    /** Dal servizio di accessibilità: app davanti sullo schermo centrale. */
    public static void onForeground(Context c, String pkg) {
        if (!AA_PKG.equals(pkg) && !CP_PKG.equals(pkg)) return;
        if (c != null) app = c.getApplicationContext();
        projFrontAt = SystemClock.uptimeMillis();
        maybe();
    }

    /** L'utente (o il ritorno dopo la retromarcia) apre AA/CarPlay a tutto schermo: niente riquadro automatico. */
    public static void userOpened() {
        userOpenAt = SystemClock.uptimeMillis();
        pending = false;
    }

    static synchronized void maybe() {
        long now = SystemClock.uptimeMillis();
        if (handled || connectedAt == 0 || projFrontAt == 0) return;
        if (now - connectedAt > WINDOW_MS || Math.abs(projFrontAt - connectedAt) > WINDOW_MS) return;
        if (userOpenAt > 0 && now - userOpenAt < USER_MS) return;
        handled = true;
        Context c = app;
        if (c == null) return;
        com.mg4.launcher.ui.Prefs p = new com.mg4.launcher.ui.Prefs(c);
        String type = lastType == 1 ? "CarPlay" : "Android Auto";
        if (!p.aaWindow()) {
            Diag.put("aa.avvio", type + " al collegamento: tutto schermo (riquadro mappe del launcher non scelto)");
            return;
        }
        if (!p.aaConnectTile()) {
            Diag.put("aa.avvio", type + " al collegamento: tutto schermo (scelta di serie)");
            return;
        }
        if (SafetyPause.reverse()) {
            Diag.put("aa.avvio", type + " al collegamento: tutto schermo (retromarcia)");
            return;
        }
        if (inCall(c)) {
            Diag.put("aa.avvio", type + " al collegamento: tutto schermo (chiamata)");
            return;
        }
        // 1.4.0 (punto 1): mai sopra una telecamera (anche nei 3 s dopo la R)
        String camNo = Front.blockReason(c, false);
        if (camNo != null) {
            Diag.put("aa.avvio", type + " al collegamento: tutto schermo, launcher non riportato davanti (" + camNo + ")");
            Diag.put("front.bloccato", "AA/CarPlay al collegamento · fermato: " + camNo);
            return;
        }
        // 1.3.9 (punto 1.6): la home può aver già messo la proiezione nel riquadro prima di questo controllo (log
        // dell'08/12: «partita» prima di «in partenza» e poi, dopo 6 s, riaperta a tutto schermo per sbaglio)
        if (running()) {
            Diag.put("aa.avvio", type + " al collegamento: nel riquadro mappe · già partita");
            return;
        }
        pending = true;
        pendingAt = now;
        lastBlock = null;
        Diag.put("aa.avvio", type + " al collegamento: nel riquadro mappe · launcher riportato davanti, riquadro in partenza");
        H.post(() -> {
            try {
                Runnable t = testBringHome;
                if (t != null) t.run();
                else c.startActivity(new Intent(c, MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            } catch (Throwable e) {
                pending = false;
                Diag.put("aa.avvio", type + " al collegamento: launcher non riportato davanti (" + e.getClass().getSimpleName()
                        + "): resta a tutto schermo");
            }
        });
        H.removeCallbacks(TIMEOUT);
        H.postDelayed(TIMEOUT, TILE_TIMEOUT_MS);
        H.removeCallbacks(RETRY);
        H.postDelayed(RETRY, RETRY_MS);
    }

    static boolean running() {
        java.util.function.BooleanSupplier t = testRunning;
        try {
            return t != null ? t.getAsBoolean() : com.mg4.launcher.ui.NavWindow.projectionRunning();
        } catch (Throwable e) {
            return false;
        }
    }

    /** 1.3.9: finché si aspetta, ogni 0,5 s la home rifà il conto (al massimo 11 volte, poi decide TIMEOUT). */
    private static final Runnable RETRY = new Runnable() {
        @Override
        public void run() {
            if (!pending) return;
            if (running()) {
                tileStarted();
                return;
            }
            java.util.concurrent.Callable<String> r = homeRetry;
            if (r != null) {
                try {
                    String why = r.call();
                    if (why != null) lastBlock = why;
                } catch (Throwable e) {
                    lastBlock = "conto della home non riuscito (" + e.getClass().getSimpleName() + ")";
                }
            }
            if (SystemClock.uptimeMillis() - pendingAt < TILE_TIMEOUT_MS - RETRY_MS) H.postDelayed(this, RETRY_MS);
        }
    };

    private static final Runnable TIMEOUT = () -> {
        if (!pending) return;
        // 1.3.9: partita davvero (anche se il primo fotogramma è arrivato prima dell'attesa): niente tutto schermo
        if (running()) {
            tileStarted();
            return;
        }
        if (tileStartAt > 0 && tileStartAt >= pendingAt - 2_000) {
            pending = false;
            Diag.put("aa.avvio", (lastType == 1 ? "CarPlay" : "Android Auto") + " al collegamento: il riquadro era partito ed è stato chiuso"
                    + " dopo (pannello mappe nascosto, retromarcia, ecc.): resta come l'ha lasciato l'utente");
            return;
        }
        String b = lastBlock;
        fallback("il riquadro non è partito entro " + TILE_TIMEOUT_MS / 1000 + " s" + (b == null ? "" : " (motivo: " + b + ")"));
    };

    /** Dal riquadro: la proiezione è partita (primo fotogramma). */
    public static void tileStarted() {
        tileStartAt = SystemClock.uptimeMillis();
        if (!pending) return;
        pending = false;
        H.removeCallbacks(TIMEOUT);
        H.removeCallbacks(RETRY);
        Diag.put("aa.avvio", (lastType == 1 ? "CarPlay" : "Android Auto") + " al collegamento: nel riquadro mappe · partita dopo "
                + (SystemClock.uptimeMillis() - pendingAt) + " ms");
    }

    /** Dal riquadro: Android o AllGo l'hanno rifiutata. */
    public static void tileFailed(String why) {
        if (!pending) return;
        fallback("riquadro rifiutato (" + why + ")");
    }

    private static void fallback(String why) {
        pending = false;
        H.removeCallbacks(TIMEOUT);
        H.removeCallbacks(RETRY);
        Context c = app;
        String type = lastType == 1 ? "CarPlay" : "Android Auto";
        if (c == null || lastType == 0) {
            Diag.put("aa.avvio", type + " al collegamento: " + why + " · telefono non più collegato: niente da riaprire");
            return;
        }
        if (SafetyPause.reverse() || inCall(c)) {
            Diag.put("aa.avvio", type + " al collegamento: " + why + " · retromarcia o chiamata: non si riapre adesso");
            return;
        }
        if (!Front.canTakeFront(c, "AA/CarPlay a tutto schermo dopo il riquadro non partito", false)) {
            Diag.put("aa.avvio", type + " al collegamento: " + why + " · telecamera: non si riapre adesso");
            return;
        }
        Diag.put("aa.avvio", type + " al collegamento: " + why + " · riaperta a tutto schermo come prima");
        H.post(() -> {
            try {
                Runnable t = testOpenFull;
                if (t != null) {
                    t.run();
                    return;
                }
                com.mg4.launcher.ui.NavWindow.releaseActive("al collegamento: riquadro non partito");
                c.startActivity(new Intent(Intent.ACTION_MAIN).setComponent(MediaClient.projectionComponent(lastType == 1
                        ? MediaClient.DEV_CARPLAY : MediaClient.DEV_AAUTO)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable e) {
                Diag.error("aa.avvio", "riapertura a tutto schermo: " + e.getClass().getSimpleName());
            }
        });
    }

    static boolean inCall(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            int mo = am == null ? 0 : am.getMode();
            return mo == android.media.AudioManager.MODE_IN_CALL || mo == android.media.AudioManager.MODE_IN_COMMUNICATION
                    || mo == android.media.AudioManager.MODE_RINGTONE;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Per le prove. */
    static void resetForTest() {
        lastType = 0;
        connectedAt = projFrontAt = userOpenAt = pendingAt = tileStartAt = 0;
        handled = pending = false;
        testBringHome = testOpenFull = null;
        testRunning = null;
        homeRetry = null;
        lastBlock = null;
        H.removeCallbacks(TIMEOUT);
        H.removeCallbacks(RETRY);
    }

    static boolean pendingForTest() {
        return pending;
    }
}
