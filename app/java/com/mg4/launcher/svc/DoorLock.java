// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Blocco centralizzato dell'auto: proprietà {@code 0x11403800} area {@code 0x01000000} letta dal
 * CarPropertyManager (la stessa della SystemUI originale). L'ascolto è event-driven; se il
 * CarService non permette la sottoscrizione si rilegge nel ciclo veicolo già esistente (2 s).
 * Con gli eventi attivi una rilettura di sicurezza ogni 5 s recupera un eventuale evento perso.
 * La logica delle transizioni sta in {@link DoorLockLogic}. Nessun servizio; con gli eventi
 * attivi resta solo la rilettura di sicurezza ogni 5 s.
 */
public final class DoorLock {
    private static final Object LOCK = new Object();
    private static final DoorLockLogic LOGIC = new DoorLockLogic();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private static CarProps bound;
    private static boolean wasReady, poll, boundLogged;
    private static long nextRead;

    public interface Listener {
        void onDoorLock(boolean locked);
    }

    private DoorLock() {}

    /** 1.4.5 (dalla SWI133 0.6.4): 0 = non ancora saputo, 1 = la proprietà 0x11403800 c'è, -1 = l'auto non la espone. */
    private static volatile int availability;
    private static boolean availabilityLogged;

    /** 1.4.5 (dalla SWI133 0.6.4): con -1 la voce «Blocco e sblocco» resta nascosta nelle impostazioni (sola lettura, nessun comando). */
    public static int availability() {
        return availability;
    }

    public static void add(Listener l) {
        if (l != null && !LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void remove(Listener l) {
        LISTENERS.remove(l);
    }

    public static int state() {
        synchronized (LOCK) {
            return LOGIC.state();
        }
    }

    /** Dal ciclo del VehicleClient: avvia l'ascolto una volta e, se serve, aggiorna a ogni giro. */
    public static void vehicle(CarProps props, boolean ready) {
        if (!ready || props == null) {
            synchronized (LOCK) {
                if (wasReady) {
                    wasReady = false;
                    poll = false;
                    bound = null;
                    boundLogged = false;
                    nextRead = 0;
                    LOGIC.reset();
                }
            }
            return;
        }
        boolean first;
        synchronized (LOCK) {
            if (bound != props) {
                bound = props;
                wasReady = false;
                poll = false;
                boundLogged = false;
                nextRead = 0;
                LOGIC.reset();
            }
            first = !wasReady;
            if (first) wasReady = true;
        }
        if (first) {
            boolean live = props.listenVehicleLock(DoorLock::onValue);
            boolean has = props.has(CarProps.VEHICLE_LOCK);
            synchronized (LOCK) {
                poll = !live && has;
            }
            if (!boundLogged) {
                boundLogged = true;
                noteAvailability(has, props.listKnown(), live);
                if (!has) Diag.put("auto.blocco", "proprietà 0x11403800 non esposta da questa auto: nessun jingle");
                else Diag.put("auto.blocco", live ? "ascolto eventi 0x11403800 attivo"
                        : "eventi non disponibili: lettura nel ciclo veicolo (2 s)");
            }
            onValue(props.getIntAreaQuiet(CarProps.VEHICLE_LOCK, CarProps.AREA_VEHICLE_LOCK));
            nextRead = SystemClock.elapsedRealtime() + 5_000;
        }
        if (!first && availability == 0) {
            // 1.4.5 (dalla SWI133 0.6.4, revisione): elenco delle proprietà non ancora letto al collegamento: si riprova a ogni giro
            boolean has = props.has(CarProps.VEHICLE_LOCK);
            if (has) {
                synchronized (LOCK) {
                    poll = true;
                }
            }
            noteAvailability(has, props.listKnown(), false);
        }
        boolean fallback;
        long now = SystemClock.elapsedRealtime();
        synchronized (LOCK) {
            fallback = poll;
        }
        if (fallback) {
            if (!first) onValue(props.getIntAreaQuiet(CarProps.VEHICLE_LOCK, CarProps.AREA_VEHICLE_LOCK));
        } else if (now >= nextRead) {
            nextRead = now + 5_000;
            onValue(props.getIntAreaQuiet(CarProps.VEHICLE_LOCK, CarProps.AREA_VEHICLE_LOCK));
        }
    }

    /** 1.4.5 (dalla SWI133 0.6.4): «non disponibile» solo se l'elenco delle proprietà è stato letto davvero; altrimenti si riprova. */
    private static void noteAvailability(boolean has, boolean listKnown, boolean live) {
        int a = has ? 1 : listKnown ? -1 : 0;
        if (a == availability && availabilityLogged) return;   // una riga per cambio, niente ripetizioni ogni 2 s
        availabilityLogged = true;
        availability = a;
        Diag.put("porte.stato", a > 0 ? "disponibile · 0x11403800 area 0x01000000 · " + (live ? "eventi" : "lettura nel ciclo veicolo (2 s)")
                : a < 0 ? "non disponibile · 0x11403800 non esposta: blocco e sblocco nascosto"
                : "elenco delle proprietà non ancora letto: si riprova");
    }

    static void onValue(int raw) {
        DoorLockLogic.Event ev;
        synchronized (LOCK) {
            ev = LOGIC.update(raw);
        }
        if (ev == DoorLockLogic.Event.NONE) return;
        final boolean locked = ev == DoorLockLogic.Event.LOCKED;
        Diag.put("auto.blocco", (locked ? "bloccate" : "sbloccate") + " · valore " + raw + " · 0x11403800");
        MAIN.post(() -> {
            for (Listener l : LISTENERS) l.onDoorLock(locked);
        });
    }
}
