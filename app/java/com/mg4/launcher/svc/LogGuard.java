// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 2.0.5 (studio dati 4G, punto 5): PROTEZIONE DEI LOG. Una funzione sola, per tutto quello che esce dal launcher (log
 * inviati, rapporti, log salvati su chiavetta), registro degli arresti delle altre app compreso: al posto del valore di un
 * codice personale o di una chiave scrive «&lt;nascosto&gt;».
 * <ul>
 *   <li>campi: avnid, avn_id, token, uid, sign, aesKey, imsi, iccid, imei, vin, anche in fondo a un nome più lungo
 *       (access_token, mAvnid), solo se seguiti da «=» o «:». «assign: 3», «Vincolo: sì» non sono campi e restano;</li>
 *   <li>numeri di 15 cifre o più (IMSI, ICCID, IMEI…), tranne i decimali di un numero con la virgola (12.300000190734863).</li>
 *   <li>restano, perché nei log veri servono o non dicono niente di nessuno: gli indirizzi degli arresti nativi
 *       («pc 0000000000012345»: un IMSI, un ICCID o un IMEI non comincia con sei zeri), i gettoni delle finestre di Android
 *       («token=Token{…}») e il numero più grande possibile (9223372036854775807) delle righe Vsync.</li>
 * </ul>
 * Passarci due volte non cambia niente. Senza Android: provata da tests/test_205b.py.
 */
public final class LogGuard {
    public static final String HIDDEN = "<nascosto>";

    /** Nome del campo: da solo, dopo «_», «.» o «-», oppure come ultima parola di un nome a gobbe (accessToken). */
    private static final Pattern FIELD = Pattern.compile(
            "(?<![A-Za-z0-9À-ÿ])"
            + "((?:[A-Za-z0-9]{1,40}[_.\\-]){0,4}(?:(?i:avn_?id|token|uid|sign|aes_?key|imsi|iccid|imei|vin)"
            + "|[A-Za-z0-9]{0,40}[a-z0-9](?:Avn_?[Ii]d|AVN_?ID|Token|Uid|UID|Sign|Aes_?[Kk]ey|AES_?KEY|Imsi|IMSI|Iccid|ICCID|Imei|IMEI|Vin|VIN)))"
            + "(\\\\?[\"']?\\s{0,4}[=:]\\s{0,4})(?!Token\\{)"
            // valore: tra virgolette (anche \"…\" dentro un testo JSON), oppure fino a spazio o separatore
            + "(\\\\\"(?:(?!\\\\\").){0,4000}\\\\\"|\"[^\"\\n]{0,4000}\"|'[^'\\n]{0,4000}'|(?:Bearer\\s+)?[^\\s,;&|}\\])\"']+)");

    private static final Pattern LONG_NUMBER = Pattern.compile("(?<![0-9])(?<![0-9][.,])(?!000000)(?!9223372036854775807(?![0-9]))[0-9]{15,}");

    private static final AtomicLong COUNT = new AtomicLong();

    private LogGuard() {}

    public static String hide(String text) {
        if (text == null || text.isEmpty()) return text;
        Matcher m = FIELD.matcher(text);
        StringBuffer sb = null;
        while (m.find()) {
            String v = m.group(3);
            if (v.startsWith(HIDDEN) || v.equals("\"" + HIDDEN + "\"") || v.equals("\\\"" + HIDDEN + "\\\"")) continue;
            if (sb == null) sb = new StringBuffer(text.length());
            COUNT.incrementAndGet();
            String q = v.startsWith("\\\"") ? "\\\"" : v.startsWith("\"") ? "\"" : v.startsWith("'") ? "'" : "";
            m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + m.group(2) + q + HIDDEN + q));
        }
        if (sb != null) {
            m.appendTail(sb);
            text = sb.toString();
        }
        m = LONG_NUMBER.matcher(text);
        if (!m.find()) return text;
        sb = new StringBuffer(text.length());
        do {
            COUNT.incrementAndGet();
            m.appendReplacement(sb, HIDDEN);
        } while (m.find());
        m.appendTail(sb);
        return sb.toString();
    }

    /** Valori nascosti da quando il launcher è partito. */
    public static long count() {
        return COUNT.get();
    }
}
