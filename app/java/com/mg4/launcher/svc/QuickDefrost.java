// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.3.0 (punto 5): sbrinamento rapido del menu Clima, come MG4 Clima 1.4.10 (stessa app di Ernesto, stessa regola):
 * accende insieme sbrinamento del parabrezza, lunotto, ventola al massimo, aria sul parabrezza e A/C; ripremendo il tasto
 * (o dopo 10 minuti) rimette com'era SOLO quello che aveva cambiato, con i valori letti prima di partire. Sono comandi del
 * clima di sempre: valgono anche in marcia. Un pezzo che l'auto non ha si salta. Se l'auto si spegne prima della fine non
 * si rimette niente alla riaccensione (niente comandi a sorpresa). Log clima.menu.
 */
public final class QuickDefrost {
    static final long DURATION_MS = 10 * 60_000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean active, busy;
    private static volatile long endsAt;
    private static VehicleClient.State before;
    private static final List<String> changed = new ArrayList<>();
    private static VehicleClient vc;
    private static final Runnable TIMEOUT = () -> stop("tempo scaduto");

    private QuickDefrost() {}

    public static boolean active() {
        return active;
    }

    /** Minuti che mancano (per eccesso), 0 se spento. */
    public static int minutesLeft() {
        if (!active) return 0;
        long ms = endsAt - SystemClock.elapsedRealtime();
        return ms <= 0 ? 0 : (int) ((ms + 59_999) / 60_000);
    }

    /** L'auto ha almeno lo sbrinamento del parabrezza o il lunotto. */
    public static boolean supported(VehicleClient.State s) {
        return s != null && (s.defrostOn == 0 || s.defrostOn == 1 || s.rearDefrostOn >= 0);
    }

    public static void toggle(VehicleClient v) {
        if (busy || v == null) return;
        vc = v;
        if (active) stop("tasto premuto di nuovo");
        else start();
    }

    private static void start() {
        busy = true;
        new Thread(() -> {
            try {
                VehicleClient.State s = vc.last();
                if (!s.connected) {
                    Diag.put("clima.menu", "sbrinamento rapido: non partito (servizio del clima non collegato)");
                    return;
                }
                before = s;
                changed.clear();
                if (s.hvacPower != 1) step("accensione", () -> vc.setHvacPower(true));
                if (s.defrostOn == 0) step("parabrezza", vc::toggleFrontDefrost);
                if (s.rearDefrostOn == 0) step("lunotto", vc::toggleRearDefrost);
                VehicleClient.State m = vc.last();
                if (m.fanLevel != m.fanMax) step("ventola al massimo", () -> vc.setFanLevel(m.fanMax));
                if (m.blowerMode >= 0 && m.blowerMode != 4) step("aria sul parabrezza", () -> vc.setAirMode(4));
                if (vc.last().acOn == 0) step("A/C", vc::toggleAc);
                SystemClock.sleep(800);
                active = true;
                endsAt = SystemClock.elapsedRealtime() + DURATION_MS;
                MAIN.removeCallbacks(TIMEOUT);
                MAIN.postDelayed(TIMEOUT, DURATION_MS);
                Diag.put("clima.menu", "sbrinamento rapido · prima " + text(s) + " · dopo " + text(vc.last()) + " · cambiati " + changed
                        + " · ripristino tra 10 min");
            } finally {
                busy = false;
            }
        }, "mg4-sbrinamento").start();
    }

    private static void step(String what, Runnable cmd) {
        cmd.run();
        changed.add(what);
        SystemClock.sleep(600);
    }

    static void stop(String why) {
        MAIN.removeCallbacks(TIMEOUT);
        if (!active) return;
        active = false;
        VehicleClient.State b = before;
        if (vc == null || b == null) return;
        busy = true;
        new Thread(() -> {
            List<String> done = new ArrayList<>();
            try {
                VehicleClient.State s = vc.last();
                if (!s.connected) {
                    Diag.put("clima.menu", "sbrinamento rapido: ripristino non fatto (" + why + ", clima non collegato)");
                    return;
                }
                // prima gli sbrinamenti: spegnendoli l'auto rimette da sola ventola e direzione di prima
                if (changed.contains("parabrezza") && s.defrostOn == 1) back("parabrezza", vc::toggleFrontDefrost, done);
                if (changed.contains("lunotto") && s.rearDefrostOn == 1) back("lunotto", vc::toggleRearDefrost, done);
                s = vc.last();
                if (changed.contains("ventola al massimo") && b.fanLevel >= s.fanMin && b.fanLevel <= s.fanMax && s.fanLevel != b.fanLevel)
                    back("ventola " + b.fanLevel, () -> vc.setFanLevel(b.fanLevel), done);
                if (changed.contains("aria sul parabrezza") && b.blowerMode >= 0 && s.blowerMode != b.blowerMode)
                    back("direzione " + b.blowerMode, () -> vc.setAirMode(b.blowerMode), done);
                if (changed.contains("A/C") && b.acOn == 0 && vc.last().acOn == 1) back("A/C", vc::toggleAc, done);
                if (changed.contains("accensione") && b.hvacPower == 0) back("spegnimento", () -> vc.setHvacPower(false), done);
                SystemClock.sleep(800);
                Diag.put("clima.menu", "sbrinamento rapido: ripristino (" + why + ") · rimessi " + done + " · ora " + text(vc.last()));
            } finally {
                changed.clear();
                before = null;
                busy = false;
            }
        }, "mg4-sbrinamento").start();
    }

    private static void back(String what, Runnable cmd, List<String> done) {
        cmd.run();
        done.add(what);
        SystemClock.sleep(600);
    }

    static String text(VehicleClient.State s) {
        return "acceso " + s.hvacPower + " · parabrezza " + s.defrostOn + " · lunotto " + s.rearDefrostOn + " · ventola " + s.fanLevel
                + " · direzione " + s.blowerMode + " · A/C " + s.acOn + " · AUTO " + s.autoOn;
    }
}
