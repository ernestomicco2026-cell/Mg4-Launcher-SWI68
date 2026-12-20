// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * 1.4.2 (punto 3): misura della parte utile di CarPlay e Android Auto nel riquadro, SENZA Android (si prova in tests/).
 * <p>
 * Nella 1.4.1 la fascia vuota si vedeva ancora per tre motivi: con un rettangolo di SurfaceFlinger più piccolo dello
 * schermo virtuale i pixel non si guardavano (il nero di Android Auto dentro quel rettangolo restava); con SurfaceFlinger
 * intero e i pixel non letti si usava lo schermo virtuale intero; la barra di «solo la mappa» fissava la parte utile allo
 * schermo intero prima della misura. Adesso:
 * <ul>
 * <li>parte utile = rettangolo di SurfaceFlinger (se letto) MENO le fasce vuote trovate nei pixel DENTRO quel rettangolo,
 * sui 4 lati;</li>
 * <li>pixel non leggibili o immagine tutta di un colore: si resta in attesa, tranne con un rettangolo di SurfaceFlinger
 * più piccolo dello schermo virtuale (si usa e si rimisura); MAI lo schermo virtuale intero per ripiego;</li>
 * <li>una fascia vale solo se tocca il bordo, è uguale su almeno il 98% della riga (o colonna) e il suo colore è nero,
 * lilla o quello della fascia di prima: una mappa scura (notte, galleria, mare) non è una fascia;</li>
 * <li>una misura nuova sostituisce la vecchia solo se due letture di fila sono uguali ({@link Confirm}).</li>
 * </ul>
 */
public final class TileMeasure {
    /** Tolleranza per canale (rumore della compressione video) e parte della riga che deve essere uguale. */
    static final int TOL = 12;
    static final float SAME_PART = 0.98f;
    /** Una fascia oltre 1/3 del suo lato non si toglie (vale per lato, anche con il nero sopra E sotto). */
    static final float MAX_BAND_PART = 1f / 3f;
    /** Misura minima della parte utile (px dello schermo virtuale). */
    static final int MIN_SIDE = 100;
    /** Differenza ammessa tra due letture «uguali» (px dello schermo virtuale). */
    static final int SAME_PX = 4;

    private TileMeasure() {}

    static int r(int c) {
        return (c >> 16) & 255;
    }

    static int g(int c) {
        return (c >> 8) & 255;
    }

    static int b(int c) {
        return c & 255;
    }

    static boolean near(int a, int c, int tol) {
        return Math.abs(r(a) - r(c)) <= tol && Math.abs(g(a) - g(c)) <= tol && Math.abs(b(a) - b(c)) <= tol;
    }

    /** Nero (o quasi): tutti i canali bassi. */
    static boolean blackish(int c) {
        return r(c) <= 40 && g(c) <= 40 && b(c) <= 40;
    }

    /** Lilla/viola (la fascia di CarPlay, di giorno e di notte): blu e rosso sopra il verde. */
    static boolean lilac(int c) {
        return b(c) >= g(c) + 15 && r(c) >= g(c) + 5 && b(c) >= 40;
    }

    /** Colore mediano (per canale) di n valori. */
    static int median(int[] v, int n) {
        if (n <= 0) return 0;
        int[] rr = new int[n], gg = new int[n], bb = new int[n];
        for (int i = 0; i < n; i++) {
            rr[i] = r(v[i]);
            gg[i] = g(v[i]);
            bb[i] = b(v[i]);
        }
        java.util.Arrays.sort(rr);
        java.util.Arrays.sort(gg);
        java.util.Arrays.sort(bb);
        return 0xFF000000 | (rr[n / 2] << 16) | (gg[n / 2] << 8) | bb[n / 2];
    }

    /** Fasce vuote trovate: spessore {sinistra, sopra, destra, sotto} e colore di ognuna; ignorate = fascia oltre 1/3. */
    public static final class Bands {
        public final int[] size = new int[4];
        public final int[] color = new int[4];
        public boolean ignored;
        /** Immagine tutta di un colore (niente da misurare). */
        public boolean uniform;

        public boolean none() {
            return size[0] == 0 && size[1] == 0 && size[2] == 0 && size[3] == 0;
        }

        static final String[] SIDE = {"sinistra", "sopra", "destra", "sotto"};

        /** «sopra 80 px #8E7CC3, sotto 40 px #000000» o «nessuna». */
        public String text(float scaleX, float scaleY) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                if (size[i] == 0) continue;
                int px = Math.round(size[i] * (i % 2 == 0 ? scaleX : scaleY));
                sb.append(sb.length() == 0 ? "" : ", ").append(SIDE[i]).append(' ').append(px).append(" px ")
                        .append(String.format(java.util.Locale.US, "#%06X", color[i] & 0xFFFFFF));
            }
            if (ignored) sb.append(sb.length() == 0 ? "" : " · ").append("fascia oltre 1/3 ignorata");
            return sb.length() == 0 ? "nessuna" : sb.toString();
        }
    }

    /** Riga (o colonna) y di un rettangolo [x0,x1)×[y0,y1): colori uguali al riferimento per almeno il 98%. */
    private static boolean lineSame(int[] px, int w, boolean row, int at, int from, int to, int ref) {
        int n = to - from, bad = 0, maxBad = Math.max(0, Math.round(n * (1 - SAME_PART)));
        for (int k = from; k < to; k++) {
            int c = row ? px[at * w + k] : px[k * w + at];
            if (!near(c, ref, TOL) && ++bad > maxBad) return false;
        }
        return true;
    }

    /** Colore di riferimento della riga/colonna di bordo: la mediana, non un pixel solo. */
    private static int lineRef(int[] px, int w, boolean row, int at, int from, int to) {
        int n = to - from;
        int[] v = new int[n];
        for (int k = 0; k < n; k++) v[k] = row ? px[at * w + from + k] : px[(from + k) * w + at];
        return median(v, n);
    }

    /** Il colore può essere quello di una fascia vuota: nero, lilla, o lo stesso della fascia di prima su quel lato. */
    static boolean bandColor(int c, int prev) {
        return blackish(c) || lilac(c) || prev != 0 && near(c, prev, TOL);
    }

    /**
     * Fasce vuote ai 4 bordi del rettangolo rect = {x0,y0,x1,y1} dell'immagine px (w×h). prevColor (4 colori, 0 = nessuno)
     * sono i colori delle fasce della misura precedente. null se il rettangolo non è valido.
     */
    public static Bands bands(int[] px, int w, int h, int[] rect, int[] prevColor) {
        if (px == null || w < 3 || h < 3 || px.length < w * h) return null;
        int x0 = 0, y0 = 0, x1 = w, y1 = h;
        if (rect != null) {
            x0 = Math.max(0, rect[0]);
            y0 = Math.max(0, rect[1]);
            x1 = Math.min(w, rect[2]);
            y1 = Math.min(h, rect[3]);
        }
        if (x1 - x0 < 3 || y1 - y0 < 3) return null;
        Bands res = new Bands();
        // tutta di un colore (anche nero puro: schermo vuoto, superficie appena cambiata) → niente da misurare
        int all = lineRef(px, w, true, (y0 + y1) / 2, x0, x1);
        boolean uniform = true;
        for (int y = y0; y < y1 && uniform; y += Math.max(1, (y1 - y0) / 24)) if (!lineSame(px, w, true, y, x0, x1, all)) uniform = false;
        for (int x = x0; x < x1 && uniform; x += Math.max(1, (x1 - x0) / 24)) if (!lineSame(px, w, false, x, y0, y1, all)) uniform = false;
        if (uniform) {
            res.uniform = true;
            return res;
        }
        int[] prev = prevColor == null ? new int[4] : prevColor;
        // sopra
        int ref = lineRef(px, w, true, y0, x0, x1), n = 0;
        if (bandColor(ref, prev[1])) while (y0 + n < y1 && lineSame(px, w, true, y0 + n, x0, x1, ref)) n++;
        res.size[1] = n;
        res.color[1] = ref;
        // sotto
        ref = lineRef(px, w, true, y1 - 1, x0, x1);
        n = 0;
        if (bandColor(ref, prev[3])) while (y1 - 1 - n >= y0 && lineSame(px, w, true, y1 - 1 - n, x0, x1, ref)) n++;
        res.size[3] = n;
        res.color[3] = ref;
        // le colonne si guardano solo tra le fasce sopra e sotto (il nero sopra non conta come colonna)
        int cy0 = y0 + res.size[1], cy1 = y1 - res.size[3];
        if (cy1 - cy0 >= 3) {
            ref = lineRef(px, w, false, x0, cy0, cy1);
            n = 0;
            if (bandColor(ref, prev[0])) while (x0 + n < x1 && lineSame(px, w, false, x0 + n, cy0, cy1, ref)) n++;
            res.size[0] = n;
            res.color[0] = ref;
            ref = lineRef(px, w, false, x1 - 1, cy0, cy1);
            n = 0;
            if (bandColor(ref, prev[2])) while (x1 - 1 - n >= x0 && lineSame(px, w, false, x1 - 1 - n, cy0, cy1, ref)) n++;
            res.size[2] = n;
            res.color[2] = ref;
        }
        int bw = x1 - x0, bh = y1 - y0;
        for (int i = 0; i < 4; i++) {
            int side = i % 2 == 0 ? bw : bh;
            if (res.size[i] > side * MAX_BAND_PART) {
                res.size[i] = 0;
                res.ignored = true;
            }
            if (res.size[i] == 0) res.color[i] = 0;
        }
        return res;
    }

    /** Esito di una misura: parte utile nello schermo virtuale (null = in attesa) e come. */
    public static final class Result {
        public int[] useful;
        public String how = "";
        public Bands bands;
        /** Il rettangolo di SurfaceFlinger, già tagliato allo schermo virtuale (null = non letto o non credibile). */
        public int[] sf;
    }

    /**
     * Sceglie la parte utile.
     *
     * @param dw,dh  misura dello schermo virtuale
     * @param sfFull rettangolo pieno del video da SurfaceFlinger (null = non letto); può uscire dallo schermo virtuale
     * @param px     pixel dell'immagine dello schermo virtuale ridotta a pw×ph (null = non letti)
     * @param prev   colori delle fasce della misura precedente (o null)
     */
    public static Result choose(int dw, int dh, int[] sfFull, int[] px, int pw, int ph, int[] prev, String pixWhy) {
        Result res = new Result();
        int[] sf = null;
        if (sfFull != null) {
            int l = Math.max(0, sfFull[0]), t = Math.max(0, sfFull[1]), rr = Math.min(dw, sfFull[2]), bb = Math.min(dh, sfFull[3]);
            if (rr - l >= MIN_SIDE && bb - t >= MIN_SIDE && t <= dh * MAX_BAND_PART) sf = new int[]{l, t, rr, bb};
        }
        res.sf = sf;
        boolean sfWhole = sf != null && sf[0] <= 4 && sf[1] <= 4 && dw - sf[2] <= 4 && dh - sf[3] <= 4;
        int[] base = sf != null ? sf : new int[]{0, 0, dw, dh};
        Bands bd = null;
        if (px != null && pw > 0 && ph > 0) {
            float sx = pw / (float) dw, sy = ph / (float) dh;
            int[] rect = {Math.round(base[0] * sx), Math.round(base[1] * sy), Math.round(base[2] * sx), Math.round(base[3] * sy)};
            bd = bands(px, pw, ph, rect, prev);
            if (bd != null && !bd.uniform) {
                int[] u = {
                        base[0] + Math.round(bd.size[0] / sx),
                        base[1] + Math.round(bd.size[1] / sy),
                        base[2] - Math.round(bd.size[2] / sx),
                        base[3] - Math.round(bd.size[3] / sy)};
                if (u[2] - u[0] >= MIN_SIDE && u[3] - u[1] >= MIN_SIDE) {
                    res.useful = u;
                    res.bands = bd;
                    res.how = sf == null ? "pixel" : "SurfaceFlinger + pixel";
                    return res;
                }
                pixWhy = "parte utile troppo piccola dopo le fasce";
            } else if (bd != null) {
                pixWhy = "immagine tutta di un colore";
            }
        }
        res.bands = bd;
        if (sf != null && !sfWhole) {
            // il rettangolo più piccolo dello schermo virtuale si può usare; si rimisura coi pixel appena si può
            res.useful = sf;
            res.how = "SurfaceFlinger (pixel non letti: " + (pixWhy == null ? "?" : pixWhy) + ")";
            return res;
        }
        res.useful = null;   // MAI lo schermo virtuale intero per ripiego
        res.how = "in attesa (" + (sf == null ? "SurfaceFlinger non letto" : "SurfaceFlinger intero") + " · pixel: " + (pixWhy == null ? "?" : pixWhy) + ")";
        return res;
    }

    /** Due rettangoli uguali a meno di 4 px per lato. */
    public static boolean same(int[] a, int[] c) {
        if (a == null || c == null) return a == c;
        for (int i = 0; i < 4; i++) if (Math.abs(a[i] - c[i]) > SAME_PX) return false;
        return true;
    }

    /** Una misura nuova vale solo se due letture di fila sono uguali (niente salti). */
    public static final class Confirm {
        private int[] candidate;

        /** Nuova lettura (null = in attesa): restituisce la parte utile da usare adesso, o null se va tenuta quella di prima. */
        public int[] offer(int[] reading, int[] current) {
            if (reading == null) {
                candidate = null;
                return null;
            }
            if (same(reading, current)) {
                candidate = null;
                return null;   // niente di nuovo
            }
            if (candidate != null && same(reading, candidate)) {
                candidate = null;
                return reading;
            }
            candidate = reading.clone();
            return null;
        }

        public boolean pending() {
            return candidate != null;
        }

        public void reset() {
            candidate = null;
        }
    }

    // ---- 1.3.9 / 1.4.2: barra delle scorciatoie (opzione «Nel riquadro solo la mappa») ------------------------------
    /** Barra a sinistra: al massimo 1/4 della larghezza. */
    public static final float MAX_BAR_PART = 0.25f;

    /**
     * Bordo destro della colonna di sinistra, dai colori dell'immagine: media dei colori di ogni colonna; la barra è la
     * zona a sinistra con il salto di colore più forte tra il 3% e il 25% della larghezza, e quel salto deve essere netto
     * (almeno 3 volte la media dei salti, il secondo salto meno della metà). 0 se non c'è una barra chiara.
     */
    public static int barEdge(int[] px, int w, int h) {
        if (px == null || w < 40 || h < 10 || px.length < w * h) return 0;
        float[][] mean = new float[w][3];
        for (int x = 0; x < w; x++) {
            float rr = 0, gg = 0, bb = 0;
            for (int y = 0; y < h; y++) {
                int c = px[y * w + x];
                rr += r(c);
                gg += g(c);
                bb += b(c);
            }
            mean[x][0] = rr / h;
            mean[x][1] = gg / h;
            mean[x][2] = bb / h;
        }
        int from = Math.max(2, Math.round(w * 0.03f)), to = Math.round(w * MAX_BAR_PART);
        float best = 0, sum = 0;
        int bestX = 0, n = 0;
        for (int x = 1; x < w; x++) {
            float d = Math.abs(mean[x][0] - mean[x - 1][0]) + Math.abs(mean[x][1] - mean[x - 1][1]) + Math.abs(mean[x][2] - mean[x - 1][2]);
            sum += d;
            n++;
            if (x >= from && x <= to && d > best) {
                best = d;
                bestX = x;
            }
        }
        float avg = n == 0 ? 0 : sum / n;
        float second = 0;
        for (int x = Math.max(1, from); x <= to && x < w; x++) {
            if (Math.abs(x - bestX) <= 3) continue;
            float d = Math.abs(mean[x][0] - mean[x - 1][0]) + Math.abs(mean[x][1] - mean[x - 1][1]) + Math.abs(mean[x][2] - mean[x - 1][2]);
            if (d > second) second = d;
        }
        return best >= 12 && best >= 3 * avg && second < best / 2 ? bestX : 0;
    }

    /**
     * Quanto togliere a sinistra con «solo la mappa». La barra si misura solo DOPO la parte utile (useful != null) e non
     * la cambia mai. measured = misura dai colori (0 = non chiara); saved = larghezza salvata con la parte utile
     * savedUseful dello stesso pacchetto. Su Android Auto (carplay = false) si toglie solo con una misura chiara.
     * Restituisce {px da togliere, codice del motivo}: 0 misurata, 1 salvata, 2 niente (non chiara), 3 niente (Android Auto
     * senza misura chiara), 4 niente (troppo larga), 5 niente (parte utile non ancora misurata).
     */
    public static int[] barCut(int[] useful, int measured, int saved, int[] savedUseful, boolean carplay) {
        if (useful == null) return new int[]{0, 5};
        int width = useful[2] - useful[0];
        int use;
        int why;
        if (measured > 0) {
            use = measured;
            why = 0;
        } else if (!carplay) {
            return new int[]{0, 3};
        } else if (saved > 0 && same(useful, savedUseful)) {
            use = saved;
            why = 1;
        } else {
            return new int[]{0, 2};
        }
        if (use > width * MAX_BAR_PART) return new int[]{0, 4};
        return new int[]{use, why};
    }
}
