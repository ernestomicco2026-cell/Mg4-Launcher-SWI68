// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** 1.4.2 (punto 1g): prove della sicurezza della telecamera. */
public class CameraGuardLogicCheck {
    static final String VISTA = "com.mg4.cam360", ORIG = "com.saicmotor.hmi.aroundview";
    static int fails;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    static Set<String> seen(String... p) {
        Set<String> s = new HashSet<>();
        Collections.addAll(s, p);
        return s;
    }

    /** 1.4.3: atRest come CameraGuard: se la riaccensione parte (e riesce) con un'app 360 installata, è «riaccesa da noi». */
    static CameraGuardLogic.Plan rest(CameraGuardLogic G, boolean repairOn, String exp, boolean extI, boolean extE, boolean origI,
                                      boolean origA, boolean alive, boolean crash, String off) {
        CameraGuardLogic.Plan p = G.atRest(repairOn, exp, extI, extE, origI, origA, alive, crash, off);
        if (p.reenable) G.markRelit(off != null && !off.isEmpty());
        return p;
    }

    public static void main(String[] a) {
        {   // tutto a posto con l'originale
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p = G.atRest(true, "", true, true, true, true, true, false);
            check("originale pronta: niente da fare", p.problem == CameraGuardLogic.P_NONE && !p.any(), "problema " + p.problem);
        }
        {   // originale spenta: riaccesa una volta per accensione
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p1 = G.atRest(true, "", true, true, true, false, true, false);
            CameraGuardLogic.Plan p2 = G.atRest(true, "", true, true, true, false, true, false);
            G.newBoot();
            CameraGuardLogic.Plan p3 = G.atRest(true, "", true, true, true, false, true, false);
            check("originale spenta: riaccesa una volta per accensione", p1.reenable && p1.problem == CameraGuardLogic.P_ORIG_OFF
                    && !p2.reenable && p2.problem == CameraGuardLogic.P_ORIG_OFF && p3.reenable, "");
        }
        {   // servizio fermo: avviato una volta
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p1 = G.atRest(true, "", true, true, true, true, false, false);
            CameraGuardLogic.Plan p2 = G.atRest(true, "", true, true, true, true, false, false);
            check("servizio fermo: avviato una volta", p1.startService && p1.problem == CameraGuardLogic.P_SERVICE_STOPPED && !p2.startService, "");
        }
        {   // crash dell'originale: ripartenza in P, una volta
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p1 = G.atRest(true, "", true, true, true, true, true, true);
            CameraGuardLogic.Plan p2 = G.atRest(true, "", true, true, true, true, true, true);
            check("crash dell'originale: ripartenza una volta", p1.startService && p1.problem == CameraGuardLogic.P_ORIG_CRASH && !p2.startService, "");
        }
        {   // riparazione spenta: solo controllo
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p = G.atRest(false, "", true, true, true, false, false, true);
            check("riparazione spenta: solo log", !p.any() && p.problem == CameraGuardLogic.P_ORIG_OFF, "problema " + p.problem);
        }
        {   // app esterna: mai toccata
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p1 = G.atRest(true, VISTA, false, true, true, false, false, false);
            CameraGuardLogic.Plan p2 = G.atRest(true, VISTA, true, false, true, false, false, false);
            CameraGuardLogic.Plan p3 = G.atRest(true, VISTA, true, true, true, false, false, false);
            check("app esterna: solo controllo, originale non toccata", !p1.any() && p1.problem == CameraGuardLogic.P_EXT_MISSING
                    && !p2.any() && p2.problem == CameraGuardLogic.P_EXT_OFF && !p3.any() && p3.problem == CameraGuardLogic.P_NONE, "");
        }
        {   // 2 R di fila (≥4 s) senza l'app esterna → Originale alla prima P
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            CameraGuardLogic.Plan p1 = G.atRest(true, VISTA, true, true, true, false, true, false);
            G.reverseEnded(4000, VISTA, seen());
            CameraGuardLogic.Plan p2 = G.atRest(true, VISTA, true, true, true, false, true, false);
            check("2 R senza nessuna telecamera: Originale e riaccesa", !p1.any() && p2.switchToOriginal && p2.reenable && G.misses() == 0, "misses " + G.misses());
        }
        {   // R corte non contano
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(3900, VISTA, seen());
            G.reverseEnded(1000, VISTA, seen());
            check("R sotto i 4 s: non contano", G.misses() == 0 && !G.atRest(true, VISTA, true, true, true, true, true, false).switchToOriginal, "misses " + G.misses());
        }
        {   // l'app risponde in mezzo: conteggio azzerato
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(5000, VISTA, seen(VISTA));
            G.reverseEnded(5000, VISTA, seen());
            check("risposta in mezzo: conteggio azzerato", G.misses() == 1 && !G.atRest(true, VISTA, true, true, true, true, true, false).switchToOriginal, "misses " + G.misses());
        }
        {   // riparazione spenta: niente passaggio, solo problema
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(5000, VISTA, seen());
            CameraGuardLogic.Plan p = G.atRest(false, VISTA, true, true, true, true, true, false);
            check("riparazione spenta: niente passaggio a Originale", !p.switchToOriginal && p.problem == CameraGuardLogic.P_EXT_SILENT, "");
        }
        {   // con l'originale scelta, una R senza app esterna non conta
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, "", seen());
            G.reverseEnded(5000, null, seen());
            check("originale scelta: niente conteggi", G.misses() == 0, "misses " + G.misses());
        }
        {   // originale assente
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p = G.atRest(true, "", true, true, false, false, false, false);
            check("originale assente: segnalata, niente da fare", p.problem == CameraGuardLogic.P_ORIG_MISSING && !p.any(), "");
        }
        // ---- casi aggiunti ----
        {   // bordo dei 4 s: 3999 non conta, 4000 conta
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(3999, VISTA, seen());
            int m1 = G.misses();
            G.reverseEnded(4000, VISTA, seen());
            check("bordo 4 s: 3999 ms non conta, 4000 ms conta", m1 == 0 && G.misses() == 1, m1 + " / " + G.misses());
        }
        {   // R corta in mezzo: non conta e non azzera (non vale)
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(1000, VISTA, seen());
            G.reverseEnded(5000, VISTA, seen());
            check("R corta in mezzo: non vale, 2 mancate → Originale", G.misses() == 2
                    && G.atRest(true, VISTA, true, true, true, true, true, false).switchToOriginal, "misses " + G.misses());
        }
        {   // R corta in cui l'app ha risposto: azzera lo stesso
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(500, VISTA, seen(VISTA));
            check("R corta con risposta: conteggio azzerato", G.misses() == 0, "misses " + G.misses());
        }
        {   // telecamere viste null: conta come mancata
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, null);
            check("telecamere viste null: mancata", G.misses() == 1, "misses " + G.misses());
        }
        {   // 1.4.3 (punto 2a): compare un'ALTRA telecamera, non quella attesa: vale come risposta
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen("com.mg4.cammod"));
            check("1.4.3: compare un'altra telecamera: vale come risposta", G.misses() == 0, "misses " + G.misses());
        }
        {   // il passaggio si fa una volta sola: la P dopo non ripassa
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(5000, VISTA, seen());
            CameraGuardLogic.Plan p1 = G.atRest(true, VISTA, true, true, true, true, true, false);
            CameraGuardLogic.Plan p2 = G.atRest(true, VISTA, true, true, true, true, true, false);
            check("passaggio a Originale una volta sola", p1.switchToOriginal && p1.repairing && !p2.switchToOriginal && !p2.any(), "");
        }
        {   // passaggio e servizio fermo: Originale e avvio del servizio nella stessa P
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(5000, VISTA, seen());
            CameraGuardLogic.Plan p = G.atRest(true, VISTA, true, true, true, true, false, false);
            check("passaggio + servizio fermo: Originale e avvio", p.switchToOriginal && p.startService && !p.reenable
                    && p.problem == CameraGuardLogic.P_SERVICE_STOPPED, "problema " + p.problem);
        }
        {   // passaggio con riaccensione già fatta in questa accensione: passa, ma non riaccende di nuovo
            CameraGuardLogic G = new CameraGuardLogic();
            G.atRest(true, "", true, true, true, false, true, false);   // riaccensione usata
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(5000, VISTA, seen());
            CameraGuardLogic.Plan p = G.atRest(true, VISTA, true, true, true, false, true, false);
            check("passaggio con riaccensione già usata: niente seconda riaccensione", p.switchToOriginal && !p.reenable
                    && p.problem == CameraGuardLogic.P_ORIG_OFF, "");
        }
        {   // riparazione spenta con passaggio in sospeso: l'app risponde → niente passaggio quando la si riaccende
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(5000, VISTA, seen());
            CameraGuardLogic.Plan off1 = G.atRest(false, VISTA, true, true, true, true, true, false);
            CameraGuardLogic.Plan off2 = G.atRest(false, VISTA, true, true, true, true, true, false);
            G.reverseEnded(5000, VISTA, seen(VISTA));
            CameraGuardLogic.Plan on = G.atRest(true, VISTA, true, true, true, true, true, false);
            check("riparazione spenta: avviso a ogni P, niente passaggio dopo una risposta", off1.problem == CameraGuardLogic.P_EXT_SILENT
                    && off2.problem == CameraGuardLogic.P_EXT_SILENT && !off1.any() && !off2.any() && !on.switchToOriginal && on.problem == CameraGuardLogic.P_NONE, "");
        }
        {   // riparazione spenta poi accesa nella stessa accensione: la riparazione «una volta» non era stata consumata
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan off = G.atRest(false, "", true, true, true, false, true, false);
            CameraGuardLogic.Plan on = G.atRest(true, "", true, true, true, false, true, false);
            check("riparazione spenta non consuma la volta per accensione", !off.any() && !off.repairing && on.reenable && on.repairing, "");
        }
        {   // spenta, poi riaccesa (stessa accensione), poi servizio fermo: le due riparazioni sono separate
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p1 = G.atRest(true, "", true, true, true, false, false, false);
            CameraGuardLogic.Plan p2 = G.atRest(true, "", true, true, true, true, false, false);
            CameraGuardLogic.Plan p3 = G.atRest(true, "", true, true, true, true, false, false);
            check("riaccensione e avvio del servizio: una volta ciascuno", p1.reenable && !p1.startService && p2.startService && !p2.reenable
                    && !p3.any() && !p3.repairing && p3.problem == CameraGuardLogic.P_SERVICE_STOPPED, "");
        }
        {   // crash e servizio fermo insieme: vince il crash; un secondo crash nella stessa accensione resta solo segnalato
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p1 = G.atRest(true, "", true, true, true, true, false, true);
            CameraGuardLogic.Plan p2 = G.atRest(true, "", true, true, true, true, true, true);
            G.newBoot();
            CameraGuardLogic.Plan p3 = G.atRest(true, "", true, true, true, true, true, true);
            check("crash: problema crash, ripartenza una volta per accensione", p1.problem == CameraGuardLogic.P_ORIG_CRASH && p1.startService
                    && !p2.startService && !p2.repairing && p2.problem == CameraGuardLogic.P_ORIG_CRASH && p3.startService, "");
        }
        {   // app esterna scelta: l'originale non si guarda e non si tocca nemmeno con crash e servizio fermo
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p = G.atRest(true, VISTA, true, true, false, false, false, true);
            check("app esterna scelta: originale mai toccata (crash, assente)", !p.any() && p.problem == CameraGuardLogic.P_NONE, "problema " + p.problem);
        }
        {   // passaggio in sospeso, poi l'utente sceglie Originale e fa una R; poi torna all'app esterna:
            // non deve passare da solo a Originale senza 2 nuove R mancate di fila
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(5000, VISTA, seen());
            G.atRest(false, VISTA, true, true, true, true, true, false);   // riparazione spenta: solo avviso
            G.reverseEnded(5000, "", seen(ORIG));                          // ora l'utente ha scelto Originale
            int m = G.misses();
            CameraGuardLogic.Plan p = G.atRest(true, VISTA, true, true, true, true, true, false);   // torna a VISTA, riparazione accesa
            check("dopo una R con Originale il passaggio in sospeso si azzera", m == 0 && !p.switchToOriginal,
                    "misses " + m + ", switchToOriginal " + p.switchToOriginal);
        }
        {   // 1.4.2 (revisione): originale assente: non si passa a una telecamera che non c'è
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(5000, VISTA, seen());
            CameraGuardLogic.Plan p = G.atRest(true, VISTA, true, true, false, false, false, false);
            check("originale assente: niente passaggio, solo avviso", !p.switchToOriginal && !p.any()
                    && p.problem == CameraGuardLogic.P_EXT_SILENT && !p.repairing, "problema " + p.problem);
        }
        {   // 1.4.2 (revisione): app esterna cambiata: il conteggio della vecchia non vale
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen());
            G.reverseEnded(5000, "com.drivehub.kamera", seen());
            check("app esterna cambiata: conteggio ripartito", G.misses() == 1
                    && !G.atRest(true, "com.drivehub.kamera", true, true, true, true, true, false).switchToOriginal, "misses " + G.misses());
        }
        {   // 1.4.2 (revisione): repairing vero solo se si ripara davvero
            CameraGuardLogic G = new CameraGuardLogic();
            G.atRest(true, "", true, true, true, false, true, false);
            CameraGuardLogic.Plan p = G.atRest(true, "", true, true, true, false, true, false);
            check("riaccensione già usata: repairing falso", !p.repairing && p.problem == CameraGuardLogic.P_ORIG_OFF, "");
        }

        // ---- 1.4.3 (punto 2): vale chi risponde davvero, niente battaglia con le app 360 ----
        final String MOD = "com.mg4mod.view360", DH = "com.drivehub.kamera";
        {   // Vista + Camera Mod: attesa Vista, risponde Camera Mod → nessun conteggio
            CameraGuardLogic G = new CameraGuardLogic();
            for (int i = 0; i < 4; i++) G.reverseEnded(9000, VISTA, seen(MOD));
            CameraGuardLogic.Plan p = rest(G, true, VISTA, true, true, true, false, true, false, MOD);
            check("1.4.3: Vista attesa, risponde Camera Mod: nessun conteggio", G.misses() == 0 && !p.switchToOriginal && !p.any(), "misses " + G.misses());
        }
        {   // risponde l'originale con un'app esterna attesa: vale
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen(ORIG));
            G.reverseEnded(5000, VISTA, seen(ORIG));
            check("1.4.3: risponde l'originale: vale come risposta", G.misses() == 0, "misses " + G.misses());
        }
        {   // nessuna telecamera per 2 R lunghe → passaggio
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(6000, MOD, seen());
            G.reverseEnded(6000, MOD, seen());
            CameraGuardLogic.Plan p = rest(G, true, MOD, true, true, true, false, true, false, MOD);
            check("1.4.3: nessuna telecamera per 2 R lunghe: passaggio a Originale", p.switchToOriginal && p.reenable, "");
        }
        {   // R di 1 s senza telecamere: non conta
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(1000, MOD, seen());
            G.reverseEnded(1000, MOD, seen());
            check("1.4.3: R di 1 s non contano", G.misses() == 0, "misses " + G.misses());
        }
        {   // STOP ALLA BATTAGLIA: riaccesa da noi, ritrovata spenta con Camera Mod installata → non si riaccende più
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p1 = rest(G, true, "", true, true, true, false, true, false, MOD);   // prima volta: si riaccende
            G.newBoot();                                                                                  // accensione dopo
            CameraGuardLogic.Plan p2 = rest(G, true, "", true, true, true, false, true, false, MOD);   // rispenta da Camera Mod
            G.newBoot();
            CameraGuardLogic.Plan p3 = rest(G, true, "", true, true, true, false, true, false, MOD);   // e ancora
            check("1.4.3: originale rispenta da Camera Mod: niente seconda riaccensione", p1.reenable && G.relitByUs()
                    && !p2.reenable && p2.problem == CameraGuardLogic.P_ORIG_OFF_BY_APP && MOD.equals(p2.offender)
                    && !p3.reenable && p3.problem == CameraGuardLogic.P_ORIG_OFF_BY_APP, "p2 " + p2.problem + " p3 " + p3.problem);
            check("1.4.3: avviso del blocco una volta sola", p2.blockedNow && !p3.blockedNow, "");
            check("1.4.3: blocco ricordato", MOD.equals(G.blockedBy()), G.blockedBy());
        }
        {   // anche nella stessa accensione: spenta di nuovo alla P dopo la riaccensione
            CameraGuardLogic G = new CameraGuardLogic();
            rest(G, true, "", true, true, true, false, true, false, MOD);
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, MOD);
            check("1.4.3: rispenta nella stessa accensione: blocco", !p.reenable && p.problem == CameraGuardLogic.P_ORIG_OFF_BY_APP && p.blockedNow, "");
        }
        {   // l'utente cambia di nuovo la scelta → si riprova
            CameraGuardLogic G = new CameraGuardLogic();
            rest(G, true, "", true, true, true, false, true, false, MOD);
            G.newBoot();
            rest(G, true, "", true, true, true, false, true, false, MOD);   // blocco
            G.userChoiceChanged();
            G.newBoot();
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, MOD);
            check("1.4.3: scelta cambiata dall'utente: si riprova", p.reenable && G.blockedBy().isEmpty(), "");
        }
        {   // l'app esterna viene tolta → si riprova
            CameraGuardLogic G = new CameraGuardLogic();
            rest(G, true, "", true, true, true, false, true, false, MOD);
            G.newBoot();
            rest(G, true, "", true, true, true, false, true, false, MOD);   // blocco
            G.newBoot();
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, "");   // Camera Mod disinstallata
            check("1.4.3: app esterna tolta: si riprova", p.reenable && G.blockedBy().isEmpty(), "");
        }
        {   // senza app esterne installate: la riaccensione resta com'era (una volta per accensione), nessun blocco
            CameraGuardLogic G = new CameraGuardLogic();
            rest(G, true, "", true, true, true, false, true, false, "");
            G.newBoot();
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, "");
            check("1.4.3: senza app esterne: si riaccende a ogni accensione come prima", p.reenable && p.problem == CameraGuardLogic.P_ORIG_OFF, "");
        }
        {   // stato ricaricato dalle preferenze (blocco di un avvio precedente)
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, MOD);
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, MOD);
            check("1.4.3: blocco ricaricato: niente riaccensione, niente nuovo avviso", !p.reenable && !p.blockedNow
                    && p.problem == CameraGuardLogic.P_ORIG_OFF_BY_APP, "");
        }
        {   // originale accesa: il blocco non dà problemi
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, MOD);
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, true, true, false, MOD);
            check("1.4.3: originale accesa con blocco: tutto a posto", p.problem == CameraGuardLogic.P_NONE && !p.any(), "problema " + p.problem);
        }
        {   // riparazione spenta: niente riaccensione e niente blocco nuovo
            CameraGuardLogic G = new CameraGuardLogic();
            CameraGuardLogic.Plan p = rest(G, false, "", true, true, true, false, true, false, MOD);
            check("1.4.3: riparazione spenta: solo log", !p.any() && !G.relitByUs() && !p.blockedNow, "");
        }
        // ---- 1.4.3 (punto 2b): chi deve rispondere in Automatica ----
        {
            String[] all = {DH, VISTA, MOD};
            String[] r1 = CameraGuardLogic.chooseAuto(MOD, false, all, ORIG);
            check("1.4.3: Automatica: vale l'ultima che ha risposto", MOD.equals(r1[0]) && r1[1].contains("ultima"), r1[0] + " " + r1[1]);
            String[] r2 = CameraGuardLogic.chooseAuto(ORIG, false, all, ORIG);
            check("1.4.3: Automatica: l'ultima è l'originale", "".equals(r2[0]), r2[0]);
            String[] r3 = CameraGuardLogic.chooseAuto("", true, all, ORIG);
            check("1.4.3: Automatica: originale spenta e Camera Mod installata → Camera Mod", MOD.equals(r3[0]) && r3[1].contains("spenta"), r3[0]);
            String[] r4 = CameraGuardLogic.chooseAuto("", false, all, ORIG);
            check("1.4.3: Automatica: altrimenti l'ordine (Vista preferita)", VISTA.equals(r4[0]), r4[0]);
            String[] r5 = CameraGuardLogic.chooseAuto("com.non.installata", false, new String[]{DH}, ORIG);
            check("1.4.3: Automatica: ultima non più installata → ordine", DH.equals(r5[0]), r5[0]);
            String[] r6 = CameraGuardLogic.chooseAuto("", false, new String[0], ORIG);
            check("1.4.3: Automatica senza app esterne: l'originale", "".equals(r6[0]), r6[0]);
            String[] r7 = CameraGuardLogic.chooseAuto(null, true, new String[]{DH}, ORIG);
            check("1.4.3: Automatica: originale spenta senza Camera Mod → ordine", DH.equals(r7[0]), r7[0]);
        }
        // ---- 1.4.3: casi aggiunti (battaglia e Automatica) ----
        {   // offender cambiato: Camera Mod tolta, resta Vista → non si dà più la colpa a Camera Mod
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, MOD);
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, VISTA);
            check("1.4.3: Camera Mod tolta (resta Vista): blocco e avviso non restano su Camera Mod", !MOD.equals(p.offender)
                    && !MOD.equals(G.blockedBy()), "offender " + p.offender + ", blockedBy " + G.blockedBy() + ", reenable " + p.reenable);
        }
        {   // newBoot non cancella lo stato della battaglia
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, MOD);
            G.newBoot();
            check("1.4.3: newBoot tiene relitByUs e blockedBy", G.relitByUs() && MOD.equals(G.blockedBy()), "");
        }
        {   // loadBattle con blocco null: nessun blocco, ma relit vero → al primo spegnimento blocco nuovo con avviso
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, null);
            boolean empty = G.blockedBy().isEmpty();
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, MOD);
            check("1.4.3: loadBattle(true, null): blocco nuovo con avviso", empty && p.blockedNow && !p.reenable
                    && p.problem == CameraGuardLogic.P_ORIG_OFF_BY_APP && MOD.equals(G.blockedBy()), "");
        }
        {   // loadBattle(false, ""): si riaccende e relitByUs diventa vero
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(false, "");
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, MOD);
            check("1.4.3: loadBattle(false, \"\"): riaccesa, relitByUs vero", p.reenable && G.relitByUs() && !p.blockedNow, "");
        }
        {   // relitByUs resta dopo una riparazione riuscita: spenta di nuovo giorni dopo con app installata → blocco
            CameraGuardLogic G = new CameraGuardLogic();
            rest(G, true, "", true, true, true, false, true, false, MOD);       // riaccesa
            G.newBoot();
            CameraGuardLogic.Plan ok = rest(G, true, "", true, true, true, true, true, false, MOD);   // accesa: tutto a posto
            G.newBoot();
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, MOD);
            check("1.4.3: dopo una riparazione riuscita, spenta di nuovo: blocco", ok.problem == CameraGuardLogic.P_NONE
                    && G.blockedBy().equals(MOD) && p.blockedNow && !p.reenable, "");
        }
        {   // riparazione spenta con relitByUs vero e nessun blocco: niente riaccensione, niente blocco nuovo
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, "");
            CameraGuardLogic.Plan p = rest(G, false, "", true, true, true, false, true, false, MOD);
            check("1.4.3: riparazione spenta con relit: solo P_ORIG_OFF, nessun blocco", !p.any() && !p.blockedNow
                    && p.problem == CameraGuardLogic.P_ORIG_OFF && G.blockedBy().isEmpty(), "problema " + p.problem);
        }
        {   // riparazione spenta con blocco già salvato: si segnala l'app, nessuna azione, nessun nuovo avviso
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, MOD);
            CameraGuardLogic.Plan p = rest(G, false, "", true, true, true, false, true, false, MOD);
            check("1.4.3: riparazione spenta con blocco: P_ORIG_OFF_BY_APP senza azioni", !p.any() && !p.blockedNow && !p.repairing
                    && p.problem == CameraGuardLogic.P_ORIG_OFF_BY_APP && MOD.equals(p.offender), "problema " + p.problem);
        }
        {   // passaggio a Originale con offender installato e relit già vero (nessun blocco): si passa e si riaccende
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, "");
            G.reverseEnded(6000, MOD, seen());
            G.reverseEnded(6000, MOD, seen());
            CameraGuardLogic.Plan p = rest(G, true, MOD, true, true, true, false, true, false, MOD);
            check("1.4.3: passaggio a Originale con relit e offender: passa e riaccende, niente blocco", p.switchToOriginal && p.reenable
                    && !p.blockedNow && G.blockedBy().isEmpty(), "problema " + p.problem);
        }
        {   // passaggio a Originale con blocco già attivo: non si riaccende, si segnala l'app, il conteggio riparte
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, MOD);
            G.reverseEnded(6000, MOD, seen());
            G.reverseEnded(6000, MOD, seen());
            CameraGuardLogic.Plan p = rest(G, true, MOD, true, true, true, false, true, false, MOD);
            check("1.4.3: passaggio con blocco attivo: niente passaggio né riaccensione, segnalato (P_EXT_SILENT)", !p.reenable && !p.switchToOriginal
                    && p.problem == CameraGuardLogic.P_EXT_SILENT && p.silentBlocked && G.misses() == 2, "problema " + p.problem + " misses " + G.misses());
        }
        {   // scelta cambiata nella stessa accensione: nessun blocco riportato
            CameraGuardLogic G = new CameraGuardLogic();
            rest(G, true, "", true, true, true, false, true, false, MOD);
            rest(G, true, "", true, true, true, false, true, false, MOD);   // blocco
            G.userChoiceChanged();
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, false, true, false, MOD);
            check("1.4.3: scelta cambiata nella stessa accensione: niente blocco", p.problem != CameraGuardLogic.P_ORIG_OFF_BY_APP
                    && !p.blockedNow && G.blockedBy().isEmpty(), "problema " + p.problem);
        }
        {   // originale accesa con relit e offender: nessun blocco nuovo
            CameraGuardLogic G = new CameraGuardLogic();
            G.loadBattle(true, "");
            CameraGuardLogic.Plan p = rest(G, true, "", true, true, true, true, true, false, MOD);
            check("1.4.3: originale accesa: nessun blocco anche con relit e offender", p.problem == CameraGuardLogic.P_NONE
                    && G.blockedBy().isEmpty(), "");
        }
        {   // Automatica, casi in più
            String[] r1 = CameraGuardLogic.chooseAuto(null, false, new String[]{DH, MOD}, ORIG);
            check("1.4.3: Automatica: null, senza Vista → la prima dell'elenco", DH.equals(r1[0]), r1[0]);
            String[] r2 = CameraGuardLogic.chooseAuto("com.non.installata", true, new String[]{DH, MOD}, ORIG);
            check("1.4.3: Automatica: ultima non installata, originale spenta → Camera Mod", MOD.equals(r2[0]), r2[0]);
            String[] r3 = CameraGuardLogic.chooseAuto(ORIG, true, new String[]{DH, MOD}, ORIG);
            check("1.4.3: Automatica: ultima l'originale vale anche se spenta (regola: prima l'ultima)", "".equals(r3[0]), r3[0]);
            String[] r4 = CameraGuardLogic.chooseAuto("", false, new String[]{VISTA}, ORIG);
            check("1.4.3: Automatica: solo Vista → Vista", VISTA.equals(r4[0]), r4[0]);
            String[] r5 = CameraGuardLogic.chooseAuto(VISTA, false, new String[]{MOD, DH}, ORIG);
            check("1.4.3: Automatica: ultima Vista non installata → ordine (la prima)", MOD.equals(r5[0]), r5[0]);
            String[] r6 = CameraGuardLogic.chooseAuto(null, true, new String[0], ORIG);
            check("1.4.3: Automatica: null, originale spenta e nessuna app → l'originale", "".equals(r6[0]), r6[0]);
        }
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
