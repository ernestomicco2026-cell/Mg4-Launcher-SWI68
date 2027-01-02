// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 2.0.1 (punto 4a, issue #76): scelta dei TASTI del menu Guida (quali e in che ordine), separata dalle righe (profilo,
 * Modalità di guida, Recupero, modalità personalizzata), che restano come prima. Senza Android: provata da
 * tests/test_guida.py. Gli id sono quelli di {@link Prefs} (GD_*), salvati tutti insieme in «guidaVoci».
 */
public final class GuidaChoice {
    /** Tasti (caselle), nell'ordine di serie. */
    public static final String[] KEYS = {"lka", "opd", "acc", "riscaldamento", "abbaglianti", "cartelli"};
    /** Righe: non fanno parte della scelta dei tasti. */
    public static final String[] ROWS = {"profili", "modalita", "recupero", "pedale"};

    private GuidaChoice() {}

    public static boolean isKey(String id) {
        for (String k : KEYS) if (k.equals(id)) return true;
        return false;
    }

    /** 2.0.2: aggiunge voci nuove (se mancano) subito dopo l'ultimo tasto dell'elenco salvato, prima delle righe. */
    public static List<String> addNew(List<String> saved, String[] fresh) {
        List<String> out = new ArrayList<>(saved);
        int at = 0;
        for (int i = 0; i < out.size(); i++) if (isKey(out.get(i))) at = i + 1;
        for (String f : fresh) if (!out.contains(f)) out.add(at++, f);
        return out;
    }

    /** Tasti scelti, nell'ordine salvato. */
    public static List<String> keys(List<String> saved) {
        List<String> out = new ArrayList<>();
        for (String id : saved) if (isKey(id) && !out.contains(id)) out.add(id);
        return out;
    }

    /** Righe accese, nell'ordine salvato. */
    public static List<String> rows(List<String> saved) {
        List<String> out = new ArrayList<>();
        for (String id : saved) if (!isKey(id) && !out.contains(id)) out.add(id);
        return out;
    }

    /**
     * Nuovo elenco da salvare dopo una modifica dei tasti: prima i tasti scelti (nell'ordine scelto), poi le righe
     * come erano, poi i tasti che l'auto adesso non riporta e che erano accesi (restano accesi).
     */
    public static List<String> saveKeys(List<String> keysOut, List<String> saved, Collection<String> avail) {
        List<String> out = new ArrayList<>();
        for (String id : keysOut) if (isKey(id) && !out.contains(id)) out.add(id);
        for (String id : saved) if (isKey(id) && !avail.contains(id) && !out.contains(id)) out.add(id);
        for (String id : rows(saved)) if (!out.contains(id)) out.add(id);
        return out;
    }

    /** Come {@link #saveKeys} ma per le righe: i tasti restano come erano. */
    public static List<String> saveRows(List<String> rowsOut, List<String> saved, Collection<String> avail) {
        List<String> out = new ArrayList<>(keys(saved));
        for (String id : rowsOut) if (!isKey(id) && !out.contains(id)) out.add(id);
        for (String id : saved) if (!isKey(id) && !avail.contains(id) && !out.contains(id)) out.add(id);
        return out;
    }

    /** Tasti che il menu Guida mostra adesso: scelti, nell'ordine, e che l'auto ha. */
    public static List<String> shownKeys(List<String> saved, Collection<String> avail) {
        List<String> out = new ArrayList<>();
        for (String id : keys(saved)) if (avail.contains(id)) out.add(id);
        return out;
    }
}
