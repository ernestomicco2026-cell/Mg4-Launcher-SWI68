// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** 1.4.3 (punto 7): prove della regola del tema giorno/notte (DayNightLogic), senza Android. */
public class DayNightLogicCheck {
    static int fails;
    static final long S = 1000;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    /** Un giro della regola come DayNight.evaluate: sensore → stato → decisione → Brain. */
    static DayNightLogic.Brain.Out tick(DayNightLogic.Brain b, DayNightLogic.LuxTimer lt, long now, double el, int lights, float lux) {
        lt.sample(lux, now);
        int ls = lt.state(now, el, true);
        b.luxAgeMs = lt.age(now);
        boolean target = DayNightLogic.decide(el, lights, ls).day;
        return b.step(now, el, true, lights, ls, target, "x");
    }

    public static void main(String[] a) {
        {   // galleria vera: 30 s a 3 lux col sole alto → notte, poi giorno appena esce (5 s di luce)
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S, nightAt = -1, dayAt = -1;
            for (long s = 0; s <= 30; s++) {
                DayNightLogic.Brain.Out o = tick(b, lt, t + s * S, 30, 0, 3);
                if (o.changed && !b.applied && nightAt < 0) nightAt = s;
            }
            for (long s = 31; s <= 45; s++) {
                DayNightLogic.Brain.Out o = tick(b, lt, t + s * S, 30, 0, 2000);
                if (o.changed && b.applied && dayAt < 0) dayAt = s;
            }
            check("galleria 30 s a 3 lux: notte dopo 20 s", nightAt == 20, "notte a " + nightAt + " s");
            check("uscita dalla galleria: giorno dopo 5 s di luce, senza il minuto", dayAt == 36, "giorno a " + dayAt + " s");
            check("tempo dell'ultimo cambio dalla causa (≈5 s)", b.lastDelayMs >= 4000 && b.lastDelayMs <= 6000, "" + b.lastDelayMs);
        }
        {   // parcheggio coperto a 25 lux per 5 minuti col sole alto: resta giorno (58250dd5, 13/12)
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            boolean changed = false;
            for (long s = 0; s <= 300; s++) changed |= tick(b, lt, 1000 * S + s * S, 19, 0, 25).changed;
            check("parcheggio a 25 lux per 5 minuti: resta giorno", !changed && b.applied, "");
        }
        {   // 6 lux per 19 s: non basta
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            boolean changed = false;
            for (long s = 0; s <= 19; s++) changed |= tick(b, lt, 1000 * S + s * S, 19, 0, 6).changed;
            check("6 lux per 19 s: niente galleria", !changed, "");
        }
        {   // oscillazione 9–11 lux: nessun lampeggio
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            int changes = 0;
            for (long s = 0; s <= 300; s++) if (tick(b, lt, 1000 * S + s * S, 30, 0, s % 2 == 0 ? 9 : 11).changed) changes++;
            check("oscillazione 9–11 lux: nessun cambio", changes == 0, "cambi " + changes);
        }
        {   // due cambi a 70 s di distanza: tutti e due
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S;
            int c1 = 0, c2 = 0;
            for (long s = 0; s <= 10; s++) if (tick(b, lt, t + s * S, -5, 1, 50).changed) c1++;   // notte (sole sotto −2°)
            for (long s = 70; s <= 80; s++) if (tick(b, lt, t + s * S, 10, 0, 50).changed) c2++;   // giorno 70 s dopo
            check("due cambi a 70 s di distanza: tutti e due", c1 == 1 && c2 == 1 && b.applied, c1 + " " + c2);
        }
        {   // due cambi a 40 s: il secondo aspetta il minuto
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S, second = -1;
            for (long s = 0; s <= 10; s++) tick(b, lt, t + s * S, -5, 1, 50);
            long first = b.appliedAt;
            for (long s = 40; s <= 90; s++) if (tick(b, lt, t + s * S, 10, 0, 50).changed && second < 0) second = t + s * S;
            check("secondo cambio a 40 s: aspetta fino a 60 s dal primo", second - first >= 60_000 && second - first <= 61_000, "" + (second - first));
        }
        {   // cambio fatto dall'auto subito dopo un cambio del launcher: seguito
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S;
            for (long s = 0; s <= 10; s++) b.step(t + s * S, 20, true, 0, DayNightLogic.LUX_NONE, true, "x");
            b.carSays(false, 20, 0);
            DayNightLogic.Brain.Out o = b.step(t + 12 * S, 20, true, 0, DayNightLogic.LUX_NONE, true, "x");
            check("cambio dell'auto subito dopo: seguito, non ribaltato", !b.applied && !o.changed && o.why.contains("seguo"), o.why);
        }
        {   // fari non leggibili all'alba/tramonto: si aspetta il sole e il log lo dice
            DayNightLogic.Decision d = DayNightLogic.decide(2.4, -1, DayNightLogic.LUX_NONE);
            check("fari non leggibili: «attendo il sole: elevazione X°»", d.day && d.reason.startsWith("attendo il sole: elevazione 2.4°"), d.reason);
            check("sotto −2°: notte", !DayNightLogic.decide(-2.5, -1, DayNightLogic.LUX_NONE).day, "");
        }
        {   // sensore non affidabile o sole basso: la galleria non conta
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            lt.sample(2, 1000);
            check("sensore non affidabile: niente galleria", lt.state(31 * S, 30, false) == DayNightLogic.LUX_NONE, "");
            check("sole basso: niente galleria", lt.state(31 * S, 4, true) == DayNightLogic.LUX_NONE, "");
            check("sensore affidabile, sole alto, 30 s: galleria", lt.state(31 * S, 30, true) == DayNightLogic.LUX_TUNNEL, "");
        }
        {   // confini: 20 s di buio esatti, 5 s di luce esatti
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            lt.sample(5, 1000);
            boolean before = lt.state(1000 + 19_999, 30, true) == DayNightLogic.LUX_TUNNEL, at = lt.state(1000 + 20_000, 30, true) == DayNightLogic.LUX_TUNNEL;
            DayNightLogic.LuxTimer l2 = new DayNightLogic.LuxTimer();
            l2.sample(500, 1000);
            boolean b2 = l2.state(1000 + 4_999, 30, true) == DayNightLogic.LUX_BRIGHT, a2 = l2.state(1000 + 5_000, 30, true) == DayNightLogic.LUX_BRIGHT;
            check("bordi: buio 19,999/20 s, luce 4,999/5 s", !before && at && !b2 && a2, before + " " + at + " " + b2 + " " + a2);
            DayNightLogic.LuxTimer l3 = new DayNightLogic.LuxTimer();
            l3.sample(10, 1000);
            check("10 lux non è buio (soglia sotto 10)", l3.state(60 * S, 30, true) == DayNightLogic.LUX_NONE, "");
        }
        // ---- 1.4.3: casi aggiunti ----
        {   // galleria al tramonto (sole 6,5°), uscita col sole sceso a 5,9° e fari spenti: deve tornare giorno
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S, nightAt = -1, dayAt = -1;
            for (long s = 0; s <= 25; s++) {
                long now = t + s * S;
                lt.sample(3, now);
                int ls = lt.state(now, 6.5, true);
                b.luxAgeMs = lt.age(now);
                if (b.step(now, 6.5, false, 1, ls, DayNightLogic.decide(6.5, 1, ls).day, "x").changed && !b.applied && nightAt < 0) nightAt = s;
            }
            for (long s = 26; s <= 200; s++) {
                long now = t + s * S;
                lt.sample(2000, now);
                int ls = lt.state(now, 5.9, true);
                b.luxAgeMs = lt.age(now);
                if (b.step(now, 5.9, false, 0, ls, DayNightLogic.decide(5.9, 0, ls).day, "x").changed && b.applied && dayAt < 0) dayAt = s;
            }
            check("galleria al tramonto, uscita col sole a 5,9° e fari spenti: torna giorno", nightAt == 20 && dayAt > 0 && b.applied,
                    "notte a " + nightAt + " s, giorno a " + dayAt + " s");
        }
        {   // galleria durante il seguito dell'auto, fari che si accendono in galleria: il seguito finisce, notte a 20 s
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S, nightAt = -1;
            tick(b, lt, t - S, 30, 0, 2000);
            b.carSays(true, 30, 0);
            for (long s = 0; s <= 30; s++)
                if (tick(b, lt, t + s * S, 30, 1, 3).changed && !b.applied && nightAt < 0) nightAt = s;
            check("galleria nel seguito dell'auto con fari accesi: fine del seguito, notte a 20 s", nightAt == 20 && !b.follow,
                    "notte a " + nightAt);
        }
        {   // galleria durante il seguito dell'auto con fari e fascia invariati: regola attuale, vale l'auto
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S;
            tick(b, lt, t - S, 30, 0, 2000);
            b.carSays(true, 30, 0);
            boolean changed = false;
            for (long s = 0; s <= 30; s++) changed |= tick(b, lt, t + s * S, 30, 0, 3).changed;
            check("galleria nel seguito dell'auto, fari invariati: si segue l'auto (giorno)", !changed && b.applied && b.follow, "");
        }
        {   // oscillazione 99–101 lux all'uscita dalla galleria: niente «giorno subito», giorno solo dopo il minuto, una volta
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S, nightAt = -1, dayAt = -1;
            int changes = 0;
            for (long s = 0; s <= 25; s++) if (tick(b, lt, t + s * S, 30, 0, 3).changed) {
                changes++;
                if (nightAt < 0) nightAt = s;
            }
            for (long s = 26; s <= 150; s++) if (tick(b, lt, t + s * S, 30, 0, s % 2 == 0 ? 99 : 101).changed) {
                changes++;
                if (dayAt < 0) dayAt = s;
            }
            check("oscillazione 99–101 lux all'uscita: giorno solo dopo il minuto, 2 cambi in tutto", nightAt == 20 && dayAt == 80
                    && changes == 2 && b.applied, "notte " + nightAt + " giorno " + dayAt + " cambi " + changes);
        }
        {   // oscillazione 99–101 lux col giorno: nessun cambio
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            int changes = 0;
            for (long s = 0; s <= 300; s++) if (tick(b, lt, 1000 * S + s * S, 30, 0, s % 2 == 0 ? 99 : 101).changed) changes++;
            check("oscillazione 99–101 lux di giorno: nessun cambio", changes == 0 && lt.state(1300 * S, 30, true) == DayNightLogic.LUX_NONE, "cambi " + changes);
        }
        {   // tempo dalla causa: cambio chiesto, annullato a metà, chiesto di nuovo → si conta dalla seconda richiesta
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S;
            for (long s = 0; s <= 3; s++) tick(b, lt, t + s * S, -5, 1, 50);     // notte chiesta per 3 s
            long cause1 = b.causeAt;
            tick(b, lt, t + 4 * S, 10, 0, 50);                                     // annullata (giorno = quello applicato)
            long afterCancel = b.causeAt;
            boolean changed = false;
            for (long s = 10; s <= 20 && !changed; s++) changed = tick(b, lt, t + s * S, -5, 1, 50).changed;
            check("tempo dalla causa con cambio annullato a metà: dalla seconda richiesta (5 s)", cause1 == t && afterCancel == 0
                    && changed && !b.applied && b.lastDelayMs == 5000, "causa1 " + cause1 + " annullo " + afterCancel + " ritardo " + b.lastDelayMs);
            check("storia: tempo dell'ultimo cambio 5 s", b.history().contains("tempo dell'ultimo cambio: 5 s dalla causa"), b.history());
        }
        {   // tempo dalla causa con l'attesa del minuto: comprende l'attesa
            DayNightLogic.Brain b = new DayNightLogic.Brain();
            DayNightLogic.LuxTimer lt = new DayNightLogic.LuxTimer();
            b.applied = true;
            b.appliedAt = 0;
            long t = 1000 * S;
            for (long s = 0; s <= 10; s++) tick(b, lt, t + s * S, -5, 1, 50);     // notte a 5 s
            long first = b.appliedAt;
            long second = -1;
            for (long s = 20; s <= 90 && second < 0; s++) if (tick(b, lt, t + s * S, 10, 0, 50).changed) second = t + s * S;
            check("tempo dalla causa con l'attesa del minuto: dalla prima richiesta", second - first == 60_000
                    && b.lastDelayMs == second - (t + 20 * S), "secondo " + (second - first) + " ritardo " + b.lastDelayMs);
        }
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
