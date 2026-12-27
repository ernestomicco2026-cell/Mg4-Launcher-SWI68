// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.2 (aggiunta G): lettura della chiave comune «mg4_officina_fino» (ora di fine in ms UTC, come testo, scritta da
 * MG4 Store). Senza Android: provata da tests/test_202.py.
 */
public final class OfficinaRule {
    private OfficinaRule() {}

    /** Fine dell'officina comune, 0 se non c'è: vuota, 0, non un numero o già passata. */
    public static long until(String raw, long now) {
        long v = parse(raw);
        return v > now ? v : 0;
    }

    /** true se la chiave ha un'ora valida già passata (fine per scadenza, non annullata). */
    public static boolean expired(String raw, long now) {
        long v = parse(raw);
        return v > 0 && v <= now;
    }

    private static long parse(String raw) {
        if (raw == null) return 0;
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
