// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 1.2.3: SCATOLA NERA. Scrive di continuo gli ultimi eventi in due file da 64 kB che si alternano, nella memoria del
 * launcher leggibile anche prima dello sblocco (device protected). All'avvio dopo capisce se il sistema si era
 * riavviato da solo e, in quel caso, manda un log "riavvio-inatteso" con le ultime righe di prima.
 * <p>
 * Cosa entra: le righe di Diag (eventi ed errori), marcia/velocità a 10 km/h/READY/accensione quando cambiano, l'app
 * davanti quando cambia (solo il pacchetto), le chiamate del launcher al servizio radio (dalla 1.3.0 solo quando cambia
 * qualcosa, più un riassunto ogni 60 s). Niente dati personali: i testi tra virgolette (titoli, nomi) si
 * tolgono, niente posizione né nomi di telefoni.
 * <p>
 * Come si riconosce un riavvio: all'avvio si scrive una riga "### sistema" con l'identità del sistema (boot_id del
 * kernel e pid di zygote, il processo padre del launcher, che cambia anche con un riavvio "morbido" in cui muore solo
 * system_server). La decisione all'avvio dopo è in {@link #decide}: dalla 1.3.0 "riavvio inatteso" (e il rapporto
 * automatico) solo con un indizio vero, altrimenti "fine non registrata".
 */
public final class BlackBox {
    private static final int FILE_MAX = 64 * 1024;
    private static final int FLUSH_LINES = 20;
    /**
     * 1.3.4: righe sul file dopo al massimo 1 s (prima 2 s) e portate sul disco (fsync) al massimo ogni 5 s. In un
     * riavvio completo del kernel quello che è solo nella memoria del sistema si perde: prima poteva mancare l'ultimo
     * mezzo minuto e la scatola sembrava "vuota" (ultima riga molto prima del riavvio).
     */
    private static final long FLUSH_MS = 1000;
    static final long SYNC_EVERY_MS = 5000;
    private static long lastSync;
    private static final int LINE_MAX = 300;
    private static final String FINE = "### fine normale";
    private static final String SYS = "### sistema ";

    public static final String END_NORMAL = "normale", END_CRASH = "riavvio inatteso", END_LAUNCHER = "solo il launcher",
            END_UNKNOWN = "non so", END_UNREGISTERED = "non so (fine non registrata)";
    private static final String RIPRESA = "### ripresa";

    private static final ConcurrentLinkedQueue<String> QUEUE = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger QUEUED = new AtomicInteger();
    private static final AtomicBoolean SCHEDULED = new AtomicBoolean();
    private static volatile Handler bg;
    private static volatile File dir;
    private static volatile String cur = "a";
    private static volatile long curSize;
    private static volatile String writeError;
    private static volatile long written;
    /** Avvio precedente: motivo della fine, ora dell'ultima riga, ultime righe. */
    private static volatile String prevEnd = END_UNKNOWN, prevWhen = "", prevDetail = "";
    private static volatile List<String> prevTail = new ArrayList<>();
    /** Stato dell'auto nell'ultima riga "auto:" dell'avvio precedente (per l'intestazione del rapporto). */
    private static volatile String prevCar = "";
    /** 1.3.7: quanto prima della fine era stata scritta l'ultima riga dell'auto. */
    private static volatile String prevCarAge = "";
    /** 1.3.7: quando è stato preparato il rapporto (si può mandare in un avvio dopo). */
    private static final String PREPARED = "rapporto preparato: ";
    /**
     * 1.3.0: dopo "fine normale" non si scrive più (Android può andare avanti ancora qualche secondo e le righe dopo
     * facevano sembrare la fine un riavvio): si contano soltanto, fino alla ripresa o al prossimo avvio.
     */
    private static volatile boolean ended;
    private static final AtomicInteger AFTER_END = new AtomicInteger();
    private static Context app;

    private BlackBox() {}

    // ---- scrittura ---------------------------------------------------------------------------------

    /** Una riga (dalla Diag e dagli altri). Mai bloccante: va in coda e la scrive il thread della scatola. */
    public static void line(String text) {
        if (text == null) return;
        if (ended) {
            AFTER_END.incrementAndGet();
            return;
        }
        String t = clean(text);
        String stamp = new SimpleDateFormat("dd/MM HH:mm:ss.SSS", Locale.US).format(new Date());
        QUEUE.add(stamp + " +" + (SystemClock.elapsedRealtime() / 1000) + "s  " + t);
        // prima che la scatola parta si tengono al massimo 600 righe
        if (QUEUED.incrementAndGet() > 600 && bg == null) {
            QUEUE.poll();
            QUEUED.decrementAndGet();
        }
        Handler h = bg;
        if (h == null) return;
        if (t.startsWith("auto: ") && t.contains("accensione 0")) h.post(FLUSH_SYNC);   // 1.3.4: auto spenta → sul disco subito
        else if (QUEUED.get() >= FLUSH_LINES) h.post(FLUSH);
        else if (SCHEDULED.compareAndSet(false, true)) h.postDelayed(FLUSH, FLUSH_MS);
    }

    /** Toglie i testi tra virgolette (titoli dei brani, nomi) e accorcia le righe troppo lunghe. */
    static String clean(String s) {
        String t = s.replace('\n', ' ').replace("\0", "").replaceAll("\"[^\"]*\"", "\"…\"").replaceAll("“[^”]*”", "“…”");
        return t.length() > LINE_MAX ? t.substring(0, LINE_MAX) + "…" : t;
    }

    private static final Runnable FLUSH = BlackBox::flush;
    private static final Runnable FLUSH_SYNC = () -> {
        flush();
        sync();
    };

    private static synchronized void flush() {
        SCHEDULED.set(false);
        if (dir == null) return;
        StringBuilder sb = new StringBuilder();
        String l;
        while ((l = QUEUE.poll()) != null) {
            QUEUED.decrementAndGet();
            sb.append(l).append('\n');
        }
        if (sb.length() == 0) return;
        write(sb.toString());
        if (SystemClock.elapsedRealtime() - lastSync >= SYNC_EVERY_MS) sync();   // 1.3.4
    }

    /** Porta sul disco quello che è stato scritto (alla fine normale: se poi manca la corrente resta). */
    private static void sync() {
        File d = dir;
        if (d == null) return;
        lastSync = SystemClock.elapsedRealtime();
        try (FileOutputStream o = new FileOutputStream(new File(d, cur + ".txt"), true)) {
            o.getFD().sync();
        } catch (Throwable ignored) {
        }
    }

    private static void write(String text) {
        try {
            byte[] b = text.getBytes("UTF-8");
            if (curSize + b.length > FILE_MAX) {
                cur = "a".equals(cur) ? "b" : "a";
                curSize = 0;
                try (FileOutputStream o = new FileOutputStream(new File(dir, cur + ".txt"), false)) {
                    o.write(b);
                }
            } else {
                try (FileOutputStream o = new FileOutputStream(new File(dir, cur + ".txt"), true)) {
                    o.write(b);
                }
            }
            curSize += b.length;
            written += b.length;
            writeError = null;
        } catch (Throwable e) {
            // la scatola non deve mai fermare il launcher
            writeError = e.getClass().getSimpleName();
        }
    }

    // ---- avvio ------------------------------------------------------------------------------------

    private static final AtomicBoolean STARTED = new AtomicBoolean();

    /** Una volta per processo (servizio di accessibilità, BootWatcher, MainActivity): anche prima dello sblocco. */
    public static void start(Context c) {
        if (!STARTED.compareAndSet(false, true)) return;
        app = c.getApplicationContext();
        HandlerThread t = new HandlerThread("mg4-scatola");
        t.start();
        Handler h = new Handler(t.getLooper());
        h.post(() -> {
            try {
                Context de = app.createDeviceProtectedStorageContext();
                File d = new File(de.getFilesDir(), "scatola");
                if (!d.isDirectory() && !d.mkdirs()) throw new java.io.IOException("cartella non creata");
                dir = d;
                readPrevious();
                // si riprende dal file più recente
                File a = new File(d, "a.txt"), b = new File(d, "b.txt");
                cur = b.exists() && (!a.exists() || b.lastModified() > a.lastModified()) ? "b" : "a";
                File f = new File(d, cur + ".txt");
                repair(f);
                curSize = f.exists() ? f.length() : 0;
                write(SYS + "boot=" + bootId() + " zygote=" + parentPid() + " · launcher partito "
                        + (SystemClock.elapsedRealtime() / 1000) + " s dopo l'avvio di Android · "
                        + new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(new Date()) + "\n");
            } catch (Throwable e) {
                writeError = e.getClass().getSimpleName();
            }
            bg = h;
            flush();
            Diag.put("scatola.avvioPrecedente", prevEnd + (prevWhen.isEmpty() ? "" : " · ultima riga " + prevWhen)
                    + (prevDetail.isEmpty() ? "" : " · " + prevDetail));
        });
        registerEnds(app);
    }

    /**
     * 1.3.0: un file tagliato da uno spegnimento brusco può finire con byte a zero (il sistema aveva già allungato il
     * file ma non scritto i dati). Si riscrive solo la parte di testo, così nei file e nei log non ci sono caratteri NUL.
     */
    private static void repair(File f) {
        if (f == null || !f.exists() || f.length() == 0) return;
        try {
            byte[] b = new byte[(int) Math.min(f.length(), FILE_MAX * 2L)];
            int n = 0, r;
            try (FileInputStream in = new FileInputStream(f)) {
                while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            }
            int keep = 0;
            boolean nul = false;
            for (int i = 0; i < n; i++) {
                if (b[i] == 0) {
                    nul = true;
                    break;
                }
                if (b[i] == '\n') keep = i + 1;
            }
            if (!nul) return;
            try (FileOutputStream o = new FileOutputStream(f, false)) {
                o.write(b, 0, keep);
            }
        } catch (Throwable e) {
            writeError = e.getClass().getSimpleName();
        }
    }

    /** Spegnimento (anche riavvio a mano) e schermo spento con l'auto spenta in P: fine normale. */
    private static void registerEnds(Context c) {
        try {
            c.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context x, Intent i) {
                    String a = i.getAction();
                    if (Intent.ACTION_SHUTDOWN.equals(a)) {
                        endNow("spegnimento di Android");
                    } else if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                        if (SafetyPause.carOffParked()) endNow("schermo spento, auto spenta in P");
                        else line("schermo spento (auto non spenta: non è una fine)");
                    } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                        int skipped = AFTER_END.getAndSet(0);
                        boolean was = ended;
                        ended = false;
                        line(RIPRESA + ": schermo acceso" + (was ? " (dopo la fine: " + skipped + " righe non scritte)" : ""));
                    }
                }
            }, filter());
        } catch (Throwable e) {
            Diag.error("scatola", "ricevitore: " + e.getClass().getSimpleName());
        }
    }

    private static IntentFilter filter() {
        IntentFilter f = new IntentFilter(Intent.ACTION_SHUTDOWN);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        return f;
    }

    /**
     * Fine normale: la scrive il thread della scatola (mai quello dell'interfaccia); chi chiama aspetta al massimo 1 s,
     * perché allo spegnimento non c'è tempo.
     */
    static void endNow(String why) {
        if (ended) return;
        // 1.3.7: l'ultima riga dell'auto anche allo spegnimento (prima, se non era cambiato niente, l'ultima poteva
        // essere di molti minuti prima)
        String car = SafetyPause.snapshot();
        if (car != null) line(car + " (allo spegnimento)");
        line(FINE + " (" + why + ") uptime " + (SystemClock.elapsedRealtime() / 1000) + " s");
        ended = true;
        AFTER_END.set(0);
        Handler h = bg;
        if (h == null) return;
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        h.postAtFrontOfQueue(() -> {
            flush();
            sync();
            done.countDown();
        });
        try {
            done.await(1, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
    }

    // ---- avvio precedente ------------------------------------------------------------------------

    private static void readPrevious() {
        List<String> lines = new ArrayList<>();
        File a = new File(dir, "a.txt"), b = new File(dir, "b.txt");
        File first = a, second = b;
        if (a.exists() && b.exists() && a.lastModified() > b.lastModified()) {
            first = b;
            second = a;
        }
        readInto(first, lines);
        readInto(second, lines);
        if (lines.isEmpty()) {
            prevEnd = END_UNKNOWN;
            prevDetail = "scatola nera vuota (prima volta)";
            return;
        }
        decide(lines, bootId(), parentPid());
        int from = Math.max(0, lines.size() - 300);
        prevTail = new ArrayList<>(lines.subList(from, lines.size()));
        if (END_CRASH.equals(prevEnd)) preparePending(lines, from);
    }

    /**
     * 1.3.0: come è finito l'avvio precedente.
     * <ul>
     *   <li>"fine normale" nell'ultimo tratto (dopo l'ultima riga "### sistema" e l'ultima "### ripresa"), anche con
     *   righe dopo → normale;</li>
     *   <li>stessa identità del sistema → è ripartito solo il launcher;</li>
     *   <li>riavvio inatteso SOLO con un indizio vero: crash di system_server (o DeadSystemException) nel buffer dei
     *   crash, oppure (1.3.1) auto in marcia nell'ultima riga "auto:": marcia diversa da P o velocità sopra 0. Un'auto in
     *   P e ferma che si spegne (anche con READY 1, per esempio subito dopo una pausa di Android Auto) non è un indizio;
     *   neanche i dati dell'auto "non validi" dopo l'ultima riga "auto:" (l'auto si stava spegnendo);</li>
     *   <li>altrimenti "fine non registrata": nessun invio automatico, resta solo nella diagnostica.</li>
     * </ul>
     */
    static void decide(List<String> lines, String bootNow, String zygoteNow) {
        String last = lines.get(lines.size() - 1);
        int lastSys = -1, lastRes = -1, lastFine = -1;
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.contains(SYS)) lastSys = i;
            else if (l.contains(RIPRESA)) lastRes = i;
            else if (l.contains(FINE)) lastFine = i;
        }
        String sys = lastSys >= 0 ? lines.get(lastSys) : null;
        String car = "", carWhen = "";
        boolean invalidAfter = false;
        for (int i = Math.max(0, lastSys + 1); i < lines.size(); i++) {
            // 1.3.7: solo le righe dell'auto scritte da SafetyPause ("+Ns  auto: marcia …"). Prima contava anche
            // "sicurezza.pausa = … all'auto: marcia D → P": un'auto parcheggiata sembrava "in marcia D" (374adadf 07/12)
            int k = carLineStart(lines.get(i));
            if (k >= 0) {
                car = lines.get(i).substring(k + 6);
                carWhen = when(lines.get(i));
                invalidAfter = false;
            } else if (lines.get(i).contains("(valido false)")) {
                // 1.3.1 (decisione di Ernesto): dati dell'auto "non validi" dopo l'ultima riga dell'auto = si stava
                // spegnendo, non è un indizio (restano il crash di system_server e la DeadSystemException)
                invalidAfter = true;
            }
        }
        prevCar = car;
        prevWhen = when(last);
        prevCarAge = ageText(carWhen, prevWhen);
        boolean sameSystem = sys != null && sys.contains("boot=" + bootNow + " zygote=" + zygoteNow);
        if (lastFine > Math.max(lastSys, lastRes)) {
            String f = lines.get(lastFine);
            prevEnd = END_NORMAL;
            prevDetail = f.substring(f.indexOf(FINE) + FINE.length()).trim();
            prevWhen = when(f);
            return;
        }
        if (sameSystem) {
            prevEnd = END_LAUNCHER;
            prevDetail = "sistema rimasto acceso, è ripartito solo il launcher";
            return;
        }
        long end = parseWhen(prevWhen);
        boolean ssCrash = CrashLog.systemServerCrash(end > 0 ? end - 10 * 60_000L : CrashLog.bootWall() - 15 * 60_000L);
        boolean moving = !invalidAfter && carMoving(car);
        boolean kernel = sys != null && !sys.contains("boot=" + bootNow);
        // 1.3.7: terzo indizio, quello che Android stesso ha salvato (riavvio di system_server, watchdog, panic)
        String android = ssCrash || moving ? null : androidHint(end > 0 ? end - 10 * 60_000L : CrashLog.bootWall() - 15 * 60_000L);
        if (ssCrash || moving || android != null) {
            prevEnd = END_CRASH;
            prevDetail = (kernel ? "riavvio completo (kernel)" : "riavvio del sistema Android (kernel rimasto acceso)")
                    + " · indizio: " + (ssCrash ? "crash di system_server" : moving ? "auto in marcia nell'ultima riga"
                    : "Android ha registrato " + android);
        } else {
            prevEnd = END_UNREGISTERED;
            prevDetail = "non so: nessuna \"fine normale\" e nessun indizio di crash ("
                    + (car.isEmpty() ? "stato dell'auto non letto" : invalidAfter || !gearValid(car)
                    ? "dati dell'auto non validi: si stava spegnendo" : "auto in P e ferma") + ")";
        }
    }

    /** 1.3.7: posizione di "auto: marcia " solo se la riga è una riga dell'auto ("… +Ns  auto: marcia …"), altrimenti -1. */
    static int carLineStart(String l) {
        int k = l == null ? -1 : l.indexOf("s  auto: marcia ");
        if (k < 0) return -1;
        int p = l.lastIndexOf(" +", k);
        if (p < 0) return -1;
        for (int i = p + 2; i < k; i++) if (!Character.isDigit(l.charAt(i))) return -1;
        return k + 3;
    }

    /** 1.3.7: "riga di 12 min prima della fine" (vuoto se le ore non si leggono). */
    static String ageText(String carWhen, String endWhen) {
        long a = parseWhen(carWhen), b = parseWhen(endWhen);
        if (a <= 0 || b <= 0 || b < a) return "";
        long s = (b - a) / 1000;
        return s < 60 ? "riga di " + s + " s prima della fine" : "riga di " + (s / 60) + " min prima della fine";
    }

    /** 1.3.7: per le prove si può sostituire; di serie chiede al DropBox di Android (null = nessun indizio). */
    static volatile java.util.function.LongFunction<String> androidHintFn;

    private static String androidHint(long sinceMs) {
        try {
            java.util.function.LongFunction<String> f = androidHintFn;
            return f != null ? f.apply(sinceMs) : CausaAndroid.hardIndicator(app, sinceMs);
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * 1.3.1: "marcia D · velocità 60 km/h · READY 1 · accensione 2" → true con marcia R, N o D, o con la velocità sopra
     * 0 e la marcia letta. In P e ferma non è un indizio, anche con READY 1. Dati dell'auto non validi (marcia -1, 0,
     * "non letta", "?": l'auto si sta spegnendo) non sono un indizio.
     * <p>
     * Le righe "… (valido false)" dopo l'ultima riga dell'auto si contano in {@link #decide} come spegnimento (decisione
     * di Ernesto, 1.3.1, anche se compaiono pure in marcia).
     */
    static boolean carMoving(String car) {
        if (car == null || car.isEmpty() || !gearValid(car)) return false;
        java.util.regex.Matcher g = java.util.regex.Pattern.compile("marcia (\\S+)").matcher(car);
        java.util.regex.Matcher v = java.util.regex.Pattern.compile("velocità (\\d+)").matcher(car);
        boolean notP = g.find() && ("R".equals(g.group(1)) || "N".equals(g.group(1)) || "D".equals(g.group(1)));
        boolean speed = v.find() && Integer.parseInt(v.group(1)) > 0;
        return notP || speed;
    }

    /** Marcia letta davvero (P, R, N, D o "tra due marce"); -1, 0, "non letta" o "?" = dati dell'auto non validi. */
    static boolean gearValid(String car) {
        java.util.regex.Matcher g = java.util.regex.Pattern.compile("marcia (\\S+)").matcher(car == null ? "" : car);
        if (!g.find()) return false;
        String x = g.group(1);
        return "P".equals(x) || "R".equals(x) || "N".equals(x) || "D".equals(x) || "tra".equals(x);
    }

    /** Auto accesa (READY 1 o accensione 2/3): solo per l'intestazione del rapporto. */
    static boolean carOn(String car) {
        if (car == null || car.isEmpty()) return false;
        return car.contains("READY 1") || car.contains("accensione 2") || car.contains("accensione 3");
    }

    /** Ora all'inizio di una riga della scatola ("dd/MM HH:mm:ss.SSS"), vuota se la riga non ce l'ha. */
    private static String when(String l) {
        if (l == null || l.length() < 18 || l.charAt(2) != '/' || l.charAt(5) != ' ') return "";
        return l.substring(0, 18);
    }

    private static void readInto(File f, List<String> out) {
        if (f == null || !f.exists()) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
            String l;
            while ((l = r.readLine()) != null) {
                // byte a zero lasciati da uno spegnimento brusco: si tolgono (1.3.0)
                if (l.indexOf('\0') >= 0) l = l.replace("\0", "");
                if (!l.trim().isEmpty()) out.add(l);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Rapporto "riavvio-inatteso" pronto in un file: si manda appena c'è rete e l'utente è sbloccato. */
    private static void preparePending(List<String> lines, int from) {
        StringBuilder sb = new StringBuilder();
        sb.append("RIAVVIO INATTESO DELL'INFOTAINMENT\n");
        sb.append("motivo: ").append(prevDetail).append('\n');
        sb.append("ultima riga della scatola: ").append(prevWhen.isEmpty() ? "—" : prevWhen).append('\n');
        sb.append("auto nell'ultima riga: ").append(prevCar.isEmpty() ? "stato non letto"
                : (carOn(prevCar) ? "ACCESA · " : "spenta · ") + prevCar + (prevCarAge.isEmpty() ? "" : " (" + prevCarAge + ")"))
                .append('\n');
        sb.append("questo avvio: ").append(SystemClock.elapsedRealtime() / 1000).append(" s dopo l'avvio di Android\n");
        sb.append(PREPARED).append(new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date()))
                .append(" (all'avvio subito dopo il riavvio)\n\n");
        sb.append("===== SCATOLA NERA (avvio precedente, ultime ").append(lines.size() - from).append(" righe) =====\n");
        for (int i = from; i < lines.size(); i++) sb.append(lines.get(i)).append('\n');
        // crash intorno alla fine (riavvio "morbido": il buffer è rimasto); senza ora leggibile, da 15 minuti prima
        long end = parseWhen(prevWhen);
        long since = end > 0 ? end - 10 * 60_000L : CrashLog.bootWall() - 15 * 60_000L;
        String crash = CrashLog.text(since, 150_000);
        sb.append("\n===== CRASH DAL ").append(new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(since)))
                .append(" =====\n").append(crash.isEmpty() ? "nessuno (buffer vuoto: riavvio completo)\n" : crash);
        // 1.3.7: quello che Android ha salvato sul riavvio (DropBox, last_kmsg, pstore), solo testo tecnico
        sb.append('\n').append(CausaAndroid.section(app, Math.min(since, CrashLog.bootWall() - 2 * 60_000L), end));
        // 1.3.8 (punto 1): Android scrive le voci del nuovo avvio poco dopo: si rilegge a 2 minuti dall'avvio (una riga)
        if (end > 0 && bg != null) {
            long wait = Math.max(5_000L, 120_000L - SystemClock.elapsedRealtime());
            bg.postDelayed(() -> CausaAndroid.reread(app, end), wait);
        }
        try (FileOutputStream o = new FileOutputStream(new File(dir, "riavvio-inatteso.txt"), false)) {
            o.write(sb.toString().getBytes("UTF-8"));
        } catch (Throwable e) {
            writeError = e.getClass().getSimpleName();
        }
    }

    static long parseWhen(String w) {
        try {
            // 1.3.7: "01/01" = orologio non ancora impostato all'avvio (non è il 1° gennaio)
            if (w != null && w.startsWith("01/01") && java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) != java.util.Calendar.JANUARY)
                return 0;
            SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm:ss.SSS", Locale.US);
            java.util.Calendar now = java.util.Calendar.getInstance(), s = java.util.Calendar.getInstance();
            s.setTime(f.parse(w));
            s.set(java.util.Calendar.YEAR, now.get(java.util.Calendar.YEAR));
            if (s.getTimeInMillis() > now.getTimeInMillis() + 86_400_000L) s.add(java.util.Calendar.YEAR, -1);
            return s.getTimeInMillis();
        } catch (Throwable e) {
            return 0;
        }
    }

    static final String CURRENT_DIAG = "===== DIAGNOSTICA DELL'AVVIO IN CORSO (non di quello finito con il riavvio: "
            + "la riga «scatola.avvioPrecedente» qui sotto parla dell'avvio appena prima di questo) =====";

    private static File pendingFile() {
        return dir == null ? null : new File(dir, "riavvio-inatteso.txt");
    }

    /** true se c'è un rapporto di riavvio inatteso non ancora mandato. */
    public static boolean pending() {
        File f = pendingFile();
        return f != null && f.exists();
    }

    private static String readPending() {
        File f = pendingFile();
        if (f == null || !f.exists()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) Math.min(f.length(), 400_000)];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return new String(b, 0, n, "UTF-8").replace("\0", "");
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * Dopo lo sblocco, con il ponte dei log pronto: se "Invio log" è acceso manda il rapporto (nome
     * "&lt;ora&gt;-riavvio-inatteso.txt"); se è spento lo tiene pronto per il prossimo invio a mano.
     */
    public static void sendPendingIfAllowed(Context c) {
        Handler h = bg;
        if (h == null) return;
        h.post(() -> {
            String body = readPending();
            if (body == null) return;
            if (!LogUploader.enabled(c)) {
                Diag.put("scatola.riavvio", "rapporto pronto: \"Invio log\" spento, si aggiunge al prossimo invio a mano");
                return;
            }
            // 1.3.7: la diagnostica in fondo è dell'avvio IN CORSO (il rapporto può essere stato preparato prima): lo si
            // scrive, così "avvio precedente: normale" lì sotto non contraddice il motivo in cima
            LogUploader.sendReport("riavvio-inatteso", body + "\n\n" + CURRENT_DIAG + "\n" + Diag.buildLog(c), r -> {
                boolean done = r == LogUploader.ICON_SENT || r == LogUploader.ICON_QUEUED || r == LogUploader.ICON_RETRY;
                Diag.put("scatola.riavvio", done ? "rapporto del riavvio inatteso " + (r == LogUploader.ICON_SENT ? "inviato" : "in coda")
                        : "rapporto non inviato (" + r + "), riprovo più tardi");
                if (done) {
                    File f = pendingFile();
                    if (f != null) //noinspection ResultOfMethodCallIgnored
                        f.delete();
                }
            });
        });
    }

    /**
     * Per un invio a mano con "Invio log" spento: il rapporto pronto (una volta sola, poi si toglie), altrimenti null.
     */
    public static String takePendingForManualLog() {
        String body = readPending();
        if (body == null) return null;
        File f = pendingFile();
        if (f != null) //noinspection ResultOfMethodCallIgnored
            f.delete();
        return body;
    }

    // ---- per diagnostica e Controllo funzioni ---------------------------------------------------------

    /** Sezione "Avvio precedente": motivo, ora dell'ultima riga e ultime 60 righe. */
    public static String previousSection() {
        StringBuilder sb = new StringBuilder();
        sb.append("fine: ").append(prevEnd).append(prevDetail.isEmpty() ? "" : " (" + prevDetail + ")").append('\n');
        sb.append("ultima riga: ").append(prevWhen.isEmpty() ? "—" : prevWhen).append('\n');
        if (!prevCar.isEmpty()) sb.append("auto nell'ultima riga: ").append(prevCar).append('\n');
        List<String> t = prevTail;
        int from = Math.max(0, t.size() - 60);
        for (int i = from; i < t.size(); i++) sb.append(t.get(i)).append('\n');
        return sb.toString();
    }

    public static String prevEnd() {
        return prevEnd;
    }

    public static String prevWhen() {
        return prevWhen;
    }

    /** Errore dell'ultima scrittura (null = scrive). */
    public static String writeError() {
        return dir == null && STARTED.get() ? (writeError == null ? "non ancora pronta" : writeError) : writeError;
    }

    /** Dimensione dei due file (byte). */
    public static long size() {
        File d = dir;
        if (d == null) return 0;
        return new File(d, "a.txt").length() + new File(d, "b.txt").length();
    }

    public static long writtenThisRun() {
        return written;
    }

    // ---- chiamate alla radio (righe uguali di seguito raggruppate) ------------------------------------

    private static final java.util.Map<Integer, Boolean> RADIO_LAST = new java.util.HashMap<>();
    private static final java.util.TreeSet<Integer> RADIO_CODES = new java.util.TreeSet<>();
    private static int radioOk;
    private static long radioSince;
    static final long RADIO_SUMMARY_MS = 60_000;
    static final long RADIO_SLOW_MS = 500;

    private static final Object RADIO_LOCK = new Object();

    /**
     * Dalla Rpc: una chiamata al servizio radio. 1.3.0: una riga solo quando cambia qualcosa (codice nuovo, esito
     * diverso dall'ultima volta, errore, più di 500 ms); il resto diventa un riassunto ogni 60 s
     * ("radio: 180 chiamate ok in 60 s"). Prima i codici letti ogni secondo riempivano la scatola in un minuto.
     */
    public static void radio(int code, boolean ok, long ms) {
        long now = SystemClock.elapsedRealtime();
        String summary = null, single = null;
        synchronized (RADIO_LOCK) {   // lucchetto suo: la chiamata alla radio non aspetta mai la scrittura del file
            if (radioSince == 0) radioSince = now;
            Boolean before = RADIO_LAST.put(code, ok);
            if (before == null || before != ok || !ok || ms > RADIO_SLOW_MS) {
                single = "radio: codice " + code + " " + (ok ? "ok" : "errore") + " · " + ms + " ms"
                        + (before == null ? " (primo)" : before != ok ? " (esito cambiato)" : ms > RADIO_SLOW_MS ? " (lenta)" : "");
            } else {
                radioOk++;
                RADIO_CODES.add(code);
            }
            if (now - radioSince >= RADIO_SUMMARY_MS) {
                if (radioOk > 0) {
                    // 1.3.4: riga radio.chiamate con il conto al minuto (prima "radio: N chiamate ok in 60 s")
                    long perMin = radioOk * 60_000L / Math.max(1, now - radioSince);
                    summary = perMin + " al minuto (" + radioOk + " in " + ((now - radioSince) / 1000) + " s) · codici " + RADIO_CODES;
                }
                radioOk = 0;
                RADIO_CODES.clear();
                radioSince = now;
            }
        }
        if (single != null) line(single);
        if (summary != null) Diag.put("radio.chiamate", summary);
    }

    // ---- app davanti ------------------------------------------------------------------------------------

    private static volatile String lastTop = "";

    /** App davanti (solo il nome del pacchetto), quando cambia. */
    public static void foreground(String pkg) {
        foreground(pkg, null);
    }

    /**
     * 1.3.4: come sopra, con il nome della finestra per le finestre di sistema (solo classe, titolo da un elenco noto
     * e tipo, mai il contenuto). Per la SystemUI si scrive anche quando cambia solo la finestra.
     */
    public static void foreground(String pkg, String window) {
        if (pkg == null) return;
        String key = window == null ? pkg : pkg + " · " + window;
        if (key.equals(lastTop) || window == null && pkg.equals(lastTop)) return;
        boolean samePkg = lastTop.equals(pkg) || lastTop.startsWith(pkg + " · ");
        lastTop = key;
        line("davanti: " + key);
        if (!samePkg) RadioRepair.noteForeground(pkg);
    }

    // ---- identità del sistema -------------------------------------------------------------------------

    private static volatile String bootIdCache;

    /** 1.3.4: identità di questa accensione (boot id del kernel), letta una volta; "" se non si legge. */
    public static String bootIdNow() {
        String b = bootIdCache;
        if (b == null) {
            try {
                b = bootId();
            } catch (Throwable e) {
                b = "";
            }
            if (b == null) b = "";
            bootIdCache = b;
        }
        return b;
    }

    static String bootId() {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream("/proc/sys/kernel/random/boot_id"), "UTF-8"))) {
            String s = r.readLine();
            return s == null ? "?" : s.trim().length() > 8 ? s.trim().substring(0, 8) : s.trim();
        } catch (Throwable e) {
            return "?";
        }
    }

    /** Pid del processo padre (zygote): cambia anche quando riparte solo system_server (riavvio "morbido"). */
    static String parentPid() {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream("/proc/self/stat"), "UTF-8"))) {
            String s = r.readLine();
            if (s == null) return "?";
            String rest = s.substring(s.lastIndexOf(')') + 2);
            return rest.split(" ")[1];
        } catch (Throwable e) {
            return "?";
        }
    }

    /** Per le prove: svuota lo stato statico. */
    static synchronized void resetForTest() {
        STARTED.set(false);
        bg = null;
        dir = null;
        QUEUE.clear();
        QUEUED.set(0);
        prevEnd = END_UNKNOWN;
        prevWhen = "";
        prevDetail = "";
        prevTail = new ArrayList<>();
        prevCar = "";
        prevCarAge = "";
        androidHintFn = null;
        ended = false;
        AFTER_END.set(0);
        synchronized (RADIO_LOCK) {
            RADIO_LAST.clear();
            RADIO_CODES.clear();
            radioOk = 0;
            radioSince = 0;
        }
        lastTop = "";
    }
}
