// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

/**
 * 1.3.4 (issue #57, decisione di Ernesto): opzione «Nascondi sempre il dock di sistema», SPENTA di serie.
 * <p>
 * Accesa: Settings.Global "policy_control" = "immersive.navigation=*", così Android tiene nascosta la barra di
 * navigazione (il dock SAIC a sinistra) su tutte le app; Indietro e Home restano con i gesti del launcher. Il launcher
 * ha la firma platform (WRITE_SECURE_SETTINGS). È l'unico punto del launcher che tocca policy_control.
 * <p>
 * Mai lasciare il sistema cambiato: al momento dell'accensione si salva il valore che c'era (anche "assente") e lo si
 * rimette quando l'opzione si spegne, prima della disinstallazione (pulsante Disinstalla), prima di un aggiornamento
 * installato dal launcher e a ogni avvio se l'opzione risulta spenta. Ogni errore: riga dock.sistema e nient'altro
 * (il launcher fa quello che faceva prima).
 * <p>
 * 1.4.1 (punto 4, SWI133 #3): il dock va tolto nelle altre app ma deve restare nel launcher originale SAIC
 * (com.saicmotor.hmi.launcher, letto dal firmware R69). Il launcher scrive solo le SUE parti nella voce
 * «immersive.navigation» («*» e l'eccezione «-com.saicmotor.hmi.launcher») e conserva tutto il resto scritto da altre app
 * (MG4 Control, MG4 Camera Mod…); spegnendo l'opzione toglie solo le parti che aveva aggiunto lui. Dopo ogni scrittura
 * il valore si rilegge e va nel log dock.sistema.
 * <p>
 * 2.0.1 (punto 3b, MG4-Energy #3): il dock resta in TUTTE le app SAIC originali (pacchetti com.saicmotor.* installati),
 * non solo nel launcher originale: si aggiunge un'eccezione «-pacchetto» per ognuna. Le eccezioni aggiunte dal launcher
 * si ricordano e, spegnendo l'opzione, si tolgono solo quelle; quelle scritte da altre app restano.
 */
public final class DockHide {
    public static final String KEY = "policy_control";
    /** Valore scritto dalla 1.3.4 alla 1.4.0 (tutto il valore, senza eccezioni). */
    public static final String VALUE = "immersive.navigation=*";
    static final String NAV = "immersive.navigation";
    /** 1.4.1: eccezione per il launcher originale SAIC. */
    public static final String OUR_EXC = "-" + BootWatcher.MG_HOME;
    private static final String FILE = "mg4_dock";
    private static final String APPLIED = "applicato", PREV = "prima", PREV_NULL = "prima_assente";
    /** 1.4.1: parti aggiunte dal launcher («*» e l'eccezione); assenti = scritto da una versione vecchia (tutto il valore). */
    private static final String ADDED_STAR = "aggiunto_tutte", ADDED_EXC = "aggiunta_eccezione";
    /** 2.0.1: eccezioni per le app SAIC aggiunte dal launcher, separate da virgola. */
    private static final String ADDED_SAIC = "aggiunte_saic";
    static final String SAIC_PREFIX = "com.saicmotor.";

    private DockHide() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static String read(Context c) {
        return Settings.Global.getString(c.getContentResolver(), KEY);
    }

    static boolean write(Context c, String v) {
        return Settings.Global.putString(c.getContentResolver(), KEY, v);
    }

    /** Il launcher ha messo le sue parti e non le ha ancora tolte? */
    public static boolean applied(Context c) {
        return sp(c).getBoolean(APPLIED, false);
    }

    /** Mette il sistema d'accordo con l'opzione (all'avvio, dopo il cambio nelle impostazioni o di profilo). */
    public static synchronized void sync(Context c, String why) {
        boolean on = new com.mg4.launcher.ui.Prefs(c).hideDock();
        if (on) apply(c, why);
        else restore(c, why);
    }

    // ---- 1.4.1 (punto 4): parti del valore -------------------------------------------------------------------------

    /** Elementi della voce immersive.navigation (vuota se non c'è). */
    static java.util.List<String> navItems(String v) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (v == null) return out;
        for (String part : v.split(":")) {
            String p = part.trim();
            if (!p.startsWith(NAV + "=")) continue;
            for (String it : p.substring(NAV.length() + 1).split(",")) if (!it.trim().isEmpty()) out.add(it.trim());
        }
        return out;
    }

    /** Il valore ha le parti del launcher: dock nascosto su tutte le app tranne il launcher originale. */
    public static boolean ourPartsIn(String v) {
        java.util.List<String> n = navItems(v);
        return n.contains("*") && n.contains(OUR_EXC);
    }

    /** Rifà il valore con la voce immersive.navigation nuova (null = togliere la voce), le altre voci come sono. */
    static String withNav(String v, java.util.List<String> nav) {
        StringBuilder b = new StringBuilder();
        boolean placed = false;
        if (v != null) for (String part : v.split(":")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            if (p.startsWith(NAV + "=")) {
                if (placed || nav == null || nav.isEmpty()) continue;
                p = NAV + "=" + android.text.TextUtils.join(",", nav);
                placed = true;
            }
            b.append(b.length() == 0 ? "" : ":").append(p);
        }
        if (!placed && nav != null && !nav.isEmpty()) b.append(b.length() == 0 ? "" : ":").append(NAV).append('=').append(android.text.TextUtils.join(",", nav));
        return b.length() == 0 ? null : b.toString();
    }

    /** Aggiunge le parti del launcher: {valore nuovo, «*» aggiunto (1/0), eccezione aggiunta (1/0)}. */
    static Object[] merge(String v) {
        java.util.List<String> n = navItems(v);
        boolean star = !n.contains("*"), exc = !n.contains(OUR_EXC);
        if (star) n.add(0, "*");
        if (exc) n.add(OUR_EXC);
        return new Object[]{withNav(v, n), star, exc};
    }

    /** Toglie solo le parti aggiunte dal launcher. */
    static String unmerge(String v, boolean star, boolean exc) {
        java.util.List<String> n = navItems(v);
        if (star) n.remove("*");
        if (exc) n.remove(OUR_EXC);
        return withNav(v, n);
    }

    // ---- 2.0.1 (punto 3b): eccezioni per tutte le app SAIC ---------------------------------------------------------

    /** «-pacchetto» per ogni app SAIC originale installata (il launcher originale ha già la sua eccezione). */
    static java.util.List<String> saicExceptions(Context c) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            for (android.content.pm.ApplicationInfo ai : c.getPackageManager().getInstalledApplications(0)) {
                String p = ai.packageName;
                if (p.startsWith(SAIC_PREFIX) && !p.equals(BootWatcher.MG_HOME)) out.add("-" + p);
            }
        } catch (Throwable ignored) {
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** Aggiunge le eccezioni che mancano: {valore nuovo, elenco delle eccezioni aggiunte}. */
    static Object[] addSaic(String v, java.util.List<String> excs) {
        java.util.List<String> n = navItems(v);
        java.util.List<String> added = new java.util.ArrayList<>();
        for (String e : excs) if (!n.contains(e)) {
            n.add(e);
            added.add(e);
        }
        return new Object[]{added.isEmpty() ? v : withNav(v, n), added};
    }

    /** Toglie solo le eccezioni indicate (quelle aggiunte dal launcher). */
    static String removeSaic(String v, java.util.List<String> excs) {
        java.util.List<String> n = navItems(v);
        if (!n.removeAll(excs)) return v;
        return withNav(v, n);
    }

    static java.util.List<String> split(String s) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (s != null) for (String x : s.split(",")) if (!x.trim().isEmpty()) out.add(x.trim());
        return out;
    }

    /** Dopo le parti principali: eccezioni per le app SAIC. Errori solo nel log, il resto resta com'è. */
    private static void applySaic(Context c, String why) {
        try {
            SharedPreferences p = sp(c);
            java.util.List<String> want = saicExceptions(c);
            String now = read(c);
            Object[] m = addSaic(now, want);
            @SuppressWarnings("unchecked") java.util.List<String> added = (java.util.List<String>) m[1];
            if (added.isEmpty()) {
                Diag.putSettled("dock.appSaic", "dock visibile in " + want.size() + " app SAIC (eccezioni già presenti) · " + why);
                return;
            }
            boolean ok = write(c, (String) m[0]);
            java.util.List<String> back = navItems(read(c));
            ok = ok && back.containsAll(added);
            if (ok) {
                java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(split(p.getString(ADDED_SAIC, "")));
                all.addAll(added);
                p.edit().putString(ADDED_SAIC, android.text.TextUtils.join(",", all)).commit();
            }
            Diag.put("dock.appSaic", (ok ? "dock visibile in " + want.size() + " app SAIC" : "eccezioni non scritte") + " · aggiunte "
                    + added.size() + " · " + why);
        } catch (Throwable e) {
            Diag.put("dock.appSaic", "errore (" + e.getClass().getSimpleName() + "): " + why);
        }
    }

    /** Quante app SAIC hanno l'eccezione nel valore attuale, su quante installate (verifica.energia). */
    public static String saicText(Context c) {
        java.util.List<String> want = saicExceptions(c);
        java.util.List<String> n;
        try {
            n = navItems(read(c));
        } catch (Throwable e) {
            return "valore non leggibile";
        }
        int have = 0;
        for (String e : want) if (n.contains(e)) have++;
        return have + " di " + want.size() + " app SAIC con il dock visibile";
    }

    /** Opzione accesa e tutte le app SAIC con l'eccezione? (true anche con opzione spenta: il dock è ovunque) */
    public static boolean saicOk(Context c) {
        if (!new com.mg4.launcher.ui.Prefs(c).hideDock()) return true;
        try {
            return navItems(read(c)).containsAll(saicExceptions(c));
        } catch (Throwable e) {
            return false;
        }
    }

    private static void apply(Context c, String why) {
        try {
            SharedPreferences p = sp(c);
            String now = read(c);
            if (ourPartsIn(now)) {
                if (!p.getBoolean(APPLIED, false)) p.edit().putBoolean(APPLIED, true).putBoolean(ADDED_STAR, false).putBoolean(ADDED_EXC, false).commit();
                Diag.putSettled("dock.sistema", "nascosto tranne il launcher originale (già) · " + why + " · " + show(now));
                applySaic(c, why);
                return;
            }
            boolean legacy = p.getBoolean(APPLIED, false) && !p.contains(ADDED_STAR);
            if (!p.getBoolean(APPLIED, false)) {
                // valore di prima salvato PRIMA di scrivere (commit: sul disco subito)
                p.edit().putString(PREV, now).putBoolean(PREV_NULL, now == null).putBoolean(APPLIED, true).commit();
            }
            Object[] m = merge(now);
            boolean star = (Boolean) m[1] || legacy && VALUE.equals(now), exc = (Boolean) m[2];
            // con un valore della 1.4.0 il «*» era nostro: resta nostro
            boolean ok = write(c, (String) m[0]);
            String back = read(c);
            ok = ok && ourPartsIn(back);
            if (ok) p.edit().putBoolean(ADDED_STAR, star || p.getBoolean(ADDED_STAR, false)).putBoolean(ADDED_EXC, exc || p.getBoolean(ADDED_EXC, false)).commit();
            Diag.put("dock.sistema", (ok ? "nascosto su tutte le app tranne il launcher originale" : "scrittura non riuscita") + " · " + why
                    + " · riletto: " + show(back) + " · parti nostre: " + (star ? "«*» " : "") + (exc ? "«" + OUR_EXC + "»" : "")
                    + (star || exc ? "" : "nessuna nuova") + (legacy ? " · aggiornato dal valore della 1.4.0" : ""));
            if (!ok) restore(c, "scrittura non riuscita");
            else applySaic(c, why);
        } catch (Throwable e) {
            Diag.put("dock.sistema", "errore all'accensione (" + e.getClass().getSimpleName() + "): " + why);
            try {
                restore(c, "errore all'accensione");
            } catch (Throwable ignored) {
            }
        }
    }

    /** Toglie le parti del launcher (o rimette il valore di prima, se scritto dalla 1.4.0). Sicura da chiamare sempre. */
    public static synchronized void restore(Context c, String why) {
        try {
            SharedPreferences p = sp(c);
            // 2.0.1: prima le eccezioni SAIC aggiunte dal launcher (solo quelle)
            java.util.List<String> saic = split(p.getString(ADDED_SAIC, ""));
            if (!saic.isEmpty()) {
                String cur = read(c), want = removeSaic(cur, saic);
                boolean same = want == null ? cur == null : want.equals(cur);
                if (same || write(c, want)) p.edit().remove(ADDED_SAIC).commit();
            }
            if (!p.getBoolean(APPLIED, false)) return;
            String prev = p.getBoolean(PREV_NULL, true) ? null : p.getString(PREV, null);
            String now = read(c);
            boolean ok = true;
            String note;
            if (!p.contains(ADDED_STAR)) {
                // valore della 1.4.0: si rimette quello di prima solo se nessuno l'ha cambiato
                if (VALUE.equals(now)) ok = write(c, prev);
                note = VALUE.equals(now) ? "valore di prima: " + show(prev) : "cambiato da altri: lasciato";
            } else {
                String want = unmerge(now, p.getBoolean(ADDED_STAR, false), p.getBoolean(ADDED_EXC, false));
                boolean same = want == null ? now == null : want.equals(now);
                if (!same) ok = write(c, want);
                note = "tolte solo le parti nostre";
            }
            if (ok) p.edit().putBoolean(APPLIED, false).remove(PREV).remove(PREV_NULL).remove(ADDED_STAR).remove(ADDED_EXC).commit();
            Diag.put("dock.sistema", (ok ? "rimesso com'era" : "ripristino non riuscito (si riprova al prossimo avvio)")
                    + " · " + why + " · " + note + " · riletto: " + show(read(c)));
        } catch (Throwable e) {
            Diag.put("dock.sistema", "errore nel ripristino (" + e.getClass().getSimpleName() + "): " + why);
        }
    }

    private static String show(String v) {
        return v == null ? "assente" : v.isEmpty() ? "vuoto" : v;
    }

    /** Testo per il Controllo funzioni / diagnostica. */
    public static String checkText(Context c) {
        boolean on = new com.mg4.launcher.ui.Prefs(c).hideDock();
        String now;
        try {
            now = read(c);
        } catch (Throwable e) {
            now = "non leggibile";
        }
        // 1.4.1 (punto 4): si guardano solo le parti del launcher
        return "opzione " + (on ? "accesa" : "spenta") + " · parti nostre (" + NAV + "=*," + OUR_EXC + ") "
                + (ourPartsIn(now) ? "presenti" : "assenti") + " · " + KEY + " = " + show(now)
                + (applied(c) ? "" : " · nessuna parte scritta dal launcher");
    }
}
