// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.Map;

/**
 * 2.0.2 (punto 1a): abbinamento tra nome trasmesso e logo, senza Android (provato da tests/test_202.py).
 * Solo regole sicure, nessuna corrispondenza «furba»:
 * <ol>
 *   <li>nome esatto normalizzato (anche con o senza «radio» davanti);</li>
 *   <li>alias del pacchetto (alias.txt, scritto a mano: è lì che si mettono le sigle RDS tagliate a 8 caratteri);</li>
 *   <li>inizio del nome: il nome trasmesso comincia con il nome del file, per le varianti di una stazione senza logo
 *       proprio («RTL 102.5 Traffic» → rtl1025). Solo nei paesi scelti. 2.0.2 (aggiunta J, issue SWI68 #81): il nome del
 *       file ha almeno 4 caratteri, finisce su un confine di parola del nome trasmesso e c'è UN solo candidato; con più
 *       candidati nessun logo per inizio parola.</li>
 * </ol>
 * Con la sola frequenza (nessun nome RDS) non c'è niente da abbinare: la stazione resta senza logo.
 */
public final class LogoMatch {
    public static final int MIN_PREFIX = 4;

    /**
     * 2.0.3 (punto 2, issue SWI68 #81): parole generiche che non fanno mai da logo per inizio parola («RADIO UNERHÖRT» e
     * «Radio TEDDY» prendevano il logo «radio»). Nomi normalizzati (minuscole, solo lettere e cifre).
     */
    public static final java.util.Set<String> GENERIC = new java.util.HashSet<>(java.util.Arrays.asList(
            "radio", "radios", "fm", "am", "dab", "dabplus", "das", "die", "der", "dem", "den", "the", "la", "il", "lo",
            "le", "el", "los", "las", "les", "de", "rete", "network", "hits", "hit", "music", "musica", "musik",
            "musique", "news", "info", "live", "web", "online", "stereo", "station"));

    /** 2.0.3 (punto 2): nome trasmesso pulito prima dell'abbinamento: spazi uniti, niente «#» davanti («#RTL 102.5»). */
    public static String cleanName(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        while (t.startsWith("#")) t = t.substring(1).trim();
        return t;
    }

    private LogoMatch() {}

    /** Regole 1 e 2 in un pacchetto. */
    public static <F> F exact(String norm, Map<String, F> files, Map<String, String> alias) {
        if (norm == null || norm.isEmpty()) return null;
        F f = files.get(norm);
        if (f == null && alias != null) {
            String a = alias.get(norm);
            if (a != null) f = files.get(a);
        }
        if (f == null && norm.startsWith("radio")) f = files.get(norm.substring(5));
        if (f == null) f = files.get("radio" + norm);
        return f;
    }

    /**
     * Regola 3 in un pacchetto: i nomi di file con cui comincia il nome trasmesso, finendo su un confine di parola.
     * name = nome trasmesso com'è (serve il confine di parola), norm = lo stesso normalizzato.
     */
    public static <F> java.util.List<String> prefixCandidates(String name, String norm, Map<String, F> files) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (norm == null || norm.isEmpty()) return out;
        for (String k : files.keySet()) {
            if (k.length() < MIN_PREFIX || k.length() >= norm.length() || !norm.startsWith(k)) continue;
            if (GENERIC.contains(k)) continue;   // 2.0.3: una parola generica non è mai un logo per inizio parola
            if (!boundaryAfter(name, k.length())) continue;
            out.add(k);
        }
        return out;
    }

    /** Regola 3 con un solo pacchetto (per le prove): il file solo se il candidato è uno. */
    public static <F> F prefix(String name, String norm, Map<String, F> files) {
        java.util.List<String> c = prefixCandidates(name, norm, files);
        return c.size() == 1 ? files.get(c.get(0)) : null;
    }

    /**
     * true se nel nome trasmesso, dopo i primi n caratteri «normalizzati» (lettere e cifre, senza accenti), la parola
     * finisce: segue uno spazio, un segno o la fine. «90s90s Hits» con n = 6: sì; «Radio101» con n = 7 («radio10»): no.
     */
    public static boolean boundaryAfter(String name, int n) {
        if (name == null) return false;
        String s = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        int seen = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (!Character.isLetterOrDigit(ch) || ch > 127) {
                if (seen == n) return true;
                continue;
            }
            if (seen == n) return false;   // la parola continua
            seen++;
        }
        return seen == n;
    }

    /** 2.0.2 (aggiunta J): un risultato online vale solo se il suo nome è lo stesso (anche con o senza «radio»). */
    public static boolean sameStation(String norm, String otherNorm) {
        if (norm == null || otherNorm == null || norm.isEmpty() || otherNorm.isEmpty()) return false;
        return norm.equals(otherNorm) || ("radio" + norm).equals(otherNorm) || norm.equals("radio" + otherNorm);
    }

    /** true se il «nome» è solo una frequenza (es. «FM 92.60», «92.6 MHz»): non identificabile. */
    public static boolean onlyFrequency(String name) {
        if (name == null) return true;
        String s = name.trim();
        return s.isEmpty() || s.matches("(?i)(FM|AM|DAB)?\\s*[0-9]+([.,][0-9]+)?\\s*(FM|MHz|kHz)?");
    }
}
