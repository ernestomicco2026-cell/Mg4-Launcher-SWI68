// SPDX-License-Identifier: GPL-3.0-or-later
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Consumi di tutto il viaggio, in al massimo POINTS punti: quando sono pieni si fondono a coppie.
 * I totali comprendono anche il consumo da fermo. Dopo 30 minuti senza muoversi, alla ripartenza
 * comincia un viaggio nuovo. Salvato su disco, cosi' soste brevi e riavvii non lo cancellano.
 */
public final class TripLog {
    private TripLog() {}

    public static final int POINTS = ConsumptionLog.POINTS;
    private static final long NEW_TRIP_AFTER_MS = 30 * 60_000L;
    private static final int SAVE_EVERY_S = 15;

    private static final float[] kwh = new float[POINTS], km = new float[POINTS],
            acc = new float[POINTS];
    private static int count, stride = 1, inBucket, unsaved;
    private static float totalKwh, totalKm, totalAcc, totalRegen, bucketKwh, bucketKm, bucketAcc;
    private static long lastMove;
    private static SharedPreferences sp;

    public static void load(Context c) {
        if (sp != null) return;
        sp = c.getApplicationContext().getSharedPreferences("viaggio", Context.MODE_PRIVATE);
        try {
            lastMove = sp.getLong("ultimo", 0);
            totalKwh = sp.getFloat("kwh", 0);
            totalKm = sp.getFloat("km", 0);
            totalAcc = sp.getFloat("clima", 0);
            totalRegen = sp.getFloat("recupero", 0);
            stride = Math.max(1, sp.getInt("passo", 1));
            for (String p : sp.getString("punti", "").split(";")) {
                String[] v = p.split(",");
                if (v.length < 2 || count == POINTS) continue;
                acc[count] = v.length > 2 ? Float.parseFloat(v[2]) : 0;
                kwh[count] = Float.parseFloat(v[0]);
                km[count++] = Float.parseFloat(v[1]);
            }
        } catch (RuntimeException e) {
            reset();
        }
    }

    /** Un secondo di lettura; da fermo entra solo nel totale. */
    static void second(float kw, float kmh, boolean moving, float da, float dr) {
        long now = System.currentTimeMillis();
        if (moving) {
            if (lastMove > 0 && now - lastMove > NEW_TRIP_AFTER_MS) reset();
            lastMove = now;
            totalKm += kmh / 3600f;
        }
        totalKwh += kw / 3600f;
        totalAcc += da;
        totalRegen += dr;
        if (++unsaved >= SAVE_EVERY_S) save();
    }

    /** Lo stesso punto del grafico dei 10 minuti. */
    static void point(float e, float d, float a) {
        bucketKwh += e;
        bucketKm += d;
        bucketAcc += a;
        if (++inBucket < stride) return;
        if (count == POINTS) {
            for (int i = 0; i < POINTS / 2; i++) {
                kwh[i] = kwh[2 * i] + kwh[2 * i + 1];
                km[i] = km[2 * i] + km[2 * i + 1];
                acc[i] = acc[2 * i] + acc[2 * i + 1];
            }
            count = POINTS / 2;
            stride *= 2;
            return; // il punto in corso continua fino al nuovo passo
        }
        kwh[count] = bucketKwh;
        acc[count] = bucketAcc;
        km[count++] = bucketKm;
        bucketKwh = bucketKm = bucketAcc = 0;
        inBucket = 0;
    }

    private static void reset() {
        count = inBucket = 0;
        stride = 1;
        totalKwh = totalKm = totalAcc = totalRegen = bucketKwh = bucketKm = bucketAcc = 0;
    }

    private static void save() {
        unsaved = 0;
        if (sp == null) return;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < count; i++) b.append(kwh[i]).append(',').append(km[i]).append(',').append(acc[i]).append(';');
        sp.edit().putLong("ultimo", lastMove).putFloat("kwh", totalKwh).putFloat("km", totalKm)
                .putFloat("clima", totalAcc).putFloat("recupero", totalRegen)
                .putInt("passo", stride).putString("punti", b.toString()).apply();
    }

    public static int count() { return count; }

    /** In marcia kWh/100 km; per un tratto tutto da fermo la potenza media in kW. */
    public static float value(int i) {
        return point(kwh[i], km[i]);
    }

    public static float accValue(int i) {
        return !ConsumptionLog.accReadable() ? Float.NaN : point(acc[i], km[i]);
    }

    private static float point(float energy, float dist) {
        // ogni punto copre 2 secondi × passo
        return dist < 0.001f ? energy * 3600f / (2 * stride) : energy / dist * 100f;
    }

    public static float totalKwh() { return totalKwh; }

    public static float totalAcc() { return ConsumptionLog.accReadable() ? totalAcc : Float.NaN; }

    public static float totalRegen() { return ConsumptionLog.regenReadable() ? totalRegen : Float.NaN; }

    public static float totalKm() { return totalKm; }

    public static float average() {
        return totalKm < 0.1f ? Float.NaN : totalKwh / totalKm * 100f;
    }
}
