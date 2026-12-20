// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * Stato del blocco centralizzato della vettura, senza dipendenze Android (provabile a parte).
 * <p>
 * Proprietà {@code VEHICLE_LOCK} 0x11403800, area globale 0x01000000: la SystemUI originale
 * considera 0 = porte sbloccate e 1..4 = bloccate (stessa lettura usata da MG4Dash). I valori
 * fuori scala vengono ignorati. La prima lettura valida è solo il riferimento: un jingle parte
 * soltanto quando lo stato cambia davvero, così non si sente nulla all'avvio o al collegamento.
 */
public final class DoorLockLogic {
    public static final int PROP_VEHICLE_LOCK = 289421312;   // 0x11403800
    public static final int AREA_VEHICLE_LOCK = 0x01000000;

    public static final int UNKNOWN = -1, UNLOCKED = 0, LOCKED = 1;

    public enum Event {
        NONE, LOCKED, UNLOCKED
    }

    private int state = UNKNOWN;

    /** Restituisce la transizione da suonare; una lettura iniziale o ripetuta dà NONE. */
    public synchronized Event update(int raw) {
        int now = raw == 0 ? UNLOCKED : raw >= 1 && raw <= 4 ? LOCKED : UNKNOWN;
        if (now == UNKNOWN) return Event.NONE;
        int before = state;
        state = now;
        if (before == UNKNOWN || before == now) return Event.NONE;
        return now == LOCKED ? Event.LOCKED : Event.UNLOCKED;
    }

    /** Il servizio dell'auto non risponde: la prossima lettura valida torna a essere un riferimento. */
    public synchronized void reset() {
        state = UNKNOWN;
    }

    public synchronized int state() {
        return state;
    }

    public static boolean valid(int raw) {
        return raw >= 0 && raw <= 4;
    }

    /** Lettura diagnostica: true bloccate, false sbloccate, null se il valore non è riconosciuto. */
    public static Boolean locked(int raw) {
        if (raw == 0) return Boolean.FALSE;
        if (raw >= 1 && raw <= 4) return Boolean.TRUE;
        return null;
    }
}
