// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * 1.4.4 (dalla SWI132 0.6.4): quali TextureView stacca TextureSafe prima di ricostruire la home, senza Android (prove in
 * tests/test_tema.py). Quelle segnate {@link #KEEP} (telecamera delle frecce) si staccano con il loro ascoltatore, che
 * prima stacca il ponte 360 e solo dopo rilascia la superficie.
 */
public final class TextureRule {
    public static final String KEEP = "textureSafe.lascia";

    private TextureRule() {}

    /** true = la stacca TextureSafe (senza ascoltatore); false = la lascia a removeAllViews. */
    public static boolean detachHere(Object tag) {
        return !KEEP.equals(tag);
    }
}
