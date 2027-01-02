// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.SystemPanels;
import com.mg4.launcher.svc.NetToggles;
import com.mg4.launcher.svc.SysSettings;
import com.mg4.launcher.svc.Weather;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.3.0 (punto 3, decisione di Ernesto "tipo A"): tendina dall'alto nuova, stile Android, come tendina-A-giorno/notte.png.
 * <ul>
 *   <li>pannello a tutta larghezza dall'alto, angoli in basso arrotondati, ombra; sotto la home leggermente scurita;</li>
 *   <li>in alto ora grande, data, meteo (icona + temperatura), icone di stato (Bluetooth, Wi-Fi, rete) e la rotella delle
 *   impostazioni del launcher;</li>
 *   <li>barra della luminosità a tutta larghezza (56 dp) con il valore in % a destra;</li>
 *   <li>8 riquadri in 2 righe da 4: icona in un cerchio, nome e stato. Acceso = riquadro pieno col colore del testo e
 *   testo invertito; spento = riquadro grigio (chip). Tocco = accende/spegne (rilettura dopo il comando); pressione
 *   lunga = impostazioni di quella funzione. Quali e in che ordine si sceglie in Gesti → Tendina; quelli che l'auto non
 *   permette (lettura non riuscita o comando che non risponde) non compaiono;</li>
 *   <li>in basso una linguetta: si chiude scorrendo verso l'alto, toccando fuori o con Indietro;</li>
 *   <li>apertura e chiusura animate (250 ms), anche col dito che trascina dal bordo alto ({@link #beginDrag}).</li>
 * </ul>
 * Comandi come prima (NetToggles, SysSettings), sempre con rilettura. Log: tendina.stato (aperta/chiusa e motivo),
 * tendina.riquadro (riquadro toccato ed esito), tendina.voci (riquadri disponibili su questa auto). Nei log niente nomi
 * di reti o di telefoni.
 */
public final class TopPanel {
    private static final long ANIM_MS = 250;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static FrameLayout root, preparedRoot;
    private static LinearLayout panel, preparedPanel;
    private static AccessibilityService owner, preparedOwner;
    private static String preparedKey;
    private static Theme theme;
    private static boolean closing, dragging;
    private static ValueAnimator anim;
    /** Riquadri che non hanno risposto al comando: nascosti fino al prossimo avvio. */
    private static volatile boolean brightDead;
    private static String lastVoci = "";
    private static TextView clockTv, dateTv, wxTempTv, brightTv, netTypeTv;
    private static ImageView wxIcon, btIcon, wifiIcon, sigIcon, phoneIcon;
    private static BrightBar brightBar;
    private static final Map<String, Tile> TILES = new LinkedHashMap<>();

    private TopPanel() {}

    public static boolean isOpen() {
        return root != null && !closing;
    }

    // ---- apertura ------------------------------------------------------------------------------------------

    /** Apertura completa (animata). */
    public static void open(AccessibilityService svc) {
        if (root != null) return;
        if (!attach(svc)) return;
        Diag.put("tendina.stato", "aperta");
        animateTo(0, null);
    }

    /** 1.3.0: il dito ha iniziato a scendere dal bordo alto: la tendina segue il dito. */
    public static void beginDrag(AccessibilityService svc) {
        if (root != null) return;
        if (!attach(svc)) return;
        dragging = true;
    }

    /**
     * Prepara la tendina (viste create e misurate, finestra non ancora aggiunta) prima del gesto: così all'inizio del
     * trascinamento non si perde un fotogramma a costruirla e l'altezza è già nota per seguirli.
     */
    public static void prepare(AccessibilityService svc) {
        if (root != null) return;
        try {
            Context c = svc.getApplicationContext();
            Prefs p = new Prefs(c);
            String key = stateKey(c, p, Theme.current(c, p));
            if (preparedRoot != null) {
                if (preparedOwner == svc && key.equals(preparedKey)) return;
                cancelPrepared();
            }
            if (!create(svc)) return;
            readAll(c);
        } catch (Throwable e) {
            cancelPrepared();
            Diag.put("tendina.stato", "non preparata: " + e.getClass().getSimpleName());
        }
    }

    /** Scarta la tendina preparata se il gesto non è partito (tocco semplice). */
    public static void cancelPrepared() {
        if (root != null || preparedRoot == null) return;
        if (panel == preparedPanel) panel = null;
        preparedRoot = null;
        preparedPanel = null;
        preparedOwner = null;
        preparedKey = null;
    }

    /** Spostamento del dito dall'inizio del gesto (px, verso il basso positivo). */
    public static void dragTo(float dy) {
        if (root == null || !dragging || panel.getHeight() == 0) return;
        float h = panel.getHeight();
        setOffset(SwipeLogic.clamp(-h + dy, -h, 0f));
    }

    /** Dito sollevato: si apre se è scesa almeno di un quinto (1.4.1; prima un terzo) o il dito andava giù in fretta, altrimenti si richiude. */
    public static void endDrag(float velocityY) {
        if (root == null || !dragging) return;
        dragging = false;
        float h = Math.max(1, panel.getHeight());
        float shown = SwipeLogic.clamp(1 + panel.getTranslationY() / h, 0f, 1f);
        float fling = Ui.dp(owner != null ? owner : panel.getContext(), SwipeLogic.FLING_DP);
        // 1.4.1 (punto 5): basta un quinto della tendina o un dito che scende un po' veloce (prima un terzo / 800)
        if (SwipeLogic.sheetOpen(shown, velocityY, true, fling)) {
            Diag.put("tendina.stato", "aperta (trascinata)");
            animateTo(0, null);
        } else {
            Diag.put("tendina.gesto", "non aperta: trascinata poco (" + Math.round(shown * 100) + "% della tendina, "
                    + Math.round(velocityY) + " px/s)");
            close("trascinata poco");
        }
    }

    /** Crea le viste, le misura e le lascia pronte ma non ancora in finestra. */
    private static boolean create(AccessibilityService svc) {
        Context c = svc.getApplicationContext();
        SysSettings.start(c);
        Prefs p = new Prefs(c);
        Theme t = Theme.current(c, p);
        theme = t;
        preparedKey = stateKey(c, p, t);
        closing = false;
        dragging = false;
        FrameLayout r = new FrameLayout(svc);
        r.setBackgroundColor(t.day ? 0x66000000 : 0x99000000);
        r.getBackground().setAlpha(0);
        r.setClickable(true);
        r.setOnClickListener(v -> close("tocco fuori dalla tendina"));
        // 1.3.4 (issue #57): la finestra non prende più il fuoco (vedi sotto), quindi il tasto Indietro non arriva qui
        // e va all'app davanti, come con il menu rapido. Si chiude col tocco fuori, col gesto verso l'alto e con la
        // maniglia; il dock (che aveva Indietro) è nascosto dallo schermo intero, e sotto la tendina i gesti del
        // launcher non si raggiungono, quindi in pratica non si perde niente.
        LinearLayout pn = new PanelLayout(svc);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(t.panel);
        float rad = Ui.dp(svc, 40);
        bg.setCornerRadii(new float[]{0, 0, 0, 0, rad, rad, rad, rad});
        pn.setBackground(bg);
        pn.setElevation(Ui.dp(svc, 24));
        pn.setPadding(Ui.dp(svc, 48), Ui.dp(svc, 22), Ui.dp(svc, 48), Ui.dp(svc, 14));
        pn.setClickable(true);
        addHeader(svc, pn, t);
        addBrightness(svc, pn, t);
        addTiles(svc, pn, t, p);
        addHandle(svc, pn, t);
        r.addView(pn, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        // se durante il trascinamento arrivano i dati e il pannello cresce in altezza, il bordo inferiore resta al dito
        pn.addOnLayoutChangeListener((v, l, tp, rr, bb, ol, ot, or, ob) -> {
            if (dragging && panel == v && ob - ot > 0 && bb - tp > ob - ot)
                v.setTranslationY(v.getTranslationY() - ((bb - tp) - (ob - ot)));
        });
        panel = pn;
        preparedRoot = r;
        preparedPanel = pn;
        preparedOwner = svc;
        measureRoot(r, pn, svc);
        return true;
    }

    private static void measureRoot(FrameLayout r, LinearLayout pn, AccessibilityService svc) {
        int w = svc.getResources().getDisplayMetrics().widthPixels;
        int hgt = svc.getResources().getDisplayMetrics().heightPixels;
        r.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(hgt, View.MeasureSpec.EXACTLY));
        r.layout(0, 0, w, hgt);
        pn.setTranslationY(-Math.max(1, pn.getHeight()));
    }

    /** Aggiunge in finestra la tendina preparata (o la costruisce se il gesto è partito senza preparazione). */
    private static boolean attach(AccessibilityService svc) {
        if (preparedRoot != null && preparedOwner == svc) {
            Context c = svc.getApplicationContext();
            Prefs p = new Prefs(c);
            if (!stateKey(c, p, Theme.current(c, p)).equals(preparedKey)) cancelPrepared();
        }
        if (preparedRoot == null || preparedOwner != svc) {
            cancelPrepared();
            if (!create(svc)) return false;
        }
        FrameLayout r = preparedRoot;
        LinearLayout pn = preparedPanel;
        preparedRoot = null;
        preparedPanel = null;
        preparedOwner = null;
        dragging = false;
        measureRoot(r, pn, svc);
        // 1.3.4 (issue #57): FLAG_NOT_FOCUSABLE. Quando il fuoco passava alla tendina Android ricalcolava le barre e
        // rimostrava per un attimo il dock SAIC prima che arrivasse la richiesta di schermo intero. Senza fuoco l'app
        // davanti resta quella con il fuoco e le sue barre non cambiano. La finestra copre tutto lo schermo, quindi
        // tocchi, trascinamenti e cursore della luminosità arrivano lo stesso (FLAG_NOT_TOUCH_MODAL non serve: non c'è
        // un "fuori" dalla finestra; il tocco sullo sfondo scuro chiude come prima).
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        // 1.3.2 (issue #57): la tendina prende il fuoco; senza chiedere lo schermo intero Android rimostrava il dock
        // SAIC a sinistra e la barra di stato (e la SystemUI SAIC non li rinasconde da sola). Ora la finestra chiede lo
        // stesso schermo intero del launcher: nessun pannello di sistema compare.
        r.setSystemUiVisibility(SystemPanels.IMMERSIVE);
        lp.systemUiVisibility = SystemPanels.IMMERSIVE;
        SystemPanels.beforeOpen(svc);
        try {
            ((WindowManager) svc.getSystemService(Context.WINDOW_SERVICE)).addView(r, lp);
        } catch (Throwable e) {
            Diag.put("tendina.stato", "non aperta: " + e.getClass().getSimpleName());
            if (panel == pn) panel = null;
            return false;
        }
        root = r;
        panel = pn;
        owner = svc;
        pn.setTranslationY(-Math.max(1, pn.getHeight()));
        tick.run();
        readAll(svc.getApplicationContext());
        SystemPanels.afterOpen(svc);
        return true;
    }

    /** Stato che rende valida la tendina preparata: tema, scala, lingua e riquadri scelti. */
    private static String stateKey(Context c, Prefs p, Theme t) {
        return t.day + "|" + t.bg + "|" + t.panel + "|" + t.text + "|" + t.sub + "|" + t.track + "|" + t.chip + "|"
                + Ui.K + "|" + L.locale() + "|" + p.panelTiles();
    }

    private static void setOffset(float y) {
        if (panel == null || root == null) return;
        panel.setTranslationY(y);
        float h = Math.max(1, panel.getHeight());
        float shown = Math.max(0, Math.min(1, 1 + y / h));
        root.getBackground().setAlpha(Math.round(255 * shown));
    }

    private static void animateTo(float target, Runnable end) {
        if (panel == null) return;
        ValueAnimator a = ValueAnimator.ofFloat(panel.getTranslationY(), target);
        a.setDuration(ANIM_MS);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(v -> setOffset((Float) v.getAnimatedValue()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (anim == a) anim = null;
                if (!cancelled && end != null) end.run();
            }
        });
        ValueAnimator old = anim;
        anim = a;
        if (old != null) old.cancel();
        a.start();
    }

    /** Ferma l'animazione lasciando la tendina dov'è: il dito può riprenderla. */
    private static void stopAnim() {
        ValueAnimator a = anim;
        anim = null;
        if (a != null) a.cancel();
        if (closing) {
            closing = false;
            tick.run();
            Diag.put("tendina.stato", "aperta (chiusura interrotta)");
        }
    }

    // ---- intestazione --------------------------------------------------------------------------------------

    private static void addHeader(Context c, LinearLayout pn, Theme t) {
        LinearLayout h = Ui.row(c);
        h.setGravity(Gravity.CENTER_VERTICAL);
        clockTv = Ui.oneLine(Ui.text(c, "", 60, t.text, Ui.LIGHT));
        clockTv.setLetterSpacing(-0.02f);
        h.addView(clockTv);
        dateTv = Ui.oneLine(Ui.text(c, "", 24, t.sub, Ui.REGULAR));
        h.addView(dateTv, Ui.margins(Ui.lp(-2, -2), Ui.dp(c, 24), Ui.dp(c, 14), 0, 0));
        h.addView(new View(c), Ui.lpWeight(0, 1, 1));
        wxIcon = new ImageView(c);
        h.addView(wxIcon, Ui.lp(Ui.dp(c, 40), Ui.dp(c, 40)));
        wxTempTv = Ui.oneLine(Ui.text(c, "", 28, t.text, Ui.REGULAR));
        h.addView(wxTempTv, Ui.margins(Ui.lp(-2, -2), Ui.dp(c, 8), 0, Ui.dp(c, 28), 0));
        // 1.3.9 (punto 3): ricarica wireless del telefono, accanto a Bluetooth e Wi-Fi, solo quando il piatto carica o avvisa
        phoneIcon = Ui.icon(c, R.drawable.ic_phone_charge, t.sub, 24);
        h.addView(phoneIcon, Ui.margins(Ui.lp(-2, -2), 0, 0, Ui.dp(c, 18), 0));
        btIcon = Ui.icon(c, R.drawable.ic_bluetooth, t.sub, 24);
        h.addView(btIcon, Ui.margins(Ui.lp(-2, -2), 0, 0, Ui.dp(c, 18), 0));
        wifiIcon = Ui.icon(c, R.drawable.ic_wifi, t.sub, 26);
        h.addView(wifiIcon, Ui.margins(Ui.lp(-2, -2), 0, 0, Ui.dp(c, 12), 0));
        netTypeTv = Ui.oneLine(Ui.text(c, "", 20, t.sub, Ui.REGULAR));
        h.addView(netTypeTv, Ui.margins(Ui.lp(-2, -2), 0, 0, Ui.dp(c, 6), 0));
        sigIcon = Ui.icon(c, R.drawable.ic_signal, t.sub, 22);
        h.addView(sigIcon, Ui.margins(Ui.lp(-2, -2), 0, 0, Ui.dp(c, 28), 0));
        for (View v : new View[]{wxIcon, wxTempTv, phoneIcon, btIcon, wifiIcon, netTypeTv, sigIcon}) v.setVisibility(View.GONE);
        // 2.0.1 (regola comune «X e ingranaggio»): TASTO GRANDE (riquadro 72, angoli 22, ic_gear 40 colore sub), stessa posizione
        FrameLayout gear = Ui.bigButton(c, t, R.drawable.ic_gear, L.s(R.string.tp_settings), v -> {
            Diag.put("tendina.riquadro", "rotella → impostazioni del launcher");
            openLauncherSettings(c, -1);
        });
        h.addView(gear, Ui.lp(Ui.dp(c, Ui.BIG_BTN), Ui.dp(c, Ui.BIG_BTN)));
        com.mg4.launcher.svc.Verifiche.tasto("tendina", gear);
        pn.addView(h, new LinearLayout.LayoutParams(-1, Ui.dp(c, 76)));
    }

    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (root == null || clockTv == null) return;
            Date d = new Date();
            clockTv.setText(new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(clockTv.getContext()) ? "HH:mm" : "h:mm",
                    L.locale()).format(d));
            dateTv.setText(new SimpleDateFormat("EEEE d MMMM", L.locale()).format(d));
            MAIN.postDelayed(this, 15_000);
        }
    };

    // ---- luminosità ----------------------------------------------------------------------------------------

    private static void addBrightness(Context c, LinearLayout pn, Theme t) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.icon(c, R.drawable.ic_sun, t.sub, 22), Ui.margins(Ui.lp(-2, -2), 0, 0, Ui.dp(c, 16), 0));
        brightBar = new BrightBar(c, t);
        r.addView(brightBar, Ui.lpWeight(0, Ui.dp(c, 56), 1));
        r.addView(Ui.icon(c, R.drawable.ic_sun, t.text, 34), Ui.margins(Ui.lp(-2, -2), Ui.dp(c, 22), 0, 0, 0));
        brightTv = Ui.text(c, "", 28, t.text, Ui.REGULAR);
        brightTv.setMaxLines(1);
        brightTv.setMinWidth(Ui.dp(c, 84));
        brightTv.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        r.addView(brightTv, Ui.margins(Ui.lp(-2, -2), Ui.dp(c, 8), 0, 0, 0));
        r.setVisibility(View.INVISIBLE);   // finché non si legge la luminosità
        r.setTag("luminosita");
        pn.addView(r, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, Ui.dp(c, 18), 0, 0));
    }

    /** Barra grande della luminosità: parte piena nel colore del testo, sole dentro alla fine della parte piena. */
    static final class BrightBar extends View {
        final Theme t;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.drawable.Drawable sun;
        float pct = 0.5f;

        BrightBar(Context c, Theme t) {
            super(c);
            this.t = t;
            sun = c.getDrawable(R.drawable.ic_sun).mutate();
            sun.setTint(t.text);
            setClickable(true);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float h = getHeight(), w = getWidth(), r = h / 2f;
            p.setColor(t.chip);
            cv.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            float fx = Math.max(h, w * pct);
            p.setColor(t.text);
            cv.drawRoundRect(new RectF(0, 0, fx, h), r, r, p);
            int s = Math.round(h * 0.5f);
            sun.setTint(t.panel);
            sun.setBounds(Math.round(fx - h / 2f - s / 2f), Math.round((h - s) / 2f), Math.round(fx - h / 2f + s / 2f), Math.round((h + s) / 2f));
            sun.draw(cv);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = Math.max(0, Math.min(1, e.getX() / Math.max(1, getWidth())));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
                    pct = x;
                    invalidate();
                    showBright(Math.round(x * 100));
                    setBrightness(Math.round(x * 100), false);
                    return true;
                case MotionEvent.ACTION_UP:
                    pct = x;
                    invalidate();
                    setBrightness(Math.round(x * 100), true);
                    return true;
                default:
                    return true;
            }
        }
    }

    private static void showBright(int pct) {
        if (brightTv != null) brightTv.setText(pct + "%");
    }

    private static long lastSet;
    private static volatile int wantBright = -1;

    /** Luminosità 0-100 dalla barra: al massimo 5 comandi al secondo, l'ultimo sempre; rilettura dopo il rilascio. */
    private static void setBrightness(int pct, boolean last) {
        long now = android.os.SystemClock.uptimeMillis();
        if (!last && now - lastSet < 200) return;
        lastSet = now;
        int v = Math.max(1, Math.round(pct * 2.55f));
        wantBright = v;
        new Thread(() -> {
            try {
                SysSettings.setBrightness(v);
                if (!last) return;
                Thread.sleep(500);
                int after = SysSettings.brightness();
                boolean ok = Math.abs(after - wantBright) <= 3;
                if (!ok) brightDead = true;
                Diag.put("tendina.riquadro", "luminosità " + v + "/255 · riletta " + after + (ok ? " · ok" : " · NON cambiata: barra nascosta"));
            } catch (Exception e) {
                Diag.put("tendina.riquadro", "luminosità non impostata: " + e.getClass().getSimpleName());
            }
        }, "mg4-luminosita").start();
    }

    // ---- riquadri ------------------------------------------------------------------------------------------

    /** Un riquadro: id, viste e stato letto (on 1/0, -1 = non disponibile). */
    static final class Tile {
        final String id;
        final FrameLayout box;
        final FrameLayout circle;
        final ImageView icon;
        final TextView name, sub;
        int on = -1;
        String subText = "";
        boolean busy;
        /** 1.4.1 (punto 2): già mostrato in questa tendina: una lettura o un comando non riuscito non lo toglie più. */
        boolean shown;

        Tile(String id, FrameLayout box, FrameLayout circle, ImageView icon, TextView name, TextView sub) {
            this.id = id;
            this.box = box;
            this.circle = circle;
            this.icon = icon;
            this.name = name;
            this.sub = sub;
        }
    }

    private static int iconOf(String id) {
        switch (id) {
            case Prefs.TP_WIFI: return R.drawable.ic_wifi;
            case Prefs.TP_BT: return R.drawable.ic_bluetooth;
            case Prefs.TP_DATA: return R.drawable.ic_signal;
            case Prefs.TP_HOTSPOT: return R.drawable.ic_hotspot;
            case Prefs.TP_NIGHT: return R.drawable.ic_moon;
            case Prefs.TP_GESTURE: return R.drawable.ic_swipe;
            case Prefs.TP_NAVVOICE: return R.drawable.ic_volume;
            case Prefs.TP_SCREEN: return R.drawable.ic_screen_off;
            case Prefs.TP_POWER: return R.drawable.ic_power;
            default: return R.drawable.ic_brightness_auto;
        }
    }

    public static String nameOf(String id) {
        switch (id) {
            case Prefs.TP_WIFI: return L.s(R.string.tp_wifi);
            case Prefs.TP_BT: return L.s(R.string.tp_bluetooth);
            case Prefs.TP_DATA: return L.s(R.string.tp_data);
            case Prefs.TP_HOTSPOT: return L.s(R.string.tpt_hotspot);
            case Prefs.TP_NIGHT: return L.s(R.string.tp_night);
            case Prefs.TP_GESTURE: return L.s(R.string.tp_gesture);
            case Prefs.TP_NAVVOICE: return L.s(R.string.tp_nav_voice);
            case Prefs.TP_SCREEN: return L.s(R.string.tp_screen_off);
            case Prefs.TP_POWER: return L.s(R.string.power_off);
            default: return L.s(R.string.tp_auto_brightness);
        }
    }

    private static void addTiles(Context c, LinearLayout pn, Theme t, Prefs p) {
        TILES.clear();
        List<String> ids = new ArrayList<>(p.panelTiles());
        LinearLayout grid = Ui.column(c);
        grid.setTag("riquadri");
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            FrameLayout box = new FrameLayout(c);
            box.setClickable(true);
            box.setLongClickable(true);
            LinearLayout in = Ui.row(c);
            in.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout circle = new FrameLayout(c);
            ImageView ic = Ui.icon(c, iconOf(id), t.text, 28);
            circle.addView(ic, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            in.addView(circle, Ui.lp(Ui.dp(c, 62), Ui.dp(c, 62)));
            LinearLayout txt = Ui.column(c);
            TextView nm = Ui.oneLine(Ui.text(c, nameOf(id), 26, t.text, Ui.MEDIUM));
            txt.addView(nm);
            TextView sb = Ui.oneLine(Ui.text(c, "", 20, t.sub, Ui.REGULAR));
            txt.addView(sb, Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, Ui.dp(c, 2), 0, 0));
            in.addView(txt, Ui.margins(Ui.lpWeight(0, -2, 1), Ui.dp(c, 18), 0, 0, 0));
            box.addView(in, new FrameLayout.LayoutParams(-1, -1));
            in.setPadding(Ui.dp(c, 22), 0, Ui.dp(c, 18), 0);
            Tile tile = new Tile(id, box, circle, ic, nm, sb);
            TILES.put(id, tile);
            box.setOnClickListener(v -> tap(c, tile));
            box.setOnLongClickListener(v -> {
                longPress(c, tile);
                return true;
            });
            box.setVisibility(View.INVISIBLE);   // finché non si sa se l'auto lo permette
            style(tile);
        }
        // righe da 4, riempite con i riquadri che resteranno (sistemate in readAll)
        pn.addView(grid, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, Ui.dp(c, 20), 0, 0));
    }

    /** Dispone i riquadri disponibili in righe da 4 (spazi vuoti in fondo all'ultima riga). */
    private static void layoutTiles(Context c) {
        if (panel == null) return;
        LinearLayout grid = panel.findViewWithTag("riquadri");
        if (grid == null) return;
        grid.removeAllViews();
        List<Tile> shown = new ArrayList<>();
        for (Tile t : TILES.values()) {
            if (t.box.getParent() != null) ((ViewGroup) t.box.getParent()).removeView(t.box);
            if (t.on >= 0 || t.shown || Prefs.TP_SCREEN.equals(t.id)) {
                t.shown = true;
                shown.add(t);
            }
        }
        LinearLayout row = null;
        for (int i = 0; i < shown.size(); i++) {
            if (i % 4 == 0) {
                row = Ui.row(c);
                grid.addView(row, Ui.margins(new LinearLayout.LayoutParams(-1, Ui.dp(c, 104)), 0, i == 0 ? 0 : Ui.dp(c, 18), 0, 0));
            }
            Tile t = shown.get(i);
            t.box.setVisibility(View.VISIBLE);
            row.addView(t.box, Ui.margins(Ui.lpWeight(0, -1, 1), i % 4 == 0 ? 0 : Ui.dp(c, 18), 0, 0, 0));
        }
        if (row != null) for (int k = shown.size() % 4; k > 0 && k < 4; k++) {
            row.addView(new View(c), Ui.margins(Ui.lpWeight(0, -1, 1), Ui.dp(c, 18), 0, 0, 0));
        }
    }

    /** Colori del riquadro: acceso = pieno nel colore del testo e testo invertito, spento = chip. Solo palette MG4. */
    private static void style(Tile tile) {
        Theme t = theme;
        Context c = tile.box.getContext();
        boolean on = tile.on == 1;
        tile.box.setBackground(Ui.pressable(c, on ? t.text : t.chip, 24, t));
        // cerchio dell'icona: sul riquadro acceso il "track" del tema opposto, sullo spento il track del tema
        int circle = on ? (t.day ? 0xFF262A30 : 0xFFE1E4E8) : t.track;
        tile.circle.setBackground(Ui.round(circle, Ui.dp(c, 31)));
        tile.icon.setColorFilter(on ? (t.day ? 0xFFFFFFFF : 0xFF111318) : t.text);
        tile.name.setTextColor(on ? t.panel : t.text);
        tile.sub.setTextColor(on ? (t.panel & 0x00FFFFFF) | 0xB3000000 : t.sub);
        tile.sub.setText(tile.subText);
        tile.sub.setVisibility(tile.subText.isEmpty() ? View.GONE : View.VISIBLE);
        tile.box.setAlpha(tile.busy ? 0.6f : 1f);
        tile.box.setContentDescription(tile.name.getText() + (tile.subText.isEmpty() ? "" : ", " + tile.subText));
    }

    private static void addHandle(Context c, LinearLayout pn, Theme t) {
        View h = new View(c);
        h.setBackground(Ui.round(t.track, Ui.dp(c, 3)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 90), Ui.dp(c, 6));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Ui.dp(c, 18);
        pn.addView(h, lp);
    }

    /**
     * Pannello che, quando il dito va in verticale oltre lo slop (anche partendo da un riquadro), prende il gesto e
     * segue il dito 1:1 per chiudere la tendina; se un'animazione è in corso il dito la interrompe e la riprende.
     * La barra della luminosità lo impedisce mentre la si trascina.
     */
    static final class PanelLayout extends LinearLayout {
        private final int slop;
        private float downY = Float.NaN, downX = Float.NaN;
        private float dragBase, anchorY;
        private boolean panelDrag;
        private android.view.VelocityTracker vt;

        PanelLayout(Context c) {
            super(c);
            setOrientation(VERTICAL);
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                if (vt != null) vt.recycle();
                vt = android.view.VelocityTracker.obtain();
                downY = e.getRawY();
                downX = e.getRawX();
                panelDrag = false;
            }
            if (vt != null) vt.addMovement(e);
            boolean r = super.dispatchTouchEvent(e);
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (vt != null) {
                    vt.recycle();
                    vt = null;
                }
                downY = downX = Float.NaN;
                panelDrag = false;
            }
            return r;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) return panelDrag || startDrag(e);
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!panelDrag && !startDrag(e)) return true;
                    moveDrag(e);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (panelDrag) endDrag(e.getActionMasked() == MotionEvent.ACTION_CANCEL);
                    panelDrag = false;
                    return true;
                default:
                    return true;
            }
        }

        /**
         * Fa partire il trascinamento se il dito è andato in verticale oltre lo slop. Da ferma la tendina si chiude
         * solo verso l'alto; durante un'animazione (apertura o chiusura) la si può riprendere in entrambi i versi.
         */
        private boolean startDrag(MotionEvent e) {
            if (Float.isNaN(downY) || root == null || panel == null) return false;
            float dy = e.getRawY() - downY;
            float dx = e.getRawX() - downX;
            if (Math.abs(dy) <= slop || Math.abs(dy) <= Math.abs(dx)) return false;
            boolean moving = anim != null && anim.isRunning();
            if (!moving && dy >= 0) return false;
            if (moving) {
                stopAnim();
                dragBase = panel.getTranslationY();
                anchorY = e.getRawY();
                setOffset(SwipeLogic.clamp(dragBase, -panel.getHeight(), 0f));
            } else {
                dragBase = panel.getTranslationY();
                anchorY = downY;
                setOffset(SwipeLogic.clamp(dragBase + dy, -panel.getHeight(), 0f));
            }
            panelDrag = true;
            return true;
        }

        private void moveDrag(MotionEvent e) {
            if (panel == null || panel.getHeight() == 0) return;
            float h = panel.getHeight();
            setOffset(SwipeLogic.clamp(dragBase + (e.getRawY() - anchorY), -h, 0f));
        }

        private void endDrag(boolean cancel) {
            if (panel == null) return;
            float vy = 0;
            if (!cancel && vt != null) {
                vt.computeCurrentVelocity(1000);
                vy = vt.getYVelocity();
            }
            float h = Math.max(1, panel.getHeight());
            float shown = SwipeLogic.clamp(1 + panel.getTranslationY() / h, 0f, 1f);
            float fling = Ui.dp(getContext(), SwipeLogic.FLING_DP);
            if (SwipeLogic.sheetOpen(shown, vy, false, fling)) animateTo(0, null);
            else close("scorrimento verso l'alto");
        }
    }

    // ---- letture -------------------------------------------------------------------------------------------

    /** Legge tutto su un thread di lavoro, poi aggiorna le viste. */
    private static void readAll(Context c) {
        new Thread(() -> {
            int bright = brightDead ? -1 : SysSettings.brightness();
            Map<String, Object[]> st = new LinkedHashMap<>();
            for (String id : new ArrayList<>(TILES.keySet())) st.put(id, read(c, id));
            float out = Float.NaN;
            com.mg4.launcher.svc.VehicleClient v = com.mg4.launcher.svc.SelfCheck.vehicle();
            if (v != null) {
                float o = v.last().outsideTemp;
                if (o > -60 && o < 70) out = o;
            }
            final float outF = out;
            MAIN.post(() -> apply(c, bright, st, outF));
        }, "mg4-tendina").start();
    }

    /** {on (1/0/-1), testo sotto il nome}. -1 = non disponibile su questa auto (riquadro nascosto). */
    private static Object[] read(Context c, String id) {
        switch (id) {
            case Prefs.TP_WIFI: {
                int s = NetToggles.state(c, NetToggles.WIFI);
                String ssid = s == 1 ? ssid(c) : null;
                return new Object[]{s, s == 1 ? (ssid != null ? ssid : L.s(R.string.tile_on_m)) : L.s(R.string.tile_off_m)};
            }
            case Prefs.TP_BT: {
                int s = NetToggles.state(c, NetToggles.BT);
                String dev = s == 1 ? btDevice() : null;
                return new Object[]{s, s == 1 ? (dev != null ? dev : L.s(R.string.tile_on_m)) : L.s(R.string.tile_off_m)};
            }
            case Prefs.TP_DATA: {
                int s = NetToggles.state(c, NetToggles.DATA);
                String type = s == 1 ? netType(c) : null;
                return new Object[]{s, s == 1 ? (type != null ? type : L.s(R.string.tile_on_m)) : L.s(R.string.tile_off_m)};
            }
            case Prefs.TP_HOTSPOT: {
                int s = NetToggles.state(c, NetToggles.HOTSPOT);
                return new Object[]{s, s == 1 ? L.s(R.string.tile_on_m) : L.s(R.string.tile_off_m)};
            }
            case Prefs.TP_NIGHT: {
                Prefs p = new Prefs(c);
                boolean night = !Theme.wouldBeDay(c, p);
                String mode = p.themeMode();
                String txt = L.s(Prefs.THEME_DAY.equals(mode) ? R.string.theme_day : Prefs.THEME_NIGHT.equals(mode) ? R.string.theme_night : R.string.theme_auto);
                return new Object[]{night ? 1 : 0, txt};
            }
            case Prefs.TP_GESTURE: {
                if (com.mg4.launcher.svc.EdgeGestures.mg4SwipeActive(c)) return new Object[]{-1, ""};
                boolean on = new Prefs(c).swipeBack();
                return new Object[]{on ? 1 : 0, L.s(on ? R.string.tile_on_m : R.string.tile_off_m)};
            }
            case Prefs.TP_NAVVOICE: {
                int vol = SysSettings.navVolume(), max = SysSettings.navVolumeMax();
                if (vol < 0 || max <= 0) return new Object[]{-1, ""};
                return new Object[]{vol > 0 ? 1 : 0, vol > 0 ? Math.round(vol * 100f / max) + "%" : L.s(R.string.tp_muted)};
            }
            case Prefs.TP_SCREEN:
                return new Object[]{SysSettings.saicSystem(c) ? 0 : -1, ""};
            case Prefs.TP_POWER: {
                com.mg4.launcher.svc.VehicleClient v = com.mg4.launcher.svc.SelfCheck.vehicle();
                return new Object[]{v != null && v.hasPowerOff() ? 0 : -1, ""};
            }
            default: {
                int a = SysSettings.autoBrightness();
                return new Object[]{a, a == 1 ? L.s(R.string.tile_on_f) : a == 0 ? L.s(R.string.tile_off_f) : ""};
            }
        }
    }

    private static void apply(Context c, int bright, Map<String, Object[]> st, float out) {
        if (panel == null || (root == null && preparedRoot == null)) return;
        View br = panel.findViewWithTag("luminosita");
        if (br != null) {
            if (bright >= 0 && !brightDead) {
                int pct = Math.round(bright / 2.55f);
                brightBar.pct = pct / 100f;
                brightBar.invalidate();
                showBright(pct);
                br.setVisibility(View.VISIBLE);
            } else {
                br.setVisibility(View.GONE);
            }
        }
        StringBuilder voci = new StringBuilder("luminosità " + (bright >= 0 && !brightDead ? "sì" : "no"));
        for (Map.Entry<String, Object[]> e : st.entrySet()) {
            Tile t = TILES.get(e.getKey());
            if (t == null) continue;
            t.on = (Integer) e.getValue()[0];
            t.subText = (String) e.getValue()[1];
            style(t);
            voci.append(" · ").append(e.getKey()).append(t.on >= 0 ? " sì" : " no");
        }
        layoutTiles(c);
        // intestazione: meteo e icone di stato
        int wx = new Prefs(c).weather() ? Weather.icon(out) : Weather.NONE;
        if (wx >= 0) {
            wxIcon.setImageDrawable(new WeatherIcon(wx));
            wxIcon.setVisibility(View.VISIBLE);
        }
        if (!Float.isNaN(out)) {
            wxTempTv.setText(Math.round(out) + "°C");
            wxTempTv.setVisibility(View.VISIBLE);
        }
        Object[] wifi = st.get(Prefs.TP_WIFI), bt = st.get(Prefs.TP_BT), data = st.get(Prefs.TP_DATA);
        int wifiOn = wifi != null ? (Integer) wifi[0] : NetToggles.state(c, NetToggles.WIFI);
        int btOn = bt != null ? (Integer) bt[0] : -1;
        btIcon.setVisibility(btOn == 1 ? View.VISIBLE : View.GONE);
        wifiIcon.setVisibility(wifiOn == 1 ? View.VISIBLE : View.GONE);
        // 1.3.9 (punto 3): stessa regola della home (2 in carica; 3-7 avviso nel colore caldo; 0, 1, 8 nascosta)
        int ws = com.mg4.launcher.svc.WirelessCharge.state(com.mg4.launcher.svc.WirelessCharge.value());
        Theme th = theme != null ? theme : Theme.current(c, new Prefs(c));
        phoneIcon.setImageResource(ws == com.mg4.launcher.svc.WirelessCharge.WARNING ? R.drawable.ic_phone_warn : R.drawable.ic_phone_charge);
        phoneIcon.setColorFilter(ws == com.mg4.launcher.svc.WirelessCharge.WARNING ? th.warm : th.sub);
        phoneIcon.setVisibility(ws == com.mg4.launcher.svc.WirelessCharge.HIDDEN ? View.GONE : View.VISIBLE);
        String type = data != null && (Integer) data[0] == 1 ? (String) data[1] : null;
        if (type != null && type.length() <= 4) {
            netTypeTv.setText(type);
            netTypeTv.setVisibility(View.VISIBLE);
            sigIcon.setVisibility(View.VISIBLE);
        }
        String v = voci.toString();
        if (!v.equals(lastVoci)) {
            lastVoci = v;
            Diag.put("tendina.voci", v);
        }
    }

    // ---- comandi -------------------------------------------------------------------------------------------

    private static void tap(Context c, Tile tile) {
        if (tile.busy) return;
        if (Prefs.TP_SCREEN.equals(tile.id)) {
            Diag.put("tendina.riquadro", "spegni schermo → comando inviato al sistema (si riaccende toccando lo schermo)");
            close("spegni schermo");
            MAIN.postDelayed(() -> SysSettings.screenOff(c), ANIM_MS + 50);
            return;
        }
        if (Prefs.TP_POWER.equals(tile.id)) {
            // 2.0.5 (punto 4): il tocco non spegne: chiude la tendina e apre la conferma di sempre (PowerOff.ask)
            if (closing) return;   // secondo tocco mentre si chiude
            AccessibilityService svc = owner;
            Theme t = theme;
            if (!PowerOffWindow.reserve(c)) {
                close("spegni la vettura");
                return;
            }
            close("spegni la vettura");
            MAIN.postDelayed(() -> PowerOffWindow.show(svc, t, com.mg4.launcher.svc.SelfCheck.vehicle()), ANIM_MS + 50);
            return;
        }
        if (Prefs.TP_NIGHT.equals(tile.id)) {
            // Automatico → Notte → Giorno → Automatico (la scelta resta anche nelle impostazioni, Aspetto)
            Prefs p = new Prefs(c);
            String m = p.themeMode();
            String next = Prefs.THEME_AUTO.equals(m) ? Prefs.THEME_NIGHT : Prefs.THEME_NIGHT.equals(m) ? Prefs.THEME_DAY : Prefs.THEME_AUTO;
            p.setThemeMode(next);
            com.mg4.launcher.svc.DayNight.get(c).syncSystem("tendina " + next);
            com.mg4.launcher.MainActivity.rebuildIfFront("tema dalla tendina");
            Diag.put("tendina.riquadro", "tema notte: " + m + " → " + next);
            close("tema cambiato");
            return;
        }
        if (Prefs.TP_GESTURE.equals(tile.id)) {
            Prefs p = new Prefs(c);
            boolean on = !p.swipeBack();
            p.setSwipeBack(on);
            com.mg4.launcher.svc.EdgeGestures.refresh(c);
            Diag.put("tendina.riquadro", "gesto dal bordo → " + (on ? "acceso" : "spento") + " · riletto " + (p.swipeBack() ? "acceso" : "spento"));
            Diag.put("home.gesto", "opzione bordo basso " + (on ? "accesa" : "spenta") + " (dalla tendina)");
            reread(c, tile);
            return;
        }
        tile.busy = true;
        style(tile);
        int before = tile.on;
        new Thread(() -> {
            String res;
            boolean dead = false;
            try {
                switch (tile.id) {
                    case Prefs.TP_WIFI: dead = !NetToggles.set(c, NetToggles.WIFI, before != 1); break;
                    case Prefs.TP_BT: dead = !NetToggles.set(c, NetToggles.BT, before != 1); break;
                    case Prefs.TP_DATA: dead = !NetToggles.set(c, NetToggles.DATA, before != 1); break;
                    case Prefs.TP_HOTSPOT: dead = !NetToggles.set(c, NetToggles.HOTSPOT, before != 1); break;
                    case Prefs.TP_NAVVOICE: {
                        android.content.SharedPreferences sp = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
                        int vol = SysSettings.navVolume(), max = SysSettings.navVolumeMax();
                        int want;
                        if (vol > 0) {
                            sp.edit().putInt("voceNavPrima", vol).apply();
                            want = 0;
                        } else {
                            want = Math.max(1, Math.min(max, sp.getInt("voceNavPrima", Math.max(1, max / 2))));
                        }
                        SysSettings.setNavVolume(want);
                        Thread.sleep(400);
                        int after = SysSettings.navVolume();
                        dead = after != want;
                        break;
                    }
                    default: {
                        SysSettings.setAutoBrightness(before != 1);
                        Thread.sleep(500);
                        dead = (SysSettings.autoBrightness() == 1) == (before == 1);
                        break;
                    }
                }
                res = dead ? "NON cambiato" : "ok";
            } catch (Exception e) {
                res = "errore " + e.getClass().getSimpleName();
                dead = true;
            }
            // 1.4.1 (punto 2, SWI68 #66): un errore non toglie mai un riquadro (prima finiva tra i «non disponibili» e la
            // tendina lo nascondeva fino al riavvio). Per Wi-Fi, Bluetooth, dati e hotspot si aprono le impostazioni di
            // sistema; il riquadro resta al suo posto con lo stato riletto
            Object[] after = read(c, tile.id);
            boolean net = Prefs.TP_WIFI.equals(tile.id) || Prefs.TP_BT.equals(tile.id) || Prefs.TP_DATA.equals(tile.id) || Prefs.TP_HOTSPOT.equals(tile.id);
            Diag.put("tendina.riquadro", tile.id + " · prima " + before + " → dopo " + after[0] + " · " + (dead ? res.replace("NON cambiato: riquadro nascosto", "NON cambiato")
                    + (net ? " · apro le impostazioni di sistema" : "") + " · il riquadro resta" : res));
            if (Prefs.TP_WIFI.equals(tile.id)) Diag.put("tendina.wifi", "tocco · prima " + (before == 1 ? "acceso" : "spento")
                    + " · " + (dead ? "WifiManager non ha cambiato (" + res + "): impostazioni Wi-Fi di sistema" : "WifiManager ok")
                    + " · dopo " + ((Integer) after[0] == 1 ? "acceso" : (Integer) after[0] == 0 ? "spento" : "non leggibile") + " · riquadro al suo posto");
            final boolean failed = dead;
            MAIN.post(() -> {
                tile.busy = false;
                int a = (Integer) after[0];
                tile.on = a >= 0 ? a : Math.max(0, before);   // non leggibile adesso: resta com'era
                tile.subText = a >= 0 ? (String) after[1] : tile.subText;
                style(tile);
                if (failed && net) openSettings(c, tile, "comando non riuscito");
            });
        }, "mg4-tendina-comando").start();
    }

    private static void reread(Context c, Tile tile) {
        new Thread(() -> {
            Object[] a = read(c, tile.id);
            MAIN.post(() -> {
                tile.on = (Integer) a[0];
                tile.subText = (String) a[1];
                style(tile);
            });
        }, "mg4-tendina").start();
    }

    /** Pressione lunga: impostazioni di quella funzione (del sistema o del launcher). */
    private static void longPress(Context c, Tile tile) {
        openSettings(c, tile, "pressione lunga");
    }

    private static void openSettings(Context c, Tile tile, String why) {
        String action;
        switch (tile.id) {
            case Prefs.TP_WIFI: action = android.provider.Settings.ACTION_WIFI_SETTINGS; break;
            case Prefs.TP_BT: action = android.provider.Settings.ACTION_BLUETOOTH_SETTINGS; break;
            case Prefs.TP_DATA:
            case Prefs.TP_HOTSPOT: action = android.provider.Settings.ACTION_WIRELESS_SETTINGS; break;
            case Prefs.TP_NAVVOICE: action = android.provider.Settings.ACTION_SOUND_SETTINGS; break;
            case Prefs.TP_AUTOBRIGHT: action = android.provider.Settings.ACTION_DISPLAY_SETTINGS; break;
            case Prefs.TP_NIGHT:
                Diag.put("tendina.riquadro", "pressione lunga tema → impostazioni Aspetto");
                openLauncherSettings(c, SettingsView.SEC_LOOK);
                return;
            case Prefs.TP_GESTURE:
                Diag.put("tendina.riquadro", "pressione lunga gesto → impostazioni Gesti");
                openLauncherSettings(c, SettingsView.SEC_GESTURES);
                return;
            default:
                return;
        }
        Intent i = new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        boolean ok = i.resolveActivity(c.getPackageManager()) != null;
        if (!ok) {
            // menu di Android non raggiungibile (alcuni firmware): impostazioni di sistema SAIC
            i = c.getPackageManager().getLaunchIntentForPackage("com.saicmotor.hmi.systemsettings");
            if (i != null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        Diag.put("tendina.riquadro", why + " " + tile.id + " → " + (ok ? action : i != null ? "impostazioni di sistema SAIC" : "nessuna schermata"));
        if (i == null) return;
        close(why);
        if (!com.mg4.launcher.svc.Front.canTakeFront(c, "tendina: " + tile.id, true)) return;   // 1.4.0
        try {
            c.startActivity(i);
        } catch (Exception e) {
            Diag.error("tendina.riquadro", "schermata non aperta: " + e.getClass().getSimpleName());
        }
    }

    /** Apre le impostazioni del launcher (section -1 = l'ultima vista). */
    private static void openLauncherSettings(Context c, int section) {
        close("impostazioni del launcher");
        if (!com.mg4.launcher.svc.Front.canTakeFront(c, "tendina: impostazioni del launcher", true)) return;   // 1.4.0
        Intent i = new Intent(c, com.mg4.launcher.MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(com.mg4.launcher.MainActivity.EXTRA_SETTINGS, section);
        try {
            c.startActivity(i);
        } catch (Exception e) {
            Diag.error("tendina.riquadro", "impostazioni non aperte: " + e.getClass().getSimpleName());
        }
    }

    // ---- nomi mostrati (mai nei log) ------------------------------------------------------------------------

    private static String ssid(Context c) {
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            android.net.wifi.WifiInfo wi = wm == null ? null : wm.getConnectionInfo();
            String s = wi == null ? null : wi.getSSID();
            if (s == null || s.contains("unknown ssid") || s.isEmpty()) return null;
            return s.replace("\"", "");
        } catch (Throwable e) {
            return null;
        }
    }

    private static String btDevice() {
        try {
            android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (a == null) return null;
            for (android.bluetooth.BluetoothDevice d : a.getBondedDevices()) {
                Object con = d.getClass().getMethod("isConnected").invoke(d);
                if (Boolean.TRUE.equals(con)) return d.getName();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String netType(Context c) {
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null) return null;
            switch (tm.getDataNetworkType()) {
                case android.telephony.TelephonyManager.NETWORK_TYPE_LTE: return "4G";
                case 20: return "5G";   // NETWORK_TYPE_NR (API 29)
                case android.telephony.TelephonyManager.NETWORK_TYPE_HSPAP:
                case android.telephony.TelephonyManager.NETWORK_TYPE_HSPA:
                case android.telephony.TelephonyManager.NETWORK_TYPE_HSDPA:
                case android.telephony.TelephonyManager.NETWORK_TYPE_HSUPA:
                case android.telephony.TelephonyManager.NETWORK_TYPE_UMTS: return "3G";
                case android.telephony.TelephonyManager.NETWORK_TYPE_EDGE:
                case android.telephony.TelephonyManager.NETWORK_TYPE_GPRS: return "2G";
                default: return null;
            }
        } catch (Throwable e) {
            return null;
        }
    }

    // ---- chiusura ------------------------------------------------------------------------------------------

    public static void close(String why) {
        FrameLayout r = root;
        AccessibilityService svc = owner;
        if (r == null) {
            cancelPrepared();
            return;
        }
        if (closing) return;
        closing = true;
        dragging = false;
        MAIN.removeCallbacks(tick);
        Diag.put("tendina.stato", "chiusa (" + why + ")");
        Runnable remove = () -> {
            if (svc != null) {
                try {
                    ((WindowManager) svc.getSystemService(Context.WINDOW_SERVICE)).removeView(r);
                } catch (Throwable ignored) {
                }
            }
            if (root == r) {
                LinearLayout pn = panel;
                root = null;
                owner = null;
                closing = false;
                // riusa lo stesso pannello per il prossimo gesto: niente viste da ricostruire dopo la chiusura
                if (svc != null && pn != null) {
                    pn.setTranslationY(-Math.max(1, pn.getHeight()));
                    r.getBackground().setAlpha(0);
                    preparedRoot = r;
                    preparedPanel = pn;
                    preparedOwner = svc;
                } else {
                    panel = null;
                }
            }
        };
        if (panel != null && panel.getHeight() > 0) animateTo(-panel.getHeight(), () -> {
            remove.run();
            SystemPanels.afterClose(svc);
        });
        else {
            remove.run();
            SystemPanels.afterClose(svc);
        }
    }

    // ---- Controllo funzioni --------------------------------------------------------------------------------

    /** Riquadri disponibili su questa auto (letti adesso, senza comandi). Chiamare da un thread di lavoro. */
    public static String checkText(Context c) {
        SysSettings.start(c);
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String id : Prefs.TP_ALL) {
            Object[] r = read(c, id);
            boolean ok = (Integer) r[0] >= 0;
            if (ok) n++;
            sb.append(sb.length() == 0 ? "" : " · ").append(id).append(ok ? " sì" : " no");
        }
        boolean on = new Prefs(c).topSwipe();
        return "riquadri disponibili " + n + " di " + Prefs.TP_ALL.length + " · " + sb + " · gesto dall'alto " + (on ? "acceso" : "spento (Impostazioni → Gesti)");
    }

    /** Riquadri che questa auto non permette (letti adesso). Da un thread di lavoro. */
    public static java.util.Set<String> unsupported(Context c) {
        SysSettings.start(c);
        java.util.Set<String> no = new java.util.HashSet<>();
        for (String id : Prefs.TP_ALL) if ((Integer) read(c, id)[0] < 0 && !Prefs.TP_GESTURE.equals(id)) no.add(id);
        return no;
    }

    public static boolean checkOk(Context c) {
        return new Prefs(c).topSwipe();
    }

    /** Solo per le prove (schermate): costruisce il pannello in una vista normale, con stati finti. */
    static View previewForTest(Context c, Theme t, Prefs p, Map<String, Object[]> states, int brightPct, float out) {
        theme = t;
        LinearLayout pn = Ui.column(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(t.panel);
        float rad = Ui.dp(c, 40);
        bg.setCornerRadii(new float[]{0, 0, 0, 0, rad, rad, rad, rad});
        pn.setBackground(bg);
        pn.setPadding(Ui.dp(c, 48), Ui.dp(c, 22), Ui.dp(c, 48), Ui.dp(c, 14));
        addHeader(c, pn, t);
        addBrightness(c, pn, t);
        addTiles(c, pn, t, p);
        addHandle(c, pn, t);
        panel = pn;
        root = new FrameLayout(c);
        tick.run();
        MAIN.removeCallbacks(tick);
        apply(c, Math.round(brightPct * 2.55f), states, out);
        root = null;
        panel = null;
        return pn;
    }
}
