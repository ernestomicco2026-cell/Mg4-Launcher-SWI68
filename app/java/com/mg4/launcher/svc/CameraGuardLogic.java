// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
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
 * 1.4.3 (punto 2, decisione di Ernesto: «vale chi risponde davvero, niente battaglia con le app 360»):
 * <ul>
 * <li>una R conta come «con risposta» se è comparsa QUALSIASI telecamera (un'app 360 nota o l'originale); il passaggio a
 * «Originale» si fa solo se in 2 R di fila (≥ 4 s) non è comparsa NESSUNA telecamera;</li>
 * <li>in Automatica deve rispondere l'app che ha risposto all'ultima R, poi chi tiene spenta l'originale (MG4 Camera
 * Mod), poi l'ordine delle app note ({@link #chooseAuto});</li>
 * <li>STOP ALLA BATTAGLIA: se il launcher ha riacceso l'originale e la ritrova spenta mentre è installata un'app 360
 * esterna, non la riaccende più (avviso una volta). Si riprova solo se l'utente cambia la scelta o l'app viene tolta.</li>
 * </ul>
 */
public final class CameraGuardLogic {
    public static final long MIN_REVERSE_MS = 4000;
    public static final int MISSES_TO_SWITCH = 2;

    /** Problemi trovati (codici per i testi nelle 8 lingue). */
    public static final int P_NONE = 0, P_ORIG_MISSING = 1, P_ORIG_OFF = 2, P_SERVICE_STOPPED = 3, P_EXT_MISSING = 4,
            P_EXT_OFF = 5, P_ORIG_CRASH = 6, P_EXT_SILENT = 7, P_ORIG_OFF_BY_APP = 8;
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
        if (seen != null && !seen.isEmpty()) {
            misses = 0;   // 1.4.3: è comparsa una telecamera (quella attesa o un'altra): la R ha avuto risposta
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

        /** 1.4.3: app 360 esterna che spegne l'originale (P_ORIG_OFF_BY_APP); blockedNow = blocco appena deciso (avviso). */
        public String offender = "";
        public boolean blockedNow;
        /** 1.4.3 (revisione): l'app esterna non risponde e l'originale è bloccata: nessuna telecamera da passare. */
        public boolean silentBlocked;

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
        return atRest(repairOn, expectedExternal, extInstalled, extEnabled, origInstalled, origActive, serviceAlive, origCrashed, "");
    }

    /**
     * 1.4.3: come sopra, più offender = app 360 esterna installata che può spegnere l'originale ("" = nessuna). Serve
     * per fermare la battaglia (punto 2c).
     */
    public Plan atRest(boolean repairOn, String expectedExternal, boolean extInstalled, boolean extEnabled,
                       boolean origInstalled, boolean origActive, boolean serviceAlive, boolean origCrashed, String offender) {
        Plan p = new Plan();
        boolean hasOffender = offender != null && !offender.isEmpty();
        // l'app bloccata non c'è più (nessuna app 360, o è installata un'altra): si riprova da capo
        if (!hasOffender || !blockedBy.isEmpty() && !blockedBy.equals(offender)) {
            if (!blockedBy.isEmpty()) relitByUs = false;
            blockedBy = "";
        }
        if (!hasOffender) relitByUs = false;   // senza app 360 non c'è nessuna battaglia possibile
        follow(expectedExternal);
        boolean external = expectedExternal != null && !expectedExternal.isEmpty();
        if (switchPending && external) {
            if (!repairOn || !origInstalled) {   // spento: solo avviso; originale assente: non si passa a una telecamera che non c'è
                p.problem = P_EXT_SILENT;
                return p;
            }
            // 1.4.3 (revisione): originale spenta e bloccata da un'app 360: il passaggio non darebbe nessuna telecamera.
            // Non si passa, il conteggio resta e si segnala (niente passaggio silenzioso)
            if (!origActive && hasOffender && !blockedBy.isEmpty()) {
                p.problem = P_EXT_SILENT;
                p.offender = blockedBy;
                p.silentBlocked = true;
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
            // 1.4.3 (punto 2c): stop alla battaglia con l'app 360 che la rispegne
            if (hasOffender && !blockedBy.isEmpty()) {
                p.problem = P_ORIG_OFF_BY_APP;
                p.offender = blockedBy;
                p.repairing = false;
                return p;
            }
            if (hasOffender && relitByUs && repairOn && !p.switchToOriginal) {
                blockedBy = offender;
                p.problem = P_ORIG_OFF_BY_APP;
                p.offender = offender;
                p.blockedNow = true;
                return p;
            }
            if (repairOn && !reenabledThisBoot) {
                p.reenable = true;
                reenabledThisBoot = true;
                // relitByUs lo segna chi chiama SOLO se la riaccensione è riuscita davvero (markRelit)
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

    // --- 1.4.3 (punto 2c): stato della «battaglia», salvato nelle preferenze da chi chiama ---
    /** Il launcher ha riacceso l'originale (e da allora l'utente non ha cambiato scelta). */
    boolean relitByUs;
    /** App 360 che rispegne l'originale: "" = nessun blocco. */
    String blockedBy = "";

    public boolean relitByUs() {
        return relitByUs;
    }

    public String blockedBy() {
        return blockedBy;
    }

    /**
     * 1.4.3 (revisione): riaccensione dell'originale RIUSCITA da parte del launcher, con un'app 360 installata (solo allora
     * una nuova spegnimento è la «battaglia»).
     */
    public void markRelit(boolean withExternal) {
        if (withExternal) relitByUs = true;
    }

    /** Stato salvato (preferenze) da rimettere prima del controllo. */
    public void loadBattle(boolean relit, String blocked) {
        relitByUs = relit;
        blockedBy = blocked == null ? "" : blocked;
    }

    /** L'utente ha cambiato la scelta «Telecamera»: si riprova da capo. */
    public void userChoiceChanged() {
        relitByUs = false;
        blockedBy = "";
    }

    /**
     * 1.4.3 (punto 2b): in Automatica, app esterna che deve rispondere alla R. Ordine: l'app che ha risposto all'ultima R
     * (se è ancora installata; se era l'originale → l'originale), poi MG4 Camera Mod se tiene spenta l'originale, poi
     * l'ordine delle app note installate (MG4 Vista preferita se ce n'è più d'una).
     *
     * @param lastResponder  pacchetto della telecamera che ha risposto all'ultima R ("" o null = nessuna)
     * @param origOff        l'originale ha parti spente
     * @param installed      app 360 esterne note installate, nell'ordine dell'elenco
     * @param origPkg        pacchetto dell'originale
     * @return {pacchetto ("" = l'originale), perché}
     */
    public static String[] chooseAuto(String lastResponder, boolean origOff, String[] installed, String origPkg) {
        String last = lastResponder == null ? "" : lastResponder;
        if (!last.isEmpty()) {
            if (last.equals(origPkg)) return new String[]{"", "ha risposto l'originale all'ultima R"};
            for (String i : installed) if (i.equals(last)) return new String[]{last, "ha risposto all'ultima R"};
        }
        if (origOff) for (String i : installed) if (i.equals(MOD_PKG)) return new String[]{i, "tiene spenta l'originale"};
        if (installed.length == 0) return new String[]{"", "nessuna app 360 esterna"};
        if (installed.length > 1) for (String i : installed) if (i.equals(VISTA_PKG)) return new String[]{i, "ordine delle app note"};
        return new String[]{installed[0], "ordine delle app note"};
    }

    static final String MOD_PKG = "com.mg4mod.view360", VISTA_PKG = "com.mg4.cam360";

    /** Nuova accensione (avvio del launcher): le riparazioni «una volta per accensione» tornano possibili. */
    public void newBoot() {
        reenabledThisBoot = restartedThisBoot = false;
    }

    /** Per le prove. */
    public void reset() {
        misses = 0;
        switchPending = false;
        following = "";
        relitByUs = false;
        blockedBy = "";
        newBoot();
    }
}
