// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.3 (punto 3): regole del collegamento con MG4 Radio, senza Android (provate da tests/test_203.py).
 */
public final class RadioLinkRule {
    private RadioLinkRule() {
    }

    /**
     * Motivo per cui il contratto NON si usa, oppure null se si può usare. installed = pacchetto com.mg4.radio presente,
     * meta = valore del meta-data mg4.radio_collegamento (Android lo salva come numero: «1»), permission = permesso
     * com.mg4.radio.permission.COLLEGAMENTO concesso (stessa firma di piattaforma).
     */
    public static String unavailable(boolean installed, String meta, boolean permission) {
        if (!installed) return "MG4 Radio non installata";
        if (meta == null) return "MG4 Radio senza collegamento (versione prima della 0.1.9)";
        int v;
        try {
            v = (int) Double.parseDouble(meta.trim());
        } catch (NumberFormatException e) {
            return "versione del contratto non valida («" + meta + "»)";
        }
        if (v != Mg4RadioLinkVersion.SUPPORTED) return "versione del contratto " + v + " non supportata (il launcher conosce la " + Mg4RadioLinkVersion.SUPPORTED + ")";
        if (!permission) return "permesso di collegamento non concesso (firma diversa)";
        return null;
    }

    /** Comando del contratto per un tasto della radio: avanti/indietro, play/pausa, ricerca. */
    public static String command(String what, boolean playing) {
        switch (what) {
            case "avanti": return "avanti";
            case "indietro": return "indietro";
            case "play_pausa": return playing ? "pausa" : "play";
            case "ricerca_su": return "cerca_su";
            case "ricerca_giu": return "cerca_giu";
            default: return null;
        }
    }

    /** Banda del contratto → banda del servizio radio SAIC (FM 1, DAB 3 come in MediaClient). 0 = nessuna stazione. */
    public static int band(String band, int bandFm, int bandDab) {
        if ("DAB".equalsIgnoreCase(band)) return bandDab;
        if ("FM".equalsIgnoreCase(band)) return bandFm;
        return 0;
    }

    /** Versione del contratto che questo launcher sa usare. */
    static final class Mg4RadioLinkVersion {
        static final int SUPPORTED = 1;
    }
}
