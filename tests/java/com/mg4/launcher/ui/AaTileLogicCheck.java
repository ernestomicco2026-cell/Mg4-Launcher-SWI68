// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/** 1.4.4 (punto 4): Android Auto nel riquadro mappe solo tramite MG4 Link. */
public class AaTileLogicCheck {
    static int fails;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        check("MG4 Link, voce accesa, Android Auto: riquadro", AaTileLogic.use(true, true, true, false), "");
        check("CarPlay: scheda della musica", !AaTileLogic.use(true, true, false, false), "");
        check("voce spenta: musica", !AaTileLogic.use(false, true, true, false), "");
        check("MG4 Link assente: musica", !AaTileLogic.use(true, false, true, false), "");
        AaTileLogic L = new AaTileLogic();
        check("primo fallimento: un nuovo tentativo", L.failed() == AaTileLogic.RETRY && !L.gaveUp(), "");
        check("secondo: si rinuncia (musica)", L.failed() == AaTileLogic.GIVE_UP && L.gaveUp(), "");
        check("dopo la rinuncia niente riquadro", !AaTileLogic.use(true, true, true, L.gaveUp()), "");
        check("altri fallimenti: resta rinuncia", L.failed() == AaTileLogic.GIVE_UP, "");
        L.phoneConnected();
        check("telefono ricollegato: si riprova da capo", !L.gaveUp() && L.fails() == 0 && L.failed() == AaTileLogic.RETRY, "");
        L.pictureOk();
        check("immagine arrivata: conteggio azzerato", L.fails() == 0 && L.failed() == AaTileLogic.RETRY, "");
        String[] r;
        r = AaTileLogic.migrate(null, "launcher", false, false, true);
        check("migrazione: launcher con MG4 Link = acceso", r[0].equals("acceso") && r[1].equals("acceso"), r[0]);
        r = AaTileLogic.migrate(null, "launcher", false, false, false);
        check("migrazione: launcher senza MG4 Link = spento", r[0].equals("spento") && r[1].equals("spento"), r[0]);
        r = AaTileLogic.migrate(null, "mg4link", false, false, true);
        check("migrazione: mg4link = acceso", r[0].equals("acceso"), r[0]);
        r = AaTileLogic.migrate(null, "spento", false, false, true);
        check("migrazione: spento scelto resta spento", r[0].equals("spento") && r[1].equals("spento"), r[0]);
        r = AaTileLogic.migrate(null, null, false, false, true);
        check("mai scelto: acceso di serie, non salvato", r[0].equals("acceso") && r[1].isEmpty(), r[0]);
        r = AaTileLogic.migrate(null, null, false, true, false);
        check("prova vecchia accesa senza MG4 Link: spento", r[0].equals("spento"), r[0]);
        r = AaTileLogic.migrate("spento", "launcher", true, true, true);
        check("spento salvato resta agli aggiornamenti", r[0].equals("spento") && r[1].isEmpty(), r[0]);
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
