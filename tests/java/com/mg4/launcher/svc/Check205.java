// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import com.mg4.launcher.ui.GuidaChoice;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Prove senza Android (2.0.5): frecce sulla figura, riscaldamento nella Guida, arresti con il nome dell'app. */
public final class Check205 {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    private static FigureTurn moving(FigureTurn.Counts n) {
        FigureTurn t = new FigureTurn(n);
        t.active(true, 0);
        t.vehicle(false, -1, 0, 0);
        return t;
    }

    private static int draw(FigureTurn t) {
        int v = t.shown();
        t.drawn(v);
        return v;
    }

    public static void main(String[] a) {
        // --- in marcia, senza telecamera
        FigureTurn.Counts n = new FigureTurn.Counts();
        FigureTurn t = moving(n);
        eq("in marcia, nessuna fonte: niente", draw(t), 0);
        t.linked(true);
        eq("nessuna freccia ancora: «·»", t.line().startsWith("· "), true);
        for (int v : new int[]{1, 0, 2, 0, 3, 0}) {
            t.event(v, 100);
            eq("avviso " + v, draw(t), v);
        }
        eq("3 arrivate, 3 disegnate", t.line(), "✓ fonte avviso · frecce arrivate in marcia 3 · disegnate 3");
        t.event(1, 200);
        draw(t);
        t.event(1, 300);
        draw(t);
        t.vehicle(false, -1, 400, 400);
        eq("lo stesso avviso ripetuto conta una volta", t.line().contains("arrivate in marcia 4"), true);
        eq("la lettura in marcia (−1) non spegne l'avviso", draw(t), 1);
        t.vehicle(false, 0, 500, 500);
        eq("la telecamera che dice 0 non spegne l'avviso", draw(t), 1);
        t.event(9, 600);
        eq("valore strano = spenta", draw(t), 0);
        t.event(2, 700);
        t.drawn(0);
        eq("arrivata e non disegnata: ✗", t.line().startsWith("✗ "), true);

        // --- collegamento perso, voce spenta, home non davanti
        t = moving(new FigureTurn.Counts());
        t.event(2, 0);
        t.linked(false);
        eq("collegamento perso con la freccia accesa: spenta", draw(t), 0);
        t.linked(true);
        t.event(2, 10);
        t.active(false, 20);
        eq("home non davanti: spenta", draw(t), 0);
        t.event(1, 30);
        eq("avviso con la home dietro: niente", draw(t), 0);
        t.active(true, 40);
        eq("tornati nella home: niente finché non si sa", draw(t), 0);
        t.linked(true);
        t.event(1, 50);
        eq("tornati nella home: valore giusto", draw(t), 1);
        // un valore arrivato un attimo prima di «collegato» non si perde
        t.active(false, 60);
        t.active(true, 61);
        t.event(2, 62);
        t.linked(true);
        eq("valore prima di «collegato»", draw(t), 2);

        // --- in P: vale il più recente
        t = new FigureTurn(new FigureTurn.Counts());
        t.active(true, 0);
        t.linked(true);
        t.vehicle(true, 1, 1000, 1010);
        eq("P: lettura 1", draw(t), 1);
        t.event(0, 1500);
        eq("P: avviso 0 più recente", draw(t), 0);
        t.vehicle(true, 2, 3000, 3010);
        eq("P: lettura 2 più recente", draw(t), 2);
        t.vehicle(true, 0, 3500, 3600);
        t.event(1, 3550);
        eq("P: avviso arrivato durante la lettura", draw(t), 1);
        eq("P: niente conteggi in marcia", t.line().startsWith("· "), true);
        t.vehicle(true, 2, 4000, 4010);
        t.vehicle(false, -1, 6000, 6000);
        eq("da P a marcia: la lettura vecchia non resta accesa, vale l'avviso", draw(t), 1);
        t = new FigureTurn(new FigureTurn.Counts());
        t.active(true, 0);
        t.vehicle(true, 3, 100, 100);
        t.vehicle(false, -1, 2100, 2100);
        eq("da P a marcia senza avviso: spenta", draw(t), 0);
        t.active(false, 0);
        t.active(true, 60_000);
        t.vehicle(true, 1, 10_000, 60_000);
        eq("P: lettura vecchia di 50 s non usata", draw(t), 0);

        // --- AVM
        n = new FigureTurn.Counts();
        t = new FigureTurn(n);
        t.active(true, 0);
        t.vehicle(true, 0, 0, 0);
        eq("in P l'AVM non serve", t.needAvm(), false);
        t.vehicle(false, -1, 0, 0);
        eq("in marcia senza avviso serve", t.needAvm(), true);
        t.avm(1);
        eq("AVM 1", draw(t), 1);
        eq("fonte AVM", t.line(), "✓ fonte AVM · frecce arrivate in marcia 1 · disegnate 1");
        t.avm(-1);
        eq("AVM sparita: spenta", draw(t), 0);
        t.avm(2);
        t.linked(true);
        t.event(0, 10);
        eq("arriva l'avviso: vale lui", draw(t), 0);
        eq("con l'avviso l'AVM non si legge più", t.needAvm(), false);
        t.active(false, 0);
        eq("home dietro: AVM no", t.needAvm(), false);
        t = moving(new FigureTurn.Counts());
        t.vehicle(false, 2, 0, 0);
        eq("senza avviso e senza AVM: telecamera delle frecce, come prima", draw(t), 2);

        // --- righe nel log: solo quando cambia l'esito
        t = moving(new FigureTurn.Counts());
        int lines = 0;
        t.linked(true);
        for (int i = 0; i < 200; i++) {
            t.event(i % 2, 100 + i);
            draw(t);
            if (t.changed(100 + i)) lines++;
        }
        eq("100 frecce: 2 righe al massimo", lines <= 2, true);
        for (int i = 0; i < 20; i++) {
            long now = 1000 + i * 1000;
            t.active(false, now);
            if (t.changed(now)) lines++;
            t.active(true, now);
            t.linked(true);
            if (t.changed(now)) lines++;
            t.event(0, now + 50);
            if (t.changed(now + 50)) lines++;
        }
        eq("20 ritorni nella home: nessuna riga in più", lines <= 2, true);

        // --- punto 3
        List<String> saved = Arrays.asList("lka", "riscaldamento", "opd", "acc", "profili", "modalita");
        List<String> no = Arrays.asList("lka", "opd", "acc", "profili", "modalita");
        List<String> si = Arrays.asList("lka", "opd", "acc", "riscaldamento", "profili", "modalita");
        List<String> out = Arrays.asList("acc", "lka", "opd");
        eq("stato non leggibile: resta acceso", GuidaChoice.heatChoice(out, no, true), true);
        eq("stato non leggibile: resta spento", GuidaChoice.heatChoice(out, no, false), false);
        eq("stato non leggibile: stessa posizione", GuidaChoice.saveKeysKeepingHeat(out, saved, no),
                Arrays.asList("acc", "riscaldamento", "lka", "opd", "profili", "modalita"));
        eq("un solo tasto rimasto", GuidaChoice.saveKeysKeepingHeat(Collections.<String>emptyList(), saved, no),
                Arrays.asList("riscaldamento", "profili", "modalita"));
        eq("stato leggibile, spento dall'utente", GuidaChoice.heatChoice(out, si, true), false);
        eq("stato leggibile, acceso", GuidaChoice.heatChoice(Arrays.asList("riscaldamento", "lka"), si, false), true);
        eq("stato leggibile: elenco come prima", GuidaChoice.saveKeysKeepingHeat(out, saved, si), GuidaChoice.saveKeys(out, saved, si));

        // --- punto 5
        Map<String, Integer> m = new LinkedHashMap<>();
        eq("nessun arresto: ✓", CrashAge.verify(m, "com.mg4.launcher", 0, 0), "✓ nessun arresto di altre app · launcher 0");
        m.put("com.saicmotor.weathers", 1);
        m.put("com.saicvehicleservice", 3);
        eq("solo altre app: «·»", CrashAge.verify(m, "com.mg4.launcher", 0, 0),
                "· 4 arresti di altre app: com.saicvehicleservice ×3, com.saicmotor.weathers ×1 · launcher 0");
        m.put("com.mg4.launcher", 2);
        eq("c'è il launcher: ✗", CrashAge.verify(m, "com.mg4.launcher", 1, 0),
                "✗ 4 arresti di altre app: com.saicvehicleservice ×3, com.saicmotor.weathers ×1 · launcher 2 · 1 di versioni precedenti");
        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
