// SPDX-License-Identifier: GPL-3.0-or-later
package com.mg4.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import com.mg4.launcher.L;
import com.mg4.launcher.svc.ConsumptionLog;

/** Grafico spline dei consumi: sopra lo zero consumo, sotto recupero. */
final class ConsumptionChart extends View {
    // la scala parte da -10/+10 e si allarga ai valori dello storico, con un margine
    private static final float BASE = 10f, MARGIN = 5f;
    private static final int MAX_STEPS = 7;
    private float min = -BASE, max = BASE, grid = 5f;
    private static final int BACKGROUND = 0xFF2B2C2F, GRID_COLOR = 0x66FFFFFF, ZERO_COLOR = 0xFFD0D0D0,
            SUB = 0xFFBDC1C6, USE = 0xFFFFA63D, REGEN = 0xFF5BE37D, FILL_ALPHA = 0x70FFFFFF;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path(), area = new Path();

    // tema chiaro: sfondo del pannello, linee scure e riempimenti sfumati, piu' intensi lontano dallo zero
    private static final int DAY_USE = 0xFF8B2E1E, DAY_REGEN = 0xFF1E5B1E, DAY_USE_FILL = 0xE6D9702E,
            DAY_REGEN_FILL = 0xF02E7D1E, DAY_NEAR_ZERO = 0x30999999, DAY_GRID = 0x33000000;
    private final Theme t;

    ConsumptionChart(Context c, Theme t) {
        super(c);
        this.t = t;
        ConsumptionLog.start();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float dp = getResources().getDisplayMetrics().density;
        rescale();
        float left = 20 * dp, right = getWidth() - 52 * dp, top = 104 * dp, bottom = getHeight() - 108 * dp;
        float zero = y(0, top, bottom);
        boolean day = t.day;
        cv.drawColor(day ? t.panel : BACKGROUND);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp);
        p.setColor(day ? DAY_GRID : GRID_COLOR);
        p.setPathEffect(new DashPathEffect(new float[]{3 * dp, 7 * dp}, 0));
        for (float g = firstLine(); g <= max; g += grid) cv.drawLine(left, y(g, top, bottom), right, y(g, top, bottom), p);
        p.setPathEffect(null);

        p.setStyle(Paint.Style.FILL);
        p.setColor(day ? t.sub : SUB);
        p.setTextSize(14 * dp);
        for (float g = firstLine(); g <= max; g += grid) {
            cv.drawText(String.valueOf((int) g), right + 10 * dp, y(g, top, bottom) + 5 * dp, p);
        }
        p.setTextAlign(Paint.Align.LEFT);

        build(left, right, top, bottom, zero);
        if (day) {
            paintSide(cv, DAY_USE, new LinearGradient(0, top, 0, zero, DAY_USE_FILL, DAY_NEAR_ZERO, Shader.TileMode.CLAMP), 0, zero, dp);
            paintSide(cv, DAY_REGEN, new LinearGradient(0, zero, 0, bottom, DAY_NEAR_ZERO, DAY_REGEN_FILL, Shader.TileMode.CLAMP),
                    zero, getHeight(), dp);
        } else {
            paintSide(cv, USE, null, 0, zero, dp);
            paintSide(cv, REGEN, null, zero, getHeight(), dp);
        }

        p.setStyle(Paint.Style.FILL);
        p.setColor(day ? DAY_GRID : ZERO_COLOR);
        cv.drawRect(left, zero - dp, right, zero + dp, p);
        float avg = ConsumptionLog.average();
        if (!Float.isNaN(avg)) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * dp);
            p.setColor(day ? t.text : REGEN);
            p.setPathEffect(new DashPathEffect(new float[]{8 * dp, 6 * dp}, 0));
            cv.drawLine(left, y(avg, top, bottom), right, y(avg, top, bottom), p);
            p.setPathEffect(null);
        }
        header(cv, avg, left, dp);
        postInvalidateDelayed(500);
    }

    /** Consumo istantaneo in alto a sinistra (da fermo: la potenza), sotto la media. */
    private void header(Canvas cv, float avg, float x, float dp) {
        boolean day = t.day;
        float now = ConsumptionLog.now(), kw = ConsumptionLog.powerNow();
        // in grande gli stessi kW scritti accanto alla batteria; sotto il consumo per distanza
        String value = Float.isNaN(kw) ? "\u2014" : String.format(L.locale(), "%.1f kW", Math.abs(kw) < 0.05f ? 0f : kw);
        p.setStyle(Paint.Style.FILL);
        p.setColor(day ? t.text : Color.WHITE);
        p.setFakeBoldText(true);
        p.setTextSize(34 * dp);
        cv.drawText(value, x, 48 * dp, p);
        p.setFakeBoldText(false);
        String sub = Float.isNaN(now) ? "" : String.format(L.locale(), "%.1f kWh/100 km", now);
        if (!Float.isNaN(avg)) sub += (sub.isEmpty() ? "" : "   ") + String.format(L.locale(), "\u00d8 %.1f", avg);
        p.setColor(!Float.isNaN(now) && now < avg ? (day ? DAY_REGEN : REGEN) : day ? t.sub : SUB);
        p.setTextSize(17 * dp);
        cv.drawText(sub, x, 74 * dp, p);
    }

    private void paintSide(Canvas cv, int color, Shader fill, float from, float to, float dp) {
        cv.save();
        cv.clipRect(0, from, getWidth(), to);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill == null ? color & FILL_ALPHA : Color.BLACK);   // con la sfumatura conta solo l'opacita' piena
        p.setShader(fill);
        cv.drawPath(area, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * dp);
        p.setColor(color);
        cv.drawPath(line, p);
        cv.restore();
    }

    private void rescale() {
        float lo = -BASE, hi = BASE;
        for (int i = 0; i < ConsumptionLog.count(); i++) {
            float v = ConsumptionLog.value(i);
            if (Float.isNaN(v)) continue;
            lo = Math.min(lo, v - MARGIN);
            hi = Math.max(hi, v + MARGIN);
        }
        min = lo;
        max = hi;
        // passo delle linee "tondo" (5, 10, 20, 40...) per non affollare l'asse
        grid = 5f;
        while ((max - min) / grid > MAX_STEPS) grid *= 2;
    }

    private float firstLine() {
        return (float) Math.ceil(min / grid) * grid;
    }

    private float y(float v, float top, float bottom) {
        return bottom - (v - min) / (max - min) * (bottom - top);
    }

    /** Spline: cubiche con tangenti orizzontali; ogni tratto continuo si chiude sullo zero per il riempimento. */
    private void build(float left, float right, float top, float bottom, float zero) {
        line.reset();
        area.reset();
        float step = (right - left) / (ConsumptionLog.POINTS - 1), px = 0, py = 0;
        int n = ConsumptionLog.count();
        boolean drawing = false;
        for (int i = 0; i < n; i++) {
            float v = ConsumptionLog.value(i);
            if (Float.isNaN(v)) {
                if (drawing) area.lineTo(px, zero);
                drawing = false;
                continue;
            }
            float x = right - (n - 1 - i) * step, yy = y(v, top, bottom);
            if (drawing) {
                line.cubicTo(px + step / 2, py, x - step / 2, yy, x, yy);
                area.cubicTo(px + step / 2, py, x - step / 2, yy, x, yy);
            } else {
                line.moveTo(x, yy);
                area.moveTo(x, zero);
                area.lineTo(x, yy);
            }
            drawing = true;
            px = x;
            py = yy;
        }
        if (drawing) area.lineTo(px, zero);
    }
}
