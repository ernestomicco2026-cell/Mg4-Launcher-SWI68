// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 2.0.1: righe di verifica delle novità che non hanno un posto loro. verifica.energia, verifica.guida e verifica.licenza
 * una volta dopo l'avvio; verifica.tasti a ogni ingranaggio disegnato (tendina, elenco app). verifica.margini e
 * verifica.icone le scrive la home, verifica.radioTocco il tocco sul riquadro.
 */
public final class Verifiche {
    private static boolean started;
    private static final Map<String, String> TASTI = new LinkedHashMap<>();

    private Verifiche() {}

    public static synchronized void atStart(Context c) {
        if (started) return;
        started = true;
        Context app = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> new Thread(() -> writeStart(app), "mg4-verifiche").start(), 20_000);
    }

    static void writeStart(Context app) {
        try {
            boolean saicOk = DockHide.saicOk(app);
            boolean dock = new com.mg4.launcher.ui.Prefs(app).hideDock();
            Diag.put("verifica.energia", (saicOk ? "✓ " : "✗ ") + EnergyApp.checkText(app) + " · barra SAIC: "
                    + (dock ? "nascosta nelle app esterne, " + DockHide.saicText(app) : "opzione spenta, visibile ovunque"));
        } catch (Throwable e) {
            Diag.put("verifica.energia", "✗ non letta (" + e.getClass().getSimpleName() + ")");
        }
        // 2.0.2 (aggiunta F, decisione della regia): nella SWI68 avanti/indietro della levetta li esegue il servizio radio
        // dell'auto: la voce «Levetta: solo stazioni preferite» non compare (niente doppi cambi di stazione)
        Diag.put("verifica.levettaPreferite", "· opzione «Levetta: solo stazioni preferite» non disponibile: tasti all'auto"
                + " (i tasti del volante li gestiscono i servizi radio e media SAIC, il launcher li ascolta soltanto) · voce nascosta");
        // 2.0.2 (aggiunta N, issue SWI133 #6): voci di Gesti e menu rapido, uguali nelle 4 varianti
        try {
            com.mg4.launcher.ui.Prefs gp = new com.mg4.launcher.ui.Prefs(app);
            Diag.put("verifica.gesti", "✓ voci in Impostazioni → Gesti e menu rapido: menu rapido dal bordo sinistro ("
                    + (gp.quickMenu() ? "acceso" : "spento") + "), Indietro galleggiante (" + (gp.floatingBack() ? "acceso: pulsante a schermo" : "spento")
                    + "), tendina dal bordo alto (" + (gp.topSwipe() ? "accesa" : "spenta") + ")");
        } catch (Throwable e) {
            Diag.put("verifica.gesti", "✗ non letta (" + e.getClass().getSimpleName() + ")");
        }
        // 2.0.2 (aggiunta, SWI69 #21): stato della voce nel log delle impostazioni (cosa si vede: verifica.playerUnico)
        try {
            Diag.put("impostazioni.playerUnico", "voce «Un solo player quando il grande è occupato» "
                    + (new com.mg4.launcher.ui.Prefs(app).onePlayer() ? "accesa" : "spenta (di serie)"));
        } catch (Throwable ignored) {
        }
        // 2.0.2 (aggiunta Q, PR #85): stato della voce «mappa al collegamento di Android Auto» (passaggi: verifica.aaMappa)
        try {
            boolean link = !com.mg4.launcher.Features.PROJECTION_TILE && com.mg4.launcher.ui.AaTile.available(app);
            boolean on = new com.mg4.launcher.ui.Prefs(app).aaConnectMap();
            Diag.put("verifica.aaMappa", (link ? "✓ voce visibile (MG4 Link installato)" : "· voce nascosta (MG4 Link non installato)")
                    + " · " + (on ? "accesa" : "spenta (di serie)") + " · nessun passaggio alla mappa da questo avvio");
        } catch (Throwable ignored) {
        }
        try {
            java.util.List<String> saved = new com.mg4.launcher.ui.Prefs(app).guidaItems();
            Diag.put("verifica.guida", "✓ tasti scelti: " + join(com.mg4.launcher.ui.GuidaChoice.keys(saved))
                    + " · righe: " + join(com.mg4.launcher.ui.GuidaChoice.rows(saved))
                    // 2.0.2 (punto 6): i due tasti nuovi (lo stato letto dall'auto è in assistenza.luciCartelli)
                    + " · abbaglianti automatici " + (saved.contains("abbaglianti") ? "nel menu" : "tolto")
                    + ", riconoscimento cartelli " + (saved.contains("cartelli") ? "nel menu" : "tolto")
                    + " (in marcia: sì, come l'app originale; comando con rilettura prima e dopo)");
        } catch (Throwable e) {
            Diag.put("verifica.guida", "✗ non letta (" + e.getClass().getSimpleName() + ")");
        }
        Diag.put("verifica.licenza", com.mg4.launcher.ui.SettingsView.licenseCheck(app));
    }

    private static String join(java.util.List<String> l) {
        return l.isEmpty() ? "nessuno" : android.text.TextUtils.join(", ", l);
    }

    /**
     * Ingranaggio disegnato (a impaginazione fatta): misura 72×72, segno del tasto grande. Una riga con tutti quelli
     * visti finora, solo quando cambia.
     */
    /** 2.0.3 (punto 2): l'orologio è giusto (non più il 01/01 dell'accensione): anno almeno 2025. */
    public static boolean clockOk() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(System.currentTimeMillis());
        return c.get(java.util.Calendar.YEAR) >= 2025;
    }

    /** 2.0.3 (punto 2): oltre questo tempo dall'avvio del processo un controllo che non è partito scrive «non controllato». */
    public static final long WAIT_CHECK_MS = 120_000;
    private static final long PROCESS_START = android.os.SystemClock.uptimeMillis();

    public static boolean waitedTooLong() {
        return android.os.SystemClock.uptimeMillis() - PROCESS_START > WAIT_CHECK_MS;
    }

    public static void tasto(String where, View v) {
        if (v == null) return;
        // 2.0.3 (punto 2): appena accesa l'auto (orologio al 01/01) si rimanda; dopo 2 minuti «non controllato», mai ✗
        if (!clockOk()) {
            if (waitedTooLong()) {
                Diag.put("verifica.tasti", "· non controllato (orologio dell'auto non ancora giusto dopo 2 minuti)");
            } else {
                v.postDelayed(() -> tasto(where, v), 5000);
            }
            return;
        }
        v.post(() -> {
            float d = v.getResources().getDisplayMetrics().density;
            int want = Math.round(com.mg4.launcher.ui.Ui.BIG_BTN * d);
            boolean big = com.mg4.launcher.ui.Ui.R_TAG_BIG.equals(v.getTag());
            boolean size = v.getWidth() == want && v.getHeight() == want;
            // 2.0.2 (aggiunta O): una vista non a schermo misura 0×0: non si controlla adesso (mai ✗ per questo)
            boolean onScreen = v.isShown() && v.getWidth() > 0 && v.getHeight() > 0;
            String r = !onScreen ? "· " + where + " non controllato ora (non a schermo)"
                    : (big && size ? "✓" : "✗") + " " + where + " " + v.getWidth() + "×" + v.getHeight()
                    + (big ? "" : " (non è il tasto grande)") + (size ? "" : " (atteso " + want + "×" + want + ")");
            String line;
            synchronized (TASTI) {
                if (r.equals(TASTI.get(where))) return;
                TASTI.put(where, r);
                boolean all = true;
                StringBuilder b = new StringBuilder();
                for (String x : TASTI.values()) {
                    if (x.startsWith("✗")) all = false;
                    b.append(b.length() == 0 ? "" : " · ").append(x.substring(2));
                }
                line = (all ? "✓ " : "✗ ") + "ingranaggi (riquadro 72, angoli 22, ic_gear 40, colore sub): " + b
                        + " · X delle impostazioni: tasto piccolo (cerchio 64, ic_close 30, colore text)"
                        + " · levetta: pressione = play/pausa (codice SAIC 3, tasto 301; la esegue il servizio media SAIC, il launcher non manda comandi)";
            }
            Diag.put("verifica.tasti", line);
        });
    }
}
