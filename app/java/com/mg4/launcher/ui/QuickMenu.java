// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.MainActivity;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.DayNight;
import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.HomeMode;
import com.mg4.launcher.svc.SelfCheck;
import com.mg4.launcher.svc.VehicleClient;

/**
 * 1.0.8 (punto 7, idea di Giuseppe Giordano): menu rapido dal bordo sinistro. Un pannello stretto con pochi tasti
 * grandi: launcher acceso/spento come home, tema Giorno/Notte/Auto, LKA, One Pedal, Spegni la vettura (solo in P e
 * ferma, con la conferma di sempre). Finestra del servizio di accessibilità sopra tutto; un tocco fuori dal pannello lo
 * chiude. LKA e One Pedal si possono cambiare anche in marcia (come nell'app originale, vedi VehicleClient).
 * 1.2.2: anche il riscaldamento intelligente della batteria (rosso quando è acceso), pure lui anche in marcia.
 * Log menuRapido: aperto, tasto usato, esito.
 */
public final class QuickMenu {
    private static FrameLayout root;
    private static AccessibilityService owner;
    private static Runnable onClose;

    private QuickMenu() {}

    public static boolean isOpen() {
        return root != null;
    }

    public static void open(AccessibilityService svc, String over, Runnable closed) {
        if (root != null) return;
        Context c = svc.getApplicationContext();
        Prefs p = new Prefs(c);
        Theme t = Theme.current(c, p);
        owner = svc;
        onClose = closed;
        FrameLayout r = new FrameLayout(svc);
        r.setBackgroundColor(t.shadow);   // palette MG4
        r.setClickable(true);
        r.setOnClickListener(v -> close("tocco fuori dal menu"));
        LinearLayout panel = Ui.column(svc);
        panel.setBackground(Ui.round(t.panel, Ui.dp(svc, 28)));
        panel.setPadding(Ui.dp(svc, 24), Ui.dp(svc, 24), Ui.dp(svc, 24), Ui.dp(svc, 24));
        panel.setClickable(true);
        panel.addView(Ui.text(svc, L.s(R.string.qm_title), 26, t.text, Ui.MEDIUM));
        build(svc, r, panel, t, p);
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Ui.dp(svc, 420), -2, Gravity.START | Gravity.CENTER_VERTICAL);
        pl.leftMargin = Ui.dp(svc, 20);
        r.addView(panel, pl);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        try {
            ((WindowManager) svc.getSystemService(Context.WINDOW_SERVICE)).addView(r, lp);
            root = r;
            Diag.put("menuRapido", "aperto sopra " + over);
        } catch (Throwable e) {
            Diag.put("menuRapido", "apertura non riuscita: " + e.getClass().getSimpleName());
            owner = null;
            if (closed != null) closed.run();
        }
    }

    private static void build(AccessibilityService svc, FrameLayout r, LinearLayout panel, Theme t, Prefs p) {
        Context c = svc.getApplicationContext();
        VehicleClient v = SelfCheck.vehicle();
        VehicleClient.State s = v == null ? null : v.last();
        // launcher come home
        boolean home = HomeMode.enabled(c);
        panel.addView(key(svc, t, L.s(R.string.home_default_title), L.s(home ? R.string.on : R.string.off), home, x -> {
            if (home) {
                Confirm.show(r, t, L.s(R.string.confirm_home_off_title), L.s(R.string.confirm_home_off_msg),
                        L.s(R.string.btn_cancel), L.s(R.string.btn_turn_off), () -> {
                            HomeMode.setEnabled(c, false);
                            Diag.put("menuRapido", "tasto launcher come home → spento");
                            close("launcher spento come home");
                        });
            } else {
                HomeMode.setEnabled(c, true);
                Diag.put("menuRapido", "tasto launcher come home → acceso");
                close("launcher acceso come home");
            }
        }), top(svc));
        // tema
        LinearLayout themes = Ui.row(svc);
        String mode = p.themeMode();
        String[][] modes = {{Prefs.THEME_DAY, L.s(R.string.theme_day)}, {Prefs.THEME_NIGHT, L.s(R.string.theme_night)}, {Prefs.THEME_AUTO, L.s(R.string.theme_auto)}};
        for (int i = 0; i < modes.length; i++) {
            String[] m = modes[i];
            boolean sel = m[0].equals(mode);
            TextView ch = Ui.text(svc, m[1], 20, sel ? t.onAccent : t.text, Ui.MEDIUM);
            ch.setGravity(Gravity.CENTER);
            ch.setBackground(sel ? Ui.round(t.accent, Ui.dp(svc, 18)) : Ui.pressable(svc, t.chip, 18, t));
            ch.setClickable(true);
            ch.setOnClickListener(x -> {
                if (!m[0].equals(p.themeMode())) {
                    p.setThemeMode(m[0]);
                    DayNight.get(c).syncSystem("menu rapido " + m[0]);
                    MainActivity.rebuildIfFront("tema dal menu rapido");
                }
                Diag.put("menuRapido", "tasto tema → " + m[0]);
                close("tema scelto");
            });
            themes.addView(ch, Ui.margins(Ui.lpWeight(0, Ui.tp(svc, 64), 1), i == 0 ? 0 : Ui.dp(svc, 8), 0, 0, 0));
        }
        panel.addView(themes, top(svc));
        // LKA e One Pedal (solo se l'auto li ha)
        if (v != null && s != null && s.lka >= 0) {
            panel.addView(key(svc, t, "LKA · " + L.s(R.string.tile_lka), L.s(s.lka == 1 ? R.string.on : R.string.off), s.lka == 1, x -> {
                v.toggleLka();
                Diag.put("menuRapido", "tasto LKA (prima " + (s.lka == 1 ? "acceso" : "spento") + "): esito in assistenza.comando");
                close("LKA");
            }), top(svc));
        }
        if (v != null && s != null && s.opd >= 0) {
            panel.addView(key(svc, t, "One Pedal", L.s(s.opd == 1 ? R.string.on : R.string.off), s.opd == 1, x -> {
                v.toggleOpd();
                Diag.put("menuRapido", "tasto One Pedal (prima " + (s.opd == 1 ? "acceso" : "spento") + "): esito in assistenza.comando");
                close("One Pedal");
            }), top(svc));
        }
        // 1.2.2 (issue #37, scelta di Ernesto): riscaldamento intelligente della batteria, anche in marcia come l'app
        // originale; acceso = tasto tutto ROSSO. Stesso comando della home (stato riletto prima e dopo 2 s).
        if (v != null && s != null && VehicleClient.heatValid(s.batteryHeat)) {
            boolean hOn = VehicleClient.heatOn(s.batteryHeat);
            View hk = key(svc, t, L.s(R.string.qm_batt_heat), L.s(hOn ? R.string.on : R.string.off), hOn, x -> {
                Diag.put("menuRapido", "tasto riscaldamento batteria (prima " + (hOn ? "acceso" : "spento") + "): esito in ricarica.riscaldamento");
                v.setBatteryHeat(!hOn, (val, changed, why) -> {
                    if (!changed && why == VehicleClient.HEAT_REFUSED)
                        android.widget.Toast.makeText(c, L.s(R.string.heat_refused), android.widget.Toast.LENGTH_LONG).show();
                });
                close("riscaldamento batteria");
            });
            if (hOn) red(svc, t, (LinearLayout) hk);
            panel.addView(hk, top(svc));
        }
        // spegni la vettura: solo in P e ferma, con la conferma che c'è già (PowerOff)
        if (v != null) {
            panel.addView(key(svc, t, L.s(R.string.power_off), L.s(R.string.power_off_sub), false, x -> {
                Diag.put("menuRapido", "tasto Spegni la vettura");
                PowerOff.ask(r, t, v);
            }), top(svc));
        }
    }

    private interface Tap {
        void tap(View v);
    }

    private static View key(Context c, Theme t, String title, String sub, boolean on, Tap tap) {
        LinearLayout k = Ui.column(c);
        k.setBackground(Ui.pressable(c, on ? t.chip : t.bg, 20, t));
        k.setPadding(Ui.dp(c, 20), Ui.dp(c, 14), Ui.dp(c, 20), Ui.dp(c, 14));
        k.setClickable(true);
        k.setOnClickListener(tap::tap);
        k.addView(Ui.oneLine(Ui.text(c, title, 22, t.text, Ui.MEDIUM)));
        TextView st = Ui.text(c, sub, 16, t.sub, Ui.REGULAR);
        k.addView(st);
        return k;
    }

    /** 1.2.2: tasto acceso del riscaldamento della batteria: fondo rosso degli avvisi (Confirm.DANGER), scritte bianche. */
    private static void red(Context c, Theme t, LinearLayout k) {
        k.setBackground(Ui.pressable(c, Confirm.DANGER, 20, t));
        ((TextView) k.getChildAt(0)).setTextColor(0xFFFFFFFF);
        ((TextView) k.getChildAt(1)).setTextColor(0xB3FFFFFF);
    }

    private static LinearLayout.LayoutParams top(Context c) {
        return Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, Ui.dp(c, 12), 0, 0);
    }

    public static void close(String why) {
        FrameLayout r = root;
        AccessibilityService svc = owner;
        root = null;
        owner = null;
        if (r != null && svc != null) {
            try {
                ((WindowManager) svc.getSystemService(Context.WINDOW_SERVICE)).removeView(r);
            } catch (Throwable ignored) {
            }
            Diag.put("menuRapido", "chiuso: " + why);
        }
        Runnable cb = onClose;
        onClose = null;
        if (cb != null) cb.run();
    }
}
