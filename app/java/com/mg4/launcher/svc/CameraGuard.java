package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.ui.Cam360;
import com.mg4.launcher.ui.Prefs;

/**
 * 1.4.2 (punto 1g): SICUREZZA DELLA TELECAMERA, la parte Android. Le regole stanno in {@link CameraGuardLogic}.
 * <ul>
 * <li>controllo a riposo all'accensione (20 s dopo l'avvio del servizio) e a ogni passaggio in P, sempre ad auto ferma
 * in P: mai in marcia, mai in R;</li>
 * <li>riparazioni (con «Ripara la telecamera da sola» acceso): riaccende le parti spente dell'originale; avvia il servizio
 * dell'originale (CarManagerServer) se è fermo o dopo un crash; passa a «Originale» se l'app esterna non risponde per 2 R.
 * Solo riaccendere: niente arresti forzati (decisione di Ernesto). L'app esterna non si tocca mai;</li>
 * <li>log retro.sicurezza, voce «Sicurezza della telecamera» del Controllo funzioni.</li>
 * </ul>
 */
public final class CameraGuard {
    public static final String ORIG = Cam360.ORIG_PKG;
    static final ComponentName SERVICE = new ComponentName(ORIG, ORIG + ".car.CarManagerServer");
    static final String SERVICE_ACTION = ORIG + ".carmanagerserver";
    static final long BOOT_DELAY_MS = 20000, PARK_SETTLE_MS = 2000;

    static final CameraGuardLogic LOGIC = new CameraGuardLogic();
    private static volatile Context app;
    private static volatile Handler h;
    /** Istante (wall) dell'ultimo crash dell'originale già curato o già visto. */
    private static volatile long crashSeenAt;
    private static volatile String lastLog = "";
    /** Per le prove: auto finta {in P, ferma}; null = vera. */
    static volatile java.util.function.Supplier<boolean[]> testCar;
    /** Per le prove: servizio vivo finto; null = vero (dumpsys). */
    static volatile java.util.function.BooleanSupplier testServiceAlive;
    /** Per le prove: avvio del servizio finto; null = vero. */
    static volatile Runnable testStartService;
    /** Per le prove: avviso mostrato (null = Toast vero). */
    static volatile java.util.function.Consumer<String> testNotice;

    private CameraGuard() {}

    static synchronized void start(Context c, Handler hh) {
        app = c.getApplicationContext();
        h = hh;
        LOGIC.newBoot();
        // i crash di prima di questo avvio non contano
        crashSeenAt = System.currentTimeMillis();
        hh.postDelayed(() -> check("accensione"), BOOT_DELAY_MS);
    }

    /** Da Front.noteGear: la leva è appena passata in P. Il controllo parte dopo 2 s, se l'auto è ancora ferma in P. */
    static void parked(String why) {
        Handler hh = h;
        if (hh == null) return;
        hh.removeCallbacks(PARK_CHECK);
        hh.postDelayed(PARK_CHECK, PARK_SETTLE_MS);
    }

    private static final Runnable PARK_CHECK = () -> check("P");

    /** Da Front.noteGear: fine di una R. Conta se l'app esterna attesa non è comparsa. */
    static void reverseEnded() {
        Context c = app;
        if (c == null) return;
        String expected = expectedExternal(c);
        long dur;
        java.util.Set<String> seen;
        synchronized (Front.LOGIC) {
            dur = Front.LOGIC.lastReverseMs();
            seen = new java.util.HashSet<>(Front.LOGIC.seenInReverse);
        }
        int before, after;
        synchronized (LOGIC) {
            before = LOGIC.misses();
            LOGIC.reverseEnded(dur, expected, seen);
            after = LOGIC.misses();
        }
        if (after > before)
            put("app esterna " + expected + " non comparsa in R (" + dur + " ms) · R di fila senza risposta: " + after + "/" + CameraGuardLogic.MISSES_TO_SWITCH);
    }

    /**
     * App esterna che deve rispondere alla R secondo la scelta «Telecamera»: "" = l'originale. Automatica (o scelta
     * vuota) = l'app 360 nota installata; «Originale» = l'originale; un'app scelta = quella (se c'è). «Altra app…» e
     * «Nascosto» valgono solo per il tasto 360: per la R si comportano come Automatica.
     */
    public static String expectedExternal(Context c) {
        String v = new Prefs(c).cam360();
        if (Prefs.CAM_ORIGINAL.equals(v)) return "";
        if (v.startsWith(Prefs.CAM_APP)) {
            String pkg = v.substring(Prefs.CAM_APP.length());
            for (String[] k : Cam360.KNOWN) if (k[0].equals(pkg) && Cam360.installed(c, pkg)) return pkg;
        }
        String auto = Cam360.autoPackage(c);
        return auto == null ? "" : auto;
    }

    /** Auto ferma in P adesso? {in P, ferma}. */
    static boolean[] car() {
        java.util.function.Supplier<boolean[]> t = testCar;
        if (t != null) return t.get();
        VehicleClient v = SelfCheck.vehicle();
        if (v == null) return new boolean[]{false, false};
        float sp = v.speedNow();
        return new boolean[]{v.gearNow() == VehicleClient.GEAR_P, !Float.isNaN(sp) && sp < 1f};
    }

    /** Servizio dell'originale vivo (dumpsys activity services). Non letto = vivo (nel dubbio non si tocca). */
    static boolean serviceAlive() {
        java.util.function.BooleanSupplier t = testServiceAlive;
        if (t != null) return t.getAsBoolean();
        String out = SysWindows.dump("activity", new String[]{"services", ORIG}, 3000);
        if (out == null) return true;
        // nome completo (il filtro di dumpsys confronta anche pezzi di nome); oltre il tempo massimo dump dà null = vivo
        return out.contains(ORIG + "/.car.CarManagerServer") || out.contains(SERVICE.flattenToString());
    }

    /** Crash dell'originale dopo l'ultimo già visto? */
    static boolean newCrash() {
        long seen = crashSeenAt, last = 0;
        try {
            for (CrashLog.Line l : CrashLog.since(seen)) {
                if (l.text.contains(ORIG) && l.at > seen) last = Math.max(last, l.at);
            }
        } catch (Throwable ignored) {
        }
        if (last > 0) {
            crashSeenAt = last;
            return true;
        }
        return false;
    }

    /** Controllo a riposo. Dal thread della retromarcia. */
    static void check(String why) {
        Context c = app;
        if (c == null) return;
        boolean[] car = car();
        if (!car[0] || !car[1] || Front.reverse()) {
            put("controllo (" + why + ") rimandato: auto non ferma in P");
            return;
        }
        Prefs p = new Prefs(c);
        boolean repairOn = p.camGuard();
        String expected = expectedExternal(c);
        OrigCamera.State st = OrigCamera.read(c);
        boolean extInstalled = expected.isEmpty() || Cam360.installed(c, expected);
        boolean extEnabled = expected.isEmpty() || enabled(c, expected);
        boolean alive = !st.active() || serviceAlive();
        // le letture qui sopra possono durare qualche secondo: prima di decidere l'auto deve essere ancora ferma in P
        // (si guarda prima della decisione, così un passaggio a Originale in sospeso non si perde)
        if (!stillParked()) {
            put("controllo (" + why + ") interrotto: auto non più ferma in P");
            return;
        }
        boolean crash = newCrash();   // dopo il controllo: un crash visto non si perde se il controllo si interrompe
        CameraGuardLogic.Plan plan;
        synchronized (LOGIC) {
            plan = LOGIC.atRest(repairOn, expected, extInstalled, extEnabled, st.installed, st.active(), alive, crash);
        }
        StringBuilder sb = new StringBuilder("controllo (" + why + ") · deve rispondere " + (expected.isEmpty() ? "l'originale" : expected)
                + " · originale " + st.text() + (st.active() ? " · servizio " + (alive ? "vivo" : "FERMO") : "") + (crash ? " · crash dell'originale" : ""));
        if (plan.switchToOriginal) {
            p.setCam360(Prefs.CAM_ORIGINAL);
            p.setCamGuardChosenAt(System.currentTimeMillis());
            p.addCamRepair(CameraGuardLogic.R_SWITCH, expected);
            sb.append(" · ").append(expected).append(" non ha risposto per 2 R: scelta «Originale»");
            notice(c, expected);
            st = OrigCamera.ensure(c, "sicurezza della telecamera: scelta Originale");
            sb.append(" · originale ").append(st.text());
        }
        boolean ok = true;
        if (plan.switchToOriginal) ok = st.active();
        if (plan.reenable) {
            OrigCamera.State after = plan.switchToOriginal ? st : OrigCamera.ensure(c, "sicurezza della telecamera");
            ok &= after.active();
            p.addCamRepair(CameraGuardLogic.R_REENABLE, "");
            sb.append(" · riaccesa: ").append(after.text());
        }
        if (plan.startService && !stillParked()) {
            sb.append(" · avvio del servizio rimandato: auto non più ferma in P");
            plan.startService = false;
        }
        if (plan.startService) {
            String r = startService(c);
            ok &= "ok".equals(r);
            p.addCamRepair(CameraGuardLogic.R_RESTART, "");
            sb.append(" · servizio avviato: ").append(r);
        }
        if (!plan.any() && plan.problem != CameraGuardLogic.P_NONE)
            sb.append(repairOn ? " · già riparato in questa accensione: solo log" : " · riparazione spenta: solo log");
        p.setCamGuardState(plan.problem, plan.any() && ok);   // riparato solo se la riparazione è riuscita davvero
        put(sb.toString());
    }

    static boolean stillParked() {
        boolean[] car = car();
        return car[0] && car[1] && !Front.reverse();
    }

    static boolean enabled(Context c, String pkg) {
        try {
            int s = c.getPackageManager().getApplicationEnabledSetting(pkg);
            return s == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    || s == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        } catch (Throwable e) {
            return true;
        }
    }

    /** Avvia il servizio dell'originale (solo avviare: niente arresti). */
    static String startService(Context c) {
        Runnable t = testStartService;
        if (t != null) {
            t.run();
            return "ok";
        }
        try {
            ComponentName cn = c.startService(new Intent(SERVICE_ACTION).setComponent(SERVICE));
            return cn != null ? "ok" : "non trovato";
        } catch (Throwable e) {
            return "non permesso dal firmware (" + e.getClass().getSimpleName() + ")";
        }
    }

    /** Avviso in 8 lingue: «<app> non ha aperto la telecamera in retromarcia: ora si usa l'originale». */
    static void notice(Context c, String pkg) {
        String txt;
        try {
            txt = String.format(L.s(R.string.camguard_switched), Cam360.nameOf(pkg));
        } catch (Throwable e) {
            return;
        }
        java.util.function.Consumer<String> t = testNotice;
        if (t != null) {
            t.accept(txt);
            return;
        }
        new Handler(Looper.getMainLooper()).post(() -> {
            if (Front.blockReason(c, false) != null) return;   // mai sopra una telecamera
            try {
                android.widget.Toast tt = android.widget.Toast.makeText(c, txt, android.widget.Toast.LENGTH_LONG);
                tt.setGravity(android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL, 0, 24);
                tt.show();
            } catch (Throwable ignored) {
            }
        });
    }

    private static void put(String s) {
        if (s.equals(lastLog)) return;
        lastLog = s;
        Diag.put("retro.sicurezza", s);
    }

    /** Controllo funzioni: «Sicurezza della telecamera». ✗ solo se c'è un problema che resta. */
    public static Object[] selfCheck(Context c) {
        if (h == null) return new Object[]{false, "non attiva: servizio di accessibilità non ancora partito"};
        Prefs p = new Prefs(c);
        int problem = p.camGuardProblem();
        boolean fixed = p.camGuardFixed();
        String last = lastLog.isEmpty() ? "nessun controllo ancora" : lastLog;
        return new Object[]{problem == CameraGuardLogic.P_NONE || fixed,
                (p.camGuard() ? "ripara da sola" : "solo controllo") + " · " + last};
    }

    /** Per le prove. */
    static synchronized void resetForTest(Context c, Handler hh) {
        app = c;
        h = hh;
        LOGIC.reset();
        crashSeenAt = 0;
        lastLog = "";
        testCar = null;
        testServiceAlive = null;
        testStartService = null;
        testNotice = null;
    }
}
