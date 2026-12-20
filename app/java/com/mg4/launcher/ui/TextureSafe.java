// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

/**
 * 1.4.3 (punto 1): stacca bene le TextureView (riquadro mappe, telecamera delle frecce) PRIMA di togliere la home.
 * <p>
 * Il crash dei log 1.4.2 (887fbfba e 464b0cbe, TIME_SET): durante root.removeAllViews() Android 9 stacca la TextureView e
 * chiama onSurfaceTextureDestroyed; se lì dentro si toglie la stessa TextureView dal genitore, Android la stacca una
 * seconda volta, la SurfaceTexture diventa null e il primo distacco finisce in NullPointerException
 * («SurfaceTexture.release() on a null object reference»). Qui le TextureView si staccano una alla volta, senza
 * ascoltatore (nessuna richiamata dentro il distacco), in un try/catch: un errore scrive una riga e non chiude il launcher.
 */
public final class TextureSafe {
    private TextureSafe() {}

    /**
     * 1.4.4 (dalla SWI132 0.6.4): segno delle TextureView da lasciare a removeAllViews (telecamera delle frecce). Quella
     * vista si stacca con il suo ascoltatore, che prima stacca il ponte 360 e solo dopo rilascia la superficie: tolto
     * l'ascoltatore qui, il servizio potrebbe disegnare su una superficie già rilasciata.
     */
    public static final String KEEP = TextureRule.KEEP;

    /** Chiude i riquadri e stacca tutte le TextureView sotto root. Restituisce quante ne ha staccate. */
    public static int detachAll(View root, String why) {
        try {
            NavWindow.releaseActive(why);
        } catch (Throwable ignored) {
        }
        try {
            IndicatorCam.releaseActive(why);
        } catch (Throwable ignored) {
        }
        java.util.List<TextureView> found = new java.util.ArrayList<>();
        collect(root, found);
        int n = 0, kept = 0;
        for (TextureView tv : found) {
            if (!TextureRule.detachHere(tv.getTag())) {
                kept++;
                continue;
            }
            try {
                tv.setSurfaceTextureListener(null);
                ViewGroup parent = tv.getParent() instanceof ViewGroup ? (ViewGroup) tv.getParent() : null;
                if (parent != null) {
                    parent.removeView(tv);
                    n++;
                }
            } catch (Throwable e) {
                com.mg4.launcher.svc.Diag.put("home.ricostruzione", "TextureView non staccata (" + why + "): "
                        + e.getClass().getSimpleName() + " · si continua");
            }
        }
        if (kept > 0) com.mg4.launcher.svc.Diag.put("home.ricostruzione", why + " · " + n + " TextureView staccate · " + kept
                + " della telecamera delle frecce lasciate al loro ascoltatore");
        return n;
    }

    static void collect(View v, java.util.List<TextureView> out) {
        if (v instanceof TextureView) {
            out.add((TextureView) v);
            return;
        }
        if (!(v instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
    }
}
