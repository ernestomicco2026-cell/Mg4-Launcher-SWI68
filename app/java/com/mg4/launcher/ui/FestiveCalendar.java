// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import java.time.LocalDate;

/**
 * 1.4.2 (punto 4): i periodi dei temi delle feste, SENZA Android (si provano con tests/). Tutto è calcolato dalla data
 * dell'auto e dal paese del sistema: niente anni né date di Pasqua scritti nel codice.
 * <ul>
 * <li>Natale 8/12 – 6/1; Capodanno 31/12 – 1/1; San Valentino 10–14/2; Carnevale Pasqua−52 … Pasqua−47; Pasqua
 * Pasqua−3 … Pasqua+1 (Meeus/Butcher); Halloween 25–31/10; Festa del Paese il giorno (o i giorni) del paese.</li>
 * <li>Priorità quando due periodi si toccano: Paese &gt; Capodanno &gt; Carnevale &gt; San Valentino &gt; Pasqua &gt;
 * Halloween &gt; Natale. Un tema spento lascia il posto al successivo attivo in quel giorno.</li>
 * <li>Orologio non ancora a posto (anno prima del 2026): nessun tema.</li>
 * </ul>
 */
public final class FestiveCalendar {
    public static final int NONE = 0, CHRISTMAS = 1, NEW_YEAR = 2, VALENTINE = 3, CARNIVAL = 4, EASTER = 5, HALLOWEEN = 6,
            COUNTRY = 7;
    /** Ordine di priorità (il primo vince). */
    public static final int[] PRIORITY = {COUNTRY, NEW_YEAR, CARNIVAL, VALENTINE, EASTER, HALLOWEEN, CHRISTMAS};
    /** Ordine nelle impostazioni (come nell'anno). */
    public static final int[] ALL = {CHRISTMAS, NEW_YEAR, VALENTINE, CARNIVAL, EASTER, HALLOWEEN, COUNTRY};
    /** Chiavi per le preferenze e i log. */
    public static final String[] KEY = {"", "natale", "capodanno", "sanValentino", "carnevale", "pasqua", "halloween", "paese"};

    /** Scelta generale: «automatico» (di serie) o «spento». */
    public static final String AUTO = "automatico", OFF = "spento";
    public static final int MIN_YEAR = 2026;

    private FestiveCalendar() {}

    /** Domenica di Pasqua (calendario gregoriano, algoritmo di Meeus/Jones/Butcher). */
    public static LocalDate easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31, day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(y, month, day);
    }

    // ---- paesi --------------------------------------------------------------------------------------------------------

    /** Disposizione della bandiera: righe verticali, orizzontali, croce nordica, croce svizzera, e i tre speciali. */
    public static final int FLAG_V = 0, FLAG_H = 1, FLAG_NORDIC = 2, FLAG_SWISS = 3, FLAG_TR = 4, FLAG_PT = 5, FLAG_BR = 6;

    /** Un paese della tabella: giorni della festa {mese, giorno}, disposizione e colori della bandiera. */
    public static final class Country {
        public final String code;
        public final int[][] days;
        public final int layout;
        /** Colori della bandiera (ARGB), nell'ordine del disegno; per la croce: sfondo poi croce. */
        public final int[] colors;

        Country(String code, int[][] days, int layout, int... colors) {
            this.code = code;
            this.days = days;
            this.layout = layout;
            this.colors = colors;
        }
    }

    static final int W = 0xFFFFFFFF;
    public static final Country[] COUNTRIES = {
            new Country("IT", new int[][]{{6, 2}}, FLAG_V, 0xFF009246, W, 0xFFCE2B37),
            new Country("DE", new int[][]{{10, 3}}, FLAG_H, 0xFF000000, 0xFFDD0000, 0xFFFFCE00),
            new Country("FR", new int[][]{{7, 14}}, FLAG_V, 0xFF0055A4, W, 0xFFEF4135),
            new Country("ES", new int[][]{{10, 12}}, FLAG_H, 0xFFAA151B, 0xFFF1BF00, 0xFFAA151B),
            new Country("PL", new int[][]{{5, 3}, {11, 11}}, FLAG_H, W, 0xFFDC143C),
            new Country("TR", new int[][]{{10, 29}}, FLAG_TR, 0xFFE30A17, W),
            new Country("PT", new int[][]{{4, 25}, {6, 10}}, FLAG_PT, 0xFF046A38, 0xFFDA291C, 0xFFFFE000),
            new Country("BR", new int[][]{{9, 7}}, FLAG_BR, 0xFF009C3B, 0xFFFFDF00, 0xFF002776),
            new Country("NL", new int[][]{{4, 27}}, FLAG_H, 0xFFAE1C28, W, 0xFF21468B),
            new Country("BE", new int[][]{{7, 21}}, FLAG_V, 0xFF000000, 0xFFFDDA24, 0xFFEF3340),
            new Country("AT", new int[][]{{10, 26}}, FLAG_H, 0xFFED2939, W, 0xFFED2939),
            new Country("CH", new int[][]{{8, 1}}, FLAG_SWISS, 0xFFDA291C, W),
            new Country("IE", new int[][]{{3, 17}}, FLAG_V, 0xFF169B62, W, 0xFFFF883E),
            new Country("NO", new int[][]{{5, 17}}, FLAG_NORDIC, 0xFFBA0C2F, W, 0xFF00205B),
            new Country("SE", new int[][]{{6, 6}}, FLAG_NORDIC, 0xFF006AA7, 0xFFFECC00),
            new Country("DK", new int[][]{{6, 5}}, FLAG_NORDIC, 0xFFC8102E, W),
    };

    /** Paese della tabella, null se il codice è vuoto o il paese non ha una festa (anche GB). */
    public static Country country(String code) {
        if (code == null) return null;
        String c = code.trim().toUpperCase(java.util.Locale.ROOT);
        for (Country k : COUNTRIES) if (k.code.equals(c)) return k;
        return null;
    }

    /** Colori della bandiera adatti a cose piccole su sfondo scuro o chiaro (senza il nero puro). */
    public static int[] flagConfetti(Country k) {
        int n = 0;
        for (int col : k.colors) if ((col & 0xFFFFFF) != 0) n++;
        int[] out = new int[n];
        n = 0;
        for (int col : k.colors) if ((col & 0xFFFFFF) != 0) out[n++] = col;
        return out;
    }

    // ---- periodi ------------------------------------------------------------------------------------------------------

    /** Il giorno d è nel periodo del tema (paese = codice del paese del sistema). */
    public static boolean inPeriod(int theme, LocalDate d, String countryCode) {
        int m = d.getMonthValue(), day = d.getDayOfMonth();
        switch (theme) {
            case CHRISTMAS: return m == 12 && day >= 8 || m == 1 && day <= 6;
            case NEW_YEAR: return m == 12 && day == 31 || m == 1 && day == 1;
            case VALENTINE: return m == 2 && day >= 10 && day <= 14;
            case CARNIVAL: {
                LocalDate e = easter(d.getYear());
                return !d.isBefore(e.minusDays(52)) && !d.isAfter(e.minusDays(47));
            }
            case EASTER: {
                LocalDate e = easter(d.getYear());
                return !d.isBefore(e.minusDays(3)) && !d.isAfter(e.plusDays(1));
            }
            case HALLOWEEN: return m == 10 && day >= 25;
            case COUNTRY: {
                Country k = country(countryCode);
                if (k == null) return false;
                for (int[] x : k.days) if (x[0] == m && x[1] == day) return true;
                return false;
            }
            default: return false;
        }
    }

    /** Interruttori dei temi: true = acceso. */
    public interface Enabled {
        boolean on(int theme);
    }

    /** Tema da mostrare nel giorno d (NONE = nessuno). mode = «automatico» o «spento». */
    public static int pick(String mode, LocalDate d, String countryCode, Enabled en) {
        if (OFF.equals(mode) || d == null || d.getYear() < MIN_YEAR) return NONE;
        for (int t : PRIORITY) if ((en == null || en.on(t)) && inPeriod(t, d, countryCode)) return t;
        return NONE;
    }

    /** Perché nel giorno d c'è quel tema (per il log tema.feste): periodo, priorità, temi spenti. */
    public static String why(String mode, LocalDate d, String countryCode, Enabled en) {
        if (OFF.equals(mode)) return "temi delle feste spenti";
        if (d == null || d.getYear() < MIN_YEAR) return "orologio dell'auto non ancora a posto";
        StringBuilder sb = new StringBuilder();
        int chosen = NONE;
        for (int t : PRIORITY) {
            if (!inPeriod(t, d, countryCode)) continue;
            if (en != null && !en.on(t)) {
                sb.append(sb.length() == 0 ? "" : " · ").append(KEY[t]).append(" spento dall'utente");
                continue;
            }
            if (chosen == NONE) {
                chosen = t;
                sb.append(sb.length() == 0 ? "" : " · ").append(KEY[t]).append(" nel suo periodo");
            } else sb.append(" · ").append(KEY[t]).append(" anche nel periodo, vince ").append(KEY[chosen]);
        }
        return sb.length() == 0 ? "nessuna festa oggi" : sb.toString();
    }

    /** Anno da scrivere a Capodanno: il 31/12 l'anno dopo, l'1/1 l'anno in corso. */
    public static int newYearNumber(LocalDate d) {
        return d.getMonthValue() == 12 ? d.getYear() + 1 : d.getYear();
    }

    /** Inizio e fine del periodo del tema che contiene d o che viene dopo d ({inizio, fine}); null se non ce n'è uno. */
    public static LocalDate[] periodFrom(int theme, LocalDate d, String countryCode) {
        // si cerca il primo giorno del periodo a partire da d (fino a 400 giorni), tornando indietro se d è già dentro
        LocalDate x = d;
        if (inPeriod(theme, x, countryCode)) {
            while (inPeriod(theme, x.minusDays(1), countryCode) && !x.minusDays(1).isBefore(d.minusDays(60))) x = x.minusDays(1);
        } else {
            int n = 0;
            while (!inPeriod(theme, x, countryCode)) {
                if (++n > 400) return null;
                x = x.plusDays(1);
            }
        }
        LocalDate end = x;
        int k = 0;
        while (inPeriod(theme, end.plusDays(1), countryCode) && ++k < 400) end = end.plusDays(1);
        return new LocalDate[]{x, end};
    }

    /** Prossimo tema (dopo oggi) che verrà mostrato e da quando: {tema, giorno} oppure null. */
    public static Object[] next(String mode, LocalDate today, String countryCode, Enabled en) {
        if (OFF.equals(mode) || today == null || today.getYear() < MIN_YEAR) return null;
        int now = pick(mode, today, countryCode, en);
        LocalDate x = today.plusDays(1);
        for (int i = 0; i < 400; i++, x = x.plusDays(1)) {
            int t = pick(mode, x, countryCode, en);
            if (t != NONE && t != now) return new Object[]{t, x};
            if (t == NONE) now = NONE;   // dopo un giorno senza tema anche lo stesso tema conta come «prossimo»
        }
        return null;
    }

    /** Aggiornamento dalla scelta della 1.4.1: «spento» → spento; «acceso» e «automatico» → automatico. */
    public static String migrate(String old) {
        return OFF.equals(old) ? OFF : AUTO;
    }
}
