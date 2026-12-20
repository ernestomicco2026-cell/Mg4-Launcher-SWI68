// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.TextView;

import com.mg4.launcher.MainActivity;
import com.mg4.launcher.R;
import com.mg4.launcher.ui.Cam360;
import com.mg4.launcher.ui.Prefs;
import com.mg4.launcher.ui.Theme;
import com.mg4.launcher.ui.Ui;

/**
 * 1.2.0 (punto 9): scorrimento dal bordo basso come MG4 Swipe (GPLv3: solo l'idea, nessun codice copiato).
 * <p>
 * Prima (1.0.8) la striscia era una finestra del servizio di accessibilità: senza servizio non c'era, e ogni finestra
 * di SystemUI (barra, volume, avvisi) la nascondeva come "pannelli di sistema" finché un'altra app non mandava un evento.
 * Nei log era quasi sempre "nascosta". Adesso:
 * <ul>
 * <li>la striscia è una finestra del launcher di tipo TYPE_APPLICATION_OVERLAY (permesso SYSTEM_ALERT_WINDOW, concesso
 * dalla firma platform), come MG4 Swipe: sta sopra tutte le app, Store compreso, e sotto la tastiera. Non dipende dal
 * servizio di accessibilità: se il servizio è spento o fermato la striscia resta;</li>
 * <li>l'app davanti si legge dagli stack di Android (StartGuard.topPackage, solo schermo centrale), ogni secondo finché
 * l'opzione è accesa; le finestre di SystemUI non contano più come "app davanti";</li>
 * <li>due zone: SINISTRA = Indietro, DESTRA = launcher (o l'app scelta); con la guida a destra si scambiano. Indietro
 * col servizio di accessibilità se c'è, altrimenti col tasto Indietro iniettato (INJECT_EVENTS, firma platform);</li>
 * <li>riconoscimento: scorrimento verso l'alto di almeno 48 dp, oppure di 24 dp con velocità di almeno 400 dp/s
 * (misure in dp, provate sullo schermo 1920×720). Un tocco semplice passa all'app sotto (iniettato di nuovo con la
 * striscia resa "non toccabile" per un attimo);</li>
 * <li>(1.2.1) acceso di serie per tutti, anche per chi aggiorna, una volta sola (vedi defaultForNewInstall);</li>
 * <li>il ritorno al launcher riporta davanti quello già aperto (REORDER_TO_FRONT), mai uno nuovo; "Apertura…" in basso
 * finché la finestra arriva davanti, al massimo 4 s;</li>
 * <li>si nasconde con tastiera, chiamata, retromarcia/360, sopra il launcher e (di serie) sopra AA/CarPlay; con MG4
 * Swipe attiva resta spenta (il suo servizio non si tocca).</li>
 * </ul>
 * Log home.gesto: avvio della striscia (tipo di finestra), gesto (zona, app sotto, esito, tempo), motivo quando è
 * nascosta, solo quando cambia.
 */
public final class BottomSwipe {
    private static final int STRIP_DP = 12, CORNER_DP = 72, SWIPE_DP = 48, FLING_DP = 24, FLING_DPS = 400;
    private static final long CHECK_MS = 1000, OPENING_MAX_MS = 4000;
    public static final String TYPE_NAME = "TYPE_APPLICATION_OVERLAY (finestra del launcher)";

    private static Context app;
    private static View strip, opening;
    private static WindowManager.LayoutParams lp;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable CHECK = BottomSwipe::check;
    private static String lastState = "", lastTop = "";
    /** Ultima app sopra cui la striscia era attiva (per il controllo automatico) e quando. */
    private static volatile String lastShownOver = "";
    private static volatile long lastShownAt;
    private static volatile boolean added, addFailed;
    private static long openingAt;
    private static String openingFor;

    private BottomSwipe() {}

    /** Dal MainActivity (e dal servizio di accessibilità): avvio, una volta per processo; poi si ricontrolla da sola. */
    public static void start(Context c) {
        Context ac = c.getApplicationContext();
        // 1.2.3: prima dello sblocco le preferenze normali non si leggono (crash "credential encrypted storage", tre volte a
        // ogni avvio di Android dalla 1.2.0): si parte al primo USER_UNLOCKED
        if (!StartGuard.unlocked(ac)) {
            waitUnlock(ac);
            return;
        }
        H.post(() -> {
            if (app == null) {
                app = ac;
                gesturesDefault(app);   // 1.3.8 (punto 3): prima della regola della 1.2.1, che così trova la scelta già fatta
                defaultForNewInstall(app);
            }
            check();
        });
    }

    private static boolean unlockWaiting;

    private static synchronized void waitUnlock(Context ac) {
        if (unlockWaiting) return;
        unlockWaiting = true;
        Diag.put("home.gesto", "in attesa dello sblocco dell'utente");
        try {
            ac.registerReceiver(new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context x, android.content.Intent i) {
                    try {
                        ac.unregisterReceiver(this);
                    } catch (Throwable ignored) {
                    }
                    synchronized (BottomSwipe.class) {
                        unlockWaiting = false;
                    }
                    start(ac);
                }
            }, new android.content.IntentFilter(android.content.Intent.ACTION_USER_UNLOCKED));
        } catch (Throwable e) {
            Diag.error("home.gesto", "attesa dello sblocco: " + e.getClass().getSimpleName());
        }
        // sblocco arrivato nel frattempo
        if (StartGuard.unlocked(ac)) H.post(() -> start(ac));
    }

    /** Opzioni cambiate nelle impostazioni. */
    public static void refresh() {
        H.post(BottomSwipe::check);
    }

    /** 1.2.1: segno che la regola di serie è già stata applicata (una volta sola); da lì conta solo la scelta a mano. */
    static final String K_ON_121 = "gestoBordoAcceso121";

    /**
     * Decisione di Ernesto del 04/12 (uguale alle 4 varianti): gesto dal bordo basso ACCESO DI SERIE anche per chi
     * aggiorna e non l'aveva mai scelto; chi l'aveva spento a mano lo trova spento. Avviso nelle novità (Impostazioni →
     * Gesti). Con MG4 Swipe attiva la striscia resta spenta da sola (hiddenWhy).
     * <p>
     * 1.2.2 (come la SWI69 0.5.2): la 1.2.1 lo accendeva a tutti, anche a chi l'aveva spento a mano. Ora la chiave
     * "scorriPerTornare" salvata vuol dire "scelta dell'utente" e si rispetta. Unica eccezione: la 1.2.0 scriveva da sola
     * "spento" a chi aggiornava; quel valore non è una scelta. Si riconosce dall'ultima versione delle novità ancora
     * salvata ("1.2.0": il popup delle novità si aggiorna 1,5 s dopo, quindi qui si legge ancora quella di prima).
     * Chi è passato dalla 1.2.1 ha già K_ON_121 e non si tocca più.
     */
    private static void defaultForNewInstall(Context c) {
        android.content.SharedPreferences sp = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
        if (sp.getBoolean(K_ON_121, false)) return;
        boolean had = sp.contains("scorriPerTornare");
        String prevNews = sp.getString("novitaVersione", "");
        boolean from120 = had && "1.2.0".equals(prevNews);   // scritto dalla 1.2.0, non dall'utente
        boolean chosen = had && !from120;
        boolean before = sp.getBoolean("scorriPerTornare", false);
        android.content.SharedPreferences.Editor e = sp.edit().putBoolean(K_ON_121, true);
        if (!chosen) e.putBoolean("scorriPerTornare", true);
        e.apply();
        Diag.put("home.gesto", "opzione bordo basso: " + (chosen ? "scelta a mano, lasciata " + (before ? "accesa" : "spenta")
                : "accesa di serie (" + (had ? "valore scritto dalla 1.2.0" : "mai scelta") + ")") + ", avviso nelle novità");
    }

    /**
     * 1.3.8 (punto 3, decisione di Ernesto dell'08/12): bordo basso, sopra AA/CarPlay, tendina dall'alto e menu rapido
     * accesi UNA volta a tutti, anche a chi li aveva spenti (riga nelle novità: si spengono da Impostazioni → Gesti).
     * Dopo resta la scelta dell'utente (segno «gestiSerie138»). Riga gesti.serie a ogni avvio con lo stato attuale.
     */
    static void gesturesDefault(Context c) {
        com.mg4.launcher.ui.Prefs p = new com.mg4.launcher.ui.Prefs(c);
        boolean now = p.gesturesOnOnce();
        Diag.put("gesti.serie", (now ? "accesi adesso (una volta, 1.3.8)" : "già accesi una volta: si rispetta la scelta dell'utente")
                + " · " + gesturesState(c));
    }

    /** Stato attuale dei gesti, per gesti.serie e verifica.gesti. */
    public static String gesturesState(Context c) {
        com.mg4.launcher.ui.Prefs p = new com.mg4.launcher.ui.Prefs(c);
        return "bordo basso " + (p.swipeBack() ? "acceso" : "spento") + " · sopra AA/CarPlay " + (p.gestureOverProjection() ? "acceso" : "spento")
                + " · tendina dall'alto " + (p.topSwipe() ? "accesa" : "spenta") + " · menu rapido " + (p.quickMenu() ? "acceso" : "spento")
                + (EdgeGestures.mg4SwipeActive(c) ? " · MG4 Swipe attiva: i nostri gesti restano spenti" : "");
    }

    /** Per il controllo automatico: la regola di serie è stata applicata. */
    public static boolean onForAllDone(Context c) {
        return c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).getBoolean(K_ON_121, false);
    }

    public static String lastShownOver() {
        return lastShownOver;
    }

    public static long lastShownAt() {
        return lastShownAt;
    }

    public static boolean added() {
        return added;
    }

    public static boolean addFailed() {
        return addFailed;
    }

    // ---- condizioni ------------------------------------------------------------------------------------------------

    /** Motivo per cui la striscia non deve esserci adesso (null = deve esserci). */
    private static String hiddenWhy(Context c, Prefs p, String top) {
        if (!p.swipeBack()) return "opzione spenta";
        if (EdgeGestures.mg4SwipeActive(c)) return "MG4 Swipe attiva";
        if (top == null || top.isEmpty()) return "app davanti non leggibile";
        if (c.getPackageName().equals(top)) return "launcher davanti";
        if (top.startsWith("com.allgo.") && !p.gestureOverProjection()) return "sopra AA/CarPlay (opzione spenta)";
        if (RetroReturn.isCamera(top) || Cam360.ORIG_PKG.equals(top) || top.equals(Cam360.mg4Package(c))
                || OrigCamera.isAnyCamera(c, top) || isKnown360(top)) return "telecamera/360";   // 1.3.8: anche MG4 Vista e le app 360 note
        String cam = p.cam360();
        if (cam.startsWith(Prefs.CAM_APP) && top.equals(cam.substring(Prefs.CAM_APP.length()))) return "telecamera/360";
        VehicleClient v = SelfCheck.vehicle();
        if ((v != null && v.last().gearRaw == 2) || SafetyPause.reverse()) return "retromarcia";
        if (EdgeGestures.inCall(c)) return "chiamata";
        if (keyboardOpen(c)) return "tastiera aperta";
        return null;
    }

    /** 1.3.8: app 360 note (MG4 Vista, MG4-360-Camera-App, MG4 Camera Mod). */
    static boolean isKnown360(String pkg) {
        for (String[] k : Cam360.KNOWN) if (k[0].equals(pkg)) return true;
        return false;
    }

    /** Tastiera aperta: altezza visibile della finestra del metodo di input (metodo nascosto di Android 9). */
    private static boolean keyboardOpen(Context c) {
        try {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            Object h = imm.getClass().getMethod("getInputMethodWindowVisibleHeight").invoke(imm);
            return h instanceof Integer && (Integer) h > 0;
        } catch (Throwable e) {
            return false;
        }
    }

    // ---- ciclo -----------------------------------------------------------------------------------------------------

    private static void check() {
        H.removeCallbacks(CHECK);
        Context c = app;
        if (c == null) return;
        Prefs p = new Prefs(c);
        String top = StartGuard.topPackage(c);
        String why = hiddenWhy(c, p, top);
        if (why == null) show(c, p);
        else hide();
        if (why == null && top != null && !top.equals(lastTop)) {
            lastShownOver = top;
            lastShownAt = System.currentTimeMillis();
        }
        lastTop = top == null ? "" : top;
        // stato nel log solo quando cambia il motivo (mai a ogni cambio di app)
        String st = why == null ? "attiva" : "nascosta: " + why;
        if (!st.equals(lastState)) {
            lastState = st;
            Diag.put("home.gesto", st + (why == null ? " sopra " + top : ""));
        }
        if (opening != null && SystemClock.uptimeMillis() - openingAt > OPENING_MAX_MS) hideOpening("4 s passati");
        if (p.swipeBack()) H.postDelayed(CHECK, CHECK_MS);
    }

    private static WindowManager wm(Context c) {
        return (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
    }

    private static void show(Context c, Prefs p) {
        float d = c.getResources().getDisplayMetrics().density;
        int leftGap = p.quickMenu() ? Math.round(CORNER_DP * d) : 0;   // angolo del menu rapido
        int screenW = c.getResources().getDisplayMetrics().widthPixels;
        if (strip != null) {
            if (lp.x != leftGap) {
                lp.x = leftGap;
                lp.width = screenW - leftGap;
                try {
                    wm(c).updateViewLayout(strip, lp);
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        try {
            View v = new View(c);
            WindowManager.LayoutParams l = new WindowManager.LayoutParams(screenW - leftGap, Math.round(STRIP_DP * d),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
            l.gravity = Gravity.BOTTOM | Gravity.START;
            l.x = leftGap;
            l.setTitle("MG4Launcher-bordoBasso");
            v.setOnTouchListener(new Gesture(c, v, l));
            wm(c).addView(v, l);
            strip = v;
            lp = l;
            if (!added) Diag.put("home.gesto", "striscia creata: " + TYPE_NAME + ", alta " + STRIP_DP + " dp");
            added = true;
            addFailed = false;
        } catch (Throwable e) {
            addFailed = true;
            Diag.put("home.gesto", "striscia non creata (" + TYPE_NAME + "): " + e.getClass().getSimpleName());
        }
    }

    private static void hide() {
        if (strip == null) return;
        try {
            wm(app).removeView(strip);
        } catch (Throwable ignored) {
        }
        strip = null;
    }

    // ---- azioni ----------------------------------------------------------------------------------------------------

    static boolean rhd(Context c) {
        String side = new Prefs(c).driveSide();
        return Prefs.DRIVE_RIGHT.equals(side) || Prefs.DRIVE_AUTO.equals(side) && CarFeatures.isRightHandDrive(c);
    }

    /** Indietro: servizio di accessibilità se c'è, altrimenti tasto Indietro iniettato. */
    private static String back() {
        AccessibilityService svc = EdgeGestures.service();
        if (svc != null && svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) return "Indietro ok (accessibilità)";
        long now = SystemClock.uptimeMillis();
        boolean a = inject(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD));
        boolean b = inject(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD));
        return a && b ? "Indietro ok (tasto iniettato)" : "Indietro non riuscito";
    }

    /** InputManager.injectInputEvent (nascosto; INJECT_EVENTS con firma platform), modo asincrono. */
    static boolean inject(android.view.InputEvent e) {
        try {
            Object im = Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null);
            Object r = im.getClass().getMethod("injectInputEvent", android.view.InputEvent.class, int.class).invoke(im, e, 0);
            return Boolean.TRUE.equals(r);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Zona destra: il launcher già aperto, oppure l'app scelta se è già aperta (riportata davanti, mai da zero). */
    private static String right(Context c) {
        // 1.4.0 (punto 1): gesto dell'utente, ma mai in R né nei 3 s dopo
        String no = Front.blockReason(c, true);
        if (no != null) {
            Diag.put("front.bloccato", "gesto dal basso (destra) · fermato: " + no);
            return "fermato: " + no;
        }
        String a = new Prefs(c).gestureApp();
        if (!a.isEmpty() && !a.equals(c.getPackageName())) {
            int task = EdgeGestures.runningTask(c, a);
            if (task >= 0) {
                try {
                    ((android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).moveTaskToFront(task, 0);
                    showOpening(c, a);
                    return a + " riportata davanti";
                } catch (Throwable e) {
                    // si va al launcher
                }
            }
        }
        try {
            Intent i = new Intent(c, MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            c.startActivity(i);
            showOpening(c, c.getPackageName());
            return "launcher" + (a.isEmpty() ? "" : " (" + a + " non aperta)");
        } catch (Throwable e) {
            return "launcher non riuscito: " + e.getClass().getSimpleName();
        }
    }

    // ---- "Apertura…" -----------------------------------------------------------------------------------------------

    private static void showOpening(Context c, String pkg) {
        Prefs p = new Prefs(c);
        if (!p.gestureOpening()) return;
        hideOpening(null);
        try {
            Theme t = Theme.current(c, p);
            float d = c.getResources().getDisplayMetrics().density;
            TextView tv = new TextView(c);
            tv.setText(c.getString(R.string.gest_opening));
            tv.setTextColor(t.text);
            tv.setTextSize(18);
            tv.setPadding(Math.round(24 * d), Math.round(12 * d), Math.round(24 * d), Math.round(12 * d));
            tv.setBackground(Ui.round(t.overlay, 24 * d));
            WindowManager.LayoutParams l = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
            l.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            l.y = Math.round(40 * d);
            l.setTitle("MG4Launcher-apertura");
            wm(c).addView(tv, l);
            opening = tv;
            openingAt = SystemClock.uptimeMillis();
            openingFor = pkg;
            H.postDelayed(CHECK_OPENING, 200);
        } catch (Throwable ignored) {
        }
    }

    private static final Runnable CHECK_OPENING = new Runnable() {
        @Override
        public void run() {
            if (opening == null) return;
            String top = StartGuard.topPackage(app);
            if (openingFor != null && openingFor.equals(top)) hideOpening("finestra davanti in " + (SystemClock.uptimeMillis() - openingAt) + " ms");
            else if (SystemClock.uptimeMillis() - openingAt > OPENING_MAX_MS) hideOpening("4 s passati");
            else H.postDelayed(this, 200);
        }
    };

    private static void hideOpening(String why) {
        if (opening == null) return;
        try {
            wm(app).removeView(opening);
        } catch (Throwable ignored) {
        }
        opening = null;
        H.removeCallbacks(CHECK_OPENING);
        if (why != null) Diag.putQuiet("home.gesto", "Apertura… tolta: " + why);
    }

    // ---- gesto -----------------------------------------------------------------------------------------------------

    private static final class Gesture implements View.OnTouchListener {
        private final Context c;
        private final View view;
        private final WindowManager.LayoutParams l;
        private final float d;
        private float downX = Float.NaN, downY;
        private long downAt;
        private boolean done;
        private VelocityTracker vt;

        Gesture(Context c, View view, WindowManager.LayoutParams l) {
            this.c = c;
            this.view = view;
            this.l = l;
            this.d = c.getResources().getDisplayMetrics().density;
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    downAt = SystemClock.uptimeMillis();
                    done = false;
                    if (vt != null) vt.recycle();
                    vt = VelocityTracker.obtain();
                    vt.addMovement(e);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (vt != null) vt.addMovement(e);
                    if (!done && !Float.isNaN(downX) && downY - e.getRawY() >= SWIPE_DP * d) fire("scorrimento");
                    return true;
                case MotionEvent.ACTION_UP: {
                    if (vt != null) {
                        vt.addMovement(e);
                        vt.computeCurrentVelocity(1000);
                    }
                    float up = downY - e.getRawY();
                    float vy = vt == null ? 0 : -vt.getYVelocity();
                    if (!done && !Float.isNaN(downX) && up >= FLING_DP * d && vy >= FLING_DPS * d) fire("lancio");
                    int slop = ViewConfiguration.get(c).getScaledTouchSlop();
                    boolean tap = !done && !Float.isNaN(downX) && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) < slop
                            && SystemClock.uptimeMillis() - downAt < ViewConfiguration.getLongPressTimeout();
                    if (tap) passTap(downX, downY);
                    reset();
                    return true;
                }
                default:
                    reset();
                    return true;
            }
        }

        private void reset() {
            downX = Float.NaN;
            if (vt != null) {
                vt.recycle();
                vt = null;
            }
        }

        private void fire(String how) {
            done = true;
            boolean leftHalf = downX < c.getResources().getDisplayMetrics().widthPixels / 2f;
            boolean isBack = rhd(c) != leftHalf;   // guida a destra: zone scambiate
            String under = lastTop;
            long t0 = SystemClock.uptimeMillis();
            String res = isBack ? back() : right(c);
            Diag.put("home.gesto", "usato: zona " + (leftHalf ? "sinistra" : "destra") + " (" + how + ") sopra " + under + " → " + res
                    + " · " + (SystemClock.uptimeMillis() - t0) + " ms");
            H.postDelayed(BottomSwipe::check, 400);
        }

        /** Tocco semplice: striscia "non toccabile" per un attimo e tocco ripetuto sull'app sotto. */
        private void passTap(float x, float y) {
            try {
                l.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                wm(c).updateViewLayout(view, l);
                H.postDelayed(() -> {
                    long now = SystemClock.uptimeMillis();
                    MotionEvent dn = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
                    dn.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                    MotionEvent up = MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, x, y, 0);
                    up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                    boolean ok = inject(dn) && inject(up);
                    dn.recycle();
                    up.recycle();
                    if (!ok) Diag.putQuiet("home.gesto", "tocco non passato all'app");
                    H.postDelayed(() -> {
                        l.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                        try {
                            if (view.isAttachedToWindow()) wm(c).updateViewLayout(view, l);
                        } catch (Throwable ignored) {
                        }
                    }, 80);
                }, 30);
            } catch (Throwable e) {
                Diag.putQuiet("home.gesto", "tocco non passato all'app: " + e.getClass().getSimpleName());
            }
        }
    }
}
