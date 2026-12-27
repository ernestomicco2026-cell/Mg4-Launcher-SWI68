// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.2 (punto 2): scelta del paese senza Android, provata da tests/test_202.py. Usata dai loghi radio (LogoPacks) e,
 * dalla 2.0.2, dal tema «Festa del Paese», che segue la stessa scelta.
 * <ul>
 *   <li>{@link #fromChoice}: se il paese dei loghi è scelto a mano vince il primo scelto, altrimenti l'automatico;</li>
 *   <li>{@link #decide}: automatico senza RDS, nello stesso ordine di sempre: lingua e regione d'accordo → fuso →
 *       regione da sola → lingua → IT. Così un'auto «it-CH» con fuso Europe/Rome e lingua it dà IT, non CH.</li>
 * </ul>
 */
public final class CountryRule {
    public static final String AUTO = "auto";

    private CountryRule() {}

    /** {paese, motivo}. Valori null = non noti. L'inglese non conta come accordo con la regione (en-GB di serie). */
    public static String[] decide(String lang, String langCountry, String regionCountry, String tzCountry) {
        String agree = langCountry != null && langCountry.equals(regionCountry) && !"en".equals(lang) ? langCountry : null;
        if (agree != null) return new String[]{agree, "lingua e regione"};
        if (tzCountry != null) return new String[]{tzCountry, "fuso"};
        if (regionCountry != null) return new String[]{regionCountry, "regione"};
        if (langCountry != null) return new String[]{langCountry, "lingua"};
        return new String[]{"IT", "predefinito"};
    }

    /** Paese da usare: il primo scelto a mano («IT,FR» → IT) o, con «auto», quello automatico. */
    public static String fromChoice(String choice, String auto) {
        if (choice != null && !choice.isEmpty() && !AUTO.equals(choice)) {
            for (String s : choice.split(",")) {
                String c = s.trim().toUpperCase(java.util.Locale.ROOT);
                if (c.length() == 2) return c;
            }
        }
        return auto == null ? "" : auto;
    }

    /** Fonte per la riga festa.paese. */
    public static String source(String choice) {
        return choice != null && !choice.isEmpty() && !AUTO.equals(choice) ? "scelta dei loghi a mano" : "automatico (come i loghi)";
    }
}
