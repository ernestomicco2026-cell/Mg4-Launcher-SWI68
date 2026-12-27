// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 1.0.2: tema automatico giorno/notte uguale per tutte le versioni.
 * 1.0.4: il sistema (uiMode) non è più una fonte: il tema lo decide il launcher e lo scrive nel sistema (syncSystem).
 * <p>
 * 1.1.0: DECIDE IL SOLE (decisione di Ernesto: in Italia gli anabbaglianti sono obbligatori anche di giorno fuori città,
 * quindi "fari accesi = notte" mandava in notte col sole alto). Sole calcolato senza internet dall'ultima posizione nota
 * (se manca, fuso orario e Italia).
 * <ol>
 *   <li>sole sopra 6°: GIORNO, anche con i fari accesi; l'unica eccezione è la galleria (sensore di luce, sotto);</li>
 *   <li>sole tra l'orizzonte e 6° (alba, tramonto): giorno, ma con i fari accesi NOTTE (anticipa la notte);</li>
 *   <li>sole sotto l'orizzonte: NOTTE.</li>
 * </ol>
 * Galleria: col sole alto si passa a notte solo se il sensore di luce dice buio per almeno 10 s, e si torna a giorno
 * dopo 10 s di luce. Il sensore conta solo se su questa auto ha già misurato la luce del giorno (nei log di 30 auto
 * quasi tutti i sensori danno 0-1 lux anche col sole alto: lì un "buio" non vuol dire niente e non si usa).
 * Un cambio si applica solo se resta uguale per 60 s e mai più di una volta al minuto (tranne la galleria). La scelta
 * manuale Giorno/Notte delle impostazioni ha sempre la precedenza (la controlla Theme).
 * <p>
 * 1.4.1 (punto 9, auto di Ernesto 76c772a1, 11/12 all'alba): più veloce e senza cambi avanti e indietro.
 * <ul>
 * <li>fasce del sole: sotto −2° notte, sopra +6° giorno; in mezzo decidono i fari (e l'auto), con UN SOLO passaggio:
 * all'alba solo verso il giorno, al tramonto solo verso la notte (salvo gallerie, col sole alto);</li>
 * <li>fari cambiati (letti ogni 5 s): il tema segue dopo circa 5 s (prima 60 s più il giro di 20 s), al massimo un cambio
 * ogni 2 minuti; la galleria resta rapida;</li>
 * <li>avvio e ripartenza: si parte con il tema dell'ultimo viaggio e la prima decisione si prende quando i fari sono
 * leggibili (al massimo 3 s); nessun lampeggio;</li>
 * <li>l'auto che cambia il tema da sola (SAIC_DAY_NIGHT_MODE_FROM_CAR=1, probabilmente il sensore di luce): il launcher la
 * segue e NON la ribalta, fino al prossimo cambio vero di fari o di fascia del sole.</li>
 * </ul>
 * La regola è in {@link Brain} (pura, per le prove).
 */
public final class DayNight {
    public interface Listener {
        void onThemeChange(boolean day);
    }

    /** 1.4.1: conferma 5 s (prima 60). 1.4.3 (punto 7): giro del sole 10 s (prima 20: costa poco, letture già in memoria). */
    static final long CONFIRM_MS = DayNightLogic.CONFIRM_MS, TICK_MS = 10_000, CANDIDATES_EVERY_MS = 10 * 60_000L;
    private static final String K_LAST_DAY = "temaUltimoViaggio";
    private static final String K_LAT = "temaUltimaLat", K_LON = "temaUltimaLon";
    /** 1.4.1: fasce del sole (gradi): sopra SUN_HIGH giorno, sotto SUN_NIGHT notte; in mezzo decidono i fari. */
    public static final double SUN_HIGH = DayNightLogic.SUN_HIGH, SUN_NIGHT = DayNightLogic.SUN_NIGHT;
    /** 1.4.1: avvio: attesa massima dei fari leggibili. */
    static final long START_WAIT_MS = 3_000;
    /** 1.1.0: sensore affidabile dopo averne visto almeno LUX_DAY col sole alto. Le soglie stanno in DayNightLogic. */
    static final float LUX_DAY = DayNightLogic.LUX_DAY;
    private static final String K_LUX_OK = "temaSensoreLuceAffidabile";
    /** Italia, centro: riferimento se non c'è nessuna posizione. */
    private static final double ITALY_LAT = 42.5, ITALY_LON = 12.5;

    private static DayNight instance;

    private final Context ctx;
    private final SharedPreferences sp;
    private final Handler h = new Handler(Looper.getMainLooper());
    /** Le letture (CarService, posizione) si fanno su questo thread, mai sul thread principale. */
    private final Handler work;
    private Listener listener;
    private Boolean applied;            // tema automatico applicato (true = giorno)
    /** 1.4.1: regola con il suo stato (conferma, passaggio unico, seguito dell'auto, storia per il controllo). */
    private final DayNightLogic.Brain brain = new DayNightLogic.Brain();
    /** 1.4.1: avvio con il tema dell'ultimo viaggio, in attesa dei fari leggibili. */
    private boolean startWaiting;
    /** 1.1.0: la decisione di adesso viene dalla galleria (si applica dopo 10 s, non 60). */
    private volatile boolean tunnel;
    private String reason = "—", lastDecision = "";
    private String lastChange = "—", source = "—", detail = "";
    private long candidatesAt;

    private DayNight(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
        android.os.HandlerThread t = new android.os.HandlerThread("mg4-tema");
        t.start();
        work = new Handler(t.getLooper());
        // 1.0.8 (punto 3): cambio di uiMode anche con il launcher dietro (l'activity lo sente solo davanti)
        try {
            ctx.registerComponentCallbacks(new android.content.ComponentCallbacks() {
                @Override
                public void onConfigurationChanged(Configuration cfg) {
                    work.postDelayed(() -> checkDrift("cambio di configurazione"), 1500);
                }

                @Override
                public void onLowMemory() {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    public static synchronized DayNight get(Context c) {
        if (instance == null) instance = new DayNight(c);
        return instance;
    }

    public void start(Listener l) {
        listener = l;
        work.removeCallbacks(tick);
        work.post(tick);
        work.post(this::startLightSensor);
        // 1.0.8 (punto 3): un'altra app (MG4 Control, il sistema SAIC) può rimettere il tema pochi secondi dopo il nostro
        work.postDelayed(() -> checkDrift("controllo a 30 s dall'avvio"), 30_000);
        work.postDelayed(() -> checkDrift("controllo a 120 s dall'avvio"), 120_000);
        new Thread(this::ensureLocationPermission, "mg4-posizione").start();
    }

    public void stop() {
        work.removeCallbacksAndMessages(null);
        stopLightSensor();
        listener = null;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            evaluate(false);
            work.postDelayed(this, TICK_MS);
        }
    };

    /** Il sistema ha cambiato uiMode: si rivaluta subito e di nuovo dopo il tempo di conferma. */
    public void onConfigurationChanged() {
        work.post(() -> evaluate(false));
        work.postDelayed(() -> checkDrift("cambio di configurazione"), 1500);
        work.postDelayed(() -> evaluate(false), CONFIRM_MS + 500);
    }

    /**
     * 1.0.6 (issue #43): i fari sono diventati leggibili (CarService pronto) o è cambiata la fonte nelle impostazioni:
     * si rilegge e si ridecide SUBITO, e la home si ricostruisce se il tema cambia. 1.4.1: all'avvio è la prima decisione.
     */
    public static void redecideNow(String why) {
        DayNight d = instance;
        if (d == null) return;
        d.work.post(() -> d.redecide(why));
    }

    /** 1.4.1 (punto 9a): i fari sono cambiati (letti ogni 5 s): decisione subito e conferma dopo 5 s. */
    public static void lightsChanged(int now) {
        DayNight d = instance;
        if (d == null) return;
        d.work.post(() -> d.evaluate(false));
        d.work.postDelayed(() -> d.evaluate(false), CONFIRM_MS + 300);
    }

    private synchronized void redecide(String why) {
        boolean target;
        try {
            target = compute();
        } catch (Throwable e) {
            Diag.error("tema.stato", e.toString());
            return;
        }
        boolean wasStart = startWaiting;
        startWaiting = false;
        brain.pending = null;
        brain.follow = false;
        Diag.put("tema.ridecisione", why + " · fonte " + source + " → " + (target ? "giorno" : "notte")
                + (applied != null && applied == target ? " (già così)" : "") + (wasStart ? " · prima decisione dell'avvio" : ""));
        if (applied != null && applied == target) {
            brain.applied = target;
            writeDiag();
            return;
        }
        brain.applied = target;
        brain.appliedAt = SystemClock.elapsedRealtime();
        applyNow(target, (wasStart ? "avvio: " : "subito: ") + why);
        Listener l = listener;
        if (l != null) h.post(() -> l.onThemeChange(target));
    }

    /**
     * Tema automatico da applicare adesso. 1.4.1 (punto 9b): al primo uso, se il sole è nella fascia dei fari e i fari non
     * sono ancora leggibili, si parte con il tema dell'ultimo viaggio e si decide quando i fari si leggono (al massimo 3 s).
     */
    public synchronized boolean isDay() {
        if (applied == null) {
            Boolean saved = sp.contains(K_LAST_DAY) ? sp.getBoolean(K_LAST_DAY, true) : null;
            double el = Double.NaN;
            try {
                double[] loc = location();
                el = sun(loc[0], loc[1], wall()).elevation;
            } catch (Throwable ignored) {
            }
            boolean band = !Double.isNaN(el) && el >= SUN_NIGHT && el <= SUN_HIGH;
            if (saved != null && band && VehicleClient.lights() < 0) {
                applied = saved;
                brain.applied = saved;
                brain.appliedAt = SystemClock.elapsedRealtime();
                startWaiting = true;
                lastChange = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date()) + " (avvio: tema dell'ultimo viaggio)";
                Diag.put("tema.decisione", "avvio con il tema dell'ultimo viaggio (" + (saved ? "giorno" : "notte") + ") · sole "
                        + String.format(Locale.US, "%.1f", el) + "° · aspetto i fari (al massimo 3 s)");
                work.postDelayed(() -> {
                    if (startWaiting) redecide("3 s senza fari leggibili");
                }, START_WAIT_MS);
            } else {
                evaluate(true);
            }
        }
        return applied == null || applied;
    }

    /** Valuta le fonti; con immediate = true applica subito (avvio), altrimenti con la regola (Brain). */
    public synchronized void evaluate(boolean immediate) {
        if (startWaiting && !immediate) return;   // 1.4.1: all'avvio decide redecide (fari leggibili o 3 s)
        boolean target;
        try {
            target = compute();
        } catch (Throwable e) {
            Diag.error("tema.stato", e.toString());
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (applied == null || immediate && applied != target) {
            brain.applied = target;
            brain.appliedAt = now;
            applyNow(target, applied == null ? "avvio" : "subito");
            return;
        }
        DayNightLogic.Brain.Out o = brain.step(now, lastSunElevation, sunRising, VehicleClient.lights(), luxState(lastSunElevation), target, clock());
        logDecision(o.why);
        if (o.changed) {
            boolean v = brain.applied;
            applyNow(v, o.why);
            Listener l = listener;
            // la ricostruzione della home si fa sul thread principale
            if (l != null) h.post(() -> l.onThemeChange(v));
        } else if (brain.pending != null) {
            work.postDelayed(() -> evaluate(false), Math.max(300, CONFIRM_MS - (now - brain.pendingSince) + 300));
        }
        writeDiag();
        if (now - candidatesAt > CANDIDATES_EVERY_MS || candidatesAt == 0) {
            candidatesAt = now;
            new Thread(this::candidates, "mg4-tema-candidati").start();   // letture lente fuori dal thread principale
        }
    }

    /** Per le prove: ora finta (0 = ora vera). */
    static volatile long testWall;

    private static long wall() {
        return testWall != 0 ? testWall : System.currentTimeMillis();
    }

    /** Per le prove. */
    static synchronized void resetForTest() {
        if (instance != null) instance.work.removeCallbacksAndMessages(null);
        instance = null;
    }

    private static String clock() {
        return new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
    }

    private String lastWhyLogged = "";

    /** 1.4.1 (punto 9f): una riga quando cambia il motivo della regola (passaggio unico, seguito dell'auto, attesa). */
    private void logDecision(String why) {
        if (why == null || why.equals(lastWhyLogged)) return;
        lastWhyLogged = why;
        Diag.put("tema.decisione", "regola: " + why);
    }

    /** 1.4.1: per controllo.tema. */
    public String historyCheck() {
        return brain.history();
    }

    /** 1.4.3 (punto 7): «tempo dell'ultimo cambio: N s dalla causa». */
    public String lastDelayTxt() {
        long d = brain.lastDelayMs;
        return d < 0 ? "tempo dell'ultimo cambio: nessun cambio in questo avvio" : "tempo dell'ultimo cambio: " + d / 1000 + " s dalla causa";
    }

    public boolean historyOk() {
        return brain.reversal == null && brain.late == null;
    }

    // ---- 1.0.3: letture per il Controllo funzioni ------------------------------------------------

    private volatile double lastSunElevation = Double.NaN;
    private volatile boolean sunRising;

    /** Fonte usata adesso (testo del log). */
    public String source() {
        return source;
    }

    /** Tema automatico applicato: true giorno, false notte, null non ancora deciso. */
    public Boolean applied() {
        return applied;
    }

    public double sunElevation() {
        return lastSunElevation;
    }

    /** 1.1.0: la decisione di adesso viene dal sensore di luce (galleria). */
    public boolean tunnelNow() {
        return tunnel;
    }

    /** 1.1.0: motivo della decisione di adesso (per il Controllo funzioni). */
    public String reason() {
        return reason;
    }

    public boolean uiStuck() {
        return sp.getBoolean(K_UI_STUCK, false);
    }

    private void applyNow(boolean day, String how) {
        applied = day;
        sp.edit().putBoolean(K_LAST_DAY, day).apply();   // 1.4.1: tema dell'ultimo viaggio, per l'avvio
        lastChange = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date()) + " (" + how + ")";
        writeDiag();
        syncSystem("decisione del launcher (" + how + ")");
    }

    // ---- 1.0.4 (punto A): il tema si scrive nel sistema ------------------------------------------

    private volatile String sysTxt = "non ancora scritto";

    /**
     * Scrive nel sistema il tema effettivo (scelta manuale Giorno/Notte, altrimenti quello automatico) con
     * UiModeManager.setNightMode(MODE_NIGHT_YES/NO), così Clima, MG4 Control, le app SAIC e la tendina seguono da sole.
     * Si scrive solo quando il valore del sistema è diverso (ogni scrittura cambia la configurazione di tutte le app):
     * alle decisioni del launcher, all'avvio e quando cambia la scelta manuale; mai a ogni giro.
     * Serve il permesso MODIFY_DAY_NIGHT_MODE (firma platform). Se non riesce si scrive nel log e si va avanti.
     */
    public void syncSystem(String why) {
        work.post(() -> {
            driftWrites.clear();   // 1.0.8: nuova decisione del launcher → la protezione dal ping-pong riparte
            driftStopped = false;
            String mode = sp.getString("theme", "auto");
            Boolean day = "giorno".equals(mode) ? Boolean.TRUE : "notte".equals(mode) ? Boolean.FALSE : applied;
            if (day == null) return;
            String at = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
            try {
                android.app.UiModeManager um = (android.app.UiModeManager) ctx.getSystemService(Context.UI_MODE_SERVICE);
                int want = day ? android.app.UiModeManager.MODE_NIGHT_NO : android.app.UiModeManager.MODE_NIGHT_YES;
                int now = um.getNightMode();
                if (now == want) {
                    sysTxt = "già " + (day ? "giorno" : "notte") + " · controllato alle " + at + " · " + why;
                } else {
                    um.setNightMode(want);
                    int after = um.getNightMode();
                    sysTxt = "scritto " + (day ? "giorno" : "notte") + " · alle " + at + " · esito " + (after == want ? "ok"
                            : "errore (il sistema dice ancora " + nightName(after) + ")") + " · " + why;
                }
            } catch (Throwable e) {
                sysTxt = "scritto " + (day ? "giorno" : "notte") + " · alle " + at + " · esito errore " + e.getClass().getSimpleName()
                        + " · " + why;
            }
            Diag.put("tema.sistema", sysTxt);
            // il valore salvato non basta: 3 s dopo si guarda il tema davvero applicato (Configuration.uiMode)
            final Boolean want = day;
            work.postDelayed(() -> {
                int ui = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
                Boolean eff = ui == Configuration.UI_MODE_NIGHT_NO ? Boolean.TRUE : ui == Configuration.UI_MODE_NIGHT_YES ? Boolean.FALSE : null;
                appliedOk = eff != null && eff.equals(want);
                Diag.put("tema.sistema", sysTxt + " · applicato davvero: " + (eff == null ? "non definito" : eff ? "giorno" : "notte")
                        + (appliedOk ? "" : " (DIVERSO da quello scritto)"));
            }, 3000);
        });
    }

    // ---- 1.0.8 (punto 3): tema del sistema cambiato da un'altra app ------------------------------------------
    //
    // Se il sistema non è più sul tema deciso dal launcher, si riscrive. Al massimo 3 riscritture in 10 minuti: dopo si
    // smette (un'altra app continua a cambiarlo) fino alla prossima decisione del launcher. Solo sul thread "work".
    private static final int DRIFT_MAX = 3;
    private static final long DRIFT_WINDOW_MS = 10 * 60_000L;
    private final java.util.ArrayDeque<Long> driftWrites = new java.util.ArrayDeque<>();
    private boolean driftStopped;

    private void checkDrift(String when) {
        String mode = sp.getString("theme", "auto");
        Boolean day = "giorno".equals(mode) ? Boolean.TRUE : "notte".equals(mode) ? Boolean.FALSE : applied;
        if (day == null || driftStopped) return;
        try {
            android.app.UiModeManager um = (android.app.UiModeManager) ctx.getSystemService(Context.UI_MODE_SERVICE);
            int want = day ? android.app.UiModeManager.MODE_NIGHT_NO : android.app.UiModeManager.MODE_NIGHT_YES;
            int now = um.getNightMode();
            if (now == want) return;
            // 1.4.1 (punto 9c): col tema automatico il cambio fatto dall'auto (non scritto dal launcher) si SEGUE, non si
            // ribalta: è un'informazione (probabilmente il sensore di luce dell'auto) valida fino al prossimo cambio vero
            // di fari o di fascia del sole. La scelta manuale invece si rimette come prima
            if ("auto".equals(mode) && (now == android.app.UiModeManager.MODE_NIGHT_YES || now == android.app.UiModeManager.MODE_NIGHT_NO)) {
                boolean carDay = now == android.app.UiModeManager.MODE_NIGHT_NO;
                synchronized (this) {
                    brain.carSays(carDay, lastSunElevation, VehicleClient.lights());
                    applied = carDay;
                    sp.edit().putBoolean(K_LAST_DAY, carDay).apply();
                    lastChange = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date()) + " (cambio fatto dall'auto, seguito)";
                }
                sysTxt = "il sistema è passato a " + nightName(now) + " senza il launcher (probabilmente l'auto) alle " + clock()
                        + ": seguito, non ribaltato (fino al prossimo cambio dei fari o del sole) · " + when;
                Diag.put("tema.sistema", sysTxt);
                writeDiag();
                Listener l = listener;
                if (l != null) h.post(() -> l.onThemeChange(carDay));
                return;
            }
            long t = SystemClock.elapsedRealtime();
            while (!driftWrites.isEmpty() && t - driftWrites.peekFirst() > DRIFT_WINDOW_MS) driftWrites.removeFirst();
            if (driftWrites.size() >= DRIFT_MAX) {
                driftStopped = true;
                Diag.put("tema.sistema", "un'altra app continua a cambiarlo (" + DRIFT_MAX + " riscritture in 10 minuti): "
                        + "smetto fino alla prossima decisione del launcher · il sistema ora è " + nightName(now));
                return;
            }
            driftWrites.addLast(t);
            um.setNightMode(want);
            int after = um.getNightMode();
            String at = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
            sysTxt = "riallineato: il sistema era passato a " + nightName(now) + " da solo · scritto " + (day ? "giorno" : "notte")
                    + " alle " + at + " · esito " + (after == want ? "ok" : "errore (ancora " + nightName(after) + ")") + " · " + when;
            Diag.put("tema.sistema", sysTxt);
        } catch (Throwable e) {
            Diag.error("tema.sistema", "riallineamento: " + e.getClass().getSimpleName());
        }
    }

    private volatile boolean appliedOk = true;

    /** True se il tema effettivo della configurazione corrisponde a quello scritto (ultimo controllo). */
    public boolean systemApplied() {
        return appliedOk;
    }

    private static String nightName(int m) {
        return m == android.app.UiModeManager.MODE_NIGHT_YES ? "notte" : m == android.app.UiModeManager.MODE_NIGHT_NO ? "giorno"
                : m == android.app.UiModeManager.MODE_NIGHT_AUTO ? "auto" : String.valueOf(m);
    }

    /** Per il Controllo funzioni: [tema voluto (true giorno), tema del sistema riletto], null se non deciso o non leggibile. */
    public Boolean[] systemCheck() {
        String mode = sp.getString("theme", "auto");
        Boolean day = "giorno".equals(mode) ? Boolean.TRUE : "notte".equals(mode) ? Boolean.FALSE : applied;
        Boolean sys = null;
        try {
            int m = ((android.app.UiModeManager) ctx.getSystemService(Context.UI_MODE_SERVICE)).getNightMode();
            sys = m == android.app.UiModeManager.MODE_NIGHT_NO ? Boolean.TRUE : m == android.app.UiModeManager.MODE_NIGHT_YES ? Boolean.FALSE : null;
        } catch (Throwable ignored) {
        }
        return new Boolean[]{day, sys};
    }

    public String systemTxt() {
        return sysTxt;
    }

    // ------------------------------------------------------------------------------------------

    private String uiTxt = "?", mgrTxt = "?", nightPropTxt = "?", lightsTxt = "?", sunTxt = "?";

    private boolean compute() {
        // a) sistema
        int ui = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        int uiNight = ui == Configuration.UI_MODE_NIGHT_YES ? 1 : ui == Configuration.UI_MODE_NIGHT_NO ? 0 : -1;
        uiTxt = uiNight == 1 ? "notte" : uiNight == 0 ? "giorno" : "non definito";
        int mgr = -1;
        try {
            android.app.UiModeManager um = (android.app.UiModeManager) ctx.getSystemService(Context.UI_MODE_SERVICE);
            int m = um.getNightMode();
            mgr = m == android.app.UiModeManager.MODE_NIGHT_YES ? 1 : m == android.app.UiModeManager.MODE_NIGHT_NO ? 0 : -1;
            mgrTxt = mgr == 1 ? "notte" : mgr == 0 ? "giorno" : m == android.app.UiModeManager.MODE_NIGHT_AUTO ? "auto" : String.valueOf(m);
        } catch (Throwable e) {
            mgrTxt = "?";
        }
        int nightProp = Integer.MIN_VALUE;
        CarProps p = VehicleClient.carProps();
        if (p != null && p.ready()) nightProp = p.getBoolQuiet(CarProps.NIGHT_MODE);
        nightPropTxt = nightProp == 1 ? "notte" : nightProp == 0 ? "giorno" : "non c'è";
        long wall = wall();
        trackUiChanges(uiNight, wall);

        // c) sole (calcolato sempre, serve anche ai fari e alla diagnostica)
        double[] loc = location();
        Sun sun = sun(loc[0], loc[1], wall);
        lastSunElevation = sun.elevation;
        sunRising = sun(loc[0], loc[1], wall + 10 * 60_000L).elevation > sun.elevation;   // 1.4.1: alba o tramonto
        sunTxt = "alba " + sun.rise + " · tramonto " + sun.set + " · sole a " + Math.round(sun.elevation) + "° (" + (loc[2] == 1 ? "posizione"
                : loc[2] == 2 ? "ultima posizione salvata" : "fuso orario/Italia") + ")";

        // b) fari
        int lights = VehicleClient.lights();
        if (SimCar.on() && SimCar.scenario() != SimCar.Scenario.REALE) {
            lastSunElevation = sun.elevation = SimCar.scenario().sun;
            lights = SimCar.scenario().lights ? 1 : 0;
        }
        lightsTxt = lights == 1 ? "accesi" : lights == 0 ? "spenti" : "non leggibili";

        // 1.0.4 (punto A): uiMode del sistema NON è più una fonte: lo decidiamo noi e lo SCRIVIAMO nel sistema
        // (syncSystem). uiMode, UiModeManager e NIGHT_MODE restano solo nel log.
        uiStuckTxt = "";
        DayNightLogic.Decision d = DayNightLogic.decide(lastSunElevation, lights, luxState(lastSunElevation));
        tunnel = d.tunnel;
        reason = d.reason;
        source = "sole " + Math.round(sun.elevation) + "° · fari " + lightsTxt + " · sensore di luce " + luxTxt();
        String dec = (d.day ? "giorno" : "notte") + " · " + d.reason;
        if (!dec.equals(lastDecision)) {
            // una riga solo quando cambia la scelta o il motivo, non a ogni giro
            lastDecision = dec;
            long lc = brain.lightsChangedAt;
            Diag.put("tema.decisione", "sole " + String.format(Locale.US, "%.1f", sun.elevation) + "° (" + (sunRising ? "sale" : "scende")
                    + ") · fari " + lightsTxt + (lc != 0 ? " (cambiati " + (SystemClock.elapsedRealtime() - lc) / 1000 + " s fa)" : "")
                    + " · sensore di luce " + luxTxt() + " → fasce: " + dec);
        }
        return d.day;
    }

    // ---- 1.1.0: sensore di luce per la galleria -------------------------------------------------------------------

    private android.hardware.SensorManager luxSm;
    private android.hardware.SensorEventListener luxListener;
    private volatile float lux = Float.NaN;
    private boolean luxPosted;

    private void startLightSensor() {
        if (luxListener != null) return;
        try {
            luxSm = (android.hardware.SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
            android.hardware.Sensor light = luxSm == null ? null : luxSm.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT);
            if (light == null) return;
            luxListener = new android.hardware.SensorEventListener() {
                @Override
                public void onSensorChanged(android.hardware.SensorEvent e) {
                    if (e.values == null || e.values.length == 0) return;
                    onLux(e.values[0]);   // già sul thread "work" (registerListener con il suo Handler)
                }

                @Override
                public void onAccuracyChanged(android.hardware.Sensor s, int a) {
                }
            };
            // un evento al secondo basta (SENSOR_DELAY_NORMAL è 200 ms): 1 s in microsecondi
            luxSm.registerListener(luxListener, light, 1_000_000, work);
        } catch (Throwable e) {
            luxListener = null;
            Diag.error("tema.decisione", "sensore di luce: " + e.getClass().getSimpleName());
        }
    }

    private void stopLightSensor() {
        try {
            if (luxSm != null && luxListener != null) luxSm.unregisterListener(luxListener);
        } catch (Throwable ignored) {
        }
        luxListener = null;
    }

    /** Sul thread "work". Tiene i tempi di buio/luce e, passati i 10 s col sole alto, rivaluta subito. */
    private void onLux(float v) {
        lux = v;
        long now = SystemClock.elapsedRealtime();
        if (v >= LUX_DAY && lastSunElevation > SUN_HIGH && !sp.getBoolean(K_LUX_OK, false)) {
            sp.edit().putBoolean(K_LUX_OK, true).apply();
            Diag.put("tema.decisione", "sensore di luce affidabile: " + Math.round(v) + " lux col sole a " + Math.round(lastSunElevation)
                    + "° (da ora vale per la galleria)");
        }
        luxTimer.sample(v, now);
        // rivalutazione quando il buio (20 s) o la luce (5 s) compie la sua durata (una volta, non a ogni evento)
        boolean ripe = luxTimer.ripe(now);
        if (ripe && !luxPosted && sp.getBoolean(K_LUX_OK, false) && lastSunElevation > SUN_HIGH) {
            luxPosted = true;
            evaluate(false);
        }
        if (!ripe) luxPosted = false;
    }

    /** 1.4.3 (punto 7): tempi del sensore di luce (regola pura in DayNightLogic). Solo sul thread "work". */
    private final DayNightLogic.LuxTimer luxTimer = new DayNightLogic.LuxTimer();

    private int luxState(double elevation) {
        if (SimCar.on() && SimCar.scenario() != SimCar.Scenario.REALE) return SimCar.scenario().lux;
        long now = SystemClock.elapsedRealtime();
        brain.luxAgeMs = luxTimer.age(now);
        return luxTimer.state(now, elevation, sp.getBoolean(K_LUX_OK, false));
    }

    private String luxTxt() {
        if (luxListener == null) return "assente";
        float v = lux;
        String n = Float.isNaN(v) ? "in lettura" : Math.round(v) + " lux";
        return n + (sp.getBoolean(K_LUX_OK, false) ? "" : " (non usato: non ha mai misurato la luce del giorno)");
    }

    // ---- uiMode bloccato (1.0.3) ----------------------------------------------------------------

    /** Tempo di accensione senza cambi di uiMode oltre il quale, se contraddice il sole, uiMode è considerato bloccato. */
    private static final long UI_STUCK_ON_MS = 12L * 60 * 60 * 1000;
    private static final String K_UI_LAST = "temaUiUltimo", K_UI_CHANGED_AT = "temaUiCambiatoAlle", K_UI_ON_MS = "temaUiAccesoMs",
            K_UI_STUCK = "temaUiBloccato", K_UI_STUCK_WHY = "temaUiBloccatoPerche";
    private long onTickAt, onPending, onSavedAt;
    private String uiStuckTxt = "";

    /**
     * Conta il tempo di accensione da quando uiMode è cambiato l'ultima volta (giorno↔notte), anche tra un'accensione e
     * l'altra. Il tempo a auto spenta non conta: tra due giri si aggiunge al massimo 3 volte l'intervallo del controllo.
     */
    private void trackUiChanges(int uiNight, long wall) {
        long now = SystemClock.elapsedRealtime();
        if (onTickAt > 0) onPending += Math.max(0, Math.min(now - onTickAt, 3 * TICK_MS));
        onTickAt = now;
        if (uiNight < 0) return;
        int last = sp.getInt(K_UI_LAST, -1);
        SharedPreferences.Editor e = null;
        if (last != uiNight) {
            e = sp.edit().putInt(K_UI_LAST, uiNight);
            if (last >= 0) {
                // cambio reale: si azzera il conteggio e uiMode torna affidabile
                e.putLong(K_UI_CHANGED_AT, wall).putLong(K_UI_ON_MS, 0).putBoolean(K_UI_STUCK, false).remove(K_UI_STUCK_WHY);
                onPending = 0;
                onSavedAt = now;
            }
        }
        if (onPending > 0 && (now - onSavedAt > 5 * 60_000L || e != null)) {
            if (e == null) e = sp.edit();
            e.putLong(K_UI_ON_MS, sp.getLong(K_UI_ON_MS, 0) + onPending);
            onPending = 0;
            onSavedAt = now;
        }
        if (e != null) e.apply();
    }

    private String uiHistoryTxt() {
        long at = sp.getLong(K_UI_CHANGED_AT, 0);
        long onH = (sp.getLong(K_UI_ON_MS, 0) + onPending) / 3_600_000L;
        return "ultimo cambio uiMode " + (at == 0 ? "mai visto" : new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(at)))
                + " (" + onH + " h di accensione da allora)";
    }

    private void writeDiag() {
        String mode = sp.getString("theme", "auto");
        String manual = "giorno".equals(mode) ? "scelta manuale Giorno (ha la precedenza) · automatico: " : "notte".equals(mode)
                ? "scelta manuale Notte (ha la precedenza) · automatico: " : "";
        Diag.put("tema.stato", manual + "fonte " + source + (uiStuckTxt.isEmpty() ? "" : " · " + uiStuckTxt) + " · " + uiHistoryTxt()
                + " · uiMode " + uiTxt + " · UiModeManager " + mgrTxt + " · NIGHT_MODE " + nightPropTxt
                + " · fari " + lightsTxt + " · " + sunTxt + " · applicato " + (applied == null ? "—" : applied ? "giorno" : "notte")
                + (brain.pending != null ? " (in conferma: " + (brain.pending ? "giorno" : "notte") + ")" : "") + " · ultimo cambio " + lastChange
                + " · " + brain.history());
    }

    // ---- posizione ---------------------------------------------------------------------------

    private void ensureLocationPermission() {
        for (String perm : new String[]{"android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION"}) {
            if (ctx.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED) continue;
            try {
                android.content.pm.PackageManager pm = ctx.getPackageManager();
                pm.getClass().getMethod("grantRuntimePermission", String.class, String.class, android.os.UserHandle.class)
                        .invoke(pm, ctx.getPackageName(), perm, android.os.Process.myUserHandle());
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * 1.3.1 (meteo): posizione che il launcher tiene per il tema dal sole, {lat, lon}, null se non c'è (si usa solo
     * arrotondata a 0,1° e solo per Open-Meteo).
     */
    public static double[] savedPosition(Context c) {
        try {
            SharedPreferences p = c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
            if (!p.contains(K_LAT)) return null;
            return new double[]{p.getFloat(K_LAT, 0), p.getFloat(K_LON, 0)};
        } catch (Throwable e) {
            return null;
        }
    }

    /** {lat, lon, tipo}: tipo 1 = posizione attuale, 2 = ultima salvata, 0 = fuso orario/Italia. */
    private double[] location() {
        try {
            android.location.LocationManager lm = (android.location.LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            android.location.Location best = null;
            if (lm != null) {
                for (String prov : lm.getProviders(false)) {
                    try {
                        android.location.Location l = lm.getLastKnownLocation(prov);
                        if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (best != null && (best.getLatitude() != 0 || best.getLongitude() != 0)) {
                sp.edit().putFloat(K_LAT, (float) best.getLatitude()).putFloat(K_LON, (float) best.getLongitude()).apply();
                return new double[]{best.getLatitude(), best.getLongitude(), 1};
            }
        } catch (Throwable ignored) {
        }
        if (sp.contains(K_LAT)) return new double[]{sp.getFloat(K_LAT, 0), sp.getFloat(K_LON, 0), 2};
        TimeZone tz = TimeZone.getDefault();
        String id = tz.getID();
        if (id == null || id.equals("Europe/Rome") || id.equals("GMT") || id.equals("UTC")) return new double[]{ITALY_LAT, ITALY_LON, 0};
        // longitudine dal fuso (15° per ora), latitudine dell'Italia
        double lon = tz.getRawOffset() / 3_600_000.0 * 15.0;
        return new double[]{ITALY_LAT, lon, 0};
    }

    // ---- sole (formule NOAA semplificate, precisione di qualche minuto) ------------------------

    static final class Sun {
        double elevation;
        String rise = "—", set = "—";
    }

    static Sun sun(double lat, double lon, long wallMs) {
        Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        u.setTimeInMillis(wallMs);
        int doy = u.get(Calendar.DAY_OF_YEAR);
        double hour = u.get(Calendar.HOUR_OF_DAY) + u.get(Calendar.MINUTE) / 60.0 + u.get(Calendar.SECOND) / 3600.0;
        double g = 2 * Math.PI / 365.0 * (doy - 1 + (hour - 12) / 24.0);
        double eq = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g) - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g));
        double decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g) + 0.000907 * Math.sin(2 * g)
                - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g);
        double tst = hour * 60 + eq + 4 * lon;
        double ha = Math.toRadians(tst / 4.0 - 180);
        double la = Math.toRadians(lat);
        double cosZ = Math.sin(la) * Math.sin(decl) + Math.cos(la) * Math.cos(decl) * Math.cos(ha);
        Sun s = new Sun();
        s.elevation = 90 - Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cosZ))));
        double c = Math.cos(Math.toRadians(90.833)) / (Math.cos(la) * Math.cos(decl)) - Math.tan(la) * Math.tan(decl);
        if (c >= -1 && c <= 1) {
            double ha0 = Math.toDegrees(Math.acos(c));
            s.rise = localTime(u, 720 - 4 * (lon + ha0) - eq);
            s.set = localTime(u, 720 - 4 * (lon - ha0) - eq);
        }
        return s;
    }

    private static String localTime(Calendar utcDay, double minutesUtc) {
        Calendar c = (Calendar) utcDay.clone();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        long ms = c.getTimeInMillis() + Math.round(minutesUtc * 60_000);
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(ms));
    }

    // ---- tema.candidati: tutti i segnali giorno/notte che si riescono a leggere -------------------

    private void candidates() {
        StringBuilder sb = new StringBuilder();
        CarProps p = VehicleClient.carProps();
        if (p != null && p.ready()) {
            sb.append("NIGHT_MODE ").append(val(p.getBoolQuiet(CarProps.NIGHT_MODE)));
            sb.append(" · HEADLIGHTS_STATE ").append(val(p.getIntSafe(CarProps.HEADLIGHTS_STATE)));
            sb.append(" · HEADLIGHTS_SWITCH ").append(val(p.getIntSafe(CarProps.HEADLIGHTS_SWITCH)));
            sb.append(" · DISPLAY_BRIGHTNESS ").append(val(p.getIntSafe(CarProps.DISPLAY_BRIGHTNESS)));
        } else {
            sb.append("CarService non pronto");
        }
        sb.append(" · fari (servizio) ").append(VehicleClient.lightsDescription());
        // sensore di luce (1.1.0: letto di continuo per la galleria)
        sb.append(" · sensore di luce ").append(luxTxt());
        // impostazioni di sistema legate a giorno/notte o luminosità
        sb.append(" · impostazioni ").append(settingsMatching());
        try {
            sb.append(" · ui_night_mode ").append(android.provider.Settings.Secure.getString(ctx.getContentResolver(), "ui_night_mode"));
        } catch (Throwable ignored) {
        }
        sb.append(" · broadcast: cambio di configurazione (uiMode) ascoltato dall'activity");
        Diag.put("tema.candidati", sb.toString());
    }

    private static String val(int v) {
        return v == Integer.MIN_VALUE ? "non c'è" : String.valueOf(v);
    }

    private String settingsMatching() {
        StringBuilder sb = new StringBuilder();
        for (String table : new String[]{"system", "secure", "global"}) {
            android.database.Cursor c = null;
            try {
                c = ctx.getContentResolver().query(android.net.Uri.parse("content://settings/" + table), new String[]{"name", "value"}, null, null, null);
                if (c == null) continue;
                while (c.moveToNext()) {
                    String n = c.getString(0);
                    if (n == null) continue;
                    String l = n.toLowerCase(Locale.ROOT);
                    if (l.contains("night") || l.contains("day_") || l.contains("dark") || l.contains("brightness") || l.contains("daynight")
                            || l.contains("theme") || l.contains("lamp") || l.contains("headlight")) {
                        if (sb.length() > 0) sb.append(", ");
                        sb.append(table).append('/').append(n).append('=').append(c.getString(1));
                        if (sb.length() > 900) return sb.append("…").toString();
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.close();
            }
        }
        return sb.length() == 0 ? "nessuna" : sb.toString();
    }
}
