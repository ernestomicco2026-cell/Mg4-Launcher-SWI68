package com.mg4.launcher.svc;

/** 1.4.2 (punto 1, prompt 25): prove delle regole della retromarcia. Il launcher non apre MAI telecamere. */
public class RetroLogicCheck {
    static final String ORIG = "com.saicmotor.hmi.aroundview", VISTA = "com.mg4.cam360", LAUNCHER = "com.mg4.launcher",
            MAPS = "com.google.android.apps.maps";
    static int fails;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        {   // a) in R niente, nemmeno su richiesta dell'utente
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            check("in R: tutto bloccato, anche l'utente", L.blockReason(1500, false, MAPS, false, true) != null
                    && L.blockReason(1500, false, MAPS, false, false) != null && !L.homeAllowed(1500, false), "");
        }
        {   // c) 3 s dopo la R
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            boolean ended = L.gear(4, 5000);
            check("3 s dopo la R: bloccato; dopo libero", ended && L.blockReason(7900, false, MAPS, false, true) != null
                    && L.blockReason(8100, false, MAPS, false, true) == null && L.lastReverseMs() == 4000, "durata " + L.lastReverseMs());
        }
        {   // c) telecamera qualsiasi davanti fuori dalla R: blocca solo le richieste non dell'utente
            RetroLogic L = new RetroLogic();
            L.top(ORIG, true, false, false, 100);
            String auto = L.blockReason(200, false, ORIG, true, false);
            String user = L.blockReason(200, false, ORIG, true, true);
            check("telecamera davanti: niente da solo, utente sì", auto != null && user == null, "auto " + auto + " user " + user);
        }
        {   // c) app davanti non letta: vale l'ultima vista
            RetroLogic L = new RetroLogic();
            L.top(VISTA, true, false, false, 100);
            check("app davanti non letta: vale l'ultima (telecamera)", L.blockReason(200, false, null, false, false) != null, "");
            L.top(MAPS, false, false, false, 300);
            check("telecamera chiusa: libero", L.blockReason(400, false, null, false, false) == null, "");
        }
        {   // d) Home fuori dalla R: sempre, anche con una telecamera davanti
            RetroLogic L = new RetroLogic();
            L.top(ORIG, true, false, false, 100);
            check("Home con telecamera davanti (in D): va", L.homeAllowed(200, false), "");
            L.gear(RetroLogic.REVERSE, 300);
            check("Home in R: no", !L.homeAllowed(400, false), "");
            L.gear(4, 1000);
            check("Home 2 s dopo la R: no; 3 s dopo: sì", !L.homeAllowed(3000, false) && L.homeAllowed(4000, false), "");
        }
        {   // tasto 360: protezione prima che la telecamera compaia (evento del launcher in mezzo)
            RetroLogic L = new RetroLogic();
            L.user360(ORIG, 100);
            L.top(LAUNCHER, false, true, false, 200);
            String b1 = L.blockReason(300, false, LAUNCHER, false, false);
            L.top(ORIG, true, false, false, 600);
            String b2 = L.blockReason(700, false, ORIG, true, false);
            L.top(LAUNCHER, false, true, false, 9000);   // chiusa: torna il launcher
            String b3 = L.blockReason(9100, false, LAUNCHER, false, false);
            check("tasto 360: protetta in arrivo e aperta, libera dopo", b1 != null && b2 != null && b3 == null, b1 + " / " + b2 + " / " + b3);
        }
        {   // tasto 360 che non apre niente: dopo 5 s non blocca più
            RetroLogic L = new RetroLogic();
            L.user360(VISTA, 100);
            check("tasto 360 senza telecamera: libero dopo 5 s", L.blockReason(4000, false, LAUNCHER, false, false) != null
                    && L.blockReason(5200, false, LAUNCHER, false, false) == null, "");
        }
        {   // tasto 360: Home toglie la protezione
            RetroLogic L = new RetroLogic();
            L.user360(ORIG, 100);
            L.homePressed();
            check("Home dopo il tasto 360: libero", L.blockReason(300, false, LAUNCHER, false, false) == null, "");
        }
        {   // marcia non letta o non valida: la R resta
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 100);
            L.gear(Integer.MIN_VALUE, 200);
            L.gear(-1, 300);
            L.gear(0, 400);
            check("lettura non letta, -1 o 0 in R: la R resta", L.reverse() && L.blockReason(500, false, null, false, true) != null, "");
        }
        {   // chi risponde e telecamere viste
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            L.top(LAUNCHER, false, true, false, 1100);
            L.top(VISTA, true, false, false, 1800);
            L.top(ORIG, true, false, false, 2000);
            check("chi risponde: la prima telecamera, dopo 800 ms", VISTA.equals(L.responder) && L.responderMs == 800
                    && L.seenInReverse.contains(VISTA) && L.seenInReverse.contains(ORIG), L.responder + " " + L.responderMs);
        }
        {   // telecamera già davanti all'inserimento della R
            RetroLogic L = new RetroLogic();
            L.top(VISTA, true, false, false, 100);
            L.gear(RetroLogic.REVERSE, 500);
            check("telecamera già davanti: ha risposto subito", VISTA.equals(L.responder) && L.responderMs == 0
                    && L.seenInReverse.contains(VISTA), L.responder);
        }
        {   // nuova R azzera le telecamere viste
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 100);
            L.top(VISTA, true, false, false, 200);
            L.top(MAPS, false, false, false, 300);
            L.gear(4, 1000);
            L.gear(RetroLogic.REVERSE, 5000);
            check("nuova R: telecamere viste azzerate", L.seenInReverse.isEmpty() && L.responder.isEmpty() && L.reverses == 2, "");
        }
        {   // launcher davanti in R: volte e durata
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 0);
            L.launcherShownInReverse(100);
            L.launcherHidden(250);
            L.launcherShownInReverse(400);
            L.launcherHidden(600);
            check("launcher davanti in R: volte e durata", L.overTimes == 2 && L.overMaxMs == 200, "volte " + L.overTimes + " max " + L.overMaxMs);
        }
        // ---- casi aggiunti: bordi, eventi nello stesso millisecondo, combinazioni ----
        {   // bordo esatto dei 3 s: 2999 ms bloccato, 3000 ms libero (blockReason e Home)
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            L.gear(4, 2000);
            check("bordo 3 s: 2999 ms bloccato, 3000 ms libero", L.blockReason(4999, false, MAPS, false, true) != null
                    && !L.homeAllowed(4999, false) && L.blockReason(5000, false, MAPS, false, true) == null && L.homeAllowed(5000, false), "");
        }
        {   // bordo esatto dei 5 s del tasto 360: 4999 bloccato, 5000 libero
            RetroLogic L = new RetroLogic();
            L.user360(VISTA, 1000);
            check("bordo 5 s del tasto 360: 4999 ms bloccato, 5000 ms libero", L.blockReason(5999, false, LAUNCHER, false, false) != null
                    && L.blockReason(6000, false, LAUNCHER, false, false) == null, "");
        }
        {   // tasto 360 premuto all'istante 0 (uptime 0): la protezione vale lo stesso
            RetroLogic L = new RetroLogic();
            L.user360(VISTA, 0);
            check("tasto 360 all'istante 0: protetto", L.blockReason(0, false, LAUNCHER, false, false) != null
                    && L.blockReason(4999, false, LAUNCHER, false, false) != null, "");
        }
        {   // R entrata e uscita nello stesso millisecondo: durata 0, comunque 3 s di blocco
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            boolean ended = L.gear(4, 1000);
            check("R e uscita nello stesso ms: durata 0, blocco 3 s", ended && L.lastReverseMs() == 0
                    && L.blockReason(3999, false, MAPS, false, true) != null && L.blockReason(4000, false, MAPS, false, true) == null, "durata " + L.lastReverseMs());
        }
        {   // telecamera e R nello stesso ms, nei due ordini: risponde subito (0 ms)
            RetroLogic A = new RetroLogic();
            A.gear(RetroLogic.REVERSE, 1000);
            A.top(VISTA, true, false, false, 1000);
            RetroLogic B = new RetroLogic();
            B.top(VISTA, true, false, false, 1000);
            B.gear(RetroLogic.REVERSE, 1000);
            check("telecamera e R nello stesso ms: risposta a 0 ms in tutti e due gli ordini", VISTA.equals(A.responder) && A.responderMs == 0
                    && VISTA.equals(B.responder) && B.responderMs == 0, A.responderMs + " / " + B.responderMs);
        }
        {   // tasto 360 e controllo nello stesso ms: bloccato
            RetroLogic L = new RetroLogic();
            L.user360(ORIG, 1000);
            check("tasto 360 e controllo nello stesso ms: bloccato", L.blockReason(1000, false, LAUNCHER, false, false) != null, "");
        }
        {   // telecamera del tasto 360 che compare 1 ms dopo il controllo libero (5 s scaduti): da lì blocca
            RetroLogic L = new RetroLogic();
            L.user360(ORIG, 1000);
            String before = L.blockReason(6000, false, LAUNCHER, false, false);
            L.top(ORIG, true, false, false, 6001);
            String after = L.blockReason(6001, false, null, false, false);
            String user = L.blockReason(6001, false, null, false, true);
            check("telecamera che compare 1 ms dopo il controllo: da lì blocca (non l'utente)", before == null && after != null && user == null,
                    before + " / " + after + " / " + user);
        }
        {   // telecamera del tasto 360 che compare 1 ms prima dello scadere: protetta anche dopo i 5 s
            RetroLogic L = new RetroLogic();
            L.user360(ORIG, 1000);
            L.top(ORIG, true, false, false, 5999);
            check("telecamera comparsa a 4999 ms: resta protetta oltre i 5 s", L.blockReason(20000, false, null, false, false) != null, "");
        }
        {   // in R il controllo di chi chiama (reverseNow) basta anche se la lettura della marcia non è ancora arrivata
            RetroLogic L = new RetroLogic();
            check("reverseNow senza lettura della marcia: bloccato, Home no", L.blockReason(100, true, MAPS, false, true) != null
                    && !L.homeAllowed(100, true), "");
        }
        {   // R letta due volte: non riparte il tempo né il conteggio
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            boolean again = L.gear(RetroLogic.REVERSE, 2000);
            L.gear(4, 6000);
            check("R letta due volte: durata dalla prima, una sola R", !again && L.lastReverseMs() == 5000 && L.reverses == 1,
                    "durata " + L.lastReverseMs() + " volte " + L.reverses);
        }
        {   // fine della R segnalata una volta sola
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            boolean e1 = L.gear(4, 2000), e2 = L.gear(4, 2100), e3 = L.gear(RetroLogic.PARK, 2200);
            check("fine della R segnalata una volta sola", e1 && !e2 && !e3 && L.lastReverseMs() == 1000, "");
        }
        {   // P e N chiudono la R (marce vere)
            RetroLogic P = new RetroLogic();
            P.gear(RetroLogic.REVERSE, 100);
            RetroLogic N = new RetroLogic();
            N.gear(RetroLogic.REVERSE, 100);
            check("P e N chiudono la R", P.gear(RetroLogic.PARK, 200) && !P.reverse() && N.gear(3, 200) && !N.reverse(), "");
        }
        {   // marcia senza R prima: nessun blocco dei 3 s
            RetroLogic L = new RetroLogic();
            boolean ended = L.gear(4, 1000);
            check("D senza R prima: nessun blocco", !ended && L.blockReason(1001, false, MAPS, false, false) == null && L.homeAllowed(1001, false)
                    && L.lastReverseMs() == -1, "");
        }
        {   // MIN_VALUE, 0 e negativi non aprono la R; tutti i negativi grandi compresi
            RetroLogic L = new RetroLogic();
            L.gear(Integer.MIN_VALUE, 100);
            L.gear(0, 200);
            L.gear(-2, 300);
            L.gear(Integer.MIN_VALUE + 1, 400);
            check("letture non valide fuori dalla R: la R non parte", !L.reverse() && L.reverses == 0
                    && L.blockReason(500, false, MAPS, false, false) == null, "");
            check("validGear: MIN_VALUE/0/negativi no, 1..MAX sì", !RetroLogic.validGear(Integer.MIN_VALUE) && !RetroLogic.validGear(0)
                    && !RetroLogic.validGear(-1) && RetroLogic.validGear(1) && RetroLogic.validGear(Integer.MAX_VALUE), "");
        }
        {   // lettura non valida dopo la fine della R: non sposta i 3 s
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            L.gear(4, 2000);
            L.gear(0, 4000);
            L.gear(Integer.MIN_VALUE, 4500);
            check("lettura non valida dopo la R: i 3 s restano dalla vera uscita", L.blockReason(5000, false, MAPS, false, true) == null
                    && L.lastReverseMs() == 1000, "");
        }
        {   // seconda R subito dopo la prima: durante la seconda bloccato, i 3 s si contano dalla seconda uscita
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            L.gear(4, 2000);
            L.gear(RetroLogic.REVERSE, 3000);
            long during = L.lastReverseMs();
            boolean blockedIn = L.blockReason(6000, false, MAPS, false, true) != null;
            L.gear(4, 7000);
            check("seconda R ravvicinata: durata -1 durante, 3 s dalla seconda uscita", during == -1 && blockedIn
                    && L.blockReason(9999, false, MAPS, false, true) != null && L.blockReason(10000, false, MAPS, false, true) == null
                    && L.lastReverseMs() == 4000, "durante " + during + " dopo " + L.lastReverseMs());
        }
        {   // telecamera rimasta davanti dopo la R: dopo i 3 s niente da solo, l'utente e Home sì
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            L.top(VISTA, true, false, false, 1200);
            L.gear(4, 3000);
            check("telecamera rimasta davanti dopo la R: da solo no, utente e Home sì", L.blockReason(6500, false, null, false, false) != null
                    && L.blockReason(6500, false, null, false, true) == null && L.homeAllowed(6500, false), "");
        }
        {   // Home in R: anche se il tasto si preme, il launcher non viene davanti
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            L.homePressed();
            check("Home premuto in R: non porta al launcher", !L.homeAllowed(1500, false) && L.blockReason(1500, false, MAPS, false, true) != null, "");
        }
        {   // finestre di sistema e pacchetto null non contano (non tolgono la protezione 360, non cambiano l'ultima app)
            RetroLogic L = new RetroLogic();
            L.user360(ORIG, 1000);
            L.top("com.android.systemui", false, false, true, 1100);
            L.top(null, false, false, false, 1200);
            boolean prot = L.blockReason(1300, false, null, false, false) != null;
            L.top(VISTA, true, false, false, 2000);
            L.top("com.android.systemui", false, false, true, 2100);
            check("finestre di sistema e null: ignorate", prot && VISTA.equals(L.lastTop) && L.lastTopCamera
                    && L.blockReason(2200, false, null, false, false) != null, "");
        }
        {   // tasto 360: un'altra app davanti toglie la protezione
            RetroLogic L = new RetroLogic();
            L.user360(ORIG, 1000);
            L.top(MAPS, false, false, false, 1100);
            check("tasto 360 poi un'altra app: libero", L.blockReason(1200, false, null, false, false) == null, "");
        }
        {   // tasto 360 premuto di nuovo dopo che la prima telecamera era comparsa: nuova attesa di 5 s
            RetroLogic L = new RetroLogic();
            L.user360(ORIG, 1000);
            L.top(ORIG, true, false, false, 1500);
            L.top(LAUNCHER, false, true, false, 3000);
            L.user360(VISTA, 4000);
            L.top(LAUNCHER, false, true, false, 4100);   // evento del launcher prima della telecamera
            check("tasto 360 di nuovo: nuova attesa", L.blockReason(8999, false, null, false, false) != null
                    && L.blockReason(9000, false, null, false, false) == null, "");
        }
        {   // tasto 360 durante la R: resta tutto bloccato (anche l'utente)
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 1000);
            L.user360(ORIG, 1100);
            check("tasto 360 in R: bloccato anche l'utente", L.blockReason(1200, false, null, false, true) != null, "");
        }
        {   // app davanti passata da chi chiama vale più dell'ultima vista
            RetroLogic L = new RetroLogic();
            L.top(VISTA, true, false, false, 100);
            check("app davanti passata (non telecamera) vale più dell'ultima vista", L.blockReason(200, false, MAPS, false, false) == null, "");
        }
        {   // launcher davanti in R e fine della R: la durata si chiude all'uscita, una sola volta anche se arriva due volte
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 0);
            L.top(LAUNCHER, false, true, false, 100);
            L.launcherShownInReverse(150);
            L.gear(4, 1100);
            check("launcher davanti in R fino all'uscita: 1 volta, 1000 ms", L.overTimes == 1 && L.overMaxMs == 1000 && L.overSince == -1,
                    "volte " + L.overTimes + " max " + L.overMaxMs);
        }
        {   // launcher davanti e poi telecamera in R: la durata finisce quando compare la telecamera
            RetroLogic L = new RetroLogic();
            L.gear(RetroLogic.REVERSE, 0);
            L.top(LAUNCHER, false, true, false, 100);
            L.top(VISTA, true, false, false, 400);
            check("launcher in R poi telecamera: durata 300 ms", L.overTimes == 1 && L.overMaxMs == 300, "max " + L.overMaxMs);
        }
        {   // launcher davanti FUORI dalla R: non conta
            RetroLogic L = new RetroLogic();
            L.top(LAUNCHER, false, true, false, 100);
            L.launcherHidden(500);
            check("launcher davanti fuori dalla R: non contato", L.overTimes == 0 && L.overMaxMs == 0, "");
        }
        {   // reset: tutto da capo
            RetroLogic L = new RetroLogic();
            L.top(VISTA, true, false, false, 100);
            L.user360(ORIG, 100);
            L.gear(RetroLogic.REVERSE, 200);
            L.gear(4, 300);
            L.reset();
            check("reset: nessun blocco e contatori a zero", L.blockReason(400, false, null, false, false) == null && L.reverses == 0
                    && L.lastReverseMs() == -1 && !L.reverse(), "");
        }
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
