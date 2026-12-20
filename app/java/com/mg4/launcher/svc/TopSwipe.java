// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.mg4.launcher.ui.Cam360;
import com.mg4.launcher.ui.Prefs;

/**
 * 1.0.6 (issue #42): "Consenti lo scorrimento dall'alto a schermo intero" (opzione nelle impostazioni Home, spenta di
 * serie).
 * <p>
 * Il launcher usa già il modo immersivo "sticky" di Android, ma sulla MG4 il gesto dall'alto a schermo intero non fa
 * comparire niente (issue #42). Con l'opzione accesa c'è una striscia invisibile alta 12 dp sul bordo alto, sopra il
 * launcher e le app a schermo intero (finestra del servizio di accessibilità, come "Scorri in su per tornare"):
 * scorrendo in giù per almeno 60 dp si apre la tendina di sistema (impostazioni rapide, con la luminosità) con il
 * comando di Android per i servizi di accessibilità. La barra di stato e la tendina si richiudono da sole come sempre.
 * Mai sopra i pannelli di sistema e la telecamera/360. Log tendina.gesto.
 * <p>
 * 1.0.8 (punto 6): sulla SWI68 il comando di Android per le impostazioni rapide risponde "fatto" ma il sistema SAIC non
 * mostra niente: ora si apre la tendina del launcher ({@link com.mg4.launcher.ui.TopPanel}). Log: una riga all'avvio,
 * una a ogni cambio dell'opzione e una a ogni uso (prima "attiva sopra …" si ripeteva a ogni cambio di app). Con il
 * menu rapido acceso la striscia lascia libero l'angolo in alto a sinistra.
 * <p>
 * 1.3.0 (punto 3): la tendina nuova segue il dito: dopo 12 dp parte e scende insieme al dito; lasciando, si apre o si
 * richiude ({@link com.mg4.launcher.ui.TopPanel#endDrag}).
 * <p>
 * 1.4.1 (punto 3, SWI68 #65): con «Scorrimento dall'alto al centro: Clima» il terzo centrale del bordo alto apre il clima
 * (MG4 Clima se c'è, altrimenti il clima originale o il pannello clima di sistema), i lati la tendina. Vale anche sopra
 * CarPlay/Android Auto a tutto schermo; mai sopra una telecamera (la striscia lì non c'è) e con la regola di Front.
 * Log gesto.alto = zona · azione.
 * <p>
 * 1.4.1 (punto 5, SWI69 #14): la tendina a volte non scendeva. Cause trovate: la striscia restava tolta dopo un pannello
 * della SystemUI (volume, avvisi) perché tornando alla home Android non sempre manda un evento nuovo; partenza solo nei
 * primi 12 dp; uno scorrimento breve non bastava. Ora: ricontrollo dell'app davanti dopo 1,5 e 5 s, striscia di 20 dp
 * sopra la home (14 sopra le altre app), scorrimento breve e veloce accettato. Log tendina.gesto con il motivo quando
 * uno scorrimento NON apre la tendina.
 */
public final class TopSwipe {
    /** 1.4.1: 20 dp sopra la home (lo spazio libero sopra i pannelli), 14 dp sopra le altre app (prima 12). */
    static final int STRIP_DP_HOME = 20, STRIP_DP_APP = 14;
    private static View strip;
    private static AccessibilityService owner;
    private static int stripH;
    private static String lastLog = "";
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    private TopSwipe() {}

    /** App in primo piano cambiata (dal servizio di accessibilità). */
    public static void onForeground(AccessibilityService svc, String pkg) {
        Context c = svc.getApplicationContext();
        // 1.4.1 (punto 5): un evento senza app non cambia niente (prima toglieva la striscia fino all'evento dopo)
        if (pkg == null || pkg.isEmpty()) return;
        String why = blockedBy(c, pkg);
        if (why == null) show(svc, pkg);
        else {
            hide(why);
            // 1.4.1 (punto 5): dopo un pannello della SystemUI si ricontrolla chi c'è davanti (tornando alla home Android
            // non sempre manda un evento)
            if ("pannelli di sistema".equals(why)) recheck(svc, 1500);
        }
    }

    private static int recheckGen;

    private static void recheck(AccessibilityService svc, long first) {
        final int gen = ++recheckGen;
        for (long at : new long[]{first, 5000}) {
            MAIN.postDelayed(() -> {
                if (gen != recheckGen || strip != null) return;
                new Thread(() -> {
                    String top = StartGuard.topPackage(svc);
                    if (top == null || top.isEmpty() || "com.android.systemui".equals(top)) return;
                    MAIN.post(() -> {
                        if (gen != recheckGen || strip != null) return;
                        String why = blockedBy(svc.getApplicationContext(), top);
                        if (why == null) {
                            show(svc, top);
                            Diag.put("tendina.gesto", "striscia rimessa dopo un pannello di sistema · davanti " + top);
                        }
                    });
                }, "mg4-tendina-ricontrollo").start();
            }, at);
        }
    }

    /** Opzione cambiata nelle impostazioni: con l'opzione spenta la striscia sparisce subito. */
    public static void refresh(Context c) {
        if (!new Prefs(c).topSwipe()) hide("opzione spenta");
        else if (strip != null && owner != null) {   // menu rapido acceso/spento: l'angolo morto cambia
            AccessibilityService svc = owner;
            hide(null);
            show(svc, "");
        }
    }

    private static String blockedBy(Context c, String pkg) {
        if (!new Prefs(c).topSwipe()) return "opzione spenta";
        if (pkg == null || pkg.isEmpty()) return "app sconosciuta";
        if ("com.android.systemui".equals(pkg)) return "pannelli di sistema";
        if (Cam360.ORIG_PKG.equals(pkg) || pkg.equals(Cam360.mg4Package(c)) || OrigCamera.isAnyCamera(c, pkg)
                || BottomSwipe.isKnown360(pkg)) return "telecamera/360";   // 1.3.8: anche MG4 Vista e le app 360 note
        // 1.3.8 (punto 3): gesti accesi di serie: mai in retromarcia né durante una chiamata
        if (SafetyPause.reverse()) return "retromarcia";
        if (EdgeGestures.inCall(c)) return "chiamata";
        String cam = new Prefs(c).cam360();
        if (cam.startsWith(Prefs.CAM_APP) && pkg.equals(cam.substring(Prefs.CAM_APP.length()))) return "telecamera/360 (app scelta)";
        return null;
    }

    /** 1.4.1 (punto 3): zona del bordo alto: 0 sinistra, 1 centro, 2 destra (terzi dello schermo). */
    static int zoneOf(float rawX, int screenW) {
        if (screenW <= 0) return 0;
        return rawX < screenW / 3f ? 0 : rawX < 2f * screenW / 3f ? 1 : 2;
    }

    static final String[] ZONES = {"sinistra", "centro", "destra"};

    /** Clima al centro: solo con la scelta «Clima» e nella zona centrale. */
    static boolean climaZone(Context c, int zone) {
        return zone == 1 && Prefs.TOP_CENTER_CLIMA.equals(new Prefs(c).topCenter());
    }

    /**
     * 1.4.1 (punto 3): apre il clima come il tasto clima della home: MG4 Clima se c'è, poi il clima originale, poi il
     * pannello clima di sistema. Restituisce cosa ha aperto, o null se non c'era niente da aprire (si apre la tendina).
     */
    static String openClima(Context ctx) {
        Context c = ctx.getApplicationContext();
        android.content.pm.PackageManager pm = c.getPackageManager();
        android.content.Intent i = new android.content.Intent("com.mg4.clima.APRI").setPackage("com.mg4.clima");
        String what = "MG4 Clima";
        if (pm.resolveActivity(i, 0) == null) {
            i = new android.content.Intent().setClassName("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity");
            what = "clima originale";
            if (pm.resolveActivity(i, 0) == null) i = pm.getLaunchIntentForPackage("com.saicmotor.hmi.hvac");
        }
        if (i == null) {
            if (SysHvacPanel.supported(c)) return SysHvacPanel.open(c) ? "pannello clima di sistema" : null;
            return null;
        }
        // regola «mai sopra una telecamera» (1.4.0): gesto dell'utente
        if (!Front.canTakeFront(c, "gesto dall'alto: clima", true)) return "non aperto: " + Front.blockReason(c, true);
        try {
            c.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return what;
        } catch (Throwable e) {
            return null;
        }
    }

    /** Scorrimento riuscito nella zona: clima o tendina. */
    private static void fire(AccessibilityService svc, int zone, boolean drag, String how) {
        if (climaZone(svc, zone)) {
            String r = openClima(svc);
            if (r != null) {
                Diag.put("gesto.alto", ZONES[zone] + " · clima (" + r + ")" + how);
                return;
            }
            Diag.put("gesto.alto", ZONES[zone] + " · clima non disponibile: tendina" + how);
        } else {
            Diag.put("gesto.alto", ZONES[zone] + " · tendina" + how);
        }
        Diag.put("tendina.gesto", "usato: tendina del launcher aperta" + how);
        if (drag) com.mg4.launcher.ui.TopPanel.beginDrag(svc);
        else com.mg4.launcher.ui.TopPanel.open(svc);
    }

    private static void show(AccessibilityService svc, String pkg) {
        boolean home = svc.getPackageName().equals(pkg);
        float d0 = svc.getResources().getDisplayMetrics().density;
        int want = Math.round((home ? STRIP_DP_HOME : STRIP_DP_APP) * d0);
        if (strip != null && owner == svc && (pkg.isEmpty() || stripH == want)) return;
        hide(null);
        try {
            WindowManager wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
            float d = d0;
            int h = want;
            View v = new View(svc);
            final float[] down = {Float.NaN, 0};
            final boolean[] started = {false};
            final int[] zone = {0};
            final android.view.VelocityTracker[] vt = {null};
            final float startAt = 4 * d;    // 1.3.0: dopo 12 dp; ora 4 dp: la tendina parte appena il dito si muove
            // 1.4.4 (revisione della PR #72): lo scorrimento del clima al centro resta a 12 dp come prima (un tocco con il
            // dito che trema non deve aprire il clima); i 4 dp valgono solo per la tendina ai lati
            final float climaStartAt = 12 * d;
            final boolean[] clima = {false};
            final float flickMin = 6 * d;   // 1.4.1: scorrimento breve ma veloce
            v.setOnTouchListener((view, e) -> {
                if (vt[0] == null) vt[0] = android.view.VelocityTracker.obtain();
                vt[0].addMovement(e);
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        down[0] = e.getRawY();
                        down[1] = e.getRawX();
                        started[0] = false;
                        zone[0] = zoneOf(e.getRawX(), svc.getResources().getDisplayMetrics().widthPixels);
                        clima[0] = climaZone(svc, zone[0]);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        if (Float.isNaN(down[0])) return true;
                        float dy = e.getRawY() - down[0];
                        if (!started[0] && dy >= (clima[0] ? climaStartAt : startAt)) {
                            String no = refuse(svc);
                            if (no != null) {
                                down[0] = Float.NaN;
                                Diag.put("tendina.gesto", "non aperta: " + no);
                                return true;
                            }
                            if (climaZone(svc, zone[0])) {
                                down[0] = Float.NaN;   // il clima si apre una volta, il resto del gesto non conta
                                fire(svc, zone[0], false, "");
                                return true;
                            }
                            started[0] = true;
                            fire(svc, zone[0], true, "");
                        }
                        if (started[0]) com.mg4.launcher.ui.TopPanel.dragTo(dy);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        float vy = 0;
                        if (vt[0] != null) {
                            vt[0].computeCurrentVelocity(1000);
                            vy = vt[0].getYVelocity();
                        }
                        boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                        if (started[0]) com.mg4.launcher.ui.TopPanel.endDrag(up ? vy : 0);
                        else if (!Float.isNaN(down[0]) && up) {
                            float dy = e.getRawY() - down[0];
                            if (dy >= flickMin && vy > 600) {
                                // 1.4.1 (punto 5): scorrimento breve ma veloce: vale come uno lungo
                                String no = refuse(svc);
                                if (no != null) Diag.put("tendina.gesto", "non aperta: " + no);
                                else fire(svc, zone[0], false, " (scorrimento breve)");
                            } else if (dy >= 2 * d) {
                                Diag.put("tendina.gesto", "non aperta: troppo corto (" + Math.round(dy / d) + " dp, "
                                        + Math.round(vy / d) + " dp/s)");
                            }
                        }
                        started[0] = false;
                        down[0] = Float.NaN;
                        if (vt[0] != null) {
                            vt[0].recycle();
                            vt[0] = null;
                        }
                        return true;
                    }
                    default:
                        return true;
                }
            });
            int gap = new Prefs(svc).quickMenu() ? Math.round(72 * d) : 0;   // angolo morto verso il menu rapido
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(svc.getResources().getDisplayMetrics().widthPixels - gap, h,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = gap;
            wm.addView(v, lp);
            strip = v;
            owner = svc;
            stripH = h;
            recheckGen++;
            // tendina già pronta (viste misurate) per il prossimo gesto; sulla home con calma per non pesare sull'avvio
            MAIN.postDelayed(() -> {
                if (strip == v && owner == svc) com.mg4.launcher.ui.TopPanel.prepare(svc);
            }, home ? 2500 : 700);
            log("attiva");
        } catch (Throwable e) {
            log("striscia non aggiunta: " + e.getClass().getSimpleName());
        }
    }

    /** 1.3.8: niente tendina nostra (né clima) in retromarcia, in chiamata, con la tendina della SystemUI o la nostra aperta. */
    private static String refuse(AccessibilityService svc) {
        return SafetyPause.reverse() ? "retromarcia" : EdgeGestures.inCall(svc) ? "chiamata"
                : Studio.expandOpen() ? "tendina della SystemUI aperta" : com.mg4.launcher.ui.TopPanel.isOpen() ? "tendina già aperta" : null;
    }

    private static void hide(String why) {
        com.mg4.launcher.ui.TopPanel.cancelPrepared();
        if (strip != null && owner != null) {
            try {
                ((WindowManager) owner.getSystemService(Context.WINDOW_SERVICE)).removeView(strip);
            } catch (Throwable ignored) {
            }
        }
        strip = null;
        owner = null;
        stripH = 0;
        // nel log solo lo stato dell'opzione, non ogni app sopra cui la striscia si nasconde
        if ("opzione spenta".equals(why)) log("spenta (opzione)");
    }

    private static void log(String txt) {
        if (txt.equals(lastLog)) return;
        lastLog = txt;
        Diag.put("tendina.gesto", txt);
    }
}
