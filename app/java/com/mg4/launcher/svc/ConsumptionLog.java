// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.Handler;
import android.os.Looper;

/**
 * Il grafico avanza in marcia e, da fermo, finché l'auto consuma (lì il valore è in kW); clima e accessori sono stimati dalla potenza da fermo, il recupero dalla potenza negativa; il viaggio è in TripLog.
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
    private static final float MIN_IDLE_KW = 0.3f; // da fermo sotto questa potenza il grafico aspetta
    private static boolean wasMoving;
    private static float a, r;
    private static boolean hasRegen;
    // da fermo la batteria alimenta solo clima e accessori: quel valore vale anche in marcia, fino alla sosta dopo
    private static final int STOPPED_S = 3;       // secondi da fermo prima di fidarsi (la potenza è smussata)
    private static final float MAX_AUX_KW = 12f;
    private static float auxKw = Float.NaN;
    private static int stoppedFor, counterLog;
    private static int count, samples;
    // i riquadri «10 min» contano il tempo, soste comprese: un valore al secondo per 600 secondi
    private static final int WINDOW_S = 600;
    private static final float[] winKwh = new float[WINDOW_S], winAcc = new float[WINDOW_S], winRegen = new float[WINDOW_S];
    private static int winCount, winPos;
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
            // in P senza READY (accensione 1) l'auto consuma lo stesso: spenta è solo l'accensione 0
            if (on == 0 && st.ignition == 0) {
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
                stoppedFor = 0;
                return;
            }
            float kw = v.powerNow();
            float speed = st.speedKmh;
            nowKw = kw;
            nowKmh = speed;
            powerSource = Float.isNaN(kw) ? "potenza non letta" : "potenza della batteria (corrente × tensione)";
            speedSource = Float.isNaN(speed) ? "velocità non letta" : "velocità del veicolo";
            // i contatori dell'auto (74 e 78) vanno solo nel log: su un'auto vera possono restare a zero
            if (++counterLog % 60 == 1) Diag.put("consumi.contatoriAuto", "clima e accessori " + v.accKwh() + " · recupero " + v.regenKwh() + " kWh");
            if (Float.isNaN(kw) || Float.isNaN(speed)) return;
            boolean moving = speed >= ConsumptionMath.MIN_KMH;
            if (moving) stoppedFor = 0;
            else if (++stoppedFor >= STOPPED_S && kw > 0 && kw < MAX_AUX_KW) auxKw = Float.isNaN(auxKw) ? kw : auxKw + 0.2f * (kw - auxKw);
            hasRegen = true;
            float da = Float.isNaN(auxKw) ? 0 : auxKw / 3600f;
            float dr = moving && kw < 0 ? -kw / 3600f : 0;
            totE += kw / 3600f;
            totD += speed / 3600f;
            TripLog.second(kw, speed, moving, da, dr);
            winKwh[winPos] = kw / 3600f;
            winAcc[winPos] = da;
            winRegen[winPos] = dr;
            winPos = (winPos + 1) % WINDOW_S;
            if (winCount < WINDOW_S) winCount++;
            if (!moving && kw < MIN_IDLE_KW) return;   // ferma senza consumi (o in ricarica): il grafico aspetta
            if (moving != wasMoving) {                 // un punto non mescola marcia e sosta
                wasMoving = moving;
                e = d = a = r = 0;
                samples = 0;
            }
            e += kw / 3600f;
            if (moving) d += speed / 3600f;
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
        stoppedFor = 0;
        VehicleClient v = SelfCheck.vehicle();
        if (v != null) v.dropPower();
        note("spento: lettura continua della potenza ferma");
    }

    private static void reset(String why) {
        count = samples = winCount = winPos = 0;
        e = d = a = r = totE = totD = 0;
        auxKw = Float.NaN;
        stoppedFor = 0;
        hasRegen = false;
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
        return point(kwh[i], km[i]);
    }

    /** Quota di clima e accessori del punto i, nella stessa unità del consumo; NaN finché non c'è stata una sosta. */
    public static float accValue(int i) {
        return !accReadable() ? Float.NaN : point(acc[i], km[i]);
    }

    /** In marcia kWh/100 km; da fermo (nessuna distanza) la potenza del punto in kW. */
    private static float point(float energy, float dist) {
        return dist < MIN_KM ? energy * 3600f / SAMPLES_PER_POINT : energy / dist * 100f;
    }

    /** kWh degli ultimi 10 minuti, soste comprese. */
    public static float totalKwh() {
        return sum(winKwh);
    }

    /** NaN finché non c'è stata una sosta. */
    public static float totalAcc() {
        return accReadable() ? sum(winAcc) : Float.NaN;
    }

    public static float totalRegen() {
        return hasRegen ? sum(winRegen) : Float.NaN;
    }

    static boolean accReadable() {
        return !Float.isNaN(auxKw);
    }

    static boolean regenReadable() {
        return hasRegen;
    }

    private static float sum(float[] v) {
        float t = 0;
        for (int i = 0; i < winCount; i++) t += v[i];
        return t;
    }

    /** Media dall'accensione; NaN se non si è ancora percorsa distanza. */
    public static float average() {
        return ConsumptionMath.per100(totE, totD);
    }
}
