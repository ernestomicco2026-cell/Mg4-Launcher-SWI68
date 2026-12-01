package com.mg4.launcher.ui;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.SysSettings;

/**
 * 1.0.8 (punto 6, issue SWI68 #42): tendina del launcher dal bordo alto. Sulla SWI68 il comando di Android per le
 * impostazioni rapide risponde "fatto" ma il sistema SAIC non mostra niente: qui c'è una tendina nostra, nello stile del
 * launcher. Voci solo se l'auto le lascia comandare davvero (lette prima e rilette dopo il comando); una voce che non
 * risponde resta nascosta e finisce nel log (tendina.voci):
 * <ul>
 * <li>luminosità dello schermo (SettingsService SAIC, come la tendina di sistema);</li>
 * <li>luminosità automatica (stesso servizio).</li>
 * </ul>
 * 1.1.0 (punto 7, issue SWI68 #50): Wi-Fi, Bluetooth, hotspot e dati mobili con lo stato (NetToggles): solo le voci
 * che si leggono e che hanno risposto ai comandi; quella che non cambia resta nascosta fino al prossimo avvio
 * (log tendina.rete). Spegni schermo: resta fuori. Volume della voce del navigatore: nel firmware R69 non c'è un
 * comando pubblico, quindi non c'è. Aprire la tendina toccando le icone di stato in alto a destra non si fa: quella
 * zona è della barra di sistema SAIC e per sentirne i tocchi bisognerebbe coprirla (si ruberebbero i tocchi al
 * sistema). Un tocco fuori dalla tendina la chiude.
 */
public final class TopPanel {
    private static FrameLayout root;
    private static AccessibilityService owner;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean othersLogged;
    /** Voce che non ha risposto al comando (rilettura diversa): dalla prossima apertura resta nascosta. */
    private static volatile boolean brightDead, autoDead;

    private TopPanel() {}

    public static boolean isOpen() {
        return root != null;
    }

    public static void open(AccessibilityService svc) {
        if (root != null) return;
        Context c = svc.getApplicationContext();
        SysSettings.start(c);
        new Thread(() -> {
            int bright = SysSettings.brightness(), auto = SysSettings.autoBrightness();
            int[] net = new int[4];
            for (int k = 0; k < 4; k++) net[k] = com.mg4.launcher.svc.NetToggles.dead(k) ? -1 : com.mg4.launcher.svc.NetToggles.state(c, k);
            MAIN.post(() -> show(svc, bright, auto, net));
        }, "mg4-tendina").start();
    }

    private static final int[] NET_LABELS = {R.string.tp_wifi, R.string.tp_bluetooth, R.string.tp_hotspot, R.string.tp_data};

    private static void show(AccessibilityService svc, int bright, int auto, int[] net) {
        if (root != null) return;
        Context c = svc.getApplicationContext();
        Prefs p = new Prefs(c);
        Theme t = Theme.current(c, p);
        FrameLayout r = new FrameLayout(svc);
        r.setBackgroundColor(t.shadow);   // palette MG4
        r.setClickable(true);
        r.setOnClickListener(v -> close("tocco fuori dalla tendina"));
        LinearLayout panel = Ui.column(svc);
        panel.setBackground(Ui.round(t.panel, Ui.dp(svc, 28)));
        panel.setPadding(Ui.dp(svc, 32), Ui.dp(svc, 24), Ui.dp(svc, 32), Ui.dp(svc, 28));
        panel.setClickable(true);
        panel.addView(Ui.text(svc, L.s(R.string.tp_title), 24, t.text, Ui.MEDIUM));
        StringBuilder log = new StringBuilder();
        if (brightDead) {
            bright = -1;
            log.append("luminosità no (non ha risposto al comando) · ");
        }
        if (autoDead) auto = -1;
        if (bright >= 0) {
            panel.addView(Ui.text(svc, L.s(R.string.tp_brightness), 18, t.sub, Ui.REGULAR), top(svc, 18));
            SeekBar sb = new SeekBar(svc);
            sb.setMax(100);
            sb.setProgress(Math.round(bright / 2.55f));
            sb.setProgressTintList(android.content.res.ColorStateList.valueOf(t.text));
            sb.setThumbTintList(android.content.res.ColorStateList.valueOf(t.text));
            sb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(t.track));
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                    if (fromUser) setBrightness(v, false);
                }

                @Override
                public void onStartTrackingTouch(SeekBar s) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar s) {
                    setBrightness(s.getProgress(), true);
                }
            });
            panel.addView(sb, Ui.margins(new LinearLayout.LayoutParams(-1, Ui.tp(svc, 56)), 0, Ui.dp(svc, 6), 0, 0));
            log.append("luminosità sì (").append(bright).append("/255)");
        } else {
            if (!brightDead) log.append("luminosità no (servizio impostazioni non risponde)");
        }
        if (auto >= 0) {
            boolean[] on = {auto == 1};
            TextView a = Ui.text(svc, L.s(R.string.tp_auto_brightness) + " · " + L.s(on[0] ? R.string.on : R.string.off), 20, t.text, Ui.MEDIUM);
            a.setGravity(Gravity.CENTER_VERTICAL);
            a.setPadding(Ui.dp(svc, 20), 0, Ui.dp(svc, 20), 0);
            a.setBackground(Ui.pressable(svc, t.chip, 18, t));
            a.setClickable(true);
            a.setOnClickListener(v -> toggleAuto(svc, a, on));
            panel.addView(a, Ui.margins(new LinearLayout.LayoutParams(-2, Ui.tp(svc, 60)), 0, Ui.dp(svc, 14), 0, 0));
            log.append(" · luminosità automatica sì");
        } else {
            log.append(" · luminosità automatica no");
        }
        // 1.1.0 (punto 7): rete, pulsanti a due per riga (con i testi grandi quattro non stanno in una); solo le voci leggibili
        LinearLayout netRow = null;
        for (int k = 0; k < 4; k++) {
            log.append(" · ").append(com.mg4.launcher.svc.NetToggles.name(k)).append(net[k] < 0 ? " no" : " sì");
            if (net[k] < 0) continue;
            final int kind = k;
            boolean[] on = {net[k] == 1};
            TextView b = Ui.text(svc, netText(kind, on[0]), 20, t.text, Ui.MEDIUM);
            b.setGravity(Gravity.CENTER);
            b.setPadding(Ui.dp(svc, 20), 0, Ui.dp(svc, 20), 0);
            b.setBackground(Ui.pressable(svc, t.chip, 18, t));
            b.setClickable(true);
            b.setOnClickListener(v -> toggleNet(svc, b, kind, on));
            if (netRow == null || netRow.getChildCount() == 2) {
                netRow = Ui.row(svc);
                panel.addView(netRow, Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, Ui.dp(svc, 14), 0, 0));
            }
            netRow.addView(b, Ui.margins(new LinearLayout.LayoutParams(-2, Ui.tp(svc, 60)), netRow.getChildCount() == 0 ? 0 : Ui.dp(svc, 10), 0, 0, 0));
        }
        if (!othersLogged) {
            othersLogged = true;
            log.append(" · fuori: spegni schermo, volume voce del navigatore (nessun comando nel firmware R69)");
        }
        Diag.put("tendina.voci", log.toString());
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Ui.dp(svc, 900), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pl.topMargin = Ui.dp(svc, 12);
        r.addView(panel, pl);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        try {
            ((WindowManager) svc.getSystemService(Context.WINDOW_SERVICE)).addView(r, lp);
            root = r;
            owner = svc;
        } catch (Throwable e) {
            Diag.put("tendina.gesto", "tendina non aperta: " + e.getClass().getSimpleName());
        }
    }

    private static long lastSet;
    private static volatile int wantBright = -1;

    /** Luminosità 0-100 dalla barra: al massimo 5 comandi al secondo, l'ultimo sempre; rilettura dopo il rilascio. */
    private static void setBrightness(int pct, boolean last) {
        long now = android.os.SystemClock.uptimeMillis();
        if (!last && now - lastSet < 200) return;
        lastSet = now;
        int v = Math.round(pct * 2.55f);
        wantBright = v;
        new Thread(() -> {
            try {
                SysSettings.setBrightness(v);
                if (!last) return;
                Thread.sleep(500);
                int after = SysSettings.brightness();
                boolean ok = Math.abs(after - wantBright) <= 3;
                if (!ok) brightDead = true;
                Diag.put("tendina.gesto", "luminosità " + v + "/255 · riletta " + after + (ok ? " · ok" : " · NON cambiata: voce nascosta"));
            } catch (Exception e) {
                Diag.put("tendina.gesto", "luminosità non impostata: " + e.getClass().getSimpleName());
            }
        }, "mg4-luminosita").start();
    }

    private static void toggleAuto(AccessibilityService svc, TextView a, boolean[] on) {
        boolean want = !on[0];
        new Thread(() -> {
            String res;
            int after = -1;
            try {
                SysSettings.setAutoBrightness(want);
                Thread.sleep(500);
                after = SysSettings.autoBrightness();
                res = (after == 1) == want ? "ok" : "NON cambiata: voce nascosta";
                if ((after == 1) != want) autoDead = true;
            } catch (Exception e) {
                res = "errore " + e.getClass().getSimpleName();
            }
            Diag.put("tendina.gesto", "luminosità automatica → " + (want ? "accesa" : "spenta") + " · riletta " + after + " · " + res);
            final int af = after;
            MAIN.post(() -> {
                if (af >= 0) on[0] = af == 1;
                a.setText(L.s(R.string.tp_auto_brightness) + " · " + L.s(on[0] ? R.string.on : R.string.off));
            });
        }, "mg4-luminosita").start();
    }

    private static String netText(int kind, boolean on) {
        return L.s(NET_LABELS[kind]) + " · " + L.s(on ? R.string.on : R.string.off);
    }

    /** 1.1.0: comando con rilettura (NetToggles); se non cambia la voce sparisce. Un comando alla volta per voce. */
    private static void toggleNet(AccessibilityService svc, TextView b, int kind, boolean[] on) {
        if (!b.isEnabled()) return;
        b.setEnabled(false);
        b.setAlpha(0.5f);
        boolean want = !on[0];
        Context c = svc.getApplicationContext();
        new Thread(() -> {
            boolean ok = com.mg4.launcher.svc.NetToggles.set(c, kind, want);
            int now = com.mg4.launcher.svc.NetToggles.state(c, kind);
            MAIN.post(() -> {
                if (!ok) {
                    b.setVisibility(View.GONE);
                    return;
                }
                if (now >= 0) on[0] = now == 1;
                b.setText(netText(kind, on[0]));
                b.setEnabled(true);
                b.setAlpha(1f);
            });
        }, "mg4-tendina-rete").start();
    }

    private static LinearLayout.LayoutParams top(Context c, int dp) {
        return Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, Ui.dp(c, dp), 0, 0);
    }

    public static void close(String why) {
        FrameLayout r = root;
        AccessibilityService svc = owner;
        root = null;
        owner = null;
        if (r != null && svc != null) {
            try {
                ((WindowManager) svc.getSystemService(Context.WINDOW_SERVICE)).removeView(r);
            } catch (Throwable ignored) {
            }
        }
    }
}
