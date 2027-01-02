// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.EdgeGestures;
import com.mg4.launcher.svc.SystemPanels;
import com.mg4.launcher.svc.VehicleClient;

/**
 * 2.0.5 (punto 4): finestra per la conferma «Spegni la vettura» chiesta dalla tendina. La tendina si chiude, quindi la
 * conferma ha bisogno di un posto suo, visibile anche sopra un'altra app (finestra del servizio di accessibilità, come il
 * Menu rapido). Dentro c'è solo {@link PowerOff#ask}: regole, comando e testi restano quelli. Una sola alla volta; mai con
 * una telecamera davanti o in chiamata, e se una delle due arriva mentre è aperta si chiude senza mandare niente.
 */
final class PowerOffWindow {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long CHECK_MS = 400;
    /** Dopo la conferma o «Annulla» si aspetta un attimo: se il comando non riesce, l'avviso compare qui. */
    private static final long LINGER_MS = 3_000;

    private static boolean busy;
    private static FrameLayout root;
    private static AccessibilityService owner;
    private static WindowManager.LayoutParams params;

    private PowerOffWindow() {}

    /** Prenota la finestra al tocco: false se ce n'è già una o se adesso non si può (telecamera, chiamata). */
    static boolean reserve(Context c) {
        if (busy) return false;
        String why = EdgeGestures.powerOffBlock(c);
        if (why != null) {
            Diag.put("tendina.riquadro", "spegni la vettura → non mostrata: " + why);
            return false;
        }
        VehicleClient v = com.mg4.launcher.svc.SelfCheck.vehicle();
        if (v != null) v.refreshGear();
        busy = true;
        return true;
    }

    static void show(AccessibilityService svc, Theme t, VehicleClient v) {
        String why = svc == null ? "servizio dei gesti assente" : v == null ? "servizio dell'auto assente" : EdgeGestures.powerOffBlock(svc);
        if (why != null) {
            busy = false;
            Diag.put("tendina.riquadro", "spegni la vettura → non mostrata: " + why);
            return;
        }
        FrameLayout r = new FrameLayout(svc);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        r.setSystemUiVisibility(SystemPanels.IMMERSIVE);   // come la tendina: le barre di sistema non ricompaiono
        lp.systemUiVisibility = SystemPanels.IMMERSIVE;
        try {
            ((WindowManager) svc.getSystemService(Context.WINDOW_SERVICE)).addView(r, lp);
        } catch (Throwable e) {
            busy = false;
            Diag.put("tendina.riquadro", "spegni la vettura → finestra non aperta: " + e.getClass().getSimpleName());
            return;
        }
        root = r;
        owner = svc;
        params = lp;
        r.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override
            public void onChildViewAdded(View parent, View child) {
                MAIN.removeCallbacks(LATER);
                touchable(true);
            }

            @Override
            public void onChildViewRemoved(View parent, View child) {
                if (r.getChildCount() > 0) return;
                touchable(false);   // finestra vuota: i tocchi passano all'app sotto
                MAIN.removeCallbacks(LATER);
                MAIN.postDelayed(LATER, LINGER_MS);
            }
        });
        boolean asked = PowerOff.ask(r, t, v);
        Diag.put("tendina.riquadro", "spegni la vettura → " + (asked ? "conferma mostrata" : "non in P"));
        MAIN.postDelayed(CHECK, CHECK_MS);
    }

    private static final Runnable LATER = () -> close(null);

    private static final Runnable CHECK = new Runnable() {
        @Override
        public void run() {
            if (root == null) return;
            String why = EdgeGestures.powerOffBlock(root.getContext());
            if (why != null) close(why);
            else MAIN.postDelayed(this, CHECK_MS);
        }
    };

    private static void touchable(boolean on) {
        if (root == null || owner == null) return;
        int f = on ? params.flags & ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE : params.flags | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (f == params.flags) return;
        params.flags = f;
        try {
            ((WindowManager) owner.getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(root, params);
        } catch (Throwable ignored) {
        }
    }

    /** Chiude la finestra; con un motivo lo scrive nel log (telecamera o chiamata arrivate con la conferma aperta). */
    static void close(String why) {
        FrameLayout r = root;
        AccessibilityService svc = owner;
        root = null;
        owner = null;
        params = null;
        busy = false;
        MAIN.removeCallbacks(LATER);
        MAIN.removeCallbacks(CHECK);
        if (r == null) return;
        try {
            ((WindowManager) svc.getSystemService(Context.WINDOW_SERVICE)).removeView(r);
        } catch (Throwable ignored) {
        }
        if (why != null) Diag.put("tendina.riquadro", "spegni la vettura → chiusa: " + why);
    }
}
