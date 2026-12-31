// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.Locale;

/**
 * 2.0.3 (correzione del crash all'accensione): ordine dei lavori dell'officina comune rispetto allo sblocco dell'utente.
 * Prima dello sblocco le preferenze del launcher stanno nella memoria cifrata (CE) e leggerle fa morire il processo:
 * si registra solo l'osservatore di Settings.Global, ogni controllo che le leggerebbe si rimanda e si conta. Al primo
 * evento a utente sbloccato: passaggio dalla vecchia officina e controllo completo, una volta sola; poi una riga
 * «verifica.avvioBloccato». Senza Android: provata da tests/test_203.py.
 */
public final class BootLockFlow {
    /** Le azioni vere (in HomeMode); qui solo l'ordine. */
    public interface Ops {
        boolean unlocked();

        void registerObserver();

        void migrateOld();

        void check(String why);

        void lockedLine(String why, int deferred);

        void summary(String line);
    }

    private final Ops o;
    private boolean registered, full;
    private int deferred;
    private long lockedAt = -1;

    public BootLockFlow(Ops o) {
        this.o = o;
    }

    /** Servizio collegato o launcher avviato: l'osservatore sempre, il resto solo se sbloccato. */
    public synchronized void connected(long nowMs) {
        if (!registered) {
            registered = true;
            o.registerObserver();
        }
        trigger("avvio", nowMs);
    }

    /** Osservatore della chiave comune, scadenza, controllo periodico. */
    public synchronized void changed(String why, long nowMs) {
        trigger(why, nowMs);
    }

    /** ACTION_USER_UNLOCKED (o avvio a utente già sbloccato). */
    public synchronized void unlockedEvent(long nowMs) {
        trigger("sblocco", nowMs);
    }

    /** Un accesso alle preferenze evitato perché l'utente non è ancora sbloccato. */
    public synchronized void deferAccess(long nowMs) {
        deferred++;
        if (lockedAt < 0) lockedAt = nowMs;
    }

    public synchronized int deferred() {
        return deferred;
    }

    public synchronized boolean fullDone() {
        return full;
    }

    private void trigger(String why, long nowMs) {
        if (!o.unlocked()) {
            deferAccess(nowMs);
            o.lockedLine(why, deferred);
            return;
        }
        if (!full) {
            full = true;
            o.migrateOld();
            o.check(why);
            o.summary(summary(nowMs));
            return;
        }
        if (!"sblocco".equals(why)) o.check(why);
    }

    /** Riga del log: accessi rimandati e quando è arrivato lo sblocco (secondi dall'accensione). */
    String summary(long nowMs) {
        if (lockedAt < 0) return "nessun accesso rimandato: launcher partito a utente già sbloccato ("
                + String.format(Locale.US, "%.1f", nowMs / 1000.0) + " s dall'accensione)";
        return deferred + " accessi alle preferenze rimandati allo sblocco · sblocco arrivato "
                + String.format(Locale.US, "%.1f", (nowMs - lockedAt) / 1000.0) + " s dopo il primo rimando ("
                + String.format(Locale.US, "%.1f", nowMs / 1000.0) + " s dall'accensione)";
    }
}
