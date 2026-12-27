// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 1.4.2 (punto 1, regola definitiva di Ernesto): le regole della retromarcia in un solo posto e SENZA Android (si provano
 * con tests/). Il launcher NON apre e NON forza MAI una telecamera: in R la gestisce l'app esterna scelta (MG4 Vista,
 * MG4 Camera Mod, DriveHub) oppure l'auto con la telecamera originale.
 * <ul>
 * <li><b>a)</b> in R il launcher non si mette davanti e non apre app;</li>
 * <li><b>c)</b> «mai sopra una telecamera»: il launcher non viene davanti da solo e non apre app mentre la leva è in R,
 * nei 3 s dopo la R, e finché davanti c'è una telecamera (dato che il launcher non ne apre più, ogni telecamera davanti è
 * voluta). Subito dopo il tocco sul tasto 360, finché la telecamera non compare (al massimo 5 s), vale lo stesso. I
 * comandi toccati dall'utente funzionano fuori dalla R;</li>
 * <li><b>d)</b> fuori dalla R e dai 3 s dopo il tasto Home porta sempre al launcher;</li>
 * <li>marcia: i tempi si contano dalla prima lettura che ha visto la R; solo una marcia vera (valore &gt; 0, diverso da
 * R) chiude la R. Integer.MIN_VALUE (non letta), 0 e i negativi (lettura non valida) non cambiano niente.</li>
 * </ul>
 * Per la sicurezza della telecamera ({@link CameraGuardLogic}) si tiene anche quali telecamere sono comparse in R e quanto
 * è durata la R. Tutti i tempi sono in millisecondi dello stesso orologio (uptime), passati da chi chiama.
 */
public final class RetroLogic {
    /** Valori del servizio condizioni SWI68: 1 P, 2 R, 3 N, 4 D. */
    public static final int PARK = 1, REVERSE = 2;
    /** c) blocco dopo la R; tasto 360: attesa massima della telecamera. */
    public static final long AFTER_R_MS = 3000, USER360_WAIT_MS = 5000;
    /** 1.4.3 (punto 3): dopo la chiusura della telecamera il launcher davanti non è un errore per 2 s (marcia in ritardo). */
    public static final long CLOSED_GRACE_MS = 2000;
    /** 1.4.3 (punto 3): quando la telecamera è sparita da davanti / avviso «telecamere chiuse» (-1 = no, in questa R). */
    long cameraGoneAt = -1, closedNoticeAt = -1;

    // --- stato della retromarcia in corso (o dell'ultima) ---
    boolean reverse;
    long reverseAt = -1, reverseEndAt = -1;
    String responder = "";
    long responderMs = -1;
    /** Telecamere comparse davanti durante la R in corso (o l'ultima). */
    final java.util.Set<String> seenInReverse = new java.util.HashSet<>();
    /** Tasto 360: pacchetto della telecamera aperta dall'utente ("" = nessuna) e quando. */
    String user360 = "";
    long user360At = -1;
    boolean user360Shown;
    /** Ultima app davanti vista (per la regola c quando chi chiama non la sa). */
    String lastTop = "";
    boolean lastTopCamera;

    // --- contatori per il controllo ---
    /** 1.4.4: volte in cui lo stato «telecamera davanti» è stato pulito dopo la fine della R (per il log). */
    int cleanedAfterEnd;
    int reverses;
    int overTimes;
    long overMaxMs, overSince = -1;

    /**
     * Una marcia vera? 1.4.4 (dalla SWI133 0.6.3): solo 1 P, 2 R, 3 N, 4 D. Un codice fuori da questi (0 «tra due marce»,
     * negativi, valori strani) non è una marcia: non fa iniziare né finire una R.
     */
    public static boolean validGear(int g) {
        return g >= PARK && g <= 4;
    }

    /** 1.4.4: ultimo codice di marcia scartato perché fuori da 1–4 (Integer.MIN_VALUE = nessuno), per il log. */
    int lastBadGear = Integer.MIN_VALUE;

    /**
     * Lettura della marcia (avviso del servizio o lettura periodica) arrivata adesso. Restituisce true se la R è appena
     * finita (per la sicurezza della telecamera: durata e telecamere viste).
     */
    public boolean gear(int g, long now) {
        if (!validGear(g)) {   // non letta o non valida: non cambia niente
            if (g != Integer.MIN_VALUE) lastBadGear = g;
            return false;
        }
        // 2.0.2 (aggiunta H, issue SWI68 #79): all'accensione una R conta solo se confermata
        if (g == REVERSE && !reverse && inStartup(now)) {
            if (pendingRAt < 0) {
                pendingRAt = now;
                if (!lastTopCamera) {
                    startupNote = "R letta all'avvio: in attesa di conferma (seconda lettura ad almeno " + CONFIRM_MS + " ms o telecamera davanti)";
                    return false;
                }
                startupNote = "R all'avvio confermata: telecamera già davanti";
            } else if (now - pendingRAt >= CONFIRM_MS) {
                startupNote = "R all'avvio confermata: seconda lettura dopo " + (now - pendingRAt) + " ms";
            } else {
                return false;   // seconda lettura troppo vicina: si aspetta ancora
            }
            pendingRAt = -1;
        } else if (g != REVERSE && pendingRAt >= 0) {
            startupNote = "R all'avvio scartata: poi letta la marcia " + g + " dopo " + (now - pendingRAt) + " ms";
            pendingRAt = -1;
        }
        if (g == REVERSE) {
            if (reverse) return false;
            reverse = true;
            reverseAt = now;
            reverseEndAt = -1;
            responder = "";
            responderMs = -1;
            seenInReverse.clear();
            cameraGoneAt = closedNoticeAt = -1;
            reverses++;
            // la telecamera che era già davanti all'inserimento della R ha risposto subito
            if (lastTopCamera && !lastTop.isEmpty()) {
                responder = lastTop;
                responderMs = 0;
                seenInReverse.add(lastTop);
            }
            return false;
        }
        if (!reverse) return false;
        reverse = false;
        reverseEndAt = now;
        endOver(now);
        return true;
    }

    /**
     * 1.4.4 (dalla SWI69 0.7.3 e SWI133 0.6.3): dati di una R finita, presi appena finisce. Con R→D→R molto veloce la R
     * nuova azzera durata, telecamere viste e chi ha risposto prima che la sicurezza della telecamera li legga: così la
     * prima R si conta con i suoi dati e la seconda è una R nuova, con le stesse regole.
     */
    public static final class Ended {
        public final long durationMs;
        public final java.util.Set<String> seen;
        public final String responder;
        public final int gen;

        Ended(long durationMs, java.util.Set<String> seen, String responder, int gen) {
            this.durationMs = durationMs;
            this.seen = seen;
            this.responder = responder == null ? "" : responder;
            this.gen = gen;
        }
    }

    /** Fotografia della R appena finita (chiamare con la R già finita). */
    public Ended ended() {
        return new Ended(lastReverseMs(), new java.util.HashSet<>(seenInReverse), responder, reverses);
    }

    /**
     * Al momento del conteggio: se nel frattempo non è iniziata un'altra R, i dati di adesso (comprendono le finestre
     * lette dopo la fine della R); se è iniziata, la fotografia presa alla fine.
     */
    public Ended endedNow(Ended snap) {
        if (snap == null) return null;
        if (!reverse && reverses == snap.gen) return ended();
        return snap;
    }

    /** true se dalla fotografia è già iniziata un'altra R (per il log). */
    public boolean newReverseSince(Ended snap) {
        return snap != null && reverses != snap.gen;
    }

    /** Durata dell'ultima R (ms), -1 se non è finita. */
    public long lastReverseMs() {
        return reverseEndAt < 0 || reverseAt < 0 ? -1 : reverseEndAt - reverseAt;
    }

    /**
     * App davanti cambiata. camera = è una telecamera dell'elenco; ours = è il launcher; system = finestra di sistema
     * (barra, pannelli) che non conta.
     */
    public void top(String pkg, boolean camera, boolean ours, boolean system, long now) {
        if (pkg == null || system) return;
        // 2.0.2 (aggiunta H): una telecamera davvero davanti conferma la R letta all'avvio
        if (camera && pendingRAt >= 0 && !reverse) {
            lastTopCamera = true;
            lastTop = pkg;
            long at = pendingRAt;
            pendingRAt = -1;
            String note = "R all'avvio confermata: telecamera davanti (" + pkg + ") dopo " + (now - at) + " ms";
            gear(REVERSE, now);
            startupNote = note;   // gear() scrive la sua nota: si tiene quella con la telecamera e il tempo
        }
        if (lastTopCamera && !camera && reverse) cameraGoneAt = now;   // 1.4.3 (punto 3): la telecamera è sparita
        if (camera) cameraGoneAt = -1;
        lastTop = pkg;
        lastTopCamera = camera;
        if (camera) {
            if (reverse) {
                seenInReverse.add(pkg);
                if (responder.isEmpty()) {
                    responder = pkg;
                    responderMs = now - reverseAt;
                }
            }
            if (!user360.isEmpty()) user360Shown = true;
        } else if (!ours) {
            // tasto 360: la protezione la tolgono un'ALTRA app davanti (o Home, o la chiusura); il launcher stesso no,
            // perché subito dopo il tocco può arrivare un suo evento prima che la telecamera compaia
            user360 = "";
            user360Shown = false;
        } else if (user360Shown) {
            // il launcher torna davanti dopo che la telecamera del tasto 360 era comparsa: è stata chiusa
            user360 = "";
            user360Shown = false;
        }
        if (ours && reverse && !cameraJustClosed(now)) startOver(now);   // 1.4.3 (punto 3): non dopo una chiusura dell'auto
        else endOver(now);
    }

    /**
     * 1.4.3 (punto 2a): una telecamera comparsa come FINESTRA sopra le altre (MG4 Camera Mod, MG4 Vista), vista nelle
     * finestre di sistema e non come app davanti. Conta solo in R.
     */
    public void cameraWindow(String pkg, long now) {
        cameraWindow(pkg, now, reverses, false);
    }

    /**
     * 1.4.3 (revisione): lettura delle finestre della R numero gen (reverses all'inizio della lettura). Vale anche se nel
     * frattempo la R è finita (la lettura può durare fino a 1,5 s), purché non ne sia cominciata un'altra.
     */
    public void cameraWindow(String pkg, long now, int gen, boolean afterEnd) {
        if (pkg == null || pkg.isEmpty() || gen != reverses || reverses == 0) return;
        if (!reverse && !afterEnd) return;
        seenInReverse.add(pkg);
        if (responder.isEmpty()) {
            responder = pkg;
            responderMs = now - reverseAt;
        }
    }

    /** 1.4.3 (punto 3): avviso dell'auto «telecamere chiuse» (dove esiste: SWI132). */
    public void camerasClosed(long now) {
        if (reverse) closedNoticeAt = now;
    }

    /** 1.4.3 (punto 3): la telecamera si è appena chiusa (meno di 2 s fa) in questa R. */
    public boolean cameraJustClosed(long now) {
        long at = Math.max(cameraGoneAt, closedNoticeAt);
        return reverse && at >= 0 && now - at < CLOSED_GRACE_MS && !lastTopCamera;
    }

    /**
     * 1.4.3 (punto 3): il launcher è comparso davanti con la leva in R. Restituisce true se va tolto subito da davanti
     * (e si conta); false se l'auto ha appena chiuso la telecamera (meno di 2 s): la marcia letta è solo in ritardo, non
     * si conta e non si toglie (chi chiama ricontrolla dopo la tolleranza).
     */
    public boolean launcherResumedInReverse(long now) {
        return launcherResumedInReverse(now, true);
    }

    /**
     * 1.4.3 (revisione): come sopra, con cameraInStack = c'è ancora un'attività telecamera nella pila delle app (letta
     * adesso; nel dubbio true). onResume del launcher arriva di solito PRIMA dell'evento dell'accessibilità: se l'ultima
     * app vista era una telecamera ma la sua attività non è più nella pila, l'ha chiusa l'auto (tolleranza). Se c'è
     * ancora, il launcher le è passato sopra: va tolto.
     */
    public boolean launcherResumedInReverse(long now, boolean cameraInStack) {
        if (lastTopCamera && !cameraInStack) {
            // 1.4.4 (dalla SWI133 0.6.3): la telecamera non c'è più anche se la R è già finita; altrimenti alla R dopo
            // verrebbe presa per una che ha già risposto. La chiusura (tolleranza) vale solo dentro la R
            lastTopCamera = false;
            if (reverse) cameraGoneAt = now;
            else cleanedAfterEnd++;
        }
        if (cameraJustClosed(now)) return false;
        startOver(now);
        return true;
    }

    /**
     * 1.4.4 (revisione): launcher tornato davanti FUORI dalla R. Se l'ultima app vista era una telecamera ma la sua
     * attività non è più nella pila, l'ha chiusa l'auto: lo stato «telecamera davanti» si pulisce, così la R dopo non la
     * prende per una risposta. Niente conteggi (non è una R). Restituisce true se ha pulito.
     */
    public boolean launcherResumedOutsideReverse(boolean cameraInStack) {
        if (reverse || !lastTopCamera || cameraInStack) return false;
        lastTopCamera = false;
        cleanedAfterEnd++;
        return true;
    }

    /** 1.4.4 (dalla SWI132 0.6.4): giri massimi del ricontrollo dopo la tolleranza in una R. */
    public static final int RECHECK_MAX = 3;
    public static final int RECHECK_LEAVE = 0, RECHECK_AGAIN = 1, RECHECK_STOP = 2;

    /**
     * 1.4.4 (dalla SWI132 0.6.4): cosa fa il ricontrollo dopo i 2 s di tolleranza con la leva ancora in R e il launcher
     * davanti. leave = la regola dice di togliersi; left = ms che restano alla tolleranza (ripartita da un nuovo
     * «chiuse»); rounds = giri già fatti in questa R. Con la tolleranza che riparte si ricontrolla al massimo 3 volte,
     * poi il launcher si toglie comunque (telecamera che va e viene).
     */
    public static int recheckAction(boolean leave, long left, int rounds) {
        if (leave) return RECHECK_LEAVE;
        if (left <= 0) return RECHECK_STOP;
        return rounds < RECHECK_MAX ? RECHECK_AGAIN : RECHECK_LEAVE;
    }

    /** Tasto 360: l'utente ha aperto una telecamera. */
    public void user360(String pkg, long now) {
        user360 = pkg == null ? "" : pkg;
        user360At = now;
        user360Shown = false;
    }

    /** d) tasto Home premuto fuori dalla R: la protezione del tasto 360 finisce. */
    public void homePressed() {
        user360 = "";
        user360Shown = false;
    }

    /**
     * c) motivo per cui adesso il launcher NON può venire davanti né aprire un'altra app (null = può).
     *
     * @param top       app davanti adesso (null = non letta: vale l'ultima vista)
     * @param topCamera è una telecamera
     * @param user      true se l'ha chiesto l'utente con un tocco o un gesto
     */
    public String blockReason(long now, boolean reverseNow, String top, boolean topCamera, boolean user) {
        if (reverseNow || reverse) return "leva in R";
        if (reverseEndAt >= 0 && now - reverseEndAt < AFTER_R_MS) return "uscita dalla R da " + (now - reverseEndAt) + " ms";
        if (user) return null;   // fuori dalla R i comandi toccati dall'utente funzionano
        String t = top != null ? top : lastTop;
        boolean cam = top != null ? topCamera : lastTopCamera;
        if (cam) return "telecamera davanti (" + t + ")";
        if (!user360.isEmpty() && !user360Shown && user360At >= 0 && now - user360At < USER360_WAIT_MS)
            return "telecamera del tasto 360 in arrivo (" + user360 + ")";
        return null;
    }

    // --- 2.0.2 (aggiunta H, issue SWI68 #79): R all'avvio confermata, marcia vecchia, tasto Home ---
    /** Finestra dell'accensione, distanza minima tra due letture R, età oltre la quale la marcia «in R» si rilegge. */
    public static final long STARTUP_MS = 15_000, CONFIRM_MS = 500, STALE_MS = 2000;
    long startAt = -1, pendingRAt = -1;
    /** Nota sull'ultima R all'avvio (confermata / scartata e perché): chi chiama la scrive nel log e la azzera. */
    String startupNote;

    /** Inizio del processo (accensione): da qui contano i primi 15 s. */
    public void boot(long now) {
        startAt = now;
        pendingRAt = -1;
    }

    boolean inStartup(long now) {
        return startAt >= 0 && now - startAt < STARTUP_MS;
    }

    /** R letta all'avvio non ancora confermata (per chi deve rileggere la marcia). */
    public boolean pendingStartupReverse() {
        return pendingRAt >= 0;
    }

    /** Nota da scrivere in retro.avvioR (null = niente di nuovo); la azzera. */
    public String takeStartupNote() {
        String n = startupNote;
        startupNote = null;
        return n;
    }

    /** La marcia «in R» va riletta subito: è R da un pezzo e l'ultima lettura vera ha più di 2 s. */
    public static boolean stale(boolean reverse, long now, long lastReadAt) {
        return reverse && (lastReadAt < 0 || now - lastReadAt > STALE_MS);
    }

    /**
     * Tasto Home: null = il launcher viene SEMPRE davanti; altrimenti il motivo per restare dietro. L'unico caso è la marcia
     * letta in quel momento = R E una telecamera davvero visibile (mai coprire la telecamera in una R vera).
     */
    public static String homeDecision(int gearReadNow, boolean cameraVisible) {
        if (gearReadNow == REVERSE && cameraVisible) return "marcia letta adesso R e telecamera visibile";
        return null;
    }

    /** d) il tasto Home porta al launcher? (fuori dalla R e dai 3 s dopo: sempre, anche con una telecamera davanti) */
    public boolean homeAllowed(long now, boolean reverseNow) {
        return !(reverseNow || reverse) && !(reverseEndAt >= 0 && now - reverseEndAt < AFTER_R_MS);
    }

    void startOver(long now) {
        if (overSince < 0) {
            overSince = now;
            overTimes++;
        }
    }

    void endOver(long now) {
        if (overSince >= 0) {
            overMaxMs = Math.max(overMaxMs, now - overSince);
            overSince = -1;
        }
    }

    /** Il launcher è davanti in R adesso (onResume con la leva in R). */
    public void launcherShownInReverse(long now) {
        startOver(now);
    }

    /** Il launcher non è più davanti (onPause). */
    public void launcherHidden(long now) {
        endOver(now);
    }

    public boolean reverse() {
        return reverse;
    }

    /** Per le prove e per un nuovo avvio. */
    public void reset() {
        reverse = false;
        reverseAt = reverseEndAt = -1;
        responder = user360 = lastTop = "";
        responderMs = user360At = -1;
        user360Shown = lastTopCamera = false;
        seenInReverse.clear();
        cameraGoneAt = closedNoticeAt = -1;
        reverses = overTimes = cleanedAfterEnd = 0;
        lastBadGear = Integer.MIN_VALUE;
        overMaxMs = 0;
        overSince = -1;
    }
}
