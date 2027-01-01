// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.2 (aggiunta I, issue SWI68 #80): temperature delle gomme che non spariscono in marcia. Le letture si fanno solo in P
 * (regola di sempre); in marcia, o se una lettura non è valida, resta l'ultimo valore valido finché non ha più di 10
 * minuti. Senza Android: provata da tests/test_202.py.
 */
public final class TyreTempHold {
    public static final long MAX_AGE_MS = 10 * 60_000L;

    private final float[] value = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    private final long[] at = {0, 0, 0, 0};

    /** Lettura nuova (NaN = non valida): un valore valido sostituisce il vecchio, uno non valido lascia il vecchio. */
    public void read(float[] v, long now) {
        for (int i = 0; i < 4; i++) {
            if (!Float.isNaN(v[i])) {
                value[i] = v[i];
                at[i] = now;
            }
        }
    }

    /** Valori da mostrare adesso: l'ultimo valido se ha al massimo 10 minuti, altrimenti NaN. */
    public void shown(float[] out, long now) {
        for (int i = 0; i < 4; i++) out[i] = at[i] > 0 && now - at[i] <= MAX_AGE_MS ? value[i] : Float.NaN;
    }

    /** 0 visibili (letti adesso), 1 ultimo valido, 2 non disponibili. */
    public int state(boolean freshRead, long now) {
        boolean any = false;
        for (int i = 0; i < 4; i++) if (at[i] > 0 && now - at[i] <= MAX_AGE_MS) any = true;
        if (!any) return 2;
        return freshRead ? 0 : 1;
    }

    /** 2.0.4: età del valore valido più recente (ms), −1 se nessuno è più valido. */
    public long newestAge(long now) {
        long best = -1;
        for (int i = 0; i < 4; i++) if (at[i] > 0 && now - at[i] <= MAX_AGE_MS && (best < 0 || now - at[i] < best)) best = now - at[i];
        return best;
    }

    public void clear() {
        for (int i = 0; i < 4; i++) {
            value[i] = Float.NaN;
            at[i] = 0;
        }
    }
}
