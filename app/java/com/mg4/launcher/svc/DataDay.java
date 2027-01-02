// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.5 (studio dati 4G, punto 1c): una sola richiesta al giorno. Il giorno si salva PRIMA di chiamare, quindi conta
 * anche un tentativo fallito o interrotto da un riavvio. Con l'orologio spostato indietro si aspetta di superare il giorno
 * salvato; se era avanti di molto (orologio sbagliato) si riparte da oggi, ma senza chiedere niente oggi.
 * Giorni come numeri aaaammgg. Senza Android: provata da tests/test_205b.py.
 */
public final class DataDay {
    public static final int ASK = 0, DONE = 1, WRONG_CLOCK = 2, RESET = 3;

    private DataDay() {}

    /** Che cosa fare oggi; last = giorno dell'ultimo tentativo (0 = mai). Con RESET si salva oggi e non si chiede. */
    public static int decide(int today, int last) {
        if (!valid(today)) return WRONG_CLOCK;
        if (last == 0 || today > last) return ASK;
        if (today == last) return DONE;
        return days(today, last) > 3 ? RESET : DONE;
    }

    /** Orologio dell'auto regolato? All'avvio può segnare una data molto vecchia. */
    public static boolean valid(int day) {
        return day >= 20260101 && day < 21000101;
    }

    /** Giorni tra due date aaaammgg (b dopo a). */
    public static long days(int a, int b) {
        return java.time.temporal.ChronoUnit.DAYS.between(date(a), date(b));
    }

    private static java.time.LocalDate date(int d) {
        return java.time.LocalDate.of(d / 10000, d / 100 % 100, d % 100);
    }
}
