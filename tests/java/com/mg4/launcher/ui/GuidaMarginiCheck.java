// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import java.util.Arrays;
import java.util.List;

/** Prove senza Android (2.0.1): scelta dei tasti del menu Guida (GuidaChoice) e regola dei margini (MarginRule). */
public final class GuidaMarginiCheck {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    public static void main(String[] a) {
        List<String> all = Arrays.asList("lka", "opd", "acc", "riscaldamento", "profili", "modalita", "recupero", "pedale");
        // di serie: i tasti di oggi, nell'ordine di oggi
        eq("di serie: tasti", GuidaChoice.keys(all), Arrays.asList("lka", "opd", "acc", "riscaldamento"));
        eq("di serie: righe", GuidaChoice.rows(all), Arrays.asList("profili", "modalita", "recupero", "pedale"));
        List<String> avail = Arrays.asList("lka", "acc", "riscaldamento", "modalita", "recupero");
        // l'utente tiene ACC e LKA, in quest'ordine: le righe non cambiano, OPD (che l'auto non ha) resta com'era
        List<String> saved = GuidaChoice.saveKeys(Arrays.asList("acc", "lka"), all, avail);
        eq("dopo la scelta: tasti", GuidaChoice.keys(saved), Arrays.asList("acc", "lka", "opd"));
        eq("dopo la scelta: righe uguali", GuidaChoice.rows(saved), Arrays.asList("profili", "modalita", "recupero", "pedale"));
        eq("tasti mostrati (solo quelli che l'auto ha)", GuidaChoice.shownKeys(saved, avail), Arrays.asList("acc", "lka"));
        // nascondere tutti i tasti
        List<String> none = GuidaChoice.saveKeys(Arrays.<String>asList(), all, avail);
        eq("nessun tasto: shown vuoto", GuidaChoice.shownKeys(none, avail), Arrays.<String>asList());
        eq("nessun tasto: righe intatte", GuidaChoice.rows(none), Arrays.asList("profili", "modalita", "recupero", "pedale"));
        // le righe cambiate non toccano i tasti
        List<String> r = GuidaChoice.saveRows(Arrays.asList("recupero", "modalita"), saved, avail);
        eq("righe riordinate: tasti uguali", GuidaChoice.keys(r), GuidaChoice.keys(saved));
        eq("righe riordinate", GuidaChoice.rows(r), Arrays.asList("recupero", "modalita", "profili", "pedale"));
        eq("isKey riga", GuidaChoice.isKey("profili"), false);

        // margini: valori scelti da Ernesto e nessun riquadro tagliato o sovrapposto
        eq("normali", Arrays.toString(MarginRule.values(false)), "[20, 16, 14]");
        eq("ridotti", Arrays.toString(MarginRule.values(true)), "[8, 10, 8]");
        for (boolean red : new boolean[]{false, true}) for (boolean rhd : new boolean[]{false, true}) for (int bar : new int[]{100, 150}) {
            String p = MarginRule.problem(1920, 720, 720, bar, red, rhd);
            eq("1920×720 barra " + bar + (red ? " ridotti" : " normali") + (rhd ? " guida a destra" : ""), p == null ? "ok" : p, "ok");
        }
        int[][] n = MarginRule.layout(1920, 720, 720, 100, false, false), rr = MarginRule.layout(1920, 720, 720, 100, true, false);
        eq("ridotti: riquadro di destra più largo di 30 (12+12 di bordo, 6 di spazio)", rr[1][2] - n[1][2], 30);
        eq("ridotti: riquadri più alti di 30", rr[0][3] - n[0][3], 30);
        int[][] g = MarginRule.layout(1920, 720, 720, 100, true, true);
        eq("guida a destra: auto a destra", g[0][0] > g[1][0], true);
        eq("troppo stretto se lo schermo è piccolo", MarginRule.problem(1280, 720, 720, 100, false, false) != null, true);
        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
