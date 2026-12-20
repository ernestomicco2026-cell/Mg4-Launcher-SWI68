// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** Prove senza Android (2.0.1): controllo.retroAvvio per versione e stazioni di controllo.homeRadio. */
public final class DiagnosticaCheck {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    public static void main(String[] a) {
        long day = 24L * 3600 * 1000, now = 100 * day;
        java.util.function.LongFunction<String> f = t -> "g" + (t / day);
        // eventi di giorni prima, con la versione vecchia (righe senza versione e righe 2.0.0): nessun ✗
        String old = (now - 5 * day) + "|com.saicmotor.hmi.aroundview\n" + RetroAvvioCount.line(now - 2 * day, "cam", "2.0.0");
        RetroAvvioCount.Result r = RetroAvvioCount.count(old, now, "2.0.1", f);
        eq("solo eventi di prima: ok", r.ok, true);
        eq("solo eventi di prima: contati a parte", r.before, 2);
        eq("testo «prima di»", r.text.contains("prima di 2.0.1: 2"), true);
        // un evento della versione in uso: ✗
        r = RetroAvvioCount.count(old + "\n" + RetroAvvioCount.line(now - day, "cam", "2.0.1"), now, "2.0.1", f);
        eq("evento della versione in uso: ✗", r.ok, false);
        eq("uno della versione in uso", r.current, 1);
        // più vecchi di una settimana: ignorati
        r = RetroAvvioCount.count(RetroAvvioCount.line(now - 8 * day, "cam", "2.0.1"), now, "2.0.1", f);
        eq("più di 7 giorni: ignorato", r.ok && r.current == 0 && r.before == 0, true);
        eq("versione non leggibile: conta lo stesso", RetroAvvioCount.count(RetroAvvioCount.line(now, "cam", ""), now, "", f).ok, false);

        int FM = 2, DAB = 4;
        String a1 = StationIdentity.of(FM, 87600, "fm_8760fm", "87.6"), a2 = StationIdentity.of(FM, 87600, "fm_easyrock", "EasyRock");
        eq("FM stessa frequenza, nome RDS nuovo = stessa stazione", StationIdentity.same(a1, a2), true);
        eq("FM frequenze diverse = cambio", StationIdentity.same(a1, StationIdentity.of(FM, 101300, "fm_rds", "RDS")), false);
        String d1 = StationIdentity.of(DAB, 0, "fm_radioone", "Radio One"), d2 = StationIdentity.of(DAB, 0, "dab_d210", "Radio One");
        eq("DAB: arriva l'identificativo = stessa stazione", StationIdentity.same(d1, d2), true);
        eq("DAB: prefisso del paese davanti = stessa stazione", StationIdentity.same(d2, StationIdentity.of(DAB, 0, "dab_e0d210", "Radio One")), true);
        eq("DAB: servizio diverso = cambio", StationIdentity.same(d2, StationIdentity.of(DAB, 0, "dab_c4f1", "Radio Two")), false);
        eq("FM → DAB = cambio", StationIdentity.same(a2, d2), false);
        eq("testo leggibile", StationIdentity.text(a2), "fm_easyrock");
        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
