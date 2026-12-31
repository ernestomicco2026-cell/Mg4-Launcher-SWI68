// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.Diag;

import java.time.LocalDate;

import static com.mg4.launcher.ui.FestiveCalendar.*;

/**
 * Temi delle feste: un solo disegnatore con una descrizione per tema (1.4.1 Natale, 1.4.2 punto 4: Capodanno, San
 * Valentino, Carnevale, Pasqua, Halloween, Festa del Paese). I periodi sono in {@link FestiveCalendar} (senza Android).
 * <ul>
 * <li>scelta in Impostazioni → Aspetto e lingua: «Temi delle feste» Automatico (di serie) / Spento, un interruttore per
 * tema (tutti accesi di serie), «Animazione che scende» (accesa di serie) e «Prova» (10 s sulla home, solo da fermi);</li>
 * <li>stessi posti degli elementi di Natale: festone sul bordo alto dei pannelli, cose che scendono (al massimo 120, 30
 * fotogrammi al secondo, ferme fuori dalla home, sopra 5 km/h, in chiamata e in retromarcia), figura accanto alla
 * temperatura, barra della batteria a righe, bordo del pulsante della sorgente e del play, auguri in alto a destra;</li>
 * <li>Halloween: pipistrelli (8 al massimo) e fuochi d'artificio di Capodanno (4–6) SOLO nelle zone vuote; mai sopra
 * numeri, avvisi, spie, riquadro mappe con CarPlay/AA o navigatore, telecamere.</li>
 * </ul>
 * Colori nuovi ammessi solo qui (come Natale): quelli qui sotto e i colori delle bandiere della tabella dei paesi.
 */
public final class Festive {
    // Natale (1.4.1)
    public static final int RED = 0xFFD63031, GREEN = 0xFF2EA05A, GOLD = 0xFFF0C450, BLUE = 0xFF4FB3FF;
    // 1.4.2 (punto 4)
    public static final int PINK = 0xFFF06E96, RED2 = 0xFFD63046, ROSE_GOLD = 0xFFE8AA96;
    static final int[] CONFETTI = {0xFFF05050, 0xFFFAC83C, 0xFF46BE78, 0xFF4696FA, 0xFFBE64E6, 0xFFFA8C3C};
    static final int[] PASTEL = {0xFFFAB4C8, 0xFFB4DCFA, 0xFFC8F0B4, 0xFFFAE696, 0xFFD7BEF5};
    public static final int GRASS = 0xFF6EBE6E, ORANGE = 0xFFFA8C28, VIOLET = 0xFF965AD2, LILAC = 0xFFA578D7, SILVER = 0xFFDCE1F0;

    /** Vecchie scelte (1.4.1), per l'aggiornamento e le prove. */
    public static final String AUTO = FestiveCalendar.AUTO, ON = "acceso", OFF = FestiveCalendar.OFF;
    /** Cose che scendono al massimo, e passo dell'animazione (30 fotogrammi al secondo). */
    static final int MAX_FLAKES = 120;
    static final long FRAME_MS = 33;
    /** Oltre questa velocità l'animazione si ferma (per non distrarre e non pesare). */
    static final float STOP_KMH = 5f;
    static final int MAX_BATS = 8, MIN_FIREWORKS = 4, MAX_FIREWORKS = 6;
    static final long PREVIEW_MS = 10_000;

    private Festive() {}

    // ---- quale tema adesso ----------------------------------------------------------------------------------------------

    /** «Prova»: tema mostrato fino a previewUntil (uptime). */
    private static volatile int previewTheme = NONE;
    private static volatile long previewUntil;
    /** Per le prove: data e paese finti (null = veri). */
    static volatile LocalDate testDate;
    static volatile String testCountry;

    public static void startPreview(int theme) {
        previewTheme = theme;
        previewUntil = android.os.SystemClock.uptimeMillis() + PREVIEW_MS;
        Diag.put("tema.feste", "prova di " + KEY[theme] + " per 10 s");
    }

    public static void endPreview() {
        previewTheme = NONE;
        previewUntil = 0;
    }

    static boolean previewing() {
        return previewTheme != NONE && android.os.SystemClock.uptimeMillis() < previewUntil;
    }

    public static LocalDate today() {
        LocalDate d = testDate;
        if (d != null) return d;
        java.util.Calendar c = java.util.Calendar.getInstance();
        return LocalDate.of(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH));
    }

    public static String countryCode() {
        String t = testCountry;
        if (t != null) return t;
        // 2.0.2 (punto 2): stesso paese dei loghi radio (scelta a mano o automatico), non la sola regione di sistema:
        // su un'auto «it-CH» la regione dava CH e il tema mostrava la Svizzera invece dell'Italia
        // si ridisegna spesso (festoni, coriandoli): il Paese si ricalcola al massimo ogni 5 s
        long now = android.os.SystemClock.uptimeMillis();
        String cached = cachedPaese;
        if (cached != null && now - cachedAt < 5000) return cached;
        try {
            String[] r = com.mg4.launcher.svc.LogoPacks.festaCountry();
            cachedPaese = r[0];
            cachedAt = now;
            String line = r[0] + " · fonte: " + r[1];
            if (!line.equals(lastPaese)) {
                lastPaese = line;
                Diag.put("festa.paese", line);
            }
            return r[0];
        } catch (Throwable e) {
            return "";
        }
    }

    private static String lastPaese = "";
    /** 2.0.2: da chiamare quando cambia il Paese dei loghi. */
    public static void forgetCountry() {
        cachedPaese = null;
    }

    private static volatile String cachedPaese;
    private static volatile long cachedAt;

    private static String lastLog = "";

    /** Tema da mostrare adesso (NONE = nessuno); scrive tema.feste quando cambia. */
    public static int current(Context c, Prefs p) {
        if (previewing()) return previewTheme;
        LocalDate d = today();
        String cc = countryCode();
        FestiveCalendar.Enabled en = p::holidayOn;
        int t = pick(p.holidayTheme(), d, cc, en);
        String line = (t == NONE ? "nessun tema" : "tema " + KEY[t]) + " · " + why(p.holidayTheme(), d, cc, en) + " · paese "
                + (cc.isEmpty() ? "vuoto" : cc) + " · animazione " + (t != NONE && p.holidaySnow() ? "sì" : "no");
        if (!line.equals(lastLog)) {
            lastLog = line;
            Diag.put("tema.feste", line);
        }
        return t;
    }

    /** verifica.temaFeste: {ok, testo}. */
    public static Object[] check(Context c) {
        Prefs p = new Prefs(c);
        LocalDate d = today();
        String cc = countryCode();
        int want = pick(p.holidayTheme(), d, cc, p::holidayOn);
        int on = current(c, p);
        int shown = HomeView.festiveShown();
        String txt = "data " + d + " · paese " + (cc.isEmpty() ? "vuoto" : cc) + " · scelta " + p.holidayTheme() + " · previsto "
                + KEY_OR(want) + " · attivo " + KEY_OR(on) + (previewing() ? " (prova)" : "") + " · home " + KEY_OR(shown)
                + " · animazione " + (on != NONE && p.holidaySnow() ? "sì" : "no");
        boolean ok = (previewing() || want == on) && (!HomeView.homeBuilt() || shown == on || previewing());
        return new Object[]{ok, txt};
    }

    private static String KEY_OR(int t) {
        return t == NONE ? "nessuno" : KEY[t];
    }

    // ---- descrizione dei temi -----------------------------------------------------------------------------------------

    /** Paese dell'auto (per la Festa del Paese), null se non è in tabella. */
    static Country flag() {
        return country(countryCode());
    }

    /** Colori delle cose che scendono e dei festoni. */
    static int[] fallColors(int theme) {
        switch (theme) {
            case VALENTINE: return new int[]{PINK, RED2, ROSE_GOLD};
            case CARNIVAL: return CONFETTI;
            case EASTER: return PASTEL;
            case NEW_YEAR: return new int[]{GOLD, SILVER};
            case COUNTRY: {
                Country k = flag();
                return k == null ? CONFETTI : flagConfetti(k);
            }
            case HALLOWEEN: return new int[]{ORANGE, VIOLET};
            default: return new int[]{0xD9FFFFFF};
        }
    }

    /** Righe della barra della batteria (colori, nell'ordine); di giorno il bianco delle bandiere diventa argento. */
    public static int[] stripes(int theme, boolean day) {
        int[] c = stripes(theme).clone();
        if (day) for (int i = 0; i < c.length; i++) if (c[i] == 0xFFFFFFFF) c[i] = SILVER;
        return c;
    }

    static int[] stripes(int theme) {
        switch (theme) {
            case CHRISTMAS: return new int[]{RED, GREEN};
            case NEW_YEAR: return new int[]{GOLD, SILVER, CONFETTI[2], CONFETTI[3]};
            case VALENTINE: return new int[]{RED2, PINK};
            case CARNIVAL: return CONFETTI;
            case EASTER: return PASTEL;
            case HALLOWEEN: return new int[]{ORANGE, GRASS};
            case COUNTRY: {
                Country k = flag();
                return k == null ? CONFETTI : k.colors;
            }
            default: return new int[0];
        }
    }

    /** Colore del tema per il bordo dei pulsanti e gli auguri, leggibile sullo sfondo di giorno o di notte. */
    public static int accent(int theme, boolean day) {
        switch (theme) {
            case VALENTINE: return day ? RED2 : ROSE_GOLD;
            case CARNIVAL: return day ? VIOLET : CONFETTI[1];
            case EASTER: return day ? VIOLET : PASTEL[3];
            case HALLOWEEN: return day ? VIOLET : ORANGE;
            case COUNTRY: {
                Country k = flag();
                if (k == null) return day ? VIOLET : SILVER;
                return day ? darkest(k.colors) : 0xFFFFFFFF;
            }
            case NEW_YEAR:
            case CHRISTMAS:
            default: return day ? RED2 : GOLD;
        }
    }

    /** Colore della bandiera più scuro tra quelli non neri (per il giorno). */
    static int darkest(int[] cols) {
        int best = VIOLET;
        double bl = 2;
        for (int c : cols) {
            if ((c & 0xFFFFFF) == 0) continue;
            double l = luminance(c);
            if (l < bl) {
                bl = l;
                best = c;
            }
        }
        return bl < 0.35 ? best : VIOLET;
    }

    static double luminance(int c) {
        double[] v = {(c >> 16) & 255, (c >> 8) & 255, c & 255};
        for (int i = 0; i < 3; i++) {
            double x = v[i] / 255.0;
            v[i] = x <= 0.03928 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    /** Testo degli auguri nella striscia in alto a destra. */
    public static String greeting(int theme) {
        switch (theme) {
            case NEW_YEAR: return L.s(R.string.fest_greet_newyear);
            case VALENTINE: return L.s(R.string.fest_greet_valentine);
            case CARNIVAL: return L.s(R.string.fest_greet_carnival);
            case EASTER: return L.s(R.string.fest_greet_easter);
            case HALLOWEEN: return L.s(R.string.fest_greet_halloween);
            case COUNTRY: return L.s(R.string.fest_greet_country);
            default: return L.s(R.string.holiday_greeting);
        }
    }

    /** Nome del tema (impostazioni). */
    public static String name(int theme) {
        switch (theme) {
            case CHRISTMAS: return L.s(R.string.fest_christmas);
            case NEW_YEAR: return L.s(R.string.fest_newyear);
            case VALENTINE: return L.s(R.string.fest_valentine);
            case CARNIVAL: return L.s(R.string.fest_carnival);
            case EASTER: return L.s(R.string.fest_easter);
            case HALLOWEEN: return L.s(R.string.fest_halloween);
            case COUNTRY: return L.s(R.string.fest_country);
            default: return "";
        }
    }

    /** Bordo nel colore del tema. */
    public static GradientDrawable ring(Context c, float radiusPx, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0);
        g.setCornerRadius(radiusPx);
        g.setStroke(Math.max(2, Ui.dp(c, 3)), color);
        return g;
    }

    // ---- figura accanto alla temperatura ------------------------------------------------------------------------------

    /** Larghezza e altezza della figura in dp. */
    static int[] figureSize(int theme) {
        switch (theme) {
            case CHRISTMAS: return new int[]{26, 40};
            case NEW_YEAR: return new int[]{0, 0};   // è un testo
            case EASTER: return new int[]{66, 30};
            case CARNIVAL: return new int[]{64, 40};
            case COUNTRY: return new int[]{40, 40};
            default: return new int[]{44, 40};
        }
    }

    /** Figura accanto alla temperatura: alberello, cuori, maschera, uova, zucca, bandiera; Capodanno: l'anno nuovo. */
    static android.view.View figure(Context c, int theme, boolean day) {
        if (theme == CHRISTMAS) return tree(c);
        if (theme == NEW_YEAR) {
            android.widget.TextView tv = Ui.text(c, String.valueOf(newYearNumber(today())), 22, accent(NEW_YEAR, day), Ui.MEDIUM);
            tv.setGravity(android.view.Gravity.CENTER_VERTICAL);
            return tv;
        }
        final Country k = flag();
        return new android.view.View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();

            @Override
            protected void onDraw(Canvas cv) {
                float w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                switch (theme) {
                    case VALENTINE:
                        p.setColor(RED2);
                        heart(cv, path, w * 0.38f, h * 0.58f, h * 0.36f, p);
                        p.setColor(PINK);
                        heart(cv, path, w * 0.72f, h * 0.34f, h * 0.24f, p);
                        break;
                    case CARNIVAL: drawMask(cv, w, h, p, path); break;
                    case EASTER:
                        for (int i = 0; i < 3; i++) {
                            p.setColor(PASTEL[i == 0 ? 0 : i == 1 ? 1 : 3]);
                            float cx = w * (0.18f + i * 0.32f);
                            cv.drawOval(cx - w * 0.14f, h * 0.15f, cx + w * 0.14f, h * 0.88f, p);
                        }
                        break;
                    case HALLOWEEN: drawPumpkin(cv, w / 2f, h * 0.56f, Math.min(w, h) * 0.42f, p, path, true); break;
                    case COUNTRY:
                        if (k != null) {
                            p.setColor(day ? 0xFF8A9099 : 0xFFDCE1F0);
                            cv.drawRect(w * 0.06f, h * 0.1f, w * 0.06f + Math.max(1.5f, w * 0.05f), h, p);   // asta
                            drawFlag(cv, k, w * 0.11f, h * 0.1f, w * 0.98f, h * 0.62f, p, path);
                            if (day) {   // bordo sottile: il bianco della bandiera si vede anche sullo sfondo chiaro
                                p.setStyle(Paint.Style.STROKE);
                                p.setStrokeWidth(Math.max(1, w * 0.025f));
                                p.setColor(0xFF8A9099);
                                cv.drawRect(w * 0.11f, h * 0.1f, w * 0.98f, h * 0.62f, p);
                                p.setStyle(Paint.Style.FILL);
                            }
                        }
                        break;
                }
            }
        };
    }

    /** Bandiera nel rettangolo dato (disegno semplificato, come la tabella dei paesi). */
    static void drawFlag(Canvas cv, Country k, float l, float t, float r, float b, Paint p, Path path) {
        float w = r - l, h = b - t;
        int[] c = k.colors;
        switch (k.layout) {
            case FLAG_V:
                for (int i = 0; i < c.length; i++) {
                    p.setColor(c[i]);
                    cv.drawRect(l + w * i / c.length, t, l + w * (i + 1) / c.length, b, p);
                }
                break;
            case FLAG_H:
                if (c.length == 3 && c[0] == c[2] && "ES".equals(k.code)) {   // Spagna: striscia centrale doppia
                    p.setColor(c[0]);
                    cv.drawRect(l, t, r, b, p);
                    p.setColor(c[1]);
                    cv.drawRect(l, t + h / 4f, r, b - h / 4f, p);
                    break;
                }
                for (int i = 0; i < c.length; i++) {
                    p.setColor(c[i]);
                    cv.drawRect(l, t + h * i / c.length, r, t + h * (i + 1) / c.length, p);
                }
                break;
            case FLAG_NORDIC: {
                p.setColor(c[0]);
                cv.drawRect(l, t, r, b, p);
                float cx = l + w * 0.36f, cy = t + h / 2f, outer = h * 0.22f;
                p.setColor(c[1]);
                cv.drawRect(l, cy - outer, r, cy + outer, p);
                cv.drawRect(cx - outer, t, cx + outer, b, p);
                if (c.length > 2) {
                    float in = h * 0.11f;
                    p.setColor(c[2]);
                    cv.drawRect(l, cy - in, r, cy + in, p);
                    cv.drawRect(cx - in, t, cx + in, b, p);
                }
                break;
            }
            case FLAG_SWISS: {
                p.setColor(c[0]);
                cv.drawRect(l, t, r, b, p);
                float cx = l + w / 2f, cy = t + h / 2f, arm = h * 0.3f, th = h * 0.1f;
                p.setColor(c[1]);
                cv.drawRect(cx - arm, cy - th, cx + arm, cy + th, p);
                cv.drawRect(cx - th, cy - arm, cx + th, cy + arm, p);
                break;
            }
            case FLAG_TR: {
                p.setColor(c[0]);
                cv.drawRect(l, t, r, b, p);
                float cx = l + w * 0.38f, cy = t + h / 2f, rr = h * 0.3f;
                p.setColor(c[1]);
                cv.drawCircle(cx, cy, rr, p);
                p.setColor(c[0]);
                cv.drawCircle(cx + rr * 0.25f, cy, rr * 0.8f, p);
                p.setColor(c[1]);
                drawStar(cv, cx + rr * 1.05f, cy, rr * 0.38f, p);
                break;
            }
            case FLAG_PT: {
                p.setColor(c[0]);
                cv.drawRect(l, t, l + w * 0.4f, b, p);
                p.setColor(c[1]);
                cv.drawRect(l + w * 0.4f, t, r, b, p);
                p.setColor(c[2]);
                cv.drawCircle(l + w * 0.4f, t + h / 2f, h * 0.22f, p);
                break;
            }
            case FLAG_BR: {
                p.setColor(c[0]);
                cv.drawRect(l, t, r, b, p);
                path.reset();
                path.moveTo(l + w / 2f, t + h * 0.1f);
                path.lineTo(r - w * 0.08f, t + h / 2f);
                path.lineTo(l + w / 2f, b - h * 0.1f);
                path.lineTo(l + w * 0.08f, t + h / 2f);
                path.close();
                p.setColor(c[1]);
                cv.drawPath(path, p);
                p.setColor(c[2]);
                cv.drawCircle(l + w / 2f, t + h / 2f, h * 0.22f, p);
                break;
            }
        }
    }

    /** Cuore centrato in (x, y), largo circa 2r. */
    static void heart(Canvas cv, Path path, float x, float y, float r, Paint p) {
        path.reset();
        path.moveTo(x, y + r * 0.9f);
        path.cubicTo(x - r * 1.4f, y - r * 0.1f, x - r * 0.7f, y - r * 1.1f, x, y - r * 0.35f);
        path.cubicTo(x + r * 0.7f, y - r * 1.1f, x + r * 1.4f, y - r * 0.1f, x, y + r * 0.9f);
        path.close();
        cv.drawPath(path, p);
    }

    /** Maschera di Carnevale viola con il bastoncino oro. */
    static void drawMask(Canvas cv, float w, float h, Paint p, Path path) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2, h * 0.08f));
        p.setColor(GOLD);
        cv.drawLine(w * 0.78f, h * 0.45f, w * 0.97f, h * 0.08f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(VIOLET);
        path.reset();
        float cy = h * 0.58f, rx = w * 0.22f, ry = h * 0.26f;
        path.addOval(w * 0.08f, cy - ry, w * 0.08f + 2 * rx, cy + ry, Path.Direction.CW);
        path.addOval(w * 0.42f, cy - ry, w * 0.42f + 2 * rx, cy + ry, Path.Direction.CW);
        cv.drawPath(path, p);
        p.setColor(0xFF000000 | 0x1E1E28);
        cv.drawOval(w * 0.16f, cy - ry * 0.45f, w * 0.26f + rx * 0.6f, cy + ry * 0.45f, p);
        cv.drawOval(w * 0.5f, cy - ry * 0.45f, w * 0.6f + rx * 0.6f, cy + ry * 0.45f, p);
    }

    /** Zucca (con la faccia per la figura, senza per le lucine). */
    static void drawPumpkin(Canvas cv, float x, float y, float r, Paint p, Path path, boolean face) {
        p.setColor(ORANGE);
        cv.drawOval(x - r, y - r * 0.82f, x + r, y + r * 0.82f, p);
        p.setColor(GRASS);
        cv.drawRect(x - r * 0.1f, y - r * 1.1f, x + r * 0.12f, y - r * 0.72f, p);
        if (!face) return;
        p.setColor(0xFF2A1A10);
        path.reset();
        path.moveTo(x - r * 0.5f, y - r * 0.15f);
        path.lineTo(x - r * 0.25f, y - r * 0.4f);
        path.lineTo(x - r * 0.05f, y - r * 0.15f);
        path.close();
        path.moveTo(x + r * 0.05f, y - r * 0.15f);
        path.lineTo(x + r * 0.25f, y - r * 0.4f);
        path.lineTo(x + r * 0.5f, y - r * 0.15f);
        path.close();
        cv.drawPath(path, p);
        cv.drawRect(x - r * 0.45f, y + r * 0.15f, x + r * 0.45f, y + r * 0.3f, p);
    }

    // ---- simbolo accanto agli auguri ----------------------------------------------------------------------------------

    /** Simbolo disegnato (♥ ✦ ✿ ☾ ✦ ★, Natale la stella) nel colore degli auguri. */
    static android.view.View symbol(Context c, int theme, int color) {
        return new android.view.View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();

            @Override
            protected void onDraw(Canvas cv) {
                float w = getWidth(), h = getHeight(), x = w / 2f, y = h / 2f, r = Math.min(w, h) / 2f;
                p.setColor(color);
                switch (theme) {
                    case VALENTINE: heart(cv, path, x, y, r * 0.75f, p); break;
                    case CARNIVAL:
                    case NEW_YEAR: sparkle(cv, path, x, y, r, p); break;
                    case EASTER:
                        for (int i = 0; i < 5; i++) {
                            double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
                            cv.drawCircle(x + (float) Math.cos(a) * r * 0.5f, y + (float) Math.sin(a) * r * 0.5f, r * 0.38f, p);
                        }
                        break;
                    case HALLOWEEN:
                        path.reset();
                        path.addCircle(x, y, r * 0.85f, Path.Direction.CW);
                        Path cut = new Path();
                        cut.addCircle(x + r * 0.4f, y - r * 0.2f, r * 0.75f, Path.Direction.CW);
                        path.op(cut, Path.Op.DIFFERENCE);
                        cv.drawPath(path, p);
                        break;
                    default: drawStar(cv, x, y, r, p);
                }
            }
        };
    }

    /** Stella a quattro punte (✦). */
    static void sparkle(Canvas cv, Path path, float x, float y, float r, Paint p) {
        path.reset();
        path.moveTo(x, y - r);
        path.quadTo(x, y, x + r, y);
        path.quadTo(x, y, x, y + r);
        path.quadTo(x, y, x - r, y);
        path.quadTo(x, y, x, y - r);
        path.close();
        cv.drawPath(path, p);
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

    // ---- festone sul bordo alto dei pannelli --------------------------------------------------------------------------
    private static final int[] BULBS = {RED, GOLD, GREEN, BLUE};
    private static final Paint wire = new Paint(Paint.ANTI_ALIAS_FLAG), bulb = new Paint(Paint.ANTI_ALIAS_FLAG),
            halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path wirePath = new Path(), itemPath = new Path();

    /** Festone del tema nel bordo alto del rettangolo r (Capodanno: nessuno). */
    static void drawFestoon(Canvas cv, Rect r, float d, boolean day, int theme) {
        if (theme == NEW_YEAR || theme == NONE) return;
        float x0 = r.left + 26 * d, x1 = r.right - 26 * d, y0 = r.top + 5 * d;
        if (x1 - x0 < 60 * d) return;
        if (theme == CARNIVAL) {
            drawStreamers(cv, x0, x1, y0, d);
            return;
        }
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
        Country k = theme == COUNTRY ? flag() : null;
        int[] cols = theme == CHRISTMAS ? BULBS : theme == HALLOWEEN ? new int[]{ORANGE, ORANGE, VIOLET} : theme == COUNTRY && k != null ? k.colors : fallColors(theme);
        float pitch = theme == COUNTRY ? 26 * d : 38 * d;
        int per = Math.max(2, Math.round(span / pitch));
        int idx = 0;
        for (int i = 0; i < hooks; i++) {
            float a = x0 + i * span;
            for (int j = 0; j < per; j++, idx++) {
                float tt = (j + 0.5f) / per;
                float x = a + tt * span, y = y0 + 4 * sag * tt * (1 - tt);
                int col = cols[idx % cols.length];
                switch (theme) {
                    case CHRISTMAS: bulbAt(cv, x, y + 5 * d, d, day, col); break;
                    case VALENTINE:
                        bulb.setColor(col);
                        heart(cv, itemPath, x, y + 7 * d, 5.5f * d, bulb);
                        break;
                    case EASTER: flowerAt(cv, x, y + 7 * d, 6 * d, col, idx); break;
                    case HALLOWEEN: {
                        int hc = col;
                        float hr = 4.2f * d * (day ? 2.2f : 3f);
                        if (!okSize(hr) || !okPoint(x, y)) {
                            Festive.skip("festone", d, hr);
                            break;
                        }
                        halo.setShader(new RadialGradient(x, y + 6 * d, hr, ((day ? 0x33 : 0x55) << 24) | (hc & 0xFFFFFF), hc & 0xFFFFFF, Shader.TileMode.CLAMP));
                        cv.drawCircle(x, y + 6 * d, hr, halo);
                        bulb.setColor(hc);
                        cv.drawOval(x - 5.5f * d, y + 1.5f * d, x + 5.5f * d, y + 10.5f * d, bulb);
                        bulb.setColor(GRASS);
                        cv.drawRect(x - 0.8f * d, y - 0.5f * d, x + 0.8f * d, y + 2 * d, bulb);
                        break;
                    }
                    case COUNTRY: {
                        if ((col & 0xFFFFFF) == 0 && !day) col = 0xFF3A3F47;   // nero della bandiera visibile di notte
                        if (col == 0xFFFFFFFF && day) col = SILVER;   // bianco della bandiera visibile di giorno
                        bulb.setColor(col);
                        itemPath.reset();
                        itemPath.moveTo(x - 7 * d, y);
                        itemPath.lineTo(x + 7 * d, y);
                        itemPath.lineTo(x, y + 14 * d);
                        itemPath.close();
                        cv.drawPath(itemPath, bulb);
                        break;
                    }
                }
            }
        }
        halo.setShader(null);
    }

    private static void bulbAt(Canvas cv, float x, float y, float d, boolean day, int col) {
        float br = 4.2f * d, hr = br * (day ? 2.4f : 3.2f);
        if (!okSize(hr) || !okPoint(x, y)) {   // 2.0.3
            skip("lucine", d, hr);
            return;
        }
        int ha = day ? 0x40 : 0x66;
        halo.setShader(new RadialGradient(x, y, hr, (ha << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, Shader.TileMode.CLAMP));
        cv.drawCircle(x, y, hr, halo);
        bulb.setColor(day ? 0xFF8A9099 : 0xFF6B7078);
        cv.drawRect(x - 1.6f * d, y - br - 2.4f * d, x + 1.6f * d, y - br + 0.6f * d, bulb);   // attacco
        bulb.setColor(col);
        cv.drawOval(x - br * 0.85f, y - br, x + br * 0.85f, y + br * 1.1f, bulb);
    }

    private static void flowerAt(Canvas cv, float x, float y, float r, int col, int k) {
        bulb.setColor(col);
        for (int i = 0; i < 5; i++) {
            double a = k * 0.4 + i * 2 * Math.PI / 5;
            cv.drawCircle(x + (float) Math.cos(a) * r * 0.55f, y + (float) Math.sin(a) * r * 0.55f, r * 0.45f, bulb);
        }
        bulb.setColor(PASTEL[3]);
        cv.drawCircle(x, y, r * 0.3f, bulb);
    }

    /** Stelle filanti: onde sottili nei colori dei coriandoli. */
    private static void drawStreamers(Canvas cv, float x0, float x1, float y0, float d) {
        wire.setStyle(Paint.Style.STROKE);
        wire.setStrokeWidth(Math.max(1.2f, 1.8f * d));
        for (int s = 0; s < CONFETTI.length; s++) {
            wire.setColor(CONFETTI[s]);
            wirePath.reset();
            float amp = 6 * d, wave = 90 * d, ph = s * 0.9f, yy = y0 + 4 * d + (s % 3) * 4 * d;
            for (float x = x0; x <= x1; x += 4 * d) {
                float y = yy + amp * (float) Math.sin(ph + (x - x0) / wave * 2 * Math.PI);
                if (x == x0) wirePath.moveTo(x, y);
                else wirePath.lineTo(x, y);
            }
            cv.drawPath(wirePath, wire);
        }
    }

    // ---- elementi fissi in più ----------------------------------------------------------------------------------------
    private static final Paint flakePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Fiocco a sei bracci centrato in (x, y), raggio r (Natale, sulla barra in basso). */
    static void drawFlake(Canvas cv, float x, float y, float r, int color) {
        flakePaint.setColor(color);
        flakePaint.setStyle(Paint.Style.STROKE);
        flakePaint.setStrokeCap(Paint.Cap.ROUND);
        flakePaint.setStrokeWidth(Math.max(1.2f, r * 0.16f));
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 3 * i;
            float ex = x + (float) Math.cos(a) * r, ey = y + (float) Math.sin(a) * r;
            cv.drawLine(x, y, ex, ey, flakePaint);
            float mx = x + (float) Math.cos(a) * r * 0.55f, my = y + (float) Math.sin(a) * r * 0.55f;
            for (int s = -1; s <= 1; s += 2) {
                double b = a + s * Math.PI / 4;
                cv.drawLine(mx, my, mx + (float) Math.cos(b) * r * 0.32f, my + (float) Math.sin(b) * r * 0.32f, flakePaint);
            }
        }
    }

    /** Halloween: ragnatela sottile nell'angolo in basso a sinistra del rettangolo r. */
    static void drawWeb(Canvas cv, Rect r, float d, boolean day) {
        flakePaint.setStyle(Paint.Style.STROKE);
        flakePaint.setStrokeWidth(Math.max(1, 1f * d));
        flakePaint.setColor(day ? (0x66 << 24) | (VIOLET & 0xFFFFFF) : (0x80 << 24) | (SILVER & 0xFFFFFF));
        float ox = r.left + 2 * d, oy = r.bottom - 2 * d, len = 96 * d;
        int spokes = 5;
        float[][] ends = new float[spokes][];
        for (int i = 0; i < spokes; i++) {
            double a = -Math.PI / 2 * i / (spokes - 1);
            ends[i] = new float[]{(float) Math.cos(a), (float) Math.sin(a)};
            cv.drawLine(ox, oy, ox + ends[i][0] * len, oy + ends[i][1] * len, flakePaint);
        }
        for (int ring = 1; ring <= 4; ring++) {
            float rr = len * ring / 4.4f;
            wirePath.reset();
            for (int i = 0; i < spokes; i++) {
                float x = ox + ends[i][0] * rr, y = oy + ends[i][1] * rr;
                if (i == 0) wirePath.moveTo(x, y);
                else {
                    float px = ox + ends[i - 1][0] * rr, py = oy + ends[i - 1][1] * rr;
                    float mx = (px + x) / 2f, my = (py + y) / 2f;
                    wirePath.quadTo(ox + (mx - ox) * 0.88f, oy + (my - oy) * 0.88f, x, y);
                }
            }
            cv.drawPath(wirePath, flakePaint);
        }
        flakePaint.setStyle(Paint.Style.FILL);
    }

    // ---- zone vuote ---------------------------------------------------------------------------------------------------

    /**
     * Punti liberi (centro di un cerchio di raggio rad) dentro i pannelli e fuori da tutti i rettangoli occupati (numeri,
     * testi, pulsanti, stazioni, auto). Griglia ogni step px; topSkip px in alto restano al festone. Per i pipistrelli
     * e i fuochi d'artificio.
     */
    static java.util.List<float[]> freeSpots(Rect[] panels, java.util.List<Rect> busy, float rad, float step, float topSkip) {
        java.util.List<float[]> out = new java.util.ArrayList<>();
        for (Rect pnl : panels) {
            if (pnl == null) continue;
            for (float y = pnl.top + topSkip + rad; y <= pnl.bottom - rad; y += step) {
                for (float x = pnl.left + rad; x <= pnl.right - rad; x += step) {
                    boolean ok = true;
                    for (Rect b : busy) {
                        if (x + rad > b.left && x - rad < b.right && y + rad > b.top && y - rad < b.bottom) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) out.add(new float[]{x, y});
                }
            }
        }
        return out;
    }

    /** Un punto libero lontano almeno minDist da quelli già presi (xs, ys, i primi n); null se non c'è. */
    static float[] spreadSpot(java.util.List<float[]> spots, float[] xs, float[] ys, int n, int skip, float minDist, java.util.Random rnd) {
        if (spots.isEmpty()) return null;
        for (int tries = 0; tries < 24; tries++) {
            float[] s = spots.get(rnd.nextInt(spots.size()));
            boolean far = true;
            for (int j = 0; j < n; j++) {
                if (j == skip || (xs[j] == 0 && ys[j] == 0)) continue;
                float dx = s[0] - xs[j], dy = s[1] - ys[j];
                if (dx * dx + dy * dy < minDist * minDist) {
                    far = false;
                    break;
                }
            }
            if (far) return s;
        }
        return null;
    }

    /** Il cerchio (x, y, r) tocca uno dei rettangoli esclusi. */
    static boolean inside(Rect[] skip, float x, float y, float r) {
        if (skip == null) return false;
        for (Rect s : skip) if (s != null && x + r > s.left && x - r < s.right && y + r > s.top && y - r < s.bottom) return true;
        return false;
    }

    // ---- cose che scendono --------------------------------------------------------------------------------------------

    /** Forme di quello che scende. */
    static final int K_SNOW = 0, K_HEART = 1, K_CONFETTI = 2, K_PETAL = 3, K_SPARK = 4;

    static int fallKind(int theme) {
        switch (theme) {
            case VALENTINE: return K_HEART;
            case CARNIVAL:
            case COUNTRY: return K_CONFETTI;
            case EASTER: return K_PETAL;
            case NEW_YEAR: return K_SPARK;
            default: return K_SNOW;
        }
    }

    /** Quello che scende (neve di Natale e le altre forme): posizioni in px dell'area w×h, a ogni fotogramma. */
    static final class Snow {
        final float[] x, y, r, vy, ph, rot;
        final int[] col;
        final int n, kind;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final java.util.Random rnd = new java.util.Random(1225);
        private final int[] palette;
        private int w, h;
        private long lastAt;
        /** Per la misura del consumo: fotogrammi disegnati e tempo speso (ns). */
        long frames, nanos;

        Snow(int count, boolean day) {
            this(count, day, CHRISTMAS);
        }

        Snow(int count, boolean day, int theme) {
            n = theme == HALLOWEEN ? 0 : Math.min(MAX_FLAKES, Math.max(0, count));   // Halloween: pipistrelli al posto
            kind = fallKind(theme);
            x = new float[n];
            y = new float[n];
            r = new float[n];
            vy = new float[n];
            ph = new float[n];
            rot = new float[n];
            col = new int[n];
            palette = kind == K_SNOW ? new int[]{day ? 0xCCB8C4D2 : 0xD9FFFFFF} : fallColors(theme);
        }

        void size(int ww, int hh, float d) {
            if (ww == w && hh == h) return;
            w = ww;
            h = hh;
            for (int i = 0; i < n; i++) {
                x[i] = rnd.nextFloat() * w;
                y[i] = rnd.nextFloat() * h;
                r[i] = (kind == K_SNOW ? 1.1f + rnd.nextFloat() * 1.7f : 2.2f + rnd.nextFloat() * 2f) * d;
                vy[i] = (14 + rnd.nextFloat() * 22) * d;   // px al secondo: piano
                ph[i] = rnd.nextFloat() * 6.28f;
                rot[i] = rnd.nextFloat() * 360f;
                col[i] = palette[rnd.nextInt(palette.length)];
            }
        }

        /** Avanza di dt ms (al massimo 100: dopo una pausa non salta). */
        void step(long nowMs) {
            float dt = lastAt == 0 ? 0 : Math.min(100, nowMs - lastAt) / 1000f;
            lastAt = nowMs;
            for (int i = 0; i < n; i++) {
                y[i] += vy[i] * dt;
                ph[i] += dt * 0.9f;
                rot[i] += dt * 60f;
                x[i] += (float) Math.sin(ph[i]) * 6 * dt * r[i];
                if (y[i] > h + 6) {
                    y[i] = -6;
                    x[i] = rnd.nextFloat() * w;
                }
                if (x[i] < -6) x[i] += w + 12;
                else if (x[i] > w + 6) x[i] -= w + 12;
            }
        }

        void pause() {
            lastAt = 0;
        }

        /** Disegna fuori dai rettangoli esclusi (riquadro mappe con un'app, telecamera). */
        void draw(Canvas cv, Rect[] skip) {
            long t0 = System.nanoTime();
            for (int i = 0; i < n; i++) {
                boolean out = false;
                if (skip != null) for (Rect s : skip) if (s != null && s.contains((int) x[i], (int) y[i])) {
                    out = true;
                    break;
                }
                if (out) continue;
                p.setColor(col[i]);
                switch (kind) {
                    case K_HEART: heart(cv, path, x[i], y[i], r[i], p); break;
                    case K_CONFETTI:
                        cv.save();
                        cv.rotate(rot[i], x[i], y[i]);
                        cv.drawRect(x[i] - r[i], y[i] - r[i] * 0.55f, x[i] + r[i], y[i] + r[i] * 0.55f, p);
                        cv.restore();
                        break;
                    case K_PETAL:
                        cv.save();
                        cv.rotate(rot[i], x[i], y[i]);
                        cv.drawOval(x[i] - r[i], y[i] - r[i] * 0.5f, x[i] + r[i], y[i] + r[i] * 0.5f, p);
                        cv.restore();
                        break;
                    case K_SPARK: sparkle(cv, path, x[i], y[i], r[i] * 0.8f, p); break;
                    default: cv.drawCircle(x[i], y[i], r[i], p);
                }
            }
            frames++;
            nanos += System.nanoTime() - t0;
        }
    }

    // ---- Halloween: pipistrelli e alone -------------------------------------------------------------------------------

    /** Pipistrelli lilla che volano piano intorno a punti delle zone vuote (8 al massimo). */
    /**
     * 2.0.3 (correzione, crash dei pipistrelli): una misura per il disegno è valida solo se è un numero vero e positivo.
     * RadialGradient con raggio 0 o negativo chiude il launcher; con NaN o infinito disegna a caso.
     */
    static boolean okSize(float v) {
        return com.mg4.launcher.svc.DrawGuard.okSize(v);
    }

    static boolean okPoint(float x, float y) {
        return com.mg4.launcher.svc.DrawGuard.okPoint(x, y);
    }

    /** Giri di disegno saltati per misure non valide (per verifica.temaFeste). */
    static volatile int skipped;
    static volatile String lastSkip = "";

    static void skip(String what, float d, float r) {
        skipped++;
        lastSkip = what + " (densità " + d + ", raggio " + r + ")";
    }

    static final class Bats {
        final int n;
        final float[] ax, ay, ph;
        final long[] until;
        private final java.util.Random rnd = new java.util.Random(31);
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private long lastAt;
        long frames, nanos;

        Bats(int count) {
            n = Math.min(MAX_BATS, Math.max(0, count));
            ax = new float[n];
            ay = new float[n];
            ph = new float[n];
            until = new long[n];
            p.setColor(LILAC);
        }

        /** Punti liberi aggiornati: chi è finito fuori (o a fine giro) prende un nuovo posto, lontano dagli altri. */
        void place(java.util.List<float[]> spots, long now, float minDist) {
            for (int i = 0; i < n; i++) {
                boolean stillFree = false;
                for (float[] s : spots) if (Math.abs(s[0] - ax[i]) < 1 && Math.abs(s[1] - ay[i]) < 1) {
                    stillFree = true;
                    break;
                }
                float[] s = (!stillFree || now > until[i]) ? spreadSpot(spots, ax, ay, n, i, minDist, rnd) : null;
                if (s != null) {
                    ax[i] = s[0];
                    ay[i] = s[1];
                    ph[i] = rnd.nextFloat() * 6.28f;
                    until[i] = now + 8000 + rnd.nextInt(6000);
                } else if (!stillFree) {   // nessun posto libero: non si disegna
                    until[i] = -1;
                    ax[i] = ay[i] = 0;
                }
            }
        }

        void step(long now) {
            float dt = lastAt == 0 ? 0 : Math.min(100, now - lastAt) / 1000f;
            lastAt = now;
            for (int i = 0; i < n; i++) ph[i] += dt * 0.7f;
        }

        void pause() {
            lastAt = 0;
        }

        void draw(Canvas cv, float d, float rad, boolean day, Rect[] skip) {
            if (!okSize(d) || !okSize(rad)) {   // 2.0.3: misure non pronte (raggio 0 = crash della 2.0.2): questo giro niente
                Festive.skip("pipistrelli", d, rad);
                return;
            }
            long t0 = System.nanoTime();
            for (int i = 0; i < n; i++) {
                if (until[i] < 0 || (ax[i] == 0 && ay[i] == 0)) continue;
                float x = ax[i] + (float) Math.cos(ph[i]) * rad * 0.45f, y = ay[i] + (float) Math.sin(ph[i] * 1.3f) * rad * 0.25f;
                if (!okPoint(x, y)) continue;
                if (inside(skip, x, y, rad)) continue;   // mai sopra la telecamera o l'app nel riquadro
                if (i < 2) {   // leggero alone viola
                    glow.setShader(new RadialGradient(x, y, rad * 2.2f, ((day ? 0x14 : 0x26) << 24) | (VIOLET & 0xFFFFFF), VIOLET & 0xFFFFFF, Shader.TileMode.CLAMP));
                    cv.drawCircle(x, y, rad * 2.2f, glow);
                }
                float flap = 0.55f + 0.45f * (float) Math.abs(Math.sin(ph[i] * 6));
                bat(cv, x, y, 14 * d, flap);
            }
            glow.setShader(null);
            frames++;
            nanos += System.nanoTime() - t0;
        }

        private void bat(Canvas cv, float x, float y, float s, float flap) {
            path.reset();
            float wy = y - s * 0.35f * flap;
            path.moveTo(x, y - s * 0.12f);
            path.quadTo(x - s * 0.45f, wy - s * 0.15f, x - s, wy);
            path.quadTo(x - s * 0.8f, y + s * 0.05f, x - s * 0.62f, y + s * 0.12f);
            path.quadTo(x - s * 0.45f, y - s * 0.02f, x - s * 0.28f, y + s * 0.14f);
            path.quadTo(x - s * 0.12f, y, x, y + s * 0.22f);
            path.quadTo(x + s * 0.12f, y, x + s * 0.28f, y + s * 0.14f);
            path.quadTo(x + s * 0.45f, y - s * 0.02f, x + s * 0.62f, y + s * 0.12f);
            path.quadTo(x + s * 0.8f, y + s * 0.05f, x + s, wy);
            path.quadTo(x + s * 0.45f, wy - s * 0.15f, x, y - s * 0.12f);
            path.close();
            cv.drawPath(path, p);
        }
    }

    // ---- Capodanno: fuochi d'artificio --------------------------------------------------------------------------------

    /** 4–6 fuochi che si aprono e svaniscono SOLO nelle zone vuote. */
    static final class Fireworks {
        static final long LIFE_MS = 1800;
        final int n;
        final float[] x, y;
        final long[] start;
        final int[] color;
        private final java.util.Random rnd = new java.util.Random(2027);
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] palette = {GOLD, SILVER, CONFETTI[2], CONFETTI[3], CONFETTI[4], CONFETTI[0]};
        long frames, nanos;

        Fireworks(int count) {
            n = Math.max(MIN_FIREWORKS, Math.min(MAX_FIREWORKS, count));
            x = new float[n];
            y = new float[n];
            start = new long[n];
            color = new int[n];
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        /** Fuochi finiti (o in un posto non più libero) ripartono in un altro punto libero, lontano dagli altri, sfalsati. */
        void place(java.util.List<float[]> spots, long now, float minDist) {
            for (int i = 0; i < n; i++) {
                boolean done = start[i] == 0 || now - start[i] > LIFE_MS;
                if (!done) {
                    boolean free = false;
                    for (float[] s : spots) if (Math.abs(s[0] - x[i]) < 1 && Math.abs(s[1] - y[i]) < 1) {
                        free = true;
                        break;
                    }
                    if (free) continue;
                }
                float[] s = spreadSpot(spots, x, y, n, i, minDist, rnd);
                if (s == null) {
                    start[i] = -1;
                    x[i] = y[i] = 0;
                    continue;
                }
                x[i] = s[0];
                y[i] = s[1];
                color[i] = palette[rnd.nextInt(palette.length)];
                start[i] = now + (start[i] == 0 ? i * 380L : 300 + rnd.nextInt(1200));
            }
        }

        void draw(Canvas cv, float d, float rad, long now, Rect[] skip) {
            if (!okSize(d) || !okSize(rad)) {   // 2.0.3: misure non pronte: questo giro niente
                Festive.skip("fuochi", d, rad);
                return;
            }
            long t0 = System.nanoTime();
            p.setStrokeWidth(Math.max(1, 1.6f * d));
            for (int i = 0; i < n; i++) {
                if (start[i] <= 0 || now < start[i] || now - start[i] > LIFE_MS) continue;
                if (inside(skip, x[i], y[i], rad)) continue;   // mai sopra la telecamera o l'app nel riquadro
                float tt = (now - start[i]) / (float) LIFE_MS;
                float grow = 1 - (1 - Math.min(1, tt * 1.6f)) * (1 - Math.min(1, tt * 1.6f));
                int alpha = tt < 0.5f ? 255 : (int) (255 * (1 - (tt - 0.5f) / 0.5f));
                p.setColor((alpha << 24) | (color[i] & 0xFFFFFF));
                float r1 = rad * grow, r0 = r1 * 0.35f;
                for (int k = 0; k < 18; k++) {
                    double a = k * Math.PI * 2 / 18;
                    float cx = (float) Math.cos(a), cy = (float) Math.sin(a);
                    cv.drawLine(x[i] + cx * r0, y[i] + cy * r0, x[i] + cx * r1, y[i] + cy * r1, p);
                }
            }
            frames++;
            nanos += System.nanoTime() - t0;
        }
    }
}
