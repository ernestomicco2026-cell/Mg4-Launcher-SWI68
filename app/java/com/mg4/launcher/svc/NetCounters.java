// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import java.util.Map;
import java.util.TreeMap;

/**
 * 2.0.5 (studio dati 4G, punto 4): byte passati per ogni interfaccia di rete dello schermo, per giorno (ultimi 40) e in
 * totale. I contatori del sistema ripartono da zero a ogni avvio: se il valore è più basso di quello di prima, o l'avvio è
 * un altro, quello letto è tutto traffico nuovo e non si sottrae niente. iSmart e le chiamate di emergenza passano dalla
 * T-Box e da qui non si vedono; sull'interfaccia verso la T-Box può passare anche traffico tra centraline, che non consuma
 * la SIM. Solo nomi di interfaccia e byte, mai indirizzi. Senza Android: provata da tests/test_205b.py.
 */
public final class NetCounters {
    static final int KEEP_DAYS = 40, MAX_IFACES = 12;

    private String boot = "";
    private final TreeMap<String, Long> raw = new TreeMap<>(), total = new TreeMap<>();
    private final TreeMap<Integer, TreeMap<String, Long>> days = new TreeMap<>();

    /** Nome accettabile e utile: niente «lo», niente caratteri strani. */
    public static boolean usable(String iface) {
        return iface != null && !"lo".equals(iface) && iface.matches("[A-Za-z0-9_.\\-]{1,16}");
    }

    /** Nuova lettura: byte dall'avvio per interfaccia. true se è cambiato qualcosa. */
    public synchronized boolean update(int day, String bootId, Map<String, Long> now) {
        if (!DataDay.valid(day)) return false;   // orologio non regolato: si conta alla prossima, i contatori vanno avanti
        boolean first = boot.isEmpty(), same = boot.equals(bootId), changed = !same;
        if (!same) raw.clear();
        boot = bootId;
        for (Map.Entry<String, Long> e : now.entrySet()) {
            String k = e.getKey();
            long v = e.getValue() == null ? -1 : e.getValue();
            if (!usable(k) || v < 0 || !total.containsKey(k) && total.size() >= MAX_IFACES) continue;
            Long old = raw.put(k, v);
            // prima lettura in assoluto: quello che c'è già può essere di giorni fa, si parte da qui
            long d = first ? 0 : old == null || v < old ? v : v - old;
            total.merge(k, d, Long::sum);
            if (d <= 0) continue;
            changed = true;
            days.computeIfAbsent(day, x -> new TreeMap<>()).merge(k, d, Long::sum);
        }
        while (days.size() > KEEP_DAYS) days.pollFirstEntry();
        return changed;
    }

    public synchronized long total(String iface) {
        Long v = total.get(iface);
        return v == null ? 0 : v;
    }

    public synchronized long day(int day, String iface) {
        TreeMap<String, Long> m = days.get(day);
        Long v = m == null ? null : m.get(iface);
        return v == null ? 0 : v;
    }

    public synchronized int dayCount() {
        return days.size();
    }

    // ---- testo da salvare: una riga per cosa, «b avvio», «r nome byte», «t nome byte», «d giorno nome byte» -------------

    public synchronized String save() {
        StringBuilder sb = new StringBuilder("b ").append(boot).append('\n');
        for (Map.Entry<String, Long> e : raw.entrySet()) sb.append("r ").append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        for (Map.Entry<String, Long> e : total.entrySet()) sb.append("t ").append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        for (Map.Entry<Integer, TreeMap<String, Long>> d : days.entrySet())
            for (Map.Entry<String, Long> e : d.getValue().entrySet())
                sb.append("d ").append(d.getKey()).append(' ').append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        return sb.toString();
    }

    /** Legge il testo salvato; le righe rovinate si saltano. */
    public static NetCounters load(String text) {
        NetCounters n = new NetCounters();
        if (text == null) return n;
        for (String l : text.split("\n")) {
            String[] p = l.split(" ");
            try {
                if (p[0].equals("b") && p.length == 2) n.boot = p[1];
                else if (p[0].equals("r") && p.length == 3 && usable(p[1])) n.raw.put(p[1], Long.parseLong(p[2]));
                else if (p[0].equals("t") && p.length == 3 && usable(p[1])) n.total.put(p[1], Long.parseLong(p[2]));
                else if (p[0].equals("d") && p.length == 4 && DataDay.valid(Integer.parseInt(p[1])) && usable(p[2]))
                    n.days.computeIfAbsent(Integer.parseInt(p[1]), x -> new TreeMap<>()).put(p[2], Long.parseLong(p[3]));
            } catch (RuntimeException ignored) {
                // riga rovinata: si salta
            }
        }
        return n;
    }

    public static String mb(long bytes) {
        return String.format(java.util.Locale.US, "%.1f", bytes / 1_000_000f);
    }
}
