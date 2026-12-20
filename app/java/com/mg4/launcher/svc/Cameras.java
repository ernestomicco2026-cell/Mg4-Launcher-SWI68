// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;

import com.mg4.launcher.ui.Cam360;

/**
 * 1.4.0 (punto 1a): UN SOLO elenco delle telecamere per tutto il launcher. Lo usano l'avvio (StartGuard), la rete di
 * sicurezza (RetroNet), il ritorno dopo la retromarcia (RetroReturn), i gesti e il tasto 360, e la regola
 * «mai sopra una telecamera» (Front).
 * <p>
 * Nei log del 09/12 il controllo dell'avvio non riconosceva com.mg4.cam360, com.saicmotor.evs, com.drivehub.kamera e
 * com.mg4mod.view360 e apriva il launcher sopra la telecamera in retromarcia (16 auto, SWI68 e SWI69).
 */
public final class Cameras {
    /** Pacchetti noti: 360 e retrocamere originali dei vari firmware, MG4 Vista, app 360 di altri. */
    static final String[] KNOWN = {
            "com.saicmotor.hmi.aroundview",   // 360 originale (AVMActivity)
            "com.saicmotor.hmi.camera",
            "com.saicmotor.evs",              // telecamera di sistema (EVS) di alcuni firmware
            "com.mg4.cam360",                 // MG4 Vista
            "com.drivehub.kamera",            // app 360 di jamakr4
            "com.mg4mod.view360",             // MG4 Camera Mod
    };
    /** Parole che, in un pacchetto SAIC, indicano una telecamera (firmware diversi, nomi diversi). */
    private static final String[] SAIC_WORDS = {"aroundview", ".avm", "avm.", "rvc", "rearview", "evs", "camera", "view360"};

    /** Per le prove: app scelta nel tasto 360 / MG4 360 trovata (null = si leggono davvero). */
    static volatile String testChosen, testMg4;

    private Cameras() {}

    /** Telecamera senza bisogno del Context (solo pacchetti noti e nomi SAIC). */
    public static boolean isKnown(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        for (String k : KNOWN) if (k.equals(pkg)) return true;
        for (String[] k : Cam360.KNOWN) if (k[0].equals(pkg)) return true;
        String p = pkg.toLowerCase(java.util.Locale.ROOT);
        if (p.startsWith("com.saicmotor.")) {
            for (String w : SAIC_WORDS) if (p.contains(w)) return true;
        }
        return false;
    }

    /** true se pkg è una telecamera: elenco noto, MG4 360 installata, l'app scelta nel tasto 360. */
    public static boolean isCamera(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (isKnown(pkg)) return true;
        if (c == null) return false;
        try {
            String chosen = testChosen != null ? testChosen : chosen360(c);
            if (pkg.equals(chosen)) return true;
            String mg4 = testMg4 != null ? testMg4 : Cam360.mg4Package(c);
            return pkg.equals(mg4);
        } catch (Throwable e) {
            return false;
        }
    }

    /** App scelta nel tasto 360 («un'altra app»), o null. */
    static String chosen360(Context c) {
        String v = new com.mg4.launcher.ui.Prefs(c).cam360();
        if (v == null || !v.startsWith(com.mg4.launcher.ui.Prefs.CAM_APP)) return null;
        String p = v.substring(com.mg4.launcher.ui.Prefs.CAM_APP.length());
        return p.isEmpty() ? null : p;
    }
}
