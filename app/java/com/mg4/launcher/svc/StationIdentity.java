// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.Locale;

/**
 * 2.0.1 (punto 7b): quando due letture della stazione in onda sono LA STESSA stazione, per controllo.homeRadio.
 * Senza Android: provata da tests/test_diagnostica.py.
 * <ul>
 *   <li>FM/AM: conta la frequenza. Stessa frequenza con un nome RDS nuovo (fm_8760fm → fm_easyrock) = nessun cambio.</li>
 *   <li>DAB: conta il servizio. L'identificativo può arrivare dopo (prima la chiave dal nome, poi dab_&lt;sid&gt;) o con il
 *       prefisso del paese davanti (sid a 24/32 bit): si confrontano i 16 bit bassi del servizio; senza sid, il nome.</li>
 *   <li>bande diverse = cambio.</li>
 * </ul>
 * Formato di una lettura: «banda|kHz|chiave|nome» (vedi {@link #of}).
 */
public final class StationIdentity {
    public static final int BAND_DAB = 4;   // come MediaClient.BAND_DAB

    private StationIdentity() {}

    public static String of(int band, int khz, String key, String name) {
        return band + "|" + khz + "|" + clean(key) + "|" + clean(name);
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('|', '/').trim();
    }

    /** true se a e b sono la stessa stazione (anche con nome o identificativo aggiornato). */
    public static boolean same(String a, String b) {
        if (a == null || b == null) return false;
        if (a.equals(b)) return true;
        String[] x = a.split("\\|", -1), y = b.split("\\|", -1);
        if (x.length < 4 || y.length < 4) return false;
        if (!x[0].equals(y[0])) return false;
        int band = num(x[0]);
        if (band != BAND_DAB) {
            int kx = num(x[1]), ky = num(y[1]);
            if (kx > 0 && ky > 0) return kx == ky;
            return norm(x[3]).equals(norm(y[3])) && !norm(x[3]).isEmpty();
        }
        long sx = sid(x[2]), sy = sid(y[2]);
        if (sx > 0 && sy > 0) return (sx & 0xFFFF) == (sy & 0xFFFF);
        String nx = norm(x[3]), ny = norm(y[3]);
        return !nx.isEmpty() && nx.equals(ny);
    }

    /** Testo leggibile di una lettura, per il log. */
    public static String text(String a) {
        if (a == null) return "?";
        String[] x = a.split("\\|", -1);
        if (x.length < 4) return a;
        return x[2].isEmpty() ? x[3] : x[2];
    }

    static long sid(String key) {
        if (key == null || !key.startsWith("dab_")) return 0;
        try {
            return Long.parseLong(key.substring(4), 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
