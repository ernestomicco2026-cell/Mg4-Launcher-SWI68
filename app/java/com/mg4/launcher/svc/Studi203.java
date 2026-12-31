// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 2.0.3 (aggiunta finale, punti 4 e 5): SOLO STUDIO, solo letture. Nessun comando all'auto, nessun avviso, nessun bip.
 * <ul>
 *   <li>studio.dati4g: la tendina originale (SystemUI EH32, ExpandPageView.setMobileDataEnabled) accende e spegne i
 *       dati con com.yfve.tbox.Tbox.switchAPN2, che parla alla T-Box con la libreria nativa libtbox_jni caricata dentro
 *       SystemUI; lo stato lo legge con getAPN2Status. Nello stesso firmware c'è anche il servizio impostazioni SAIC
 *       IDataUsageService (com.saicmotor.service.systemsettings): setDataEnabled 3, getDataEnabled 4. Qui si legge
 *       solo getDataEnabled e si guarda se la libreria nativa c'è nel sistema;</li>
 *   <li>studio.fineViaggio: tergicristalli anteriori (YF FRT_WIPER 0x2170423b, proprietà «mista»), leva delle luci
 *       (già letta dal launcher), cintura del conducente (SENSOR_SEAT_BELT_DRVR_STATE 0x21401550), porte
 *       (DLOCK_DOOR_OPEN_STS 0x2640c623), marcia. Per ognuno: valore letto e quante volte è cambiato da questo avvio.</li>
 * </ul>
 * Righe scritte solo quando cambiano. Nessun dato personale: solo numeri.
 */
public final class Studi203 {
    static final String SYS_PKG = "com.saicmotor.service.systemsettings";
    static final String SYS_CLS = "com.saicmotor.service.systemsettings.SettingsService";
    static final String DATA_DESC = "com.saicmotor.sdk.systemsettings.IDataUsageService";
    static final String DATA_ACTION = "com.saicmotor.service.systemsettings.IDataUsageService";
    static final int DATA_GET = 4;
    static final int FRT_WIPER = 561005115, BELT_DRVR = 557847888, DOOR_OPEN = 641779235;
    static final String[] TBOX_LIBS = {"/system/lib/libtbox_jni.so", "/system/lib64/libtbox_jni.so", "/vendor/lib/libtbox_jni.so",
            "/vendor/lib64/libtbox_jni.so", "/system/priv-app/SystemUI/lib/arm/libtbox_jni.so", "/system/priv-app/SystemUI/lib/arm64/libtbox_jni.so"};
    private static final long EVERY = 5000;

    private static Handler h;
    private static Context app;
    private static ServiceLink dataLink;
    private static String lastData, lastTrip;
    private static final Map<String, String> first = new LinkedHashMap<>(), now = new LinkedHashMap<>();
    private static final Map<String, Integer> changes = new LinkedHashMap<>();

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            new Thread(Studi203::readOnce, "mg4-studi-203").start();
            if (h != null) h.postDelayed(this, EVERY);
        }
    };

    private Studi203() {}

    /** Dalla home (utente già sbloccato). */
    public static synchronized void start(Context c) {
        if (h != null) return;
        app = c.getApplicationContext();
        h = new Handler(Looper.getMainLooper());
        try {
            dataLink = new ServiceLink(app, "studio.dati4g", ServiceLink.byComponent(SYS_PKG, SYS_CLS, DATA_ACTION));
            dataLink.setAutoCreate(false);   // il servizio lo avvia il sistema: noi non lo facciamo partire
            dataLink.start();
        } catch (Throwable e) {
            Diag.put("studio.dati4g", "collegamento non aperto: " + e.getClass().getSimpleName());
        }
        h.postDelayed(TICK, 3000);
    }

    static void readOnce() {
        try {
            data4g();
        } catch (Throwable e) {
            Diag.put("studio.dati4g", "errore " + e.getClass().getSimpleName());
        }
        try {
            trip();
        } catch (Throwable e) {
            Diag.put("studio.fineViaggio", "errore " + e.getClass().getSimpleName());
        }
    }

    private static void data4g() {
        StringBuilder sb = new StringBuilder();
        IBinder b = dataLink == null ? null : dataLink.binder();
        sb.append("servizio IDataUsageService (").append(SYS_PKG).append("): ").append(b == null ? "non collegato" : "collegato");
        if (b != null) {
            try {
                int v = Rpc.call(b, DATA_DESC, DATA_GET, p -> {}, android.os.Parcel::readInt);
                sb.append(" · getDataEnabled (").append(DATA_GET).append(") = ").append(v)
                        .append(v == 1 ? " (dati accesi?)" : v == 0 ? " (dati spenti?)" : "");
            } catch (Throwable e) {
                sb.append(" · getDataEnabled (").append(DATA_GET).append("): errore ").append(e.getClass().getSimpleName());
            }
        }
        String lib = null;
        for (String f : TBOX_LIBS) if (new java.io.File(f).exists()) {
            lib = f;
            break;
        }
        sb.append(" · tendina originale: Tbox.switchAPN2 / getAPN2Status con libtbox_jni dentro SystemUI · libreria nel sistema: ")
                .append(lib == null ? "non trovata nei percorsi soliti" : lib);
        String line = sb.toString();
        if (!line.equals(lastData)) {
            lastData = line;
            Diag.put("studio.dati4g", line);
        }
    }

    private static void trip() {
        CarProps p = VehicleClient.carProps();
        VehicleClient v = SelfCheck.vehicle();
        Map<String, String> read = new LinkedHashMap<>();
        read.put("tergicristalli FRT_WIPER", p == null ? null : p.rawDesc(FRT_WIPER));
        read.put("cintura conducente SEAT_BELT_DRVR", p == null ? null : p.rawDesc(BELT_DRVR));
        read.put("porte DLOCK_DOOR_OPEN_STS", p == null ? null : p.rawDesc(DOOR_OPEN));
        VehicleClient.State st = v == null ? null : v.last();
        read.put("leva luci", st == null || st.lightSwitch < 0 ? null : String.valueOf(st.lightSwitch));
        read.put("marcia", st == null ? null : String.valueOf(st.gearRaw));
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : read.entrySet()) {
            String k = e.getKey(), val = e.getValue() == null ? "non leggibile" : e.getValue();
            if (!first.containsKey(k)) first.put(k, val);
            String old = now.put(k, val);
            if (old != null && !old.equals(val)) changes.merge(k, 1, Integer::sum);
            if (sb.length() > 0) sb.append(" · ");
            sb.append(k).append(" = ").append(val);
            Integer n = changes.get(k);
            if (n != null) sb.append(" (cambiato ").append(n).append(n == 1 ? " volta)" : " volte)");
        }
        String line = sb.toString();
        if (!line.equals(lastTrip)) {
            lastTrip = line;
            Diag.put("studio.fineViaggio", line);
        }
    }
}
