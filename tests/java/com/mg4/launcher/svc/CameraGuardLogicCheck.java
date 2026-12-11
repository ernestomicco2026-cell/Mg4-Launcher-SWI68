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
            G.reverseEnded(4000, VISTA, seen(ORIG));
            CameraGuardLogic.Plan p2 = G.atRest(true, VISTA, true, true, true, false, true, false);
            check("2 R senza l'app esterna: Originale e riaccesa", !p1.any() && p2.switchToOriginal && p2.reenable && G.misses() == 0, "misses " + G.misses());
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
        {   // compare un'ALTRA app esterna, non quella attesa: mancata
            CameraGuardLogic G = new CameraGuardLogic();
            G.reverseEnded(5000, VISTA, seen("com.mg4.cammod"));
            check("compare un'altra app, non quella attesa: mancata", G.misses() == 1, "misses " + G.misses());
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
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
