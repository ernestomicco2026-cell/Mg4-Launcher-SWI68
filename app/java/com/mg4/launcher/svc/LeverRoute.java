// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.3 (punto 1, regola comune ai 4 launcher): instradamento dei tasti della levetta destra del volante. Senza Android:
 * provata da tests/test_203.py.
 *
 * Quando arriva un tasto della levetta (avanti, indietro, pressione) si ricorda la sorgente in onda e il suo stato, si
 * aspetta fino a 500 ms: se l'auto ha già cambiato stazione/brano o stato da sola, il launcher non fa niente; altrimenti
 * esegue il comando sulla sorgente in onda (radio, MG4 Radio, sessione media), mai su Android Auto / CarPlay, mai in
 * retromarcia o durante una chiamata. Pressione lunga di avanti/indietro = un solo salto.
 *
 * SWI68: avanti, indietro e play/pausa li eseguono i servizi radio e media SAIC (verificato nel firmware R69 e nei log):
 * {@code launcherActs} è falso, il launcher guarda soltanto e scrive l'instradamento. Comportamento uguale alla 2.0.2.
 */
public final class LeverRoute {
    private LeverRoute() {
    }

    /** Attesa massima della risposta dell'auto prima che il launcher esegua il comando. */
    public static final long WAIT_MS = 500;

    public enum Key {NEXT, PREV, PRESS}

    public enum Action {NONE, RADIO_NEXT, RADIO_PREV, RADIO_PLAY_PAUSE, MG4RADIO_NEXT, MG4RADIO_PREV, MG4RADIO_PLAY,
        MG4RADIO_PAUSE, SESSION_NEXT, SESSION_PREV, SESSION_PLAY, SESSION_PAUSE}

    /** Sorgenti come in MediaClient (SRC_*). */
    public static final int SRC_RADIO = 1, SRC_USB = 2, SRC_ONLINE = 3, SRC_BT = 4, SRC_CARPLAY = 5, SRC_AAUTO = 6, SRC_APP = 7;

    /**
     * 2.0.4: tabella dei tasti, uguale nelle 4 varianti (issue SWI132 #6; nella 2.0.3 297/298 erano letti per sbaglio come
     * avanti/indietro):
     * <pre>
     *   avviso SAIC (hardkey.report)   SystemUI (KEY_CODE)   significato
     *   297                            1                     volume +        mai della levetta
     *   298                            2                     volume −        mai della levetta
     *   299                            4                     indietro
     *   300                            5                     avanti
     *   301                            3                     pressione (play/pausa)
     * </pre>
     */
    public static final int SAIC_VOL_UP = 297, SAIC_VOL_DOWN = 298, SAIC_PREV = 299, SAIC_NEXT = 300, SAIC_PRESS = 301;
    public static final int SYS_VOL_UP = 1, SYS_VOL_DOWN = 2, SYS_PRESS = 3, SYS_PREV = 4, SYS_NEXT = 5;

    /**
     * Codice → tasto. saicBroadcast = KEY_CODE di SystemUI (5 avanti, 4 indietro, 3 pressione); altrimenti avviso SAIC
     * hardkey.report (300 avanti, 299 indietro, 301 pressione) o tasti multimediali Android (87 avanti, 88 indietro,
     * 85/79/126/127 play-pausa). Volume (1/2, 297/298) e tutto il resto: null, nessuna azione.
     */
    public static Key key(int code, boolean saicBroadcast) {
        if (saicBroadcast) {
            switch (code) {
                case SYS_NEXT: return Key.NEXT;
                case SYS_PREV: return Key.PREV;
                case SYS_PRESS: return Key.PRESS;
                default: return null;
            }
        }
        switch (code) {
            case SAIC_NEXT: case 87: return Key.NEXT;
            case SAIC_PREV: case 88: return Key.PREV;
            case SAIC_PRESS: case 85: case 79: case 126: case 127: return Key.PRESS;
            default: return null;
        }
    }

    /** 2.0.4: rotella del volume (mai un tasto della levetta). */
    public static boolean isVolume(int code, boolean saicBroadcast) {
        return saicBroadcast ? code == SYS_VOL_UP || code == SYS_VOL_DOWN : code == SAIC_VOL_UP || code == SAIC_VOL_DOWN;
    }

    /** 2.0.4 (punto 4): dove il launcher guarda soltanto (SWI68) si aspetta fino a 3 s prima di dare un esito. */
    public static final long OBSERVE_ONLY_MS = 3000;

    /** Stato della sorgente in onda al momento del tasto e dopo. */
    public static final class Snap {
        public final int source;
        public final String item;      // stazione/frequenza o brano
        public final boolean playing;

        public Snap(int source, String item, boolean playing) {
            this.source = source;
            this.item = item == null ? "" : item;
            this.playing = playing;
        }

        /** L'auto ha fatto qualcosa da sola: sorgente, stazione/brano o riproduzione cambiati. */
        public boolean changedFrom(Snap before) {
            return before == null || source != before.source || !item.equals(before.item) || playing != before.playing;
        }
    }

    public static final class Decision {
        public final Action action;
        public final String route;      // testo per media.tastiVolante (mai «—»)
        public final boolean unanswered; // comando del launcher senza effetto (per verifica.levetta: ✗)
        public final boolean noChangeSeen; // 2.0.4: solo osservazione, nessun cambio visto (per verifica.levetta: «·»)

        Decision(Action action, String route, boolean unanswered) {
            this(action, route, unanswered, false);
        }

        Decision(Action action, String route, boolean unanswered, boolean noChangeSeen) {
            this.action = action;
            this.route = route;
            this.unanswered = unanswered;
            this.noChangeSeen = noChangeSeen;
        }
    }

    /** Prima di aspettare: casi in cui il launcher non interviene mai. null = si aspetta l'auto. */
    public static Decision ignore(int source, boolean inCall, boolean reverse) {
        if (inCall) return new Decision(Action.NONE, "ignorato (chiamata)", false);
        if (reverse) return new Decision(Action.NONE, "ignorato (R)", false);
        if (source == SRC_AAUTO || source == SRC_CARPLAY) return new Decision(Action.NONE, "ignorato (AA-CarPlay)", false);
        return null;
    }

    /**
     * Dopo l'attesa. changedAfterMs ≥ 0 = l'auto ha cambiato da sola dopo quei ms (entro WAIT_MS); −1 = nessun cambio.
     * mg4Radio = MG4 Radio installata con il collegamento attivo; favorites = ci sono preferite (radio del launcher);
     * playing = la sorgente stava suonando (per la pressione); sessionPkg = pacchetto della sessione media in onda.
     */
    public static Decision decide(Key k, int source, long changedAfterMs, boolean launcherActs, boolean mg4Radio,
                                  boolean favorites, boolean playing, String sessionPkg) {
        Decision skip = ignore(source, false, false);
        if (skip != null) return skip;
        if (changedAfterMs >= 0) return new Decision(Action.NONE, "auto (da sola in " + changedAfterMs + " ms)", false);
        if (!launcherActs) {
            // 2.0.4 (punto 4): il launcher guarda soltanto; un cambio non visto non è un guasto del launcher
            return new Decision(Action.NONE, "nessun cambio visto entro " + OBSERVE_ONLY_MS / 1000
                    + " s: il tasto lo esegue l'auto (il launcher non manda comandi)", false, true);
        }
        if (k == null) return new Decision(Action.NONE, "ignorato (tasto non della levetta)", false);
        if (source == SRC_RADIO) {
            if (mg4Radio) {
                Action a = k == Key.NEXT ? Action.MG4RADIO_NEXT : k == Key.PREV ? Action.MG4RADIO_PREV
                        : playing ? Action.MG4RADIO_PAUSE : Action.MG4RADIO_PLAY;
                return new Decision(a, "launcher → MG4 Radio", false);
            }
            Action a = k == Key.NEXT ? Action.RADIO_NEXT : k == Key.PREV ? Action.RADIO_PREV : Action.RADIO_PLAY_PAUSE;
            return new Decision(a, "launcher → radio" + (k == Key.PRESS ? "" : favorites ? " (preferite)" : " (elenco stazioni)"), false);
        }
        if (source == SRC_USB || source == SRC_BT || source == SRC_ONLINE || source == SRC_APP) {
            Action a = k == Key.NEXT ? Action.SESSION_NEXT : k == Key.PREV ? Action.SESSION_PREV
                    : playing ? Action.SESSION_PAUSE : Action.SESSION_PLAY;
            return new Decision(a, "launcher → sessione " + (sessionPkg == null || sessionPkg.isEmpty() ? "in onda" : sessionPkg), false);
        }
        return new Decision(Action.NONE, "ignorato (nessuna sorgente in onda)", true);
    }

    /** Pressione lunga di avanti/indietro: un solo salto, le ripetizioni del tasto tenuto premuto non contano. */
    public static boolean repeatOfLongPress(Key k, boolean longPress, boolean alreadyJumped) {
        return (k == Key.NEXT || k == Key.PREV) && longPress && alreadyJumped;
    }
}
