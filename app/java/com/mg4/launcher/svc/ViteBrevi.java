// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * Regola del salvavita, senza Android (provabile a parte). Si guarda quanto è vissuto il launcher prima di chiudersi
 * per un errore: una «vita breve» dura meno di {@link #STABILE_MS}. Dopo {@link #MAX} vite brevi di fila nella stessa
 * accensione il launcher lascia il posto alla home MG. Una vita lunga, o una nuova accensione, riparte da zero.
 */
public final class ViteBrevi {
    public static final long STABILE_MS = 2 * 60_000L;
    public static final int MAX = 3;

    private ViteBrevi() {}

    /** Nuovo conteggio dopo una chiusura per errore. */
    public static int dopoErrore(int prima, int accensionePrima, int accensioneOra, long vissutoMs) {
        if (vissutoMs >= STABILE_MS) return 0;
        return accensionePrima == accensioneOra && prima > 0 ? prima + 1 : 1;
    }

    public static boolean troppe(int conteggio) {
        return conteggio >= MAX;
    }
}
