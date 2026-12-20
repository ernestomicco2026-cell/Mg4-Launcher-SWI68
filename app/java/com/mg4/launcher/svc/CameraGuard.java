// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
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
        restoreIgnition(app);   // 1.4.4: «una volta per accensione» sulla vera accensione dell'auto
        migrate143(app);
        // i crash di prima di questo avvio non contano
        crashSeenAt = System.currentTimeMillis();
        hh.postDelayed(() -> check("accensione"), BOOT_DELAY_MS);
    }

    /**
     * 1.4.3 (punto 2d): chi ha «Originale» scelta dal controllo per il difetto della 1.4.2 (app 360 che risponde come
     * finestra o un'altra app 360 che risponde) torna ad Automatica, una volta, con una riga di log e nessun avviso. Una
     * scelta fatta a mano non si tocca.
     */
    static void migrate143(Context c) {
        try {
            Prefs p = new Prefs(c);
            if (p.camMigrated143()) return;
            p.setCamMigrated143();
            if (Prefs.CAM_ORIGINAL.equals(p.cam360()) && p.camGuardChosenAt() > 0) {
                p.setCam360("");
                p.setCamGuardChosenAt(0);
                p.setCamBattle(false, "");
                try {
                    Cam360.resolve(c, p);   // riga barra.tasto360 con la scelta nuova
                } catch (Throwable ignored) {
                }
                Diag.put("retro.sicurezza", "aggiornamento 1.4.3: la scelta «Originale» fatta dal controllo della 1.4.2 torna Automatica");
            }
        } catch (Throwable ignored) {
        }
    }

    /** Da Front.noteGear: la leva è appena passata in P. Il controllo parte dopo 2 s, se l'auto è ancora ferma in P. */
    static void parked(String why) {
        Handler hh = h;
        if (hh == null) return;
        hh.removeCallbacks(PARK_CHECK);
        hh.postDelayed(PARK_CHECK, PARK_SETTLE_MS);
    }

    private static final Runnable PARK_CHECK = () -> check("P");

    /** Per le prove e i vecchi chiamanti: fine della R con i dati di adesso. */
    static void reverseEnded() {
        RetroLogic.Ended snap;
        synchronized (Front.LOGIC) {
            snap = Front.LOGIC.ended();
        }
        reverseEnded(snap);
    }

    /**
     * Da Front.noteGear: fine di una R. Conta se l'app esterna attesa non è comparsa. 1.4.4: snap = dati presi quando la R
     * è finita; se nel frattempo è iniziata un'altra R (R→D→R veloce) valgono quelli, altrimenti quelli di adesso.
     */
    static void reverseEnded(RetroLogic.Ended snap) {
        Context c = app;
        if (c == null || snap == null) return;
        String expected = expectedExternal(c);
        long dur;
        java.util.Set<String> seen;
        String responder;
        boolean newer;
        synchronized (Front.LOGIC) {
            RetroLogic.Ended e = Front.LOGIC.endedNow(snap);
            newer = Front.LOGIC.newReverseSince(snap);
            dur = e.durationMs;
            seen = e.seen;
            responder = e.responder;
        }
        if (newer) Diag.put("retro.rVeloce", "R→D→R veloce: la R " + snap.gen + " si conta con i suoi dati (" + dur + " ms, telecamere "
                + (seen.isEmpty() ? "nessuna" : String.join(", ", seen)) + "); quella dopo è una R nuova con le stesse regole");
        // 1.4.3 (punto 2b): in Automatica deve rispondere chi ha risposto all'ultima R
        if (responder != null && !responder.isEmpty()) {
            try {
                new Prefs(c).setCamLastResponder(responder);
            } catch (Throwable ignored) {
            }
        }
        int before, after;
        synchronized (LOGIC) {
            before = LOGIC.misses();
            LOGIC.reverseEnded(dur, expected, seen);
            after = LOGIC.misses();
        }
        if (after > before)
            put("nessuna telecamera comparsa in R (" + dur + " ms; attesa " + expected + ") · R di fila senza risposta: " + after + "/" + CameraGuardLogic.MISSES_TO_SWITCH);
    }

    /**
     * App esterna che deve rispondere alla R secondo la scelta «Telecamera»: "" = l'originale. Automatica (o scelta
     * vuota) = l'app 360 nota installata; «Originale» = l'originale; un'app scelta = quella (se c'è). «Altra app…» e
     * «Nascosto» valgono solo per il tasto 360: per la R si comportano come Automatica.
     */
    public static String expectedExternal(Context c) {
        return expected(c)[0];
    }

    /** 1.4.3 (punto 2b): {app esterna che deve rispondere ("" = l'originale), perché}. */
    static String[] expected(Context c) {
        Prefs p = new Prefs(c);
        String v = p.cam360();
        if (Prefs.CAM_ORIGINAL.equals(v)) return new String[]{"", "scelta Originale"};
        if (v.startsWith(Prefs.CAM_APP)) {
            String pkg = v.substring(Prefs.CAM_APP.length());
            for (String[] k : Cam360.KNOWN) if (k[0].equals(pkg) && Cam360.installed(c, pkg)) return new String[]{pkg, "scelta a mano"};
        }
        java.util.List<String[]> inst = Cam360.knownInstalled(c);
        String[] pk = new String[inst.size()];
        for (int i = 0; i < pk.length; i++) pk[i] = inst.get(i)[0];
        boolean off;
        try {
            off = !OrigCamera.read(c).active();
        } catch (Throwable e) {
            off = false;
        }
        String[] r = CameraGuardLogic.chooseAuto(p.camLastResponder(), off, pk, ORIG);
        return new String[]{r[0], "Automatica: " + r[1]};
    }

    /** 1.4.3 (punto 2c): app 360 esterna installata che può spegnere l'originale (Camera Mod per prima), "" = nessuna. */
    static String offender(Context c, String blocked) {
        if (blocked != null && !blocked.isEmpty() && Cam360.installed(c, blocked)) return blocked;   // il blocco resta su chi c'è
        if (Cam360.installed(c, CameraGuardLogic.MOD_PKG)) return CameraGuardLogic.MOD_PKG;
        for (String[] k : Cam360.KNOWN) if (Cam360.installed(c, k[0])) return k[0];
        return "";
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
        String[] exp = expected(c);
        String expected = exp[0];
        String offender = offender(c, p.camBlockedBy());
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
            LOGIC.loadBattle(p.camRelit(), p.camBlockedBy());
            plan = LOGIC.atRest(repairOn, expected, extInstalled, extEnabled, st.installed, st.active(), alive, crash, offender);
            p.setCamBattle(LOGIC.relitByUs(), LOGIC.blockedBy());
        }
        StringBuilder sb = new StringBuilder("controllo (" + why + ") · deve rispondere " + (expected.isEmpty() ? "l'originale" : expected)
                + " (" + exp[1] + ")"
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
        if (plan.silentBlocked) {
            // 1.4.3 (revisione): l'app esterna non risponde e l'originale è spenta da un'app 360: niente da passare
            sb.append(" · ").append(expected).append(" non ha risposto per 2 R ma l'originale è spenta da ").append(plan.offender)
                    .append(": nessuna telecamera da usare, resta la scelta di prima");
            if (!silentNoticed) {
                silentNoticed = true;
                blockedNotice(c, plan.offender);
            }
        } else if (plan.problem == CameraGuardLogic.P_ORIG_OFF_BY_APP) {
            sb.append(" · rispenta da ").append(plan.offender).append(": non la riaccendo");
            if (plan.blockedNow) blockedNotice(c, plan.offender);
        } else if (!plan.any() && plan.problem != CameraGuardLogic.P_NONE)
            sb.append(repairOn ? " · già riparato in questa accensione: solo log" : " · riparazione spenta: solo log");
        if (plan.reenable || plan.startService) saveIgnitionDone(c);   // 1.4.4
        p.setCamGuardState(plan.problem, plan.any() && ok);   // riparato solo se la riparazione è riuscita davvero
        put(sb.toString());
    }

    // ---- 1.4.4 (dalla SWI132 0.6.4, rivisto): «una volta per accensione» sulla vera accensione dell'auto ----------------
    static final IgnitionCycle IGN = new IgnitionCycle();
    private static final String K_CYCLE = "camGuardCiclo", K_DONE = "camGuardAccensione";

    /**
     * Avvio di Android: cambia solo con un riavvio dell'infotainment. 1.4.4 (revisione): Settings.Global.BOOT_COUNT (non
     * cambia se l'orologio viene corretto dopo l'avvio), moltiplicato per 10 perché la tolleranza ±1 di
     * IgnitionCycle.sameIgnition non unisca due avvii; senza BOOT_COUNT, il minuto di avvio come prima.
     */
    static long bootMinute() {
        Context c = app;
        if (c != null) {
            try {
                int n = android.provider.Settings.Global.getInt(c.getContentResolver(), android.provider.Settings.Global.BOOT_COUNT, -1);
                if (n >= 0) return n * 10L;
            } catch (Throwable ignored) {
            }
        }
        return Math.round((System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()) / 60000.0);
    }

    /** All'avvio del launcher: ritrova il numero di accensione e le riparazioni già fatte (crash o aggiornamento a metà). */
    static void restoreIgnition(Context c) {
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
            long boot = bootMinute();
            String cyc = sp.getString(K_CYCLE, "");
            int cycle = 0;
            int i = cyc.indexOf('/');
            if (i > 0 && IgnitionCycle.sameIgnition(cyc, boot, Integer.parseInt(cyc.substring(i + 1))))
                cycle = Integer.parseInt(cyc.substring(i + 1));
            synchronized (IGN) {
                IGN.cycle = cycle;
            }
            String[] v = sp.getString(K_DONE, "").split("\\|");
            if (v.length == 3 && IgnitionCycle.sameIgnition(v[0], boot, cycle)) {
                boolean a = "1".equals(v[1]), b = "1".equals(v[2]);
                synchronized (LOGIC) {
                    LOGIC.reenabledThisBoot = a;
                    LOGIC.restartedThisBoot = b;
                }
                if (a || b) put("launcher ripartito nella stessa accensione: riparazioni già fatte (riaccesa " + (a ? "sì" : "no")
                        + ", servizio avviato " + (b ? "sì" : "no") + "), non si ripetono");
            }
        } catch (Throwable ignored) {
        }
    }

    /** Dal ciclo veicolo: una accensione nuova dell'auto rende di nuovo possibili le riparazioni. */
    static void ignition(int ignition, int ready) {
        boolean fresh;
        int cycle;
        synchronized (IGN) {
            fresh = IGN.update(ignition, ready, android.os.SystemClock.elapsedRealtime());
            cycle = IGN.cycle();
        }
        if (!fresh) return;
        synchronized (LOGIC) {
            LOGIC.newBoot();
        }
        Context c = app;
        if (c != null) {
            try {
                c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).edit()
                        .putString(K_CYCLE, IgnitionCycle.key(bootMinute(), cycle)).apply();
            } catch (Throwable ignored) {
            }
        }
        put("nuova accensione dell'auto (" + cycle + " da questo avvio): le riparazioni «una volta per accensione» tornano possibili");
    }

    static void saveIgnitionDone(Context c) {
        boolean a, b;
        synchronized (LOGIC) {
            a = LOGIC.reenabledThisBoot;
            b = LOGIC.restartedThisBoot;
        }
        int cycle;
        synchronized (IGN) {
            cycle = IGN.cycle();
        }
        try {
            c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).edit()
                    .putString(K_DONE, IgnitionCycle.key(bootMinute(), cycle) + "|" + (a ? 1 : 0) + "|" + (b ? 1 : 0)).apply();
        } catch (Throwable ignored) {
        }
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
        show(c, txt);
    }

    /** 1.4.3 (punto 2c): avviso una volta: «<app> spegne la telecamera originale. Per usarla disattiva o disinstalla <app>.» */
    static void blockedNotice(Context c, String pkg) {
        String txt;
        try {
            txt = String.format(L.s(R.string.camguard_blocked), Cam360.nameOf(pkg));
        } catch (Throwable e) {
            return;
        }
        show(c, txt);
    }

    static void show(Context c, String txt) {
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

    /** Avviso «app esterna muta + originale bloccata» già dato in questo avvio. */
    private static volatile boolean silentNoticed;

    /** 1.4.3: l'utente ha cambiato la scelta «Telecamera» → la battaglia ricomincia da capo (si riprova). */
    public static void userChoiceChanged(Context c) {
        try {
            synchronized (LOGIC) {   // stesso blocco del controllo: una scelta dell'utente non viene sovrascritta
                new Prefs(c).setCamBattle(false, "");
                LOGIC.userChoiceChanged();
            }
        } catch (Throwable ignored) {
        }
    }

    /** 1.4.3 (revisione): OrigCamera ha riacceso davvero l'originale con un'app 360 installata. */
    static void markRelit(Context c) {
        try {
            synchronized (LOGIC) {
                new Prefs(c).setCamBattle(true, "");
                LOGIC.markRelit(true);
            }
        } catch (Throwable ignored) {
        }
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
        silentNoticed = false;
        crashSeenAt = 0;
        lastLog = "";
        testCar = null;
        testServiceAlive = null;
        testStartService = null;
        testNotice = null;
    }
}
