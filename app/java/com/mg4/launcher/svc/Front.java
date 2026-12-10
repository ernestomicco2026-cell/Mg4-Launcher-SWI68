package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * 1.4.0 (punto 1b): regola unica «MAI SOPRA UNA TELECAMERA». Nessuna parte del launcher porta il launcher davanti (o
 * apre un'altra app) mentre:
 * <ul>
 * <li>la leva è in R;</li>
 * <li>sono passati meno di 3 s dall'uscita dalla R;</li>
 * <li>davanti c'è una telecamera dell'elenco ({@link Cameras}) e l'apertura non l'ha chiesta l'utente con un tocco o un
 * gesto (decisione di Ernesto del 10/12: fuori dalla R i comandi toccati dall'utente funzionano).</li>
 * </ul>
 * Se la regola dice no: non si fa niente, si scrive front.bloccato (chi e perché) e, se il chiamante lo chiede, si
 * riprova UNA volta quando la R è finita da 3 s (al massimo dopo 2 min, poi si lascia perdere).
 * <p>
 * Le eccezioni sono solo due e sono la sicurezza stessa: la rete di sicurezza (RetroNet) che apre la telecamera
 * originale, e la sua correzione che toglie il launcher da davanti.
 */
public final class Front {
    static final long AFTER_R_MS = 3000, RETRY_POLL_MS = 500, RETRY_MAX_MS = 120_000;
    static final int REVERSE = 2;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static volatile long reverseEndAt = -1;
    private static volatile boolean wasReverse;
    private static volatile boolean started;
    private static volatile String lastBlocked = "";
    /** Per le prove: marcia e app davanti finte (null = vere). */
    static volatile java.util.function.IntSupplier testGear;
    static volatile java.util.function.Supplier<String> testTop;

    private Front() {}

    /** Ascolta la marcia anche con il launcher in secondo piano (avvisi del servizio dell'auto). */
    public static synchronized void start() {
        if (started) return;
        started = true;
        VehicleEvents.add(new VehicleEvents.Listener() {
            @Override
            public void onGear(int gear, long at) {
                noteGear(gear);
            }
        });
    }

    /** Ogni lettura della marcia (avvisi dell'auto o lettura della home) passa da qui. */
    public static void noteGear(int gear) {
        if (gear == REVERSE) {
            wasReverse = true;
            reverseEndAt = -1;
        } else if (wasReverse && gear != Integer.MIN_VALUE) {
            wasReverse = false;
            reverseEndAt = SystemClock.uptimeMillis();
        }
    }

    static boolean reverse() {
        java.util.function.IntSupplier t = testGear;
        if (t != null) {
            int g = t.getAsInt();
            noteGear(g);
            return g == REVERSE;
        }
        boolean r;
        try {
            r = SafetyPause.reverse();
        } catch (Throwable e) {
            r = false;
        }
        if (!r) {
            VehicleClient v = SelfCheck.vehicle();
            r = v != null && v.last().gearRaw == REVERSE;
        }
        noteGear(r ? REVERSE : wasReverse ? 0 : Integer.MIN_VALUE);
        return r;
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
        if (reverse()) return "leva in R";
        long end = reverseEndAt;
        if (end > 0) {
            long ms = SystemClock.uptimeMillis() - end;
            if (ms < AFTER_R_MS) return "uscita dalla R da " + ms + " ms";
        }
        if (!user) {
            String top = top(c);
            if (Cameras.isCamera(c, top)) return "telecamera davanti (" + top + ")";
        }
        return null;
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
        String line = who + " · fermato: " + why + (retry != null ? " · riprovo una volta quando la R è finita da 3 s" : "");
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
    private static final String K_OVER = "frontSopraTelecamera";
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
            out.append(t).append('|').append(cam);
            sp.edit().putString(K_OVER, out.toString()).apply();
            Diag.put("front.sopraTelecamera", "launcher davanti sopra " + cam + " in retromarcia (" + (kept + 1) + " volte in 7 giorni)");
        } catch (Throwable ignored) {
        }
    }

    /** controllo.retroAvvio: [ok, testo]. */
    public static Object[] checkOverCamera(Context c) {
        try {
            android.content.SharedPreferences sp = c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
            long t = now();
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ITALY);
            StringBuilder bad = new StringBuilder();
            int n = 0;
            for (String l : sp.getString(K_OVER, "").split("\n")) {
                int bar = l.indexOf('|');
                if (bar <= 0) continue;
                long at;
                try {
                    at = Long.parseLong(l.substring(0, bar));
                } catch (NumberFormatException e) {
                    continue;
                }
                if (t - at > WEEK_MS) continue;
                n++;
                bad.append(bad.length() == 0 ? "" : ", ").append(f.format(new java.util.Date(at))).append(' ').append(l.substring(bar + 1));
            }
            if (n == 0) return new Object[]{true, "nell'ultima settimana il launcher non è mai venuto davanti sopra una telecamera"};
            return new Object[]{false, n + " volte sopra una telecamera in retromarcia nell'ultima settimana: " + bad};
        } catch (Throwable e) {
            return new Object[]{true, "non letto (" + e.getClass().getSimpleName() + ")"};
        }
    }

    /** Per le prove. */
    static void resetForTest() {
        testNow = null;
        reverseEndAt = -1;
        wasReverse = false;
        lastBlocked = "";
        testGear = null;
        testTop = null;
        H.removeCallbacksAndMessages(null);
    }
}
