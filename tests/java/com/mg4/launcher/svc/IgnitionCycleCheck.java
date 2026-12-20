// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** 1.4.4 (punto 2, dalla SWI132 0.6.4): «una volta per accensione» contato sulla vera accensione dell'auto. */
public class IgnitionCycleCheck {
    static int fails;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        IgnitionCycle g = new IgnitionCycle();
        check("accesa dall'inizio: nessuna accensione nuova", !g.update(3, 1, 0) && g.cycle() == 0, "");
        check("lettura mancante: niente", !g.update(-1, Integer.MIN_VALUE, 1000) && g.cycle() == 0, "");
        g.update(0, 0, 2000);
        check("spenta 5 s e riaccesa: non conta (incertezza)", !g.update(3, 1, 7000) && g.cycle() == 0, "");
        g.update(1, 0, 10_000);
        g.update(1, 0, 25_000);
        check("spenta 15 s e riaccesa: accensione nuova", g.update(2, 0, 26_000) && g.cycle() == 1, "cycle " + g.cycle());
        check("resta accesa: una volta sola", !g.update(3, 1, 27_000) && g.cycle() == 1, "");
        check("READY 1 vale come accesa anche con accensione bassa", IgnitionCycle.on(1, 1) == 1 && IgnitionCycle.on(1, 0) == 0
                && IgnitionCycle.on(-1, 0) == -1, "");
        String k = IgnitionCycle.key(29000000L, 1);
        check("chiave: stessa accensione (minuto ±1)", IgnitionCycle.sameIgnition(k, 29000001L, 1), k);
        check("chiave: avvio diverso = accensione nuova", !IgnitionCycle.sameIgnition(k, 29000005L, 1), "");
        check("chiave: accensione dell'auto diversa = nuova", !IgnitionCycle.sameIgnition(k, 29000000L, 2), "");
        check("chiave rovinata: nuova", !IgnitionCycle.sameIgnition("x/y", 1, 0) && !IgnitionCycle.sameIgnition(null, 1, 0)
                && !IgnitionCycle.sameIgnition("123", 123, 0), "");
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
