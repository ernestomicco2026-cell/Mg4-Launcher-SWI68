// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/** 1.4.4 (dalla SWI132 0.6.4): la TextureView della telecamera delle frecce si stacca con il suo ascoltatore. */
public class TextureRuleCheck {
    static int fails;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        check("telecamera delle frecce (segnata): la lascia a removeAllViews", !TextureRule.detachHere(TextureRule.KEEP), "");
        check("riquadro mappe (senza segno): la stacca TextureSafe", TextureRule.detachHere(null) && TextureRule.detachHere("altro"), "");
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
