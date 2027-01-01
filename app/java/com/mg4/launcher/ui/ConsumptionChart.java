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
import com.mg4.launcher.svc.TripLog;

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
    private final Path line = new Path(), area = new Path(), dashed = new Path();
    private final Path accLine = new Path(), accArea = new Path();
    private static final int USE = 0xFFFFA63D, DAY_USE = 0xFFD9702E, ACC = 0x403D8BFD, ACC_LINE = 0xFF8CC0FF,
            DAY_ACC = 0xFF1D5FC4, ACC_TEXT = 0xFF6AA9FF;
    private final boolean compact, full;
    /** Tutto il viaggio invece degli ultimi 10 minuti (scelta dal pannello di sinistra). */
    private final boolean trip;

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
        this.trip = new Prefs(c).chartTrip();
        setContentDescription(L.s(R.string.chart_title));
    }

    @Override
    protected void onDraw(Canvas cv) {
        float dp = getResources().getDisplayMetrics().density;
        float label = (compact ? 12 : full ? 18 : 14) * dp;
        float cap = (compact ? 14 : full ? 20 : 16) * dp;
        float head = full ? 96 * dp : 0;   // scheda «Consumi»: riga in alto con adesso e media
        // riquadri dei totali: nella figura dell'auto e nella scheda, se c'è posto (nel pannello Media no)
        float boxes = (compact || full) && getHeight() - head > 170 * dp ? (full ? 70 : 56) * dp : 0;
        float left = 6 * dp, right = getWidth() - (full ? 56 : 40) * dp, top = 10 * dp + head, bottom = getHeight() - boxes - cap - 12 * dp;
        if (full) {
            float now = ConsumptionLog.now(), avg0 = average();
            p.setStyle(Paint.Style.FILL);
            p.setColor(t.sub);
            p.setTextSize(20 * dp);
            cv.drawText(L.s(R.string.chart_now), left, 26 * dp, p);
            cv.drawText(L.s(trip ? R.string.chart_trip : R.string.chart_avg), getWidth() / 2f, 26 * dp, p);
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
        int use = t.day ? DAY_USE : USE;
        side(cv, use, withAlpha(use, t.day ? 0x55 : 0x30), 0, zero, dp);
        side(cv, t.battery, withAlpha(t.battery, 0x30), zero, bottom, dp);
        paintAcc(cv, top, zero, dp);

        // linea dello zero in evidenza
        p.setStyle(Paint.Style.FILL);
        p.setColor(t.text);
        cv.drawRect(left, zero - 1.5f * dp, right, zero + 1.5f * dp, p);

        float avg = average();
        if (!Float.isNaN(avg)) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f * dp);
            p.setColor(t.text);
            p.setPathEffect(new DashPathEffect(new float[]{8 * dp, 6 * dp}, 0));
            // drawPath e non drawLine: sulla tela accelerata drawLine ignora il tratteggio
            dashed.reset();
            dashed.moveTo(left, ConsumptionMath.y(avg, top, bottom));
            dashed.lineTo(right, ConsumptionMath.y(avg, top, bottom));
            cv.drawPath(dashed, p);
            p.setPathEffect(null);
        }
        String av = Float.isNaN(avg) ? "—" : String.format(L.locale(), "%.1f", avg);
        p.setStyle(Paint.Style.FILL);
        p.setColor(t.sub);
        p.setTextSize(cap);
        if (!full) {   // nella scheda la media è in alto
            String s = trip ? L.f(R.string.chart_caption_trip, String.format(L.locale(), "%.1f", TripLog.totalKm()), av)
                    : L.f(R.string.chart_caption, av);
            cv.drawText(s, left, getHeight() - boxes - 6 * dp, p);
        }
        if (boxes > 0) boxes(cv, boxes, dp);
        if (isShown()) postInvalidateDelayed(REDRAW_MS);
    }

    private float average() {
        return trip ? TripLog.average() : ConsumptionLog.average();
    }

    /** Clima e accessori in blu sopra lo zero: consumano sempre, anche mentre si recupera. */
    private void paintAcc(Canvas cv, float top, float zero, float dp) {
        if (accLine.isEmpty()) return;
        cv.save();
        cv.clipRect(0, top - 2 * dp, getWidth(), zero);
        p.setStyle(Paint.Style.FILL);
        p.setColor(ACC);
        cv.drawPath(accArea, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * dp);
        p.setColor(t.day ? DAY_ACC : ACC_LINE);
        cv.drawPath(accLine, p);
        cv.restore();
    }

    /** Totale, clima e recuperati, con gli stessi colori del grafico. */
    private void boxes(Canvas cv, float h, float dp) {
        float[] v = trip ? new float[]{TripLog.totalKwh(), TripLog.totalAcc(), TripLog.totalRegen()}
                : new float[]{ConsumptionLog.totalKwh(), ConsumptionLog.totalAcc(), ConsumptionLog.totalRegen()};
        int[] names = {R.string.chart_total, R.string.chart_acc, R.string.chart_regen};
        int[] colors = {t.day ? DAY_USE : USE, t.day ? DAY_ACC : ACC_TEXT, t.battery};
        float gap = 6 * dp, w = (getWidth() - 2 * gap) / 3, y = getHeight() - h + 2 * dp;
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 3; i++) {
            float x = i * (w + gap), mid = x + w / 2;
            p.setColor(t.chip);
            cv.drawRoundRect(x, y, x + w, getHeight() - 2 * dp, 10 * dp, 10 * dp, p);
            p.setColor(t.sub);
            fit(L.s(names[i]), w - 8 * dp, 13 * dp);
            cv.drawText(L.s(names[i]), mid, y + h * 0.33f, p);
            String s = Float.isNaN(v[i]) ? "--" : (i == 1 ? "≈ " : "") + String.format(L.locale(), v[i] < 10 ? "%.2f kWh" : "%.1f kWh", v[i]);   // ≈: clima stimato
            p.setColor(colors[i]);
            p.setFakeBoldText(true);
            fit(s, w - 8 * dp, 19 * dp);
            cv.drawText(s, mid, y + h * 0.75f, p);
            p.setFakeBoldText(false);
        }
        p.setTextAlign(Paint.Align.LEFT);
    }

    /** Dimensione del testo, ridotta se non sta nella larghezza. */
    private void fit(String s, float width, float size) {
        p.setTextSize(size);
        float m = p.measureText(s);
        if (m > width) p.setTextSize(size * width / m);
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

    /** Curve morbide (cubiche con tangenti orizzontali, come nella PR); ogni tratto si chiude sullo zero. */
    private void build(float left, float right, float top, float bottom, float zero) {
        int n = trip ? TripLog.count() : ConsumptionLog.count();
        // il viaggio occupa tutta la larghezza; i 10 minuti avanzano da destra
        float step = (right - left) / (trip ? Math.max(n - 1, 29) : ConsumptionLog.POINTS - 1);
        curve(false, line, area, n, right, step, top, bottom, zero);
        curve(true, accLine, accArea, n, right, step, top, bottom, zero);
    }

    private void curve(boolean acc, Path l, Path f, int n, float right, float step, float top, float bottom, float zero) {
        l.reset();
        f.reset();
        float px = 0, py = 0;
        boolean drawing = false;
        for (int i = 0; i < n; i++) {
            float v = acc ? (trip ? TripLog.accValue(i) : ConsumptionLog.accValue(i))
                    : (trip ? TripLog.value(i) : ConsumptionLog.value(i));
            if (Float.isNaN(v)) {
                if (drawing) f.lineTo(px, zero);
                drawing = false;
                continue;
            }
            float x = right - (n - 1 - i) * step, yy = ConsumptionMath.y(v, top, bottom);
            if (drawing) {
                l.cubicTo(px + step / 2, py, x - step / 2, yy, x, yy);
                f.cubicTo(px + step / 2, py, x - step / 2, yy, x, yy);
            } else {
                l.moveTo(x, yy);
                f.moveTo(x, zero);
                f.lineTo(x, yy);
            }
            drawing = true;
            px = x;
            py = yy;
        }
        if (drawing) f.lineTo(px, zero);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
