package com.mg4.launcher.ui;

/**
 * 1.4.0 (punto 2a): UN SOLO calcolo per mettere CarPlay e Android Auto nel riquadro mappe. Dalla parte utile misurata
 * (rettangolo [l,t,r,b] dello schermo virtuale dw×dh) e dalla misura REALE e FINALE del riquadro fw×fh calcola scala,
 * spostamento, ritaglio e bande. La TextureView è lo schermo virtuale intero ridotto con le scale sx, sy e spostato in
 * (x, y): quello che esce dal riquadro lo taglia il riquadro. I tocchi fanno la strada al contrario (NavWindow).
 * <p>
 * Tre modi (Impostazioni → Media e navigazione → «Adattamento nel riquadro»):
 * <ul>
 * <li>RIEMPI (di serie): riempie tutto il riquadro senza bande e senza deformare (scala = la maggiore delle due); il
 * ritaglio in larghezza va dalla parte opposta all'ancoraggio (di serie a sinistra: la colonna con la barra di CarPlay /
 * l'ora di Android Auto resta sempre intera), quello in altezza va in basso (la parte alta con «Search» e le
 * indicazioni resta intera);</li>
 * <li>INTERA: si vede tutto, centrata, bande uguali sopra e sotto (o ai lati);</li>
 * <li>ALLARGA: riempie senza tagliare, deformando (scala diversa in larghezza e in altezza).</li>
 * </ul>
 * Prima della 1.4.0 (1.3.9) la parte utile si adattava alla larghezza e restava una banda di 135 px in basso.
 */
public final class TileFit {
    public static final int FILL = 0, WHOLE = 1, STRETCH = 2;
    public static final int ANCHOR_LEFT = 0, ANCHOR_CENTER = 1, ANCHOR_RIGHT = 2;
    public static final String[] MODE_NAMES = {"Riempi", "Intera", "Allarga"};
    public static final String[] ANCHOR_NAMES = {"sinistra", "centro", "destra"};

    /** Risultato del calcolo. */
    public static final class Result {
        public int mode, anchor;
        /** TextureView: posizione e misura nel riquadro. */
        public int x, y, tw, th;
        public double sx, sy;
        /** Parte utile mostrata, nel riquadro: [l,t,r,b] (dentro 0..fw, 0..fh). */
        public int sl, st, sr, sb;
        /** Ritaglio in px del video (parte utile), per lato: sinistra, sopra, destra, sotto. */
        public int[] crop = new int[4];
        /** Bande in px del riquadro, per lato. */
        public int[] bands = new int[4];

        public boolean noBands() {
            return bands[0] <= 1 && bands[1] <= 1 && bands[2] <= 1 && bands[3] <= 1;
        }

        public boolean noCrop() {
            return crop[0] <= 1 && crop[1] <= 1 && crop[2] <= 1 && crop[3] <= 1;
        }

        static String sides(int[] v, String unit) {
            String[] n = {"sinistra", "sopra", "destra", "sotto"};
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 4; i++) if (v[i] > 1) b.append(b.length() == 0 ? "" : ", ").append(n[i]).append(' ').append(v[i]).append(unit);
            return b.length() == 0 ? "nessuno" : b.toString();
        }

        public String text() {
            String sc = mode == STRETCH ? String.format(java.util.Locale.ROOT, "%.3f×%.3f", sx, sy) : String.format(java.util.Locale.ROOT, "%.3f", sx);
            return MODE_NAMES[mode] + (mode == FILL ? " (ancoraggio " + ANCHOR_NAMES[anchor] + ")" : "") + " · scala " + sc
                    + " · ritaglio " + sides(crop, " px") + " · bande " + sides(bands, " px").replace("nessuno", "nessuna");
        }
    }

    private TileFit() {}

    public static Result fit(int fw, int fh, int dw, int dh, int l, int t, int r, int b, int mode, int anchor) {
        Result o = new Result();
        o.mode = mode < FILL || mode > STRETCH ? FILL : mode;
        o.anchor = anchor < ANCHOR_LEFT || anchor > ANCHOR_RIGHT ? ANCHOR_LEFT : anchor;
        int uw = r - l, uh = b - t;
        if (fw <= 0 || fh <= 0 || dw <= 0 || dh <= 0 || uw <= 0 || uh <= 0) {
            o.tw = Math.max(0, fw);
            o.th = Math.max(0, fh);
            o.sx = o.sy = 1;
            o.sr = fw;
            o.sb = fh;
            return o;
        }
        double sx, sy, ox, oy;   // ox, oy: angolo della parte utile nel riquadro
        if (o.mode == STRETCH) {
            sx = fw / (double) uw;
            sy = fh / (double) uh;
            ox = oy = 0;
        } else {
            double s = o.mode == FILL ? Math.max(fw / (double) uw, fh / (double) uh) : Math.min(fw / (double) uw, fh / (double) uh);
            sx = sy = s;
            double ex = fw - uw * s, ey = fh - uh * s;   // < 0 = ritaglio, > 0 = bande
            if (o.mode == WHOLE) {
                ox = ex / 2;
                oy = ey / 2;
            } else {
                ox = o.anchor == ANCHOR_LEFT ? 0 : o.anchor == ANCHOR_CENTER ? ex / 2 : ex;
                oy = 0;   // in altezza resta intera la parte alta (barra di stato, «Search», indicazioni): si taglia sotto
            }
        }
        o.sx = sx;
        o.sy = sy;
        o.x = (int) Math.round(ox - l * sx);
        o.y = (int) Math.round(oy - t * sy);
        o.tw = (int) Math.round(dw * sx);
        o.th = (int) Math.round(dh * sy);
        double ul = ox, ut = oy, ur = ox + uw * sx, ub = oy + uh * sy;
        o.sl = (int) Math.round(Math.max(0, ul));
        o.st = (int) Math.round(Math.max(0, ut));
        o.sr = (int) Math.round(Math.min(fw, ur));
        o.sb = (int) Math.round(Math.min(fh, ub));
        o.bands = new int[]{o.sl, o.st, fw - o.sr, fh - o.sb};
        o.crop = new int[]{(int) Math.round(Math.max(0, -ul) / sx), (int) Math.round(Math.max(0, -ut) / sy),
                (int) Math.round(Math.max(0, ur - fw) / sx), (int) Math.round(Math.max(0, ub - fh) / sy)};
        return o;
    }
}
