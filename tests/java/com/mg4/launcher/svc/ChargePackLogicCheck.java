// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** 1.4.4 (punto 8B): pacchetti dell'animazione di ricarica per colore e cerchio. */
public class ChargePackLogicCheck {
    static int fails;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        String c = "arctic-white";
        check("aero17: cartella e nomi di oggi", ChargePackLogic.packKey(c, "aero17").equals(c)
                && ChargePackLogic.clipName(c, "aero17", true, "loop").equals("carica-arctic-white-giorno-loop.mp4"), "");
        check("nero16: cartella colore-cerchio", ChargePackLogic.packKey(c, "nero16").equals("arctic-white-nero16"), "");
        check("nero16: suffisso -nero16", ChargePackLogic.clipName(c, "nero16", false, "sgancio").equals("carica-arctic-white-notte-sgancio-nero16.mp4"), "");
        check("cerchio sconosciuto = aero17", ChargePackLogic.norm("boh").equals("aero17") && ChargePackLogic.packKey(c, null).equals(c), "");
        check("estrazione: clip giusta del cerchio", ChargePackLogic.accept("carica-arctic-white-giorno-aggancio-luxury18.mp4", c, "luxury18"), "");
        check("estrazione: altro cerchio scartato", !ChargePackLogic.accept("carica-arctic-white-giorno-aggancio-nero16.mp4", c, "luxury18"), "");
        check("estrazione: altro colore scartato", !ChargePackLogic.accept("carica-black-pearl-giorno-aggancio-luxury18.mp4", c, "luxury18"), "");
        check("estrazione: aero17 non prende le clip con cerchio", ChargePackLogic.accept("carica-arctic-white-giorno-loop.mp4", c, "aero17")
                && !ChargePackLogic.accept("carica-arctic-white-giorno-loop-xpower18.mp4", c, "aero17"), "");
        check("estrazione: percorsi strani scartati", !ChargePackLogic.accept("../carica-arctic-white-giorno-loop.mp4", c, "aero17")
                && !ChargePackLogic.accept("carica-arctic-white-giorno-loop.txt", c, "aero17"), "");
        String[] p1 = ChargePackLogic.jsonPath("aero17", "Arctic White"), p2 = ChargePackLogic.jsonPath("xpower18", "Arctic White");
        check("json: aero17 in colori, gli altri in cerchi/<cerchio>", p1.length == 2 && p1[0].equals("colori") && p2.length == 3
                && p2[0].equals("cerchi") && p2[1].equals("xpower18") && p2[2].equals("Arctic White"), "");
        check("scelta: cerchio completo", "nero16".equals(ChargePackLogic.choose("nero16", true, true)), "");
        check("scelta: ripiego aero17 già scaricato", "aero17".equals(ChargePackLogic.choose("nero16", false, true)), "");
        check("scelta: niente animazione", ChargePackLogic.choose("nero16", false, false) == null, "");
        java.util.Set<String> k1 = ChargePackLogic.keep(c, "nero16", false), k2 = ChargePackLogic.keep(c, "nero16", true);
        check("si tiene il ripiego finché serve", k1.contains("arctic-white-nero16") && k1.contains(c) && k1.contains("arctic-white-nero16.zip.part"), "" + k1);
        check("poi solo il pacchetto in uso", k2.contains("arctic-white-nero16") && !k2.contains(c) && k2.contains("prova"), "" + k2);
        check("log", ChargePackLogic.logText(c, "nero16", "aero17", false).equals("arctic-white-nero16 · da scaricare · ripiego aero17")
                && ChargePackLogic.logText(c, "nero16", "nero16", false).equals("arctic-white-nero16 · presente"), "");
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
