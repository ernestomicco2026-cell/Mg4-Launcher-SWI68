// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.HashMap;
import java.util.Map;

/** Prove senza Android (2.0.3): levetta, loghi, MG4 Radio, officina comune, mg4_tema, grafico dei consumi, tocchi clima. */
public final class Check203 {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    public static void main(String[] a) {
        // --- punto 1: levetta ---
        eq("SAIC 5 = avanti", LeverRoute.key(5, true), LeverRoute.Key.NEXT);
        eq("SAIC 4 = indietro", LeverRoute.key(4, true), LeverRoute.Key.PREV);
        eq("SAIC 3 = pressione", LeverRoute.key(3, true), LeverRoute.Key.PRESS);
        eq("KEYCODE 87 = avanti", LeverRoute.key(87, false), LeverRoute.Key.NEXT);
        eq("KEYCODE 88 = indietro", LeverRoute.key(88, false), LeverRoute.Key.PREV);
        eq("chiamata: ignorato", LeverRoute.ignore(LeverRoute.SRC_RADIO, true, false).route, "ignorato (chiamata)");
        eq("retromarcia: ignorato", LeverRoute.ignore(LeverRoute.SRC_RADIO, false, true).route, "ignorato (R)");
        eq("Android Auto: ignorato", LeverRoute.ignore(LeverRoute.SRC_AAUTO, false, false).route, "ignorato (AA-CarPlay)");
        eq("radio normale: si aspetta l'auto", LeverRoute.ignore(LeverRoute.SRC_RADIO, false, false), null);
        LeverRoute.Decision d = LeverRoute.decide(LeverRoute.Key.NEXT, LeverRoute.SRC_RADIO, 180, false, true, true, true, "");
        eq("auto da sola: nessun comando", d.action, LeverRoute.Action.NONE);
        eq("auto da sola: testo", d.route, "auto (da sola in 180 ms)");
        d = LeverRoute.decide(LeverRoute.Key.NEXT, LeverRoute.SRC_RADIO, -1, false, true, true, true, "");
        eq("SWI68 senza risposta: il launcher non manda comandi", d.action, LeverRoute.Action.NONE);
        // 2.0.4 (punto 4): prima era «unanswered = true» (✗); dove il launcher guarda soltanto diventa «nessun cambio visto»
        eq("SWI68 senza cambio visto: non è un ✗", d.unanswered, false);
        eq("SWI68 senza cambio visto: «·»", d.noChangeSeen, true);
        d = LeverRoute.decide(LeverRoute.Key.NEXT, LeverRoute.SRC_RADIO, -1, true, true, true, true, "");
        eq("(altre varianti) MG4 Radio: avanti", d.action, LeverRoute.Action.MG4RADIO_NEXT);
        d = LeverRoute.decide(LeverRoute.Key.PRESS, LeverRoute.SRC_USB, -1, true, false, false, true, "com.x");
        eq("(altre varianti) USB in onda: pausa alla sessione", d.action, LeverRoute.Action.SESSION_PAUSE);
        LeverRoute.Snap s0 = new LeverRoute.Snap(1, "Radio 105", true);
        eq("stesso stato: nessun cambio", new LeverRoute.Snap(1, "Radio 105", true).changedFrom(s0), false);
        eq("stazione cambiata", new LeverRoute.Snap(1, "RDS", true).changedFrom(s0), true);
        eq("pressione lunga: un solo salto", LeverRoute.repeatOfLongPress(LeverRoute.Key.NEXT, true, true), true);
        eq("pressione lunga: primo salto vale", LeverRoute.repeatOfLongPress(LeverRoute.Key.NEXT, true, false), false);

        // --- punto 2: loghi ---
        Map<String, String> files = new HashMap<>();
        files.put("radio", "radio.png");
        files.put("music", "music.png");
        files.put("virgin", "virgin.png");
        eq("«Radio Bruno» non prende il logo «radio»", LogoMatch.prefix("Radio Bruno", "radiobruno", files), null);
        eq("«Music Box» non prende il logo «music»", LogoMatch.prefix("Music Box", "musicbox", files), null);
        eq("«Virgin Rock» prende «virgin»", LogoMatch.prefix("Virgin Rock", "virginrock", files), "virgin.png");
        eq("«#RTL 102.5» pulito", LogoMatch.cleanName("  #RTL   102.5 "), "RTL 102.5");
        eq("nome vuoto", LogoMatch.cleanName(null), "");

        // --- punto 3: MG4 Radio ---
        eq("non installata", RadioLinkRule.unavailable(false, "1", true), "MG4 Radio non installata");
        eq("versione vecchia", RadioLinkRule.unavailable(true, null, true), "MG4 Radio senza collegamento (versione prima della 0.1.9)");
        eq("contratto 1 (Android lo salva come 1.0)", RadioLinkRule.unavailable(true, "1.0", true), null);
        eq("contratto 2 non supportato", RadioLinkRule.unavailable(true, "2", true) != null, true);
        eq("senza permesso", RadioLinkRule.unavailable(true, "1", false), "permesso di collegamento non concesso (firma diversa)");
        eq("play/pausa in onda = pausa", RadioLinkRule.command("play_pausa", true), "pausa");
        eq("ricerca su", RadioLinkRule.command("ricerca_su", false), "cerca_su");
        eq("comando sconosciuto", RadioLinkRule.command("spegni", false), null);
        eq("banda DAB", RadioLinkRule.band("dab", 1, 3), 3);
        eq("banda vuota", RadioLinkRule.band("", 1, 3), 0);

        // --- punto 4: officina comune e mg4_tema ---
        long now = 1_800_000_000_000L, day = 24L * 3600_000L;
        eq("officina 1 giorno", OfficinaRule.end(now, 1), now + day);
        eq("officina 7 giorni", OfficinaRule.end(now, 7), now + 7 * day);
        eq("officina valore strano = 3 giorni", OfficinaRule.end(now, 5), now + 3 * day);
        eq("migrazione: vecchia ancora valida, comune vuota", OfficinaRule.migrate(now + day, "", now), now + day);
        eq("migrazione: vecchia scaduta", OfficinaRule.migrate(now - 1, "", now), 0L);
        eq("migrazione: comune già più lunga", OfficinaRule.migrate(now + day, String.valueOf(now + 2 * day), now), 0L);
        eq("officina attiva fino a", OfficinaRule.until(String.valueOf(now + day), now), now + day);
        eq("chiave «0» = spenta", OfficinaRule.until("0", now), 0L);
        eq("scaduta", OfficinaRule.expired(String.valueOf(now - 5), now), true);
        eq("una riga al giorno: stesso giorno", OfficinaRule.dayLine("2026-12-28", "2026-12-28"), false);
        eq("una riga al giorno: giorno nuovo", OfficinaRule.dayLine("2026-12-28", "2026-12-29"), true);
        eq("tema: giorno", ThemeKeyRule.value(true, Boolean.TRUE), "giorno");
        eq("tema: notte", ThemeKeyRule.value(true, Boolean.FALSE), "notte");
        eq("tema: officina o home spenta = vuota", ThemeKeyRule.value(false, Boolean.TRUE), "");
        eq("tema: non ancora deciso = vuota", ThemeKeyRule.value(true, null), "");
        eq("tema: stesso valore non si riscrive", ThemeKeyRule.shouldWrite("notte", "notte"), false);
        eq("tema: chiave assente → vuota non si scrive", ThemeKeyRule.shouldWrite(null, ""), false);
        eq("tema: cambio si scrive", ThemeKeyRule.shouldWrite("giorno", "notte"), true);

        // --- punto 5B: grafico dei consumi (PR #86) ---
        eq("16 kW a 64 km/h = 25 kWh/100 km", ConsumptionMath.instant(16f, 64f), 25f);
        eq("da fermo: nessun valore", Float.isNaN(ConsumptionMath.instant(5f, 1f)), true);
        eq("dato mancante: nessun valore", Float.isNaN(ConsumptionMath.instant(Float.NaN, 50f)), true);
        eq("2 kWh in 10 km = 20", ConsumptionMath.per100(2f, 10f), 20f);
        eq("distanza troppo piccola", Float.isNaN(ConsumptionMath.per100(1f, 0.001f)), true);
        eq("sopra 30 resta sul bordo", ConsumptionMath.clamp(55f), 30f);
        eq("sotto −10 resta sul bordo", ConsumptionMath.clamp(-40f), -10f);
        eq("30 in cima", ConsumptionMath.y(30f, 0f, 400f), 0f);
        eq("−10 in fondo", ConsumptionMath.y(-10f, 0f, 400f), 400f);
        eq("zero a tre quarti", ConsumptionMath.y(0f, 0f, 400f), 300f);
        eq("recupero", ConsumptionMath.regen(-3f), true);
        eq("niente recupero su NaN", ConsumptionMath.regen(Float.NaN), false);

        // --- punto 8: tocchi vicini su volante e sedili ---
        HeatTouchGuard g = new HeatTouchGuard();
        eq("primo tocco sul sedile", g.accept("sedile destro", 1000), true);
        eq("volante 250 ms dopo il sedile: ignorato", g.accept("volante", 1250), false);
        eq("volante 399 ms dopo il sedile: ignorato", g.accept("volante", 1399), false);
        eq("volante 400 ms dopo il sedile: vale", g.accept("volante", 1400), true);
        eq("stesso tasto ripetuto subito: vale", g.accept("volante", 1450), true);
        eq("stesso tasto ancora: vale", g.accept("volante", 1500), true);
        eq("sedile 100 ms dopo il volante: ignorato", g.accept("sedile sinistro", 1600), false);
        eq("il tocco ignorato non sposta l'ultimo tasto", g.last(), "volante");

        // --- correzione: avvio prima dello sblocco (crash della 2.0.2) ---
        final boolean[] unlocked = {false};
        final int[] prefs = {0}, migrate = {0}, check = {0}, observer = {0}, prefsLocked = {0};
        final String[] summary = {null};
        BootLockFlow f = new BootLockFlow(new BootLockFlow.Ops() {
            public boolean unlocked() { return unlocked[0]; }
            public void registerObserver() { observer[0]++; }
            public void migrateOld() { prefs[0]++; if (!unlocked[0]) prefsLocked[0]++; migrate[0]++; }
            public void check(String why) { prefs[0]++; if (!unlocked[0]) prefsLocked[0]++; check[0]++; }
            public void lockedLine(String why, int deferred) { }
            public void summary(String line) { summary[0] = line; }
        });
        f.connected(4_000);                          // servizio connesso, utente bloccato
        f.changed("cambio della chiave", 5_000);     // l'osservatore scatta prima dello sblocco
        f.changed("controllo", 6_000);
        eq("bloccato: osservatore registrato", observer[0], 1);
        eq("bloccato: zero accessi alle preferenze", prefsLocked[0] + prefs[0], 0);
        eq("bloccato: accessi rimandati contati", f.deferred(), 3);
        unlocked[0] = true;
        f.unlockedEvent(16_000);                     // ACTION_USER_UNLOCKED
        f.unlockedEvent(16_100);                     // start() chiamato due volte: niente doppioni
        eq("sbloccato: passaggio dalla vecchia officina una volta", migrate[0], 1);
        eq("sbloccato: controllo completo una volta", check[0], 1);
        eq("riga avvio bloccato", summary[0], "3 accessi alle preferenze rimandati allo sblocco · sblocco arrivato 12.0 s dopo il primo rimando (16.0 s dall'accensione)");
        f.changed("cambio della chiave", 20_000);    // dopo lo sblocco l'osservatore lavora normale
        eq("dopo lo sblocco: controllo normale", check[0], 2);
        eq("dopo lo sblocco: niente nuovo passaggio", migrate[0], 1);
        eq("mai preferenze a utente bloccato", prefsLocked[0], 0);
        BootLockFlow gs = new BootLockFlow(new BootLockFlow.Ops() {
            public boolean unlocked() { return true; }
            public void registerObserver() { }
            public void migrateOld() { }
            public void check(String why) { }
            public void lockedLine(String why, int deferred) { }
            public void summary(String line) { summary[0] = line; }
        });
        gs.connected(90_000);
        eq("già sbloccato", summary[0], "nessun accesso rimandato: launcher partito a utente già sbloccato (90.0 s dall'accensione)");

        // --- correzione, punto 4: arresti di versioni precedenti ---
        eq("pacchetto da riga Java", CrashAge.pkgOf("12-28 10:00:01.000 E/AndroidRuntime( 812): Process: com.mg4.radio, PID: 812"), "com.mg4.radio");
        eq("pacchetto con processo", CrashAge.pkgOf("E/AndroidRuntime: Process: com.mg4.launcher:ponte, PID: 9"), "com.mg4.launcher");
        eq("pacchetto da riga nativa", CrashAge.pkgOf("F/DEBUG ( 1): pid: 1234, tid: 1240, name: Thread-3  >>> com.saicmotor.service.radio <<<"), "com.saicmotor.service.radio");
        eq("PID", CrashAge.pidOf("Process: com.mg4.radio, PID: 812"), 812);
        eq("riga senza pacchetto", CrashAge.pkgOf("FATAL EXCEPTION: main"), null);
        long boot = 1_800_000_000_000L, upd = boot + 600_000L;
        eq("arresto prima dell'aggiornamento = versione precedente", CrashAge.classify(upd - 120_000L, upd, boot, true), CrashAge.Kind.OLD);
        eq("arresto dopo l'aggiornamento = versione attuale", CrashAge.classify(upd + 5_000L, upd, boot, true), CrashAge.Kind.CURRENT);
        eq("01-01 con aggiornamento in questo avvio = ora non affidabile", CrashAge.classify(-1, upd, boot, true), CrashAge.Kind.UNRELIABLE);
        eq("01-01 con aggiornamento di prima dell'accensione = attuale", CrashAge.classify(-1, boot - 86_400_000L, boot, true), CrashAge.Kind.CURRENT);
        eq("orologio di adesso non regolato = ora non affidabile", CrashAge.classify(upd + 5_000L, upd, boot, false), CrashAge.Kind.UNRELIABLE);
        eq("ora prima dell'accensione (data sbagliata) = non affidabile", CrashAge.classify(boot - 3_600_000L, upd, boot, true), CrashAge.Kind.UNRELIABLE);
        eq("pacchetto sconosciuto con ora buona = attuale", CrashAge.classify(upd, 0, boot, true), CrashAge.Kind.CURRENT);
        eq("riga per versione precedente", CrashAge.note(CrashAge.Kind.OLD, "com.mg4.radio", "0.1.10", 812), "    ↳ arresto di una versione precedente: prima dell'aggiornamento a com.mg4.radio 0.1.10");

        // --- aggiunta finale: crash dei pipistrelli (decorazioni delle feste) ---
        eq("raggio 0: non si disegna", DrawGuard.okSize(0f), false);
        eq("raggio negativo: non si disegna", DrawGuard.okSize(-3f), false);
        eq("raggio NaN: non si disegna", DrawGuard.okSize(Float.NaN), false);
        eq("raggio infinito: non si disegna", DrawGuard.okSize(Float.POSITIVE_INFINITY), false);
        eq("raggio buono", DrawGuard.okSize(26f), true);
        eq("punto NaN", DrawGuard.okPoint(Float.NaN, 3f), false);
        eq("prova di Halloween con la vista a misura zero", DrawGuard.frame(0, 0, 1f, 26f, 5), "vista ancora a misura zero");
        eq("prova di Capodanno con la vista a misura zero", DrawGuard.frame(1920, 0, 1f, 34f, 5), "vista ancora a misura zero");
        eq("densità 0 (raggio 0 come nel crash)", DrawGuard.frame(1920, 720, 0f, 0f, 5), "densità non valida (0.0)");
        eq("raggio 0 con densità buona", DrawGuard.frame(1920, 720, 1f, 0f, 5), "raggio non valido (0.0)");
        eq("raggio NaN", DrawGuard.frame(1920, 720, 1f, Float.NaN, 5), "raggio non valido (NaN)");
        eq("nessuna zona libera", DrawGuard.frame(1920, 720, 1f, 26f, 0), "nessuna zona libera");
        eq("tutto pronto: si disegna", DrawGuard.frame(1920, 720, 1f, 26f, 4), null);

        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
