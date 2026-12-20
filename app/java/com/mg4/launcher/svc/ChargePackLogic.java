// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 1.4.4 (punto 8B): regole dei pacchetti dell'animazione di ricarica per colore e cerchio, senza Android (prove in
 * tests/test_ricarica.py).
 * <ul>
 * <li>Aero 17" (cerchio di serie): come prima, voce "colori" di animazioni.json, cartella files/animazione/&lt;colore&gt;/,
 * clip carica-&lt;colore&gt;-&lt;giorno|notte&gt;-&lt;fase&gt;.mp4.</li>
 * <li>Gli altri cerchi: voce "cerchi"/&lt;cerchio&gt;/&lt;colore&gt;, cartella files/animazione/&lt;colore&gt;-&lt;cerchio&gt;/,
 * clip con il suffisso -&lt;cerchio&gt;.</li>
 * <li>Se il pacchetto del cerchio scelto non c'è ancora si usa quello Aero 17" se è già scaricato, altrimenti niente
 * animazione. Si tiene solo il pacchetto in uso (più l'Aero 17" dello stesso colore finché serve da ripiego).</li>
 * </ul>
 */
public final class ChargePackLogic {
    public static final String AERO = "aero17";
    public static final String[] WHEELS = {"nero16", "aero17", "luxury18", "xpower18"};

    private ChargePackLogic() {}

    public static boolean known(String wheel) {
        for (String w : WHEELS) if (w.equals(wheel)) return true;
        return false;
    }

    /** Cerchio valido o Aero 17" di serie. */
    public static String norm(String wheel) {
        return known(wheel) ? wheel : AERO;
    }

    /** Nome della cartella (e dello zip parziale): «arctic-white» o «arctic-white-nero16». */
    public static String packKey(String colorSlug, String wheel) {
        String w = norm(wheel);
        return AERO.equals(w) ? colorSlug : colorSlug + "-" + w;
    }

    /** Nome della clip di una fase. */
    public static String clipName(String colorSlug, String wheel, boolean day, String phase) {
        String w = norm(wheel);
        return "carica-" + colorSlug + "-" + (day ? "giorno" : "notte") + "-" + phase + (AERO.equals(w) ? "" : "-" + w) + ".mp4";
    }

    /** Lo zip di quel colore e cerchio contiene questa clip? Prefisso carica-&lt;colore&gt;-, suffisso -&lt;cerchio&gt;.mp4. */
    public static boolean accept(String name, String colorSlug, String wheel) {
        if (name == null || name.contains("/") || name.contains("\\") || name.contains("..")) return false;
        String w = norm(wheel);
        if (!name.startsWith("carica-" + colorSlug + "-") || !name.endsWith(".mp4")) return false;
        if (!AERO.equals(w)) return name.endsWith("-" + w + ".mp4");
        for (String o : WHEELS) if (!AERO.equals(o) && name.endsWith("-" + o + ".mp4")) return false;
        return true;
    }

    /** Percorso della voce in animazioni.json: {"colori", colore} oppure {"cerchi", cerchio, colore}. */
    public static String[] jsonPath(String wheel, String color) {
        String w = norm(wheel);
        return AERO.equals(w) ? new String[]{"colori", color} : new String[]{"cerchi", w, color};
    }

    /** Pacchetto da usare adesso: il cerchio scelto se completo, altrimenti Aero 17" se completo, altrimenti null. */
    public static String choose(String wheel, boolean wheelComplete, boolean aeroComplete) {
        String w = norm(wheel);
        if (wheelComplete) return w;
        if (aeroComplete) return AERO;
        return null;
    }

    /**
     * Cartelle da tenere in files/animazione/: il pacchetto scelto (e il suo zip parziale), la cartella «prova» e, finché il
     * pacchetto scelto non è completo, l'Aero 17" dello stesso colore come ripiego.
     */
    public static java.util.Set<String> keep(String colorSlug, String wheel, boolean wantedComplete) {
        java.util.Set<String> k = new java.util.HashSet<>();
        String key = packKey(colorSlug, wheel);
        k.add(key);
        k.add(key + ".zip.part");
        k.add("prova");
        if (!wantedComplete && !AERO.equals(norm(wheel))) k.add(colorSlug);
        return k;
    }

    /** Testo del log animazione.pacchetto. */
    public static String logText(String colorSlug, String wheel, String used, boolean downloading) {
        String key = colorSlug + "-" + norm(wheel);
        if (used != null && used.equals(norm(wheel))) return key + " · presente";
        if (used != null) return key + " · " + (downloading ? "in download" : "da scaricare") + " · ripiego aero17";
        return key + " · " + (downloading ? "in download" : "da scaricare") + " · niente animazione per ora";
    }
}
