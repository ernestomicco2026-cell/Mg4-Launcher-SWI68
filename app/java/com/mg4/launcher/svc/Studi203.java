// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 2.0.3 (aggiunta finale, punti 4 e 5): SOLO STUDIO, solo letture. Nessun comando all'auto, nessun avviso, nessun bip.
 * 2.0.5: studio.dati4g è passato in {@link StudioDati}.
 * <ul>
 *   <li>studio.fineViaggio: tergicristalli anteriori (YF FRT_WIPER 0x2170423b, proprietà «mista»), leva delle luci
 *       (già letta dal launcher), cintura del conducente (SENSOR_SEAT_BELT_DRVR_STATE 0x21401550), porte
 *       (DLOCK_DOOR_OPEN_STS 0x2640c623), marcia. Per ognuno: valore letto e quante volte è cambiato da questo avvio.</li>
 * </ul>
 * Righe scritte solo quando cambiano. Nessun dato personale: solo numeri.
 */
public final class Studi203 {
    static final int FRT_WIPER = 561005115, BELT_DRVR = 557847888, DOOR_OPEN = 641779235;
    private static final long EVERY = 5000;

    private static Handler h;
    private static String lastTrip;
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
        h = new Handler(Looper.getMainLooper());
        h.postDelayed(TICK, 3000);
    }

    static void readOnce() {
        try {
            trip();
        } catch (Throwable e) {
            Diag.put("studio.fineViaggio", "errore " + e.getClass().getSimpleName());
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
