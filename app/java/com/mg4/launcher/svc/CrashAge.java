// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 2.0.3 (correzione, punto 4): un arresto nel registro di sistema è della versione installata adesso o di una
 * precedente? Il registro tiene anche gli arresti di prima di un aggiornamento (es. MG4 Radio 0.1.7 comparsa accanto
 * alla 0.1.10). Si confronta l'ora dell'arresto con l'ultimo aggiornamento del pacchetto; con l'orologio non ancora
 * regolato si decide solo se l'aggiornamento è di prima dell'accensione, altrimenti «ora non affidabile».
 * Senza Android: provata da tests/test_203.py.
 */
public final class CrashAge {
    private CrashAge() {}

    public enum Kind { CURRENT, OLD, UNRELIABLE }

    private static final Pattern JAVA = Pattern.compile("Process: ([A-Za-z0-9_.:]+), PID: (\\d+)");
    private static final Pattern NATIVE = Pattern.compile("pid: (\\d+), tid: \\d+, name: .*>>> ([A-Za-z0-9_.:]+) <<<");

    /** Pacchetto (senza «:processo») della riga che lo dice, null se la riga non lo dice. */
    public static String pkgOf(String line) {
        if (line == null) return null;
        Matcher m = JAVA.matcher(line);
        String p = null;
        if (m.find()) p = m.group(1);
        else {
            m = NATIVE.matcher(line);
            if (m.find()) p = m.group(2);
        }
        if (p == null) return null;
        int i = p.indexOf(':');
        return i > 0 ? p.substring(0, i) : p;
    }

    /** PID della riga, -1 se non c'è. */
    public static int pidOf(String line) {
        if (line == null) return -1;
        Matcher m = JAVA.matcher(line);
        if (m.find()) return Integer.parseInt(m.group(2));
        m = NATIVE.matcher(line);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    /**
     * crashAt: ora dell'arresto (ms; -1 orologio non impostato «01-01», 0 non leggibile). updateAt: ultimo aggiornamento
     * del pacchetto (ms, 0 sconosciuto). bootWall: ora dell'accensione (ms). clockOk: l'orologio adesso è regolato.
     */
    public static Kind classify(long crashAt, long updateAt, long bootWall, boolean clockOk) {
        if (updateAt <= 0) return crashAt > 0 && clockOk ? Kind.CURRENT : Kind.UNRELIABLE;
        boolean timeOk = clockOk && crashAt > 0 && crashAt >= bootWall - 60_000L;
        if (!timeOk) {
            // l'arresto è di questo avvio (il registro non passa un riavvio completo): se l'aggiornamento è di prima
            // dell'accensione, l'arresto è per forza della versione attuale
            return clockOk && updateAt < bootWall ? Kind.CURRENT : Kind.UNRELIABLE;
        }
        return crashAt < updateAt ? Kind.OLD : Kind.CURRENT;
    }

    /** Riga da mettere sotto l'arresto. */
    public static String note(Kind k, String pkg, String version, int pid) {
        String v = pkg + (version == null ? "" : " " + version);
        switch (k) {
            case OLD:
                return "    ↳ arresto di una versione precedente: prima dell'aggiornamento a " + v;
            case UNRELIABLE:
                return "    ↳ ora non affidabile (orologio non ancora regolato): non si sa se è prima o dopo l'aggiornamento a " + v
                        + (pid > 0 ? " · PID " + pid : "");
            default:
                return "    ↳ versione attuale: " + v;
        }
    }
}
