package com.mg4.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;

import com.mg4.launcher.svc.Diag;

/**
 * 1.4.1 (punto 8, decisione di Ernesto dell'11/12): «Tema delle feste».
 * <ul>
 * <li>scelta in Impostazioni → Aspetto e lingua: Automatico (di serie) / Acceso / Spento, più «Neve che scende» (acceso
 * di serie, visibile solo con il tema attivo);</li>
 * <li>Automatico: dall'8 dicembre al 6 gennaio compreso, ogni anno (date fisse, anno corrente). Con l'orologio dell'auto
 * non ancora a posto (anno prima del 2026) non decide niente: tema spento finché l'ora non è giusta;</li>
 * <li>decorazioni disegnate qui, sopra la home già disegnata (HomeView.dispatchDraw): lucine sul bordo alto dei due
 * pannelli, neve che scende (al massimo 120 fiocchi, 30 fotogrammi al secondo, ferma fuori dalla home, in marcia oltre
 * 5 km/h, in chiamata e in retromarcia), due fiocchi sulla barra in basso. Le altre (neve sul tetto, alberello, barra a
 * righe, bordo dorato, «Buone feste») stanno nei loro elementi.</li>
 * </ul>
 * Colori nuovi ammessi solo qui: rosso D63031, verde 2EA05A, oro F0C450 (come le icone del meteo) e l'azzurro della
 * palette. Mai sopra numeri, avvisi, spie, riquadro mappe con CarPlay/AA o navigatore, telecamere.
 */
public final class Festive {
    public static final int RED = 0xFFD63031, GREEN = 0xFF2EA05A, GOLD = 0xFFF0C450, BLUE = 0xFF4FB3FF;
    public static final String AUTO = "automatico", ON = "acceso", OFF = "spento";
    /** Fiocchi al massimo, e passo dell'animazione (30 fotogrammi al secondo). */
    static final int MAX_FLAKES = 120;
    static final long FRAME_MS = 33;
    /** Oltre questa velocità la neve si ferma (per non distrarre e non pesare). */
    static final float STOP_KMH = 5f;

    private Festive() {}

    /** Il tema è nel suo periodo (8 dicembre – 6 gennaio compresi). */
    public static boolean inSeason(int month, int day) {
        // month: 1 = gennaio … 12 = dicembre
        return month == 12 && day >= 8 || month == 1 && day <= 6;
    }

    /** Tema attivo adesso, con la scelta e la data date (per le prove). null = non si decide (orologio non a posto). */
    public static Boolean activeAt(String mode, java.util.Calendar now) {
        if (ON.equals(mode)) return Boolean.TRUE;
        if (OFF.equals(mode)) return Boolean.FALSE;
        if (now.get(java.util.Calendar.YEAR) < 2026) return null;
        return inSeason(now.get(java.util.Calendar.MONTH) + 1, now.get(java.util.Calendar.DAY_OF_MONTH));
    }

    private static String lastLog = "";

    /** Tema attivo adesso (scrive tema.feste quando cambia). */
    public static boolean active(Context c, Prefs p) {
        Boolean a = activeAt(p.holidayTheme(), java.util.Calendar.getInstance());
        boolean on = Boolean.TRUE.equals(a);
        String line = p.holidayTheme() + " · attivo " + (on ? "sì" : "no") + (a == null ? " (orologio dell'auto non ancora a posto)" : "")
                + " · neve " + (on && p.holidaySnow() ? "sì" : "no");
        if (!line.equals(lastLog)) {
            lastLog = line;
            Diag.put("tema.feste", line);
        }
        return on;
    }

    /** verifica.temaFeste: {ok, testo}. */
    public static Object[] check(Context c) {
        Prefs p = new Prefs(c);
        java.util.Calendar now = java.util.Calendar.getInstance();
        Boolean want = activeAt(p.holidayTheme(), now);
        boolean on = active(c, p);
        String date = String.format(java.util.Locale.ROOT, "%02d/%02d/%d", now.get(java.util.Calendar.DAY_OF_MONTH),
                now.get(java.util.Calendar.MONTH) + 1, now.get(java.util.Calendar.YEAR));
        boolean shown = HomeView.festiveShown();
        String txt = "data " + date + " · scelta " + p.holidayTheme() + " · attivo " + (on ? "sì" : "no") + " (previsto "
                + (want == null ? "non deciso: orologio non a posto" : want ? "sì" : "no") + ") · home " + (shown ? "con il tema" : "senza il tema")
                + " · neve " + (on && p.holidaySnow() ? "sì" : "no");
        boolean ok = (want == null ? !on : want == on) && (HomeView.homeBuilt() ? shown == on : true);
        return new Object[]{ok, txt};
    }

    /** Bordo dorato (in primo piano) per il pulsante della sorgente attiva e il play. */
    public static GradientDrawable goldRing(Context c, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0);
        g.setCornerRadius(radiusPx);
        g.setStroke(Math.max(2, Ui.dp(c, 3)), GOLD);
        return g;
    }

    /** Alberello disegnato (verde, palline rosse e oro, stella oro), per accanto alla temperatura esterna. */
    static android.view.View tree(Context c) {
        return new android.view.View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();

            @Override
            protected void onDraw(Canvas cv) {
                float w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                float cx = w / 2f;
                p.setColor(0xFF7A4A2A);
                cv.drawRect(cx - w * 0.09f, h * 0.84f, cx + w * 0.09f, h, p);   // tronco
                p.setColor(GREEN);
                for (int i = 0; i < 3; i++) {   // tre piani
                    float top = h * (0.12f + i * 0.22f), bot = h * (0.42f + i * 0.21f), half = w * (0.26f + i * 0.12f);
                    path.reset();
                    path.moveTo(cx, top);
                    path.lineTo(cx + half, bot);
                    path.lineTo(cx - half, bot);
                    path.close();
                    cv.drawPath(path, p);
                }
                float r = Math.max(1.5f, w * 0.07f);
                p.setColor(RED);
                cv.drawCircle(cx - w * 0.16f, h * 0.55f, r, p);
                cv.drawCircle(cx + w * 0.2f, h * 0.76f, r, p);
                p.setColor(GOLD);
                cv.drawCircle(cx + w * 0.12f, h * 0.38f, r, p);
                cv.drawCircle(cx - w * 0.24f, h * 0.8f, r, p);
                drawStar(cv, cx, h * 0.08f, w * 0.15f, p);
            }
        };
    }

    /** Stellina oro (per «Buone feste»). */
    static android.view.View star(Context c) {
        return new android.view.View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas cv) {
                p.setColor(GOLD);
                drawStar(cv, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()) / 2f, p);
            }
        };
    }

    private static final Path starPath = new Path();

    /** Stella a 5 punte centrata in (x, y), raggio r. */
    static void drawStar(Canvas cv, float x, float y, float r, Paint p) {
        starPath.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? r : r * 0.45f;
            float px = x + (float) Math.cos(a) * rr, py = y + (float) Math.sin(a) * rr;
            if (i == 0) starPath.moveTo(px, py);
            else starPath.lineTo(px, py);
        }
        starPath.close();
        cv.drawPath(starPath, p);
    }

    // ---- lucine sul bordo alto dei pannelli ---------------------------------------------------------------------------
    private static final int[] BULBS = {RED, GOLD, GREEN, BLUE};
    private static final Paint wire = new Paint(Paint.ANTI_ALIAS_FLAG), bulb = new Paint(Paint.ANTI_ALIAS_FLAG),
            halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path wirePath = new Path();

    /** Filo di lucine nel bordo alto del rettangolo r (in alto, dentro il pannello, sopra niente di importante). */
    static void drawLights(Canvas cv, Rect r, float d, boolean day) {
        float x0 = r.left + 26 * d, x1 = r.right - 26 * d, y0 = r.top + 5 * d;
        if (x1 - x0 < 60 * d) return;
        float span = 150 * d;
        int hooks = Math.max(1, Math.round((x1 - x0) / span));
        span = (x1 - x0) / hooks;
        float sag = 10 * d;
        wire.setStyle(Paint.Style.STROKE);
        wire.setStrokeWidth(Math.max(1, 1.4f * d));
        wire.setColor(day ? 0x66404650 : 0x8C9BA1A9);
        wirePath.reset();
        wirePath.moveTo(x0, y0);
        for (int i = 0; i < hooks; i++) {
            float a = x0 + i * span;
            wirePath.quadTo(a + span / 2f, y0 + 2 * sag, a + span, y0);
        }
        cv.drawPath(wirePath, wire);
        // lampadine ogni ~38 dp sulla curva (parabola tra due ganci)
        int per = Math.max(2, Math.round(span / (38 * d)));
        int k = 0;
        for (int i = 0; i < hooks; i++) {
            float a = x0 + i * span;
            for (int j = 0; j < per; j++, k++) {
                float tt = (j + 0.5f) / per;
                float x = a + tt * span, y = y0 + 4 * sag * tt * (1 - tt) + 5 * d;
                int col = BULBS[k % BULBS.length];
                float br = 4.2f * d, hr = br * (day ? 2.4f : 3.2f);
                int ha = day ? 0x40 : 0x66;
                halo.setShader(new RadialGradient(x, y, hr, (ha << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, Shader.TileMode.CLAMP));
                cv.drawCircle(x, y, hr, halo);
                bulb.setColor(day ? 0xFF8A9099 : 0xFF6B7078);
                cv.drawRect(x - 1.6f * d, y - br - 2.4f * d, x + 1.6f * d, y - br + 0.6f * d, bulb);   // attacco
                bulb.setColor(col);
                cv.drawOval(x - br * 0.85f, y - br, x + br * 0.85f, y + br * 1.1f, bulb);
            }
        }
        halo.setShader(null);
    }

    // ---- fiocchi decorativi sulla barra in basso --------------------------------------------------------------------
    private static final Paint flakePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Fiocco a sei bracci centrato in (x, y), raggio r. */
    static void drawFlake(Canvas cv, float x, float y, float r, int color) {
        flakePaint.setColor(color);
        flakePaint.setStyle(Paint.Style.STROKE);
        flakePaint.setStrokeCap(Paint.Cap.ROUND);
        flakePaint.setStrokeWidth(Math.max(1.2f, r * 0.16f));
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 3 * i;
            float ex = x + (float) Math.cos(a) * r, ey = y + (float) Math.sin(a) * r;
            cv.drawLine(x, y, ex, ey, flakePaint);
            // due rametti a metà braccio
            float mx = x + (float) Math.cos(a) * r * 0.55f, my = y + (float) Math.sin(a) * r * 0.55f;
            for (int s = -1; s <= 1; s += 2) {
                double b = a + s * Math.PI / 4;
                cv.drawLine(mx, my, mx + (float) Math.cos(b) * r * 0.32f, my + (float) Math.sin(b) * r * 0.32f, flakePaint);
            }
        }
    }

    // ---- neve che scende ----------------------------------------------------------------------------------------------

    /** Neve: posizioni in px dell'area w×h, aggiornate a ogni fotogramma. */
    static final class Snow {
        final float[] x, y, r, vy, ph;
        final int n;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final java.util.Random rnd = new java.util.Random(1225);
        private int w, h;
        private long lastAt;
        /** Per la misura del consumo: fotogrammi disegnati e tempo speso (ns). */
        long frames, nanos;

        Snow(int count, boolean day) {
            n = Math.min(MAX_FLAKES, Math.max(0, count));
            x = new float[n];
            y = new float[n];
            r = new float[n];
            vy = new float[n];
            ph = new float[n];
            p.setColor(day ? 0xCCB8C4D2 : 0xD9FFFFFF);
        }

        void size(int ww, int hh, float d) {
            if (ww == w && hh == h) return;
            w = ww;
            h = hh;
            for (int i = 0; i < n; i++) {
                x[i] = rnd.nextFloat() * w;
                y[i] = rnd.nextFloat() * h;
                r[i] = (1.1f + rnd.nextFloat() * 1.7f) * d;
                vy[i] = (14 + rnd.nextFloat() * 22) * d;   // px al secondo: piano
                ph[i] = rnd.nextFloat() * 6.28f;
            }
        }

        /** Avanza di dt ms (al massimo 100: dopo una pausa non salta). */
        void step(long nowMs) {
            float dt = lastAt == 0 ? 0 : Math.min(100, nowMs - lastAt) / 1000f;
            lastAt = nowMs;
            for (int i = 0; i < n; i++) {
                y[i] += vy[i] * dt;
                ph[i] += dt * 0.9f;
                x[i] += (float) Math.sin(ph[i]) * 6 * dt * r[i];
                if (y[i] > h + 4) {
                    y[i] = -4;
                    x[i] = rnd.nextFloat() * w;
                }
                if (x[i] < -4) x[i] += w + 8;
                else if (x[i] > w + 4) x[i] -= w + 8;
            }
        }

        void pause() {
            lastAt = 0;
        }

        /** Disegna i fiocchi fuori dai rettangoli esclusi (riquadro mappe con un'app, ecc.). */
        void draw(Canvas cv, Rect[] skip) {
            long t0 = System.nanoTime();
            for (int i = 0; i < n; i++) {
                boolean out = false;
                if (skip != null) for (Rect s : skip) if (s != null && s.contains((int) x[i], (int) y[i])) {
                    out = true;
                    break;
                }
                if (!out) cv.drawCircle(x[i], y[i], r[i], p);
            }
            frames++;
            nanos += System.nanoTime() - t0;
        }
    }
}
