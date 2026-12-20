// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * 1.4.1 (punto 1, «riquadro B»): UN SOLO calcolo per mettere CarPlay e Android Auto nel riquadro mappe. Il riquadro prende
 * la forma dell'immagine: dalla parte utile misurata (rettangolo [l,t,r,b] dello schermo virtuale dw×dh) e dalla misura
 * REALE e FINALE del pannello fw×fh:
 * <ul>
 * <li>la mappa sta in ALTO, larga quanto il pannello, alta larghezza × altezza utile / larghezza utile (stessa scala nei due
 * versi: niente bande, niente tagli, niente deformazioni); sotto, nello spazio che resta, la striscia della musica
 * (se è alta almeno minStrip, altrimenti quello spazio resta come banda sotto);</li>
 * <li>se la forma richiederebbe più altezza del pannello, la mappa usa tutta l'altezza e si centra in orizzontale, con bande
 * laterali nel colore del pannello (mai tagli); la striscia sparisce.</li>
 * </ul>
 * La TextureView è lo schermo virtuale intero ridotto con la scala s e spostato in (x, y); si vede solo la parte utile
 * (ritaglio dell'impaginazione in NavWindow). I tocchi fanno la strada al contrario (NavWindow).
 * Prima della 1.4.1 (1.4.0) c'erano tre modi (Riempi / Intera / Allarga): con la forma giusta non servono più.
 */
public final class TileFit {

    /** Risultato del calcolo. */
    public static final class Result {
        /** TextureView: posizione e misura nel pannello. */
        public int x, y, tw, th;
        public double s = 1;
        /** Mappa (parte utile mostrata) nel pannello. */
        public int mapX, mapY, mapW, mapH;
        /** Altezza della striscia della musica sotto la mappa, 0 = niente striscia. */
        public int stripH;
        /** Bande in px del pannello attorno alla mappa (striscia esclusa), per lato: sinistra, sopra, destra, sotto. */
        public int[] bands = new int[4];
        /** Ritaglio in px della parte utile, per lato (con questo calcolo sempre 0, salvo arrotondamenti). */
        public int[] crop = new int[4];

        public boolean noBands() {
            return bands[0] <= 1 && bands[1] <= 1 && bands[2] <= 1 && bands[3] <= 1;
        }

        public boolean noCrop() {
            return crop[0] <= 1 && crop[1] <= 1 && crop[2] <= 1 && crop[3] <= 1;
        }

        static String sides(int[] v) {
            String[] n = {"sinistra", "sopra", "destra", "sotto"};
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 4; i++) if (v[i] > 1) b.append(b.length() == 0 ? "" : ", ").append(n[i]).append(' ').append(v[i]).append(" px");
            return b.toString();
        }

        public String text() {
            String bs = sides(bands), cs = sides(crop);
            return "mappa " + mapW + "×" + mapH + " · scala " + String.format(java.util.Locale.ROOT, "%.3f", s)
                    + " · striscia " + (stripH > 0 ? stripH + " px" : "no") + " · bande " + (bs.isEmpty() ? "0" : bs)
                    + " · taglio " + (cs.isEmpty() ? "0" : cs);
        }
    }

    private TileFit() {}

    public static Result fit(int fw, int fh, int dw, int dh, int l, int t, int r, int b, int minStrip) {
        Result o = new Result();
        int uw = r - l, uh = b - t;
        if (fw <= 0 || fh <= 0 || dw <= 0 || dh <= 0 || uw <= 0 || uh <= 0) {
            o.tw = o.mapW = Math.max(0, fw);
            o.th = o.mapH = Math.max(0, fh);
            return o;
        }
        double s = fw / (double) uw;
        int mapH = (int) Math.round(uh * s);
        if (mapH <= fh) {
            // forma larga: mappa in alto a tutta larghezza, striscia sotto
            o.mapW = fw;
            o.mapH = mapH;
            int rest = fh - mapH;
            if (rest >= Math.max(1, minStrip)) o.stripH = rest;
            else o.bands[3] = rest;
        } else {
            // forma stretta: tutta l'altezza, centrata, bande ai lati, niente striscia
            s = fh / (double) uh;
            o.mapW = Math.min(fw, (int) Math.round(uw * s));
            o.mapH = fh;
            o.mapX = (fw - o.mapW) / 2;
            o.bands[0] = o.mapX;
            o.bands[2] = fw - o.mapW - o.mapX;
        }
        o.s = s;
        o.tw = (int) Math.round(dw * s);
        o.th = (int) Math.round(dh * s);
        o.x = o.mapX - (int) Math.round(l * s);
        o.y = o.mapY - (int) Math.round(t * s);
        // controllo dell'arrotondamento: la parte utile mostrata dentro la mappa
        double ul = o.x + l * s, ut = o.y + t * s, ur = o.x + r * s, ub = o.y + b * s;
        o.crop = new int[]{(int) Math.round(Math.max(0, o.mapX - ul) / s), (int) Math.round(Math.max(0, o.mapY - ut) / s),
                (int) Math.round(Math.max(0, ur - (o.mapX + o.mapW)) / s), (int) Math.round(Math.max(0, ub - (o.mapY + o.mapH)) / s)};
        return o;
    }
}
