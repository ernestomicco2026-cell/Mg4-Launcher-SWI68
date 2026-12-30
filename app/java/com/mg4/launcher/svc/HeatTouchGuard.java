// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.3 (punto 8, log del 25/12): tocchi vicini su volante e sedili riscaldati. Un tocco su uno di questi tasti che
 * arriva entro 400 ms da un tocco su un ALTRO di questi tasti si ignora (il dito scivolato dal sedile del passeggero al
 * volante lo spegneva). I tocchi ripetuti sullo stesso tasto passano tutti. Senza Android: provata da tests/test_203.py.
 */
public final class HeatTouchGuard {
    public static final long WINDOW_MS = 400;
    private String lastKey;
    private long lastAt = Long.MIN_VALUE / 2;

    /** true = il tocco vale; false = ignorato (tocco su un altro tasto troppo vicino al precedente). */
    public synchronized boolean accept(String key, long now) {
        if (lastKey != null && !lastKey.equals(key) && now - lastAt < WINDOW_MS) return false;
        lastKey = key;
        lastAt = now;
        return true;
    }

    public synchronized String last() {
        return lastKey;
    }
}
