// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.3 (punto 5B, grafico dei consumi dalla PR #86 di rocchellid): calcoli senza Android, provati da tests/test_203.py.
 * Scala FISSA da −10 a 30 kWh/100 km (decisione di Ernesto): niente scala automatica.
 */
public final class ConsumptionMath {
    private ConsumptionMath() {
    }

    public static final float MIN = -10f, MAX = 30f, GRID = 10f;
    /**
     * Media dall'accensione: sotto questa distanza non c'è ancora un consumo per km (valore della 2.0.3, invariato).
     */
    public static final float MIN_KM = 0.01f;
    /**
     * 2.0.4 (punto 2, dalla PR #93 di rocchellid): soglia per disegnare un punto del grafico, circa 1,8 km/h su 2 s.
     * Con 0,01 km si perdeva tutto sotto i 18 km/h. Separata dalla soglia della media.
     */
    public static final float POINT_MIN_KM = 0.001f;
    /** Sotto questa velocità il consumo istantaneo per distanza non ha senso. */
    public static final float MIN_KMH = 3f;

    /** kWh/100 km da energia (kWh) e distanza (km) per la media dall'accensione; NaN se la distanza è troppo piccola. */
    public static float per100(float kwh, float km) {
        return km < MIN_KM ? Float.NaN : kwh / km * 100f;
    }

    /** 2.0.4: valore di un punto del grafico (soglia POINT_MIN_KM); NaN da fermo. */
    public static float point(float kwh, float km) {
        return km < POINT_MIN_KM || Float.isNaN(km) || Float.isNaN(kwh) ? Float.NaN : kwh / km * 100f;
    }

    /**
     * 2.0.4: punto vuoto in marcia che non dovrebbe esserlo: velocità media sopra i 3 km/h, potenza e velocità lette in
     * tutti i campioni, valore non disegnabile. Per verifica.grafico (✗ anche con uno solo).
     */
    public static boolean emptyWhileMoving(float kwh, float km, int seconds, boolean allRead) {
        if (!allRead || seconds <= 0) return false;
        float kmh = km / seconds * 3600f;
        return kmh > 3f && Float.isNaN(point(kwh, km));
    }

    /** Consumo istantaneo da potenza (kW) e velocità (km/h); NaN da fermo o con un dato mancante. */
    public static float instant(float kw, float kmh) {
        if (Float.isNaN(kw) || Float.isNaN(kmh) || kmh < MIN_KMH) return Float.NaN;
        return kw / kmh * 100f;
    }

    /** Valore portato dentro la scala fissa (oltre i bordi la linea resta sul bordo). */
    public static float clamp(float v) {
        return v < MIN ? MIN : v > MAX ? MAX : v;
    }

    /** Posizione verticale: top per MAX, bottom per MIN. */
    public static float y(float v, float top, float bottom) {
        return bottom - (clamp(v) - MIN) / (MAX - MIN) * (bottom - top);
    }

    /** true se il valore è recupero (sotto lo zero). */
    public static boolean regen(float v) {
        return !Float.isNaN(v) && v < 0f;
    }
}
