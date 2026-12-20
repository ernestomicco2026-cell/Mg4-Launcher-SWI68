// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * 1.4.0 (punto 2c): regolazioni del riquadro mappe da remoto, file releases/riquadro.json di questo repository, letto
 * insieme a latest.json (stessa regola) e tenuto in cache. Formato:
 * <pre>
 * {"versione": 2,
 *  "tutte": {"carplay": {"margini": {"sinistra": 0, "sopra": 0, "destra": 0, "sotto": 0}},
 *            "androidauto": {...}, "altre": {...}},
 *  "SWI68": {"carplay": {...}}}
 * </pre>
 * Per ogni app vale prima la variante (SWI68, SWI69, SWI132, SWI133), poi «tutte». Margini (fasce da togliere dalla parte
 * utile) interi da 0 a 1/4 del lato. Valori fuori limite o file rotto = ignorati con una riga di log (riquadro.json).
 * 1.4.1 (punto 1): restano solo i margini. I campi «modo» e «ancoraggio» della 1.4.0 si accettano ancora (file vecchio
 * in cache) ma non contano più: il riquadro prende la forma dell'immagine (TileFit).
 */
public final class TileConfig {
    /** Variante di questo repository. */
    public static final String VARIANT = "SWI68";
    static final String K_CACHE = "riquadroJson";
    private static volatile JSONObject cache;
    private static volatile boolean loaded;

    private TileConfig() {}

    /** Regolazione per un'app: margini per lato e fonte. */
    public static final class Entry {
        public int[] margins = new int[4];
        public String source = "serie";
    }

    /** Chiave dell'app nel file. */
    public static String appKey(String pkg) {
        if (pkg == null) return "altre";
        String p = pkg.toLowerCase(java.util.Locale.ROOT);
        if (p.contains("carplay")) return "carplay";
        if (p.contains("androidauto")) return "androidauto";
        return "altre";
    }

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
    }

    /** Testo scaricato: si controlla e, se valido, si tiene in cache. */
    public static void store(Context c, String text) {
        try {
            JSONObject o = new JSONObject(text);
            String why = check(o);
            if (why != null) {
                Diag.put("riquadro.json", "ignorato: " + why + " (resta quello di prima)");
                return;
            }
            String old = sp(c).getString(K_CACHE, "");
            if (!old.equals(o.toString())) {
                sp(c).edit().putString(K_CACHE, o.toString()).apply();
                Diag.put("riquadro.json", "nuovo, salvato: " + summary(o));
            }
            cache = o;
            loaded = true;
        } catch (Exception e) {
            Diag.put("riquadro.json", "rotto, ignorato (" + e.getClass().getSimpleName() + "): resta quello di prima");
        }
    }

    /** Controllo del file intero: null = valido, altrimenti il primo problema. */
    static String check(JSONObject o) {
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (k.equals("versione")) continue;
            if (!k.equals("tutte") && !k.matches("SWI\\d{2,3}")) return "chiave sconosciuta «" + k + "»";
            JSONObject v = o.optJSONObject(k);
            if (v == null) return "«" + k + "» non è un oggetto";
            java.util.Iterator<String> ap = v.keys();
            while (ap.hasNext()) {
                String a = ap.next();
                if (!a.equals("carplay") && !a.equals("androidauto") && !a.equals("altre")) return "app sconosciuta «" + a + "» in " + k;
                JSONObject e = v.optJSONObject(a);
                if (e == null) return k + "." + a + " non è un oggetto";
                String w = checkEntry(e);
                if (w != null) return k + "." + a + ": " + w;
            }
        }
        return null;
    }

    static String checkEntry(JSONObject e) {
        java.util.Iterator<String> it = e.keys();
        while (it.hasNext()) {
            String f = it.next();
            switch (f) {
                case "modo":         // 1.4.0: non conta più (1.4.1), si accetta solo per il file vecchio
                case "ancoraggio":
                    if (!(e.opt(f) instanceof String)) return f + " non è un testo";
                    break;
                case "margini": {
                    JSONObject m = e.optJSONObject(f);
                    if (m == null) return "margini non è un oggetto";
                    java.util.Iterator<String> mi = m.keys();
                    while (mi.hasNext()) {
                        String side = mi.next();
                        if (sideOf(side) < 0) return "lato «" + side + "» non previsto";
                        Object v = m.opt(side);
                        if (!(v instanceof Integer) || (Integer) v < 0 || (Integer) v > 480) return "margine " + side + " = " + v + " fuori limite";
                    }
                    break;
                }
                default:
                    return "campo «" + f + "» non previsto";
            }
        }
        return null;
    }

    static int sideOf(String s) {
        switch (s) {
            case "sinistra": return 0;
            case "sopra": return 1;
            case "destra": return 2;
            case "sotto": return 3;
            default: return -1;
        }
    }

    static String summary(JSONObject o) {
        StringBuilder b = new StringBuilder();
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (k.equals("versione")) continue;
            b.append(b.length() == 0 ? "" : " · ").append(k).append(' ').append(o.optJSONObject(k));
        }
        return b.length() == 0 ? "vuoto" : b.toString();
    }

    static JSONObject current(Context c) {
        if (!loaded) {
            loaded = true;
            try {
                String s = sp(c).getString(K_CACHE, "");
                if (!s.isEmpty()) {
                    JSONObject o = new JSONObject(s);
                    if (check(o) == null) cache = o;
                }
            } catch (Exception ignored) {
            }
        }
        return cache;
    }

    /**
     * Regolazione per l'app pkg in uno schermo virtuale dw×dh: prima la variante, poi «tutte», poi i valori di serie
     * (nessun margine).
     */
    public static Entry entry(Context c, String pkg, int dw, int dh) {
        Entry out = new Entry();
        String key = appKey(pkg);
        JSONObject o = current(c);
        if (o != null) {
            for (String level : new String[]{"tutte", VARIANT}) {   // la variante vince su «tutte»
                JSONObject v = o.optJSONObject(level);
                JSONObject e = v == null ? null : v.optJSONObject(key);
                if (e == null) continue;
                out.source = "riquadro.json";
                JSONObject mg = e.optJSONObject("margini");
                if (mg != null) {
                    int[] lim = {dw / 4, dh / 4, dw / 4, dh / 4};
                    String[] sides = {"sinistra", "sopra", "destra", "sotto"};
                    for (int i = 0; i < 4; i++) {
                        int val = mg.optInt(sides[i], 0);
                        if (val < 0 || val > lim[i]) {
                            Diag.put("riquadro.json", level + "." + key + ": margine " + sides[i] + " " + val + " oltre 1/4 del lato: ignorato");
                            continue;
                        }
                        out.margins[i] = val;
                    }
                }
            }
        }
        return out;
    }

    /** Per le prove. */
    static void resetForTest() {
        cache = null;
        loaded = false;
    }
}
