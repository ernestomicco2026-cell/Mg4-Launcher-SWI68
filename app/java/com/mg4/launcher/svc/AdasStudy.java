// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * 2.0.1 (punto 4b, issue #76): SOLO STUDIO di abbaglianti automatici e riconoscimento dei cartelli stradali. Regola di
 * Ernesto per le funzioni nuove che toccano l'auto: prima si legge, poi si comanda. Qui nessun comando, nessun tasto.
 * <p>
 * Fonti: le letture senza argomenti del servizio IVehicleSettingService (hub "vehiclesetting"), codici presi dal firmware
 * R69 nella tabella {@link GetterTable} (1.0.7): 53 getAutoMainBeamControl (abbaglianti automatici), 79 getSpeedAsstMode
 * (assistenza alla velocità, di cui fa parte il riconoscimento dei cartelli) e 77 getSpeedAsstSlifWarning (avviso del
 * limite letto dai cartelli, SLIF). Il significato dei valori e il permesso in marcia non sono ancora verificati nel
 * firmware: si scrive solo il numero letto. Lettura all'avvio e poi ogni 15 s; riga nel log solo quando cambia.
 */
public final class AdasStudy {
    static final String DESC = "com.saicmotor.sdk.vehiclesettings.IVehicleSettingService";
    static final int AUTO_BEAM = 53, SPEED_ASST_MODE = 79, SLIF_WARNING = 77;
    private static final long EVERY = 15000;
    static final String IN_MARCIA = "permesso in marcia: non indicato (firmware non ancora letto per questo)";

    private static Handler h;
    private static String lastBeam, lastSigns;
    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            new Thread(AdasStudy::readOnce, "mg4-studio-adas").start();
            if (h != null) h.postDelayed(this, EVERY);
        }
    };

    private AdasStudy() {}

    /** Avvia le letture (una volta per processo). */
    public static synchronized void start() {
        if (h != null) return;
        h = new Handler(Looper.getMainLooper());
        h.postDelayed(TICK, 5000);   // il servizio dell'auto si collega nei primi secondi
    }

    static void readOnce() {
        VehicleClient v = SelfCheck.vehicle();
        IBinder b = v == null ? null : v.subService("vehiclesetting");
        String beam, signs;
        if (b == null) {
            beam = signs = "servizio vehiclesetting non collegato";
        } else {
            beam = "fonte IVehicleSettingService " + AUTO_BEAM + " getAutoMainBeamControl · valore " + read(b, AUTO_BEAM) + " · " + IN_MARCIA;
            signs = "fonte IVehicleSettingService " + SPEED_ASST_MODE + " getSpeedAsstMode · valore " + read(b, SPEED_ASST_MODE)
                    + " · " + SLIF_WARNING + " getSpeedAsstSlifWarning · valore " + read(b, SLIF_WARNING) + " · " + IN_MARCIA;
        }
        synchronized (AdasStudy.class) {
            if (!beam.equals(lastBeam)) {
                lastBeam = beam;
                Diag.put("studio.abbaglianti", beam);
            }
            if (!signs.equals(lastSigns)) {
                lastSigns = signs;
                Diag.put("studio.cartelli", signs);
            }
        }
    }

    private static String read(IBinder b, int code) {
        try {
            return String.valueOf(Rpc.callInt(b, DESC, code));
        } catch (Throwable e) {
            return "errore " + e.getClass().getSimpleName();
        }
    }
}
