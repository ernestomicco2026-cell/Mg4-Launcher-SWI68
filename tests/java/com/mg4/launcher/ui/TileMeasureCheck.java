// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * 1.4.2 (punto 3): prove della misura del riquadro (TileMeasure) con immagini costruite come nelle foto degli utenti.
 * Le lancia tests/test_riquadro.py. Immagini ridotte come sull'auto: 480 px di larghezza, 720 di altezza.
 */
public final class TileMeasureCheck {
    static int failed;
    static final int DW = 1920, DH = 720, PW = 480, PH = 720;
    static final int LILAC_DAY = 0xFFB9A7E0, LILAC_NIGHT = 0xFF4B3F6B, BLACK = 0xFF000000, DARKGREY = 0xFF151515;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK " : "FALLITA ") + name + (ok ? "" : ": " + why));
        if (!ok) failed++;
    }

    static java.util.Random rnd = new java.util.Random(42);

    /** Mappa finta: strade e isolati di colori diversi (giorno), o quasi nera con strade grigie (notte). */
    static int[] map(boolean night) {
        int[] px = new int[PW * PH];
        for (int y = 0; y < PH; y++)
            for (int x = 0; x < PW; x++) {
                int base = night ? 0xFF10141A : 0xFFE8E4D8;
                if ((x / 37 + y / 53) % 3 == 0) base = night ? 0xFF1E2630 : 0xFFCDE6C4;
                if (x % 61 < 4 || y % 47 < 3) base = night ? 0xFF5A6270 : 0xFFFFFFFF;
                if ((x + 2 * y) % 97 < 3) base = night ? 0xFF8A6D3B : 0xFFF2C14E;
                px[y * PW + x] = base;
            }
        return px;
    }

    /** Fascia (con rumore della compressione video) sulle righe [y0,y1) e colonne [x0,x1). */
    static void fill(int[] px, int x0, int y0, int x1, int y1, int c, int noise) {
        for (int y = y0; y < y1; y++)
            for (int x = x0; x < x1; x++) {
                int n = noise == 0 ? 0 : rnd.nextInt(2 * noise + 1) - noise;
                int r = clamp(((c >> 16) & 255) + n), g = clamp(((c >> 8) & 255) + n), b = clamp((c & 255) + n);
                px[y * PW + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
    }

    static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    static String s(int[] u) {
        return u == null ? "null" : "[" + u[0] + "," + u[1] + "][" + u[2] + "," + u[3] + "]";
    }

    static boolean near(int[] u, int l, int t, int r, int b) {
        return u != null && Math.abs(u[0] - l) <= 8 && Math.abs(u[1] - t) <= 4 && Math.abs(u[2] - r) <= 8 && Math.abs(u[3] - b) <= 4;
    }

    public static void main(String[] a) {
        // CarPlay: fascia lilla 80 px in alto, di giorno e di notte; SurfaceFlinger intero (il caso che nella 1.4.1 passava)
        for (int k = 0; k < 2; k++) {
            int[] px = map(k == 1);
            fill(px, 0, 0, PW, 80, k == 0 ? LILAC_DAY : LILAC_NIGHT, 5);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, new int[]{0, 0, DW, DH}, px, PW, PH, null, null);
            check("CarPlay fascia lilla 80 px (" + (k == 0 ? "giorno" : "notte") + ")", near(r.useful, 0, 80, DW, DH), s(r.useful) + " " + r.how);
        }
        // CarPlay con SurfaceFlinger [0,80][1920,720] e niente fascia dentro: si usa quello
        {
            int[] px = map(false);
            fill(px, 0, 0, PW, 80, LILAC_DAY, 0);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, new int[]{0, 80, DW, DH}, px, PW, PH, null, null);
            check("CarPlay SurfaceFlinger [0,80] + pixel", near(r.useful, 0, 80, DW, DH) && r.how.equals("SurfaceFlinger + pixel"), s(r.useful) + " " + r.how);
        }
        // Android Auto 1920×640 dentro SurfaceFlinger [0,80][1920,720] con nero sopra e sotto (16:9: 1138 di altezza... qui 90 + 90)
        {
            int[] px = map(false);
            fill(px, 0, 0, PW, 80, LILAC_DAY, 0);
            fill(px, 0, 80, PW, 170, BLACK, 4);
            fill(px, 0, 630, PW, 720, DARKGREY, 4);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, new int[]{0, 80, DW, DH}, px, PW, PH, null, null);
            check("Android Auto nero sopra e sotto dentro SurfaceFlinger", near(r.useful, 0, 170, DW, 630), s(r.useful) + " " + r.how + " " + (r.bands == null ? "" : r.bands.text(4, 1)));
        }
        // Android Auto con nero solo sopra (gundam-70): contenuto spostato in basso
        {
            int[] px = map(false);
            fill(px, 0, 0, PW, 200, BLACK, 6);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, new int[]{0, -180, DW, 900}, px, PW, PH, null, null);
            check("Android Auto nero solo sopra (gundam-70)", near(r.useful, 0, 200, DW, DH), s(r.useful) + " " + r.how);
        }
        // foto di danlotfy: lilla chiaro (188,166,194 nella foto) sopra la barra di CarPlay
        {
            int[] px = map(false);
            fill(px, 0, 0, PW, 80, 0xFFBCA6C2, 6);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, new int[]{0, 0, DW, DH}, px, PW, PH, null, null);
            check("CarPlay lilla della foto di danlotfy", near(r.useful, 0, 80, DW, DH), s(r.useful) + " " + r.how);
        }
        // foto di gundam-70: nero blu scuro (8,11,27) sopra e una banda scura a destra
        {
            int[] px = map(false);
            fill(px, 0, 0, PW, 220, 0xFF080B1B, 6);
            fill(px, 450, 220, PW, PH, 0xFF161A25, 4);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, new int[]{0, -180, DW, 900}, px, PW, PH, null, null);
            check("Android Auto della foto di gundam-70 (sopra e a destra)", near(r.useful, 0, 220, 1800, DH), s(r.useful) + " " + r.how);
        }
        // nero oltre 1/3 per lato: non si toglie (limite per lato)
        {
            int[] px = map(false);
            fill(px, 0, 0, PW, 300, BLACK, 0);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, null, px, PW, PH, null, null);
            check("fascia oltre 1/3 non tolta", near(r.useful, 0, 0, DW, DH) && r.bands.ignored, s(r.useful));
        }
        // mappa notturna quasi nera senza fasce: nessuna fascia
        {
            int[] px = map(true);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, null, px, PW, PH, null, null);
            check("mappa notturna: nessuna fascia", near(r.useful, 0, 0, DW, DH) && r.bands.none(), s(r.useful) + " " + (r.bands == null ? "" : r.bands.text(4, 1)));
        }
        // mappa con il mare (colore uniforme non nero e non lilla) in alto: non è una fascia
        {
            int[] px = map(false);
            fill(px, 0, 0, PW, 150, 0xFFAAD3DF, 2);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, null, px, PW, PH, null, null);
            check("mare azzurro in alto: non è una fascia", near(r.useful, 0, 0, DW, DH), s(r.useful));
        }
        // immagine tutta di un colore: in attesa
        {
            int[] px = new int[PW * PH];
            java.util.Arrays.fill(px, BLACK);
            TileMeasure.Result r = TileMeasure.choose(DW, DH, new int[]{0, 0, DW, DH}, px, PW, PH, null, null);
            check("immagine tutta nera: in attesa", r.useful == null, s(r.useful) + " " + r.how);
        }
        // immagine non leggibile + SurfaceFlinger intero: in attesa (mai lo schermo intero)
        {
            TileMeasure.Result r = TileMeasure.choose(DW, DH, new int[]{0, 0, DW, DH}, null, 0, 0, null, "immagine non disponibile");
            check("SurfaceFlinger intero + pixel falliti: in attesa", r.useful == null, s(r.useful) + " " + r.how);
        }
        // immagine non leggibile + SurfaceFlinger [0,80]: si usa SurfaceFlinger
        {
            TileMeasure.Result r = TileMeasure.choose(DW, DH, new int[]{0, 80, DW, DH}, null, 0, 0, null, "superficie nuova");
            check("SurfaceFlinger [0,80] + pixel falliti: SurfaceFlinger", near(r.useful, 0, 80, DW, DH), s(r.useful) + " " + r.how);
        }
        // niente di niente: in attesa
        {
            TileMeasure.Result r = TileMeasure.choose(DW, DH, null, null, 0, 0, null, "immagine non disponibile");
            check("niente letto: in attesa", r.useful == null, s(r.useful));
        }
        // conferma: una lettura diversa non cambia subito, due uguali sì; un salto isolato resta fuori
        {
            TileMeasure.Confirm c = new TileMeasure.Confirm();
            int[] cur = null;
            int[] r1 = c.offer(new int[]{0, 80, 1920, 720}, cur);
            int[] r2 = c.offer(new int[]{0, 81, 1920, 720}, cur);
            cur = r2;
            int[] r3 = c.offer(new int[]{472, 20, 1920, 720}, cur);
            int[] r4 = c.offer(new int[]{0, 80, 1920, 720}, cur);
            int[] r5 = c.offer(null, cur);
            check("conferma con due letture uguali", r1 == null && r2 != null && r3 == null && r4 == null && r5 == null,
                    s(r1) + " " + s(r2) + " " + s(r3) + " " + s(r4));
        }
        // barra di «solo la mappa»: mai prima della misura, salvata solo con la stessa parte utile, AA solo se chiara
        {
            int[] u = {0, 80, 1920, 720};
            int[] before = TileMeasure.barCut(null, 192, 192, u, true);
            int[] cp = TileMeasure.barCut(u, 0, 192, new int[]{0, 80, 1920, 720}, true);
            int[] cpOther = TileMeasure.barCut(u, 0, 192, new int[]{0, 0, 1920, 720}, true);
            int[] aa = TileMeasure.barCut(u, 0, 444, u, false);
            int[] aaClear = TileMeasure.barCut(u, 208, 0, null, false);
            int[] wide = TileMeasure.barCut(u, 600, 0, null, true);
            check("barra: regole 1.4.2", before[0] == 0 && cp[0] == 192 && cpOther[0] == 0 && aa[0] == 0 && aaClear[0] == 208 && wide[0] == 0,
                    before[0] + " " + cp[0] + " " + cpOther[0] + " " + aa[0] + " " + aaClear[0] + " " + wide[0]);
        }
        // barra dai colori: CarPlay con colonna scura a sinistra
        {
            int w = 400, h = 100;
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) px[y * w + x] = x < 48 ? 0xFF202020 : ((x / 20 + y / 20) % 2 == 0 ? 0xFFE0E0E0 : 0xFFD8D8D8);
            int e = TileMeasure.barEdge(px, w, h);
            check("barra di CarPlay dai colori", Math.abs(e - 48) <= 1, "bordo " + e);
        }
        System.out.println(failed == 0 ? "TUTTE OK" : failed + " FALLITE");
        System.exit(failed == 0 ? 0 : 1);
    }
}
