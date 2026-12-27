// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.HashMap;
import java.util.Map;

/** Prove senza Android (2.0.2): paese della festa (CountryRule), abbinamento dei loghi (LogoMatch), tasti ★ (StarKeyRule). */
public final class Check202 {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    public static void main(String[] a) {
        // --- allineamento, punto 1: letture «tenute» con chiave servizio + codice ---
        String SET = "com.saicmotor.sdk.vehiclesettings.IVehicleSettingService", AC = "com.saicmotor.sdk.vehiclesettings.IAirConditionService";
        HoldStore hs = new HoldStore(4000);
        eq("chiavi diverse per 77 cartelli / 77 sedile", HoldStore.key(SET, 77).equals(HoldStore.key(AC, 77)), false);
        hs.hold(SET, 77, 1, 0);                       // tocco su «Riconoscimento cartelli» (codice 77 del servizio impostazioni)
        eq("sedile guidatore (77 clima): resta il valore letto", hs.held(AC, 77, 2, 100), 2);
        eq("sedile guidatore: nessun livello previsto dai cartelli", hs.predicted(AC, 77, -9, 100), -9);
        eq("cartelli: resta tenuto finché l'auto non conferma", hs.held(SET, 77, 0, 100), 1);
        hs.hold(AC, 77, 3, 200);                      // tocco sul sedile
        eq("cartelli non toccati dal sedile", hs.predicted(SET, 77, -9, 300), 1);
        eq("sedile previsto 3", hs.predicted(AC, 77, -9, 300), 3);
        hs.hold(SET, 53, 0, 0);                       // abbaglianti automatici
        eq("potenza clima (53) non presa dagli abbaglianti", hs.held(AC, 53, 7, 100), 7);
        eq("abbaglianti tenuti", hs.held(SET, 53, 1, 100), 0);
        eq("conferma dell'auto toglie la tenuta", hs.held(SET, 53, 0, 150), 0);
        eq("scaduta dopo 4 s", hs.held(SET, 77, 0, 4100), 0);
        hs.remove(AC, 77);
        eq("tolta solo la tenuta del sedile", hs.predicted(AC, 77, -9, 300), -9);

        // --- punto 2: festa del Paese ---
        eq("it-CH + fuso Europe/Rome → IT", CountryRule.decide("it", "IT", "CH", "IT")[0], "IT");
        eq("scelta loghi FR → FR", CountryRule.fromChoice("FR", "IT"), "FR");
        eq("scelta loghi «pt,es» → PT", CountryRule.fromChoice("pt,es", "IT"), "PT");
        eq("automatico → paese automatico", CountryRule.fromChoice("auto", "DE"), "DE");
        eq("fonte a mano", CountryRule.source("FR"), "scelta dei loghi a mano");
        eq("en-GB con fuso Roma → IT (l'inglese non conta)", CountryRule.decide("en", "GB", "GB", "IT")[0], "IT");

        // --- punto 1: loghi, solo esatto / inizio parola / alias ---
        Map<String, String> files = new HashMap<>();
        for (String f : new String[]{"radioobservador", "radiocomercial", "antena1portugal", "rfm", "m80", "radio105"}) files.put(f, f + ".webp");
        Map<String, String> alias = new HashMap<>();
        alias.put("obsrvdor", "radioobservador");
        alias.put("comrcial", "radiocomercial");
        eq("esatto", LogoMatch.exact("rfm", files, alias), "rfm.webp");
        eq("alias PT OBSRVDOR → radioobservador", LogoMatch.exact("obsrvdor", files, alias), "radioobservador.webp");
        eq("alias PT COMRCIAL → radiocomercial", LogoMatch.exact("comrcial", files, alias), "radiocomercial.webp");
        eq("con o senza «radio»", LogoMatch.exact("comercial", files, alias), "radiocomercial.webp");
        eq("nessun abbinamento «furbo» (antena1 ≠ antena1portugal)", LogoMatch.exact("antena1", files, alias), null);
        // aggiunta J: inizio parola solo con confine di parola, almeno 4 caratteri e un solo candidato
        eq("inizio parola con confine", LogoMatch.prefix("Antena1 Portugal Noticias", "antena1portugalnoticias", files), "antena1portugal.webp");
        eq("parola che continua: no (RFMClubbing)", LogoMatch.prefix("RFMClubbing", "rfmclubbing", files), null);
        eq("troppo corto (rfm, 3) no", LogoMatch.prefix("RFM Clubbing", "rfmclubbing", files), null);
        eq("mai tra due cifre (radio105 ≠ radio1050)", LogoMatch.prefix("Radio 1050", "radio1050", files), null);
        Map<String, String> two = new HashMap<>();
        two.put("90s", "90s.webp");
        two.put("90s90s", "90s90s.webp");
        two.put("90s90shits", "x.webp");
        eq("due candidati (90s, 90s90s) per «90s 90s Hits Live»: nessun logo", LogoMatch.prefix("90s 90s Hits Live", "90s90shitslive", two), null);
        Map<String, String> one = new HashMap<>();
        one.put("90s90s", "90s90s.webp");
        one.put("80s80s", "80s80s.webp");
        eq("«90s90s Techno» → 90s90s (unico)", LogoMatch.prefix("90s90s Techno", "90s90stechno", one), "90s90s.webp");
        eq("«80s80sRadio» → no (niente confine)", LogoMatch.prefix("80s80sRadio", "80s80sradio", one), null);
        eq("confine dopo 6", LogoMatch.boundaryAfter("90s90s Hits", 6), true);
        eq("niente confine dentro la parola", LogoMatch.boundaryAfter("Radio101", 7), false);
        eq("online: stesso nome", LogoMatch.sameStation("90s90s", "90s90s"), true);
        eq("online: altra stazione che contiene il nome", LogoMatch.sameStation("90s90s", "90s90spop"), false);
        eq("online: con o senza radio", LogoMatch.sameStation("comercial", "radiocomercial"), true);
        eq("solo frequenza «FM 92.60»", LogoMatch.onlyFrequency("FM 92.60"), true);
        eq("solo frequenza «92.6 MHz»", LogoMatch.onlyFrequency("92.6 MHz"), true);
        eq("nome RDS non è frequenza", LogoMatch.onlyFrequency("OBSRVDOR"), false);

        // --- punto 9: tasti ★ (solo studio) ---
        eq("★ 4 = 360", StarKeyRule.meaning(4), "telecamera 360°");
        eq("★ 0 = nessuna", StarKeyRule.meaning(0), "nessuna funzione");
        eq("★ non letto", StarKeyRule.meaning(Integer.MIN_VALUE), "non letto");
        eq("codice 17 = sinistro", StarKeyRule.side(17), "sinistro");
        eq("codice 286 = destro", StarKeyRule.side(286), "destro");
        eq("codice 297 non è un ★", StarKeyRule.side(297), null);

        // --- aggiunta G: chiave comune dell'officina ---
        long now = 1_800_000_000_000L;
        eq("officina: vuota", OfficinaRule.until(null, now), 0L);
        eq("officina: 0", OfficinaRule.until("0", now), 0L);
        eq("officina: non un numero", OfficinaRule.until("domani", now), 0L);
        eq("officina: già passata", OfficinaRule.until(String.valueOf(now - 1), now), 0L);
        eq("officina: futura", OfficinaRule.until(" " + (now + 3600_000) + " ", now), now + 3600_000);
        eq("officina: finita per scadenza", OfficinaRule.expired(String.valueOf(now - 5), now), true);
        eq("officina: 0 = annullata, non scaduta", OfficinaRule.expired("0", now), false);

        // --- aggiunta I: temperature delle gomme ---
        TyreTempHold th = new TyreTempHold();
        float[] out = new float[4];
        th.read(new float[]{30, 31, 32, 33}, 1000);
        th.shown(out, 2000);
        eq("gomme lette", out[0], 30f);
        eq("gomme stato visibili", th.state(true, 2000), 0);
        th.read(new float[]{Float.NaN, Float.NaN, Float.NaN, Float.NaN}, 3000);
        th.shown(out, 3000);
        eq("lettura non valida: resta l'ultima", out[3], 33f);
        eq("in marcia: ultimo valido", th.state(false, 5 * 60_000), 1);
        th.shown(out, 1000 + TyreTempHold.MAX_AGE_MS + 1);
        eq("oltre 10 minuti: sparisce", Float.isNaN(out[0]), true);
        eq("oltre 10 minuti: non disponibili", th.state(false, 1000 + TyreTempHold.MAX_AGE_MS + 1), 2);

        // --- aggiunta H: R all'accensione e tasto Home ---
        RetroLogic r = new RetroLogic();
        r.boot(0);
        eq("R a 1 s: non ancora R", r.gear(RetroLogic.REVERSE, 1000) || r.reverse(), false);
        eq("R a 1,2 s: troppo vicina", r.reverse() || r.gear(RetroLogic.REVERSE, 1200) || r.reverse(), false);
        r.gear(RetroLogic.REVERSE, 1600);
        eq("R confermata dopo 600 ms", r.reverse(), true);
        eq("nota confermata", String.valueOf(r.takeStartupNote()).startsWith("R all'avvio confermata"), true);
        RetroLogic r2 = new RetroLogic();
        r2.boot(0);
        r2.gear(RetroLogic.REVERSE, 500);
        r2.gear(4, 900);
        eq("R poi D: scartata", r2.reverse(), false);
        eq("nota scartata", String.valueOf(r2.takeStartupNote()).startsWith("R all'avvio scartata"), true);
        r2.gear(RetroLogic.REVERSE, 1100);
        eq("nuova R dopo la D: di nuovo da confermare", r2.reverse(), false);
        RetroLogic r3 = new RetroLogic();
        r3.boot(0);
        r3.gear(RetroLogic.REVERSE, 500);
        r3.top("com.mg4.vista", true, false, false, 700);
        eq("R confermata dalla telecamera davanti", r3.reverse(), true);
        r3.takeStartupNote();
        RetroLogic r3b = new RetroLogic();
        r3b.boot(0);
        r3b.gear(RetroLogic.REVERSE, 500);
        r3b.top("com.mg4.vista", true, false, false, 700);
        String n3 = String.valueOf(r3b.takeStartupNote());
        eq("nota con telecamera e tempo", n3.contains("telecamera davanti (com.mg4.vista) dopo 200 ms"), true);
        RetroLogic r4 = new RetroLogic();
        r4.boot(0);
        r4.gear(RetroLogic.REVERSE, 20_000);
        eq("dopo i 15 s: R subito", r4.reverse(), true);
        RetroLogic r5 = new RetroLogic();
        r5.gear(RetroLogic.REVERSE, 100);
        eq("senza boot (prove vecchie): R subito", r5.reverse(), true);
        eq("Home: R + telecamera = dietro", RetroLogic.homeDecision(RetroLogic.REVERSE, true) != null, true);
        eq("Home: R senza telecamera = davanti", RetroLogic.homeDecision(RetroLogic.REVERSE, false), null);
        eq("Home: D con telecamera = davanti", RetroLogic.homeDecision(4, true), null);
        eq("Home: marcia non letta = davanti", RetroLogic.homeDecision(Integer.MIN_VALUE, true), null);
        eq("marcia vecchia in R: rileggere", RetroLogic.stale(true, 10_000, 7_000), true);
        eq("marcia fresca: no", RetroLogic.stale(true, 10_000, 9_000), false);
        eq("fuori dalla R: no", RetroLogic.stale(false, 10_000, 0), false);

        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
