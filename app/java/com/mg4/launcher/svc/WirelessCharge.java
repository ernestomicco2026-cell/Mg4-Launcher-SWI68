// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/**
 * 1.3.8 (punto 4A): icona della ricarica wireless del telefono nella barra del launcher. 1.3.9 (punto 3): senza
 * interruttore, compare da sola quando il piatto carica (2) o avvisa (3-7), anche nella tendina dall'alto.
 * <p>
 * Solo lettura: IVehicleChargingService.getWirelessChargeStat (62), riletta a ogni avviso 3113 (VehicleEvents; ripiego
 * ogni 10 s). Valori (costanti della SystemUI SWI68): 0 riservato/spento, 1 in attesa, 2 in carica, 3 sovratensione,
 * 4 sottotensione, 5 oggetto estraneo, 6 sovratemperatura, 7 altro guasto, 8 bloccata dal sistema chiave (PEPS).
 * <p>
 * Presenza del caricatore: nel firmware SWI68 non c'è una lettura sicura della configurazione (la SystemUI la decide con
 * una funzione del modello che non si legge da fuori), quindi la voce nelle impostazioni compare dopo il primo valore
 * diverso da 0 letto in questa accensione. Log ricarica.wireless, controllo verifica.ricaricaWireless.
 */
public final class WirelessCharge {
    public static final int HIDDEN = 0, CHARGING = 1, WARNING = 2;

    /** Per la barra della home (sul thread principale). */
    public interface Listener {
        void onWireless(int value);
    }

    private static volatile int value = Integer.MIN_VALUE;
    private static volatile boolean present;
    private static volatile boolean fodToastDone;
    private static volatile Listener ui;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private WirelessCharge() {}

    public static void start(Context c) {
        VehicleEvents.add(new VehicleEvents.Listener() {
            @Override
            public void onWireless(int v, long at) {
                update(v);
            }
        });
        int v = VehicleEvents.wireless();
        if (v != Integer.MIN_VALUE) update(v);
    }

    static synchronized void update(int v) {
        int before = value;
        if (v == before) return;
        value = v;
        boolean wasPresent = present;
        if (v != 0 && v != Integer.MIN_VALUE) present = true;
        Diag.put("ricarica.wireless", "valore " + Studio.wirelessText(v) + " (prima " + (before == Integer.MIN_VALUE ? "nessuna lettura" : Studio.wirelessText(before))
                + ") · caricatore " + (present ? (wasPresent ? "presente" : "presente (primo valore diverso da 0)") : "non ancora visto")
                + " · icona " + (state(v) == CHARGING ? "in carica" : state(v) == WARNING ? "avviso" : "nascosta")
                + " · " + VehicleEvents.mode("ricarica"));
        Listener l = ui;
        if (l != null) MAIN.post(() -> l.onWireless(v));
    }

    public static void setListener(Listener l) {
        ui = l;
        if (l != null && value != Integer.MIN_VALUE) {
            int v = value;
            MAIN.post(() -> l.onWireless(v));
        }
    }

    /** Opzione cambiata: la barra si ridisegna con l'ultimo valore. */
    public static void refreshUi() {
        Listener l = ui;
        int v = value;
        if (l != null && v != Integer.MIN_VALUE) MAIN.post(() -> l.onWireless(v));
    }

    public static int value() {
        return value;
    }

    /** Caricatore visto in questa accensione (primo valore diverso da 0). */
    public static boolean present() {
        return present;
    }

    /** Cosa mostra l'icona per un valore. */
    public static int state(int v) {
        if (v == 2) return CHARGING;
        if (v >= 3 && v <= 7) return WARNING;
        return HIDDEN;   // 0, 1, 8 e valori sconosciuti
    }

    /** Il messaggio «oggetto estraneo» si mostra una volta sola per accensione. */
    public static synchronized boolean takeFodToast() {
        if (fodToastDone) return false;
        fodToastDone = true;
        return true;
    }

    /** verifica.ricaricaWireless: [ok, testo]. 1.3.9: piatto presente sì/no, icona mostrata sì/no (niente interruttore). */
    public static Object[] check(Context c) {
        if (value == Integer.MIN_VALUE) return new Object[]{false, "non disponibile: lettura della ricarica wireless non riuscita finora ("
                + VehicleEvents.mode("ricarica") + ")"};
        boolean shown = state(value) != HIDDEN;
        return new Object[]{true, "piatto presente " + (present ? "sì" : "no (nessun valore diverso da 0 in questa accensione)")
                + " · icona mostrata " + (shown ? "sì" : "no") + " · valore " + Studio.wirelessText(value) + " · " + VehicleEvents.mode("ricarica")};
    }

    /** Per le prove. */
    static synchronized void resetForTest() {
        value = Integer.MIN_VALUE;
        present = false;
        fodToastDone = false;
        ui = null;
    }
}
