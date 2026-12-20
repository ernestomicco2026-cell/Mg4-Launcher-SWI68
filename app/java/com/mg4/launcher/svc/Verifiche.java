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
        try {
            java.util.List<String> saved = new com.mg4.launcher.ui.Prefs(app).guidaItems();
            Diag.put("verifica.guida", "✓ tasti scelti: " + join(com.mg4.launcher.ui.GuidaChoice.keys(saved))
                    + " · righe: " + join(com.mg4.launcher.ui.GuidaChoice.rows(saved)));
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
    public static void tasto(String where, View v) {
        if (v == null) return;
        v.post(() -> {
            float d = v.getResources().getDisplayMetrics().density;
            int want = Math.round(com.mg4.launcher.ui.Ui.BIG_BTN * d);
            boolean big = com.mg4.launcher.ui.Ui.R_TAG_BIG.equals(v.getTag());
            boolean size = v.getWidth() == want && v.getHeight() == want;
            String r = (big && size ? "✓" : "✗") + " " + where + " " + v.getWidth() + "×" + v.getHeight()
                    + (big ? "" : " (non è il tasto grande)") + (size ? "" : " (atteso " + want + "×" + want + ")");
            String line;
            synchronized (TASTI) {
                if (r.equals(TASTI.get(where))) return;
                TASTI.put(where, r);
                boolean all = true;
                StringBuilder b = new StringBuilder();
                for (String x : TASTI.values()) {
                    if (!x.startsWith("✓")) all = false;
                    b.append(b.length() == 0 ? "" : " · ").append(x.substring(2));
                }
                line = (all ? "✓ " : "✗ ") + "ingranaggi (riquadro 72, angoli 22, ic_gear 40, colore sub): " + b
                        + " · X delle impostazioni: tasto piccolo (cerchio 64, ic_close 30, colore text)";
            }
            Diag.put("verifica.tasti", line);
        });
    }
}
