// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** Prove senza Android (2.0.4, punto 7): copertine della musica USB dal campo «cover». */
public final class Check204Cover {
    private static int errors;

    private static void eq(String what, Object got, Object want) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (!ok) errors++;
        System.out.println((ok ? "ok   " : "NO   ") + what + (ok ? "" : ": " + got + " invece di " + want));
    }

    public static void main(String[] a) {
        String t = "/storage/usb0/Musica/brano.mp3";
        eq("percorso di un'immagine: si legge", UsbCover.readable(UsbCover.kind("/data/cover/123.jpg", t)), true);
        eq("content://: si legge", UsbCover.kind("content://media/external/audio/albumart/5", t), UsbCover.Kind.CONTENT);
        eq("file://: si legge", UsbCover.readable(UsbCover.kind("file:///storage/usb0/cover.png", t)), true);
        eq("internet: ignorato", UsbCover.readable(UsbCover.kind("https://example.com/a.jpg", t)), false);
        eq("http maiuscolo: ignorato", UsbCover.kind("HTTP://x/a.jpg", t), UsbCover.Kind.INTERNET);
        eq("vuoto: icona", UsbCover.kind("  ", t), UsbCover.Kind.EMPTY);
        eq("null: icona", UsbCover.kind(null, t), UsbCover.Kind.EMPTY);
        eq("il brano stesso: non si apre", UsbCover.kind(t, t), UsbCover.Kind.MUSIC_FILE);
        eq("file:// del brano: non si apre", UsbCover.kind("file://" + t, t), UsbCover.Kind.MUSIC_FILE);
        eq("un altro .flac: non si apre", UsbCover.readable(UsbCover.kind("/storage/usb0/x.FLAC", t)), false);
        eq("forma strana: non usata", UsbCover.readable(UsbCover.kind("cover.jpg", t)), false);
        eq("log senza percorso", UsbCover.label(UsbCover.kind("/data/cover/123.jpg", t)).contains("/"), false);
        eq("immagine rotta (misure 0): rinuncia", UsbCover.tooBig(0, 0), true);
        eq("immagine enorme 10000×10000: rinuncia", UsbCover.tooBig(10000, 10000), true);
        eq("3000×3000: si legge", UsbCover.tooBig(3000, 3000), false);
        eq("riduzione 3000 → 512: 4", UsbCover.sample(3000, 3000, 512), 4);
        eq("riduzione 300 → 512: 1", UsbCover.sample(300, 300, 512), 1);
        eq("riduzione rotta: 0", UsbCover.sample(-1, 5, 512), 0);
        System.out.println(errors == 0 ? "TUTTE OK" : errors + " ERRORI");
        System.exit(errors == 0 ? 0 : 1);
    }
}
