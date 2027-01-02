// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import org.json.JSONObject;

/**
 * 2.0.5 (studio dati 4G, punto 1f-h): dalla risposta del servizio dell'auto si tengono solo «code» e i tre numeri, e del
 * messaggio se è vuoto e quanto è lungo. Il testo ricevuto non si salva, non si scrive e non entra nei messaggi di errore.
 */
final class TrafficReply {
    private static final int MAX_TEXT = 20_000;
    private static final long MAX_VALUE = 1_000_000_000_000L;   // 12 cifre: oltre non è un consumo

    /** −1 = non valido. */
    long total = -1, used = -1, left = -1;
    int code = Integer.MIN_VALUE, reminder = -1;
    /** null = risposta con almeno un numero valido; altrimenti il motivo, scritto da noi. */
    String problem;

    static TrafficReply parse(String text) {
        TrafficReply r = new TrafficReply();
        if (text == null || text.trim().isEmpty()) return r.bad("risposta vuota");
        if (text.length() > MAX_TEXT) return r.bad("formato diverso (testo troppo lungo)");
        try {
            JSONObject o = new JSONObject(text);
            long c = number(o.opt("code"));
            if (c >= 0) r.code = (int) Math.min(c, Integer.MAX_VALUE);
            JSONObject d = o.optJSONObject("data");
            if (d == null) return r.bad("formato diverso (dati assenti)");
            r.total = number(d.opt("totalTraffic"));
            r.used = number(d.opt("usedTraffic"));
            r.left = number(d.opt("remainingTraffic"));
            Object m = d.opt("reminderMsg");
            r.reminder = m instanceof String ? ((String) m).length() : 0;
            if (r.total < 0 && r.used < 0 && r.left < 0) return r.bad("numeri non validi");
        } catch (Throwable e) {   // anche StackOverflowError di un JSON fatto apposta
            return r.bad("formato diverso");
        }
        return r;
    }

    private TrafficReply bad(String why) {
        problem = why;
        return this;
    }

    /** Numero intero non negativo, anche scritto come testo; −1 per tutto il resto. */
    private static long number(Object v) {
        if (v instanceof Integer || v instanceof Long) {
            long n = ((Number) v).longValue();
            return n >= 0 && n <= MAX_VALUE ? n : -1;
        }
        if (v instanceof Double) {
            double n = (Double) v;
            return n >= 0 && n <= MAX_VALUE && n == Math.rint(n) ? (long) n : -1;
        }
        if (v instanceof String && ((String) v).matches("[0-9]{1,12}")) return Long.parseLong((String) v);
        return -1;
    }

    static String show(long v) {
        return v < 0 ? "non valido" : String.valueOf(v);
    }

    /** Categoria nostra di un rifiuto (onFailed): i codici sono quelli di ErrorCodeUtils del servizio (SWI68 R69). */
    static String failed(int code) {
        switch (code) {
            case 10001: return "rifiutata dal server";
            case 10002: return "rifiutata dal server";
            case 10004:
            case 10005: return "rete assente";
            case 1008:
            case 10003:
            case 10007: return "non riuscita nel servizio o nel server";
            default: return "altro";
        }
    }

    /**
     * onError porta solo un messaggio, sempre in inglese nel firmware: si guarda qui per scegliere la categoria e si butta.
     */
    static String error(String message) {
        String m = message == null ? "" : message.toLowerCase(java.util.Locale.US);
        if (m.contains("network") || m.contains("timeout") || m.contains("internet")) return "rete assente";
        if (m.contains("not activated") || m.contains("lack of")) return "non attivata";
        if (m.contains("parameter") || m.contains("car info") || m.contains("security")) return "rifiutata dal server";
        if (m.contains("service is not available")) return "non riuscita nel servizio o nel server";
        return "altro";
    }
}
