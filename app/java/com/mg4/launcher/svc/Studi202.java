// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * 2.0.2 (punti 8 e 9): SOLO STUDIO. Nessun comando all'auto, nessuna finestra sul quadro, l'SOS non si tocca.
 * Righe scritte solo quando cambiano:
 * <ul>
 *   <li>studio.quadro: schermi presenti (lo schermo 1 «HDMI» 800×480 è quello del quadro strumenti), se il firmware
 *       permette attività sugli schermi secondari, versione dell'app SAIC che oggi disegna sul quadro
 *       (com.saicmotor.hmi.clusterprojection, avviata da SystemUI sullo schermo 1);</li>
 *   <li>studio.tastiStella: funzione scelta per i due ★ (IVehicleSettingService 41 e 43) e quante volte il launcher ha
 *       visto passare un ★ grezzo (codici 17/286) nel broadcast com.saic.keyevent.hardkey.report, se gli arriva;</li>
 *   <li>studio.salvavita: app SOS/eCall presenti (com.saicmotor.hmi.btcall con ECallActivity, com.saicmotor.rescuecall)
 *       e loro versione. Solo lettura del gestore dei pacchetti.</li>
 * </ul>
 * Nessun dato personale: solo numeri, nomi degli schermi e nomi dei pacchetti.
 */
public final class Studi202 {
    static final String DESC = "com.saicmotor.sdk.vehiclesettings.IVehicleSettingService";
    static final String CLUSTER_APP = "com.saicmotor.hmi.clusterprojection";
    static final String[] SOS_APPS = {"com.saicmotor.hmi.btcall", "com.saicmotor.rescuecall"};
    static final String RAW_KEYS = "com.saic.keyevent.hardkey.report";
    private static final long EVERY = 20000;

    private static Handler h;
    private static Context app;
    private static String lastQuadro, lastStella, lastSos;
    private static int starLeft, starRight;
    private static boolean rawHeard;

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            new Thread(Studi202::readOnce, "mg4-studi-202").start();
            if (h != null) h.postDelayed(this, EVERY);
        }
    };

    private Studi202() {}

    public static synchronized void start(Context c) {
        if (h != null) return;
        app = c.getApplicationContext();
        h = new Handler(Looper.getMainLooper());
        try {
            // solo ascolto: se SystemUI non lo manda anche alle app, il contatore resta 0 (ed è un risultato)
            app.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent i) {
                    rawHeard = true;
                    int code = i.getIntExtra("android.intent.extra.hardkey.keycode", -1);
                    boolean down = i.getBooleanExtra("android.intent.extra.hardkey.down", false);
                    if (down) return;   // si conta il rilascio, una volta per pressione
                    String side = StarKeyRule.side(code);
                    if (side == null) return;
                    synchronized (Studi202.class) {
                        if (code == StarKeyRule.RAW_LEFT) starLeft++; else starRight++;
                    }
                    new Thread(Studi202::readOnce, "mg4-studi-202").start();
                }
            }, new IntentFilter(RAW_KEYS));
        } catch (Throwable ignored) {
            // nessun ascolto: lo dice la riga studio.tastiStella
        }
        h.postDelayed(TICK, 6000);   // il servizio dell'auto si collega nei primi secondi
    }

    static void readOnce() {
        Context c = app;
        if (c == null) return;
        String quadro = quadro(c), stella = stella(), sos = sos(c);
        synchronized (Studi202.class) {
            if (!quadro.equals(lastQuadro)) {
                lastQuadro = quadro;
                Diag.put("studio.quadro", quadro);
            }
            if (!stella.equals(lastStella)) {
                lastStella = stella;
                Diag.put("studio.tastiStella", stella);
            }
            if (!sos.equals(lastSos)) {
                lastSos = sos;
                Diag.put("studio.salvavita", sos);
            }
        }
    }

    private static String quadro(Context c) {
        StringBuilder b = new StringBuilder();
        try {
            DisplayManager dm = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
            b.append("schermi: ").append(dm == null ? "non leggibili" : ProjectionStudy.describe(dm));
        } catch (Throwable e) {
            b.append("schermi non leggibili (").append(e.getClass().getSimpleName()).append(')');
        }
        boolean feat = c.getPackageManager().hasSystemFeature("android.software.activities_on_secondary_displays");
        b.append(" · attività sugli schermi secondari: ").append(feat ? "permesse dal firmware" : "non dichiarate");
        b.append(" · app del quadro ").append(CLUSTER_APP).append(": ").append(version(c, CLUSTER_APP))
                .append(" (la avvia SystemUI sullo schermo 1) · il launcher non disegna sul quadro");
        return b.toString();
    }

    private static String stella() {
        VehicleClient v = SelfCheck.vehicle();
        IBinder s = v == null ? null : v.subService("vehiclesetting");
        int l = Integer.MIN_VALUE, r = Integer.MIN_VALUE;
        if (s != null) {
            l = read(s, StarKeyRule.GET_LEFT);
            r = read(s, StarKeyRule.GET_RIGHT);
        }
        int sl, sr;
        boolean heard;
        synchronized (Studi202.class) {
            sl = starLeft;
            sr = starRight;
            heard = rawHeard;
        }
        return "★ sinistro (codice 17, IVehicleSettingService " + StarKeyRule.GET_LEFT + "): " + StarKeyRule.meaning(l)
                + " · ★ destro (codice 286, " + StarKeyRule.GET_RIGHT + "): " + StarKeyRule.meaning(r)
                + " · " + RAW_KEYS + ": " + (heard ? "arriva anche al launcher, ★ visti " + sl + " sx / " + sr + " dx" : "mai arrivato al launcher")
                + " · solo letture, nessun comando";
    }

    private static String sos(Context c) {
        StringBuilder b = new StringBuilder();
        for (String p : SOS_APPS) {
            if (b.length() > 0) b.append(" · ");
            b.append(p).append(": ").append(version(c, p));
        }
        return b.append(" · l'SOS lo gestiscono queste app e la scatola telematica: il launcher non lo tocca").toString();
    }

    private static String version(Context c, String pkg) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(pkg, 0);
            return "presente, versione " + pi.versionName + " (" + pi.versionCode + ")";
        } catch (PackageManager.NameNotFoundException e) {
            return "assente";
        } catch (Throwable e) {
            return "non leggibile";
        }
    }

    private static int read(IBinder b, int code) {
        try {
            return Rpc.callInt(b, DESC, code);
        } catch (Throwable e) {
            return Integer.MIN_VALUE;
        }
    }
}
