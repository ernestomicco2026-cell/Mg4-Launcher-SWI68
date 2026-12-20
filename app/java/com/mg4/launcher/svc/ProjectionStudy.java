// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;

/**
 * 2.0.1 (punto 6): SOLO STUDIO di Android Auto e CarPlay nel riquadro mappe. Il comportamento visibile non cambia.
 * <p>
 * Riga studio.proiezione, solo quando cambia:
 * <ul>
 *   <li>schermi presenti (id, nome, misura, densità, chi li ha creati), letti dal DisplayManager a ogni
 *       aggiunta/cambio/rimozione: così si vede anche quando a creare uno schermo è AllGo o un'altra app (es. MG4 Link,
 *       osservata solo da fuori);</li>
 *   <li>per il riquadro del launcher: misura richiesta (schermo virtuale), misura reale del contenuto (dove l'app
 *       disegna il video, da SurfaceFlinger), densità ed esito.</li>
 * </ul>
 * Nessun dato personale: solo numeri, nomi degli schermi e nomi dei pacchetti.
 */
public final class ProjectionStudy {
    private static boolean started;
    private static String lastDisplays = "", lastTile = "";

    private ProjectionStudy() {}

    public static synchronized void start(Context c) {
        if (started) return;
        started = true;
        Context app = c.getApplicationContext();
        DisplayManager dm = (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) return;
        dm.registerDisplayListener(new DisplayManager.DisplayListener() {
            @Override
            public void onDisplayAdded(int id) {
                displays(dm, "schermo aggiunto " + id);
            }

            @Override
            public void onDisplayRemoved(int id) {
                displays(dm, "schermo tolto " + id);
            }

            @Override
            public void onDisplayChanged(int id) {
                displays(dm, "schermo cambiato " + id);
            }
        }, new Handler(Looper.getMainLooper()));
        displays(dm, "avvio");
    }

    /** Elenco degli schermi in una riga (senza il motivo, che non conta per «è cambiato»). */
    static String describe(DisplayManager dm) {
        StringBuilder b = new StringBuilder();
        for (Display d : dm.getDisplays()) {
            DisplayMetrics m = new DisplayMetrics();
            d.getRealMetrics(m);
            if (b.length() > 0) b.append(" | ");
            b.append(d.getDisplayId()).append(' ').append(d.getName()).append(' ').append(m.widthPixels).append('×').append(m.heightPixels)
                    .append(" densità ").append(m.densityDpi).append(" creato da ").append(owner(d));
        }
        return b.toString();
    }

    /** Display.getOwnerPackageName() è nascosto in Android 9: si legge per riflessione; schermi di sistema = «sistema». */
    static String owner(Display d) {
        try {
            Object o = Display.class.getMethod("getOwnerPackageName").invoke(d);
            return o == null || String.valueOf(o).isEmpty() ? "sistema" : String.valueOf(o);
        } catch (Throwable e) {
            return "non leggibile";
        }
    }

    private static void displays(DisplayManager dm, String why) {
        String now;
        try {
            now = describe(dm);
        } catch (Throwable e) {
            now = "elenco non leggibile (" + e.getClass().getSimpleName() + ")";
        }
        synchronized (ProjectionStudy.class) {
            if (now.equals(lastDisplays)) return;
            lastDisplays = now;
        }
        Diag.put("studio.proiezione", "schermi: " + now + " · " + why);
    }

    /**
     * Riquadro del launcher (NavWindow): misura richiesta, contenuto reale (rettangolo del video, null se non letto),
     * densità, chi ha creato lo schermo, esito.
     */
    public static void tile(String pkg, int reqW, int reqH, int dpi, int[] content, String esito) {
        String c = content == null ? "contenuto non letto" : "contenuto reale [" + content[0] + "," + content[1] + "][" + content[2] + "," + content[3]
                + "] = " + (content[2] - content[0]) + "×" + (content[3] - content[1]);
        String line = "riquadro · " + pkg + " · misura richiesta " + reqW + "×" + reqH + " · densità " + dpi + " · " + c
                + " · schermo creato dal launcher · esito " + esito;
        synchronized (ProjectionStudy.class) {
            if (line.equals(lastTile)) return;
            lastTile = line;
        }
        Diag.put("studio.proiezione", line);
    }
}
