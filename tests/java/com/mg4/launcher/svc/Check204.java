// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** Prove senza Android (2.0.4): tabella della levetta, grafico a bassa velocità, titoli turchi, gomme in marcia. */
public final class Check204 {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    public static void main(String[] a) {
        // --- punto 1: tabella della levetta ---
        eq("297 = volume +, nessuna azione", LeverRoute.key(297, false), null);
        eq("298 = volume −, nessuna azione", LeverRoute.key(298, false), null);
        eq("297 è volume", LeverRoute.isVolume(297, false), true);
        eq("298 è volume", LeverRoute.isVolume(298, false), true);
        eq("300 = avanti", LeverRoute.key(300, false), LeverRoute.Key.NEXT);
        eq("299 = indietro", LeverRoute.key(299, false), LeverRoute.Key.PREV);
        eq("301 = pressione", LeverRoute.key(301, false), LeverRoute.Key.PRESS);
        eq("SystemUI 1 = volume +, nessuna azione", LeverRoute.key(1, true), null);
        eq("SystemUI 2 = volume −, nessuna azione", LeverRoute.key(2, true), null);
        eq("SystemUI 1 è volume", LeverRoute.isVolume(1, true), true);
        eq("SystemUI 5 = avanti", LeverRoute.key(5, true), LeverRoute.Key.NEXT);
        eq("SystemUI 4 = indietro", LeverRoute.key(4, true), LeverRoute.Key.PREV);
        eq("SystemUI 3 = pressione", LeverRoute.key(3, true), LeverRoute.Key.PRESS);
        eq("SystemUI 5 non è volume", LeverRoute.isVolume(5, true), false);
        // volume premuto e tenuto premuto, con ogni sorgente: nessun comando (non è un tasto della levetta)
        for (int src : new int[]{LeverRoute.SRC_RADIO, LeverRoute.SRC_USB, LeverRoute.SRC_BT}) {
            for (int code : new int[]{297, 298}) {
                LeverRoute.Key k = LeverRoute.key(code, false);
                LeverRoute.Decision d = LeverRoute.decide(k, src, -1, true, src == LeverRoute.SRC_RADIO, true, true, "com.x");
                eq("volume " + code + " sorgente " + src + ": nessun comando", d.action, LeverRoute.Action.NONE);
            }
        }
        // 300/299/301: un comando ciascuno dove il launcher esegue; nessun comando se l'auto ha già cambiato
        eq("300 radio: avanti", LeverRoute.decide(LeverRoute.key(300, false), LeverRoute.SRC_RADIO, -1, true, false, true, true, "").action, LeverRoute.Action.RADIO_NEXT);
        eq("299 USB: indietro alla sessione", LeverRoute.decide(LeverRoute.key(299, false), LeverRoute.SRC_USB, -1, true, false, false, true, "p").action, LeverRoute.Action.SESSION_PREV);
        eq("301 MG4 Radio in onda: pausa", LeverRoute.decide(LeverRoute.key(301, false), LeverRoute.SRC_RADIO, -1, true, true, true, true, "").action, LeverRoute.Action.MG4RADIO_PAUSE);
        eq("300 con l'auto che ha già cambiato: niente", LeverRoute.decide(LeverRoute.key(300, false), LeverRoute.SRC_RADIO, 180, true, false, true, true, "").action, LeverRoute.Action.NONE);
        // SWI68: il launcher guarda soltanto
        LeverRoute.Decision d68 = LeverRoute.decide(LeverRoute.Key.NEXT, LeverRoute.SRC_RADIO, -1, false, false, true, true, "");
        eq("SWI68: nessun comando", d68.action, LeverRoute.Action.NONE);
        eq("SWI68: nessun cambio visto non è ✗", d68.unanswered, false);
        eq("SWI68: attesa dell'esito 3 s", LeverRoute.OBSERVE_ONLY_MS, 3000L);

        // --- punto 2: grafico a bassa velocità ---
        for (float kmh : new float[]{2f, 5f, 10f, 17f, 50f}) {
            float km = kmh * 2f / 3600f, kwh = 8f * 2f / 3600f;
            eq("punto a " + (int) kmh + " km/h non vuoto", Float.isNaN(ConsumptionMath.point(kwh, km)), false);
            eq("punto a " + (int) kmh + " km/h non segnato come vuoto", ConsumptionMath.emptyWhileMoving(kwh, km, 2, true), false);
        }
        eq("da fermo: punto vuoto", Float.isNaN(ConsumptionMath.point(0.004f, 0f)), true);
        eq("da fermo non è un punto vuoto in marcia", ConsumptionMath.emptyWhileMoving(0.004f, 0f, 2, true), false);
        float startStop = ConsumptionMath.point(0.0009f, 0.0011f);
        eq("partenza e fermata: valore", Float.isNaN(startStop), false);
        eq("partenza e fermata: dentro la scala", ConsumptionMath.clamp(startStop) <= ConsumptionMath.MAX, true);
        eq("media dall'accensione: stessa soglia di prima", Float.isNaN(ConsumptionMath.per100(0.001f, 0.005f)), true);
        eq("media dall'accensione: stesso valore di prima", ConsumptionMath.per100(2f, 10f), 20f);
        eq("soglia del punto", ConsumptionMath.POINT_MIN_KM, 0.001f);

        // --- punto 3: titoli turchi ---
        eq("«Çakýl Taþlarý»", TurkishText.fix("Çakýl Taþlarý"), "Çakıl Taşları");
        eq("maiuscole", TurkishText.fix("ÝSTANBUL ÐÞ"), "İSTANBUL ĞŞ");
        eq("titolo turco già giusto", TurkishText.fix("Çakıl Taşları"), "Çakıl Taşları");
        eq("vuoto", TurkishText.fix(""), "");
        eq("nullo", TurkishText.fix(null), null);
        eq("lingua turca, USB: attiva", TurkishText.active("tr", true), true);
        eq("lingua italiana: non attiva", TurkishText.shown("Çakýl", "it", true), "Çakýl");
        eq("lingua ceca: non attiva", TurkishText.shown("Dvořáký", "cs", true), "Dvořáký");
        eq("lingua islandese: non attiva", TurkishText.shown("Þórður", "is", true), "Þórður");
        eq("turco ma radio: non attiva", TurkishText.shown("Taþ", "tr", false), "Taþ");
        eq("turco e USB: corretto", TurkishText.shown("Taþ", "tr", true), "Taş");

        // --- punto 5: gomme in marcia ---
        TyreTempSchedule s = new TyreTempSchedule();
        TyreTempHold h = new TyreTempHold();
        float[] out = new float[4];
        long t = 1_000_000;
        int reads = 0;
        boolean alwaysShown = true;
        for (long now = t; now <= t + 30 * 60_000L; now += 1000) {   // 30 minuti di marcia con letture valide
            if (s.due(now, true, false, false)) {
                reads++;
                h.read(new float[]{30 + reads % 5, 31, 32, 33}, now);
                s.done(now, false, true, 20);
            }
            h.shown(out, now);
            if (Float.isNaN(out[0])) alwaysShown = false;
        }
        eq("30 minuti di marcia: una lettura ogni 10 s", reads, 181);
        eq("30 minuti di marcia: valori sempre visibili", alwaysShown, true);
        eq("verifica in marcia ✓", s.verify().startsWith("✓"), true);
        // letture non valide in marcia: ultimo valore fino a 10 minuti, poi niente
        TyreTempSchedule s2 = new TyreTempSchedule();
        TyreTempHold h2 = new TyreTempHold();
        h2.read(new float[]{30, 30, 30, 30}, t);
        h2.shown(out, t + 9 * 60_000L);
        eq("non valide: ultimo valore a 9 minuti", out[0], 30f);
        h2.shown(out, t + 11 * 60_000L);
        eq("non valide: niente dopo 10 minuti", Float.isNaN(out[0]), true);
        // dopo 5 giri falliti: pausa di 1 minuto
        long n = t;
        boolean paused = false;
        for (int i = 0; i < 5; i++) {
            n += 10_000;
            paused = s2.done(n, false, false, 20);
        }
        eq("5 giri falliti: pausa", paused, true);
        eq("in pausa: niente lettura dopo 30 s", s2.due(n + 30_000, true, false, false), false);
        eq("dopo 1 minuto si riprova", s2.due(n + 60_000, true, false, false), true);
        eq("lenta = fallita", new TyreTempSchedule().done(n, false, true, 900), false);
        // in R o con una telecamera: nessuna lettura nuova; interruttore spento: zero letture
        eq("in R: nessuna lettura", new TyreTempSchedule().due(t, true, false, true), false);
        eq("interruttore spento: nessuna lettura", new TyreTempSchedule().due(t, false, true, false), false);
        eq("in P ogni 5 s", TyreTempSchedule.PARKED_MS, 5000L);
        TyreTempSchedule s3 = new TyreTempSchedule();
        for (int i = 0; i < 10; i++) s3.done(t + i * 10_000L, false, false, 20);
        eq("10 giri in marcia senza riuscita: ✗", s3.verify().startsWith("✗"), true);
        eq("stato del log", TyreTempSchedule.state(false, false, 37_000), "in marcia: ultimo valido da 30 s");

        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
