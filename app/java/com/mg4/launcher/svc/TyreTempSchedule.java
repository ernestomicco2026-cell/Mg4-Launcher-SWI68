// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.4 (punto 5, issue SWI68 #80): quando leggere le 4 temperature delle gomme. Prima si leggevano solo in P; in
 * marcia restava l'ultimo valore per 10 minuti e poi spariva. Ora, con l'interruttore acceso e la home davanti:
 * in P ogni 5 s, in marcia ogni 10 s (le stesse proprietà che il modulo «Gomme» nel quadro legge già anche in marcia).
 * In R o con una telecamera davanti nessuna lettura nuova. Una lettura fallita o lenta salta il giro; dopo 5 giri
 * falliti di fila si aspetta 1 minuto. Solo lettura. Senza Android: provata da tests/test_204.py.
 */
public final class TyreTempSchedule {
    public static final long PARKED_MS = 5000, MOVING_MS = 10000, PAUSE_MS = 60_000, SLOW_MS = 300;
    public static final int FAILS_BEFORE_PAUSE = 5;

    private long lastAt = Long.MIN_VALUE / 2, pauseUntil;
    private int failStreak;
    private int movingOk, movingFail;

    /** Si legge adesso? wanted = interruttore acceso; parked = in P e ferma; reverseOrCamera = R o telecamera davanti. */
    public boolean due(long now, boolean wanted, boolean parked, boolean reverseOrCamera) {
        if (!wanted || reverseOrCamera) return false;
        if (now < pauseUntil) return false;
        return now - lastAt >= (parked ? PARKED_MS : MOVING_MS);
    }

    /** Esito di una lettura (ok = almeno una temperatura valida e non lenta). Dice se è partita la pausa di 1 minuto. */
    public boolean done(long now, boolean parked, boolean ok, long tookMs) {
        lastAt = now;
        boolean good = ok && tookMs <= SLOW_MS;
        if (!parked) {
            if (good) movingOk++;
            else movingFail++;
        }
        if (good) {
            failStreak = 0;
            return false;
        }
        if (++failStreak >= FAILS_BEFORE_PAUSE) {
            failStreak = 0;
            pauseUntil = now + PAUSE_MS;
            return true;
        }
        return false;
    }

    public int movingOk() {
        return movingOk;
    }

    public int movingFail() {
        return movingFail;
    }

    /** ✗ se in marcia non è riuscita nessuna lettura su almeno 10 giri. */
    public String verify() {
        int n = movingOk + movingFail;
        return (n >= 10 && movingOk == 0 ? "✗ " : movingOk > 0 ? "✓ " : "· ") + "letture in marcia riuscite " + movingOk + ", fallite " + movingFail
                + " · in P ogni " + PARKED_MS / 1000 + " s, in marcia ogni " + MOVING_MS / 1000 + " s, in R o con una telecamera nessuna lettura";
    }

    /** Stato per il log gomme.temp (una riga solo quando cambia). */
    public static String state(boolean parked, boolean fresh, long oldestValidAgeMs) {
        String where = parked ? "in P" : "in marcia";
        if (fresh) return where + ": lettura nuova";
        if (oldestValidAgeMs >= 0) return where + ": ultimo valido da " + (oldestValidAgeMs / 1000 / 10 * 10) + " s";
        return where + ": non disponibili";
    }
}
