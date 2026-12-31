// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import com.mg4.launcher.R;

/**
 * La MG4 disegnata dal render 3D (1.0.4): la stessa auto, nella stessa posa e con gli stessi colori del primo
 * fotogramma dell'animazione di ricarica, così il passaggio immagine ferma → animazione non si vede.
 * <ul>
 *   <li>1.4.4: un'immagine per colore e cerchio (car_&lt;colore&gt;_&lt;cerchio&gt;.webp, 958×368: riquadro 958×360 + 8
 *       righe sotto per l'ombra), con il cerchio già nel render, vetri trasparenti e ombra a terra; si carica solo
 *       quella in uso. Nessun cerchio disegnato sopra.</li>
 *   <li>Tetto nero opzionale: car_roof.webp (ombreggiatura del tetto in grigio + maschera), moltiplicato per 1A1B1E.</li>
 *   <li>Fari accesi: car_lights.webp (fari e fanali accesi presi dal render di notte) più il fascio morbido davanti.</li>
 * </ul>
 * Geometria: il riquadro 958×360 corrisponde ai pixel (177, 12)–(1135, 372) dei fotogrammi delle clip (1312×400),
 * quindi i centri ruota sono quelli delle clip (358 e 973, y 288) meno lo scostamento.
 */
public final class CarView extends View {
    /**
     * 1.4.4: immagini per colore (righe, ordine di {@link Prefs#CAR_COLORS}) e cerchio (colonne, ordine di
     * {@link Prefs#WHEEL_RES}: nero16, aero17, luxury18, xpower18).
     */
    private static final int[][] BODY_RES = {
            {R.drawable.car_arctic_white_nero16, R.drawable.car_arctic_white_aero17, R.drawable.car_arctic_white_luxury18, R.drawable.car_arctic_white_xpower18},
            {R.drawable.car_black_pearl_nero16, R.drawable.car_black_pearl_aero17, R.drawable.car_black_pearl_luxury18, R.drawable.car_black_pearl_xpower18},
            {R.drawable.car_camden_grey_nero16, R.drawable.car_camden_grey_aero17, R.drawable.car_camden_grey_luxury18, R.drawable.car_camden_grey_xpower18},
            {R.drawable.car_cosmic_silver_nero16, R.drawable.car_cosmic_silver_aero17, R.drawable.car_cosmic_silver_luxury18, R.drawable.car_cosmic_silver_xpower18},
            {R.drawable.car_ealing_green_nero16, R.drawable.car_ealing_green_aero17, R.drawable.car_ealing_green_luxury18, R.drawable.car_ealing_green_xpower18},
            {R.drawable.car_piccadilly_blue_nero16, R.drawable.car_piccadilly_blue_aero17, R.drawable.car_piccadilly_blue_luxury18, R.drawable.car_piccadilly_blue_xpower18},
            {R.drawable.car_dynamic_red_nero16, R.drawable.car_dynamic_red_aero17, R.drawable.car_dynamic_red_luxury18, R.drawable.car_dynamic_red_xpower18},
            {R.drawable.car_volcano_orange_nero16, R.drawable.car_volcano_orange_aero17, R.drawable.car_volcano_orange_luxury18, R.drawable.car_volcano_orange_xpower18}};
    /** Nomi dei cerchi nei file (ordine di {@link Prefs#WHEEL_RES}). */
    public static final String[] WHEEL_KEYS = {"nero16", "aero17", "luxury18", "xpower18"};
    private static Bitmap body, roof, lightsBmp;
    /** Immagine in memoria: colore * 4 + cerchio (-1 nessuna). */
    private static int bodyIdx = -1;
    private static String lastImageLog = "";

    /** Nome dell'immagine (per log e controllo): car_&lt;colore&gt;_&lt;cerchio&gt;. */
    public static String imageName(int color, int wheel) {
        int c = Math.max(0, Math.min(Prefs.CAR_COLORS.length - 1, color));
        int w = Math.max(0, Math.min(WHEEL_KEYS.length - 1, wheel));
        return "car_" + Prefs.CAR_COLORS[c].toLowerCase(java.util.Locale.ROOT).replace(' ', '_') + "_" + WHEEL_KEYS[w];
    }

    /** Ultima immagine caricata ("" nessuna), per il Controllo funzioni. */
    public static synchronized String loadedImage() {
        return bodyIdx < 0 ? "" : imageName(bodyIdx / 4, bodyIdx % 4);
    }

    private final Paint roofLayer = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint plain = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint floor = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private boolean blackRoof;
    private int glow;
    private int color = 5;
    /** Cerchi (indice di {@link Prefs#WHEEL_RES}): sceglie l'immagine, il cerchio è già nel render. */
    private int wheel = Prefs.WHEEL_PHOTO;
    /** Riquadro di riferimento (px dell'immagine) e centri dei cerchi (servono all'animazione di ricarica). */
    private static final float PHOTO_W = 958, PHOTO_H = 360;
    private static final float[][] WHEEL_CENTERS = {{181f, 276f}, {796f, 276f}};
    /** Fari accesi (anabbaglianti o posizione) disegnati sull'auto. */
    private boolean lights;
    private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /**
     * 1.3.5 (issue SWI69 #10, come la SWI69 0.6.5, «Luci e gomme» accesa): fari distinti (0 spenti, 1 posizione,
     * 2 anabbaglianti, 3 abbaglianti; -1 = come prima, solo {@link #setLights}) e frecce (leva 0 spenta, 1 sinistra,
     * 2 destra, 3 quattro frecce). Il lampeggio è disegnato dal launcher a 1 Hz (500 ms acceso, 500 ms spento): la leva
     * non dice la fase della lampada, e 60 lampeggi al minuto è il minimo di legge, quindi mai più veloce del vero.
     * Si ridisegna solo con la vista sullo schermo: con la home dietro o lo schermo spento il giro si ferma.
     */
    private int beamLevel = -1, lever;
    private boolean blinkOn;
    private final Paint turnPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path arrow = new android.graphics.Path();
    private static final long BLINK_MS = 500;
    private final Runnable blink = new Runnable() {
        @Override
        public void run() {
            if (lever <= 0 || !isShown() || getWindowVisibility() != VISIBLE) {
                blinkOn = false;
                return;
            }
            blinkOn = !blinkOn;
            invalidate();
            postDelayed(this, BLINK_MS);
        }
    };

    /** 1.4.1 (punto 8c): tema delle feste: neve sul tetto e velo bianco sotto le ruote. */
    private boolean festive;
    private static float[] roofTop;
    private static int roofFor = -1;
    private final Paint snowPaint = new Paint(Paint.ANTI_ALIAS_FLAG), veilPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path snowPath = new android.graphics.Path();

    /** 1.4.2 (punto 4): Pasqua, erba bassa sotto l'auto. */
    private boolean grass;
    private final Paint grassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public void setGrass(boolean on) {
        if (on == grass) return;
        grass = on;
        invalidate();
    }

    public void setFestive(boolean on) {
        if (on == festive) return;
        festive = on;
        invalidate();
    }

    /**
     * Profilo alto dell'auto dall'immagine (prima riga non trasparente per colonna, in px della foto), calcolato una volta
     * per colore. -1 = colonna vuota.
     */
    private static synchronized float[] roof(Bitmap b, int idx) {
        if (roofTop != null && roofFor == idx) return roofTop;
        int w = b.getWidth(), h = b.getHeight();
        float[] top = new float[w];
        int[] col = new int[h];
        for (int x = 0; x < w; x++) {
            b.getPixels(col, 0, 1, x, 0, 1, h);
            top[x] = -1;
            for (int y = 0; y < h; y++) if ((col[y] >>> 24) > 160) {
                top[x] = y;
                break;
            }
        }
        roofTop = top;
        roofFor = idx;
        return top;
    }

    /** Neve sul tetto: le colonne vicine al punto più alto (la linea del tetto), con lo spessore che cala ai bordi. */
    private void drawRoofSnow(Canvas c, float s, float left, float top) {
        float[] rt = roof(body, bodyIdx);
        float min = Float.MAX_VALUE;
        for (float v : rt) if (v >= 0 && v < min) min = v;
        if (min == Float.MAX_VALUE) return;
        float lim = min + PHOTO_H * 0.07f;
        int a = -1, z = -1;
        for (int x = 0; x < rt.length; x++) if (rt[x] >= 0 && rt[x] <= lim) {
            if (a < 0) a = x;
            z = x;
        }
        if (a < 0 || z - a < 20) return;
        snowPath.reset();
        float th = 11;   // spessore al centro, in px della foto
        int step = Math.max(1, (z - a) / 120);
        snowPath.moveTo(left + a * s, top + rt[a] * s);
        for (int x = a; x <= z; x += step) {
            float u = (x - a) / (float) (z - a);
            float k = (float) Math.sin(Math.PI * u);   // più spessa al centro
            float bump = (float) Math.sin(x * 0.21) * 0.25f + 1;
            snowPath.lineTo(left + x * s, top + (rt[x] - th * k * bump) * s);
        }
        for (int x = z; x >= a; x -= step) snowPath.lineTo(left + x * s, top + (rt[x] + 1) * s);
        snowPath.close();
        snowPaint.setColor(0xFFF7FAFD);
        snowPaint.setShadowLayer(3 * s + 1, 0, 1, 0x40000000);
        c.drawPath(snowPath, snowPaint);
    }

    public CarView(Context c) {
        super(c);
        roofLayer.setColorFilter(new PorterDuffColorFilter(0xFF1A1B1E, PorterDuff.Mode.MULTIPLY));
    }

    private static Bitmap decode(Context c, int res) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        return BitmapFactory.decodeResource(c.getResources(), res, o);
    }

    /** Immagine del colore e del cerchio scelti (una sola in memoria, condivisa tra le CarView). */
    private static synchronized void load(Context c, int color, int wheel) {
        if (roof == null) roof = decode(c, R.drawable.car_roof);
        if (lightsBmp == null) lightsBmp = decode(c, R.drawable.car_lights);
        int w = Math.max(0, Math.min(WHEEL_KEYS.length - 1, wheel));
        int idx = color * 4 + w;
        if (body != null && bodyIdx == idx) return;
        Bitmap b = decode(c, BODY_RES[color][w]);
        String name = imageName(color, w);
        String log = name + (b != null ? " · caricata " + b.getWidth() + "×" + b.getHeight() : " · mancante");
        if (!log.equals(lastImageLog)) {
            lastImageLog = log;
            com.mg4.launcher.svc.Diag.put("auto.immagine", log);
        }
        if (b == null) return;   // si tiene quella di prima
        body = b;
        bodyIdx = idx;
        roofTop = null;   // profilo del tetto (neve) da ricalcolare
    }

    public void setLook(int bodyColor, boolean blackRoof, int wheel, Theme t) {
        if (wheel != this.wheel) {
            this.wheel = wheel;
            invalidate();   // 1.4.4: cerchio cambiato = immagine nuova subito
        }
        setLook(bodyColor, blackRoof, t);
    }

    /** bodyColor = uno dei {@link Prefs#CAR_COLOR_VALUES}: sceglie l'immagine di quel colore. */
    public void setLook(int bodyColor, boolean blackRoof, Theme t) {
        int idx = 0;
        for (int i = 0; i < Prefs.CAR_COLOR_VALUES.length; i++) if (Prefs.CAR_COLOR_VALUES[i] == bodyColor) idx = i;
        color = Math.min(idx, BODY_RES.length - 1);
        this.blackRoof = blackRoof;
        glow = t.glow;
        floor.setShader(null);
        invalidate();
    }

    /** Fari accesi sull'auto disegnata; se lo stato non si legge l'auto resta com'è (false). */
    public void setLights(boolean on) {
        if (on == lights) return;
        lights = on;
        invalidate();
    }

    /** 2.0.2 (punto 3b): luce di stop sulla figura (effetto estetico, in recupero). */
    private boolean brake;
    private final Paint brakePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public void setBrake(boolean on) {
        if (on == brake) return;
        brake = on;
        invalidate();
    }

    public boolean brakeShown() {
        return brake;
    }

    public int beamShown() {
        return beamLevel;
    }

    public int leverShown() {
        return lever;
    }

    public boolean lightsShown() {
        return lights;
    }

    /** 1.3.5: fari e frecce per la figura con «Luci e gomme» accesa; beam -1 torna al disegno di prima. */
    public void setFigure(int beam, int leverNow) {
        int lv = leverNow < 0 ? 0 : leverNow;
        if (beam == beamLevel && lv == lever) return;
        beamLevel = beam;
        boolean was = lever > 0;
        lever = lv;
        if (lever > 0 && !was) {
            removeCallbacks(blink);
            blinkOn = true;
            postDelayed(blink, BLINK_MS);
        } else if (lever == 0) {
            removeCallbacks(blink);
            blinkOn = false;
        }
        invalidate();
    }

    @Override
    protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        removeCallbacks(blink);
        if (v == VISIBLE && lever > 0) {
            blinkOn = true;
            postDelayed(blink, BLINK_MS);
        } else {
            blinkOn = false;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(blink);
        super.onDetachedFromWindow();
    }

    // ---- geometria: serve anche all'animazione di ricarica (stesso riquadro, stessi centri ruota) --

    /** Scala del riquadro in una vista w×h (stessa formula di onDraw). */
    public static float photoScale(int w, int h) {
        return Math.min(w / PHOTO_W, (h * 0.9f) / PHOTO_H);
    }

    /** Centro della ruota anteriore (a sinistra) in px della vista w×h. */
    public static float[] wheelCenter(int w, int h) {
        float s = photoScale(w, h);
        float dw = PHOTO_W * s, dh = PHOTO_H * s;
        float left = (w - dw) / 2f, top = (h - dh) / 2f - h * 0.02f;
        return new float[]{left + WHEEL_CENTERS[0][0] * s, top + WHEEL_CENTERS[0][1] * s};
    }

    /** Distanza tra i centri delle ruote (px dell'immagine). */
    public static float wheelDistance() {
        return WHEEL_CENTERS[1][0] - WHEEL_CENTERS[0][0];
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        load(getContext(), color, wheel);
        if (body == null) return;
        float s = photoScale(w, h);
        if (!Festive.okSize(s)) return;   // 2.0.3: scala non valida = aloni con raggio 0 (RadialGradient chiude il launcher)
        float dw = PHOTO_W * s, dh = PHOTO_H * s;
        float left = (w - dw) / 2f, top = (h - dh) / 2f - h * 0.02f;
        // l'immagine ha 8 righe in più sotto il riquadro (ombra a terra)
        dst.set(left, top, left + dw, top + body.getHeight() * s);

        // alone sul "pavimento" come nelle clip (l'ombra sotto l'auto è già nel render)
        float cy = top + dh - dh * 0.035f;
        if (floor.getShader() == null) {
            floor.setShader(new RadialGradient(w / 2f, cy, dw * 0.55f, glow, glow & 0x00FFFFFF, Shader.TileMode.CLAMP));
        }
        c.save();
        c.scale(1f, 0.09f, w / 2f, cy);
        c.drawCircle(w / 2f, cy, dw * 0.55f, floor);
        c.restore();

        if (festive) {
            // 1.4.1 (punto 8c): velo bianco sotto le ruote, sopra l'alone
            veilPaint.setShader(new RadialGradient(w / 2f, cy, dw * 0.5f, 0x99FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.save();
            c.scale(1f, 0.07f, w / 2f, cy);
            c.drawCircle(w / 2f, cy, dw * 0.5f, veilPaint);
            c.restore();
        }
        c.drawBitmap(body, null, dst, plain);
        if (blackRoof && roof != null) c.drawBitmap(roof, null, dst, roofLayer);
        if (festive) drawRoofSnow(c, s, left, top);
        if (grass) drawGrass(c, w, cy, dw, dh);
        if (beamLevel >= 0) {
            // 1.3.5: posizione = solo fari e fanali, anabbaglianti = più il fascio, abbaglianti = fascio più lungo
            if (beamLevel >= 1 && lightsBmp != null) c.drawBitmap(lightsBmp, null, dst, plain);
            if (beamLevel >= 2) drawBeam(c, s, left, top, beamLevel == 3);
        } else if (lights) {
            drawLights(c, s, left, top);
        }
        if (brake) drawBrake(c, s, left, top);
        if (lever > 0 && blinkOn) drawTurn(c, s, left, top);
    }

    /** 2.0.2: alone rosso sul fanale posteriore (coda a destra, dove c'è anche la freccia posteriore). */
    private void drawBrake(Canvas c, float s, float left, float top) {
        float x = left + 900 * s, y = top + 110 * s, r = 46 * s;
        int red = Confirm.DANGER & 0x00FFFFFF;
        brakePaint.setShader(new RadialGradient(x, y, r, new int[]{0xF0000000 | red, 0x70000000 | red, red}, new float[]{0f, 0.4f, 1f},
                Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, brakePaint);
        brakePaint.setShader(null);
    }

    /** 1.4.2 (punto 4): fili d'erba corti lungo il pavimento, davanti alla base delle ruote. */
    private void drawGrass(Canvas c, float w, float cy, float dw, float dh) {
        grassPaint.setColor(com.mg4.launcher.ui.Festive.GRASS);
        grassPaint.setStyle(Paint.Style.STROKE);
        grassPaint.setStrokeCap(Paint.Cap.ROUND);
        grassPaint.setStrokeWidth(Math.max(1f, dh * 0.006f));
        float x0 = w / 2f - dw * 0.48f, x1 = w / 2f + dw * 0.48f, step = Math.max(2f, dw * 0.007f), hMax = dh * 0.045f;
        int k = 0;
        for (float x = x0; x <= x1; x += step, k++) {
            float hh = hMax * (0.55f + 0.45f * (float) Math.abs(Math.sin(k * 1.7)));
            float lean = (k % 3 - 1) * step * 0.8f;
            c.drawLine(x, cy + dh * 0.01f, x + lean, cy + dh * 0.01f - hh, grassPaint);
        }
        grassPaint.setStyle(Paint.Style.FILL);
    }

    /** 1.3.5: fascio davanti al faro; abbaglianti più lungo e più chiaro. */
    private void drawBeam(Canvas c, float s, float left, float top, boolean high) {
        float fx = left + 73 * s, fy = top + 171 * s;
        float r = (high ? 300 : 188) * s, cx = fx - (high ? 90 : 50) * s;
        int a0 = high ? 0x88 : 0x66, a1 = high ? 0x33 : 0x22;
        beamPaint.setShader(new RadialGradient(cx, fy + 8 * s, r, new int[]{(a0 << 24) | 0xFFF6D8, (a1 << 24) | 0xFFF6D8, 0x00FFF6D8},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.save();
        c.scale(1f, high ? 0.32f : 0.38f, cx, fy + 8 * s);
        c.drawCircle(cx, fy + 8 * s, r, beamPaint);
        c.restore();
    }

    /** 1.3.5: freccia accesa: luce ambra sul faro e sul fanale e una freccia sopra l'auto dal lato della leva. */
    private void drawTurn(Canvas c, float s, float left, float top) {
        int amber = 0xFFFFB020;
        float[][] lamps = {{44f, 176f}, {905f, 104f}};
        for (float[] l : lamps) {
            float x = left + l[0] * s, y = top + l[1] * s, r = 38 * s;
            turnPaint.setShader(new RadialGradient(x, y, r, new int[]{0xEEFFB020, 0x66FFB020, 0x00FFB020}, new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, turnPaint);
        }
        turnPaint.setShader(null);
        turnPaint.setColor(amber);
        float y = top + 20 * s, h = 26 * s, w = 22 * s;
        if (lever == 1 || lever == 3) arrowAt(c, left + 150 * s, y, -1, w, h);   // sinistra: punta a sinistra (verso il muso)
        if (lever == 2 || lever == 3) arrowAt(c, left + 925 * s, y, 1, w, h);
    }

    /** Triangolo centrato in (x, y), largo w e alto h, con la punta verso dir (-1 sinistra, 1 destra). */
    private void arrowAt(Canvas c, float x, float y, int dir, float w, float h) {
        float tip = x + dir * w / 2f, back = x - dir * w / 2f;
        arrow.reset();
        arrow.moveTo(back, y - h / 2f);
        arrow.lineTo(back, y + h / 2f);
        arrow.lineTo(tip, y);
        arrow.close();
        c.drawPath(arrow, turnPaint);
    }

    /** Fari e fanali accesi dal render di notte, più un fascio morbido davanti al faro (muso a sinistra). */
    private void drawLights(Canvas c, float s, float left, float top) {
        float fx = left + 73 * s, fy = top + 171 * s;
        beamPaint.setShader(new RadialGradient(fx - 50 * s, fy + 8 * s, 188 * s, new int[]{0x66FFF6D8, 0x22FFF6D8, 0x00FFF6D8},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.save();
        c.scale(1f, 0.38f, fx - 50 * s, fy + 8 * s);
        c.drawCircle(fx - 50 * s, fy + 8 * s, 188 * s, beamPaint);
        c.restore();
        if (lightsBmp != null) c.drawBitmap(lightsBmp, null, dst, plain);
    }
}
