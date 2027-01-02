// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.5 (punto 2): quale freccia disegnare sulla figura dell'auto, anche in marcia. Fonti:
 * <ul>
 * <li>avviso dell'auto ({@link LevaFrecce}): quello che conta in marcia;</li>
 * <li>in P e da ferma anche la lettura di sempre: se non sono d'accordo vale la più recente;</li>
 * <li>in marcia senza avviso: proprietà dell'AVM sulle auto con la 360° originale, altrimenti quello che sa già la
 * telecamera delle frecce, come prima.</li>
 * </ul>
 * In marcia una lettura fatta in P non vale più: nessuna freccia può restare accesa. Spenta la voce, persa la home o
 * perso il collegamento: niente. Valori 0 spenta, 1 sinistra, 2 destra, 3 quattro frecce, −1 non si sa.
 * Senza Android: provata da tests/test_205.py. Si usa solo dal thread dello schermo.
 */
public final class FigureTurn {
    /** Una lettura in P più vecchia di così non si usa (le letture sono ogni 2 s). */
    public static final long READ_MAX_MS = 6_000;
    public static final long AVM_MS = 500;
    /** Prima di scrivere «nessuna fonte» si dà tempo al collegamento. */
    private static final long SETTLE_MS = 10_000;

    /** Conteggi di questo avvio: restano anche se la home si ricostruisce. */
    public static final class Counts {
        int arrived, drawn;
        String key = "";
    }

    private final Counts n;
    private boolean on, parked = true, linked, avmUsed;
    private long onAt;
    private int ev = -1, read = -1, avm = -1, cam = -1;
    private long evAt, readAt;
    private boolean pending;
    private int lastMoving;

    public FigureTurn(Counts n) {
        this.n = n;
    }

    /** Voce accesa, figura nella home e home davanti. Spegnendo si dimentica tutto (tranne i conteggi). */
    public void active(boolean yes, long now) {
        if (yes == on) return;
        on = yes;
        onAt = now;
        linked = avmUsed = pending = false;
        ev = read = avm = cam = -1;
        lastMoving = 0;
    }

    public boolean active() {
        return on;
    }

    /** L'avviso è collegato (true) o perso (false). */
    public void linked(boolean yes) {
        linked = yes && on;
        if (!linked) ev = -1;   // perso: la freccia si spegne. Collegato: un valore può essere già arrivato
        arrival();
    }

    public void event(int value, long now) {
        if (!on) return;
        linked = true;
        ev = clean(value);
        evAt = now;
        arrival();
    }

    /** Giro di lettura: in P la leva letta (at = quando), in marcia quella che sa la telecamera delle frecce. */
    public void vehicle(boolean parkedNow, int lever, long at, long now) {
        if (!on) return;
        parked = parkedNow;
        if (parkedNow) {
            read = lever < 0 || now - at > READ_MAX_MS ? -1 : clean(lever);
            readAt = at;
            avm = cam = -1;
            avmUsed = false;
        } else {
            read = -1;
            cam = lever < 0 ? -1 : clean(lever);
        }
        arrival();
    }

    /** Serve la lettura dell'AVM? Solo in marcia, con la voce accesa, la home davanti e senza avviso. */
    public boolean needAvm() {
        return on && !parked && ev < 0;
    }

    /** Valore dell'AVM (−1 = la proprietà non c'è più). */
    public void avm(int value) {
        if (!needAvm()) return;
        avmUsed = true;
        avm = value < 0 ? -1 : clean(value);
        arrival();
    }

    /** Freccia da disegnare adesso (0 = nessuna). */
    public int shown() {
        if (!on) return 0;
        int v;
        if (parked) v = ev >= 0 && (read < 0 || evAt >= readAt) ? ev : read;
        else v = ev >= 0 ? ev : avmUsed ? avm : cam;
        return Math.max(0, v);
    }

    /** Conta le frecce arrivate in marcia: una per accensione (o cambio di lato), non una per lampeggio. */
    private void arrival() {
        int v = parked ? 0 : shown();
        if (v == lastMoving) return;
        lastMoving = v;
        if (v == 0) return;
        n.arrived++;
        pending = true;
    }

    /** Dopo il disegno: freccia che la figura mostra davvero. */
    public void drawn(int figureShows) {
        if (pending && lastMoving > 0 && figureShows == lastMoving) {
            n.drawn++;
        }
        pending = false;
    }

    public String source() {
        return ev >= 0 ? "avviso" : !parked && avmUsed ? "AVM" : linked ? "avviso (nessun valore ancora)"
                : !parked && cam >= 0 ? "telecamera delle frecce" : "nessuna";
    }

    /** Riga di verifica.frecceFigura. */
    public String line() {
        String m = n.arrived > n.drawn ? "✗ " : n.arrived == 0 ? "· " : "✓ ";
        return m + "fonte " + source() + " · frecce arrivate in marcia " + n.arrived + " · disegnate " + n.drawn;
    }

    /** true se va scritta una riga nuova nel log: solo quando cambia l'esito o la fonte, mai a ogni freccia. */
    public boolean changed(long now) {
        // appena tornati nella home l'avviso si sta ancora collegando: le altre fonti si scrivono solo dopo un po'
        if (!on || ev < 0 && now - onAt < SETTLE_MS || parked && ev < 0 && !linked) return false;
        String k = line().charAt(0) + (linked ? "avviso" : source());
        if (k.equals(n.key)) return false;
        n.key = k;
        return true;
    }

    private static int clean(int v) {
        return v >= 1 && v <= 3 ? v : 0;
    }
}
