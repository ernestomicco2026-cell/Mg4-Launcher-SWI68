// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.IBinder;
import android.os.SystemClock;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 1.3.8: finestre della SystemUI lette con un dumpsys MIRATO (solo lettura, permesso DUMP): «dumpsys window page» stampa
 * soltanto le finestre con "page" nel titolo («hvac page» e «expand page»), poche centinaia di caratteri. Nella 1.3.7 le
 * finestre dell'accessibilità non mostravano mai «hvac page» (finestra TYPE_APPLICATION_OVERLAY della SystemUI), anche
 * con la tendina scesa davvero (Ernesto, 08/12): per questo si passa al dump.
 * Ogni lettura ha un tempo massimo (300 ms): oltre si salta e si dice "lenta".
 */
public final class SysWindows {
    public static final String HVAC = "hvac page", EXPAND = "expand page";
    static final long MAX_MS = 300;

    /** Stato di una finestra: "visibile", "presente" (c'è ma nascosta) o "no"; null = lettura non riuscita o lenta. */
    public static final class Win {
        public final String title;
        public final boolean visible;
        public final int top, width, height;

        Win(String title, boolean visible, int top, int width, int height) {
            this.title = title;
            this.visible = visible;
            this.top = top;
            this.width = width;
            this.height = height;
        }

        public String text() {
            return visible ? "visibile " + width + "×" + height + " a y " + top : "presente, nascosta";
        }
    }

    /** Per le prove: dump finto (null = vero). */
    static volatile java.util.function.Function<String[], String> testDump;
    private static volatile long lastMs;
    private static volatile String lastError = "";

    private SysWindows() {}

    /** Durata dell'ultima lettura in ms. */
    public static long lastMs() {
        return lastMs;
    }

    public static String lastError() {
        return lastError;
    }

    /** Finestre «… page» per titolo (minuscolo); null se il dump non riesce o supera 300 ms. */
    public static Map<String, Win> pages() {
        long t0 = SystemClock.uptimeMillis();
        String out = dump("window", new String[]{"page"}, MAX_MS);
        lastMs = SystemClock.uptimeMillis() - t0;
        if (out == null) {
            lastError = lastMs >= MAX_MS ? "lenta (oltre " + MAX_MS + " ms)" : "dumpsys non riuscito";
            return null;
        }
        lastError = "";
        return parse(out);
    }

    /** Stato di una finestra per titolo: Win, oppure null se non c'è. Lettura fallita: si lancia IllegalStateException. */
    public static Win find(String title) {
        Map<String, Win> m = pages();
        if (m == null) throw new IllegalStateException(lastError);
        return m.get(title);
    }

    /**
     * Legge le righe di WindowState.dump di Android 9: «Window #0 Window{hash u0 hvac page}:», poi mHasSurface,
     * mFrame=[l,t][r,b], isOnScreen, isVisible, mViewVisibility. Visibile = superficie presente, finestra visibile e alta più
     * di 0.
     */
    static Map<String, Win> parse(String out) {
        Map<String, Win> m = new LinkedHashMap<>();
        String title = null;
        boolean surface = false, vis = false, viewVis = true;
        int[] frame = null;
        for (String raw : (out + "\nWindow #end Window{0 u0 _}:").split("\n")) {
            String l = raw.trim();
            if (l.startsWith("Window #") && l.contains("Window{") && l.endsWith("}:")) {
                if (title != null) {
                    int h = frame == null ? 0 : frame[3] - frame[1], w = frame == null ? 0 : frame[2] - frame[0];
                    boolean v = surface && vis && viewVis && h > 0;
                    if (!m.containsKey(title) || v) m.put(title, new Win(title, v, frame == null ? 0 : frame[1], w, h));
                }
                String inner = l.substring(l.indexOf("Window{") + 7, l.length() - 2);
                String[] parts = inner.split(" ", 3);
                title = parts.length == 3 ? parts[2].toLowerCase(Locale.ROOT) : null;
                surface = false;
                vis = false;
                viewVis = true;
                frame = null;
                continue;
            }
            if (title == null) continue;
            if (l.contains("mHasSurface=true")) surface = true;
            if (l.contains("isVisible=true") || l.contains("isOnScreen=true")) vis = true;
            int vv = l.indexOf("mViewVisibility=");
            if (vv >= 0) {
                String x = l.substring(vv + 16).split("[ ]")[0];
                viewVis = x.equals("0x0") || x.equals("0");
            }
            int fi = l.indexOf("mFrame=[");
            if (fi >= 0 && frame == null) frame = rect(l.substring(fi + 7));
        }
        return m;
    }

    /**
     * 1.4.3 (punto 2a): pacchetti con almeno una finestra VISIBILE in «dumpsys window windows» (righe «package=…» di
     * WindowState.dump di Android 9, con superficie e visibilità). Serve per le telecamere che si mostrano come finestra
     * sopra le altre (MG4 Camera Mod, MG4 Vista) e non come app davanti.
     */
    public static java.util.Set<String> visiblePackages(String out) {
        java.util.Set<String> res = new java.util.LinkedHashSet<>();
        if (out == null) return res;
        String pkg = null;
        boolean surface = false, vis = false, viewVis = true, inWin = false;
        for (String raw : (out + "\nWindow #end Window{0 u0 _}:").split("\n")) {
            String l = raw.trim();
            if (l.startsWith("Window #") && l.contains("Window{") && l.endsWith("}:")) {
                if (inWin && pkg != null && surface && vis && viewVis) res.add(pkg);
                inWin = true;
                pkg = null;
                surface = false;
                vis = false;
                viewVis = true;
                continue;
            }
            if (!inWin) continue;
            int pi = l.indexOf("package=");
            if (pi >= 0 && pkg == null) {
                String x = l.substring(pi + 8).split("[ ]")[0].trim();
                if (!x.isEmpty()) pkg = x;
            }
            if (l.contains("mHasSurface=true")) surface = true;
            if (l.contains("isVisible=true") || l.contains("isOnScreen=true")) vis = true;
            int vv = l.indexOf("mViewVisibility=");
            if (vv >= 0) {
                String x = l.substring(vv + 16).split("[ ]")[0];
                viewVis = x.equals("0x0") || x.equals("0");
            }
        }
        return res;
    }

    /** "[0,0][1920,620] …" → {0,0,1920,620}; null se non si legge. */
    static int[] rect(String s) {
        try {
            int a = s.indexOf('['), b = s.indexOf(']'), c = s.indexOf('[', b), d = s.indexOf(']', c);
            String[] p = s.substring(a + 1, b).split(","), q = s.substring(c + 1, d).split(",");
            return new int[]{Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(q[0].trim()), Integer.parseInt(q[1].trim())};
        } catch (Throwable e) {
            return null;
        }
    }

    /** 1.4.3: «dumpsys window windows» con tempo massimo; null se fallisce o è lento. */
    public static String dumpWindows(long maxMs) {
        return dump("window", new String[]{"windows"}, maxMs);
    }

    /** 1.3.8: dump completo di un servizio (es. SurfaceFlinger), una volta, con tempo massimo; null se fallisce. */
    public static String dumpFor(String service, long maxMs) {
        return dump(service, new String[0], maxMs);
    }

    /** Dump di un servizio di sistema in un tubo, con tempo massimo; null se fallisce o è lento. */
    static String dump(String service, String[] args, long maxMs) {
        java.util.function.Function<String[], String> f = testDump;
        if (f != null) {
            String[] all = new String[args.length + 1];
            all[0] = service;
            System.arraycopy(args, 0, all, 1, args.length);
            return f.apply(all);
        }
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, service);
            if (b == null) return null;
            android.os.ParcelFileDescriptor[] p = android.os.ParcelFileDescriptor.createPipe();
            Thread w = new Thread(() -> {
                try {
                    b.dump(p[1].getFileDescriptor(), args);
                } catch (Throwable ignored) {
                } finally {
                    try {
                        p[1].close();
                    } catch (Throwable ignored) {
                    }
                }
            }, "mg4-dump");
            w.start();
            long until = SystemClock.uptimeMillis() + maxMs;
            StringBuilder sb = new StringBuilder();
            try (java.io.FileInputStream in = new java.io.FileInputStream(p[0].getFileDescriptor())) {
                byte[] buf = new byte[4096];
                while (SystemClock.uptimeMillis() < until) {
                    if (in.available() <= 0) {
                        if (!w.isAlive() && in.available() <= 0) break;
                        Thread.sleep(5);
                        continue;
                    }
                    int n = in.read(buf);
                    if (n <= 0) break;
                    if (sb.length() < 400_000) sb.append(new String(buf, 0, n, "UTF-8"));
                }
            } finally {
                p[0].close();
            }
            if (w.isAlive()) return null;   // oltre il tempo massimo: si salta
            return sb.toString();
        } catch (Throwable e) {
            return null;
        }
    }
}
