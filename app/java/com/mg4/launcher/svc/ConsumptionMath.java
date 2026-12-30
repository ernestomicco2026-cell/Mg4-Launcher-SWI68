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
    /** Sotto questa distanza un punto non ha un consumo per km (auto quasi ferma). */
    public static final float MIN_KM = 0.01f;
    /** Sotto questa velocità il consumo istantaneo per distanza non ha senso. */
    public static final float MIN_KMH = 3f;

    /** kWh/100 km da energia (kWh) e distanza (km); NaN se la distanza è troppo piccola. */
    public static float per100(float kwh, float km) {
        return km < MIN_KM ? Float.NaN : kwh / km * 100f;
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
