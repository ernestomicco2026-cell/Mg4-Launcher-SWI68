package com.mg4.launcher.svc;

/**
 * 1.4.2 (punto 1g): SICUREZZA DELLA TELECAMERA, le regole SENZA Android (si provano con tests/). Controlla PRIMA e DOPO
 * la retromarcia, ripara, ma NON tocca mai la R mentre succede (niente aperture in R).
 * <ul>
 * <li>controllo a riposo (all'accensione e a ogni P, auto ferma): la telecamera che deve rispondere è installata, accesa
 * in tutte le sue parti e con il servizio vivo. Se serve l'originale e qualcosa è spento: si riaccende, UNA volta per
 * accensione; se il servizio è fermo si fa ripartire, UNA volta per accensione (solo riaccendere: niente arresti forzati,
 * decisione di Ernesto). L'app esterna non si tocca mai: solo controllo;</li>
 * <li>app esterna che non risponde: se in R l'app esterna (scelta o Automatica) non compare per 2 retromarce di fila,
 * lunghe almeno 4 s, alla prima P si passa da soli a «Originale» e si avvisa. Quando l'app risponde il conteggio si
 * azzera. Alla prima R in cui l'app esterna non va la telecamera non compare: si sistema dalla R dopo (voluto);</li>
 * <li>crash della telecamera originale (registro dei crash): alla prima P la si fa ripartire, una volta;</li>
 * <li>«Ripara la telecamera da sola» spento: solo controllo e log, nessuna riparazione e nessun passaggio automatico.</li>
 * </ul>
 */
public final class CameraGuardLogic {
    public static final long MIN_REVERSE_MS = 4000;
    public static final int MISSES_TO_SWITCH = 2;

    /** Problemi trovati (codici per i testi nelle 8 lingue). */
    public static final int P_NONE = 0, P_ORIG_MISSING = 1, P_ORIG_OFF = 2, P_SERVICE_STOPPED = 3, P_EXT_MISSING = 4,
            P_EXT_OFF = 5, P_ORIG_CRASH = 6, P_EXT_SILENT = 7;
    /** Riparazioni (codici per i testi nelle 8 lingue). */
    public static final int R_REENABLE = 1, R_RESTART = 2, R_SWITCH = 3;

    int misses;
    boolean switchPending;
    boolean reenabledThisBoot, restartedThisBoot;

    /**
     * Fine di una retromarcia. expectedExternal = app esterna che doveva rispondere ("" o null se doveva rispondere
     * l'originale); seen = telecamere comparse davanti in quella R.
     */
    public void reverseEnded(long durationMs, String expectedExternal, java.util.Set<String> seen) {
        follow(expectedExternal);
        if (expectedExternal == null || expectedExternal.isEmpty()) {
            misses = 0;   // risponde l'originale: niente da contare né da passare
            switchPending = false;
            return;
        }
        if (seen != null && seen.contains(expectedExternal)) {
            misses = 0;   // l'app esterna ha risposto: conteggio azzerato
            switchPending = false;
            return;
        }
        if (durationMs < MIN_REVERSE_MS) return;   // una R di un attimo non vale
        misses++;
        if (misses >= MISSES_TO_SWITCH) switchPending = true;
    }

    /** App esterna seguita dal conteggio: se la scelta cambia, il conteggio di quella vecchia non vale più. */
    String following = "";

    void follow(String expectedExternal) {
        String e = expectedExternal == null ? "" : expectedExternal;
        if (!e.equals(following)) {
            following = e;
            misses = 0;
            switchPending = false;
        }
    }

    public int misses() {
        return misses;
    }

    /** Esito del controllo a riposo. */
    public static final class Plan {
        /** Problema trovato (P_*), P_NONE = tutto a posto. */
        public int problem = P_NONE;
        /** Azioni da fare, in quest'ordine. */
        public boolean switchToOriginal, reenable, startService;
        /** Riparato (o da riparare adesso); false = il problema resta (riparazione spenta o già fatta in questa accensione). */
        public boolean repairing;

        public boolean any() {
            return switchToOriginal || reenable || startService;
        }
    }

    /**
     * Controllo a riposo. Va chiamato SOLO ad auto ferma in P (mai in marcia né in R): chi chiama lo garantisce.
     *
     * @param repairOn         «Ripara la telecamera da sola» acceso
     * @param expectedExternal app esterna che deve rispondere, "" o null = l'originale
     * @param extInstalled     l'app esterna è installata
     * @param extEnabled       l'app esterna è accesa (non spenta nel PackageManager)
     * @param origInstalled    l'originale è installata
     * @param origActive       l'originale è accesa in tutte le sue parti
     * @param serviceAlive     il servizio dell'originale è vivo
     * @param origCrashed      c'è un crash dell'originale non ancora curato
     */
    public Plan atRest(boolean repairOn, String expectedExternal, boolean extInstalled, boolean extEnabled,
                       boolean origInstalled, boolean origActive, boolean serviceAlive, boolean origCrashed) {
        Plan p = new Plan();
        follow(expectedExternal);
        boolean external = expectedExternal != null && !expectedExternal.isEmpty();
        if (switchPending && external) {
            if (!repairOn || !origInstalled) {   // spento: solo avviso; originale assente: non si passa a una telecamera che non c'è
                p.problem = P_EXT_SILENT;
                return p;
            }
            p.switchToOriginal = true;
            switchPending = false;
            misses = 0;
            external = false;   // da qui deve rispondere l'originale
        }
        if (external) {
            // l'app esterna non si tocca mai: solo controllo
            if (!extInstalled) p.problem = P_EXT_MISSING;
            else if (!extEnabled) p.problem = P_EXT_OFF;
            return p;
        }
        if (!origInstalled) {
            p.problem = P_ORIG_MISSING;
            return p;
        }
        if (!origActive) {
            if (p.problem == P_NONE) p.problem = P_ORIG_OFF;
            if (repairOn && !reenabledThisBoot) {
                p.reenable = true;
                reenabledThisBoot = true;
            }
            p.repairing = p.any();
            return p;   // il servizio si guarda al controllo dopo, con l'app accesa
        }
        if (!serviceAlive || origCrashed) {
            if (p.problem == P_NONE) p.problem = origCrashed ? P_ORIG_CRASH : P_SERVICE_STOPPED;
            if (repairOn && !restartedThisBoot) {
                p.startService = true;
                restartedThisBoot = true;
            }
        }
        p.repairing = p.any();
        return p;
    }

    /** Nuova accensione (avvio del launcher): le riparazioni «una volta per accensione» tornano possibili. */
    public void newBoot() {
        reenabledThisBoot = restartedThisBoot = false;
    }

    /** Per le prove. */
    public void reset() {
        misses = 0;
        switchPending = false;
        following = "";
        newBoot();
    }
}
