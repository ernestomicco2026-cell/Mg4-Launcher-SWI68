// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.ConsumptionLog;
import com.mg4.launcher.svc.ConsumptionMath;

/**
 * 2.0.3 (punto 5B): grafico dei consumi, dalla PR #86 di rocchellid («Grafico consumi»), adattato con le decisioni di
 * Ernesto: scala FISSA da −10 a 30 kWh/100 km, linea dello zero in evidenza, la parte sotto lo zero (recupero in
 * frenata) nel verde della batteria (Theme.battery) semitrasparente, colori della palette giorno/notte, ridisegno al
 * più 2 volte al secondo. Sotto: «dall'accensione · media X kWh/100 km».
 */
final class ConsumptionChart extends View {
    private static final long REDRAW_MS = 500;   // al più 2 volte al secondo
    private final Theme t;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path(), area = new Path();
    private final boolean compact, full;

    /** compact = nel riquadro dell'auto (più basso): etichette più piccole. */
    ConsumptionChart(Context c, Theme t, boolean compact) {
        this(c, t, compact, false);
    }

    /** full = scheda «Consumi»: grafico grande, sopra il consumo di adesso e la media dall'accensione. */
    ConsumptionChart(Context c, Theme t, boolean compact, boolean full) {
        super(c);
        this.t = t;
        this.compact = compact;
        this.full = full;
        setContentDescription(L.s(R.string.chart_title));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float dp = getResources().getDisplayMetrics().density;
        float label = (compact ? 12 : full ? 18 : 14) * dp;
        float cap = (compact ? 14 : full ? 20 : 16) * dp;
        float head = full ? 96 * dp : 0;   // scheda «Consumi»: riga in alto con adesso e media
        float left = 6 * dp, right = getWidth() - (full ? 56 : 40) * dp, top = 10 * dp + head, bottom = getHeight() - cap - 12 * dp;
        if (full) {
            float now = ConsumptionLog.now(), avg0 = ConsumptionLog.average();
            p.setStyle(Paint.Style.FILL);
            p.setColor(t.sub);
            p.setTextSize(20 * dp);
            cv.drawText(L.s(R.string.chart_now), left, 26 * dp, p);
            cv.drawText(L.s(R.string.chart_avg), getWidth() / 2f, 26 * dp, p);
            p.setColor(t.text);
            p.setTextSize(48 * dp);
            String nv = Float.isNaN(now) ? "—" : String.format(L.locale(), "%.1f", now);
            String av = Float.isNaN(avg0) ? "—" : String.format(L.locale(), "%.1f", avg0);
            float wn = p.measureText(nv), wa = p.measureText(av);
            cv.drawText(nv, left, 80 * dp, p);
            cv.drawText(av, getWidth() / 2f, 80 * dp, p);
            p.setColor(t.sub);
            p.setTextSize(20 * dp);
            cv.drawText(" kWh/100 km", left + wn, 80 * dp, p);
            cv.drawText(" kWh/100 km", getWidth() / 2f + wa, 80 * dp, p);
        }
        if (right - left < 40 * dp || bottom - top < 30 * dp) {
            postInvalidateDelayed(REDRAW_MS);
            return;
        }

        // griglia ogni 10 kWh/100 km, valori a destra
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp);
        p.setColor(withAlpha(t.sub, 0x55));
        p.setPathEffect(new DashPathEffect(new float[]{3 * dp, 7 * dp}, 0));
        for (float g = ConsumptionMath.MIN; g <= ConsumptionMath.MAX; g += ConsumptionMath.GRID) {
            if (g == 0f) continue;
            float yy = ConsumptionMath.y(g, top, bottom);
            cv.drawLine(left, yy, right, yy, p);
        }
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(t.sub);
        p.setTextSize(label);
        // 2.0.3: se le righe sono troppo vicine per le scritte, solo 30, 0 e −10 (niente numeri sovrapposti)
        boolean tight = ConsumptionMath.y(ConsumptionMath.MIN, top, bottom) - ConsumptionMath.y(ConsumptionMath.MIN + ConsumptionMath.GRID, top, bottom) < label * 1.4f;
        for (float g = ConsumptionMath.MIN; g <= ConsumptionMath.MAX; g += ConsumptionMath.GRID) {
            if (tight && g != ConsumptionMath.MIN && g != 0f && g != ConsumptionMath.MAX) continue;
            cv.drawText(String.valueOf((int) g), right + 8 * dp, ConsumptionMath.y(g, top, bottom) + label / 3, p);
        }

        float zero = ConsumptionMath.y(0, top, bottom);
        build(left, right, top, bottom, zero);
        // sopra lo zero: consumo (colore del testo, riempimento leggero); sotto: recupero nel verde della batteria
        side(cv, t.text, withAlpha(t.sub, 0x40), 0, zero, dp);
        side(cv, t.battery, withAlpha(t.battery, 0x66), zero, getHeight(), dp);

        // linea dello zero in evidenza
        p.setStyle(Paint.Style.FILL);
        p.setColor(t.text);
        cv.drawRect(left, zero - 1.5f * dp, right, zero + 1.5f * dp, p);

        float avg = ConsumptionLog.average();
        String a = Float.isNaN(avg) ? "—" : String.format(L.locale(), "%.1f", avg);
        p.setColor(t.sub);
        p.setTextSize(cap);
        if (!full) cv.drawText(L.f(R.string.chart_caption, a), left, getHeight() - 6 * dp, p);   // nella scheda la media è in alto
        if (isShown()) postInvalidateDelayed(REDRAW_MS);
    }

    private void side(Canvas cv, int stroke, int fill, float from, float to, float dp) {
        cv.save();
        cv.clipRect(0, from, getWidth(), to);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        cv.drawPath(area, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * dp);
        p.setColor(stroke);
        cv.drawPath(line, p);
        cv.restore();
    }

    /** Curva morbida (cubiche con tangenti orizzontali, come nella PR); ogni tratto si chiude sullo zero. */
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
            float x = right - (n - 1 - i) * step, yy = ConsumptionMath.y(v, top, bottom);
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

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
