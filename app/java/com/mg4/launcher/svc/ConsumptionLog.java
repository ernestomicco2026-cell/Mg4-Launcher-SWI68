// SPDX-License-Identifier: GPL-3.0-or-later
package com.mg4.launcher.svc;

import android.os.Handler;
import android.os.Looper;

/** Storico dei consumi: ultimi 10 minuti, un punto ogni 2 secondi (energia / distanza). */
public final class ConsumptionLog {
    private ConsumptionLog() {}

    public static final int POINTS = 300;
    private static final int SAMPLES_PER_POINT = 2;
    private static final float MIN_KM = 0.01f;

    private static final float[] kwh = new float[POINTS], km = new float[POINTS];
    private static int count, samples;
    private static float e, d;
    private static float nowKw = Float.NaN, nowKmh = Float.NaN;
    private static boolean started;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            H.postDelayed(this, 1000);
            VehicleClient v = SelfCheck.vehicle();
            if (v != null) v.keepPower();
            float kw = v == null ? Float.NaN : v.powerNow();   // stessa fonte del valore accanto alla batteria
            float speed = v == null ? Float.NaN : v.last().speedKmh;
            nowKw = kw;
            nowKmh = speed;
            if (!Float.isNaN(kw) && !Float.isNaN(speed)) {
                e += kw / 3600f;
                d += speed / 3600f;
            }
            if (++samples < SAMPLES_PER_POINT) return;
            if (count == POINTS) {
                System.arraycopy(kwh, 1, kwh, 0, --count);
                System.arraycopy(km, 1, km, 0, count);
            }
            kwh[count] = e;
            km[count++] = d;
            e = d = 0;
            samples = 0;
        }
    };

    public static void start() {
        if (started) return;
        started = true;
        H.postDelayed(TICK, 1000);
    }

    public static int count() { return count; }

    /** Potenza dell'ultimo secondo (NaN se non letta). */
    public static float powerNow() {
        VehicleClient v = SelfCheck.vehicle();
        return v == null ? nowKw : v.powerNow();
    }

    /** Consumo istantaneo in kWh/100 km; NaN da fermo. */
    public static float now() {
        return Float.isNaN(nowKmh) || nowKmh < 3f ? Float.NaN : nowKw / nowKmh * 100f;
    }

    /** kWh/100 km del punto i; NaN se l'auto era (quasi) ferma. */
    public static float value(int i) {
        return km[i] < MIN_KM ? Float.NaN : kwh[i] / km[i] * 100f;
    }

    public static float average() {
        float te = 0, td = 0;
        for (int i = 0; i < count; i++) {
            te += kwh[i];
            td += km[i];
        }
        return td < MIN_KM ? Float.NaN : te / td * 100f;
    }
}
