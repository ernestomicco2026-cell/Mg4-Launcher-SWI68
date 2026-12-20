// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import com.mg4.launcher.svc.Weather;

/**
 * 1.3.0 (punto 4): le 11 icone del meteo, disegnate come nelle immagini di riferimento (meteo-icone-giorno/notte.png),
 * su una griglia di 48 unità. Colori SOLO dal gruppo {@link Theme.Meteo} (eccezione alla palette decisa da Ernesto).
 */
public final class WeatherIcon extends Drawable {
    private final int kind;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);

    public WeatherIcon(int kind) {
        this.kind = kind;
        fill.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    public int kind() {
        return kind;
    }

    @Override
    public void draw(Canvas cv) {
        android.graphics.Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 48f;
        cv.save();
        cv.translate(b.left + (b.width() - 48 * s) / 2f, b.top + (b.height() - 48 * s) / 2f);
        cv.scale(s, s);
        line.setStrokeWidth(3.2f);
        switch (kind) {
            case Weather.CLEAR: sun(cv, 24, 24, 8, 12.5f, 17); break;
            case Weather.CLEAR_NIGHT: moon(cv); break;
            case Weather.PARTLY:
                sun(cv, 17, 16, 5.5f, 8.5f, 12);
                cloud(cv, 4, 6, 0.86f, Theme.Meteo.CLOUD);
                break;
            case Weather.CLOUDY: cloud(cv, 0, 0, 1f, Theme.Meteo.CLOUD); break;
            case Weather.RAIN:
                cloud(cv, 0, -7, 1f, Theme.Meteo.CLOUD);
                line.setColor(Theme.Meteo.RAIN);
                for (int i = 0; i < 3; i++) cv.drawLine(17 + i * 7, 36, 15 + i * 7, 42, line);
                break;
            case Weather.STORM:
                cloud(cv, 0, -7, 1f, Theme.Meteo.CLOUD_DARK);
                fill.setColor(Theme.Meteo.SUN);
                Path bolt = new Path();
                bolt.moveTo(25, 28);
                bolt.lineTo(19, 37);
                bolt.lineTo(24, 37);
                bolt.lineTo(21, 45);
                bolt.lineTo(29, 34);
                bolt.lineTo(24, 34);
                bolt.lineTo(27, 28);
                bolt.close();
                cv.drawPath(bolt, fill);
                break;
            case Weather.SNOW:
                cloud(cv, 0, -7, 1f, Theme.Meteo.CLOUD);
                line.setColor(Theme.Meteo.SNOW);
                plus(cv, 18, 39);
                plus(cv, 30, 39);
                break;
            case Weather.FOG:
                line.setColor(Theme.Meteo.FOG);
                cv.drawLine(9, 15, 39, 15, line);
                cv.drawLine(6, 22, 42, 22, line);
                cv.drawLine(9, 29, 39, 29, line);
                cv.drawLine(13, 36, 35, 36, line);
                break;
            case Weather.WIND: wind(cv); break;
            case Weather.FROST: flake(cv); break;
            case Weather.HOT: thermometer(cv); break;
            default:
                break;
        }
        cv.restore();
    }

    private void sun(Canvas cv, float cx, float cy, float r, float r1, float r2) {
        fill.setColor(Theme.Meteo.SUN);
        line.setColor(Theme.Meteo.SUN);
        cv.drawCircle(cx, cy, r, fill);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i;
            cv.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, cx + (float) Math.cos(a) * r2,
                    cy + (float) Math.sin(a) * r2, line);
        }
    }

    private void moon(Canvas cv) {
        Path a = new Path(), b = new Path();
        a.addCircle(23, 25, 14, Path.Direction.CW);
        b.addCircle(31, 17, 11.5f, Path.Direction.CW);
        a.op(b, Path.Op.DIFFERENCE);
        fill.setColor(Theme.Meteo.MOON);
        cv.drawPath(a, fill);
    }

    /** Nuvola: base arrotondata più due "gobbe", spostata di (dx, dy) e scalata. */
    private void cloud(Canvas cv, float dx, float dy, float k, int color) {
        Path p = new Path(), q = new Path();
        p.addRoundRect(new RectF(7, 25, 41, 38), 6.5f, 6.5f, Path.Direction.CW);
        q.addCircle(17, 26, 8, Path.Direction.CW);
        p.op(q, Path.Op.UNION);
        q.reset();
        q.addCircle(28, 22, 10.5f, Path.Direction.CW);
        p.op(q, Path.Op.UNION);
        cv.save();
        cv.translate(24 + dx, 31 + dy);
        cv.scale(k, k);
        cv.translate(-24, -31);
        fill.setColor(color);
        cv.drawPath(p, fill);
        cv.restore();
    }

    private void plus(Canvas cv, float x, float y) {
        cv.drawLine(x - 3.5f, y, x + 3.5f, y, line);
        cv.drawLine(x, y - 3.5f, x, y + 3.5f, line);
    }

    private void wind(Canvas cv) {
        line.setColor(Theme.Meteo.WIND);
        Path p = new Path();
        p.moveTo(6, 17);
        p.lineTo(30, 17);
        p.cubicTo(36, 17, 36, 9, 31, 9);
        cv.drawPath(p, line);
        p.reset();
        p.moveTo(6, 25);
        p.lineTo(36, 25);
        p.cubicTo(43, 25, 43, 35, 37, 35);
        cv.drawPath(p, line);
        cv.drawLine(6, 32, 24, 32, line);
    }

    private void flake(Canvas cv) {
        line.setColor(Theme.Meteo.FROST);
        for (int i = 0; i < 3; i++) {
            double a = Math.PI / 2 + Math.PI / 3 * i;
            float x = (float) Math.cos(a) * 17, y = (float) Math.sin(a) * 17;
            cv.drawLine(24 - x, 24 - y, 24 + x, 24 + y, line);
        }
        // punte a V in cima e in fondo, come nell'immagine
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            float yy = 24 + sgn * 17, yt = yy - sgn * 5;
            cv.drawLine(24, yy, 19.5f, yt, line);
            cv.drawLine(24, yy, 28.5f, yt, line);
        }
    }

    private void thermometer(Canvas cv) {
        line.setColor(Theme.Meteo.HOT);
        fill.setColor(Theme.Meteo.HOT);
        RectF stem = new RectF(19.5f, 4, 28.5f, 32);
        cv.drawRoundRect(stem, 4.5f, 4.5f, line);
        cv.drawCircle(24, 36, 8, fill);
        cv.drawRect(22.4f, 16, 25.6f, 34, fill);
    }

    @Override
    public void setAlpha(int a) {
        fill.setAlpha(a);
        line.setAlpha(a);
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getIntrinsicWidth() {
        return 48;
    }

    @Override
    public int getIntrinsicHeight() {
        return 48;
    }
}
