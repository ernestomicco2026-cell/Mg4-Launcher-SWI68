// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import java.util.Arrays;
import java.util.List;

/** Prove senza Android (2.0.2): luci della figura (FigureRule) e tasti nuovi del menu Guida (GuidaChoice.addNew). */
public final class Check202Ui {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    public static void main(String[] a) {
        // --- punto 3: opzione accesa = luci visibili, spenta = nessuna (prima era al contrario) ---
        eq("opzione spenta: nessun faro", FigureRule.beam(false, 2, 1), FigureRule.NONE);
        eq("opzione accesa, anabbaglianti", FigureRule.beam(true, 2, 1), 2);
        eq("opzione accesa, abbaglianti", FigureRule.beam(true, 3, 1), 3);
        // 2.0.4 (punto 6): prima era «posizione» (1); l'auto non distingue posizione e anabbaglianti: fari accesi = livello 2
        eq("opzione accesa, fari accesi ma livello non letto: fari", FigureRule.beam(true, 0, 1), 2);
        eq("opzione accesa, tutto spento: nessuno", FigureRule.beam(true, 0, 0), FigureRule.NONE);
        eq("frecce: opzione spenta", FigureRule.lever(false, 1), 0);
        eq("frecce: sinistra", FigureRule.lever(true, 1), 1);
        eq("frecce: emergenza", FigureRule.lever(true, 3), 3);
        eq("frecce: valore strano", FigureRule.lever(true, 7), 0);
        eq("stop: recupero -5 kW", FigureRule.brake(true, -5f), true);
        eq("stop: -1 kW (sotto soglia)", FigureRule.brake(true, -1f), false);
        eq("stop: in consumo", FigureRule.brake(true, 12f), false);
        eq("stop: opzione spenta", FigureRule.brake(false, -5f), false);
        eq("stop: valore non letto", FigureRule.brake(true, Float.NaN), false);

        // --- punto 6: i due tasti nuovi entrano una volta, dopo gli altri tasti e prima delle righe ---
        List<String> saved = Arrays.asList("acc", "lka", "profili", "modalita");
        eq("aggiunti dopo i tasti", GuidaChoice.addNew(saved, new String[]{"abbaglianti", "cartelli"}),
                Arrays.asList("acc", "lka", "abbaglianti", "cartelli", "profili", "modalita"));
        List<String> already = Arrays.asList("cartelli", "lka", "profili");
        eq("non raddoppiati", GuidaChoice.addNew(already, new String[]{"abbaglianti", "cartelli"}),
                Arrays.asList("cartelli", "lka", "abbaglianti", "profili"));
        eq("sono tasti, non righe", GuidaChoice.isKey("abbaglianti") && GuidaChoice.isKey("cartelli"), true);

        // --- aggiunta C: giro della direzione dell'aria con «solo parabrezza» ---
        eq("viso → viso+piedi", AirCycle.next(0, true), 1);
        eq("parabrezza+piedi → solo parabrezza", AirCycle.next(3, true), 4);
        eq("solo parabrezza → viso", AirCycle.next(4, true), 0);
        eq("rifiutato: parabrezza+piedi → viso", AirCycle.next(3, false), 0);
        eq("valore fuori giro (5) → viso", AirCycle.next(5, true), 0);
        eq("non letto → viso", AirCycle.next(-1, true), 0);

        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
