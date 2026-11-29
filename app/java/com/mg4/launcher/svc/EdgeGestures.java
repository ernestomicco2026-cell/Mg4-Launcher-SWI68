package com.mg4.launcher.svc;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.ImageView;

import com.mg4.launcher.MainActivity;
import com.mg4.launcher.R;
import com.mg4.launcher.ui.Cam360;
import com.mg4.launcher.ui.Prefs;
import com.mg4.launcher.ui.QuickMenu;
import com.mg4.launcher.ui.Theme;
import com.mg4.launcher.ui.Ui;

/**
 * 1.0.8 (punti 5 e 7): gesti dal bordo, come idea presa da MG4 Swipe (GPLv3: nessun codice copiato).
 * <p>
 * Tutto con finestre del servizio di accessibilità (TYPE_ACCESSIBILITY_OVERLAY, nessun permesso in più):
 * <ul>
 * <li>striscia invisibile alta 12 dp sul bordo basso (opzione "scorriPerTornare", chiave di prima), divisa in due zone:
 * SINISTRA = Indietro, DESTRA = launcher (o l'app scelta). Con la guida a destra le zone si scambiano;</li>
 * <li>pulsante Indietro galleggiante (spento di serie), trascinabile, posizione ricordata;</li>
 * <li>striscia sul bordo sinistro per il menu rapido (spento di serie).</li>
 * </ul>
 * Un tocco semplice sulla striscia passa all'app sotto (si ripete il tocco con dispatchGesture dopo aver reso la
 * striscia "non toccabile" per un attimo): nessun tocco rubato. Tutto si nasconde con tastiera aperta, chiamata,
 * retromarcia/360 e pannelli di sistema. Angoli morti: la striscia in basso e quella in alto lasciano libero l'angolo
 * del menu rapido, e il bordo sinistro lascia liberi gli angoli in alto e in basso. Sopra Android Auto/CarPlay la striscia
 * in basso è spenta di serie. Se MG4 Swipe è attivo i nostri gesti restano spenti (e non si tocca il suo servizio).
 * Il gesto non riapre mai un altro launcher e non avvia app da zero: riporta davanti la finestra già aperta.
 * Log home.gesto (zona ed esito; stato solo quando cambia) e menuRapido.
 */
public final class EdgeGestures {
    public static final String MG4_SWIPE_PKG = "com.tommasov.mg4swipenovalauncher";
    private static final int STRIP_DP = 12, SWIPE_DP = 80, EDGE_SWIPE_DP = 60, CORNER_DP = 72, BACK_DP = 64;
    private static final long RECHECK_MS = 1500;

    private static AccessibilityService owner;
    private static View bottom, left, back;
    private static WindowManager.LayoutParams bottomLp, leftLp, backLp;
    private static String lastPkg = "";
    private static String lastState = "";
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable RECHECK = EdgeGestures::recheck;

    private EdgeGestures() {}

    // ---- condizioni -----------------------------------------------------------------------------------------------

    /** MG4 Swipe attivo come servizio di accessibilità: i nostri gesti restano spenti. */
    public static boolean mg4SwipeActive(Context c) {
        try {
            String cur = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return cur != null && cur.toLowerCase(java.util.Locale.US).contains(MG4_SWIPE_PKG);
        } catch (Throwable e) {
            return false;
        }
    }

    /** Motivo per cui nessun gesto può stare sopra questa app (null = si può). Vale per tutti i gesti. */
    static String blockedCommon(AccessibilityService svc, String pkg) {
        Context c = svc.getApplicationContext();
        if (pkg == null || pkg.isEmpty()) return "app sconosciuta";
        if ("com.android.systemui".equals(pkg)) return "pannelli di sistema";
        if (RetroReturn.isCamera(pkg) || Cam360.ORIG_PKG.equals(pkg) || pkg.equals(Cam360.mg4Package(c))) return "telecamera/360";
        String cam = new Prefs(c).cam360();
        if (cam.startsWith(Prefs.CAM_APP) && pkg.equals(cam.substring(Prefs.CAM_APP.length()))) return "telecamera/360";
        VehicleClient v = SelfCheck.vehicle();
        if (v != null && v.last().gearRaw == 2) return "retromarcia";
        if (inCall(c)) return "chiamata";
        if (keyboardOpen(svc)) return "tastiera aperta";
        return null;
    }

    static boolean inCall(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            int m = am == null ? 0 : am.getMode();
            return m == android.media.AudioManager.MODE_IN_CALL || m == android.media.AudioManager.MODE_IN_COMMUNICATION
                    || m == android.media.AudioManager.MODE_RINGTONE;
        } catch (Throwable e) {
            return false;
        }
    }

    static boolean keyboardOpen(AccessibilityService svc) {
        try {
            for (AccessibilityWindowInfo w : svc.getWindows()) if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isProjection(String pkg) {
        return pkg != null && pkg.startsWith("com.allgo.");
    }

    // ---- ciclo -----------------------------------------------------------------------------------------------------

    /** App in primo piano cambiata (dal servizio di accessibilità). */
    public static void onForeground(AccessibilityService svc, String pkg) {
        newOwner(svc);
        lastPkg = pkg == null ? "" : pkg;
        apply();
    }

    /**
     * Servizio di accessibilità nuovo (riavviato dal sistema o riattivato): le finestre del vecchio sono sparite con lui,
     * quindi i riferimenti si azzerano, altrimenti i gesti non tornerebbero più.
     */
    private static void newOwner(AccessibilityService svc) {
        if (owner == svc) return;
        if (owner != null) {
            bottom = null;
            left = null;
            back = null;
            QuickMenu.close("servizio di accessibilità riavviato");
            com.mg4.launcher.ui.TopPanel.close("servizio di accessibilità riavviato");
            lastState = "";
        }
        owner = svc;
    }

    /** Finestre cambiate (tastiera, pannelli): si ricontrolla. */
    public static void onWindowsChanged(AccessibilityService svc) {
        newOwner(svc);
        H.removeCallbacks(RECHECK);
        H.postDelayed(RECHECK, 200);
    }

    /** Opzioni cambiate nelle impostazioni. */
    public static void refresh(Context c) {
        H.post(EdgeGestures::apply);
    }

    private static void recheck() {
        apply();
    }

    private static void apply() {
        AccessibilityService svc = owner;
        if (svc == null) return;
        Context c = svc.getApplicationContext();
        Prefs p = new Prefs(c);
        boolean swipe = mg4SwipeActive(c);
        String common = blockedCommon(svc, lastPkg);
        boolean ours = c.getPackageName().equals(lastPkg);
        boolean wantBottom = p.swipeBack() && !swipe && common == null && !ours && (!isProjection(lastPkg) || p.gestureOverProjection());
        boolean wantBack = p.floatingBack() && !swipe && common == null && !ours;
        boolean wantLeft = p.quickMenu() && !swipe && common == null && !QuickMenu.isOpen();
        // menu rapido e tendina aperti non devono restare sopra retrocamera/360, chiamata o tastiera
        if (common != null && !"app sconosciuta".equals(common)) {
            if (QuickMenu.isOpen()) QuickMenu.close(common);
            if (com.mg4.launcher.ui.TopPanel.isOpen()) com.mg4.launcher.ui.TopPanel.close(common);
        }
        if (wantBottom) showBottom(svc, p);
        else remove(bottom);
        if (!wantBottom) bottom = null;
        if (wantBack) showBack(svc, p);
        else {
            remove(back);
            back = null;
        }
        if (wantLeft) showLeft(svc);
        else {
            remove(left);
            left = null;
        }
        // stato nel log solo quando cambia davvero (opzioni, MG4 Swipe), mai a ogni cambio di app
        String st = "bordo basso " + (!p.swipeBack() ? "spento" : swipe ? "spento (MG4 Swipe attivo)" : "attivo")
                + " · Indietro galleggiante " + (!p.floatingBack() ? "spento" : swipe ? "spento (MG4 Swipe attivo)" : "attivo")
                + " · menu rapido " + (!p.quickMenu() ? "spento" : swipe ? "spento (MG4 Swipe attivo)" : "attivo")
                + " · sopra AA/CarPlay " + (p.gestureOverProjection() ? "sì" : "no");
        if (!st.equals(lastState)) {
            lastState = st;
            Diag.put("home.gesto", "stato: " + st);
        }
        H.removeCallbacks(RECHECK);
        // chiamata, retromarcia e tastiera non danno sempre un evento: con un gesto acceso si ricontrolla ogni 1,5 s
        if (p.swipeBack() || p.floatingBack() || p.quickMenu() || p.topSwipe() || QuickMenu.isOpen()
                || com.mg4.launcher.ui.TopPanel.isOpen()) H.postDelayed(RECHECK, RECHECK_MS);
    }

    private static void remove(View v) {
        if (v == null || owner == null) return;
        try {
            ((WindowManager) owner.getSystemService(Context.WINDOW_SERVICE)).removeView(v);
        } catch (Throwable ignored) {
        }
    }

    private static WindowManager wm(AccessibilityService svc) {
        return (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
    }

    private static WindowManager.LayoutParams overlay(int w, int h, int gravity) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        lp.gravity = gravity;
        return lp;
    }

    // ---- striscia in basso, due zone --------------------------------------------------------------------------------

    private static void showBottom(AccessibilityService svc, Prefs p) {
        float d = svc.getResources().getDisplayMetrics().density;
        // angolo morto a sinistra verso il bordo del menu rapido
        int leftGap = p.quickMenu() ? Math.round(CORNER_DP * d) : 0;
        if (bottom != null) {
            if (bottomLp.x != leftGap) {
                bottomLp.x = leftGap;
                bottomLp.width = svc.getResources().getDisplayMetrics().widthPixels - leftGap;
                try {
                    wm(svc).updateViewLayout(bottom, bottomLp);
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        try {
            int h = Math.round(STRIP_DP * d), need = Math.round(SWIPE_DP * d);
            View v = new View(svc);
            int screenW = svc.getResources().getDisplayMetrics().widthPixels;
            WindowManager.LayoutParams lp = overlay(screenW - leftGap, h, Gravity.BOTTOM | Gravity.START);
            lp.x = leftGap;
            Strip s = new Strip(svc, v, lp) {
                @Override
                boolean swiped(float dx, float dy) {
                    return -dy >= need;
                }

                @Override
                void onSwipe(float downRawX) {
                    boolean rhd = rhd(svc);
                    boolean leftHalf = downRawX < svc.getResources().getDisplayMetrics().widthPixels / 2f;
                    boolean isBack = rhd != leftHalf;   // guida a destra: zone scambiate
                    if (isBack) goBack(svc, "bordo basso, zona " + (leftHalf ? "sinistra" : "destra"));
                    else goRight(svc, "bordo basso, zona " + (leftHalf ? "sinistra" : "destra"));
                }
            };
            v.setOnTouchListener(s);
            wm(svc).addView(v, lp);
            bottom = v;
            bottomLp = lp;
        } catch (Throwable e) {
            Diag.put("home.gesto", "striscia in basso non aggiunta: " + e.getClass().getSimpleName());
        }
    }

    static boolean rhd(Context c) {
        String side = new Prefs(c).driveSide();
        return Prefs.DRIVE_RIGHT.equals(side) || Prefs.DRIVE_AUTO.equals(side) && CarFeatures.isRightHandDrive(c);
    }

    private static void goBack(AccessibilityService svc, String zone) {
        boolean ok = svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        Diag.put("home.gesto", "usato: " + zone + " → Indietro " + (ok ? "ok" : "non riuscito"));
    }

    /** Zona destra: il launcher, oppure l'app scelta (solo se è già aperta: si riporta davanti, mai da zero). */
    private static void goRight(AccessibilityService svc, String zone) {
        Context c = svc.getApplicationContext();
        String app = new Prefs(c).gestureApp();
        if (!app.isEmpty() && !app.equals(c.getPackageName())) {
            int task = runningTask(c, app);
            if (task >= 0) {
                try {
                    ((android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).moveTaskToFront(task, 0);
                    Diag.put("home.gesto", "usato: " + zone + " → " + app + " riportata davanti");
                    return;
                } catch (Throwable e) {
                    Diag.put("home.gesto", "usato: " + zone + " → " + app + " non riportata (" + e.getClass().getSimpleName() + "): launcher");
                }
            } else {
                Diag.put("home.gesto", "usato: " + zone + " → " + app + " non è aperta: launcher");
            }
        }
        goLauncher(svc, zone);
    }

    @SuppressWarnings("deprecation")   // getRunningTasks: con REAL_GET_TASKS (firma platform) vede tutte le attività
    static int runningTask(Context c, String pkg) {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            for (android.app.ActivityManager.RunningTaskInfo ti : am.getRunningTasks(16)) {
                if (ti.baseActivity != null && pkg.equals(ti.baseActivity.getPackageName())) return ti.id;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    static void goLauncher(AccessibilityService svc, String zone) {
        try {
            Intent i = new Intent(svc, MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            svc.startActivity(i);
            Diag.put("home.gesto", "usato: " + zone + " → launcher");
        } catch (Throwable e) {
            Diag.put("home.gesto", "usato: " + zone + " → launcher non riuscito: " + e.getClass().getSimpleName());
        }
    }

    // ---- bordo sinistro: menu rapido -------------------------------------------------------------------------------

    private static void showLeft(AccessibilityService svc) {
        if (left != null) return;
        try {
            float d = svc.getResources().getDisplayMetrics().density;
            int w = Math.round(STRIP_DP * d), need = Math.round(EDGE_SWIPE_DP * d), corner = Math.round(CORNER_DP * d);
            int screenH = svc.getResources().getDisplayMetrics().heightPixels;
            View v = new View(svc);
            // angoli morti in alto (tendina) e in basso (striscia in basso)
            WindowManager.LayoutParams lp = overlay(w, Math.max(corner, screenH - 2 * corner), Gravity.START | Gravity.TOP);
            lp.y = corner;
            Strip s = new Strip(svc, v, lp) {
                @Override
                boolean swiped(float dx, float dy) {
                    return dx >= need && Math.abs(dy) < dx;
                }

                @Override
                void onSwipe(float downRawX) {
                    remove(left);
                    left = null;
                    QuickMenu.open(svc, lastPkg, () -> H.post(EdgeGestures::apply));
                }
            };
            v.setOnTouchListener(s);
            wm(svc).addView(v, lp);
            left = v;
            leftLp = lp;
        } catch (Throwable e) {
            Diag.put("menuRapido", "bordo sinistro non aggiunto: " + e.getClass().getSimpleName());
        }
    }

    // ---- Indietro galleggiante --------------------------------------------------------------------------------------

    private static void showBack(AccessibilityService svc, Prefs p) {
        if (back != null) return;
        try {
            Context c = svc.getApplicationContext();
            Theme t = Theme.current(c, p);
            float d = svc.getResources().getDisplayMetrics().density;
            int size = Math.round(BACK_DP * d);
            ImageView v = new ImageView(svc);
            v.setImageResource(R.drawable.ic_chev_left);
            v.setColorFilter(t.text);
            int pad = Math.round(16 * d);
            v.setPadding(pad, pad, pad, pad);
            v.setBackground(Ui.round(t.overlay, size / 2f));
            v.setElevation(6 * d);
            v.setContentDescription(c.getString(R.string.back_floating));
            WindowManager.LayoutParams lp = overlay(size, size, Gravity.START | Gravity.TOP);
            int sw = svc.getResources().getDisplayMetrics().widthPixels, sh = svc.getResources().getDisplayMetrics().heightPixels;
            int x = p.floatingBackX(), y = p.floatingBackY();
            lp.x = x < 0 ? Math.round(sw - size - 24 * d) : Math.min(x, sw - size);
            lp.y = y < 0 ? Math.round(sh / 2f - size / 2f) : Math.min(y, sh - size);
            int slop = ViewConfiguration.get(svc).getScaledTouchSlop();
            final float[] st = new float[4];
            final boolean[] moved = {false};
            v.setOnTouchListener((view, e) -> {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        st[0] = e.getRawX();
                        st[1] = e.getRawY();
                        st[2] = lp.x;
                        st[3] = lp.y;
                        moved[0] = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - st[0], dy = e.getRawY() - st[1];
                        if (!moved[0] && Math.hypot(dx, dy) < slop) return true;
                        moved[0] = true;
                        lp.x = Math.max(0, Math.min(sw - size, Math.round(st[2] + dx)));
                        lp.y = Math.max(0, Math.min(sh - size, Math.round(st[3] + dy)));
                        try {
                            wm(svc).updateViewLayout(view, lp);
                        } catch (Throwable ignored) {
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (moved[0]) new Prefs(c).setFloatingBackPos(lp.x, lp.y);
                        else goBack(svc, "Indietro galleggiante");
                        return true;
                    default:
                        return true;
                }
            });
            wm(svc).addView(v, lp);
            back = v;
            backLp = lp;
        } catch (Throwable e) {
            Diag.put("home.gesto", "Indietro galleggiante non aggiunto: " + e.getClass().getSimpleName());
        }
    }

    // ---- striscia con passaggio dei tocchi semplici -------------------------------------------------------------------

    /**
     * Gesto su una striscia: scorrimento abbastanza lungo = azione; tocco semplice = si ripete sull'app sotto (la
     * striscia diventa "non toccabile" per un attimo), così non si ruba nessun tocco.
     */
    abstract static class Strip implements View.OnTouchListener {
        private final AccessibilityService svc;
        private final View view;
        private final WindowManager.LayoutParams lp;
        private float downX = Float.NaN, downY;
        private long downAt;
        private boolean done;

        Strip(AccessibilityService svc, View view, WindowManager.LayoutParams lp) {
            this.svc = svc;
            this.view = view;
            this.lp = lp;
        }

        abstract boolean swiped(float dx, float dy);

        abstract void onSwipe(float downRawX);

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    downAt = SystemClock.uptimeMillis();
                    done = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!done && !Float.isNaN(downX) && swiped(e.getRawX() - downX, e.getRawY() - downY)) {
                        done = true;
                        onSwipe(downX);
                    }
                    return true;
                case MotionEvent.ACTION_UP: {
                    int slop = ViewConfiguration.get(svc).getScaledTouchSlop();
                    boolean tap = !done && !Float.isNaN(downX) && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) < slop
                            && SystemClock.uptimeMillis() - downAt < ViewConfiguration.getLongPressTimeout();
                    if (tap) passTap(downX, downY);
                    downX = Float.NaN;
                    return true;
                }
                default:
                    downX = Float.NaN;
                    return true;
            }
        }

        private void passTap(float x, float y) {
            try {
                WindowManager w = wm(svc);
                lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                w.updateViewLayout(view, lp);
                Path path = new Path();
                path.moveTo(x, y);
                GestureDescription g = new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(path, 0, 50)).build();
                Runnable restore = () -> {
                    lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                    try {
                        if (view.isAttachedToWindow()) w.updateViewLayout(view, lp);
                    } catch (Throwable ignored) {
                    }
                };
                boolean sent = svc.dispatchGesture(g, new AccessibilityService.GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription gd) {
                        H.postDelayed(restore, 50);
                    }

                    @Override
                    public void onCancelled(GestureDescription gd) {
                        H.postDelayed(restore, 50);
                    }
                }, H);
                if (!sent) restore.run();
            } catch (Throwable e) {
                Diag.putQuiet("home.gesto", "tocco non passato all'app: " + e.getClass().getSimpleName());
            }
        }
    }
}
