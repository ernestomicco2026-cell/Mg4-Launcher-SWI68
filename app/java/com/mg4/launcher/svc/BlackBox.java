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
 * davanti quando cambia (solo il pacchetto), le chiamate del launcher al servizio radio (codice, esito, millisecondi;
 * quelle uguali di seguito diventano una riga "×N"). Niente dati personali: i testi tra virgolette (titoli, nomi) si
 * tolgono, niente posizione né nomi di telefoni.
 * <p>
 * Come si riconosce un riavvio: all'avvio si scrive una riga "### sistema" con l'identità del sistema (boot_id del
 * kernel e pid di zygote, il processo padre del launcher, che cambia anche con un riavvio "morbido" in cui muore solo
 * system_server). Se all'avvio dopo l'identità è diversa e l'ultima riga non è "### fine normale" → riavvio inatteso.
 * Se l'identità è la stessa è ripartito solo il launcher (crash o aggiornamento): non è un riavvio dell'infotainment.
 */
public final class BlackBox {
    private static final int FILE_MAX = 64 * 1024;
    private static final int FLUSH_LINES = 20;
    private static final long FLUSH_MS = 2000;
    private static final int LINE_MAX = 300;
    private static final String FINE = "### fine normale";
    private static final String SYS = "### sistema ";

    public static final String END_NORMAL = "normale", END_CRASH = "riavvio inatteso", END_LAUNCHER = "solo il launcher",
            END_UNKNOWN = "non so";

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
    private static Context app;

    private BlackBox() {}

    // ---- scrittura ---------------------------------------------------------------------------------

    /** Una riga (dalla Diag e dagli altri). Mai bloccante: va in coda e la scrive il thread della scatola. */
    public static void line(String text) {
        if (text == null) return;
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
        if (QUEUED.get() >= FLUSH_LINES) h.post(FLUSH);
        else if (SCHEDULED.compareAndSet(false, true)) h.postDelayed(FLUSH, FLUSH_MS);
    }

    /** Toglie i testi tra virgolette (titoli dei brani, nomi) e accorcia le righe troppo lunghe. */
    static String clean(String s) {
        String t = s.replace('\n', ' ').replaceAll("\"[^\"]*\"", "\"…\"").replaceAll("“[^”]*”", "“…”");
        return t.length() > LINE_MAX ? t.substring(0, LINE_MAX) + "…" : t;
    }

    private static final Runnable FLUSH = BlackBox::flush;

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
                        line("### ripresa: schermo acceso");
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
        line(FINE + " (" + why + ") uptime " + (SystemClock.elapsedRealtime() / 1000) + " s");
        Handler h = bg;
        if (h == null) return;
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        h.postAtFrontOfQueue(() -> {
            flush();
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
        String last = lines.get(lines.size() - 1);
        String sys = null;
        for (int i = lines.size() - 1; i >= 0; i--) {
            if (lines.get(i).startsWith(SYS)) {
                sys = lines.get(i);
                break;
            }
        }
        prevWhen = last.length() >= 18 ? last.substring(0, 18) : "";
        String idNow = "boot=" + bootId() + " zygote=" + parentPid();
        boolean sameSystem = sys != null && sys.contains(idNow);
        if (last.contains(FINE)) {
            prevEnd = END_NORMAL;
            prevDetail = last.substring(last.indexOf(FINE) + FINE.length()).trim();
        } else if (sameSystem) {
            prevEnd = END_LAUNCHER;
            prevDetail = "sistema rimasto acceso, è ripartito solo il launcher";
        } else if (sys == null && SystemClock.elapsedRealtime() > 5 * 60_000L) {
            prevEnd = END_UNKNOWN;
            prevDetail = "identità del sistema non scritta";
        } else if (sys != null && !sys.contains("boot=" + bootId()) && longOff(prevWhen)) {
            // riavvio completo ma il sistema è rimasto spento a lungo: di solito è l'auto spenta senza avviso, non un crash
            prevEnd = END_UNKNOWN;
            prevDetail = "sistema rimasto spento più di 5 minuti (spegnimento senza avviso?)";
        } else {
            prevEnd = END_CRASH;
            boolean kernel = sys != null && !sys.contains("boot=" + bootId());
            prevDetail = kernel ? "riavvio completo (kernel)" : "riavvio del sistema Android (system_server, kernel rimasto acceso)";
        }
        int from = Math.max(0, lines.size() - 300);
        prevTail = new ArrayList<>(lines.subList(from, lines.size()));
        if (END_CRASH.equals(prevEnd)) preparePending(lines, from);
    }

    /** true se tra l'ultima riga scritta e l'avvio del kernel di adesso sono passati più di 5 minuti. */
    private static boolean longOff(String when) {
        long last = parseWhen(when);
        return last > 0 && CrashLog.bootWall() - last > 5 * 60_000L;
    }

    private static void readInto(File f, List<String> out) {
        if (f == null || !f.exists()) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
            String l;
            while ((l = r.readLine()) != null) if (!l.isEmpty()) out.add(l);
        } catch (Throwable ignored) {
        }
    }

    /** Rapporto "riavvio-inatteso" pronto in un file: si manda appena c'è rete e l'utente è sbloccato. */
    private static void preparePending(List<String> lines, int from) {
        StringBuilder sb = new StringBuilder();
        sb.append("RIAVVIO INATTESO DELL'INFOTAINMENT\n");
        sb.append("motivo: ").append(prevDetail).append('\n');
        sb.append("ultima riga della scatola: ").append(prevWhen).append('\n');
        sb.append("questo avvio: ").append(SystemClock.elapsedRealtime() / 1000).append(" s dopo l'avvio di Android\n\n");
        sb.append("===== SCATOLA NERA (avvio precedente, ultime ").append(lines.size() - from).append(" righe) =====\n");
        for (int i = from; i < lines.size(); i++) sb.append(lines.get(i)).append('\n');
        // crash intorno alla fine (riavvio "morbido": il buffer è rimasto); senza ora leggibile, da 15 minuti prima
        long end = parseWhen(prevWhen);
        long since = end > 0 ? end - 10 * 60_000L : CrashLog.bootWall() - 15 * 60_000L;
        String crash = CrashLog.text(since, 150_000);
        sb.append("\n===== CRASH DAL ").append(new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(since)))
                .append(" =====\n").append(crash.isEmpty() ? "nessuno (buffer vuoto: riavvio completo)\n" : crash);
        try (FileOutputStream o = new FileOutputStream(new File(dir, "riavvio-inatteso.txt"), false)) {
            o.write(sb.toString().getBytes("UTF-8"));
        } catch (Throwable e) {
            writeError = e.getClass().getSimpleName();
        }
    }

    private static long parseWhen(String w) {
        try {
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
            return new String(b, 0, n, "UTF-8");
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
            LogUploader.sendReport("riavvio-inatteso", body + "\n\n" + Diag.buildLog(c), r -> {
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

    private static String radioKey;
    private static int radioCount;
    private static long radioFirst;

    private static final Object RADIO_LOCK = new Object();

    /** Dalla Rpc: una chiamata al servizio radio (codice, esito, millisecondi). */
    public static void radio(int code, boolean ok, long ms) {
        String key = "radio: codice " + code + " " + (ok ? "ok" : "errore");
        long now = SystemClock.elapsedRealtime();
        synchronized (RADIO_LOCK) {   // lucchetto suo: la chiamata alla radio non aspetta mai la scrittura del file
            if (key.equals(radioKey) && now - radioFirst < 30_000) {
                radioCount++;
                return;
            }
            if (radioKey != null && radioCount > 1) line(radioKey + " ×" + radioCount + " (ripetuta)");
            radioKey = key;
            radioCount = 1;
            radioFirst = now;
        }
        line(key + " · " + ms + " ms");
    }

    // ---- app davanti ------------------------------------------------------------------------------------

    private static volatile String lastTop = "";

    /** App davanti (solo il nome del pacchetto), quando cambia. */
    public static void foreground(String pkg) {
        if (pkg == null || pkg.equals(lastTop)) return;
        lastTop = pkg;
        line("davanti: " + pkg);
        RadioRepair.noteForeground(pkg);
    }

    // ---- identità del sistema -------------------------------------------------------------------------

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
        synchronized (RADIO_LOCK) {
            radioKey = null;
        }
        lastTop = "";
    }
}
