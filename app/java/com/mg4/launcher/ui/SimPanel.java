// SPDX-License-Identifier: GPL-3.0-or-later
package com.mg4.launcher.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.SimCar;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Pulsante "SIMULATORE" e relativo pannello: esistono solo con l'auto simulata. */
public final class SimPanel {
    private SimPanel() {}

    private static final int[] LABELS = {R.string.sim_clock, R.string.sim_day, R.string.sim_night};
    private static final int[] ICONS = {R.drawable.sim_orologio, R.drawable.sim_giorno,
            R.drawable.sim_notte};
    private static final float TEXT_SP = 18;

    public static void attach(Activity a) {
        if (!SimCar.on()) return;
        TextView b = new TextView(a);
        b.setText(L.s(R.string.sim_title));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTextColor(Color.WHITE);
        b.setSingleLine(true);
        b.setPadding(dp(a, 20), dp(a, 8), dp(a, 20), dp(a, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE6E65100);
        bg.setCornerRadius(dp(a, 14));
        bg.setStroke(dp(a, 2), Color.WHITE);
        b.setBackground(bg);
        b.setOnClickListener(v -> show(a));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        p.topMargin = dp(a, 4);
        a.addContentView(b, p);
    }

    private static final int PANEL_DP = 320, ROW_DP = 52, BACKGROUND = 0xCC202124, ON_COLOR = Color.WHITE,
            TRACK_COLOR = 0xFF5F6368, KNOB_OFF_COLOR = 0xFFBDC1C6;
    private static final long REFRESH_MS = 500;

    private static void show(Activity a) {
        Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(a, 10), 0, dp(a, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BACKGROUND);
        bg.setCornerRadius(dp(a, 24));
        list.setBackground(bg);

        SimCar.Scenario[] all = SimCar.Scenario.values();
        for (int i = 0; i < all.length; i++) {
            SimCar.Scenario s = all[i];
            TextView row = row(a, ICONS[i], L.s(LABELS[i]));
            row.setOnClickListener(v -> {
                SimCar.setScenario(s);
                dialog.dismiss();
            });
            list.addView(row, new LinearLayout.LayoutParams(-1, dp(a, ROW_DP)));
        }

        list.addView(switchRow(a, R.drawable.sim_telefono, L.s(R.string.sim_phone),
                SimCar::phoneConnected, SimCar::setPhone), new LinearLayout.LayoutParams(-1, dp(a, ROW_DP)));
        list.addView(switchRow(a, R.drawable.sim_movimento, L.s(R.string.sim_moving),
                SimCar::moving, SimCar::setMoving), new LinearLayout.LayoutParams(-1, dp(a, ROW_DP)));

        ScrollView scroll = new ScrollView(a);
        scroll.addView(list);
        dialog.setContentView(scroll, new ViewGroup.LayoutParams(dp(a, PANEL_DP), -2));
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        dialog.getWindow().setDimAmount(0.2f);
        dialog.show();
        dialog.getWindow().setLayout(dp(a, PANEL_DP), -2);
    }

    private static LinearLayout switchRow(Context c, int icon, String label, BooleanSupplier get, Consumer<Boolean> set) {
        LinearLayout line = new LinearLayout(c);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(row(c, icon, label), new LinearLayout.LayoutParams(0, -1, 1));
        Oval oval = new Oval(c, get);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(dp(c, 60), dp(c, 34));
        op.setMarginEnd(dp(c, 20));
        line.addView(oval, op);
        line.setOnClickListener(v -> {
            set.accept(!get.getAsBoolean());
            oval.invalidate();
        });
        oval.setOnClickListener(v -> line.performClick());
        return line;
    }

    private static TextView row(Context c, int icon, String label) {
        TextView v = new TextView(c);
        v.setText(label);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP);
        v.setTextColor(Color.WHITE);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(c, 20), 0, dp(c, 12), 0);
        v.setCompoundDrawablePadding(dp(c, 18));
        v.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        return v;
    }

    /** Interruttore ovale come quello delle impostazioni; legge sempre lo stato vero del telefono finto. */
    private static final class Oval extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final BooleanSupplier state;

        Oval(Context c, BooleanSupplier state) {
            super(c);
            this.state = state;
        }

        @Override
        protected void onDraw(Canvas cv) {
            boolean on = state.getAsBoolean();
            float w = getWidth(), h = getHeight(), pad = h * 4f / 44f, d = h - 2 * pad;
            p.setColor(on ? ON_COLOR : TRACK_COLOR);
            cv.drawRoundRect(0, 0, w, h, h / 2, h / 2, p);
            p.setColor(on ? BACKGROUND | 0xFF000000 : KNOB_OFF_COLOR);
            cv.drawCircle(on ? w - pad - d / 2 : pad + d / 2, h / 2, d / 2, p);
            postInvalidateDelayed(REFRESH_MS);   // il telefono puo' collegarsi mentre il pannello e' aperto
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
