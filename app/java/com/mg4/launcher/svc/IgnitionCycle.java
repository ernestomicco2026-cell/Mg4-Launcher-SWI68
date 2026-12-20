// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 1.4.4 (dalla SWI132 0.6.4, rivisto): «una volta per accensione» contato sulla vera accensione dell'auto, senza Android.
 * <p>
 * La sicurezza della telecamera ripara la telecamera originale al massimo una volta per accensione. Prima la conta
 * ripartiva a ogni avvio del launcher: un crash o un aggiornamento a metà viaggio la azzeravano. Ora la chiave
 * dell'accensione è fatta di due parti:
 * <ul>
 * <li>l'avvio di Android (minuto in cui è partito l'infotainment): un riavvio dell'infotainment è sempre una
 * accensione nuova;</li>
 * <li>il numero di accensioni dell'auto viste in questo avvio: cresce quando l'auto resta spenta per almeno
 * {@link #OFF_MS} (accensione sotto 2 e READY spento) e poi si riaccende.</li>
 * </ul>
 * Le riparazioni fatte si salvano con la chiave: un launcher che riparte nella stessa accensione le ritrova.
 */
public final class IgnitionCycle {
    /** Spenta per almeno 10 s: sotto, è un'incertezza della lettura e non conta. */
    public static final long OFF_MS = 10_000;

    /** Accensioni dell'auto viste da questo avvio di Android. */
    int cycle;
    private long offSince = -1;
    private boolean wasOff;

    /** Auto accesa? 1 = sì, 0 = spenta, -1 = non si sa (lettura mancante). Come Studio: accensione ≥ 2 o READY. */
    public static int on(int ignition, int ready) {
        if (ready == 1 || ignition >= 2) return 1;
        if (ignition == 0 || ignition == 1) return 0;
        return -1;
    }

    /**
     * Lettura del ciclo veicolo. Restituisce true se è appena iniziata un'accensione nuova (spenta per almeno 10 s e poi
     * riaccesa). Una lettura mancante non cambia niente.
     */
    public boolean update(int ignition, int ready, long now) {
        int o = on(ignition, ready);
        if (o < 0) return false;
        if (o == 0) {
            if (offSince < 0) offSince = now;
            if (now - offSince >= OFF_MS) wasOff = true;
            return false;
        }
        offSince = -1;
        if (!wasOff) return false;
        wasOff = false;
        cycle++;
        return true;
    }

    public int cycle() {
        return cycle;
    }

    /** Chiave salvata: «avvio/accensione». */
    public static String key(long bootMinute, int cycle) {
        return bootMinute + "/" + cycle;
    }

    /** La chiave salvata è della stessa accensione? (minuto di avvio con tolleranza di 1, stesso numero di accensione) */
    public static boolean sameIgnition(String saved, long bootMinute, int cycle) {
        if (saved == null) return false;
        int i = saved.indexOf('/');
        if (i <= 0) return false;
        try {
            long b = Long.parseLong(saved.substring(0, i));
            int c = Integer.parseInt(saved.substring(i + 1));
            return Math.abs(b - bootMinute) <= 1 && c == cycle;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
