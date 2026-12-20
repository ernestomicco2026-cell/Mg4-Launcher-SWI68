// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** 1.4.3 (punto 4): prove della posizione del brano di CarPlay / Android Auto. */
public class TrackClockCheck {
    static int fails;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    static final int PLAY = 3, PAUSE = 2;

    /** AllGo: posizione inviata sempre 0, aggiornata adesso. */
    static long aa(TrackClock t, String title, long dur, boolean play, long now) {
        return t.next("Android Auto", title, dur, 0, 0, now, 1f, play, now, play ? PLAY : PAUSE);
    }

    public static void main(String[] a) {
        {   // posizioni 0 ogni 3 s per 30 s → la barra mostra ~30 s
            TrackClock t = new TrackClock();
            long pos = 0;
            for (long now = 1000; now <= 31000; now += 3000) pos = aa(t, "A", 156000, true, now);
            check("AA: posizioni 0 ogni 3 s per 30 s → ~30 s", t.unreliable() && pos >= 27000 && pos <= 31000, "pos " + pos);
        }
        {   // la decisione arriva alla seconda posizione 0 a più di 2 s
            TrackClock t = new TrackClock();
            aa(t, "A", 156000, true, 1000);   // brano nuovo
            aa(t, "A", 156000, true, 2000);   // primo 0
            check("una sola posizione 0: ancora affidabile", !t.unreliable(), "");
            aa(t, "A", 156000, true, 4100);   // secondo 0 a 2,1 s
            check("seconda posizione 0 a più di 2 s: non affidabile, una riga", t.unreliable() && t.log != null && t.log.startsWith("non affidabile"), "" + t.log);
        }
        {   // due 0 a meno di 2 s: non basta
            TrackClock t = new TrackClock();
            aa(t, "A", 156000, true, 1000);
            aa(t, "A", 156000, true, 2000);
            aa(t, "A", 156000, true, 3500);
            check("due posizioni 0 a 1,5 s: non basta", !t.unreliable(), "");
        }
        {   // pausa: ferma
            TrackClock t = new TrackClock();
            long p = 0;
            for (long now = 1000; now <= 16000; now += 3000) p = aa(t, "A", 156000, true, now);
            long p1 = aa(t, "A", 156000, false, 17000);
            long p2 = aa(t, "A", 156000, false, 27000);
            long p3 = aa(t, "A", 156000, true, 28000);
            long p4 = aa(t, "A", 156000, true, 31000);
            check("pausa: la barra si ferma e riparte", Math.abs(p1 - p2) < 5 && p2 == p3 && p4 - p3 >= 2900 && p4 - p3 <= 3100,
                    p + " " + p1 + " " + p2 + " " + p3 + " " + p4);
        }
        {   // brano nuovo: 0
            TrackClock t = new TrackClock();
            for (long now = 1000; now <= 16000; now += 3000) aa(t, "A", 156000, true, now);
            long p = aa(t, "B", 200000, true, 17000);
            long q = aa(t, "B", 200000, true, 20000);
            check("brano nuovo: si riparte da 0 e avanza", p == 0 && q >= 2900 && q <= 3100 && t.unreliable(), p + " " + q);
        }
        {   // salto dall'auto: posizione vera > 0
            TrackClock t = new TrackClock();
            for (long now = 1000; now <= 16000; now += 3000) aa(t, "A", 156000, true, now);
            long p = t.next("Android Auto", "A", 156000, 90000, 90000, 17000, 1f, true, 17000, PLAY);
            long q = aa(t, "A", 156000, true, 20000);
            check("salto dall'auto: si riparte da quel punto", p == 90000 && q >= 92900 && q <= 93100, p + " " + q);
        }
        {   // mai oltre la durata
            TrackClock t = new TrackClock();
            long p = 0;
            for (long now = 1000; now <= 40000; now += 3000) p = aa(t, "A", 20000, true, now);
            check("mai oltre la durata", p == 20000, "" + p);
        }
        {   // CarPlay con posizioni vere: come prima
            TrackClock t = new TrackClock();
            long p = 0;
            for (long now = 1000, sent = 0; now <= 31000; now += 3000, sent += 3000)
                p = t.next("CarPlay", "A", 156000, sent, sent, now, 1f, true, now, PLAY);
            check("CarPlay con posizioni vere: come prima, affidabile", !t.unreliable() && p == 30000, "" + p);
        }
        {   // collegamento nuovo: si torna affidabili
            TrackClock t = new TrackClock();
            for (long now = 1000; now <= 16000; now += 3000) aa(t, "A", 156000, true, now);
            t.next("CarPlay", "A", 156000, 5000, 5000, 17000, 1f, true, 17000, PLAY);
            check("collegamento nuovo: di nuovo affidabile", !t.unreliable(), "");
        }
        {   // regola della 1.4.0: indietro vero (aggiornato e > 3 s) accettato
            TrackClock t = new TrackClock();
            t.next("CarPlay", "A", 156000, 60000, 60000, 1000, 1f, true, 1000, PLAY);
            long p = t.next("CarPlay", "A", 156000, 10000, 10000, 2000, 1f, true, 2000, PLAY);
            check("1.4.0: indietro aggiornato davvero: accettato", p == 10000, "" + p);
        }
        {   // regola della 1.4.0: indietro non più recente ignorato
            TrackClock t = new TrackClock();
            t.next("CarPlay", "A", 156000, 60000, 60000, 1000, 1f, true, 1000, PLAY);
            long p = t.next("CarPlay", "A", 156000, 10000, 10000, 1000, 1f, true, 2000, PLAY);
            check("1.4.0: indietro non più recente: ignorato", p >= 60900 && p <= 61100, "" + p);
        }
        {   // durata mancante: solo il tempo trascorso
            TrackClock t = new TrackClock();
            long p = 0;
            for (long now = 1000; now <= 31000; now += 3000) p = aa(t, "A", 0, true, now);
            check("durata mancante: tempo trascorso", t.unreliable() && p >= 27000, "" + p);
        }
        // ---- 1.4.3: casi aggiunti ----
        {   // brano nuovo in modalità non affidabile con posizione inviata > 0: parte da lì
            TrackClock t = new TrackClock();
            for (long now = 1000; now <= 16000; now += 3000) aa(t, "A", 156000, true, now);
            long p = t.next("Android Auto", "B", 200000, 40000, 40000, 17000, 1f, true, 17000, PLAY);
            long q = aa(t, "B", 200000, true, 20000);
            check("brano nuovo (non affidabile) con posizione 40 s: parte da 40 s e avanza", t.unreliable() && p == 40000
                    && q >= 42900 && q <= 43100, p + " " + q);
        }
        {   // brano nuovo in pausa (non affidabile): resta a 0
            TrackClock t = new TrackClock();
            for (long now = 1000; now <= 16000; now += 3000) aa(t, "A", 156000, true, now);
            long p = aa(t, "B", 200000, false, 17000);
            long q = aa(t, "B", 200000, false, 40000);
            check("brano nuovo in pausa (non affidabile): fermo a 0", p == 0 && q == 0, p + " " + q);
        }
        {   // pausa lunga (10 minuti) in modalità non affidabile: ferma, poi riparte dallo stesso punto
            TrackClock t = new TrackClock();
            long p = 0;
            for (long now = 1000; now <= 16000; now += 3000) p = aa(t, "A", 156000, true, now);
            long p1 = aa(t, "A", 156000, false, 17000);
            long p2 = aa(t, "A", 156000, false, 617000);
            long p3 = aa(t, "A", 156000, true, 618000);
            long p4 = aa(t, "A", 156000, true, 621000);
            check("pausa di 10 minuti: ferma, poi riparte", p2 == p1 && p3 == p2 && p4 - p3 >= 2900 && p4 - p3 <= 3100 && p4 < 30000,
                    p + " " + p1 + " " + p2 + " " + p3 + " " + p4);
        }
        {   // posizione inviata negativa (manca) in modalità non affidabile: la barra continua con l'orologio
            TrackClock t = new TrackClock();
            for (long now = 1000; now <= 16000; now += 3000) aa(t, "A", 156000, true, now);
            long p = t.next("Android Auto", "A", 156000, 0, 0, 16000, 1f, true, 16000, PLAY);
            long q = t.next("Android Auto", "A", 156000, -1, -1, 0, 1f, true, 19000, PLAY);
            long r = aa(t, "A", 156000, true, 22000);
            check("posizione -1 (non affidabile): avanza, mai negativa", q >= p + 2900 && q <= p + 3100 && r >= q + 2900 && r <= q + 3100,
                    p + " " + q + " " + r);
        }
        {   // posizione -1 come primo valore di un brano non affidabile: 0, non -1
            TrackClock t = new TrackClock();
            for (long now = 1000; now <= 16000; now += 3000) aa(t, "A", 156000, true, now);
            long p = t.next("Android Auto", "B", 200000, -1, -1, 0, 1f, true, 17000, PLAY);
            check("brano nuovo con posizione -1 (non affidabile): 0", p == 0, "" + p);
        }
        {   // durata che arriva dopo il titolo (0 → 156 s): la barra resta giusta e la detezione funziona
            TrackClock t = new TrackClock();
            aa(t, "A", 0, true, 1000);
            long p = 0;
            for (long now = 2000; now <= 31000; now += 3000) p = aa(t, "A", 156000, true, now);
            check("durata che arriva dopo: non affidabile, barra ~ 29 s", t.unreliable() && p >= 26000 && p <= 30100, "" + p);
        }
        {   // durata più corta della posizione (non affidabile): mai oltre la durata
            TrackClock t = new TrackClock();
            long p = 0;
            for (long now = 1000; now <= 31000; now += 3000) p = aa(t, "A", 156000, true, now);
            long q = aa(t, "A", 20000, true, 34000);
            check("durata che si accorcia sotto la posizione: mai oltre la durata", q <= 20000 && q >= 0, p + " " + q);
        }
        {   // salto ripetuto con lo stesso valore: il secondo non riporta indietro
            TrackClock t = new TrackClock();
            for (long now = 1000; now <= 16000; now += 3000) aa(t, "A", 156000, true, now);
            long p = t.next("Android Auto", "A", 156000, 90000, 90000, 17000, 1f, true, 17000, PLAY);
            long q = t.next("Android Auto", "A", 156000, 90000, 90000, 20000, 1f, true, 20000, PLAY);
            long r = t.next("Android Auto", "A", 156000, 90000, 90000, 23000, 1f, true, 23000, PLAY);
            check("salto ripetuto con lo stesso valore: si va avanti", p == 90000 && q >= 92900 && q <= 93100 && r >= 95900 && r <= 96100,
                    p + " " + q + " " + r);
        }
        {   // ritorno CarPlay → Android Auto: si riparte affidabili e serve di nuovo la doppia posizione 0
            TrackClock t = new TrackClock();
            for (long now = 1000; now <= 16000; now += 3000) aa(t, "A", 156000, true, now);
            t.next("CarPlay", "A", 156000, 5000, 5000, 17000, 1f, true, 17000, PLAY);
            long p0 = aa(t, "A", 156000, true, 20000);   // brano nuovo per il collegamento AA
            boolean relAfter1 = !t.unreliable();
            aa(t, "A", 156000, true, 21000);            // primo 0
            boolean relAfter2 = !t.unreliable();
            aa(t, "A", 156000, true, 23500);            // secondo 0 a 2,5 s
            boolean unrel = t.unreliable();
            long p = 0;
            for (long now = 26500; now <= 50000; now += 3000) p = aa(t, "A", 156000, true, now);
            check("ritorno CarPlay→AA: di nuovo affidabile, poi non affidabile dopo due 0, barra dall'inizio", p0 == 0 && relAfter1 && relAfter2
                    && unrel && p >= 26000 && p <= 30500, p0 + " " + relAfter1 + " " + relAfter2 + " " + unrel + " " + p);
        }
        {   // revisione 1.4.3: uno 0 solo all'inizio, poi la posizione avanza con la stessa ora: sessione normale
            TrackClock t = new TrackClock();
            t.next("Android Auto", "A", 156000, 0, 0, 1000, 1f, true, 1000, PLAY);       // brano nuovo
            t.next("Android Auto", "A", 156000, 0, 1000, 1000, 1f, true, 2000, PLAY);    // 0 inviato, ora ferma
            long p = 0;
            for (long now = 5000; now <= 20000; now += 3000) p = t.next("Android Auto", "A", 156000, 0, now - 1000, 1000, 1f, true, now, PLAY);
            check("revisione: 0 singolo con ora ferma: resta affidabile", !t.unreliable() && p >= 18000, "pos " + p);
        }
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
