// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.Handler;
import android.os.Looper;

/**
 * Il grafico avanza solo in marcia; clima e recupero vengono dai contatori dell'auto; il viaggio è in TripLog.
 *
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

    private static final float[] kwh = new float[POINTS], km = new float[POINTS],
            acc = new float[POINTS], regen = new float[POINTS];
    private static final float MIN_KM = 0.001f;   // un punto a passo d'uomo (2 s a 3 km/h) resta disegnato
    private static final int SMOOTH = 30;         // clima: media sull'ultimo minuto, il contatore avanza a scatti
    private static float a, r;
    private static boolean hasAcc, hasRegen;
    private static final Counter ACC = new Counter(), REGEN = new Counter();

    /** Da un contatore dell'auto ricava quanto è cresciuto. */
    private static final class Counter {
        private float last = Float.NaN;

        float step(float v) {
            if (Float.isNaN(v)) return 0;
            float s = Float.isNaN(last) || v < last ? 0 : v - last;
            last = v;
            return s;
        }
    }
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
                ACC.last = REGEN.last = Float.NaN;
                return;
            }
            float kw = v.powerNow();
            float speed = st.speedKmh;
            nowKw = kw;
            nowKmh = speed;
            powerSource = Float.isNaN(kw) ? "potenza non letta" : "potenza della batteria (corrente × tensione)";
            speedSource = Float.isNaN(speed) ? "velocità non letta" : "velocità del veicolo";
            float av = v.accKwh(), rv = v.regenKwh();
            hasAcc = !Float.isNaN(av);
            hasRegen = !Float.isNaN(rv);
            float da = ACC.step(av), dr = REGEN.step(rv);
            if (Float.isNaN(kw) || Float.isNaN(speed)) return;
            totE += kw / 3600f;
            totD += speed / 3600f;
            boolean moving = speed >= ConsumptionMath.MIN_KMH;
            TripLog.second(kw, speed, moving, da, dr);
            if (!moving) return;   // auto ferma: il grafico non avanza (niente buchi)
            e += kw / 3600f;
            d += speed / 3600f;
            a += da;
            r += dr;
            if (++samples < SAMPLES_PER_POINT) return;
            if (count == POINTS) {
                System.arraycopy(kwh, 1, kwh, 0, --count);
                System.arraycopy(km, 1, km, 0, count);
                System.arraycopy(acc, 1, acc, 0, count);
                System.arraycopy(regen, 1, regen, 0, count);
            }
            TripLog.point(e, d, a);
            kwh[count] = e;
            acc[count] = a;
            regen[count] = r;
            km[count++] = d;
            e = d = a = r = 0;
            samples = 0;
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
        ACC.last = REGEN.last = Float.NaN;
        VehicleClient v = SelfCheck.vehicle();
        if (v != null) v.dropPower();
        note("spento: lettura continua della potenza ferma");
    }

    private static void reset(String why) {
        count = samples = 0;
        e = d = a = r = totE = totD = 0;
        ACC.last = REGEN.last = Float.NaN;
        note("ripartito da zero (" + why + ")");
    }

    private static void note(String what) {
        Diag.put("consumi.grafico", what + " · posizione " + where + " · fonte " + powerSource + " / " + speedSource + " · punti " + count);
        Diag.put("verifica.grafico", (running ? "✓ acceso (" + where + ")" : "· spento (di serie)")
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
        return km[i] < MIN_KM ? Float.NaN : kwh[i] / km[i] * 100f;
    }

    /** Quota di clima e accessori del punto i, in kWh/100 km; NaN se il contatore non si legge. */
    public static float accValue(int i) {
        float ta = 0, td = 0;
        for (int j = Math.max(0, i - SMOOTH + 1); j <= i; j++) {
            ta += acc[j];
            td += km[j];
        }
        return !hasAcc || td < MIN_KM ? Float.NaN : ta / td * 100f;
    }

    /** kWh degli ultimi 10 minuti di marcia. */
    public static float totalKwh() {
        return sum(kwh);
    }

    /** NaN se il contatore dell'auto non si legge. */
    public static float totalAcc() {
        return hasAcc ? sum(acc) : Float.NaN;
    }

    public static float totalRegen() {
        return hasRegen ? sum(regen) : Float.NaN;
    }

    static boolean accReadable() {
        return hasAcc;
    }

    static boolean regenReadable() {
        return hasRegen;
    }

    private static float sum(float[] v) {
        float t = 0;
        for (int i = 0; i < count; i++) t += v[i];
        return t;
    }

    /** Media dall'accensione; NaN se non si è ancora percorsa distanza. */
    public static float average() {
        return ConsumptionMath.per100(totE, totD);
    }
}
