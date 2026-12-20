// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 1.3.7: moduli di STUDIO, solo letture (regola di Ernesto: prima si studia, poi si sviluppa). Nessun comando all'auto,
 * nessun comando alla SystemUI, nessuna finestra, nessun broadcast, nessuna voce nelle impostazioni.
 * <ul>
 *   <li><b>studio.finestrini</b> (punto 8A): una volta per accensione, ad auto ferma in P, legge le quattro posizioni dei
 *   finestrini (IVehicleControlService getDriveWindow 5, getPassengerWindow 7, getLeftRearWindow 9, getRightRearWindow
 *   11) e getWindowControl (IVehicleConditionService 25). All'uscita da READY con la leva in P rilegge a 5, 20, 40 e
 *   60 s per vedere se le letture funzionano anche dopo.</li>
 *   <li><b>studio.climaAvvio</b> (punto 8B): nei primi 60 s dopo l'accensione, se la schermata clima («hvac page» della
 *   SystemUI) compare, dopo quanti secondi, e se da sola o dopo un tasto.</li>
 *   <li><b>studio.systemui</b> (punto 9): identità della SystemUI, interfaccia del pannello clima (solo
 *   getInterfaceDescriptor e pingBinder), accensione del clima con la finestra «hvac page» a 200/500/1000/2000 ms,
 *   tendina «expand page» aperta/chiusa con l'evento di poco prima, ricarica wireless (getWirelessChargeStat 62).</li>
 * </ul>
 * Limiti: righe con l'ora al millisecondo; studio.systemui al massimo 200 righe al giorno; tutti i moduli si spengono da
 * soli 14 giorni dopo il primo avvio della versione installata (1.3.8: si conta di nuovo da capo); niente letture in
 * retromarcia o con una telecamera davanti; ogni lettura che fallisce o supera 300 ms scrive una riga e si salta.
 * <p>
 * 1.3.8 (punto 2): riga studio.systemui.avvio con lo stato del bootloader (sole proprietà di sistema); l'accensione del
 * clima arriva dall'avviso del servizio clima (segnale 4001, ora al millisecondo) e non più dalla lettura ogni 2 s; le
 * finestre «hvac page» ed «expand page» si leggono con un dumpsys mirato (SysWindows), perché le finestre
 * dell'accessibilità non le mostravano.
 */
public final class Studio {
    static final long DAYS_14 = 14L * 24 * 3600_000L;
    /** 1.3.8: i 14 giorni partono dal primo avvio di questa versione. */
    static final String FIRST_KEY = "primoAvvio138", VERSION = "1.3.8";
    static final long EXPAND_MIN_MS = 2000;
    static final String[] BOOT_PROPS = {"ro.boot.verifiedbootstate", "ro.boot.flash.locked", "ro.boot.vbmeta.device_state", "ro.boot.veritymode"};
    static final int SYSUI_MAX_PER_DAY = 200;
    static final long SLOW_MS = 300;
    private static final String SYSUI = "com.android.systemui";
    private static final String START_SERVICE = "com.android.systemui.StartActivityService";
    private static final String START_ACTION = "com.android.systemui.saicmotor.action.StartActivity";
    private static final String HVAC_TITLE = "hvac page", EXPAND_TITLE = "expand page";
    private static final String CTRL = "com.saicmotor.sdk.vehiclesettings.IVehicleControlService";
    private static final String COND = "com.saicmotor.sdk.vehiclesettings.IVehicleConditionService";
    private static final String CHG = "com.saicmotor.sdk.vehiclesettings.IVehicleChargingService";
    static final String[] WIN_NAMES = {"guidatore", "passeggero", "posteriore sx", "posteriore dx"};
    static final int[] WIN_CODES = {5, 7, 9, 11};
    static final int WINDOW_CONTROL = 25, WIRELESS = 62;
    static final String[] WIRELESS_TEXT = {"0 riservato", "1 in attesa", "2 in carica", "3 sovratensione", "4 sottotensione",
            "5 oggetto estraneo", "6 sovratemperatura", "7 altro guasto", "8 bloccata dalla chiave (PEPS)"};

    private static volatile Context app;
    private static volatile Handler h;
    private static volatile boolean off;
    private static volatile String offWhy = "";
    private static volatile String descriptor = "", sysuiVer = "";
    /** Per le prove: ora finta (null = vera). */
    static volatile java.util.function.LongSupplier testNow;

    // eventi recenti (per "cosa è successo poco prima")
    private static volatile String lastFg = "";
    private static volatile long lastFgAt, lastHvacCmdAt, lastProjAt, lastReverseAt, lastKeyAt, lastSysClickAt;
    private static volatile String lastHvacCmd = "", lastProj = "", lastKey = "";

    private Studio() {}

    static long now() {
        java.util.function.LongSupplier t = testNow;
        return t != null ? t.getAsLong() : System.currentTimeMillis();
    }

    static String ms(long t) {
        return new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date(t));
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("mg4studio", Context.MODE_PRIVATE);
    }

    /** true se gli studi sono ancora attivi (14 giorni dal primo avvio della 1.3.7). */
    static boolean active(Context c) {
        if (off) return false;
        try {
            SharedPreferences p = sp(c);
            long first = p.getLong(FIRST_KEY, 0);
            if (first == 0) {
                first = now();
                p.edit().putLong(FIRST_KEY, first).apply();
            }
            if (now() - first > DAYS_14) {
                off = true;
                offWhy = "spento da solo: 14 giorni dal primo avvio della " + VERSION + " (" + new SimpleDateFormat("dd/MM", Locale.ROOT).format(new Date(first)) + ")";
                Diag.put("studio.systemui", offWhy);
                return false;
            }
            return true;
        } catch (Throwable e) {
            off = true;
            offWhy = "preferenze non leggibili (" + e.getClass().getSimpleName() + ")";
            return false;
        }
    }

    /** Righe studio.systemui di oggi (al massimo 200). */
    static boolean sysuiLine(String text) {
        return line("studio.systemui", text);
    }

    /** Riga con la chiave data (studio.systemui o studio.systemui.avvio), nel conto delle 200 del giorno. */
    static boolean line(String key, String text) {
        Context c = app;
        if (c == null) return false;
        try {
            SharedPreferences p = sp(c);
            String day = new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(new Date(now()));
            int n = day.equals(p.getString("giorno", "")) ? p.getInt("righe", 0) : 0;
            if (n >= SYSUI_MAX_PER_DAY) return false;
            n++;
            p.edit().putString("giorno", day).putInt("righe", n).apply();
            Diag.put(key, ms(now()) + " " + text + (n == SYSUI_MAX_PER_DAY ? " · (200 righe oggi: basta fino a domani)" : ""));
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    static int linesToday() {
        Context c = app;
        if (c == null) return 0;
        SharedPreferences p = sp(c);
        String day = new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(new Date(now()));
        return day.equals(p.getString("giorno", "")) ? p.getInt("righe", 0) : 0;
    }

    // ---- avvio ---------------------------------------------------------------------------------------------------

    /** Dal servizio di accessibilità, una volta per processo dopo lo sblocco. */
    public static synchronized void start(AccessibilityService svc) {
        if (h != null) return;
        app = svc.getApplicationContext();
        if (!active(app)) return;
        HandlerThread t = new HandlerThread("mg4-studio");
        t.start();
        h = new Handler(t.getLooper());
        h.postDelayed(Studio::startupInfo, 15_000);   // dopo l'avvio, a sistema calmo
        // 1.3.8: clima e ricarica wireless dagli avvisi del servizio dell'auto (VehicleEvents ha anche il ripiego)
        VehicleEvents.add(EVENTS);
    }

    private static final VehicleEvents.Listener EVENTS = new VehicleEvents.Listener() {
        @Override
        public void onHvacPower(int power, long at) {
            hvacPowerAt(power, at, true);
        }

        @Override
        public void onWireless(int value, long at) {
            wirelessChanged(value);
        }
    };

    /** 1.3.8: tendina «expand page» della SystemUI vista aperta all'ultima lettura. */
    public static boolean expandOpen() {
        return expandShown;
    }

    static boolean familyA(Context c) {
        try {
            c.getPackageManager().getServiceInfo(new ComponentName(SYSUI, START_SERVICE), 0);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Punto 9: una volta all'avvio. */
    static void startupInfo() {
        Context c = app;
        if (c == null || !active(c)) return;
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(SYSUI, 0);
            boolean upd = (pi.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            sysuiVer = pi.versionName;
            sysuiLine("avvio · SystemUI " + pi.versionName + " (" + pi.getLongVersionCode() + ") · " + pi.applicationInfo.sourceDir
                    + " · aggiornata in /data " + (upd ? "SÌ" : "no") + " · ultimo aggiornamento "
                    + new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(new Date(pi.lastUpdateTime)));
        } catch (Throwable e) {
            sysuiLine("avvio · SystemUI non letta (" + e.getClass().getSimpleName() + ")");
        }
        StringBuilder comp = new StringBuilder();
        for (String a : new String[]{START_ACTION, "com.android.systemui.service.MESSENGER", "com.android.systemui.service.SYNC_MESSENGER"}) {
            boolean there = false;
            try {
                there = c.getPackageManager().resolveService(new Intent(a).setPackage(SYSUI), 0) != null;
            } catch (Throwable ignored) {
            }
            comp.append(comp.length() == 0 ? "" : " · ").append(a.substring(a.lastIndexOf('.') + 1)).append(there ? " sì" : " no");
        }
        sysuiLine("componenti · " + comp + " · famiglia " + (familyA(c) ? "A (pannello clima «hvac page»)" : "non A"));
        bootLine();
        readDescriptor(c);
        statusBarDump();
    }

    /** 1.3.8 (punto 2): stato del bootloader e dell'avvio verificato, solo proprietà di sistema (come la versione). */
    static void bootLine() {
        StringBuilder sb = new StringBuilder();
        for (String k : BOOT_PROPS) {
            String v = prop(k);
            sb.append(sb.length() == 0 ? "" : " · ").append(k).append(" = ").append(v == null || v.isEmpty() ? "assente" : v);
        }
        line("studio.systemui.avvio", "bootloader e avvio verificato · " + sb);
    }

    /** Per le prove: proprietà finte (null = vere). */
    static volatile java.util.function.Function<String, String> testProp;

    static String prop(String k) {
        java.util.function.Function<String, String> f = testProp;
        if (f != null) return f.apply(k);
        try {
            return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, k);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Collegamento UNA volta a StartActivityService: solo getInterfaceDescriptor() e pingBinder(), poi si scollega. */
    static void readDescriptor(Context c) {
        if (!familyA(c)) {
            sysuiLine("interfaccia del pannello clima · servizio StartActivityService assente");
            return;
        }
        final long t0 = SystemClock.uptimeMillis();
        ServiceConnection conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder b) {
                Handler hh = h;
                if (hh == null) return;
                ServiceConnection self = this;
                hh.post(() -> {
                    String d;
                    boolean ping;
                    long r0 = SystemClock.uptimeMillis();
                    try {
                        d = b.getInterfaceDescriptor();
                        ping = b.pingBinder();
                    } catch (Throwable e) {
                        d = "errore " + e.getClass().getSimpleName();
                        ping = false;
                    }
                    descriptor = d == null ? "" : d;
                    String kind = "com.saicmotor.sdk.external.IPageService".equals(d) ? "IPageService (openHvac/closeHvac)"
                            : "com.android.systemui.IStartActivityService".equals(d) ? "IStartActivityService (startHvac/stopHVAC)" : "sconosciuta";
                    sysuiLine("interfaccia del pannello clima · " + d + " · " + kind + " · pingBinder " + (ping ? "sì" : "no")
                            + " · lettura " + (SystemClock.uptimeMillis() - r0) + " ms · collegamento " + (r0 - t0) + " ms · scollegato");
                    try {
                        c.unbindService(self);
                    } catch (Throwable ignored) {
                    }
                });
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
            }
        };
        try {
            boolean ok = c.bindService(new Intent(START_ACTION).setComponent(new ComponentName(SYSUI, START_SERVICE)), conn, Context.BIND_AUTO_CREATE);
            if (!ok) sysuiLine("interfaccia del pannello clima · collegamento non riuscito");
        } catch (Throwable e) {
            sysuiLine("interfaccia del pannello clima · collegamento rifiutato (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** dumpsys statusbar (permesso DUMP), una volta, al massimo 300 ms; si tiene solo un riassunto. */
    static void statusBarDump() {
        String out = SysWindows.dump("statusbar", new String[0], SLOW_MS);
        if (out == null) {
            sysuiLine("barra di stato · dumpsys non riuscito o oltre 300 ms: saltato");
            return;
        }
        String disabled = "", icons = "";
        for (String l : out.split("\n")) {
            String t = l.trim();
            if (t.startsWith("mDisabled1=") || t.startsWith("mDisabled2=")) disabled += (disabled.isEmpty() ? "" : " ") + t;
            if (t.startsWith("mIcons")) icons = t;
        }
        boolean bar = out.contains("mBar") || out.contains("registered");
        sysuiLine("barra di stato · dumpsys " + out.length() + " caratteri · " + (disabled.isEmpty() ? "disable —" : disabled)
                + " · barra registrata: " + (bar ? "sì (scritto nel dump)" : "non scritto nel dump di Android 9") + (icons.isEmpty() ? "" : " · " + icons));
    }

    // ---- eventi --------------------------------------------------------------------------------------------------

    /** App davanti sullo schermo centrale. */
    public static void onForeground(String pkg) {
        if (pkg == null) return;
        lastFg = pkg;
        lastFgAt = now();
    }

    /** Comando del pannello clima mandato dal launcher (SysHvacPanel): openHvac / closeHvac. */
    public static void hvacCommand(String what) {
        lastHvacCmd = what;
        lastHvacCmdAt = now();
    }

    /** CarPlay / Android Auto collegato o scollegato. */
    public static void projection(String what) {
        lastProj = what;
        lastProjAt = now();
    }

    /** Tasto al volante (codice SAIC). */
    public static void key(int code) {
        lastKey = "KEY_CODE " + code;
        lastKeyAt = now();
    }

    /** Tocco su un pulsante della SystemUI (per esempio il tasto clima della barra). */
    public static void sysUiClick() {
        lastSysClickAt = now();
    }

    static boolean blocked(Context c) {
        if (SafetyPause.reverse()) return true;
        String fg = lastFg;
        return c != null && OrigCamera.isAnyCamera(c, fg);
    }

    // ---- clima: accensione e pannello (punti 8B e 9) --------------------------------------------------------------

    private static int lastPower = -1;
    private static volatile long ignitionAt, hvacOnAt;
    private static volatile boolean climaReported, hvacShown, expandShown;

    /** Da VehicleClient a ogni lettura (ogni 2 s): ripiego se l'avviso del servizio clima non c'è. */
    public static void hvacPower(int power) {
        hvacPowerAt(power, now(), false);
    }

    /** Accensione del clima 0 → 1 (dall'avviso 4001, ora esatta, o dalla lettura ogni 2 s). */
    static synchronized void hvacPowerAt(int power, long t, boolean fromEvent) {
        int before = lastPower;
        lastPower = power;
        Context c = app;
        Handler hh = h;
        if (c == null || hh == null || before != 0 || power != 1 || !active(c)) return;
        hvacOnAt = t;
        if (blocked(c)) {
            sysuiLine("clima acceso alle " + ms(t) + " · retromarcia o telecamera davanti: niente letture");
            return;
        }
        String fg = lastFg;
        String how = fromEvent ? "avviso 4001 del servizio clima" : "lettura ogni 2 s: ora entro 2 s";
        int[] at = {200, 500, 1000, 2000};
        StringBuilder sb = new StringBuilder();
        long base = SystemClock.uptimeMillis() - Math.max(0, Math.min(2000, now() - t));
        for (int i = 0; i < at.length; i++) {
            final int k = i;
            hh.postAtTime(() -> {
                String w = windowState(HVAC_TITLE);
                sb.append(sb.length() == 0 ? "" : " · ").append(at[k]).append(" ms ").append(w);
                if (k == at.length - 1) sysuiLine("clima acceso (" + how + ") alle " + ms(t) + " · davanti " + fg
                        + " · finestra «hvac page»: " + sb);
            }, base + at[i]);
        }
    }

    /** «hvac page» / «expand page»: "visibile W×H a y N", "presente, nascosta" o "no" (dumpsys mirato, solo lettura). */
    static String windowState(String title) {
        try {
            SysWindows.Win w = SysWindows.find(title);
            return w == null ? "no" : w.text();
        } catch (Throwable e) {
            return e.getMessage() == null || e.getMessage().isEmpty() ? "non leggibile" : e.getMessage();
        }
    }

    private static volatile long lastPagesAt;

    /** Dal servizio di accessibilità: finestre cambiate. Tendina «expand page» e pannello «hvac page». */
    public static void onWindows() {
        Context c = app;
        Handler hh = h;
        if (c == null || hh == null || off) return;
        // 1.3.8: un dump mirato al massimo ogni 2 s (mai in continuo); un evento in mezzo si guarda alla fine dei 2 s
        long wait = EXPAND_MIN_MS - (SystemClock.uptimeMillis() - lastPagesAt);
        hh.removeCallbacks(PAGES);
        hh.postDelayed(PAGES, Math.max(0, wait));
    }

    private static final Runnable PAGES = () -> {
        Context c = app;
        if (c == null || !active(c) || blocked(c)) return;
        lastPagesAt = SystemClock.uptimeMillis();
        java.util.Map<String, SysWindows.Win> m = SysWindows.pages();
        if (m == null) return;   // lenta o non riuscita: si salta (la riga la scrive chi la chiede esplicitamente)
        SysWindows.Win e = m.get(EXPAND_TITLE), hv = m.get(HVAC_TITLE);
        boolean ex = e != null && e.visible;
        if (ex != expandShown) {
            expandShown = ex;
            sysuiLine("tendina «expand page» " + (ex ? "aperta" : "chiusa") + " · prima: " + recent());
        }
        boolean hvv = hv != null && hv.visible;
        if (hvv != hvacShown) {
            hvacShown = hvv;
            if (hvv) climaShown(c);
        }
    };

    /** 1.3.7: intervallo tra 0 e max (un orologio che torna indietro non deve far sembrare recente un evento vecchio). */
    static boolean within(long d, long max) {
        return d >= 0 && d < max;
    }

    /** Eventi negli ultimi 3 s prima di adesso. */
    static String recent() {
        long t = now();
        StringBuilder sb = new StringBuilder();
        if (within(t - lastHvacCmdAt, 3000)) sb.append("comando ").append(lastHvacCmd).append(" ").append(t - lastHvacCmdAt).append(" ms prima; ");
        if (within(t - lastProjAt, 3000)) sb.append(lastProj).append(" ").append(t - lastProjAt).append(" ms prima; ");
        if (within(t - lastReverseAt, 3000)) sb.append("retromarcia ").append(t - lastReverseAt).append(" ms prima; ");
        if (within(t - hvacOnAt, 3000)) sb.append("clima acceso ").append(t - hvacOnAt).append(" ms prima; ");
        if (within(t - lastSysClickAt, 3000)) sb.append("tocco sulla SystemUI ").append(t - lastSysClickAt).append(" ms prima; ");
        if (within(t - lastKeyAt, 3000)) sb.append("tasto ").append(lastKey).append(" ").append(t - lastKeyAt).append(" ms prima; ");
        if (within(t - lastFgAt, 3000)) sb.append("app davanti cambiata in ").append(lastFg).append(" ").append(t - lastFgAt).append(" ms prima; ");
        return sb.length() == 0 ? "niente negli ultimi 3 s · davanti " + lastFg : sb.toString().trim() + " davanti " + lastFg;
    }

    /** Punto 8B: la schermata clima compare. Nei primi 60 s dopo l'accensione una riga studio.climaAvvio. */
    static void climaShown(Context c) {
        long t = now();
        String why = within(t - lastSysClickAt, 1500) ? "dal tasto clima della barra" : within(t - lastKeyAt, 1500) ? "dopo il tasto " + lastKey
                : within(t - hvacOnAt, 4000) ? "da sola, dopo l'accensione del clima" : "da sola (nessun tasto, clima non appena acceso)";
        sysuiLine("pannello «hvac page» aperto alle " + ms(t) + " · " + why + " · prima: " + recent());
        long since = ignitionAt == 0 ? -1 : (t - ignitionAt) / 1000;
        if (!climaReported && ignitionAt > 0 && since >= 0 && since <= 60) {
            climaReported = true;
            Diag.put("studio.climaAvvio", ms(t) + " · schermata clima comparsa sì, dopo " + since + " s dall'accensione · " + why
                    + " · servizi: " + (familyA(c) ? "StartActivityService sì" : "StartActivityService no")
                    + (descriptor.isEmpty() ? "" : " (" + descriptor + ")") + " · davanti " + lastFg);
        }
    }

    // ---- auto: accensione, READY, leva (punti 8A e 8B) ------------------------------------------------------------

    private static int lastIgn = Integer.MIN_VALUE, lastReady = Integer.MIN_VALUE, lastGear = Integer.MIN_VALUE;
    private static boolean windowsReadThisIgnition;

    /** Da SafetyPause a ogni lettura dell'auto (marcia 1 P, 2 R, 3 N, 4 D). */
    static void vehicle(int gear, float speed, int ready, int ignition) {
        int ig0 = lastIgn, rd0 = lastReady;
        lastIgn = ignition;
        lastReady = ready;
        lastGear = gear;
        if (gear == 2) lastReverseAt = now();
        Context c = app;
        Handler hh = h;
        if (c == null || hh == null || off) return;
        boolean on = ignition >= 2 || ready == 1;
        boolean was = ig0 >= 2 || rd0 == 1;
        if (on && !was) {
            // nuova accensione
            ignitionAt = now();
            climaReported = false;
            windowsReadThisIgnition = false;
            hh.removeCallbacks(CLIMA_TIMEOUT);
            hh.postDelayed(CLIMA_TIMEOUT, 61_000);
        }
        boolean parked = gear == 1 && !Float.isNaN(speed) && Math.abs(speed) < 1f;
        if (on && parked && !windowsReadThisIgnition) {
            windowsReadThisIgnition = true;
            hh.postDelayed(() -> readWindows("accensione, auto ferma in P"), 3000);
        }
        if (rd0 == 1 && ready == 0) {
            String ev = "READY 1 → 0 alle " + ms(now()) + " · leva " + SafetyPause.gearName(gear) + " · velocità "
                    + (Float.isNaN(speed) ? "?" : Math.round(speed) + " km/h") + " · accensione " + ignition;
            if (!active(c)) return;
            Diag.put("studio.finestrini", ev + (gear == 1 ? " · letture a 5, 20, 40, 60 s" : " · leva non in P: nessuna lettura"));
            if (gear == 1) for (int s : new int[]{5, 20, 40, 60}) hh.postDelayed(() -> readWindows(s + " s dopo l'uscita da READY"), s * 1000L);
        }
    }

    private static final Runnable CLIMA_TIMEOUT = () -> {
        Context c = app;
        if (c == null || climaReported || !active(c)) return;
        climaReported = true;
        Diag.put("studio.climaAvvio", ms(now()) + " · schermata clima comparsa no nei primi 60 s dall'accensione · servizi: "
                + (familyA(c) ? "StartActivityService sì" : "StartActivityService no") + (descriptor.isEmpty() ? "" : " (" + descriptor + ")")
                + " · clima " + (lastPower == 1 ? "acceso" : lastPower == 0 ? "spento" : "non letto"));
    };

    /** Punto 8A: le quattro posizioni e getWindowControl. Solo letture, nessun comando. */
    static void readWindows(String when) {
        Context c = app;
        if (c == null || !active(c)) return;
        if (SafetyPause.reverse() || lastGear != 1) {
            Diag.put("studio.finestrini", ms(now()) + " · " + when + " · leva non in P: lettura saltata");
            return;
        }
        VehicleClient v = SelfCheck.vehicle();
        if (v == null) {
            Diag.put("studio.finestrini", ms(now()) + " · " + when + " · servizio dell'auto non collegato");
            return;
        }
        StringBuilder sb = new StringBuilder();
        IBinder ctrl = v.subService("vehiclecontrol"), cond = v.subService("vehiclecondition");
        sb.append("vehiclecontrol ").append(ctrl == null ? "assente" : "sì").append(" (").append(CTRL).append(") · ");
        for (int i = 0; i < WIN_CODES.length; i++) {
            sb.append(WIN_NAMES[i]).append(" ").append(WIN_CODES[i]).append(" = ").append(read(ctrl, CTRL, WIN_CODES[i], true)).append(" · ");
        }
        sb.append("vehiclecondition ").append(cond == null ? "assente" : "sì").append(" · getWindowControl ").append(WINDOW_CONTROL)
                .append(" = ").append(read(cond, COND, WINDOW_CONTROL, false));
        Diag.put("studio.finestrini", ms(now()) + " · " + when + " · READY " + lastReady + " · accensione " + lastIgn + " · " + sb);
    }

    /** Una lettura senza argomenti (float o int): valore, "lenta N ms" o "errore Classe". */
    static String read(IBinder b, String desc, int code, boolean isFloat) {
        if (b == null) return "—";
        long t0 = SystemClock.uptimeMillis();
        try {
            String v = isFloat ? String.valueOf(Rpc.callFloat(b, desc, code)) : String.valueOf(Rpc.callInt(b, desc, code));
            long d = SystemClock.uptimeMillis() - t0;
            return d > SLOW_MS ? v + " (lenta " + d + " ms)" : v;
        } catch (Throwable e) {
            return "errore " + e.getClass().getSimpleName();
        }
    }

    // ---- ricarica wireless (punto 9) -------------------------------------------------------------------------------

    private static int lastWireless = Integer.MIN_VALUE;

    /** 1.3.8: cambio della ricarica wireless (avviso 3113 o lettura di ripiego di VehicleEvents). */
    static synchronized void wirelessChanged(int w) {
        Context c = app;
        if (c == null || h == null || !active(c) || w == lastWireless) return;
        String before = lastWireless == Integer.MIN_VALUE ? "prima lettura" : "prima " + wirelessText(lastWireless);
        lastWireless = w;
        sysuiLine("ricarica wireless · getWirelessChargeStat (62) = " + wirelessText(w) + " · " + before
                + " · " + VehicleEvents.mode("ricarica"));
    }

    static String wirelessText(int w) {
        return w >= 0 && w < WIRELESS_TEXT.length ? WIRELESS_TEXT[w] : String.valueOf(w) + " (sconosciuto)";
    }

    // ---- Controllo funzioni ----------------------------------------------------------------------------------------

    /** verifica.systemui: [ok, testo]. */
    public static Object[] check(Context c) {
        if (!active(c)) return new Object[]{false, "non disponibile: " + (offWhy.isEmpty() ? "spento" : offWhy)};
        if (h == null) return new Object[]{false, "non disponibile: servizio di accessibilità non ancora attivo"};
        if (!familyA(c)) return new Object[]{false, "non disponibile: SystemUI senza StartActivityService (non famiglia A)"};
        return new Object[]{true, "letture attive · SystemUI " + (sysuiVer.isEmpty() ? "?" : sysuiVer) + " · interfaccia "
                + (descriptor.isEmpty() ? "non ancora letta" : descriptor) + " · righe oggi " + linesToday() + "/" + SYSUI_MAX_PER_DAY
                + " · ricarica wireless " + (lastWireless == Integer.MIN_VALUE ? "non ancora letta" : wirelessText(lastWireless))
                + " · clima: " + VehicleEvents.mode("clima") + " · finestre: dumpsys mirato" + (SysWindows.lastError().isEmpty() ? "" : " (ultima: " + SysWindows.lastError() + ")")};
    }

    /** Per le prove. */
    static synchronized void resetForTest(Context c) {
        app = c;
        off = false;
        offWhy = "";
        lastPower = -1;
        lastIgn = lastReady = lastGear = Integer.MIN_VALUE;
        ignitionAt = hvacOnAt = 0;
        climaReported = hvacShown = expandShown = false;
        windowsReadThisIgnition = false;
        lastWireless = Integer.MIN_VALUE;
        descriptor = "";
        lastPagesAt = 0;
        if (c != null) sp(c).edit().clear().apply();
    }

    static void setHandlerForTest(Handler hh) {
        h = hh;
    }
}
