// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 1.2.3: buffer dei crash di logcat letto PER TEMPO, non per righe.
 * <p>
 * Prima si leggevano le ultime 300/600 righe: dopo un riavvio con tanti crash (per esempio 16 crash del servizio radio)
 * quello che conta, il primo, usciva dalle righe lette. Ora si legge tutto il buffer (è piccolo, sta in memoria) e si
 * tengono le righe da un certo istante in poi. Le righe con la data "01-01" sono di un avvio con l'orologio non ancora
 * impostato: sono di questo avvio del kernel (il buffer non sopravvive a un riavvio completo) e si tengono sempre.
 */
public final class CrashLog {
    private CrashLog() {}

    /** Istante (ms, ora di sistema) dell'avvio del kernel: ora meno il tempo trascorso dall'accensione. */
    public static long bootWall() {
        return System.currentTimeMillis() - SystemClock.elapsedRealtime();
    }

    /** Una riga del buffer con il suo istante (0 = non leggibile, -1 = orologio non impostato "01-01"). */
    public static final class Line {
        public final String text;
        public final long at;

        Line(String text, long at) {
            this.text = text;
            this.at = at;
        }

        public boolean unsetClock() {
            return at == -1;
        }
    }

    /** Solo per le prove: righe al posto di logcat. */
    static volatile List<String> testLines;

    /** Tutto il buffer dei crash (righe "-v time"). Vuoto se non leggibile. */
    public static List<Line> all() {
        List<Line> out = new ArrayList<>();
        List<String> fake = testLines;
        if (fake != null) {
            long last = 0;
            for (String l : fake) {
                long t = parse(l);
                if (t == 0) t = last;
                else last = t;
                out.add(new Line(l, t));
            }
            return out;
        }
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-b", "crash", "-v", "time"});
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"))) {
                String l;
                long last = 0;
                while ((l = r.readLine()) != null) {
                    long t = parse(l);
                    if (t == 0) t = last;   // riga senza ora: vale quella prima
                    else last = t;
                    out.add(new Line(l, t));
                    if (out.size() > 20_000) out.remove(0);
                }
            }
            p.waitFor();
        } catch (Exception e) {
            Diag.error("crash.lettura", e.getClass().getSimpleName());
        }
        return out;
    }

    /** Righe da sinceMs in poi (più quelle con l'orologio non impostato). */
    public static List<Line> since(long sinceMs) {
        List<Line> out = new ArrayList<>();
        for (Line l : all()) if (l.at == -1 || l.at >= sinceMs) out.add(l);
        return out;
    }

    /**
     * Testo da sinceMs in poi, al massimo capBytes: se è troppo lungo si tengono l'inizio (dove c'è il primo crash, che
     * di solito spiega gli altri) e la fine, con una riga che dice quante righe mancano in mezzo.
     */
    public static String text(long sinceMs, int capBytes) {
        return textOf(since(sinceMs), capBytes);
    }

    /** Solo per le prove: ultimo aggiornamento e versione dei pacchetti al posto del PackageManager. */
    static volatile java.util.Map<String, long[]> testUpdates;
    static volatile java.util.Map<String, String> testVersions;

    /**
     * 2.0.3 (correzione, punto 4): come text(), ma sotto ogni arresto una riga che dice se è della versione installata
     * adesso, di una precedente (prima dell'ultimo aggiornamento) o con un'ora non affidabile. In cima un riepilogo;
     * «verifica.crashRecenti» con i conteggi.
     */
    public static String annotated(android.content.Context c, long sinceMs, int capBytes) {
        List<Line> l = since(sinceMs);
        if (l.isEmpty()) {
            Diag.put("verifica.crashRecenti", "✓ nessun arresto nel registro da 10 minuti prima dell'accensione");
            return "";
        }
        long boot = bootWall();
        boolean clockOk = Calendar.getInstance().get(Calendar.YEAR) >= 2025;
        int cur = 0, old = 0, unrel = 0;
        java.util.TreeMap<String, Integer> oldBy = new java.util.TreeMap<>(), curBy = new java.util.TreeMap<>();
        List<Line> out = new ArrayList<>();
        for (Line x : l) {
            out.add(x);
            String pkg = CrashAge.pkgOf(x.text);
            if (pkg == null) continue;
            long upd = 0;
            String ver = null;
            java.util.Map<String, long[]> tu = testUpdates;
            if (tu != null) {
                long[] v = tu.get(pkg);
                upd = v == null ? 0 : v[0];
                java.util.Map<String, String> tv = testVersions;
                ver = tv == null ? null : tv.get(pkg);
            } else if (c != null) {
                try {
                    android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(pkg, 0);
                    upd = pi.lastUpdateTime;
                    ver = pi.versionName;
                } catch (Throwable ignored) {
                }
            }
            CrashAge.Kind k = CrashAge.classify(x.at, upd, boot, clockOk);
            if (k == CrashAge.Kind.OLD) {
                old++;
                oldBy.merge(pkg + (ver == null ? "" : " (ora " + ver + ")"), 1, Integer::sum);
            } else if (k == CrashAge.Kind.UNRELIABLE) unrel++;
            else {
                cur++;
                curBy.merge(pkg, 1, Integer::sum);
            }
            out.add(new Line(CrashAge.note(k, pkg, ver, CrashAge.pidOf(x.text)), x.at));
        }
        StringBuilder head = new StringBuilder();
        head.append("riepilogo: ").append(cur).append(" della versione attuale · ").append(old).append(" di versioni precedenti · ")
                .append(unrel).append(" con ora non affidabile\n");
        if (!oldBy.isEmpty()) {
            head.append("arresti di versioni precedenti (prima dell'ultimo aggiornamento): ");
            boolean first = true;
            for (java.util.Map.Entry<String, Integer> e : oldBy.entrySet()) {
                head.append(first ? "" : ", ").append(e.getKey()).append(" × ").append(e.getValue());
                first = false;
            }
            head.append('\n');
        }
        // 2.0.5 (punto 5): di chi sono; ✗ solo se c'è il launcher
        Diag.put("verifica.crashRecenti", CrashAge.verify(curBy, c == null ? "com.mg4.launcher" : c.getPackageName(), old, unrel));
        return head + textOf(out, capBytes);
    }

    private static String textOf(List<Line> l, int capBytes) {
        if (l.isEmpty()) return "";
        int total = 0;
        for (Line x : l) total += x.text.length() + 1;
        StringBuilder sb = new StringBuilder();
        if (total <= capBytes) {
            for (Line x : l) sb.append(x.text).append('\n');
            return sb.toString();
        }
        int head = capBytes * 6 / 10, tail = capBytes - head, i = 0, used = 0;
        for (; i < l.size() && used + l.get(i).text.length() + 1 <= head; i++) {
            sb.append(l.get(i).text).append('\n');
            used += l.get(i).text.length() + 1;
        }
        int j = l.size(), back = 0;
        while (j > i && back + l.get(j - 1).text.length() + 1 <= tail) back += l.get(--j).text.length() + 1;
        sb.append("… ").append(j - i).append(" righe non riportate (tetto ").append(capBytes / 1000).append(" kB) …\n");
        for (int k = j; k < l.size(); k++) sb.append(l.get(k).text).append('\n');
        return sb.toString();
    }

    private static final java.util.regex.Pattern SYSTEM_SERVER = java.util.regex.Pattern.compile(
            "IN SYSTEM PROCESS|>>> system_server <<<|pid \\d+ \\(system_server\\)|DeadSystemException");

    /**
     * 1.3.0: c'è un crash di system_server (eccezione nel processo di sistema o segnale fatale; 1.3.1 anche
     * DeadSystemException, "il sistema è morto", nelle altre app) da sinceMs in poi (più
     * le righe con l'orologio non impostato)? È l'indizio vero di un riavvio inatteso.
     */
    public static boolean systemServerCrash(long sinceMs) {
        for (Line l : since(sinceMs)) if (SYSTEM_SERVER.matcher(l.text).find()) return true;
        return false;
    }

    /** Istante della riga ("MM-dd HH:mm:ss.SSS …"), -1 se la data è "01-01" (orologio non impostato), 0 se non c'è. */
    public static long parse(String l) {
        if (l == null || l.length() < 18 || l.charAt(2) != '-' || l.charAt(5) != ' ' || l.charAt(8) != ':') return 0;
        try {
            String stamp = l.substring(0, 18);
            Calendar now = Calendar.getInstance();
            if (stamp.startsWith("01-01") && now.get(Calendar.MONTH) != Calendar.JANUARY) return -1;
            SimpleDateFormat f = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);
            f.setTimeZone(TimeZone.getDefault());
            Calendar s = Calendar.getInstance();
            s.setTime(f.parse(stamp));
            s.set(Calendar.YEAR, now.get(Calendar.YEAR));
            // un crash di dicembre letto a gennaio è dell'anno prima
            if (s.getTimeInMillis() > now.getTimeInMillis() + 86_400_000L) s.add(Calendar.YEAR, -1);
            return s.getTimeInMillis();
        } catch (Exception e) {
            return 0;
        }
    }
}
