// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.1 (punto 7a): conteggio di controllo.retroAvvio per versione. Senza Android: provato da tests/test_diagnostica.py.
 * <p>
 * Ogni evento salvato è una riga «ora|telecamera|versione» (le righe vecchie, senza versione, sono di prima della
 * 2.0.1). Contano per il ✗ solo gli eventi della versione in uso nell'ultima settimana; quelli delle versioni
 * precedenti si scrivono a parte come «prima di &lt;versione&gt;», senza ✗.
 */
public final class RetroAvvioCount {
    public static final long WEEK_MS = 7L * 24 * 3600 * 1000;

    /** Risultato: ok (nessun evento della versione in uso), quanti della versione in uso, quanti di prima, testo. */
    public static final class Result {
        public final boolean ok;
        public final int current, before;
        public final String text;

        Result(boolean ok, int current, int before, String text) {
            this.ok = ok;
            this.current = current;
            this.before = before;
            this.text = text;
        }
    }

    private RetroAvvioCount() {}

    /** Riga da salvare per un evento. */
    public static String line(long at, String cam, String version) {
        return at + "|" + clean(cam) + "|" + clean(version);
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('|', '/').replace('\n', ' ');
    }

    /**
     * @param stored  righe salvate (separate da \n)
     * @param now     ora attuale (ms)
     * @param version versione in uso (es. 2.0.1)
     * @param fmt     da ora (ms) a testo breve «gg/MM hh:mm»
     */
    public static Result count(String stored, long now, String version, java.util.function.LongFunction<String> fmt) {
        StringBuilder cur = new StringBuilder(), old = new StringBuilder();
        int nc = 0, no = 0;
        if (stored != null) for (String l : stored.split("\n")) {
            String[] p = l.split("\\|", -1);
            if (p.length < 2) continue;
            long at;
            try {
                at = Long.parseLong(p[0]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (now - at > WEEK_MS) continue;
            // righe nuove (3 campi): contano se la versione è quella in uso; righe vecchie (2 campi): sempre «prima»
            boolean nuova = p.length >= 3;
            String v = nuova ? p[2] : "";
            String item = fmt.apply(at) + " " + p[1];
            if (nuova && v.equals(version == null ? "" : version)) {
                nc++;
                cur.append(cur.length() == 0 ? "" : ", ").append(item);
            } else {
                no++;
                old.append(old.length() == 0 ? "" : ", ").append(item).append(v.isEmpty() ? "" : " (" + v + ")");
            }
        }
        String beforeTxt = no == 0 ? "" : " · prima di " + version + ": " + no + " (" + old + ")";
        if (nc == 0)
            return new Result(true, 0, no, "con la " + version + " il launcher non è mai venuto davanti sopra una telecamera nell'ultima settimana" + beforeTxt);
        return new Result(false, nc, no, nc + " volte sopra una telecamera in retromarcia con la " + version + " nell'ultima settimana: " + cur + beforeTxt);
    }
}
