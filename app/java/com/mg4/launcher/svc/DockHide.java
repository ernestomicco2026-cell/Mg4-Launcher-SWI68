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
 */
public final class DockHide {
    public static final String KEY = "policy_control";
    public static final String VALUE = "immersive.navigation=*";
    private static final String FILE = "mg4_dock";
    private static final String APPLIED = "applicato", PREV = "prima", PREV_NULL = "prima_assente";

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

    /** Il launcher ha messo il suo valore e non l'ha ancora tolto? */
    /**
     * 1.4.0 (punto 6, SWI133 9c9c392c): il valore nasconde il dock su tutte le app? Vale anche un valore composto scritto
     * da un'altra app, es. «immersive.full=app1,app2:immersive.navigation=*,-com.allgo.app.androidauto» (prima il
     * controllo voleva esattamente «immersive.navigation=*» e segnava ✗).
     */
    public static boolean hidesNav(String v) {
        if (v == null) return false;
        for (String part : v.split(":")) {
            String p = part.trim();
            if (p.startsWith("immersive.navigation=*") || p.startsWith("immersive.full=*")) return true;
        }
        return false;
    }

    public static boolean applied(Context c) {
        return sp(c).getBoolean(APPLIED, false);
    }

    /** Mette il sistema d'accordo con l'opzione (all'avvio, dopo il cambio nelle impostazioni o di profilo). */
    public static synchronized void sync(Context c, String why) {
        boolean on = new com.mg4.launcher.ui.Prefs(c).hideDock();
        if (on) apply(c, why);
        else restore(c, why);
    }

    private static void apply(Context c, String why) {
        try {
            SharedPreferences p = sp(c);
            String now = read(c);
            if (!p.getBoolean(APPLIED, false)) {
                // valore di prima salvato PRIMA di scrivere (commit: sul disco subito)
                p.edit().putString(PREV, now).putBoolean(PREV_NULL, now == null).putBoolean(APPLIED, true).commit();
            } else if (VALUE.equals(now)) {
                Diag.put("dock.sistema", "nascosto (già) · " + why);
                return;
            } else if (hidesNav(now)) {
                // 1.4.0: un'altra app ha scritto un valore che nasconde già il dock: lo si lascia (niente lotta)
                Diag.put("dock.sistema", "nascosto (valore di un'altra app, lasciato) · " + why + " · " + show(now));
                return;
            }
            boolean ok = write(c, VALUE);
            Diag.put("dock.sistema", (ok ? "nascosto su tutte le app" : "scrittura non riuscita") + " · " + why
                    + " · valore di prima salvato: " + show(p.getBoolean(PREV_NULL, true) ? null : p.getString(PREV, null)));
            if (!ok) restore(c, "scrittura non riuscita");
        } catch (Throwable e) {
            Diag.put("dock.sistema", "errore all'accensione (" + e.getClass().getSimpleName() + "): " + why);
            try {
                restore(c, "errore all'accensione");
            } catch (Throwable ignored) {
            }
        }
    }

    /** Rimette il valore di prima, se il launcher aveva messo il suo. Sicura da chiamare sempre. */
    public static synchronized void restore(Context c, String why) {
        try {
            SharedPreferences p = sp(c);
            if (!p.getBoolean(APPLIED, false)) return;
            String prev = p.getBoolean(PREV_NULL, true) ? null : p.getString(PREV, null);
            String now = read(c);
            boolean ok = true;
            // se nel frattempo qualcun altro ha cambiato il valore, non lo si sovrascrive
            if (VALUE.equals(now)) ok = write(c, prev);
            if (ok) p.edit().putBoolean(APPLIED, false).remove(PREV).remove(PREV_NULL).commit();
            Diag.put("dock.sistema", (ok ? "rimesso com'era" : "ripristino non riuscito (si riprova al prossimo avvio)")
                    + " · " + why + " · valore: " + show(VALUE.equals(now) ? prev : now)
                    + (VALUE.equals(now) ? "" : " (cambiato da altri: lasciato)"));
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
        return "opzione " + (on ? "accesa" : "spenta") + " · " + KEY + " = " + show(now) + " · " + (applied(c) ? "valore del launcher" : "valore del sistema");
    }
}
