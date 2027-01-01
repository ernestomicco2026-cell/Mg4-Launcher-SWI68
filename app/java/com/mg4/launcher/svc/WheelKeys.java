// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

/**
 * 1.0.3: tasti al volante. Sulla SWI68 SystemUI li manda come broadcast com.android.systemui.ACTION_HARD_KEY_EVENT con
 * gli extra KEY_CODE (1 volume +, 2 volume −, 3 muto, 4 indietro, 5 avanti: codici SAIC, non KeyEvent), DOWN e
 * LONG_PRESS. Il servizio media SAIC li usa già per avanti/indietro su USB (entrambe le porte) e Bluetooth: qui si
 * ascoltano soltanto, per il log media.tastiVolante e per la prova del Controllo funzioni. Nessun comando viene inviato.
 */
public final class WheelKeys {
    public static final String ACTION = "com.android.systemui.ACTION_HARD_KEY_EVENT";

    public interface Listener {
        void onKey(int code, boolean down, boolean longPress);
    }

    private static boolean registered;
    private static volatile Listener probe;
    private static int count;
    private static final java.util.TreeMap<Integer, Integer> perCode = new java.util.TreeMap<>();

    private WheelKeys() {}

    public static synchronized void start(Context c) {
        if (registered) return;
        try {
            c.getApplicationContext().registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent i) {
                    int code = i.getIntExtra("KEY_CODE", -1);
                    boolean down = i.getBooleanExtra("DOWN", false), lp = i.getBooleanExtra("LONG_PRESS", false);
                    note(code, down, lp);
                    // 1.3.6: filtro all'ingresso. Un tasto di sistema (Home, Indietro, Menu, accensione, app recenti,
                    // chiamata; volume e muto se arriva il loro codice Android) non arriva mai a chi aspetta
                    // avanti/indietro. Volume e muto SAIC (1, 2, 3) passano come prima, ma direction() per loro dà 0.
                    String sys = refused(code, i.getIntExtra(RAW_EXTRA, -1));
                    if (sys != null) {
                        refuse(code, sys);
                        return;
                    }
                    Listener l = probe;
                    if (l != null) l.onKey(code, down, lp);
                    if (down) route(ctx.getApplicationContext(), code, lp);
                }
            }, new IntentFilter(ACTION));
            registered = true;
            Diag.put("media.tastiVolante", "in ascolto (" + ACTION + ") · nessun tasto visto finora");
            Diag.put("verifica.levetta", "· nessun tasto della levetta visto da questo avvio (sulla SWI68 i tasti li esegue l'auto) · codici in uso: avanti "
                    + LeverRoute.SAIC_NEXT + " (SystemUI 5), indietro " + LeverRoute.SAIC_PREV + " (4), pressione " + LeverRoute.SAIC_PRESS + " (3) · volume 297/298 (1/2) ignorati");
            Diag.put("tasti.volante", "filtro attivo: Home, Indietro, Menu, accensione, app recenti, volume, muto e chiamata"
                    + " non sono mai avanti/indietro · avanti/indietro solo KEY_CODE 5/4 · il launcher non manda comandi");
        } catch (Throwable e) {
            Diag.error("media.tastiVolante", e.toString());
        }
    }

    /**
     * 1.3.6 (come la SWI69 0.6.6): tasti di sistema e di navigazione, con i codici KeyEvent di Android. Non sono MAI
     * avanti/indietro e non cambiano mai stazione o sorgente. Sulla SWI68 questo broadcast porta codici SAIC (1..16),
     * non codici Android: il codice Android grezzo si guarda solo se SystemUI lo aggiunge (extra RAW_EXTRA, oggi assente).
     * Attenzione: i codici SAIC 4 e 5 sono indietro/avanti al volante e NON vanno confusi con KEYCODE_BACK (4) e
     * KEYCODE_CALL (5).
     */
    private static final android.util.SparseArray<String> EXCLUDED = new android.util.SparseArray<>();
    static {
        EXCLUDED.put(3, "Home");                 // KEYCODE_HOME
        EXCLUDED.put(4, "Indietro");             // KEYCODE_BACK
        EXCLUDED.put(5, "Chiamata");             // KEYCODE_CALL
        EXCLUDED.put(6, "Riaggancia");           // KEYCODE_ENDCALL
        EXCLUDED.put(24, "Volume +");            // KEYCODE_VOLUME_UP
        EXCLUDED.put(25, "Volume −");            // KEYCODE_VOLUME_DOWN
        EXCLUDED.put(26, "Accensione");          // KEYCODE_POWER
        EXCLUDED.put(82, "Menu");                // KEYCODE_MENU
        EXCLUDED.put(84, "Cerca");               // KEYCODE_SEARCH
        EXCLUDED.put(85, "Play/pausa");          // KEYCODE_MEDIA_PLAY_PAUSE
        EXCLUDED.put(86, "Stop");                // KEYCODE_MEDIA_STOP
        EXCLUDED.put(91, "Microfono muto");      // KEYCODE_MUTE
        EXCLUDED.put(126, "Play");               // KEYCODE_MEDIA_PLAY
        EXCLUDED.put(127, "Pausa");              // KEYCODE_MEDIA_PAUSE
        EXCLUDED.put(164, "Muto");               // KEYCODE_VOLUME_MUTE
        EXCLUDED.put(187, "App recenti");        // KEYCODE_APP_SWITCH
        EXCLUDED.put(219, "Assistente");         // KEYCODE_ASSIST
        EXCLUDED.put(220, "Luminosità −");       // KEYCODE_BRIGHTNESS_DOWN
        EXCLUDED.put(221, "Luminosità +");       // KEYCODE_BRIGHTNESS_UP
        EXCLUDED.put(223, "Spegni schermo");     // KEYCODE_SLEEP
        EXCLUDED.put(224, "Accendi schermo");    // KEYCODE_WAKEUP
        EXCLUDED.put(231, "Assistente vocale");  // KEYCODE_VOICE_ASSIST
    }
    /** Extra del broadcast grezzo com.saic.keyevent.hardkey.report (codice Android): qui solo se SystemUI lo copia. */
    static final String RAW_EXTRA = "android.intent.extra.hardkey.keycode";
    /** Codice SAIC del tasto telefono (SystemUI: 291 → 16). */
    static final int SAIC_PHONE = 16;

    /** Nome del tasto di sistema per un codice KeyEvent di Android, null se non è un tasto di sistema. */
    public static String excluded(int androidCode) {
        return androidCode < 0 ? null : EXCLUDED.get(androidCode);
    }

    /** Nome del tasto di sistema se il tasto va rifiutato, null se passa. */
    static String refused(int saicCode, int rawAndroidCode) {
        String raw = excluded(rawAndroidCode);
        if (raw != null) return raw;
        if (saicCode == SAIC_PHONE) return "Chiamata";
        return null;
    }

    /**
     * Direzione di un tasto SAIC: +1 avanti (5), −1 indietro (4), 0 per tutto il resto (volume, muto, telefono, clima,
     * codici sconosciuti). È l'unica regola usata per dire "avanti/indietro".
     */
    public static int direction(int saicCode) {
        return saicCode == 5 ? 1 : saicCode == 4 ? -1 : 0;
    }

    private static int refusedCount;
    private static long lastAt;
    private static int lastCode = -1;

    private static synchronized void refuse(int code, String sys) {
        refusedCount++;
        Diag.put("tasti.volante", "rifiutato KEY_CODE " + code + " (" + sys + ": tasto di sistema, mai avanti/indietro) · rifiutati "
                + refusedCount);
    }

    /** Ultimo tasto visto negli ultimi ms millisecondi, "nessuno" altrimenti (per il log radio.ritornoHome). */
    public static synchronized String recent(long ms) {
        if (lastCode < 0 || android.os.SystemClock.elapsedRealtime() - lastAt > ms) return "nessuno";
        return lastCode + " (" + name(lastCode) + ")";
    }

    /** Prova del Controllo funzioni: riceve i tasti finché non si rimette null. */
    public static void setProbe(Listener l) {
        probe = l;
    }

    public static String name(int code) {
        switch (code) {
            case 1: return "volume +";
            case 2: return "volume −";
            case 3: return "pressione levetta";   // 2.0.2: tasto 301 «centro» (prima chiamato «muto»)
            case 4: return "indietro";
            case 5: return "avanti";
            case 16: return "telefono";
            default: return "codice " + code;
        }
    }

    /** 2.0.2 (aggiunta E): codici non gestiti già scritti oggi (una riga per codice al giorno). */
    private static final java.util.HashMap<Integer, String> unhandledDay = new java.util.HashMap<>();

    /**
     * 2.0.2 (aggiunta E): tasti.volante quando arriva un tasto che il launcher non gestisce, una riga per codice al giorno.
     * Nella SWI68 il launcher non esegue i tasti: avanti/indietro e play/pausa li fanno il servizio radio e quello media
     * SAIC. La pressione della levetta arriva come codice 3 (tasto 301 «centro», SystemUI con la levetta sul media).
     */
    private static void noteUnhandled(int code) {
        if (code == 1 || code == 2 || code == 4 || code == 5 || code == SAIC_PHONE) return;
        String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        if (day.equals(unhandledDay.get(code))) return;
        unhandledDay.put(code, day);
        String what = code == 3 ? "pressione della levetta (tasto 301): play/pausa lo fa il servizio media SAIC, il launcher non manda comandi"
                : "non gestito dal launcher, nessun comando";
        Diag.put("tasti.volante", "codice " + code + " · " + what + " · sorgente " + MediaClient.currentSourceName());
    }

    // --- 2.0.3 (punto 1): instradamento della levetta ---------------------------------------------------------------
    /** Nella SWI68 i tasti li eseguono i servizi radio e media SAIC: il launcher guarda soltanto (LeverRoute). */
    static final boolean LAUNCHER_ACTS = false;
    private static final long OBSERVE_MS = 2000;   // dopo i 500 ms si guarda ancora un poco, solo per il log
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private static String lastRoute = "nessun tasto della levetta visto finora";
    private static int leverKeys, leverAnswered, leverUnanswered, leverIgnored, leverNoChange, volumeIgnored, commandsFromVolume;
    private static String lastUnanswered = "";
    private static int pressId;
    private static boolean jumpedThisPress;

    /** Instradamento di un tasto della levetta: aspetta la risposta dell'auto e scrive chi l'ha eseguito. */
    private static void route(Context c, int code, boolean lp) {
        if (LeverRoute.isVolume(code, true)) {   // 2.0.4: rotella del volume, mai un tasto della levetta
            synchronized (WheelKeys.class) {
                volumeIgnored++;
                Diag.putQuiet("verifica.levetta", verifyLine());
            }
            return;
        }
        LeverRoute.Key k = LeverRoute.key(code, true);
        if (k == null) return;
        synchronized (WheelKeys.class) {
            if (LeverRoute.repeatOfLongPress(k, lp, jumpedThisPress)) return;
            jumpedThisPress = lp;
        }
        final LeverRoute.Snap before = MediaClient.keySnap();
        int src = before == null ? 0 : before.source;
        LeverRoute.Decision skip = LeverRoute.ignore(src, EdgeGestures.inCall(c), Front.reverse());
        final int id;
        synchronized (WheelKeys.class) {
            leverKeys++;
            id = ++pressId;
            if (skip != null) {
                leverIgnored++;
                routeNote(code, k, skip.route, false);
                return;
            }
        }
        final long t0 = android.os.SystemClock.uptimeMillis();
        // letture in più entro i 500 ms: la lettura normale è ogni secondo e un cambio dell'auto passerebbe inosservato
        MAIN.postDelayed(MediaClient::pollSoon, 200);
        MAIN.postDelayed(MediaClient::pollSoon, 420);
        final boolean[] decided = {false};
        final Runnable[] poll = new Runnable[1];
        poll[0] = () -> {
            long dt = android.os.SystemClock.uptimeMillis() - t0;
            LeverRoute.Snap now = MediaClient.keySnap();
            boolean changed = before != null && now != null && now.changedFrom(before);
            // 2.0.4 (punto 4): qui il launcher guarda soltanto: esito dopo un cambio visto o dopo 3 s
            long wait = LAUNCHER_ACTS ? LeverRoute.WAIT_MS : LeverRoute.OBSERVE_ONLY_MS;
            if (!decided[0] && (changed || dt >= wait)) {
                decided[0] = true;
                LeverRoute.Decision d = LeverRoute.decide(k, src, changed ? dt : -1, LAUNCHER_ACTS, false, false,
                        before != null && before.playing, "");
                synchronized (WheelKeys.class) {
                    if (d.unanswered) leverUnanswered++;
                    else if (d.noChangeSeen) leverNoChange++;
                    else leverAnswered++;
                    if (d.action != LeverRoute.Action.NONE && LeverRoute.isVolume(code, true)) commandsFromVolume++;   // mai
                    routeNote(code, k, d.route, d.unanswered);
                }
                if (changed) return;
            } else if (decided[0] && changed) {
                // risposta arrivata dopo i 500 ms: non è un tasto perso
                synchronized (WheelKeys.class) {
                    if (id == pressId && LAUNCHER_ACTS) {
                        leverUnanswered = Math.max(0, leverUnanswered - 1);
                        leverAnswered++;
                        routeNote(code, k, "auto (da sola in " + dt + " ms, oltre " + LeverRoute.WAIT_MS + " ms)", false);
                    }
                }
                return;
            }
            if (dt < Math.max(OBSERVE_MS, wait)) MAIN.postDelayed(poll[0], 50);
        };
        MAIN.postDelayed(poll[0], 50);
    }

    private static void routeNote(int code, LeverRoute.Key k, String route, boolean unanswered) {
        String what = k == LeverRoute.Key.NEXT ? "avanti" : k == LeverRoute.Key.PREV ? "indietro" : "pressione";
        lastRoute = what + " (KEY_CODE " + code + ") · sorgente " + MediaClient.currentSourceName() + " · instradamento " + route;
        if (unanswered) lastUnanswered = lastRoute + " · " + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date());
        Diag.put("media.tastiVolante", "ultimo " + lastRoute + " · tasti della levetta " + leverKeys + " (cambio visto " + leverAnswered
                + ", nessun cambio visto " + leverNoChange + ", ignorati " + leverIgnored + ") · volume ignorati " + volumeIgnored);
        Diag.put("verifica.levetta", verifyLine());
    }

    /**
     * 2.0.4: ✗ solo se un comando della levetta partisse da un tasto del volume (non deve succedere mai) o se un comando
     * del launcher restasse senza effetto (nella SWI68 il launcher non manda comandi). «·» se l'auto non ha cambiato niente
     * di leggibile: il tasto lo esegue l'auto, non è un guasto del launcher.
     */
    private static String verifyLine() {
        String codes = " · volume ignorati " + volumeIgnored + " · codici in uso: avanti " + LeverRoute.SAIC_NEXT + " (SystemUI "
                + LeverRoute.SYS_NEXT + "), indietro " + LeverRoute.SAIC_PREV + " (" + LeverRoute.SYS_PREV + "), pressione "
                + LeverRoute.SAIC_PRESS + " (" + LeverRoute.SYS_PRESS + ") · sulla SWI68 i tasti li eseguono i servizi radio e media SAIC, il launcher guarda soltanto";
        if (commandsFromVolume > 0) return "✗ " + commandsFromVolume + " comandi partiti da un tasto del volume" + codes;
        if (leverUnanswered > 0) return "✗ " + leverUnanswered + " comandi del launcher senza effetto (ultimo: " + lastUnanswered + ")" + codes;
        if (leverNoChange > 0) return "· " + leverAnswered + " tasti con un cambio visto, " + leverNoChange
                + " senza nessun cambio visto: il tasto lo esegue l'auto · ignorati " + leverIgnored + codes;
        return "✓ " + leverAnswered + " tasti eseguiti dall'auto · ignorati " + leverIgnored + codes;
    }

    private static synchronized void note(int code, boolean down, boolean lp) {
        if (!down) noteUnhandled(code);
        Studio.key(code);   // 1.3.7
        HvacAutoClose.userOpened("tasto al volante " + code);   // 1.3.8: un tasto subito prima = apertura voluta
        count++;
        lastCode = code;
        lastAt = android.os.SystemClock.elapsedRealtime();
        Integer n = perCode.get(code);
        perCode.put(code, n == null ? 1 : n + 1);
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<Integer, Integer> e : perCode.entrySet()) {
            sb.append(sb.length() == 0 ? "" : ", ").append(e.getKey()).append(" ").append(name(e.getKey())).append(" ×").append(e.getValue());
        }
        Diag.put("media.tastiVolante", "ultimo KEY_CODE " + code + " (" + name(code) + ") DOWN " + down + " LONG_PRESS " + lp
                + " · sorgente " + MediaClient.currentSourceName() + " · visti " + count + " eventi: " + sb
                + " · avanti/indietro li gestisce il servizio media SAIC (USB 1, USB 2, Bluetooth) · instradamento ultimo tasto della levetta: "
                + lastRoute);
    }
}
