// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.DropBoxManager;
import android.os.SystemClock;

import java.io.File;
import java.io.FileInputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 1.3.7: «CAUSA SECONDO ANDROID». Dopo un riavvio inatteso si legge quello che Android stesso ha salvato: le voci del
 * DropBoxManager (permessi READ_LOGS e PACKAGE_USAGE_STATS, concessi alla firma platform) e, se leggibili,
 * /proc/last_kmsg e /sys/fs/pstore/*. Solo testo tecnico: righe con nomi, reti, posizioni o rubrica si tolgono, gli
 * indirizzi MAC restano con le ultime 4 cifre, i testi tra virgolette si tolgono. Al massimo 80 righe utili.
 * <p>
 * Ripiego: ogni lettura è chiusa in try/catch e limitata (64 kB per voce, 3 s in tutto); se non si legge niente la
 * sezione lo dice, con il motivo per ogni fonte.
 */
public final class CausaAndroid {
    static final String[] TAGS = {"SYSTEM_LAST_KMSG", "SYSTEM_RESTART", "SYSTEM_TOMBSTONE", "system_server_crash",
            "system_server_watchdog", "system_app_anr", "SYSTEM_BOOT"};
    /** Voci che da sole dicono che Android si è fermato (per la classificazione). */
    static final String[] HARD = {"SYSTEM_RESTART", "system_server_crash", "system_server_watchdog"};
    static final int MAX_LINES = 260;   // 1.3.9 (punto 5): 200 righe del kernel più il resto
    static final int KMSG_LINES = 200;
    static final int ENTRY_MAX = 64 * 1024;
    static final long TIME_MAX_MS = 3000;

    private static final Pattern USEFUL = Pattern.compile("(?i)(panic|oops|watchdog|wdt|bug:|unable to handle|pc is at|lr is at"
            + "|call trace|backtrace|reboot|restart|reset|shutdown|thermal|oom|low ?memory|lowmemorykiller|killed process"
            + "|fatal|exception|signal \\d+|abort|crash|died|hung|hang|timeout|power|voltage|brown|rcu_|deadlock|sysrq"
            + "|boot.?reason|subject:|process:|build:|cause|error)");
    private static final Pattern PRIVATE = Pattern.compile("(?i)(ssid|bssid|name\\s*[=:]|device_name|friendly|contact|phonebook"
            + "|pbap|latitude|longitude|\\blat\\b|\\blon\\b|location|gps|nmea|account|email|@[a-z0-9-]+\\.[a-z]|imei|imsi|iccid|msisdn"
            + "|phone ?number|caller|\\+\\d{6,})");
    private static final Pattern MAC = Pattern.compile("(?i)\\b([0-9a-f]{2}[:-]){5}([0-9a-f]{2})\\b");
    private static final Pattern VIN = Pattern.compile("\\b[A-HJ-NPR-Z0-9]{17}\\b");

    /** Per le prove: fonte finta delle voci del DropBox (null = quella vera). */
    interface Source {
        List<Entry> entries(long sinceMs);
    }

    static volatile Source testSource;
    static volatile String[] testFiles;

    static final class Entry {
        final String tag;
        final long at;
        final String text;

        Entry(String tag, long at, String text) {
            this.tag = tag;
            this.at = at;
            this.text = text;
        }
    }

    private CausaAndroid() {}

    /** Voci del DropBox dal momento dato (vuoto se non si leggono). Esito della lettura in {@code note}. */
    static List<Entry> dropbox(Context c, long sinceMs, StringBuilder note) {
        Source s = testSource;
        if (s != null) {
            List<Entry> l = s.entries(sinceMs);
            note.append("DropBox: ").append(l.size()).append(l.size() == 1 ? " voce" : " voci");
            return l;
        }
        List<Entry> out = new ArrayList<>();
        long t0 = SystemClock.elapsedRealtime();
        DropBoxManager db;
        try {
            db = c == null ? null : (DropBoxManager) c.getSystemService(Context.DROPBOX_SERVICE);
        } catch (Throwable e) {
            note.append("DropBox: non disponibile (").append(e.getClass().getSimpleName()).append(')');
            return out;
        }
        if (db == null) {
            note.append("DropBox: non disponibile");
            return out;
        }
        String err = null;
        for (String tag : TAGS) {
            long t = sinceMs;
            for (int n = 0; n < 6 && SystemClock.elapsedRealtime() - t0 < TIME_MAX_MS; n++) {
                DropBoxManager.Entry e = null;
                try {
                    e = db.getNextEntry(tag, t);
                    if (e == null) break;
                    t = e.getTimeMillis();
                    String txt = e.getText(ENTRY_MAX);
                    out.add(new Entry(tag, t, txt == null ? "(voce senza testo, " + tag + ")" : txt));
                } catch (Throwable x) {
                    err = x.getClass().getSimpleName();
                    break;
                } finally {
                    if (e != null) e.close();
                }
            }
        }
        note.append("DropBox: ").append(out.size()).append(out.size() == 1 ? " voce" : " voci");
        if (out.isEmpty() && err == null) note.append(" (nessuna voce o permesso negato)");
        if (err != null) note.append(" (errore ").append(err).append(')');
        return out;
    }

    /** 1.4.0 (punto 9): voci del DropBox che dicono che un programma si è chiuso (crash nativo o Java). */
    static final String[] CRASH_TAGS = {"SYSTEM_TOMBSTONE", "system_server_crash", "system_app_crash", "data_app_crash",
            "system_app_native_crash", "data_app_native_crash"};
    private static final Pattern TOMB_NAME = Pattern.compile(">>> ([^ <]+) <<<"), PROCESS = Pattern.compile("(?m)^Process: ([^\\s]+)");

    /** Per le prove: voci finte dei crash (null = DropBox vero). */
    static volatile Source testCrashSource;

    /** «riavvio.crash: vpud ×3, …» con i programmi chiusi nei 10 minuti prima di endMs (tombstone e DropBox). */
    static String crashSummary(Context c, long endMs) {
        long from = endMs - 10 * 60_000L;
        java.util.Map<String, Integer> n = new java.util.TreeMap<>();
        try {
            List<Entry> l;
            Source ts = testCrashSource;
            if (ts != null) l = ts.entries(from);
            else {
                l = new ArrayList<>();
                DropBoxManager db = c == null ? null : (DropBoxManager) c.getSystemService(Context.DROPBOX_SERVICE);
                long t0 = SystemClock.elapsedRealtime();
                if (db != null) for (String tag : CRASH_TAGS) {
                    long t = from;
                    for (int k = 0; k < 30 && SystemClock.elapsedRealtime() - t0 < TIME_MAX_MS; k++) {
                        DropBoxManager.Entry e = null;
                        try {
                            e = db.getNextEntry(tag, t);
                            if (e == null) break;
                            t = e.getTimeMillis();
                            String txt = e.getText(4096);
                            l.add(new Entry(tag, t, txt == null ? "" : txt));
                        } catch (Throwable x) {
                            break;
                        } finally {
                            if (e != null) e.close();
                        }
                    }
                }
            }
            for (Entry e : l) {
                if (e.at < from || e.at > endMs + 60_000L) continue;
                String name;
                if ("system_server_crash".equals(e.tag)) name = "system_server";
                else {
                    java.util.regex.Matcher m = TOMB_NAME.matcher(e.text);
                    java.util.regex.Matcher p = PROCESS.matcher(e.text);
                    name = m.find() ? m.group(1) : p.find() ? p.group(1) : e.tag;
                }
                name = tech(name, 80);
                Integer v = n.get(name);
                n.put(name, v == null ? 1 : v + 1);
            }
        } catch (Throwable e) {
            return "riavvio.crash: non letto (" + e.getClass().getSimpleName() + ")";
        }
        if (n.isEmpty()) return "riavvio.crash: nessun programma chiuso nei 10 minuti prima del riavvio";
        StringBuilder b = new StringBuilder("riavvio.crash: ");
        for (java.util.Map.Entry<String, Integer> e : n.entrySet())
            b.append(b.length() > 15 ? ", " : "").append(e.getKey()).append(" ×").append(e.getValue());
        return b.append(" (negli ultimi 10 minuti prima del riavvio)").toString();
    }

    /** true se il DropBox ha una voce che dice che Android si è fermato (riavvio di system_server o watchdog). */
    public static String hardIndicator(Context c, long sinceMs) {
        try {
            for (Entry e : dropbox(c, sinceMs, new StringBuilder())) {
                for (String h : HARD) if (h.equals(e.tag)) return h;
                if ("SYSTEM_LAST_KMSG".equals(e.tag) && Pattern.compile("(?i)kernel panic|watchdog bark|wdog").matcher(e.text).find())
                    return "SYSTEM_LAST_KMSG (panic del kernel)";
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Per il Controllo funzioni: cosa si riesce a leggere adesso (mai un'eccezione). */
    public static String check(Context c) {
        StringBuilder note = new StringBuilder();
        try {
            List<Entry> l = dropbox(c, CrashLog.bootWall() - 10 * 60_000L, note);
            int boot = 0;
            for (Entry e : l) if ("SYSTEM_BOOT".equals(e.tag)) boot++;
            note.append(boot > 0 ? " (avvio di questa accensione visto: DropBox leggibile)" : "");
            for (String f : kernelFiles()) {
                String t = readFile(f);
                note.append(" · ").append(f).append(t == null ? " non leggibile" : t.isEmpty() ? " vuoto" : " leggibile");
            }
        } catch (Throwable e) {
            note.append(" errore ").append(e.getClass().getSimpleName());
        }
        String r = note.toString();
        Diag.put("scatola.causeAndroid", r);
        return r;
    }

    /** Sezione per il rapporto "riavvio-inatteso". Mai un'eccezione: nel caso peggiore dice che non ha letto niente. */
    public static String section(Context c, long sinceMs) {
        return section(c, sinceMs, 0);
    }

    /**
     * 1.3.8 (punto 1): nei rapporti della 1.3.7 dopo un riavvio completo le voci di DropBox erano quelle di un avvio di
     * PRIMA (esempio cf283f5a: riavvio alle 13:02, voci delle 12:59): Android aggiunge le voci del nuovo avvio qualche
     * secondo dopo, quando il rapporto è già pronto. Con endMs (ultima riga della scatola) le voci più vecchie di un
     * minuto prima della fine si segnano «avvio precedente»; la rilettura dopo 2 minuti è in {@link #reread}.
     */
    public static String section(Context c, long sinceMs, long endMs) {
        StringBuilder sb = new StringBuilder("===== CAUSA SECONDO ANDROID =====\n");
        try {
            StringBuilder note = new StringBuilder();
            List<String> lines = new ArrayList<>();
            SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US);
            for (Entry e : dropbox(c, sinceMs, note)) {
                boolean kmsg = "SYSTEM_LAST_KMSG".equals(e.tag), tomb = "SYSTEM_TOMBSTONE".equals(e.tag);
                // 1.3.9 (punto 5): del registro del kernel le ultime 200 righe utili; del tombstone anche il processo e
                // l'«Abort message» completi (nella 1.3.8 la riga «pid: … name: …» la toglieva il filtro dei dati personali)
                List<String> useful = tomb ? tombstone(e.text) : useful(e.text, kmsg ? KMSG_LINES : 12);
                if (useful.isEmpty()) continue;
                boolean noClock = f.format(new Date(e.at)).startsWith("01/01")
                        && java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) != java.util.Calendar.JANUARY;
                boolean older = !noClock && endMs > 0 && e.at > 0 && e.at < endMs - 60_000L;
                lines.add("[" + e.tag + " " + f.format(new Date(e.at)) + (older ? " · avvio precedente, non questo riavvio"
                        : noClock ? " · orologio non ancora impostato" : "") + "]");
                lines.addAll(useful);
            }
            String[] files = testFiles != null ? testFiles : kernelFiles();
            for (String path : files) {
                String txt = readFile(path);
                note.append(" · ").append(path).append(": ").append(txt == null ? "non leggibile" : txt.isEmpty() ? "vuoto" : "letto");
                if (txt == null || txt.isEmpty()) continue;
                List<String> useful = useful(txt, 20);
                if (useful.isEmpty()) continue;
                lines.add("[" + path + "]");
                lines.addAll(useful);
            }
            sb.append("fonti: ").append(note).append('\n');
            // 1.4.0 (punto 9): riassunto dei programmi chiusi negli ultimi 10 minuti prima del riavvio
            String crash = crashSummary(c, endMs > 0 ? endMs : System.currentTimeMillis());
            sb.append(crash).append('\n');
            Diag.put("riavvio.crash", crash.substring(crash.indexOf(':') + 2));
            // 1.3.9: il motivo dell'avvio c'è sempre (anche solo per dire che non si legge), ma non conta come contenuto
            sb.append(bootProps()).append('\n');
            if (lines.isEmpty()) {
                sb.append("niente di leggibile: Android non ha salvato niente sul riavvio, oppure non lo lascia leggere\n");
            } else {
                int from = Math.max(0, lines.size() - MAX_LINES);
                if (from > 0) sb.append("(").append(from).append(" righe più vecchie tolte)\n");
                for (int i = from; i < lines.size(); i++) sb.append(lines.get(i)).append('\n');
            }
        } catch (Throwable e) {
            sb.append("lettura non riuscita (").append(e.getClass().getSimpleName()).append(")\n");
        }
        return sb.toString();
    }

    /**
     * 1.3.8 (punto 1): rilettura di DropBox 2 minuti dopo l'avvio, solo le voci arrivate dopo la fine dell'avvio
     * precedente (endMs - 1 minuto): una riga scatola.causaRiletta con i tag e le prime righe utili (al massimo 12).
     */
    public static String reread(Context c, long endMs) {
        StringBuilder note = new StringBuilder();
        StringBuilder out = new StringBuilder();
        int n = 0, shown = 0;
        try {
            SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US);
            for (Entry e : dropbox(c, endMs - 60_000L, note)) {
                n++;
                out.append(out.length() == 0 ? "" : " | ").append(e.tag).append(' ').append(f.format(new Date(e.at)));
                for (String u : useful(e.text, 6)) {
                    if (shown >= 12) break;
                    out.append(" · ").append(u);
                    shown++;
                }
            }
        } catch (Throwable e) {
            out.append("lettura non riuscita (").append(e.getClass().getSimpleName()).append(')');
        }
        String r = n == 0 && out.length() == 0 ? "nessuna voce nuova di DropBox dopo la fine dell'avvio precedente" + note
                : (n == 1 ? "1 voce" : n + " voci") + " dopo la fine dell'avvio precedente: " + out;
        Diag.put("scatola.causaRiletta", r);
        return r;
    }

    /**
     * Proprietà di sistema sul motivo dell'avvio (solo i valori tecnici). 1.3.9 (punto 5): nei log della 1.3.8 SELinux
     * nega al launcher (platform_app) proprio queste proprietà: avc denied su system_boot_reason_prop (sys.boot.reason),
     * bootloader_boot_reason_prop (ro.boot.bootreason) e last_boot_reason_prop (persist.sys.boot.reason). Esistono, ma
     * tornano vuote: si scrive che non sono leggibili e si prova la riga del kernel /proc/cmdline (solo androidboot.*reason
     * e androidboot.mode, niente numeri di serie).
     */
    static final String[] BOOT_KEYS = {"ro.boot.bootreason", "sys.boot.reason", "sys.boot.reason.last", "persist.sys.boot.reason",
            "persist.sys.boot.reason.history", "ro.boot.reboot_reason", "ro.boot.mode", "sys.powerctl"};
    /** Per le prove: proprietà e cmdline finte (null = vere). */
    static volatile java.util.function.Function<String, String> testProp;
    static volatile String testCmdline;

    static String bootProps() {
        StringBuilder sb = new StringBuilder();
        for (String k : BOOT_KEYS) {
            String v = prop(k);
            if (v != null && !v.isEmpty()) sb.append(sb.length() == 0 ? "motivo dell'avvio: " : " · ").append(k).append('=').append(clean(v.replace('\n', ' ')));
        }
        String cmd = testCmdline != null ? testCmdline : readFile("/proc/cmdline");
        StringBuilder kc = new StringBuilder();
        if (cmd != null) for (String w : cmd.trim().split("\\s+")) {
            if (w.startsWith("androidboot.") && (w.contains("reason") || w.startsWith("androidboot.mode="))) kc.append(kc.length() == 0 ? "" : " ").append(clean(w));
        }
        // 1.4.0 (punto 9): sulle auto viste le proprietà sono sempre vuote: una sola riga, senza l'elenco delle chiavi
        if (sb.length() == 0 && kc.length() == 0) return "motivo dell'avvio: non salvato dal sistema";
        if (sb.length() == 0) return "motivo dell'avvio: " + kc + " (da /proc/cmdline)";
        if (kc.length() > 0) sb.append(" · /proc/cmdline: ").append(kc);
        return sb.toString();
    }

    /**
     * 1.3.9 (punto 5): righe utili di un tombstone. Si tengono sempre «Build fingerprint» no (solo «ABI»), la riga
     * «pid: …, tid: …, name: …  >>> processo <<<», «signal …» e l'«Abort message» completo, più le prime righe del
     * backtrace; MAC e telaio si coprono come nelle altre righe.
     */
    static List<String> tombstone(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        int bt = 0;
        boolean inBt = false;
        for (String raw : text.split("\n")) {
            String l = raw.trim();
            if (l.isEmpty()) continue;
            if (l.startsWith("pid:") && l.contains(">>>")) out.add(tech(l, 300));
            else if (l.startsWith("Abort message:")) out.add(tech(l, 600));
            else if (l.startsWith("signal ") || l.startsWith("ABI:") || l.startsWith("Cause:")) out.add(tech(l, 240));
            else if (l.startsWith("backtrace:")) {
                inBt = true;
                out.add("backtrace:");
            } else if (inBt && l.startsWith("#") && bt < 8) {
                out.add(tech(l, 240));
                bt++;
            } else if (inBt && !l.startsWith("#")) inBt = false;
        }
        return out;
    }

    /** Testo tecnico: senza il filtro delle parole (che toglie «name:»), ma con MAC e telaio coperti e lunghezza massima. */
    static String tech(String l, int max) {
        java.util.regex.Matcher m = MAC.matcher(l);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String mac = m.group().replace("-", ":");
            m.appendReplacement(sb, "xx:xx:xx:xx:" + mac.substring(mac.length() - 5));
        }
        m.appendTail(sb);
        String c = VIN.matcher(sb.toString()).replaceAll("[VIN]");
        return c.length() > max ? c.substring(0, max) + "…" : c;
    }

    private static String prop(String k) {
        java.util.function.Function<String, String> tp = testProp;
        if (tp != null) return tp.apply(k);
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return (String) sp.getMethod("get", String.class).invoke(null, k);
        } catch (Throwable e) {
            return null;
        }
    }

    static String[] kernelFiles() {
        List<String> l = new ArrayList<>();
        l.add("/proc/last_kmsg");
        try {
            File[] p = new File("/sys/fs/pstore").listFiles();
            if (p != null) for (File x : p) if (x.isFile()) l.add(x.getPath());
            if (p == null || p.length == 0) l.add("/sys/fs/pstore");
        } catch (Throwable e) {
            l.add("/sys/fs/pstore");
        }
        return l.toArray(new String[0]);
    }

    /** Coda del file (al massimo 64 kB); null se non si legge, "" se vuoto o cartella. */
    static String readFile(String path) {
        File f = new File(path);
        try {
            if (f.isDirectory()) return "";
            if (!f.canRead()) return null;
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] b = new byte[ENTRY_MAX];
                int n = 0, r;
                // i file del kernel spesso dicono lunghezza 0: si legge a blocchi e si tiene la coda
                byte[] chunk = new byte[8192];
                java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
                while ((r = in.read(chunk)) > 0) {
                    all.write(chunk, 0, r);
                    if (all.size() > 4 * ENTRY_MAX) break;
                }
                byte[] a = all.toByteArray();
                n = Math.min(a.length, ENTRY_MAX);
                System.arraycopy(a, a.length - n, b, 0, n);
                return new String(b, 0, n, "UTF-8").replace("\0", "");
            }
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * Righe utili di un testo: quelle con parole tecniche del riavvio (panic, watchdog, crash, reset, oom…) più le ultime
     * {@code tail}, sempre ripulite dai dati personali.
     */
    static List<String> useful(String text, int tail) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String[] all = text.split("\n");
        int keepFrom = Math.max(0, all.length - tail);
        for (int i = 0; i < all.length; i++) {
            String l = all[i].trim();
            if (l.isEmpty()) continue;
            if (i < keepFrom && !USEFUL.matcher(l).find()) continue;
            String c = clean(l);
            if (c != null) out.add(c);
        }
        // niente doppioni di fila (i kernel ripetono la stessa riga)
        List<String> dedup = new ArrayList<>();
        for (String l : out) if (dedup.isEmpty() || !dedup.get(dedup.size() - 1).equals(l)) dedup.add(l);
        return dedup;
    }

    /** Toglie i dati personali; null se la riga intera è da togliere. */
    static String clean(String l) {
        if (l == null) return null;
        if (PRIVATE.matcher(l).find()) return null;
        String c = l.replaceAll("\"[^\"]*\"", "\"…\"").replaceAll("'[^']{3,}'", "'…'");
        java.util.regex.Matcher m = MAC.matcher(c);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String mac = m.group().replace("-", ":");
            m.appendReplacement(sb, "xx:xx:xx:xx:" + mac.substring(mac.length() - 5));
        }
        m.appendTail(sb);
        c = VIN.matcher(sb.toString()).replaceAll("[VIN]");
        return c.length() > 240 ? c.substring(0, 240) + "…" : c;
    }
}
