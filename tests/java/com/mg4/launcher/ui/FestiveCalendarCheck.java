// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import java.time.LocalDate;

import static com.mg4.launcher.ui.FestiveCalendar.*;

/** 1.4.2 (punto 4): prove dei periodi dei temi delle feste, 2026–2032. */
public class FestiveCalendarCheck {
    static int fails;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK " : "FALLITA ") + name + (ok ? "" : ": " + why));
        if (!ok) fails++;
    }

    static LocalDate d(int y, int m, int dd) {
        return LocalDate.of(y, m, dd);
    }

    static final Enabled ALL_ON = t -> true;

    static int at(int y, int m, int dd, String cc) {
        return pick(AUTO, d(y, m, dd), cc, ALL_ON);
    }

    public static void main(String[] a) {
        // Pasqua (Meeus/Butcher): le date del prompt e le altre degli anni 2026–2032
        int[][] easter = {{2026, 4, 5}, {2027, 3, 28}, {2028, 4, 16}, {2029, 4, 1}, {2030, 4, 21}, {2031, 4, 13}, {2032, 3, 28}};
        for (int[] e : easter) check("Pasqua " + e[0], easter(e[0]).equals(d(e[0], e[1], e[2])), "calcolata " + easter(e[0]));
        // Carnevale del prompt: 2027 4–9/2, 2028 24–29/2, 2029 8–13/2, 2030 28/2–5/3
        int[][] carn = {{2027, 2, 4, 2, 9}, {2028, 2, 24, 2, 29}, {2029, 2, 8, 2, 13}, {2030, 2, 28, 3, 5}, {2026, 2, 12, 2, 17}, {2031, 2, 20, 2, 25}, {2032, 2, 5, 2, 10}};
        for (int[] c : carn) {
            LocalDate[] p = periodFrom(CARNIVAL, d(c[0], 1, 1), "IT");
            check("Carnevale " + c[0], p != null && p[0].equals(d(c[0], c[1], c[2])) && p[1].equals(d(c[0], c[3], c[4])),
                    p == null ? "nessuno" : p[0] + "…" + p[1]);
        }
        // Pasqua: giovedì santo … Pasquetta
        for (int[] e : easter) {
            LocalDate[] p = periodFrom(EASTER, d(e[0], 1, 1), "IT");
            LocalDate es = d(e[0], e[1], e[2]);
            check("periodo di Pasqua " + e[0], p != null && p[0].equals(es.minusDays(3)) && p[1].equals(es.plusDays(1)), p == null ? "" : p[0] + "…" + p[1]);
        }
        // periodi fissi per tutti gli anni 2026–2032
        boolean fixedOk = true;
        String bad = "";
        for (int y = 2026; y <= 2032; y++) {
            boolean ok = inPeriod(CHRISTMAS, d(y, 12, 8), "") && !inPeriod(CHRISTMAS, d(y, 12, 7), "") && inPeriod(CHRISTMAS, d(y, 1, 6), "")
                    && !inPeriod(CHRISTMAS, d(y, 1, 7), "")
                    && inPeriod(NEW_YEAR, d(y, 12, 31), "") && inPeriod(NEW_YEAR, d(y, 1, 1), "") && !inPeriod(NEW_YEAR, d(y, 1, 2), "")
                    && !inPeriod(NEW_YEAR, d(y, 12, 30), "")
                    && inPeriod(VALENTINE, d(y, 2, 10), "") && inPeriod(VALENTINE, d(y, 2, 14), "") && !inPeriod(VALENTINE, d(y, 2, 9), "")
                    && !inPeriod(VALENTINE, d(y, 2, 15), "")
                    && inPeriod(HALLOWEEN, d(y, 10, 25), "") && inPeriod(HALLOWEEN, d(y, 10, 31), "") && !inPeriod(HALLOWEEN, d(y, 10, 24), "")
                    && !inPeriod(HALLOWEEN, d(y, 11, 1), "");
            if (!ok) {
                fixedOk = false;
                bad += y + " ";
            }
        }
        check("periodi fissi 2026–2032 (Natale, Capodanno, San Valentino, Halloween)", fixedOk, bad);
        // priorità
        check("2029: Carnevale fino al 13/2", at(2029, 2, 13, "IT") == CARNIVAL, "" + at(2029, 2, 13, "IT"));
        check("2029: San Valentino il 14/2", at(2029, 2, 14, "IT") == VALENTINE, "" + at(2029, 2, 14, "IT"));
        check("TR 29/10: festa del paese, non Halloween", at(2026, 10, 29, "TR") == COUNTRY && at(2026, 10, 29, "IT") == HALLOWEEN, "");
        check("Capodanno vince su Natale (31/12 e 1/1)", at(2026, 12, 31, "IT") == NEW_YEAR && at(2027, 1, 1, "IT") == NEW_YEAR
                && at(2026, 12, 30, "IT") == CHRISTMAS && at(2027, 1, 2, "IT") == CHRISTMAS, "");
        check("Capodanno spento: Natale anche il 31/12", pick(AUTO, d(2026, 12, 31), "IT", t -> t != NEW_YEAR) == CHRISTMAS, "");
        check("Carnevale spento: il 12/2/2029 San Valentino, il 9/2/2029 niente",
                pick(AUTO, d(2029, 2, 12), "IT", t -> t != CARNIVAL) == VALENTINE && pick(AUTO, d(2029, 2, 9), "IT", t -> t != CARNIVAL) == NONE, "");
        check("tutti spenti dall'interruttore: nessun tema", pick(AUTO, d(2026, 12, 25), "IT", t -> false) == NONE, "");
        check("temi delle feste spenti: nessun tema", pick(OFF, d(2026, 12, 25), "IT", ALL_ON) == NONE, "");
        check("orologio non a posto (2019): nessun tema", at(2019, 12, 25, "IT") == NONE && at(2025, 10, 31, "IT") == NONE, "");
        check("paese vuoto: nessuna festa del paese", at(2026, 6, 2, "") == NONE && at(2026, 6, 2, null) == NONE && country("") == null, "");
        check("GB: nessuna festa del paese", country("GB") == null && at(2026, 6, 2, "GB") == NONE, "");
        check("giorno normale: nessun tema", at(2026, 8, 20, "IT") == NONE, "");
        // anno di Capodanno
        check("anno di Capodanno 31/12/2027 → 2028", newYearNumber(d(2027, 12, 31)) == 2028, "" + newYearNumber(d(2027, 12, 31)));
        check("anno di Capodanno 1/1/2028 → 2028", newYearNumber(d(2028, 1, 1)) == 2028, "" + newYearNumber(d(2028, 1, 1)));
        // aggiornamento delle scelte vecchie
        check("aggiornamento: spento → spento, acceso/automatico/nessuna → automatico", OFF.equals(migrate("spento"))
                && AUTO.equals(migrate("acceso")) && AUTO.equals(migrate("automatico")) && AUTO.equals(migrate(null)), "");
        // ogni paese della tabella: data giusta e bandiera
        String[][] table = {{"IT", "6-2"}, {"DE", "10-3"}, {"FR", "7-14"}, {"ES", "10-12"}, {"PL", "5-3,11-11"}, {"TR", "10-29"},
                {"PT", "4-25,6-10"}, {"BR", "9-7"}, {"NL", "4-27"}, {"BE", "7-21"}, {"AT", "10-26"}, {"CH", "8-1"}, {"IE", "3-17"},
                {"NO", "5-17"}, {"SE", "6-6"}, {"DK", "6-5"}};
        int[][] flags = {{0xFF009246, 0xFFFFFFFF, 0xFFCE2B37}, {0xFF000000, 0xFFDD0000, 0xFFFFCE00}, {0xFF0055A4, 0xFFFFFFFF, 0xFFEF4135}};
        for (String[] row : table) {
            Country k = country(row[0].toLowerCase());
            boolean ok = k != null;
            for (String md : row[1].split(",")) {
                String[] p = md.split("-");
                int m = Integer.parseInt(p[0]), dd = Integer.parseInt(p[1]);
                ok &= inPeriod(COUNTRY, d(2027, m, dd), row[0]) && pick(AUTO, d(2027, m, dd), row[0], ALL_ON) == COUNTRY
                        && !inPeriod(COUNTRY, d(2027, m, dd).plusDays(1), row[0]);
            }
            ok &= k != null && k.colors.length >= 2 && flagConfetti(k).length >= 1;
            check("paese " + row[0] + ": data e bandiera", ok, row[1]);
        }
        check("bandiere IT, DE, FR: colori nell'ordine", java.util.Arrays.equals(country("IT").colors, flags[0])
                && java.util.Arrays.equals(country("DE").colors, flags[1]) && java.util.Arrays.equals(country("FR").colors, flags[2]), "");
        check("coriandoli della bandiera senza il nero", flagConfetti(country("DE")).length == 2 && flagConfetti(country("BE")).length == 2, "");
        // prossimo tema
        Object[] nx = next(AUTO, d(2026, 8, 20), "IT", ALL_ON);
        check("prossimo dopo il 20/8/2026: Halloween dal 25/10", nx != null && (Integer) nx[0] == HALLOWEEN && nx[1].equals(d(2026, 10, 25)),
                nx == null ? "nessuno" : nx[0] + " " + nx[1]);
        Object[] nx2 = next(AUTO, d(2026, 12, 20), "IT", ALL_ON);
        check("prossimo dal 20/12/2026: Capodanno il 31/12", nx2 != null && (Integer) nx2[0] == NEW_YEAR && nx2[1].equals(d(2026, 12, 31)), "");
        LocalDate[] nat = periodFrom(CHRISTMAS, d(2026, 12, 1), "IT");
        check("periodo di Natale 2026: 8/12 – 6/1", nat != null && nat[0].equals(d(2026, 12, 8)) && nat[1].equals(d(2027, 1, 6)), "");
        // ---- casi aggiunti ----
        // Carnevale che si sovrappone a San Valentino anche nel 2026 e nel 2032
        check("2026: Carnevale vince su San Valentino il 14/2, l'11/2 San Valentino, il 18/2 niente", at(2026, 2, 14, "IT") == CARNIVAL
                && at(2026, 2, 11, "IT") == VALENTINE && at(2026, 2, 18, "IT") == NONE, "" + at(2026, 2, 14, "IT"));
        check("2032: Carnevale il 10/2, San Valentino dall'11/2", at(2032, 2, 10, "IT") == CARNIVAL && at(2032, 2, 11, "IT") == VALENTINE, "");
        // Paese spento: torna il tema successivo
        check("TR 29/10 con il tema del paese spento: Halloween", pick(AUTO, d(2026, 10, 29), "TR", t -> t != COUNTRY) == HALLOWEEN, "");
        check("AT 26/10: festa del paese vince su Halloween", at(2027, 10, 26, "AT") == COUNTRY, "");
        // anno minimo: bordo esatto
        check("bordo 2026: 31/12/2025 niente, 1/1/2026 Capodanno", at(2025, 12, 31, "IT") == NONE && at(2026, 1, 1, "IT") == NEW_YEAR, "");
        check("prossimo con orologio 2025: nessuno", next(AUTO, d(2025, 12, 31), "IT", ALL_ON) == null, "");
        check("data null: nessun tema, nessun prossimo", pick(AUTO, null, "IT", ALL_ON) == NONE && next(AUTO, null, "IT", ALL_ON) == null
                && why(AUTO, null, "IT", ALL_ON).contains("orologio"), "");
        // passaggio d'anno: 1/1 Capodanno e 2/1 Natale per ogni anno 2027–2033
        boolean ny = true;
        for (int y = 2027; y <= 2033; y++)
            ny &= at(y, 1, 1, "IT") == NEW_YEAR && at(y, 1, 2, "IT") == CHRISTMAS && at(y, 1, 7, "IT") == NONE && at(y - 1, 12, 31, "IT") == NEW_YEAR;
        check("passaggio d'anno 2026→2033: 31/12 e 1/1 Capodanno, 2–6/1 Natale, 7/1 niente", ny, "");
        check("anno di Capodanno 31/12/2031 → 2032, 1/1/2032 → 2032", newYearNumber(d(2031, 12, 31)) == 2032 && newYearNumber(d(2032, 1, 1)) == 2032, "");
        // periodFrom a cavallo dell'anno e da dentro il periodo
        LocalDate[] natIn = periodFrom(CHRISTMAS, d(2027, 1, 3), "IT");
        check("periodo di Natale dal 3/1/2027 (dentro): 8/12/2026 – 6/1/2027", natIn != null && natIn[0].equals(d(2026, 12, 8))
                && natIn[1].equals(d(2027, 1, 6)), natIn == null ? "nessuno" : natIn[0] + "…" + natIn[1]);
        LocalDate[] nyIn = periodFrom(NEW_YEAR, d(2027, 1, 1), "IT");
        check("periodo di Capodanno dall'1/1/2027: 31/12/2026 – 1/1/2027", nyIn != null && nyIn[0].equals(d(2026, 12, 31))
                && nyIn[1].equals(d(2027, 1, 1)), nyIn == null ? "nessuno" : nyIn[0] + "…" + nyIn[1]);
        LocalDate[] nyNext = periodFrom(NEW_YEAR, d(2027, 1, 2), "IT");
        check("periodo di Capodanno dal 2/1/2027: 31/12/2027 – 1/1/2028", nyNext != null && nyNext[0].equals(d(2027, 12, 31))
                && nyNext[1].equals(d(2028, 1, 1)), nyNext == null ? "nessuno" : nyNext[0] + "…" + nyNext[1]);
        LocalDate[] nat32 = periodFrom(CHRISTMAS, d(2032, 12, 1), "IT");
        check("periodo di Natale 2032: 8/12/2032 – 6/1/2033", nat32 != null && nat32[0].equals(d(2032, 12, 8)) && nat32[1].equals(d(2033, 1, 6)), "");
        LocalDate[] hal = periodFrom(HALLOWEEN, d(2026, 11, 1), "IT");
        check("periodo di Halloween dall'1/11/2026: l'anno dopo", hal != null && hal[0].equals(d(2027, 10, 25)) && hal[1].equals(d(2027, 10, 31)), "");
        LocalDate[] eIn = periodFrom(EASTER, d(2027, 3, 27), "IT");
        check("periodo di Pasqua 2027 da dentro (27/3): 25/3 – 29/3", eIn != null && eIn[0].equals(d(2027, 3, 25)) && eIn[1].equals(d(2027, 3, 29)), "");
        check("periodo del paese vuoto o senza festa: nessuno", periodFrom(COUNTRY, d(2027, 1, 1), "") == null
                && periodFrom(COUNTRY, d(2027, 1, 1), "GB") == null && periodFrom(COUNTRY, d(2027, 1, 1), null) == null, "");
        LocalDate[] pl = periodFrom(COUNTRY, d(2027, 5, 4), "PL");
        check("PL due giorni: dal 4/5 il prossimo è l'11/11, un giorno solo", pl != null && pl[0].equals(d(2027, 11, 11)) && pl[1].equals(d(2027, 11, 11)), "");
        // prossimo tema a cavallo dell'anno e con interruttori
        Object[] n31 = next(AUTO, d(2026, 12, 31), "IT", ALL_ON);
        check("prossimo dal 31/12/2026: Natale il 2/1/2027", n31 != null && (Integer) n31[0] == CHRISTMAS && n31[1].equals(d(2027, 1, 2)),
                n31 == null ? "nessuno" : n31[0] + " " + n31[1]);
        Object[] n6 = next(AUTO, d(2027, 1, 6), "IT", ALL_ON);
        check("prossimo dal 6/1/2027: Carnevale il 4/2", n6 != null && (Integer) n6[0] == CARNIVAL && n6[1].equals(d(2027, 2, 4)),
                n6 == null ? "nessuno" : n6[0] + " " + n6[1]);
        Object[] nNoNy = next(AUTO, d(2026, 12, 20), "IT", t -> t != NEW_YEAR);
        check("prossimo dal 20/12/2026 con Capodanno spento: Carnevale 2027", nNoNy != null && (Integer) nNoNy[0] == CARNIVAL
                && nNoNy[1].equals(d(2027, 2, 4)), nNoNy == null ? "nessuno" : nNoNy[0] + " " + nNoNy[1]);
        Object[] nHal = next(AUTO, d(2026, 10, 31), "IT", t -> t == HALLOWEEN);
        check("solo Halloween acceso, dal 31/10/2026: Halloween 2027", nHal != null && (Integer) nHal[0] == HALLOWEEN && nHal[1].equals(d(2027, 10, 25)),
                nHal == null ? "nessuno" : nHal[0] + " " + nHal[1]);
        check("prossimo con tutti spenti o modo spento: nessuno", next(AUTO, d(2026, 8, 20), "IT", t -> false) == null
                && next(OFF, d(2026, 8, 20), "IT", ALL_ON) == null, "");
        // modo e interruttori mancanti
        check("modo null o sconosciuto = automatico; interruttori null = tutti accesi", pick(null, d(2026, 12, 25), "IT", ALL_ON) == CHRISTMAS
                && pick("boh", d(2026, 12, 25), "IT", ALL_ON) == CHRISTMAS && pick(AUTO, d(2026, 12, 25), "IT", null) == CHRISTMAS, "");
        check("aggiornamento: vuoto → automatico", AUTO.equals(migrate("")), "");
        // codice del paese con spazi e minuscole
        check("paese \" it \": riconosciuto", country(" it ") != null && at(2026, 6, 2, " it ") == COUNTRY, "");
        // motivo per il log
        String w = why(AUTO, d(2026, 2, 14), "IT", ALL_ON);
        String wOff = why(AUTO, d(2026, 2, 14), "IT", t -> t != CARNIVAL);
        check("motivo: Carnevale vince su San Valentino; spento dall'utente", w.contains("carnevale nel suo periodo") && w.contains("vince carnevale")
                && wOff.contains("carnevale spento dall'utente") && wOff.contains("sanValentino nel suo periodo"), w + " | " + wOff);
        check("motivo: spenti, giorno normale", why(OFF, d(2026, 12, 25), "IT", ALL_ON).equals("temi delle feste spenti")
                && why(AUTO, d(2026, 8, 20), "IT", ALL_ON).equals("nessuna festa oggi"), "");
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
