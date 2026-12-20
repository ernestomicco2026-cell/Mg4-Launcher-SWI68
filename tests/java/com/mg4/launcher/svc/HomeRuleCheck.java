// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** Prove senza Android: di chi è la home (HomeRule) e quando scatta il salvavita (ViteBrevi). */
public final class HomeRuleCheck {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    public static void main(String[] a) {
        String us = "com.mg4.launcher", mg = "com.saicmotor.launcher", x = "com.example.home";
        eq("già nostra", HomeRule.decide(us, us, null, true, false), HomeRule.Action.KEEP);
        eq("nostra anche se richiesta", HomeRule.decide(us, us, null, false, true), HomeRule.Action.KEEP);
        eq("home MG", HomeRule.decide(mg, us, null, false, false), HomeRule.Action.TAKE);
        eq("home MG, altro launcher installato ma mai scelto", HomeRule.decide(mg, us, null, true, false), HomeRule.Action.TAKE);
        eq("home MG accesa ma l'utente usava un altro launcher", HomeRule.decide(mg, us, x, true, false), HomeRule.Action.LEAVE);
        eq("altro launcher scelto", HomeRule.decide(x, us, null, true, false), HomeRule.Action.LEAVE);
        eq("altro launcher, interruttore acceso dall'utente", HomeRule.decide(x, us, null, true, true), HomeRule.Action.TAKE);
        eq("domanda di Android con più launcher", HomeRule.decide("android", us, null, true, false), HomeRule.Action.ASK);
        eq("domanda di Android senza altri launcher", HomeRule.decide("android", us, null, false, false), HomeRule.Action.TAKE);
        eq("nessuna home", HomeRule.decide("", us, null, false, false), HomeRule.Action.TAKE);
        eq("home di riserva di Android", HomeRule.decide("com.android.settings", us, null, false, false), HomeRule.Action.TAKE);
        eq("prima configurazione", HomeRule.decide("com.android.provision", us, null, false, false), HomeRule.Action.TAKE);
        eq("setup SAIC non è dell'utente", HomeRule.thirdParty("com.saicmotor.hmi.setupwizard", us), false);

        long breve = 5_000, lunga = ViteBrevi.STABILE_MS;
        int n = ViteBrevi.dopoErrore(0, 0, 7, breve);
        eq("prima vita breve", n, 1);
        n = ViteBrevi.dopoErrore(n, 7, 7, breve);
        eq("seconda", ViteBrevi.troppe(n), false);
        n = ViteBrevi.dopoErrore(n, 7, 7, breve);
        eq("terza di fila: scatta", ViteBrevi.troppe(n), true);
        eq("vita lunga: si riparte", ViteBrevi.dopoErrore(2, 7, 7, lunga), 0);
        eq("nuova accensione: si riparte", ViteBrevi.dopoErrore(2, 7, 8, breve), 1);
        // 2.0.0 (revisione): l'accensione cambiata conta anche se il conteggio resta uguale (lo salva Salvavita.scrivi)
        int v = ViteBrevi.dopoErrore(1, 7, 8, breve);
        v = ViteBrevi.dopoErrore(v, 8, 8, breve);
        v = ViteBrevi.dopoErrore(v, 8, 8, breve);
        eq("nuova accensione: tre vite brevi di fila scattano", ViteBrevi.troppe(v), true);

        // 2.0.0 (punto 2b): esito della riga verifica.avvio
        eq("verifica: tutto in ordine", HomeRule.avvioOk(true, true, true, true), true);
        eq("verifica: home MG spenta senza riserva", HomeRule.avvioOk(false, true, false, false), false);
        eq("verifica: home MG accesa senza riserva va bene", HomeRule.avvioOk(false, false, true, true), true);
        eq("verifica: doveva essere nostra e non lo è", HomeRule.avvioOk(true, true, true, false), false);
        eq("verifica: altro launcher scelto, non nostra va bene", HomeRule.avvioOk(true, true, false, false), true);

        // 2.0.0: domanda di Android su quale home usare
        java.util.List<String> no = java.util.Collections.emptyList(), uno = java.util.Arrays.asList("x"), due = java.util.Arrays.asList("x", "y");
        eq("nessun altro launcher: niente domanda", HomeRule.newLauncher(no, null), false);
        eq("altro launcher mai visto: sceglie l'utente", HomeRule.newLauncher(uno, null), true);
        eq("launcher installato dopo: sceglie l'utente", HomeRule.newLauncher(uno, no), true);
        eq("stessi launcher di prima: la scelta resta nostra", HomeRule.newLauncher(uno, uno), false);
        eq("uno nuovo oltre a quello di prima: sceglie l'utente", HomeRule.newLauncher(due, uno), true);
        eq("uno tolto: la scelta resta nostra", HomeRule.newLauncher(uno, due), false);
        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        if (errors > 0) System.exit(1);
    }
}
