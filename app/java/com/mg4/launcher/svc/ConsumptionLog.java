// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.Handler;
import android.os.Looper;

/**
 * 2.0.3 (punto 5B): consumi per il grafico, dalla PR #86 di rocchellid («Grafico consumi»), adattata con le decisioni di
 * Ernesto. Un punto ogni 2 s, si vedono gli ultimi 10 minuti; la media è dall'accensione. Riparte da zero a ogni
 * accensione: niente storico salvato (lo storico dei consumi andrà in MG4 Energia). La lettura continua della potenza
 * (VehicleClient.keepPower) parte solo con il grafico acceso e si ferma quando lo si spegne o si spegne l'auto.
 */
public final class ConsumptionLog {
    private ConsumptionLog() {
    }

    public static final int POINTS = 300;
    private static final int SAMPLES_PER_POINT = 2;

    private static final float[] kwh = new float[POINTS], km = new float[POINTS];
    private static int count, samples;
    private static float e, d, totE, totD;
    private static float nowKw = Float.NaN, nowKmh = Float.NaN;
    private static boolean running, carOff;
    private static int cycleSeen = -1;
    private static String where = "spento";
    private static String powerSource = "—", speedSource = "—";
    private static final Handler H = new Handler(Looper.getMainLooper());

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            H.postDelayed(this, 1000);
            VehicleClient v = SelfCheck.vehicle();
            if (v == null) return;
            VehicleClient.State st = v.last();
            int on = IgnitionCycle.on(st.ignition, st.ready);
            // auto spenta: la lettura continua si ferma; alla prossima accensione il grafico riparte da zero
            if (on == 0) {
                if (!carOff) {
                    carOff = true;
                    v.dropPower();
                    note("auto spenta: lettura della potenza ferma");
                }
                return;
            }
            int cyc;
            synchronized (CameraGuard.IGN) {
                cyc = CameraGuard.IGN.cycle();
            }
            if (carOff || cyc != cycleSeen) {
                boolean again = carOff || cycleSeen >= 0;
                carOff = false;
                cycleSeen = cyc;
                if (again) reset("nuova accensione");
            }
            v.keepPower();
            // home non a schermo: le letture del launcher sono ferme e i valori vecchi; il grafico non li conta
            if (!v.reading()) {
                nowKw = nowKmh = Float.NaN;
                powerSource = "letture ferme (home non a schermo)";
                return;
            }
            float kw = v.powerNow();
            float speed = st.speedKmh;
            nowKw = kw;
            nowKmh = speed;
            powerSource = Float.isNaN(kw) ? "potenza non letta" : "potenza della batteria (corrente × tensione)";
            speedSource = Float.isNaN(speed) ? "velocità non letta" : "velocità del veicolo";
            if (Float.isNaN(kw) || Float.isNaN(speed)) pointAllRead = false;
            if (!Float.isNaN(kw) && !Float.isNaN(speed)) {
                e += kw / 3600f;
                d += speed / 3600f;
                totE += kw / 3600f;
                totD += speed / 3600f;
            }
            if (++samples < SAMPLES_PER_POINT) return;
            if (count == POINTS) {
                System.arraycopy(kwh, 1, kwh, 0, --count);
                System.arraycopy(km, 1, km, 0, count);
            }
            kwh[count] = e;
            km[count++] = d;
            if (ConsumptionMath.emptyWhileMoving(e, d, SAMPLES_PER_POINT, pointAllRead)) {
                emptyMoving++;
                note("punto vuoto in marcia");
            }
            e = d = 0;
            samples = 0;
            pointAllRead = true;
        }
    };

    /** Grafico acceso (pos = «riquadro dell'auto» o «pannello media»): parte la lettura. */
    public static synchronized void start(String pos) {
        where = pos;
        if (running) {
            note("posizione " + pos);
            return;
        }
        running = true;
        H.postDelayed(TICK, 1000);
        note("acceso (" + pos + ")");
    }

    /** Grafico spento: la lettura continua della potenza si ferma, il launcher legge come prima. */
    public static synchronized void stop() {
        if (!running) return;
        running = false;
        where = "spento";
        H.removeCallbacks(TICK);
        VehicleClient v = SelfCheck.vehicle();
        if (v != null) v.dropPower();
        note("spento: lettura continua della potenza ferma");
    }

    /** 2.0.4: punti in marcia rimasti vuoti (sopra 3 km/h con potenza e velocità lette): devono essere zero. */
    private static int emptyMoving;
    private static boolean pointAllRead = true;

    private static void reset(String why) {
        count = samples = 0;
        pointAllRead = true;
        e = d = totE = totD = 0;
        note("ripartito da zero (" + why + ")");
    }

    private static void note(String what) {
        Diag.put("consumi.grafico", what + " · posizione " + where + " · fonte " + powerSource + " / " + speedSource + " · punti " + count);
        Diag.put("verifica.grafico", (running ? (emptyMoving > 0 ? "✗ acceso (" + where + ")" : "✓ acceso (" + where + ")") : "· spento (di serie)")
                + " · punti in marcia rimasti vuoti " + emptyMoving + " · soglia di un punto " + ConsumptionMath.POINT_MIN_KM + " km, della media "
                + ConsumptionMath.MIN_KM + " km"
                + " · scala fissa da −10 a 30 kWh/100 km · ridisegno al più 2 volte al secondo · riparte a ogni accensione, niente storico salvato"
                + " · lettura continua della potenza " + (running && !carOff ? "attiva" : "ferma"));
    }

    public static int count() {
        return count;
    }

    public static float powerNow() {
        return nowKw;
    }

    public static float now() {
        return ConsumptionMath.instant(nowKw, nowKmh);
    }

    public static float value(int i) {
        return ConsumptionMath.point(kwh[i], km[i]);   // 2.0.4: soglia del punto, non della media
    }

    /** Media dall'accensione; NaN se non si è ancora percorsa distanza. */
    public static float average() {
        return ConsumptionMath.per100(totE, totD);
    }
}
