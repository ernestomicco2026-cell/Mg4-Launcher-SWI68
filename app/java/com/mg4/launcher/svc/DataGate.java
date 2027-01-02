// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.5 (studio dati 4G): elenco chiuso delle sole letture permesse. Ogni chiamata dello studio passa da qui; qualunque
 * altro codice viene rifiutato e verifica.studioDati diventa ✗. Senza Android: provata da tests/test_205b.py.
 */
public final class DataGate {
    /** Impostazioni di sistema SAIC: stato dei dati (legge lo stato APN2 della T-Box). Codice ricontrollato su SWI68 R69. */
    public static final String DATA_DESC = "com.saicmotor.sdk.systemsettings.IDataUsageService";
    public static final int DATA_GET = 4;
    /** Servizio dell'auto: codici ricontrollati nell'APK vehicleService_overseas_eh32 della SWI68 R69. */
    public static final String VEHICLE_DESC = "com.saicvehicleservice.IVehicleAidlInterface";
    public static final int VEHICLE_ACTIVATED = 3, VEHICLE_EXPAND = 27, EXPAND_TRAFFIC = 2;

    private static volatile int refused;

    private DataGate() {}

    /** arg = primo argomento (stato di expand), 0 se la lettura non ne ha. */
    public static boolean allowed(String descriptor, int code, int arg) {
        boolean ok = DATA_DESC.equals(descriptor) && code == DATA_GET && arg == 0
                || VEHICLE_DESC.equals(descriptor) && (code == VEHICLE_ACTIVATED && arg == 0 || code == VEHICLE_EXPAND && arg == EXPAND_TRAFFIC);
        if (!ok) refused++;
        return ok;
    }

    public static int refused() {
        return refused;
    }
}
