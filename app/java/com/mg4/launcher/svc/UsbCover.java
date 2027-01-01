// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 2.0.4 (punto 7, issue SWI132 #7): copertina della musica USB dal campo «cover» di USB_CURRENT del servizio media SAIC
 * (sulla SWI68 la musica USB non arriva da una sessione media). Solo percorsi e indirizzi locali; internet mai; i file
 * musicali non si aprono (se il campo indica il brano stesso, niente). Nei log solo il tipo, mai il percorso.
 * Senza Android: provata da tests/test_204.py.
 */
public final class UsbCover {
    private UsbCover() {}

    public enum Kind { EMPTY, PATH, CONTENT, FILE_URI, RESOURCE, INTERNET, MUSIC_FILE, OTHER }

    private static final String[] MUSIC = {".mp3", ".flac", ".wav", ".m4a", ".aac", ".ogg", ".wma", ".ape", ".opus", ".alac", ".aiff"};

    /** Tipo del campo cover; trackPath = percorso del brano in onda (per non aprire mai il file musicale). */
    public static Kind kind(String cover, String trackPath) {
        if (cover == null || cover.trim().isEmpty()) return Kind.EMPTY;
        String c = cover.trim(), low = c.toLowerCase(java.util.Locale.US);
        if (low.startsWith("http://") || low.startsWith("https://") || low.startsWith("ftp://") || low.startsWith("//")) return Kind.INTERNET;
        String path = low.startsWith("file://") ? c.substring(7) : c;
        if (trackPath != null && !trackPath.isEmpty() && path.equals(trackPath)) return Kind.MUSIC_FILE;
        for (String ext : MUSIC) if (path.toLowerCase(java.util.Locale.US).endsWith(ext)) return Kind.MUSIC_FILE;
        if (low.startsWith("content://")) return Kind.CONTENT;
        if (low.startsWith("android.resource://")) return Kind.RESOURCE;
        if (low.startsWith("file://")) return Kind.FILE_URI;
        if (c.startsWith("/")) return Kind.PATH;
        return Kind.OTHER;
    }

    /** Si prova a leggere? Solo indirizzi e percorsi locali di immagini. */
    public static boolean readable(Kind k) {
        return k == Kind.PATH || k == Kind.CONTENT || k == Kind.FILE_URI || k == Kind.RESOURCE;
    }

    /** Nome del tipo per il log (mai il percorso). */
    public static String label(Kind k) {
        switch (k) {
            case EMPTY: return "vuoto";
            case PATH: return "percorso locale";
            case CONTENT: return "indirizzo content://";
            case FILE_URI: return "indirizzo file://";
            case RESOURCE: return "indirizzo android.resource://";
            case INTERNET: return "indirizzo internet (ignorato)";
            case MUSIC_FILE: return "il file musicale stesso (non si apre)";
            default: return "forma sconosciuta";
        }
    }

    /** Riduzione per decodificare: potenza di 2 che porta il lato più lungo vicino a target (per immagini enormi). */
    public static int sample(int w, int h, int target) {
        if (w <= 0 || h <= 0 || target <= 0) return 0;   // 0 = immagine rotta
        int s = 1;
        while (Math.max(w, h) / (s * 2) >= target) s *= 2;
        return s;
    }

    /** Immagine troppo grande anche ridotta (più di 50 milioni di punti) o misure assurde: si rinuncia. */
    public static boolean tooBig(int w, int h) {
        return w <= 0 || h <= 0 || (long) w * h > 50_000_000L;
    }
}
