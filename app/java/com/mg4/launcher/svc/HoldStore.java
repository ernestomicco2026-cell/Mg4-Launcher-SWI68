// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.HashMap;
import java.util.Map;

/**
 * 2.0.2 (allineamento dei 4 launcher, punto 1): letture «tenute» dopo un tocco (il pulsante mostra subito il nuovo stato
 * finché l'auto non lo conferma). La chiave è SERVIZIO + codice, mai il solo codice: SET_GET_SIGNS e AC_GET_DRV_SEAT_HEAT
 * sono tutti e due 77, SET_GET_AUTO_BEAM e AC_GET_POWER tutti e due 53, e prima si mescolavano (toccando «Riconoscimento
 * cartelli» il sedile del guidatore poteva prendere il valore sbagliato). Senza Android: provata da tests/test_202.py.
 */
public final class HoldStore {
    private final Map<String, long[]> map = new HashMap<>();   // servizio#codice -> {valore, scadenza}
    private final long holdMs;

    public HoldStore(long holdMs) {
        this.holdMs = holdMs;
    }

    public static String key(String service, int code) {
        return (service == null ? "?" : service) + "#" + code;
    }

    public synchronized void hold(String service, int code, int value, long now) {
        map.put(key(service, code), new long[]{value, now + holdMs});
    }

    /** Valore da mostrare: quello tenuto finché non scade o l'auto non lo conferma, altrimenti quello letto. */
    public synchronized int held(String service, int code, int read, long now) {
        String k = key(service, code);
        long[] h = map.get(k);
        if (h == null) return read;
        if (now < h[1] && read != h[0]) return (int) h[0];
        map.remove(k);
        return read;
    }

    /** Ultimo valore previsto ancora valido, oppure fallback. */
    public synchronized int predicted(String service, int code, int fallback, long now) {
        long[] h = map.get(key(service, code));
        return h != null && now < h[1] ? (int) h[0] : fallback;
    }

    public synchronized void remove(String service, int code) {
        map.remove(key(service, code));
    }
}
