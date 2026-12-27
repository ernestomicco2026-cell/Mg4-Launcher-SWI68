// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Regola unica «MAI SOPRA UNA TELECAMERA» (1.4.0, riscritta nella 1.4.2). Nessuna parte del launcher porta il launcher
 * davanti (o apre un'altra app) mentre:
 * <ul>
 * <li>la leva è in R;</li>
 * <li>sono passati meno di 3 s dall'uscita dalla R;</li>
 * <li>davanti c'è una telecamera (aperta dall'auto, dal tasto fisico o dal nostro tasto 360: il launcher non ne apre
 * più, quindi ogni telecamera davanti è voluta), e l'apertura non l'ha chiesta l'utente con un tocco o un gesto.</li>
 * </ul>
 * Fuori dalla R (e dai 3 s dopo) il tasto Home porta sempre al launcher. Le regole stanno in {@link RetroLogic} (si
 * provano in tests/), qui c'è solo Android.
 * <p>
 * Se la regola dice no: non si fa niente, si scrive front.bloccato (chi e perché) e, se il chiamante lo chiede, si
 * riprova UNA volta quando la regola lo permette (al massimo dopo 2 min, poi si lascia perdere).
 * <p>
 * Nessuna eccezione: il launcher non apre MAI telecamere (decisione di Ernesto, 1.4.2).
 */
public final class Front {
    static final long RETRY_POLL_MS = 500, RETRY_MAX_MS = 120_000;
    static final int REVERSE = RetroLogic.REVERSE;

    private static final Handler H = new Handler(Looper.getMainLooper());
    /** 1.4.2: le regole della retromarcia, condivise con RetroNet (accesso sempre sincronizzato su LOGIC). */
    static final RetroLogic LOGIC = new RetroLogic();
    private static volatile boolean started;
    private static volatile String lastBlocked = "";
    /** Per le prove: marcia, app davanti e orologio finti (null = veri). */
    static volatile java.util.function.IntSupplier testGear;
    static volatile java.util.function.Supplier<String> testTop;
    static volatile java.util.function.LongSupplier testUptime;

    private Front() {}

    static long uptime() {
        java.util.function.LongSupplier t = testUptime;
        return t != null ? t.getAsLong() : SystemClock.uptimeMillis();
    }

    /** Ascolta la marcia anche con il launcher in secondo piano (avvisi del servizio dell'auto). */
    public static synchronized void start() {
        if (started) return;
        started = true;
        // 2.0.2 (aggiunta H): da qui contano i primi 15 s dell'accensione (una R letta in quei secondi va confermata)
        synchronized (LOGIC) {
            if (testUptime == null) LOGIC.boot(uptime());
        }
        writeCheck("nessuna R letta all'avvio finora");
        VehicleEvents.add(new VehicleEvents.Listener() {
            @Override
            public void onGear(int gear, long at) {
                noteGear(gear);
            }
        });
    }

    /**
     * Ogni lettura della marcia (avvisi dell'auto o lettura della home) passa da qui. I tempi della retromarcia si
     * contano dalla prima lettura che ha visto la R (punto f). Integer.MIN_VALUE = marcia non letta (non cambia niente).
     */
    public static void noteGear(int gear) {
        boolean was, now, ended;
        RetroLogic.Ended snap = null;
        int bad;
        boolean first, pending;
        String startNote;
        synchronized (LOGIC) {
            first = !gearSeen && RetroLogic.validGear(gear);
            if (first) gearSeen = true;
            int badBefore = LOGIC.lastBadGear;
            was = LOGIC.reverse();
            ended = LOGIC.gear(gear, uptime());
            now = LOGIC.reverse();
            startNote = LOGIC.takeStartupNote();
            pending = LOGIC.pendingStartupReverse();
            if (ended) snap = LOGIC.ended();   // 1.4.4: dati della R presi qui, prima che una R nuova li azzeri
            bad = LOGIC.lastBadGear != badBefore ? LOGIC.lastBadGear : Integer.MIN_VALUE;
        }
        if (bad != Integer.MIN_VALUE && bad != 0 && bad != -1)
            Diag.put("retro.marciaScartata", "codice di marcia " + bad + " fuori da 1–4: non conta né per iniziare né per finire una R");
        if (startNote != null) {
            Diag.put("retro.avvioR", startNote);
            writeCheck(startNote);
        }
        // 2.0.2 (aggiunta H): R letta all'avvio non ancora confermata: seconda lettura vera dopo 600 ms
        if (pending) H.postDelayed(CONFIRM_READ, 600);
        if (was != now) RetroNet.gearChanged(now);
        if (now && !was) H.postDelayed(STALE_CHECK, RetroLogic.STALE_MS);
        boolean confirmedAtStart = startNote != null && startNote.startsWith("R all'avvio confermata");
        if ((first || confirmedAtStart) && now) H.post(RetroNet::firstGearIsReverse);   // 2.0.0: accensione con la R inserita
        if (ended) RetroNet.reverseEnded(snap);   // 1.4.3: dopo le letture delle finestre in corso
        // sicurezza della telecamera: controllo a riposo a ogni passaggio in P (non a ogni lettura)
        if (RetroLogic.validGear(gear)) {
            int before = lastValidGear;
            lastValidGear = gear;
            if (gear == RetroLogic.PARK && before != RetroLogic.PARK) CameraGuard.parked("P");
        }
    }

    /** 2.0.2 (aggiunta H): verifica.retro con le regole in uso e l'ultimo esito della R all'avvio. */
    static void writeCheck(String last) {
        Diag.put("verifica.retro", "✓ R all'avvio solo se confermata (due letture ad almeno " + RetroLogic.CONFIRM_MS + " ms o telecamera davanti, primi "
                + RetroLogic.STARTUP_MS / 1000 + " s) · R senza letture nuove da " + RetroLogic.STALE_MS / 1000 + " s: marcia riletta · Home: launcher sempre davanti"
                + " tranne marcia letta adesso R e telecamera visibile · il launcher non apre né chiude telecamere · ultimo esito: " + last);
    }

    /** 2.0.2 (aggiunta H): lettura vera della marcia fuori dal thread principale, poi di nuovo le regole. */
    private static void rereadGear(String why) {
        android.os.AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
            int g = VehicleEvents.readGearNow();
            H.post(() -> {
                if (RetroLogic.validGear(g)) noteGear(g);
                else Diag.put("retro.avvioR", "rilettura della marcia (" + why + ") non riuscita: valore " + g);
            });
        });
    }

    private static final Runnable CONFIRM_READ = () -> {
        boolean p;
        synchronized (LOGIC) {
            p = LOGIC.pendingStartupReverse();
        }
        if (p) rereadGear("conferma della R all'avvio");
    };

    /** 2.0.2 (aggiunta H): finché si crede alla R, la marcia si rilegge se l'ultima lettura vera ha più di 2 s. */
    private static final Runnable STALE_CHECK = new Runnable() {
        @Override
        public void run() {
            boolean r, stale;
            synchronized (LOGIC) {
                r = LOGIC.reverse();
                stale = RetroLogic.stale(r, uptime(), VehicleEvents.gearReadAt());
            }
            if (!r) return;
            if (stale) rereadGear("R senza letture nuove da più di 2 s");
            H.postDelayed(this, RetroLogic.STALE_MS);
        }
    };

    /**
     * 2.0.2 (aggiunta H): tasto Home. Marcia riletta adesso se quella che si sa è vecchia, poi la regola: il launcher viene
     * SEMPRE davanti, tranne con la marcia letta adesso = R E una telecamera davvero visibile. Thread principale (una
     * lettura breve del servizio: serve il valore di adesso). Restituisce null = davanti, altrimenti il motivo.
     */
    public static String homeDecision(boolean cameraVisible) {
        boolean r;
        long age;
        synchronized (LOGIC) {
            r = LOGIC.reverse();
        }
        age = VehicleEvents.gearReadAt();
        int g = testGear != null ? testGear.getAsInt() : VehicleEvents.gear();
        boolean reread = false;
        if (testGear == null && (RetroLogic.stale(true, uptime(), age) || r)) {
            int fresh = VehicleEvents.readGearNow();
            if (RetroLogic.validGear(fresh)) {
                g = fresh;
                reread = true;
            }
        }
        if (RetroLogic.validGear(g)) noteGear(g);
        String why = RetroLogic.homeDecision(g, cameraVisible);
        Diag.put("retro.home", "Home premuto · marcia " + (reread ? "riletta adesso " : "") + g + " · telecamera visibile " + (cameraVisible ? "sì" : "no")
                + " · launcher davanti: " + (why == null ? "sì" : "no (" + why + ")"));
        return why;
    }

    private static volatile int lastValidGear = Integer.MIN_VALUE;
    /** 2.0.0: in questo processo è già stata letta una marcia valida (sotto il lucchetto di LOGIC). */
    private static boolean gearSeen;

    /** Marcia letta adesso (avvisi del servizio, poi l'ultima lettura della home), Integer.MIN_VALUE se non si sa. */
    static int gearNow() {
        java.util.function.IntSupplier t = testGear;
        if (t != null) return t.getAsInt();
        int g = VehicleEvents.gear();
        if (RetroLogic.validGear(g)) return g;   // fuori da 1–4 = lettura non valida
        // 1.4.4 (dalla SWI133 0.6.2 e SWI132 0.6.3): se il servizio ha già risposto (anche con un codice non valido) vale solo
        // lui: la lettura della home può essere vecchia (ferma a R mentre la home era dietro) e farebbe ripartire una R
        if (g != Integer.MIN_VALUE) return Integer.MIN_VALUE;
        try {
            VehicleClient v = SelfCheck.vehicle();
            if (v != null && RetroLogic.validGear(v.last().gearRaw)) return v.last().gearRaw;
        } catch (Throwable ignored) {
        }
        return Integer.MIN_VALUE;
    }

    /** Leva in R: l'ultima marcia valida dice R (una lettura non valida non fa finire la R). */
    static boolean reverse() {
        int g = gearNow();
        noteGear(g);
        synchronized (LOGIC) {
            // 2.0.2 (aggiunta H): una R letta all'avvio e non ancora confermata non conta
            return LOGIC.reverse() || g == REVERSE && !LOGIC.pendingStartupReverse();
        }
    }

    static String top(Context c) {
        java.util.function.Supplier<String> t = testTop;
        return t != null ? t.get() : StartGuard.topPackage(c);
    }

    /**
     * Motivo per cui adesso il launcher NON può venire davanti né aprire un'altra app (null = può).
     *
     * @param user true se l'ha chiesto l'utente con un tocco o un gesto
     */
    public static String blockReason(Context c, boolean user) {
        boolean r = reverse();
        String top = null;
        boolean cam = false;
        if (!user && !r) {
            top = top(c);
            cam = Cameras.isCamera(c, top);
        }
        synchronized (LOGIC) {
            return LOGIC.blockReason(uptime(), r, top, cam, user);
        }
    }

    /** d) il tasto Home porta al launcher adesso? (fuori dalla R e dai 3 s dopo: sempre) */
    public static boolean homeAllowed() {
        boolean r = reverse();
        synchronized (LOGIC) {
            return LOGIC.homeAllowed(uptime(), r);
        }
    }

    /** Tasto 360: l'utente ha aperto una telecamera (protetta anche prima che compaia, al massimo 5 s). */
    public static void noteUser360(String pkg) {
        synchronized (LOGIC) {
            LOGIC.user360(pkg, uptime());
        }
    }

    /** d) tasto Home (intent HOME del sistema) fuori dalla R: la protezione del tasto 360 finisce. */
    public static void noteHome() {
        boolean r = reverse();
        synchronized (LOGIC) {
            if (LOGIC.homeAllowed(uptime(), r)) LOGIC.homePressed();
        }
    }

    /** true se si può; altrimenti scrive front.bloccato e non fa niente. */
    public static boolean canTakeFront(Context c, String who, boolean user) {
        return canTakeFront(c, who, user, null);
    }

    /**
     * Come sopra; se bloccato e retry != null, riprova UNA volta (sul thread principale) quando la regola lo permette di
     * nuovo, entro 2 min.
     */
    public static boolean canTakeFront(Context c, String who, boolean user, Runnable retry) {
        String why = blockReason(c, user);
        if (why == null) return true;
        String line = who + " · fermato: " + why + (retry != null ? " · riprovo una volta quando si può" : "");
        if (!line.equals(lastBlocked)) {
            lastBlocked = line;
            Diag.put("front.bloccato", line);
        }
        if (retry != null) {
            final long until = SystemClock.uptimeMillis() + RETRY_MAX_MS;
            H.postDelayed(new Runnable() {
                @Override
                public void run() {
                    String w = blockReason(c, user);
                    if (w == null) {
                        Diag.put("front.bloccato", who + " · ripreso adesso (regola libera)");
                        try {
                            retry.run();
                        } catch (Throwable e) {
                            Diag.error("front.ripresa", who + ": " + e.getClass().getSimpleName());
                        }
                    } else if (SystemClock.uptimeMillis() < until) {
                        H.postDelayed(this, RETRY_POLL_MS);
                    } else {
                        Diag.put("front.bloccato", who + " · lasciato perdere dopo 2 min (" + w + ")");
                    }
                }
            }, RETRY_POLL_MS);
        }
        return false;
    }

    // --- 1.4.0 (punto 1e): aperture del launcher sopra una telecamera, per controllo.retroAvvio -------------------
    // 1.4.2: chiave nuova, la storia della 1.4.1 (vecchio sistema) non conta più
    private static final String K_OVER = "frontSopraTelecamera142";
    static final long WEEK_MS = 7L * 24 * 3600 * 1000;
    /** Per le prove: ora finta (null = vera). */
    static volatile java.util.function.LongSupplier testNow;

    static long now() {
        java.util.function.LongSupplier t = testNow;
        return t != null ? t.getAsLong() : System.currentTimeMillis();
    }

    /** Il launcher è venuto davanti sopra la telecamera cam (in R): si tiene una settimana (al massimo 10 righe). */
    public static synchronized void noteOverCamera(Context c, String cam) {
        try {
            android.content.SharedPreferences sp = c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
            StringBuilder out = new StringBuilder();
            long t = now();
            String[] old = sp.getString(K_OVER, "").split("\n");
            int kept = 0;
            for (int i = Math.max(0, old.length - 9); i < old.length; i++) {
                String l = old[i];
                int bar = l.indexOf('|');
                if (bar <= 0) continue;
                try {
                    if (t - Long.parseLong(l.substring(0, bar)) > WEEK_MS) continue;
                } catch (NumberFormatException e) {
                    continue;
                }
                out.append(l).append('\n');
                kept++;
            }
            out.append(RetroAvvioCount.line(t, cam, ownVersion(c)));   // 2.0.1 (punto 7a): con la versione in uso
            sp.edit().putString(K_OVER, out.toString()).apply();
            Diag.put("front.sopraTelecamera", "launcher davanti sopra " + cam + " in retromarcia (" + (kept + 1) + " volte in 7 giorni)");
        } catch (Throwable ignored) {
        }
    }

    /** controllo.retroAvvio: [ok, testo]. 2.0.1 (punto 7a): ✗ solo per gli eventi della versione in uso. */
    public static Object[] checkOverCamera(Context c) {
        try {
            android.content.SharedPreferences sp = c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ITALY);
            RetroAvvioCount.Result r = RetroAvvioCount.count(sp.getString(K_OVER, ""), now(), ownVersion(c), at -> f.format(new java.util.Date(at)));
            return new Object[]{r.ok, r.text};
        } catch (Throwable e) {
            return new Object[]{true, "non letto (" + e.getClass().getSimpleName() + ")"};
        }
    }

    /** Versione del launcher in uso (per le prove si può fingere). */
    static volatile String testVersion;

    static String ownVersion(Context c) {
        String t = testVersion;
        if (t != null) return t;
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Throwable e) {
            return "";
        }
    }

    /** Per le prove. */
    static void resetForTest() {
        testNow = null;
        testVersion = null;
        testUptime = null;
        synchronized (LOGIC) {
            LOGIC.reset();
        }
        lastValidGear = Integer.MIN_VALUE;
        gearSeen = false;
        lastBlocked = "";
        testGear = null;
        testTop = null;
        H.removeCallbacksAndMessages(null);
    }
}
