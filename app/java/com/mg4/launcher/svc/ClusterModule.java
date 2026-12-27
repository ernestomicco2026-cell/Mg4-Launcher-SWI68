// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import com.mg4.launcher.R;
import com.mg4.launcher.ui.Prefs;

/**
 * 1.2.0 (punto 13): modulo nel quadro strumenti (spunto da MG4 Control, nessun codice copiato). Fatti verificati nel
 * firmware SWI68 R69:
 * <ul>
 * <li>SystemUI apre all'avvio com.saicmotor.hmi.clusterprojection/.ProjectionActivity sullo schermo 1
 * (setLaunchDisplayId(1)); la sua finestra è trasparente e il contenuto è un quadrato di 260×260 px
 * (dimen activity_parent_layout_width/height) in alto a sinistra dello schermo, sfondo #0C0C0C
 * (color/screen_background_dark);</li>
 * <li>la pagina scelta nel quadro è la proprietà IPK_CLUSTER_TAB_BTN_STS = 557873944 (0x21407B18): 0 computer di bordo,
 * 1 navigazione, 2 media, 3 telefono, 4 avvisi, 5 impostazioni, 6 sicurezza attiva. L'app del quadro mostra qualcosa
 * solo con 1 e 2.</li>
 * </ul>
 * Con il modulo acceso il launcher mette una sua finestra di 260×260 esattamente sopra quel quadrato, solo con la pagina
 * Navigazione e/o Media (a scelta), con Consumo, Potenza o Pneumatici. L'app del quadro resta aperta sotto: con ogni
 * altra pagina, se la pagina non si legge, se lo schermo 1 o l'app del quadro non ci sono più, la finestra si toglie e
 * torna la pagina originale. Mai sopra le altre pagine. Niente animazioni. Con MG4 Control installata resta spento.
 * Log quadro.modulo: schermo, dimensioni, pagina, modulo, esito (solo quando cambia).
 */
public final class ClusterModule {
    public static final String CLUSTER_PKG = "com.saicmotor.hmi.clusterprojection";
    public static final int IPK_CLUSTER_TAB_BTN_STS = 557873944;
    public static final int TAB_NAV = 1, TAB_MEDIA = 2;
    /** Dati del modulo (CarService, YFVehicleProperty R69). */
    static final int BMS_PACK_CRNT = 560002055, BMS_PACK_VOL = 560002054;
    static final int[] TIRE_TEMP = {557847899, 557847900, 557847901, 557847902};
    static final int[] TIRE_STATE = {557847895, 557847896, 557847897, 557847898};
    private static final int SIZE = 260, CLUSTER_BG = 0xFF0C0C0C;
    private static final long TICK_MS = 500;

    private static Context app;
    private static View win;
    private static ModuleView view;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable TICK = ClusterModule::tick;
    private static String lastState = "";
    private static volatile int lastTab = Integer.MIN_VALUE;
    private static volatile String tabHow = "";
    private static Object vendorMgr;
    private static boolean vendorTried;

    private ClusterModule() {}

    // ---- disponibilità ---------------------------------------------------------------------------------------------

    /** Schermo 1 presente (null se no). */
    static Display display(Context c) {
        try {
            android.hardware.display.DisplayManager dm = (android.hardware.display.DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
            return dm == null ? null : dm.getDisplay(1);
        } catch (Throwable e) {
            return null;
        }
    }

    static boolean clusterAppInstalled(Context c) {
        try {
            c.getPackageManager().getPackageInfo(CLUSTER_PKG, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Il modulo si può usare su questa auto (schermo 1 e app del quadro). */
    public static boolean available(Context c) {
        return display(c) != null && clusterAppInstalled(c);
    }

    /** Testo per il controllo automatico: null se tutto c'è, altrimenti cosa manca. */
    public static String missing(Context c) {
        if (display(c) == null) return "nessun secondo schermo";
        if (!clusterAppInstalled(c)) return "app del quadro assente";
        return null;
    }

    // ---- ciclo -----------------------------------------------------------------------------------------------------

    public static void start(Context c) {
        H.post(() -> {
            if (app == null) app = c.getApplicationContext();
            tick();
        });
    }

    public static void refresh() {
        H.post(ClusterModule::tick);
    }

    /** 1.4.1 (punto 7, studio): pagina del quadro adesso e come è stata letta, solo lettura. */
    static Object[] tabNow() {
        int t = readTab();
        return new Object[]{t, tabHow};
    }

    /** Pagina del quadro: CarService (proprietà), altrimenti CarVendorInstrumentClusterManager come l'app del quadro. */
    private static int readTab() {
        CarProps p = VehicleClient.carProps();
        if (p != null && p.ready()) {
            int v = p.getIntQuiet(IPK_CLUSTER_TAB_BTN_STS);
            if (v != Integer.MIN_VALUE) {
                tabHow = "proprietà del CarService";
                return v;
            }
            try {
                if (vendorMgr == null && !vendorTried) {
                    vendorTried = true;
                    vendorMgr = p.carManager("vendor_instrument_cluster");
                }
                if (vendorMgr != null) {
                    Object r = vendorMgr.getClass().getMethod("getGlobalProperty", Class.class, int.class).invoke(vendorMgr, Integer.class, IPK_CLUSTER_TAB_BTN_STS);
                    if (r instanceof Integer) {
                        tabHow = "CarVendorInstrumentClusterManager";
                        return (Integer) r;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        tabHow = "non leggibile";
        return Integer.MIN_VALUE;
    }

    private static void tick() {
        H.removeCallbacks(TICK);
        Context c = app;
        if (c == null) return;
        Prefs pr = new Prefs(c);
        String why = null;
        int tab = Integer.MIN_VALUE;
        Display d = null;
        if (!pr.clusterModule()) why = "spento";
        else if (DriveProfiles.controlInstalled(c)) why = "spento: MG4 Control installata (ha il suo modulo)";
        else if ((d = display(c)) == null) why = "nessun secondo schermo";
        else if (!clusterAppInstalled(c)) why = "app del quadro assente";
        else if (!clusterOnTop(c)) why = "app del quadro non davanti sullo schermo 1";
        else {
            tab = readTab();
            lastTab = tab;
            int pages = pr.clusterPages();
            boolean wanted = tab == TAB_NAV && (pages & 1) != 0 || tab == TAB_MEDIA && (pages & 2) != 0;
            if (tab == Integer.MIN_VALUE) why = "pagina del quadro non leggibile";
            else if (!wanted) why = "pagina " + tabName(tab) + ": originale";
        }
        if (why == null) {
            if (!show(c, d, pr)) why = "finestra non aperta: pagina originale";
            else view.update();
        } else hide();
        android.graphics.Point size = new android.graphics.Point();
        if (d != null) d.getRealSize(size);
        String st = why == null ? "attivo · schermo 1 " + size.x + "×" + size.y + " · finestra " + SIZE + "×" + SIZE
                + " in alto a sinistra · pagina " + tabName(tab) + " (" + tabHow + ") · modulo " + kindName(pr.clusterKind()) : why;
        if (!st.equals(lastState)) {
            lastState = st;
            Diag.put("quadro.modulo", st);
        }
        if (pr.clusterModule()) H.postDelayed(TICK, TICK_MS);
    }

    static String tabName(int t) {
        switch (t) {
            case 0: return "computer di bordo";
            case 1: return "navigazione";
            case 2: return "media";
            case 3: return "telefono";
            case 4: return "avvisi";
            case 5: return "impostazioni";
            case 6: return "sicurezza attiva";
            default: return t == Integer.MIN_VALUE ? "non letta" : String.valueOf(t);
        }
    }

    static String kindName(int k) {
        return k == Prefs.CLUSTER_POWER ? "Potenza" : k == Prefs.CLUSTER_TIRES ? "Pneumatici" : "Consumo";
    }

    /** L'attività in cima allo schermo 1 è quella dell'app del quadro (stessi dati di StartGuard, schermo 1). */
    private static boolean clusterOnTop(Context c) {
        try {
            Object am = android.app.ActivityManager.class.getMethod("getService").invoke(null);
            java.util.List<?> l = (java.util.List<?>) am.getClass().getMethod("getAllStackInfos").invoke(am);
            if (l == null) return false;
            for (Object si : l) {
                Class<?> k = si.getClass();
                if (k.getField("displayId").getInt(si) != 1 || !k.getField("visible").getBoolean(si)) continue;
                android.content.ComponentName top = (android.content.ComponentName) k.getField("topActivity").get(si);
                return top != null && CLUSTER_PKG.equals(top.getPackageName());
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean show(Context c, Display d, Prefs pr) {
        if (win != null) {
            view.kind = pr.clusterKind();
            view.unitPer100 = pr.clusterPer100();
            return true;
        }
        try {
            Context dc = c.createDisplayContext(d);
            WindowManager wm = (WindowManager) dc.getSystemService(Context.WINDOW_SERVICE);
            ModuleView v = new ModuleView(dc);
            v.kind = pr.clusterKind();
            v.unitPer100 = pr.clusterPer100();
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(SIZE, SIZE, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.setTitle("MG4Launcher-quadro");
            wm.addView(v, lp);
            win = v;
            view = v;
            return true;
        } catch (Throwable e) {
            Diag.put("quadro.modulo", "finestra non aperta (" + e.getClass().getSimpleName() + "): pagina originale");
            lastState = "";
            return false;
        }
    }

    private static void hide() {
        if (win == null) return;
        try {
            ((WindowManager) win.getContext().getSystemService(Context.WINDOW_SERVICE)).removeView(win);
        } catch (Throwable ignored) {
        }
        win = null;
        view = null;
    }

    /** Per il controllo automatico: finestra aperta adesso e ultima pagina letta. */
    public static boolean shown() {
        return win != null;
    }

    public static int lastTab() {
        return lastTab;
    }

    // ---- disegno ---------------------------------------------------------------------------------------------------

    /** Segno della corrente della batteria: +1 se positiva = scarica (di serie), -1 se l'auto la dà al contrario. */
    private static int currentSign() {
        Context c = app;
        return c == null ? 1 : c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).getInt("quadroSegnoCorrente", 1);
    }

    /** In carica la corrente entra nella batteria: se è positiva, il segno dell'auto è il contrario (si impara una volta). */
    private static void learnSign(VehicleClient.State s, float amps) {
        if (Float.isNaN(amps) || Math.abs(amps) < 2f || !VehicleClient.isCharging(s.chargingStatus) || s.chargeKw < 1f) return;
        int sign = amps > 0 ? -1 : 1;
        if (sign != currentSign()) {
            app.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).edit().putInt("quadroSegnoCorrente", sign).apply();
            Diag.put("quadro.modulo", "segno della corrente imparato in carica: " + (sign > 0 ? "positiva = scarica" : "positiva = carica"));
        }
    }

    /** Potenza della batteria in kW: positiva = usata, negativa = recuperata (NaN se non leggibile). */
    static float powerKw() {
        if (SimCar.on()) return SimCar.powerKw();
        CarProps p = VehicleClient.carProps();
        VehicleClient v = SelfCheck.vehicle();
        if (p == null || v == null) return Float.NaN;
        float a = p.getFloat(BMS_PACK_CRNT), vol = p.getFloat(BMS_PACK_VOL);
        learnSign(v.last(), a);
        if (Float.isNaN(a) || Float.isNaN(vol) || vol < 100f || vol > 1000f) return Float.NaN;
        return currentSign() * a * vol / 1000f;
    }

    private static final class ModuleView extends View {
        int kind;
        boolean unitPer100;
        private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG),
                bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private String main = "—", unit = "", label = "";
        private int mainColor;
        private float frac = Float.NaN;
        private final String[] tires = {"—", "—", "—", "—"}, temps = {"", "", "", ""};
        private final boolean[] warn = new boolean[4];
        // palette MG4 notte: testo F2F3F5, secondario 9BA1A9, traccia 262A30, freddo (recupero) 4FB3FF, caldo FF7A3D
        private static final int TEXT = 0xFFF2F3F5, SUB = 0xFF9BA1A9, TRACK = 0xFF262A30, COLD = 0xFF4FB3FF, WARM = 0xFFFF7A3D;

        ModuleView(Context c) {
            super(c);
            big.setColor(TEXT);
            big.setTextAlign(Paint.Align.CENTER);
            big.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            small.setColor(SUB);
            small.setTextAlign(Paint.Align.CENTER);
            mainColor = TEXT;
        }

        void update() {
            Context c = getContext();
            VehicleClient v = SelfCheck.vehicle();
            VehicleClient.State s = v == null ? new VehicleClient.State() : v.last();
            if (kind == Prefs.CLUSTER_TIRES) {
                CarProps p = VehicleClient.carProps();
                for (int i = 0; i < 4; i++) {
                    float b = s.tireBar[i];
                    tires[i] = Float.isNaN(b) ? "—" : String.format(java.util.Locale.US, "%.1f", b);
                    int tt = p == null ? Integer.MIN_VALUE : p.getIntQuiet(TIRE_TEMP[i]);
                    temps[i] = tt == Integer.MIN_VALUE || tt < -40 || tt > 150 ? "" : tt + "°";
                    int st = p == null ? Integer.MIN_VALUE : p.getIntQuiet(TIRE_STATE[i]);
                    warn[i] = st != Integer.MIN_VALUE && st != 0;   // avviso dell'auto su quella gomma
                }
                label = c.getString(R.string.cl_tires);
            } else {
                float kw = powerKw();
                float sp = s.speedKmh;
                mainColor = !Float.isNaN(kw) && kw < 0 ? COLD : TEXT;   // recupero in blu
                if (kind == Prefs.CLUSTER_POWER || Float.isNaN(sp) || sp < 3f) {
                    main = Float.isNaN(kw) ? "—" : String.format(java.util.Locale.US, "%.0f", kw);
                    unit = "kW";
                    label = c.getString(kind == Prefs.CLUSTER_POWER ? R.string.cl_power : R.string.cl_consumption);
                    frac = Float.isNaN(kw) ? Float.NaN : Math.max(-1f, Math.min(1f, kw / 150f));
                } else {
                    float whkm = Float.isNaN(kw) ? Float.NaN : kw * 1000f / sp;
                    main = Float.isNaN(whkm) ? "—" : unitPer100 ? String.format(java.util.Locale.US, "%.1f", whkm / 10f)
                            : String.format(java.util.Locale.US, "%.0f", whkm);
                    unit = unitPer100 ? "kWh/100 km" : "Wh/km";
                    label = c.getString(R.string.cl_consumption);
                    frac = Float.isNaN(whkm) ? Float.NaN : Math.max(-1f, Math.min(1f, whkm / 300f));
                }
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            cv.drawColor(CLUSTER_BG);   // lo sfondo dell'app del quadro (#0C0C0C)
            small.setTextSize(h * 0.075f);
            cv.drawText(label.toUpperCase(java.util.Locale.ROOT), w / 2f, h * 0.17f, small);
            if (kind == Prefs.CLUSTER_TIRES) {
                big.setTextSize(h * 0.15f);
                float[] cx = {w * 0.28f, w * 0.72f, w * 0.28f, w * 0.72f}, cy = {h * 0.45f, h * 0.45f, h * 0.82f, h * 0.82f};
                for (int i = 0; i < 4; i++) {
                    big.setColor(warn[i] ? WARM : TEXT);
                    cv.drawText(tires[i], cx[i], cy[i], big);
                    small.setTextSize(h * 0.07f);
                    cv.drawText(temps[i].isEmpty() ? "bar" : "bar · " + temps[i], cx[i], cy[i] + h * 0.09f, small);
                }
                big.setColor(TEXT);
                return;
            }
            big.setColor(mainColor);
            big.setTextSize(h * 0.30f);
            cv.drawText(main, w / 2f, h * 0.56f, big);
            small.setTextSize(h * 0.08f);
            cv.drawText(unit, w / 2f, h * 0.68f, small);
            // barra semplice: a destra usata, a sinistra recuperata, dal centro
            float y = h * 0.82f, half = w * 0.38f, mid = w / 2f, th = h * 0.035f;
            bar.setColor(TRACK);
            r.set(mid - half, y - th / 2, mid + half, y + th / 2);
            cv.drawRoundRect(r, th / 2, th / 2, bar);
            if (!Float.isNaN(frac) && frac != 0f) {
                bar.setColor(frac < 0 ? COLD : TEXT);
                if (frac > 0) r.set(mid, y - th / 2, mid + half * frac, y + th / 2);
                else r.set(mid + half * frac, y - th / 2, mid, y + th / 2);
                cv.drawRoundRect(r, th / 2, th / 2, bar);
            }
        }
    }
}
