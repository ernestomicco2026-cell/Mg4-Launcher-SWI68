// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.4 (punto 3, issue SWI68 #89): titoli della musica USB scritti in turco (Windows-1254) che arrivano già letti come
 * occidentale (Latin-1): «Çakýl Taþlarý» invece di «Çakıl Taşları». Si rimettono a posto sei lettere, solo con la
 * lingua turca (in islandese, ceco e slovacco quelle lettere sono giuste) e solo per la sorgente USB. Si corregge solo
 * quello che si mostra: per riconoscere o avviare un brano resta l'originale. Senza Android: provata da tests/test_204.py.
 */
public final class TurkishText {
    private TurkishText() {}

    private static final char[] FROM = {'ý', 'þ', 'ð', 'Ý', 'Þ', 'Ð'};
    private static final char[] TO = {'ı', 'ş', 'ğ', 'İ', 'Ş', 'Ğ'};

    /** La correzione vale per questa lingua (codice ISO, es. «tr») e questa sorgente (usb = USB 1 o 2)? */
    public static boolean active(String language, boolean usb) {
        return usb && "tr".equalsIgnoreCase(language);
    }

    /** Testo con le sei lettere rimesse a posto; null e vuoto restano come sono. */
    public static String fix(String s) {
        if (s == null || s.isEmpty()) return s;
        char[] c = null;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            for (int k = 0; k < FROM.length; k++) {
                if (ch == FROM[k]) {
                    if (c == null) c = s.toCharArray();
                    c[i] = TO[k];
                    break;
                }
            }
        }
        return c == null ? s : new String(c);
    }

    private static volatile int fixed;
    private static volatile String lastState = "";
    /** Titoli diversi corretti (solo l'impronta, mai il testo): la home ridisegna ogni secondo. */
    private static final java.util.Set<Integer> seen = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Da mostrare: corretto se la correzione è attiva, originale altrimenti. Conta i titoli corretti (mai i titoli nel log). */
    public static String shown(String s, String language, boolean usb) {
        boolean on = active(language, usb);
        String state = on ? "sì" : "no (" + (!"tr".equalsIgnoreCase(language) ? "lingua " + language : "sorgente non USB") + ")";
        String out = on ? fix(s) : s;
        boolean counted = false;
        if (on && out != null && !out.equals(s) && seen.size() < 2000 && seen.add(s.hashCode())) {
            fixed++;
            counted = true;
        }
        if (counted || !state.equals(lastState)) {
            lastState = state;
            dirty = true;
        }
        return out;
    }

    private static volatile boolean dirty;

    /** true una volta dopo ogni cambio (stato o conteggio): chi chiama scrive verifica.titoliUsb. */
    public static boolean takeDirty() {
        boolean d = dirty;
        dirty = false;
        return d;
    }

    public static String line() {
        return "· correzione dei titoli turchi attiva: " + lastState + " · titoli corretti in questo avvio " + fixed
                + " · solo sorgente USB, solo lingua turca, solo il testo mostrato";
    }
}
