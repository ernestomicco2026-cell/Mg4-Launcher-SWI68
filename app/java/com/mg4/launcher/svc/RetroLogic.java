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
    int reverses;
    int overTimes;
    long overMaxMs, overSince = -1;

    /** Una marcia vera? (valori validi del servizio: &gt; 0) */
    public static boolean validGear(int g) {
        return g != Integer.MIN_VALUE && g > 0;
    }

    /**
     * Lettura della marcia (avviso del servizio o lettura periodica) arrivata adesso. Restituisce true se la R è appena
     * finita (per la sicurezza della telecamera: durata e telecamere viste).
     */
    public boolean gear(int g, long now) {
        if (!validGear(g)) return false;   // non letta o non valida: non cambia niente
        if (g == REVERSE) {
            if (reverse) return false;
            reverse = true;
            reverseAt = now;
            reverseEndAt = -1;
            responder = "";
            responderMs = -1;
            seenInReverse.clear();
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
        if (ours && reverse) startOver(now);
        else endOver(now);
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
        reverses = overTimes = 0;
        overMaxMs = 0;
        overSince = -1;
    }
}
