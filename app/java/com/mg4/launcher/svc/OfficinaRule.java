// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * Chiave comune «mg4_officina_fino» (ora di fine in ms UTC, come testo), scritta da qualsiasi app MG4 o dallo Store
 * (2.0.2 aggiunta G; 2.0.3 Regola officina comune). Senza Android: provata da tests/test_202.py.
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

    /** 2.0.3: fine per 1, 3 o 7 giorni (altri valori = 3, come nelle altre app MG4). */
    public static long end(long now, int days) {
        int d = days == 1 || days == 3 || days == 7 ? days : 3;
        return now + d * 24L * 3600_000L;
    }

    /**
     * 2.0.3: passaggio dalla vecchia officina propria del launcher. Valore da scrivere nella chiave comune, oppure 0 se
     * non va scritto niente (vecchia scaduta, o non più lontana di quella già scritta).
     */
    public static long migrate(long old, String commonRaw, long now) {
        if (old <= now) return 0;
        long common = parse(commonRaw);
        return old > common ? old : 0;
    }

    /** 2.0.3: mentre l'officina è attiva al più una riga di log al giorno (giorno «yyyy-MM-dd»). */
    public static boolean dayLine(String lastDay, String today) {
        return today != null && !today.equals(lastDay);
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
