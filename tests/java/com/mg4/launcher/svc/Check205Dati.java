// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;
import java.util.TreeMap;

/** Prove senza Android (2.0.5, studio dati 4G): protezione dei log, una richiesta al giorno, contatori, letture permesse. */
public final class Check205Dati {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    private static Map<String, Long> m(Object... kv) {
        Map<String, Long> o = new TreeMap<>();
        for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], ((Number) kv[i + 1]).longValue());
        return o;
    }

    public static void main(String[] a) throws Exception {
        // --- righe vere: identiche
        int n = 0;
        for (String l : Files.readAllLines(Paths.get(a[0]), StandardCharsets.UTF_8)) {
            n++;
            eq("riga vera " + n, LogGuard.hide(l), l);
        }
        eq("20 righe vere", n, 20);
        for (String l : new String[]{"assign: 3", "Vincolo: sì", "design = nuovo", "vino: rosso", "token scaduto", "uid 1000", "sign",
                "velocità 12.300000190734863", "latitudine 0,123456789012345", "AppWindowToken{9a token=Token{44c ActivityRecord{1}}}", "invio: 20260102"})
            eq("parola nostra: " + l, LogGuard.hide(l), l);
        // --- codici finti: nascosti
        String[][] finti = {
                {"avnid = ABCDEF0123", "ABCDEF0123"}, {"I/ServicePresenter: avn_id = FINTO-99", "FINTO-99"}, {"token = eyJhbGciFINTO.abc-_1", "eyJhbGciFINTO"},
                {"uid = 7766554", "7766554"}, {"sign = a1b2c3FINTA", "a1b2c3FINTA"}, {"aesClipe, aesKey: CHIAVEFINTA, msg: x", "CHIAVEFINTA"},
                {"{\"imsi\":\"222100000000001\",\"x\":1}", "222100000000001"}, {"ICCID:89390000000000000017", "89390000000000000017"},
                {"java.lang.Exception: imei=350000000000006", "350000000000006"}, {"VIN: LSJFINTO000000001", "LSJFINTO000000001"},
                {"accessToken=\"due parole finte\"", "due parole finte"}, {"access_token: Bearer FINTO123", "FINTO123"}, {"mAvnid=ZZTOP1", "ZZTOP1"},
                {"{\\\"token\\\":\\\"DENTROFINTO\\\"}", "DENTROFINTO"}, {"numero 460011234567890 da solo", "460011234567890"}};
        for (String[] f : finti) {
            String h = LogGuard.hide(f[0]);
            eq("nascosto: " + h, h.contains(f[1]), false);
            eq("  scrive <nascosto>", h.contains(LogGuard.HIDDEN), true);
            long c = LogGuard.count();
            eq("  due volte è uguale", LogGuard.hide(h), h);
            eq("  e non conta due volte", LogGuard.count(), c);
        }
        eq("il resto della riga rimane", LogGuard.hide("aesClipe, aesKey: K1, msg: ciao"), "aesClipe, aesKey: <nascosto>, msg: ciao");
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 60_000; i++) big.append("a_b.c-d").append(i % 7 == 0 ? "\"" : "x");
        long t0 = System.nanoTime();
        LogGuard.hide(big.toString());
        eq("testo enorme e strano sotto i 5 s", (System.nanoTime() - t0) / 1_000_000_000L < 5, true);

        // --- una richiesta al giorno
        eq("mai chiesto", DataDay.decide(20270102, 0), DataDay.ASK);
        eq("già chiesto oggi (secondo avvio, riavvio a metà)", DataDay.decide(20270102, 20270102), DataDay.DONE);
        eq("il giorno dopo", DataDay.decide(20270103, 20270102), DataDay.ASK);
        eq("orologio indietro di un giorno", DataDay.decide(20270101, 20270102), DataDay.DONE);
        eq("orologio indietro a fine anno", DataDay.decide(20261231, 20270102), DataDay.DONE);
        eq("era avanti di anni: riparte da oggi senza chiedere", DataDay.decide(20270102, 20351111), DataDay.RESET);
        eq("orologio non regolato", DataDay.decide(19700101, 0), DataDay.WRONG_CLOCK);
        eq("orologio non regolato dopo una richiesta", DataDay.decide(20100101, 20270102), DataDay.WRONG_CLOCK);

        // --- contatori
        NetCounters c = new NetCounters();
        c.update(20270102, "A", m("eth0", 1000, "wlan0", 50, "lo", 99));
        eq("prima lettura: si parte da qui", c.total("eth0"), 0L);
        c.update(20270102, "A", m("eth0", 1500, "wlan0", 50));
        eq("differenza", c.day(20270102, "eth0"), 500L);
        eq("lo non conta", c.total("lo"), 0L);
        c.update(20270102, "A", m("eth0", 200));
        eq("ripartito da zero nello stesso avvio: niente sottrazione", c.day(20270102, "eth0"), 700L);
        c = NetCounters.load(c.save());
        c.update(20270102, "B", m("eth0", 5000, "wlan0", 70));
        eq("avvio nuovo con valore più alto: è tutto nuovo", c.day(20270102, "eth0"), 5700L);
        eq("wlan0 tornata", c.day(20270102, "wlan0"), 70L);
        c.update(20270102, "B", m("wlan0", 70));
        c.update(20270102, "B", m("eth0", 5100, "wlan0", 70));
        eq("interfaccia sparita e tornata", c.day(20270102, "eth0"), 5800L);
        c.update(20270103, "B", m("eth0", 5400, "wlan0", 70));
        eq("mezzanotte: giorno nuovo", c.day(20270103, "eth0"), 300L);
        eq("mezzanotte: ieri fermo", c.day(20270102, "eth0"), 5800L);
        eq("totale = somma dei giorni", c.total("eth0"), 6100L);
        eq("niente di nuovo: niente da salvare", c.update(20270103, "B", m("eth0", 5400, "wlan0", 70)), false);
        eq("orologio non regolato: non conta adesso", c.update(19700101, "B", m("eth0", 6400)), false);
        c.update(20270103, "B", m("eth0", 6400));
        eq("… e non perde niente dopo", c.day(20270103, "eth0"), 1300L);
        eq("salva e rilegge uguale", NetCounters.load(c.save()).save(), c.save());
        eq("testo rovinato: nessun errore", NetCounters.load("t eth0\nboh\nd 1 2 3\nr eth0 x").total("eth0"), 0L);
        long raw = 6400;
        for (int d = 0; d < 60; d++) c.update(20270201 + d % 28 + (d / 28) * 100, "B", m("eth0", raw += 10));
        eq("al massimo 40 giorni", c.dayCount(), 40);

        // --- solo letture
        eq("getDataEnabled", DataGate.allowed(DataGate.DATA_DESC, 4, 0), true);
        eq("isVehicleActivated", DataGate.allowed(DataGate.VEHICLE_DESC, 3, 0), true);
        eq("expand(2)", DataGate.allowed(DataGate.VEHICLE_DESC, 27, 2), true);
        eq("nessun rifiuto finora", DataGate.refused(), 0);
        eq("setDataEnabled vietato", DataGate.allowed(DataGate.DATA_DESC, 3, 0), false);
        for (int code = 1; code < 90; code++) if (code != 3 && code != 27) {
            if (DataGate.allowed(DataGate.VEHICLE_DESC, code, 0)) eq("servizio dell'auto " + code, true, false);
            if (code != 4 && DataGate.allowed(DataGate.DATA_DESC, code, 0)) eq("impostazioni " + code, true, false);
        }
        for (int s : new int[]{0, 1, 3, 4, 5, 6}) eq("expand(" + s + ") vietato", DataGate.allowed(DataGate.VEHICLE_DESC, 27, s), false);
        eq("altro servizio vietato", DataGate.allowed("com.saicmotor.carapi.tbox.ITboxService", 4, 0), false);
        eq("i rifiuti si contano", DataGate.refused() > 0, true);
        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
