// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.CarFeatures;
import com.mg4.launcher.svc.MediaClient;
import com.mg4.launcher.svc.NavClient;
import com.mg4.launcher.svc.VehicleClient;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Home in stile Tesla (MG4, SWI68): auto + energia a sinistra, pannello Mappa/Media/CarPlay a destra, barra in basso. */
public final class HomeView extends LinearLayout {

    /** Azioni che la home chiede all'activity. */
    public interface Host {
        void openApps();

        void openSettings();

        void launch(String pkg, String cls);

        /** Gestione energia dell'auto su una scheda: "ChargeManagementFragment" o "DischargeManagementFragment" (V2L). */
        void openEnergy(String module);

        void launchNavigator();

        void launchNavigator(String which);

        java.util.List<com.mg4.launcher.apps.AppCatalog.App> otherNavApps();

        /** False se l'app originale non esiste su questo firmware (il pulsante si disattiva). */
        boolean canLaunch(String pkg, String cls);

        /** Contenitore a tutto schermo per le conferme. */
        FrameLayout overlay();
    }

    private static final int TAB_MAP = 0, TAB_MEDIA = 1, TAB_PHONE = 2, TAB_CHART = 3;   // 2.0.3: scheda «Consumi»

    private final Theme t;
    private final Prefs prefs;
    private final Host host;
    private final VehicleClient vehicle;
    private final MediaClient media;
    private final NavClient nav;

    // pannello auto
    private TextView clockTv, dateTv;
    private FrameLayout acBtn, autoBtn;
    private FrameLayout frontFogBtn, rearFogBtn, recircBtn;
    private TextView rangeTv, rangeUnitTv, socTv, statusTv;
    private ImageView statusIcon;
    // pulsanti di ricarica (opzione)
    private LinearLayout chargeRow;
    private View limitBtn, currentBtn, startBtn, unlockBtn, reserveBtn, heatBtn;
    private TextView heatVal;
    /** 1.0.6 (issue #37): pulsanti scelti per la barra di ricarica, nell'ordine scelto. */
    private java.util.List<String> chargeChosen = new java.util.ArrayList<>();
    private TextView limitVal, currentVal, startLabel, startVal, unlockVal, reserveVal;
    private VehicleClient.State lastVehicle = new VehicleClient.State();
    private Bars.Progress battery;
    /** 1.0.7: consumo istantaneo accanto alla batteria. */
    private LinearLayout batRowView, powerRow;
    private Bars.Power powerBar;
    private TextView powerTv;
    private String besideMode = Prefs.BESIDE_BATTERY;
    private final VehicleClient.PowerListener powerListener = this::onPower;
    private CarView car;
    private ChargeAnimView chargeAnim;

    // pannello destro
    private FrameLayout right;
    private View mapPanel, mediaPanel, phonePanel;
    private TextView tabMap, tabMedia, tabPhone, tabChart;
    private View chartPanel;
    /** 2.0.3: scheda «Consumi» scelta a mano: si ritrova dopo una home ricostruita (stesso avvio del launcher). */
    private static boolean chartTabPicked;
    /**
     * 1.0.4 (nuova grafica): misure base (dp, crescono con "Dimensione comandi").
     * SRC_H pulsanti delle sorgenti (+15% rispetto ai 48 di prima), TABS_H riga Mappa/Media (6 + 48 + 6),
     * FAV_H riga dei preferiti, BAND_H riquadro FM/DAB (6 + 60 + 6).
     */
    private static final int SRC_H = 55, TABS_H = 60, FAV_H = 108, BAND_H = 72;
    /** 1.0.4: elenco stazioni a destra, larghezza (× dimensione comandi) e altezza riga (tp, + 2 dp di spazio). */
    private static final int STATION_W = 320, STATION_ROW = 62;
    private View tabsBox, favBottom;
    /** 1.3.4: linguetta della fila Mappa/Media nascosta (riquadro mappe con un'app dentro). */
    private View tabsHandle;
    private boolean tabsHidden;
    private static final long TABS_HIDE_MS = 3000;
    private final Runnable hideTabs = this::hideTabsNow;

    /** 1.3.4: c'è un'app (o Android Auto / CarPlay) nel riquadro mappe visibile? */
    private boolean stripHidTabs;

    /** 1.4.1: la striscia della musica del riquadro B è sullo schermo (CarPlay/AA nel riquadro o MG4Link). */
    private boolean stripShown() {
        return mapShown() && tab == TAB_MAP && (aaWin != null && aaStrip != null && aaStrip.getVisibility() == VISIBLE
                || aaTile != null && aaTile.getVisibility() == VISIBLE && tileStrip != null && tileStrip.getVisibility() == VISIBLE);
    }

    private boolean appInMap() {
        return mapShown() && tab == TAB_MAP && (aaWin != null || mapWin != null && mapWin.getParent() != null
                || aaTile != null && aaTile.getVisibility() == VISIBLE);
    }

    /** 1.3.4: decide se la fila Mappa/Media deve nascondersi (dopo 3 s) o restare com'era. */
    private void updateTabsAutoHide() {
        if (tabsBox == null || tabsHandle == null) return;
        removeCallbacks(hideTabs);
        // 1.4.1 (punto 1, riquadro B): con la striscia della musica sotto la mappa l'interruttore Mappa/Media sta nella
        // striscia; la fila della home, la linguetta e gli indicatori in alto a destra (sopra la mappa) si tolgono
        boolean b = stripShown();
        if (topRightBox != null) topRightBox.setVisibility(b ? INVISIBLE : VISIBLE);
        if (b) {
            stripHidTabs = true;
            tabsBox.animate().cancel();
            tabsBox.setVisibility(INVISIBLE);
            tabsHandle.setVisibility(GONE);
            return;
        }
        if (stripHidTabs) {
            stripHidTabs = false;
            showTabsNow();
        }
        if (appInMap()) {
            if (!tabsHidden) postDelayed(hideTabs, TABS_HIDE_MS);
        } else if (tabsHidden) {
            showTabsNow();
        }
    }

    private void hideTabsNow() {
        if (!appInMap() || tabsBox == null) return;
        tabsHidden = true;
        tabsBox.animate().cancel();
        tabsBox.animate().alpha(0f).setDuration(200).withEndAction(() -> {
            if (tabsHidden) tabsBox.setVisibility(INVISIBLE);
        }).start();
        tabsHandle.setVisibility(VISIBLE);
    }

    private void showTabsNow() {
        tabsHidden = false;
        tabsBox.animate().cancel();
        tabsBox.setVisibility(VISIBLE);
        tabsBox.setAlpha(1f);
        tabsHandle.setVisibility(GONE);
    }

    private void showTabsFor3s() {
        showTabsNow();
        updateTabsAutoHide();
    }

    /** Distanza di Mappa/Media dal fondo del riquadro: centrata sulla riga dei preferiti (che sta a 20 dal fondo). */
    private int tabsBottom() {
        return dp(20) + Math.max(0, (tp(FAV_H) - tp(TABS_H)) / 2);
    }
    private LinearLayout connRow;
    private ImageView connBt, connWifi, connPhone;
    private com.mg4.launcher.svc.ConnClient.State lastConn;
    private int phoneState = com.mg4.launcher.svc.WirelessCharge.HIDDEN, phoneValue = Integer.MIN_VALUE;
    private TextView connNet;
    private Bars.Signal connBars;
    private int tab = TAB_MEDIA;
    private boolean userPickedTab;
    private boolean wasNavigating;

    // mappa
    private LinearLayout navIdle, navCard, navEta;
    private TextView navCardTitle, navCardSub, navEtaArrive, navEtaMin, navEtaKm;
    // 1.0.5 (PR #31 di sommistica): icona della manovra, via, segnalazione di un'icona mancante
    private ImageView navManeuverIcon;
    private TextView navRoad, missingIconButton, missingIconStatus;
    private boolean missingIconSending;
    private View navHomeBtn, navOfficeBtn;
    private LinearLayout navWith, navWithBox, navPlaces;
    private TextView navDefaultTv;
    private boolean navWithPhone;

    // media
    private LinearLayout srcRow, stationPanel, stationList, stationEmpty, stationHead;
    private android.widget.ScrollView stationScroll;
    private TextView stationTitle, stationCount;
    private String stationSignature = "";
    private int stationBand = -1;
    private String srcSignature = "";
    private int pendingSource, pendingBand;
    private long pendingSourceUntil, pendingBandUntil;
    private TextView mTitle, mSub, mMeta, mPos, mDur, artFreq, artUnit, artBand;
    private ImageView artIcon, artLogo;
    private LinearLayout artRadio, progressRow, bandRow, favRow;
    private View favScroll;
    private String favSignature = "";
    private Bars.Progress mProgress;
    private ImageView playIcon, miniPlayIcon;
    private TextView[] bandChips;
    // 1.0.2 (issue #25): banda FM/DAB come sotto-opzione della Radio, subito sotto la riga delle sorgenti
    private LinearLayout bandBox, mediaCol;
    private LinearLayout mediaBody;
    private ImageView artCover;
    /** Sorgenti senza scritta (solo icona) quando non c'è spazio accanto ai pulsanti in alto a destra. */
    private boolean srcCompact;
    /** 1.0.4: 0 spazi normali, 1 stretti, 2 strettissimi, 3 solo icone (ultima risorsa, mai vista finora). */
    private int srcFit;
    private View topRightBox;
    /** 1.0.2 (issue #23): pulsante in alto a destra: 0 CarPlay/Android Auto, 2 nessuno (1.2.0: le app rapide sono a parte). */
    private int topMode;
    /** 1.2.0: ultima riga home.appRapide scritta (la home si ricostruisce spesso: si scrive solo quando cambia). */
    private static String lastQuickLog;

    // telefono
    private TextView phoneTitle, phoneSub, phoneNavDist, phoneNavRoad;
    /** 1.4.3 (punto 5): telefono collegato all'ultimo stato (per passare alla scheda Media al collegamento). */
    private boolean lastPhone;
    private LinearLayout phoneNav;

    // barra
    private TextView tempTv, miniTitle, miniSub;
    private ImageView miniArt;

    private int acTemp = -1;
    private int fanLevel = -1, fanMin = 1, fanMax = 11;
    private long localTempUntil, localFanUntil;
    private TextView fanTv, outTv, inTv;
    /** 1.3.0 (punto 4): parola del meteo accanto alla temperatura ("poco nuvoloso", "rischio ghiaccio"…). */
    private TextView wxTv;
    private int wxShown = Integer.MIN_VALUE;
    private float lastOutside = Float.NaN;
    private VehicleClient.State lastInsideState;
    private LinearLayout tpmsRow, tpmsFront, tpmsRear;
    /** 1.3.5: «Luci e gomme sulla figura dell'auto». */
    private boolean figure;
    private FrameLayout seatLeftBtn, seatRightBtn, wheelBtn;
    // 0.8.2: gruppi Clima / Comfort, LKA e OPD
    private boolean grouped;
    private FrameLayout tempDownBtn, tempUpBtn;   // 2.0.2: per verifica.frecce
    private FrameLayout climaGroup, comfortGroup;
    private LinearLayout climaDots, comfortDots;
    /** Gruppo Guida (0.9.5): LKA, One Pedal, assistente ACC/TJA e pedale del freno in un solo pulsante. */
    private FrameLayout guidaGroup, projBtn;
    private LinearLayout guidaDots;
    private int recircIcon;
    private View barView;
    private GroupPopup popup;
    private ImageView outIcon;

    /** Spazio lasciato libero in alto a sinistra quando la barra di sistema disegna la spia luci. */
    private static final int SYSTEM_LIGHT_INSET = 64;
    /** Home specchiata (guida a destra) e spia luci di sistema presente. */
    private final boolean rhd, sysIndicator;
    /** Barra in basso grande (opzione): misure fisse in px, indipendenti da "Dimensione comandi". */
    private final boolean big;
    /** 1.0.5: riquadro auto mostrato (altrimenti widget a scelta nel pannello sinistro). */
    private final boolean carShown;

    // ---- 1.4.1 (punto 8): tema delle feste ------------------------------------------------------------------------------
    private final boolean festive;
    /** 1.4.2 (punto 4): tema delle feste di questa home (FestiveCalendar.*, NONE = nessuno). */
    private final int festTheme;
    private View carPanelView, bottomBarView, carContentView;
    private Festive.Snow snow;
    private Festive.Bats bats;
    private Festive.Fireworks fireworks;
    private java.util.List<float[]> freeSpots = new java.util.ArrayList<>();
    private int spotsCheck;
    private boolean lastCamL, lastAppMap;
    private android.graphics.Bitmap lightsL, lightsR;
    private final android.graphics.Rect fr = new android.graphics.Rect(), fr2 = new android.graphics.Rect();
    private int snowCheck;
    private boolean snowOk, snowRunning;
    private static volatile int festiveShown;
    private static volatile boolean homeBuilt;

    /** Per verifica.temaFeste: tema delle feste della home costruita per ultima (NONE = nessuno). */
    static int festiveShown() {
        return festiveShown;
    }

    static boolean homeBuilt() {
        return homeBuilt;
    }

    /** La neve può scendere: home sullo schermo, niente chiamata né retromarcia, ferma o sotto i 5 km/h. */
    private boolean snowAllowed() {
        if (!prefs.holidaySnow() || !isShown() || getWindowVisibility() != VISIBLE) return false;
        VehicleClient.State v = lastVehicle;
        if (v != null && (v.gearRaw == 2 || !Float.isNaN(v.speedKmh) && v.speedKmh > Festive.STOP_KMH)) return false;
        return !inCall();
    }

    /** Rettangolo di una vista discendente nelle coordinate della home. */
    private boolean rectOf(View v, android.graphics.Rect out) {
        if (v == null || v.getVisibility() != VISIBLE || v.getWidth() == 0) return false;
        out.set(0, 0, v.getWidth(), v.getHeight());
        try {
            offsetDescendantRectToMyCoords(v, out);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private android.graphics.Bitmap lightsBitmap(android.graphics.Bitmap old, int w) {
        int h = dp(44);
        if (old != null && old.getWidth() == w) return old;
        if (old != null) old.recycle();
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(Math.max(1, w), h, android.graphics.Bitmap.Config.ARGB_8888);
        Festive.drawFestoon(new android.graphics.Canvas(b), new android.graphics.Rect(0, 0, w, h), getResources().getDisplayMetrics().density, t.day, festTheme);
        return b;
    }

    /**
     * Decorazioni sopra la home già disegnata: lucine sul bordo alto dei pannelli (quella del pannello di destra no con
     * un'app o CarPlay/AA nel riquadro mappe), due fiocchi sulla barra in basso, neve che scende.
     */
    @Override
    protected void dispatchDraw(android.graphics.Canvas cv) {
        super.dispatchDraw(cv);
        if (!festive || festiveBroken) return;
        // 2.0.3 (correzione, crash dei pipistrelli): una decorazione non deve mai chiudere il launcher. Al primo errore
        // le feste si spengono fino al prossimo avvio; la home resta disegnata come senza feste.
        int save = cv.save();
        try {
            drawFestive(cv);
        } catch (Throwable e) {
            festiveBroken = true;
            festiveErrors++;
            String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
            if (!day.equals(festiveErrorDay)) {   // una riga al giorno
                festiveErrorDay = day;
                com.mg4.launcher.svc.Diag.put("tema.errore", "decorazioni delle feste spente fino al prossimo avvio: "
                        + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")")
                        + " · tema " + festTheme + (Festive.previewing() ? " · prova in corso" : ""));
            }
        } finally {
            cv.restoreToCount(save);
        }
        festDiag();
    }

    /** 2.0.3: errori del disegno delle feste (fino al prossimo avvio del launcher). */
    private static boolean festiveBroken;
    private static int festiveErrors;
    private static String festiveErrorDay = "", lastFestDiag = "";

    private void festDiag() {
        String line = (festiveBroken ? "✗ spente dopo un errore" : "✓ attive") + " · tema " + festTheme
                + " · prova " + (Festive.previewing() ? "sì" : "no") + " · giri saltati per misure non valide " + Festive.skipped
                + (Festive.skipped > 0 ? " (ultimo: " + Festive.lastSkip + ")" : "") + " · errori " + festiveErrors;
        if (!line.equals(lastFestDiag)) {
            lastFestDiag = line;
            com.mg4.launcher.svc.Diag.putQuiet("verifica.temaFeste", line);
        }
    }

    private void drawFestive(android.graphics.Canvas cv) {
        float d = getResources().getDisplayMetrics().density;
        // mai sopra una telecamera: con la telecamera degli indicatori nel riquadro auto, niente lucine e niente neve lì
        boolean camL = carContentView != null && carContentView.getAlpha() < 0.99f;
        android.graphics.Rect camRect = null;
        if (rectOf(carPanelView, fr)) {
            if (camL) camRect = new android.graphics.Rect(fr);
            else {
                lightsL = lightsBitmap(lightsL, fr.width());
                cv.drawBitmap(lightsL, fr.left, fr.top, null);
            }
        }
        boolean appMap = appInMap();
        if (!appMap && rectOf(right, fr)) {
            lightsR = lightsBitmap(lightsR, fr.width());
            cv.drawBitmap(lightsR, fr.left, fr.top, null);
        }
        if (festTheme == FestiveCalendar.CHRISTMAS && rectOf(bottomBarView, fr2)) {
            int col = t.day ? 0xFF8FA3B8 : 0xFFE8EEF5;
            Festive.drawFlake(cv, getWidth() * 0.29f, fr2.top + dp(2), dp(9), col);
            Festive.drawFlake(cv, getWidth() * 0.885f, fr2.top + dp(2), dp(9), col);
        }
        // 1.4.2 (punto 4): ragnatela di Halloween in basso a sinistra del pannello di destra (non sopra un'app nel riquadro)
        if (festTheme == FestiveCalendar.HALLOWEEN && !appMap && rectOf(right, fr)) Festive.drawWeb(cv, fr, d, t.day);
        if (!prefs.holidaySnow()) return;
        if (snowCheck-- <= 0) {
            snowCheck = 15;   // le condizioni si rileggono due volte al secondo
            snowOk = snowAllowed();
        }
        if (snow == null) snow = new Festive.Snow(Festive.MAX_FLAKES, t.day, festTheme);
        snow.size(getWidth(), getHeight(), d);
        long now = SystemClock.uptimeMillis();
        if (!snowOk) {
            snow.pause();
            if (bats != null) bats.pause();
            snowRunning = false;
            return;
        }
        snow.step(now);
        android.graphics.Rect mapRect = appMap && rectOf(right, fr) ? new android.graphics.Rect(fr) : null;
        snow.draw(cv, new android.graphics.Rect[]{mapRect, camRect});
        // pipistrelli (Halloween) e fuochi (Capodanno) solo nelle zone vuote, ricalcolate una volta al secondo
        if (festTheme == FestiveCalendar.HALLOWEEN || festTheme == FestiveCalendar.NEW_YEAR) {
            float rad = festTheme == FestiveCalendar.NEW_YEAR ? dp(34) : dp(26);
            boolean changed = camL != lastCamL || (mapRect != null) != lastAppMap;
            lastCamL = camL;
            lastAppMap = mapRect != null;
            if (changed || spotsCheck-- <= 0) {   // telecamera o app nel riquadro: zone vuote ricalcolate subito
                spotsCheck = 30;
                freeSpots = computeFreeSpots(rad, camL, mapRect != null);
                com.mg4.launcher.svc.Diag.putQuiet("tema.zoneVuote", freeSpots.size() + " punti liberi");
                if (festTheme == FestiveCalendar.HALLOWEEN) {
                    if (bats == null) bats = new Festive.Bats(Festive.MAX_BATS);
                    bats.place(freeSpots, now, dp(90));
                }
            }
            // 2.0.3: vista a misura zero, densità o raggio non validi, nessuna zona libera: questo giro niente
            String why = com.mg4.launcher.svc.DrawGuard.frame(getWidth(), getHeight(), d, rad, freeSpots == null ? 0 : freeSpots.size());
            if (why != null) {
                if (!why.startsWith("nessuna")) Festive.skip(why, d, rad);
            } else if (festTheme == FestiveCalendar.HALLOWEEN && bats != null) {
                bats.step(now);
                bats.draw(cv, d, rad, t.day, new android.graphics.Rect[]{mapRect, camRect});
            } else if (festTheme == FestiveCalendar.NEW_YEAR) {
                if (fireworks == null) fireworks = new Festive.Fireworks(5);
                fireworks.place(freeSpots, now, dp(100));
                fireworks.draw(cv, d, rad, now, new android.graphics.Rect[]{mapRect, camRect});
            }
        }
        snowRunning = true;
        postInvalidateDelayed(Festive.FRAME_MS);
    }

    /**
     * 1.4.2 (punto 4): zone vuote dei due pannelli: fuori da testi, numeri, icone, pulsanti, barre, stazioni e dall'auto
     * (il cielo sopra il tetto resta libero). Mai nel pannello con la telecamera o con un'app nel riquadro mappe.
     */
    private java.util.List<float[]> computeFreeSpots(float rad, boolean camL, boolean appMap) {
        java.util.List<android.graphics.Rect> busy = new java.util.ArrayList<>();
        android.graphics.Rect l = new android.graphics.Rect(), r = new android.graphics.Rect();
        boolean hasL = !camL && rectOf(carPanelView, l), hasR = !appMap && rectOf(right, r);
        if (hasL) collectBusy(carPanelView, busy, l.width() * l.height() / 4);
        if (hasR) collectBusy(right, busy, r.width() * r.height() / 4);
        return Festive.freeSpots(new android.graphics.Rect[]{hasL ? l : null, hasR ? r : null}, busy, rad, dp(24), dp(44));
    }

    /**
     * Rettangoli occupati: le viste con un contenuto (testo, icona, auto, barre, pulsanti). Un gruppo toccabile grande
     * (più di un quarto del pannello, es. il pannello intero che si tiene premuto) non conta da solo: si guarda dentro.
     */
    private void collectBusy(View v, java.util.List<android.graphics.Rect> out, int bigArea) {
        if (v.getVisibility() != VISIBLE || v.getWidth() == 0 || v.getAlpha() < 0.05f) return;
        boolean group = v instanceof android.view.ViewGroup;
        boolean big = (long) v.getWidth() * v.getHeight() > bigArea;
        boolean content = v instanceof TextView && ((TextView) v).length() > 0 || v instanceof ImageView || v instanceof CarView
                || v instanceof Bars.Progress || v instanceof Bars.Power || v instanceof Bars.Signal || (v.isClickable() && !(group && big))
                || (!group && v.getBackground() != null && !big);
        if (content) {
            android.graphics.Rect rr = new android.graphics.Rect();
            if (rectOf(v, rr)) {
                if (v instanceof CarView) rr.top += rr.height() / 12;   // poco cielo sopra il tetto
                int m = dp(6);
                rr.inset(-m, -m);
                out.add(rr);
            }
            return;
        }
        if (group) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectBusy(g.getChildAt(i), out, bigArea);
        }
    }

    /** La neve ferma riparte (fine della chiamata, auto ferma, ritorno alla home). */
    private void wakeSnow() {
        if (!festive || snowRunning || !prefs.holidaySnow()) return;
        snowCheck = 0;
        if (snowAllowed()) invalidate();
    }

    /** Per la misura del consumo nel simulatore: {fotogrammi, ns}. */
    long[] snowStats() {
        return snow == null ? new long[]{0, 0} : new long[]{snow.frames, snow.nanos};
    }

    public HomeView(Context c, Theme t, Prefs prefs, Host host, VehicleClient vehicle, MediaClient media, NavClient nav) {
        super(c);
        this.t = t;
        this.prefs = prefs;
        this.host = host;
        this.vehicle = vehicle;
        this.media = media;
        this.nav = nav;
        setOrientation(VERTICAL);
        setBackgroundColor(t.bg);
        // 2.0.1 (punto 1d): margini normali 20/16/14 o ridotti 8/10/8 (MarginRule)
        int[] mg = MarginRule.values(prefs.reducedMargins());
        int pad = dp(mg[0]), gap = dp(mg[1]), barGap = dp(mg[2]);
        setPadding(pad, pad, pad, pad);

        // guida a destra: dall'impostazione, oppure come l'auto
        boolean carRhd = CarFeatures.isRightHandDrive(c);
        String side = prefs.driveSide();
        rhd = Prefs.DRIVE_RIGHT.equals(side) || (Prefs.DRIVE_AUTO.equals(side) && carRhd);
        sysIndicator = CarFeatures.hasSystemLightIndicator(c) || carRhd;
        big = prefs.bigBar();
        carShown = prefs.carPanel();
        festTheme = Festive.current(c, prefs);   // 1.4.1 (punto 8), 1.4.2 (punto 4): tema del giorno
        festive = festTheme != FestiveCalendar.NONE;
        festiveShown = festTheme;
        homeBuilt = true;

        LinearLayout top = Ui.row(c);
        top.setGravity(Gravity.FILL_VERTICAL);
        addView(top, Ui.lpWeight(LayoutParams.MATCH_PARENT, 0, 1f));
        View carPanel = buildCarPanel(c);
        carPanelView = carPanel;
        right = buildRightPanel(c);
        if (!rhd) {
            top.addView(carPanel, new LayoutParams(dp(720), LayoutParams.MATCH_PARENT));
            top.addView(right, Ui.margins(Ui.lpWeight(0, LayoutParams.MATCH_PARENT, 1f), gap, 0, 0, 0));
        } else {
            // auto e clima dal lato del guidatore
            top.addView(right, Ui.lpWeight(0, LayoutParams.MATCH_PARENT, 1f));
            top.addView(carPanel, Ui.margins(new LayoutParams(dp(720), LayoutParams.MATCH_PARENT), gap, 0, 0, 0));
        }
        bottomBarView = buildBottomBar(c);
        addView(bottomBarView, Ui.margins(new LayoutParams(LayoutParams.MATCH_PARENT, big ? dp(BIG_BAR) : tp(100)), 0, barGap, 0, 0));
        if (festive) setWillNotDraw(false);

        // 2.0.3 (punto 5B): la lettura continua per il grafico parte solo con il grafico acceso
        int chart = prefs.consumptionChart();
        if (chart == Prefs.CHART_OFF) com.mg4.launcher.svc.ConsumptionLog.stop();
        else com.mg4.launcher.svc.ConsumptionLog.start(chart == Prefs.CHART_CAR ? "riquadro dell'auto" : chart == Prefs.CHART_TAB ? "scheda Consumi" : "pannello media");
        applyCarLook();
        selectTab(chartPanel != null && chartTabPicked ? TAB_CHART : TAB_MEDIA, false);
        postDelayed(this::writeChecks, 2500);   // 2.0.1: verifica.margini e verifica.icone, a home impaginata
    }

    /** 2.0.1: righe verifica.margini (misure vere dei riquadri) e verifica.icone (varianti e misure nella barra). */
    private void writeChecks() {
        if (getWidth() <= 0 || carPanelView == null || right == null || bottomBarView == null) return;
        boolean reduced = prefs.reducedMargins();
        int[] mg = MarginRule.values(reduced);
        String rule = MarginRule.describe(getWidth(), getHeight(), carPanelView.getWidth(), bottomBarView.getHeight(), reduced, rhd);
        // misure vere: nessun riquadro fuori dallo schermo o sovrapposto, margini come la regola
        android.graphics.Rect a = rect(carPanelView), b = rect(right), bar = rect(bottomBarView);
        String bad = null;
        if (android.graphics.Rect.intersects(a, b) || android.graphics.Rect.intersects(a, bar) || android.graphics.Rect.intersects(b, bar)) bad = "riquadri sovrapposti";
        else if (Math.min(a.left, b.left) != dp(mg[0]) || bar.top - Math.max(a.bottom, b.bottom) != dp(mg[2])) bad = "margini diversi dalla regola";
        com.mg4.launcher.svc.Diag.put("verifica.margini", (bad == null && rule.startsWith("✓") ? "" : "✗ " + (bad == null ? "" : bad + " · "))
                + rule + " · barra " + (big ? "grande" : "normale"));
        // icone nella barra: riquadro delle scorciatoie app = riquadro dei tasti del clima (76, grande 112)
        int key = bs(76, BIG_BTN);
        int app = -1;
        boolean same = true;
        if (tileBox != null) for (int i = 0; i < tileBox.getChildCount(); i++) {
            View v = tileBox.getChildAt(i);
            if (!(v instanceof FrameLayout) || v.getLayoutParams() == null) continue;
            int w = v.getLayoutParams().height;
            if (app < 0) app = w;
            if (w != key) same = false;
        }
        // 2.0.2 (punto 7): verifica.frecce
        int cu = arrowColor(tempUpBtn), cd = arrowColor(tempDownBtn);
        boolean fr = cu == t.warm && cd == t.cold;
        com.mg4.launcher.svc.Diag.put("verifica.frecce", (fr ? "✓ " : "✗ ") + "frecce della temperatura: "
                + (tempUpBtn == null ? "alzare non trovata" : "alzare #" + Integer.toHexString(cu).toUpperCase() + (cu == t.warm ? " (warm)" : " (attesa warm)"))
                + " · " + (tempDownBtn == null ? "abbassare non trovata" : "abbassare #" + Integer.toHexString(cd).toUpperCase() + (cd == t.cold ? " (cold)" : " (attesa cold)"))
                + " · tema " + (t.day ? "giorno" : "notte"));
        String icons = com.mg4.launcher.apps.ThemedIcon.summary();
        boolean ok = same && !com.mg4.launcher.apps.ThemedIcon.anyWrong();
        com.mg4.launcher.svc.Diag.put("verifica.icone", (ok ? "✓ " : "✗ ") + icons + " · barra " + (big ? "grande" : "normale")
                + ": tasti " + key + " px · scorciatoie app " + (app < 0 ? "nessuna" : app + " px") + (same ? "" : " (misure diverse)"));
    }

    /**
     * 2.0.2 (punto 4, issue SWI69 #16): con la radio FM, tenere premuto ‹/› per mezzo secondo fa la ricerca come la radio
     * di serie (la frequenza scorre finché si tiene premuto, al rilascio si ferma sulla stazione valida); il tocco breve
     * resta il salto di prima. Il DAB e le altre sorgenti non cambiano.
     */
    static final long SEEK_MAX_MS = 30_000;

    private View holdSeek(View b, boolean forward) {
        final boolean[] seeking = {false};
        // protezione: la ricerca non resta mai accesa da sola (tasto tolto dallo schermo o rilascio perso)
        final Runnable stop = () -> {
            if (!seeking[0]) return;
            seeking[0] = false;
            b.setPressed(false);
            media.seekFm(forward, false, "fermata dal launcher (30 s o tasto non più a schermo)");
        };
        final Runnable start = () -> {
            MediaClient.State m = media.last();
            if (m == null || m.source != MediaClient.SRC_RADIO || m.radioBand != MediaClient.BAND_FM) return;
            seeking[0] = true;
            b.setPressed(true);
            media.seekFm(forward, true, "tenuto premuto");
            b.postDelayed(stop, SEEK_MAX_MS);
        };
        b.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {}

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.removeCallbacks(start);
                v.removeCallbacks(stop);
                stop.run();
            }
        });
        b.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    seeking[0] = false;
                    v.postDelayed(start, 500);
                    return false;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.removeCallbacks(start);
                    v.removeCallbacks(stop);
                    if (seeking[0]) {
                        seeking[0] = false;
                        v.setPressed(false);
                        media.seekFm(forward, false, "lasciato");
                        return true;   // niente salto: era una ricerca
                    }
                    return false;
                default:
                    return false;
            }
        });
        return b;
    }

    private String lastPlayerUnico = "", lastRadioNome = "";

    /** 2.0.2 (aggiunta): la barra in basso mostra davvero il player (non preferiti/app, non nascosto dai comandi grandi). */
    private boolean miniInBar;
    /** 2.0.3 (punto 8): tocchi vicini su volante e sedili (barra e menu Clima). Statico: vale anche dopo una home ricostruita. */
    private static final com.mg4.launcher.svc.HeatTouchGuard HEAT_GUARD = new com.mg4.launcher.svc.HeatTouchGuard();
    private static int heatIgnored;

    private void heatTap(String key, Runnable cmd) {
        String prev = HEAT_GUARD.last();
        if (HEAT_GUARD.accept(key, SystemClock.uptimeMillis())) {
            cmd.run();
            return;
        }
        heatIgnored++;
        com.mg4.launcher.svc.Diag.put("clima.toccoIgnorato", "tocco su " + key + " ignorato: arrivato entro "
                + com.mg4.launcher.svc.HeatTouchGuard.WINDOW_MS + " ms da un tocco su " + prev + " · ignorati da questo avvio " + heatIgnored);
    }
    private View miniView, miniDivider;
    private final java.util.List<View> barSpread = new java.util.ArrayList<>();
    private String lastBarMusic = "";

    /**
     * 2.0.3 (punto 7, issue SWI69 #25): con «Solo se non è già nella home», quando il pannello Media della home mostra
     * già la musica la barra non la ripete; lo spazio resta ai comandi del clima già previsti (nessun comando nuovo).
     */
    private void updateBarMusic() {
        if (miniView == null) return;
        boolean hide = !prefs.barMusicAlways() && tab == TAB_MEDIA && mediaPanel != null && mediaPanel.getVisibility() == VISIBLE;
        if ((miniView.getVisibility() == GONE) != hide) {
            miniView.setVisibility(hide ? GONE : VISIBLE);
            if (miniDivider != null) miniDivider.setVisibility(hide ? GONE : VISIBLE);
        }
        for (View g : barSpread) {
            View next = (View) g.getTag();
            boolean open = hide && (next == miniDivider || next == miniView || next.getVisibility() == VISIBLE);
            if ((g.getVisibility() == VISIBLE) != open) g.setVisibility(open ? VISIBLE : GONE);
        }
        String line = "scelta " + (prefs.barMusicAlways() ? "sempre" : "solo se non è già nella home") + " · musica nella barra "
                + (hide ? "nascosta (già nel pannello Media), tasti del clima distribuiti su tutta la larghezza (" + barSpread.size() + " spazi)" : "visibile");
        if (!line.equals(lastBarMusic)) {
            lastBarMusic = line;
            com.mg4.launcher.svc.Diag.put("barra.musica", line);
            // 2.0.3 (aggiunta finale, punto 3): riga di verifica uguale nelle 4 varianti
            boolean ok = prefs.barMusicAlways() ? miniView.getVisibility() == VISIBLE : hide == (miniView.getVisibility() == GONE);
            com.mg4.launcher.svc.Diag.put("verifica.barraMusica", (ok ? "✓ " : "✗ ") + line);
        }
    }

    /**
     * 2.0.2 (aggiunta, SWI69 #21): l'opzione toglie la striscia solo se la musica resta nella barra in basso; senza player in
     * basso la striscia sotto la mappa è l'unico player e resta (l'informazione non è doppia).
     */
    private boolean onePlayerActive() {
        return prefs.onePlayer() && miniInBar;
    }

    /**
     * 2.0.2 (aggiunta, SWI69 #21): verifica.playerUnico, solo quando cambia: stato dell'opzione e cosa si vede quando il
     * pannello grande mostra una mappa.
     */
    private void notePlayerUnico(String where) {
        boolean opt = prefs.onePlayer(), one = onePlayerActive();
        String line = (opt == one ? "✓ " : "· ") + "opzione «Un solo player» " + (opt ? "accesa" : "spenta") + " · " + where + ": "
                + (one ? "striscia della musica sotto la mappa tolta, mappa a tutta altezza"
                : opt ? "striscia della musica lasciata: nella barra in basso il player non c'è (" + (tileBox != null ? "preferiti o app al suo posto" : "comandi grandi") + ")"
                : "striscia della musica sotto la mappa come prima")
                + " · barra in basso: " + (miniInBar ? "player visibile" : tileBox != null ? "preferiti o app al posto del player" : "player non visibile (comandi grandi)");
        if (line.equals(lastPlayerUnico)) return;
        lastPlayerUnico = line;
        com.mg4.launcher.svc.Diag.put("verifica.playerUnico", line);
    }

    /**
     * 2.0.2 (aggiunta, issue SWI69 #20): verifica.radioNome, solo quando cambia: nome scritto nel riquadro grande della radio,
     * da dove arriva e se si vede davvero (stessa fonte del riquadro in basso: il titolo della sorgente).
     */
    private boolean radioNomeChecked;

    private void noteRadioNome(MediaClient.State m) {
        if (m.source != MediaClient.SRC_RADIO || mTitle == null) return;
        // 2.0.3 (punto 2): solo con la radio che suona e l'orologio giusto; dopo 2 minuti senza «non controllato», mai ✗
        if (!m.playing || !com.mg4.launcher.svc.Verifiche.clockOk()) {
            if (!radioNomeChecked && com.mg4.launcher.svc.Verifiche.waitedTooLong()
                    && !"nc".equals(lastRadioNome)) {
                lastRadioNome = "nc";
                com.mg4.launcher.svc.Diag.put("verifica.radioNome", "· non controllato (" + (!m.playing ? "radio non ancora in onda" : "orologio non ancora giusto")
                        + " dopo 2 minuti)");
            }
            return;
        }
        radioNomeChecked = true;
        boolean dab = m.radioBand == MediaClient.BAND_DAB;
        String shown = String.valueOf(mTitle.getText());
        String freqText = m.radioFreq.isEmpty() ? "" : m.radioFreq + " " + m.radioUnit;
        String from = dab ? "DAB (nome del servizio)" : shown.isEmpty() ? "vuoto"
                : shown.equals(freqText) || shown.replace(',', '.').matches("[0-9. ]+(MHz|kHz)?") ? "frequenza (nessun nome RDS)" : "RDS";
        boolean visible = mTitle.getVisibility() == VISIBLE && (mTitle.getWidth() > 0 || !mTitle.isLaidOut());
        boolean same = shown.equals(miniTitle == null ? shown : String.valueOf(miniTitle.getText()));
        String line = (!shown.isEmpty() && visible && same ? "✓ " : "✗ ") + "riquadro grande: «" + shown + "» · fonte " + from
                + " · banda " + (dab ? "DAB" : "FM") + " · " + (visible ? "visibile" : "NON visibile (vis " + mTitle.getVisibility() + ", largo " + mTitle.getWidth() + ")")
                + " · riquadro in basso " + (same ? "uguale" : "«" + (miniTitle == null ? "" : miniTitle.getText()) + "»");
        if (line.equals(lastRadioNome)) return;
        lastRadioNome = line;
        com.mg4.launcher.svc.Diag.put("verifica.radioNome", line);
    }

    /** Colore applicato all'icona di un tasto della barra (0 se non trovato). */
    private static int arrowColor(FrameLayout f) {
        if (f == null || f.getChildCount() == 0 || !(f.getChildAt(0) instanceof ImageView)) return 0;
        Object tag = f.getChildAt(0).getTag();
        return tag instanceof Integer ? (Integer) tag : 0;
    }

    /** Rettangolo di v nelle coordinate della home. */
    private android.graphics.Rect rect(View v) {
        int x = v.getLeft(), y = v.getTop();
        android.view.ViewParent p = v.getParent();
        while (p instanceof View && p != this) {
            x += ((View) p).getLeft();
            y += ((View) p).getTop();
            p = p.getParent();
        }
        return new android.graphics.Rect(x, y, x + v.getWidth(), y + v.getHeight());
    }

    private int dp(float v) {
        return Ui.dp(getContext(), v);
    }

    /** Misura di un comando toccabile (cresce con la dimensione comandi). */
    private int tp(float v) {
        return Ui.tp(getContext(), v);
    }

    /** Testo di un comando toccabile. */
    private static float ts(float sp) {
        return Ui.ts(sp);
    }

    /** True se la home è specchiata per la guida a destra. */
    public boolean isRightHand() {
        return rhd;
    }

    public void refreshNav() {
        buildNavWith(getContext(), navWithPhone);
    }

    public void applyCarLook() {
        car.setLook(Prefs.CAR_COLOR_VALUES[prefs.carColorIndex()], prefs.blackRoof(), prefs.wheelIndex(), t);
    }

    // =========================================================================================
    // Pannello auto
    // =========================================================================================

    private View buildCarPanel(Context c) {
        LinearLayout p = Ui.column(c);
        carContentView = p;   // 1.4.1: con la telecamera degli indicatori sopra (contenuto sfumato) niente decorazioni
        p.setBackground(Ui.pressable(c, t.panel, 24, t));
        p.setPadding(dp(32), dp(28), dp(32), dp(24));
        p.setClickable(true);
        p.setOnClickListener(v -> host.openEnergy("ChargeManagementFragment"));
        p.setOnLongClickListener(v -> {
            host.openSettings();
            return true;
        });

        LinearLayout head = Ui.row(c);
        head.setGravity(Gravity.BOTTOM);
        rangeTv = Ui.text(c, "—", 76, t.text, Ui.LIGHT);
        rangeTv.setLetterSpacing(-0.03f);
        head.addView(rangeTv);
        rangeUnitTv = Ui.text(c, prefs.socBig() ? "%" : "km", 26, t.sub, Ui.REGULAR);
        head.addView(rangeUnitTv, Ui.margins(Ui.lp(-2, -2), dp(14), 0, 0, dp(8)));
        head.addView(Ui.spacer(c));
        // data (opzione) tra l'autonomia e l'ora, allineata alla base dei numeri
        dateTv = Ui.oneLine(Ui.text(c, "", 26, t.sub, Ui.REGULAR));
        dateTv.setVisibility(prefs.showDate() ? VISIBLE : GONE);
        head.addView(dateTv, Ui.margins(Ui.lp(-2, -2), dp(12), 0, dp(22), dp(8)));
        // orologio, grande quanto l'autonomia
        clockTv = Ui.text(c, "", 76, t.text, Ui.LIGHT);
        clockTv.setLetterSpacing(-0.03f);
        head.addView(clockTv);
        // spia luci del sistema in alto a sinistra: l'autonomia parte più a destra
        if (sysIndicator && !rhd) head.setPadding(dp(SYSTEM_LIGHT_INSET), 0, 0, 0);
        p.addView(head);

        LinearLayout batRow = Ui.row(c);
        batRowView = batRow;
        batRow.setGravity(Gravity.CENTER_VERTICAL);
        battery = new Bars.Progress(c);
        battery.setColors(t.track, t.battery);
        if (festive) battery.setStripes(Festive.stripes(festTheme, t.day), dp(14));   // 1.4.1 (punto 8e), 1.4.2: colori del tema
        batRow.addView(battery, Ui.lpWeight(0, dp(8), 1));
        socTv = Ui.text(c, "—", 32, t.text, Ui.MEDIUM);   // 0.8.6-beta: più grande (era 24)
        batRow.addView(socTv, Ui.margins(Ui.lp(-2, -2), dp(16), 0, 0, 0));
        p.addView(batRow, Ui.margins(new LayoutParams(-1, -2), 0, dp(10), 0, 0));
        // 1.0.7: consumo istantaneo (opzione "Accanto alla batteria"): barra con lo zero a un quarto, kW a destra
        powerRow = Ui.row(c);
        powerRow.setGravity(Gravity.CENTER_VERTICAL);
        powerBar = new Bars.Power(c);
        powerBar.setColors(t.track, t.text, t.battery, t.sub);
        powerRow.addView(powerBar, Ui.lpWeight(0, dp(8), 1));
        powerTv = Ui.oneLine(Ui.text(c, "—", 32, t.text, Ui.MEDIUM));
        powerRow.addView(powerTv, Ui.margins(Ui.lp(-2, -2), dp(16), 0, 0, 0));
        // 2.0.2 (aggiunta D): con «Consumo» o «Entrambe» la barra c'è subito, vuota finché non arriva il primo valore
        besideMode = prefs.besideBattery();
        boolean wantPower = !Prefs.BESIDE_BATTERY.equals(besideMode);
        powerRow.setVisibility(wantPower ? VISIBLE : GONE);
        if (wantPower) {
            powerBar.setKw(0f);
            powerTv.setText("— kW");
        }
        p.addView(powerRow, Ui.margins(new LayoutParams(-1, -2), 0, dp(10), 0, 0));
        // 2.0.2 (punto 3b): la potenza serve anche allo stop sulla figura
        if (!Prefs.BESIDE_BATTERY.equals(besideMode) || prefs.carFigure()) vehicle.setPowerListener(powerListener);
        updateClock();

        LinearLayout status = Ui.row(c);
        // altezza fissa: a riposo la riga resta vuota senza spostare l'auto
        status.setMinimumHeight(dp(34));
        // 1.0.2 (issue SWI69 #2): temperatura esterna compatta a sinistra, solo numero e unità; sotto l'interna (opzione)
        outIcon = Ui.icon(c, R.drawable.ic_thermo, t.text, 26);
        outIcon.setVisibility(GONE);
        status.addView(outIcon);
        LinearLayout temps = Ui.column(c);
        LinearLayout outRow = Ui.row(c);
        outRow.setGravity(Gravity.CENTER_VERTICAL);
        outTv = Ui.oneLine(Ui.text(c, "", 26, t.text, Ui.REGULAR));
        outRow.addView(outTv);
        // 1.4.1 (punto 8d): alberello accanto alla temperatura esterna; 1.4.2: la figura del tema (anno a Capodanno)
        if (festive) {
            int[] fs = Festive.figureSize(festTheme);
            outRow.addView(Festive.figure(c, festTheme, t.day), Ui.margins(new LayoutParams(fs[0] == 0 ? -2 : dp(fs[0]), fs[1] == 0 ? -2 : dp(fs[1])), dp(30), 0, 0, 0));
        }
        // 1.3.0 (punto 4): parola del meteo dopo la temperatura, colore secondario come nell'immagine di riferimento
        wxTv = Ui.oneLine(Ui.text(c, "", 20, t.sub, Ui.REGULAR));
        wxTv.setVisibility(GONE);
        outRow.addView(wxTv, Ui.margins(Ui.lp(-2, -2), dp(16), 0, 0, 0));
        temps.addView(outRow);
        inTv = Ui.oneLine(Ui.text(c, "", 22, t.sub, Ui.REGULAR));
        inTv.setVisibility(showInside() ? VISIBLE : GONE);
        temps.addView(inTv);
        status.addView(temps, Ui.margins(Ui.lp(-2, -2), dp(4), 0, dp(22), 0));
        // stato di ricarica/scarica dopo la temperatura
        statusIcon = Ui.icon(c, R.drawable.ic_bolt, t.battery, 22);
        status.addView(statusIcon, Ui.margins(Ui.lp(-2, -2), 0, dp(4), 0, 0));
        statusTv = Ui.oneLine(Ui.text(c, L.s(R.string.connecting_vehicle), 20, t.sub, Ui.REGULAR));
        status.addView(statusTv, Ui.margins(Ui.lpWeight(0, -2, 1), dp(10), dp(2), 0, 0));
        status.setGravity(Gravity.TOP);
        p.addView(status, Ui.margins(new LayoutParams(-1, -2), 0, dp(14), 0, 0));

        car = new CarView(c);
        car.setFestive(festTheme == FestiveCalendar.CHRISTMAS);   // 1.4.1 (punto 8c): neve sul tetto e velo bianco sotto le ruote
        car.setGrass(festTheme == FestiveCalendar.EASTER);   // 1.4.2 (punto 4): erba bassa sotto l'auto
        if (carShown) {
            // 1.0.4 (punto F): l'animazione di ricarica sta sopra l'auto, nello stesso riquadro
            FrameLayout carFrame = new FrameLayout(c);
            carFrame.addView(car, new FrameLayout.LayoutParams(-1, -1));
            if (prefs.consumptionChart() == Prefs.CHART_CAR) {
                // 2.0.3 (punto 5B): il grafico dei consumi prende il posto della figura dell'auto (batteria, autonomia e
                // il resto del riquadro restano); niente animazione di ricarica sopra il grafico
                car.setVisibility(GONE);
                carFrame.addView(new ConsumptionChart(c, t, true), Ui.margins(new FrameLayout.LayoutParams(-1, -1), 0, dp(6), 0, 0));
            } else {
                chargeAnim = new ChargeAnimView(c);
                carFrame.addView(chargeAnim, new FrameLayout.LayoutParams(-1, -1));
            }
            carFrame.setClipChildren(true);
            // 1.0.6: scritta "Simulazione" in alto al centro durante "Simula ricarica"
            simLabel = Ui.text(c, L.s(R.string.anim_prova_label), ts(16), t.text, Ui.MEDIUM);
            simLabel.setBackground(Ui.round(t.overlay, dp(14)));
            simLabel.setPadding(dp(16), dp(6), dp(16), dp(6));
            simLabel.setVisibility(GONE);
            carFrame.addView(simLabel, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            p.addView(carFrame, Ui.margins(Ui.lpWeight(-1, 0, 1), 0, dp(4), 0, dp(4)));
        } else {
            // 1.0.5 (issue SWI132 #4): riquadro auto nascosto, al suo posto il widget scelto (niente animazione di ricarica)
            p.addView(buildSideWidget(c), Ui.margins(Ui.lpWeight(-1, 0, 1), 0, dp(14), 0, dp(6)));
        }

        // pressione pneumatici sotto le ruote dell'auto (anteriori a sinistra, posteriori a destra)
        tpmsRow = Ui.row(c);
        tpmsRow.addView(new View(c), Ui.lpWeight(0, 1, 0.09f));
        tpmsFront = tpmsBlock(c, L.s(R.string.tpms_front));   // 1.0.2: senza scritta, numeri più grandi
        tpmsRow.addView(tpmsFront, Ui.lpWeight(0, -2, 0.32f));
        tpmsRow.addView(new View(c), Ui.lpWeight(0, 1, 0.20f));
        tpmsRear = tpmsBlock(c, L.s(R.string.tpms_rear));
        tpmsRow.addView(tpmsRear, Ui.lpWeight(0, -2, 0.32f));
        tpmsRow.addView(new View(c), Ui.lpWeight(0, 1, 0.07f));
        // lo spazio della pressione è sempre riservato (anche prima che arrivi il dato): l'auto non cambia dimensione
        tpmsRow.setVisibility(prefs.showTpms() && carShown ? INVISIBLE : GONE);
        // 1.3.5 (issue SWI69 #10): luci e gomme sulla figura (spenta di serie); il servizio auto legge solo se accesa
        figure = prefs.carFigure();
        // 2.0.2: le letture servono anche alla «Temperatura delle gomme», che ha il suo interruttore
        com.mg4.launcher.svc.VehicleClient.figureWanted = figure || prefs.tyreTemp();
        com.mg4.launcher.svc.VehicleClient.tyreWanted = prefs.tyreTemp();
        p.addView(tpmsRow, Ui.margins(new LayoutParams(-1, -2), 0, 0, 0, dp(10)));

        // pulsanti di ricarica (opzione): limite, corrente AC, avvia/ferma; spenti = più spazio all'auto
        if (prefs.chargeButtons()) {
            chargeRow = Ui.row(c);
            limitBtn = chargeButton(c, chargeRow, L.s(R.string.cb_limit), true, v -> pickLimit());
            limitVal = (TextView) ((ViewGroup) limitBtn).getChildAt(1);
            currentBtn = chargeButton(c, chargeRow, L.s(R.string.cb_current), true, v -> pickCurrent());
            currentVal = (TextView) ((ViewGroup) currentBtn).getChildAt(1);
            startBtn = chargeButton(c, chargeRow, L.s(R.string.cb_charge), true, v -> startStop());
            startLabel = (TextView) ((ViewGroup) startBtn).getChildAt(0);
            startVal = (TextView) ((ViewGroup) startBtn).getChildAt(1);
            // 1.0.2: ricarica programmata (comando dell'app Energia originale), si vede solo se l'auto la supporta
            reserveBtn = chargeButton(c, chargeRow, L.s(R.string.cb_reserve), true, v -> pickReserve());
            reserveVal = (TextView) ((ViewGroup) reserveBtn).getChildAt(1);
            reserveBtn.setVisibility(GONE);
            // 1.0.0 (punto 6): sblocca presa - sempre visibile, non è un interruttore del clima
            unlockBtn = chargeButton(c, chargeRow, L.s(R.string.cb_unlock), false, v -> unlockSocket());
            unlockVal = (TextView) ((ViewGroup) unlockBtn).getChildAt(1);
            // 1.0.6 (issue #37): riscaldamento intelligente della batteria. 1.1.0 (issue #51): pulsante vero, come i
            // sedili riscaldati: il tocco accende/spegne con le stesse regole dell'interruttore delle impostazioni
            heatBtn = chargeButton(c, chargeRow, L.s(R.string.cb_heat), true, v -> heatToggle());
            heatVal = (TextView) ((ViewGroup) heatBtn).getChildAt(1);
            // 1.0.6 (issue #37): nella barra solo i pulsanti scelti (al massimo 5), nell'ordine scelto
            chargeChosen = prefs.chargeBar();
            View[] byId = {limitBtn, currentBtn, startBtn, reserveBtn, unlockBtn, heatBtn};
            chargeRow.removeAllViews();
            for (String id : chargeChosen) {
                int k = java.util.Arrays.asList(Prefs.CB_ALL).indexOf(id);
                if (k >= 0) chargeRow.addView(byId[k], Ui.lpWeight(0, -2, 1));
            }
            com.mg4.launcher.svc.Diag.put("ricarica.barra", "pulsanti scelti: " + (chargeChosen.isEmpty() ? "nessuno (riga nascosta)"
                    : android.text.TextUtils.join(", ", chargeChosen)));
            // 1.3.0 (punto 6): nascosti tutti = la riga sparisce e l'auto prende lo spazio
            if (!chargeChosen.isEmpty()) p.addView(chargeRow, new LayoutParams(-1, -2));
            styleChargeButtons(new VehicleClient.State());
        }
        if (!carShown) return p;
        // 1.2.2: opzione spenta o app 360 assente → riquadro esattamente come prima (nessuna vista in più)
        if (!prefs.indCam() || !IndicatorCam.bridgeInstalled(c)) {
            com.mg4.launcher.svc.Diag.put("indicatore.camera", !prefs.indCam() ? "spenta dalle impostazioni" : "app 360 assente · spenta");
            return p;
        }
        // 1.2.2 (PR #56): la telecamera degli indicatori copre tutto il riquadro (orologio, autonomia, batteria compresi): il
        // contenuto sfuma, la telecamera sta sopra e resta ritagliata agli angoli del riquadro. La vista si collega al
        // servizio di anteprima di MG4 360 solo quando serve; senza quel servizio il riquadro resta com'è.
        FrameLayout cardWrap = new FrameLayout(c);
        cardWrap.addView(p, new FrameLayout.LayoutParams(-1, -1));
        cardWrap.addView(new IndicatorCam(c, p), new FrameLayout.LayoutParams(-1, -1));
        final int radius = dp(24);
        cardWrap.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        cardWrap.setClipToOutline(true);
        return cardWrap;
    }

    // =========================================================================================
    // 1.0.5 (issue SWI132 #4): widget al posto del riquadro auto
    // =========================================================================================

    private TextView sideClock, sideDate, sideMediaTitle, sideMediaSub, sideNavTitle, sideNavSub;
    private ImageView sideMediaArt, sideMediaPlay;
    private View sideNavIdle, sideNavCard;
    private LinearLayout sideFavBox;
    private Boolean sidePhoneShown;

    /**
     * Occupa lo stesso spazio dell'auto (tra la riga delle temperature e i pulsanti di ricarica), con gli stessi colori
     * del tema. Orologio e data: niente sfondo, testo centrato. Mappa, Media, Preferiti: riquadro t.chip con angoli 20 dp.
     */
    private View buildSideWidget(Context c) {
        String kind = prefs.sideWidget();
        com.mg4.launcher.svc.Diag.put("home.riquadroAuto", "nascosto · al suo posto " + kind);
        if (Prefs.SIDE_MAP.equals(kind)) return sideMap(c);
        if (Prefs.SIDE_MEDIA.equals(kind)) return sideMedia(c);
        if (Prefs.SIDE_PHONE.equals(kind)) return sidePhone(c);
        LinearLayout col = Ui.column(c);
        col.setGravity(Gravity.CENTER);
        sideClock = Ui.oneLine(Ui.text(c, "", 150, t.text, Ui.LIGHT));
        sideClock.setLetterSpacing(-0.03f);
        sideClock.setGravity(Gravity.CENTER);
        col.addView(sideClock, new LayoutParams(-2, -2));
        sideDate = Ui.oneLine(Ui.text(c, "", 30, t.sub, Ui.REGULAR));
        col.addView(sideDate, Ui.margins(new LayoutParams(-2, -2), 0, dp(4), 0, 0));
        updateClock();
        return col;
    }

    /** "venerdì 16 ottobre" nella lingua scelta. */
    private static String longDate(Date d) {
        return new SimpleDateFormat("EEEE d MMMM", L.locale()).format(d);
    }

    private FrameLayout sideCard(Context c, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.pressable(c, t.chip, 20, t));
        f.setClickable(true);
        f.setOnClickListener(l);
        int r = dp(20);
        f.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
            }
        });
        f.setClipToOutline(true);
        return f;
    }

    private View sideMap(Context c) {
        FrameLayout f = sideCard(c, v -> openNavigation());
        Bars.MapDecor decor = new Bars.MapDecor(c);
        decor.setColors(t.map, t.road, t.roadMinor);
        f.addView(decor, new FrameLayout.LayoutParams(-1, -1));
        View veil = new View(c);
        veil.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{withAlpha(t.panel, 0xF2), withAlpha(t.panel, 0xB0), withAlpha(t.panel, 0x00)}));
        f.addView(veil, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout idle = Ui.column(c);
        idle.setGravity(Gravity.CENTER_VERTICAL);
        idle.setPadding(dp(32), dp(20), dp(32), dp(20));
        idle.addView(Ui.text(c, L.s(R.string.where_to), 36, t.text, Ui.MEDIUM));
        LinearLayout search = Ui.row(c);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setPadding(dp(22), 0, dp(22), 0);
        search.setBackground(Ui.pressable(c, t.panel, 30, t));
        search.setClickable(true);
        search.setOnClickListener(v -> host.launchNavigator());
        search.addView(Ui.icon(c, R.drawable.ic_search, t.sub, 26), new LayoutParams(tp(26), tp(26)));
        search.addView(Ui.oneLine(Ui.text(c, L.s(R.string.search_destination), ts(20), t.sub, Ui.REGULAR)),
                Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, 0, 0));
        idle.addView(search, Ui.margins(new LayoutParams(dp(480), tp(64)), 0, dp(18), 0, 0));
        sideNavIdle = idle;
        f.addView(idle, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout card = Ui.row(c);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(32), dp(20), dp(32), dp(20));
        card.addView(Ui.icon(c, R.drawable.ic_turn, t.text, 56));
        LinearLayout txt = Ui.column(c);
        sideNavTitle = Ui.oneLine(Ui.text(c, "", 36, t.text, Ui.MEDIUM));
        sideNavSub = Ui.oneLine(Ui.text(c, "", 20, t.sub, Ui.REGULAR));
        txt.addView(sideNavTitle);
        txt.addView(sideNavSub, Ui.margins(new LayoutParams(-2, -2), 0, dp(6), 0, 0));
        card.addView(txt, Ui.margins(Ui.lpWeight(0, -2, 1), dp(22), 0, 0, 0));
        card.setVisibility(GONE);
        sideNavCard = card;
        f.addView(card, new FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    private View sideMedia(Context c) {
        FrameLayout f = sideCard(c, v -> selectTab(TAB_MEDIA, true));
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(24), dp(20), dp(24), dp(20));
        FrameLayout art = new FrameLayout(c);
        art.setBackground(Ui.round(t.panel, dp(18)));
        art.setClipToOutline(true);
        sideMediaArt = Ui.icon(c, R.drawable.ic_music, t.sub, 56);
        sideMediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.addView(sideMediaArt, new FrameLayout.LayoutParams(-1, -1));
        row.addView(art, new LayoutParams(dp(150), dp(150)));
        LinearLayout col = Ui.column(c);
        sideMediaTitle = Ui.oneLine(Ui.text(c, "", 30, t.text, Ui.MEDIUM));
        sideMediaSub = Ui.oneLine(Ui.text(c, "", 20, t.sub, Ui.REGULAR));
        col.addView(sideMediaTitle);
        col.addView(sideMediaSub, Ui.margins(new LayoutParams(-2, -2), 0, dp(4), 0, 0));
        LinearLayout ctl = Ui.row(c);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.addView(Ui.iconButton(c, t, R.drawable.ic_prev, t.text, 0, 60, 28, 30, L.s(R.string.previous), v -> media.skip(false)));
        FrameLayout pp = Ui.iconButton(c, t, R.drawable.ic_play, t.panel, t.text, 68, 30, 34, L.s(R.string.play_pause), v -> media.playPause());
        sideMediaPlay = (ImageView) pp.getChildAt(0);
        ctl.addView(pp, Ui.margins(Ui.lp(-2, -2), dp(10), 0, dp(10), 0));
        ctl.addView(Ui.iconButton(c, t, R.drawable.ic_next, t.text, 0, 60, 28, 30, L.s(R.string.next), v -> media.skip(true)));
        col.addView(ctl, Ui.margins(new LayoutParams(-2, -2), -dp(10), dp(14), 0, 0));
        row.addView(col, Ui.margins(Ui.lpWeight(0, -2, 1), dp(24), 0, 0, 0));
        f.addView(row, new FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    private View sidePhone(Context c) {
        FrameLayout f = sideCard(c, v -> host.launch("com.saicmotor.hmi.btcall", "com.saicmotor.hmi.btcall.BtCallActivity"));
        LinearLayout col = Ui.column(c);
        col.setPadding(dp(24), dp(18), dp(24), dp(18));
        TextView lbl = Ui.text(c, L.s(R.string.tile_phone).toUpperCase(L.locale()), 13, t.sub, Ui.MEDIUM);
        lbl.setLetterSpacing(0.08f);
        col.addView(lbl);
        sideFavBox = Ui.column(c);
        col.addView(sideFavBox, Ui.margins(new LayoutParams(-1, -2), 0, dp(12), 0, 0));
        f.addView(col, new FrameLayout.LayoutParams(-1, -1));
        com.mg4.launcher.svc.PhoneClient.get(c).start(phoneListener);
        fillSideFavs();
        return f;
    }

    /** Preferiti del telefono (gli stessi del riquadro nella barra), due per riga. */
    private void fillSideFavs() {
        if (sideFavBox == null) return;
        Context c = getContext();
        sideFavBox.removeAllViews();
        com.mg4.launcher.svc.PhoneClient pc = com.mg4.launcher.svc.PhoneClient.get(c);
        boolean conn = pc.phoneConnected();
        sidePhoneShown = conn;
        java.util.List<String[]> favs = prefs.tileContacts();
        int h = tp(64);
        if (!conn || favs.isEmpty()) {
            sideFavBox.addView(Ui.text(c, L.s(conn ? R.string.tile_hint_contacts : R.string.tile_connect_phone), 20, t.sub, Ui.REGULAR));
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < favs.size() && i < 6; i++) {
            if (i % 2 == 0) {
                row = Ui.row(c);
                sideFavBox.addView(row, Ui.margins(new LayoutParams(-1, h), 0, i == 0 ? 0 : dp(10), 0, 0));
            }
            String[] fv = favs.get(i);
            LinearLayout chip = Ui.row(c);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(8), 0, dp(14), 0);
            chip.setBackground(Ui.pressable(c, t.panel, 18, t));
            chip.setClickable(true);
            chip.setContentDescription(fv[0]);
            TextView ini = Ui.text(c, initials(fv[0]), ts(18), t.text, Ui.MEDIUM);
            ini.setGravity(Gravity.CENTER);
            ini.setBackground(Ui.round(t.chip, dp(100)));
            chip.addView(ini, new LayoutParams(h - dp(16), h - dp(16)));
            chip.addView(Ui.oneLine(Ui.text(c, firstName(fv[0]), ts(20), t.text, Ui.MEDIUM)),
                    Ui.margins(Ui.lpWeight(0, -2, 1), dp(12), 0, 0, 0));
            chip.setOnClickListener(v -> pc.call(fv[1], ok -> {
                if (!ok) android.widget.Toast.makeText(getContext(), L.s(R.string.tile_call_failed), android.widget.Toast.LENGTH_SHORT).show();
            }));
            row.addView(chip, Ui.margins(Ui.lpWeight(0, -1, 1), i % 2 == 0 ? 0 : dp(10), 0, 0, 0));
        }
        if (row != null && row.getChildCount() == 1) row.addView(new View(c), Ui.margins(Ui.lpWeight(0, -1, 1), dp(10), 0, 0, 0));
    }

    /** Pulsante di ricarica: titolo piccolo + valore; tocca per cambiare. */
    private View chargeButton(Context c, LinearLayout parent, String label, boolean gap, View.OnClickListener l) {
        LinearLayout ch = Ui.column(c);
        ch.setBackground(Ui.pressable(c, t.chip, 14, t));
        ch.setPadding(dp(16), dp(12), dp(16), dp(12));
        ch.setMinimumHeight(tp(72));
        ch.setGravity(Gravity.CENTER_VERTICAL);
        ch.addView(Ui.oneLine(Ui.text(c, label, 14, t.sub, Ui.REGULAR)));
        TextView v = Ui.oneLine(Ui.text(c, "—", ts(20), t.text, Ui.MEDIUM));
        ch.addView(v, Ui.margins(new LayoutParams(-2, -2), 0, dp(4), 0, 0));
        ch.setClickable(true);
        ch.setContentDescription(label);
        ch.setOnClickListener(l);
        parent.addView(ch, Ui.margins(Ui.lpWeight(0, -2, 1), 0, 0, gap ? dp(10) : 0, 0));
        return ch;
    }

    private void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setClickable(on);
        v.setAlpha(on ? 1f : 0.45f);
    }

    private static final String[] LIMIT_LABELS = {"40%", "50%", "60%", "70%", "80%", "90%", "100%"};

    /**
     * 1.0.2 (issue SWI69 #2): limite di ricarica in automatico solo se l'auto supporta il comando (la lettura del limite
     * dà un valore valido); nelle impostazioni Automatico / Mostra / Nascondi.
     */
    private boolean showLimit(VehicleClient.State s) {
        String mode = prefs.chargeLimitMode();
        boolean on = Prefs.LIMIT_SHOW.equals(mode) || Prefs.LIMIT_AUTO.equals(mode) && s.limitSupported;
        com.mg4.launcher.svc.Diag.put("ricarica.limite", "supportato " + (s.limitSupported ? "sì" : "no") + " · valore letto "
                + (s.chargeLimitCode >= 1 ? s.chargeLimit + "% (codice " + s.chargeLimitCode + ")" : "—") + " · scelta " + mode
                + " · " + (on ? "mostrato" : "nascosto"));
        return on;
    }

    /** 1.0.6: margini della barra ricalcolati sui pulsanti visibili (10 dp tra uno e l'altro, niente ai lati). */
    private void chargeGaps() {
        boolean first = true;
        for (int i = 0; i < chargeRow.getChildCount(); i++) {
            View v = chargeRow.getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            int left = first ? 0 : dp(10);
            if (lp.leftMargin != left || lp.rightMargin != 0) {
                lp.setMargins(left, 0, 0, 0);
                v.setLayoutParams(lp);
            }
            first = false;
        }
    }

    private boolean heatBusy;

    /**
     * 1.1.0 (issue #51): tocco sul pulsante del riscaldamento della batteria = stesso comando dell'interruttore nelle
     * impostazioni (VehicleClient.setBatteryHeat: 1.2.2 anche in marcia, stato riletto subito prima, rilettura dopo 2 s).
     * Il messaggio dice il vero: l'auto non ha accettato il comando. Il launcher non lo accende
     * mai da solo: solo con questo tocco.
     */
    private void heatToggle() {
        VehicleClient.State s = lastVehicle;
        int v = s == null ? Integer.MIN_VALUE : s.batteryHeat;
        if (!VehicleClient.heatValid(v) || heatBusy) return;
        boolean want = !VehicleClient.heatOn(v);
        heatBusy = true;
        if (heatBtn != null) enable(heatBtn, false);   // 1.2.0: dal gruppo Guida la barra di ricarica può non esserci
        com.mg4.launcher.svc.Diag.put("ricarica.riscaldamento", "tocco sul pulsante della home · valore " + v + " ("
                + (VehicleClient.heatOn(v) ? "acceso" : "spento") + ") · richiesto " + (want ? "acceso" : "spento"));
        vehicle.setBatteryHeat(want, (val, changed, why) -> {
            heatBusy = false;
            if (heatBtn != null) enable(heatBtn, true);
            VehicleClient.State st = lastVehicle;
            if (st != null) styleChargeButtons(st);
            if (popup != null) popup.refresh(vehicle.last());
            if (!changed && why == VehicleClient.HEAT_REFUSED)
                android.widget.Toast.makeText(getContext(), L.s(R.string.heat_refused), android.widget.Toast.LENGTH_LONG).show();
        });
    }

    private void styleChargeButtons(VehicleClient.State s) {
        if (chargeRow == null) return;
        boolean ok = s.connected;
        // 1.0.6 (issue #37): un pulsante non scelto non è nella barra; quelli scelti seguono le regole di sempre
        boolean heatOk = VehicleClient.heatValid(s.batteryHeat);
        heatBtn.setVisibility(heatOk ? VISIBLE : GONE);
        heatVal.setText(!VehicleClient.heatValid(s.batteryHeat) ? "—" : VehicleClient.heatOn(s.batteryHeat) ? L.s(R.string.on) : L.s(R.string.off));
        // 1.2.2 (issue #37): acceso = pulsante tutto ROSSO (rosso degli avvisi della palette, Confirm.DANGER), scritte bianche
        boolean heatOn = heatOk && VehicleClient.heatOn(s.batteryHeat);
        heatBtn.setBackground(Ui.pressable(getContext(), heatOn ? Confirm.DANGER : t.chip, 14, t));
        ((TextView) ((ViewGroup) heatBtn).getChildAt(0)).setTextColor(heatOn ? 0xFFFFFFFF : t.sub);
        heatVal.setTextColor(heatOn ? 0xFFFFFFFF : t.text);
        limitBtn.setVisibility(showLimit(s) ? VISIBLE : GONE);
        limitVal.setText(s.chargeLimitCode >= 1 ? LIMIT_LABELS[s.chargeLimitCode - 1] : "—");
        enable(limitBtn, ok && s.chargeLimitCode >= 1);
        // 1.0.2: ricarica programmata, solo se l'auto la supporta
        reserveBtn.setVisibility(s.reserveSupported ? VISIBLE : GONE);
        boolean resOn = s.reserve == VehicleClient.RESERVE_ON || s.reserve == VehicleClient.RESERVE_ON_CONTINUE;
        reserveVal.setText(!s.reserveSupported ? "—" : resOn ? reserveRange(s) : L.s(R.string.cb_reserve_off));
        enable(reserveBtn, ok && s.reserveSupported);
        currentVal.setText(s.currentLimit >= 1 ? VehicleClient.CURRENT_LABELS[s.currentLimit - 1] : "—");
        enable(currentBtn, ok && s.currentLimit >= 1);
        int mode = VehicleClient.plugMode(s);
        boolean v2l = mode == 2;
        int ctrl = v2l ? s.dischargeControl : s.chargeControl;
        startLabel.setText(L.s(v2l ? R.string.cb_v2l : R.string.cb_charge));
        boolean running = v2l ? ctrl == VehicleClient.CTRL_START || VehicleClient.isDischarging(s.chargingStatus)
                : ctrl == VehicleClient.CTRL_START;
        boolean preparing = ctrl == VehicleClient.CTRL_PREPARING;
        String val;
        if (mode == 0) val = L.s(R.string.cb_unplugged);
        else if (preparing) val = L.s(R.string.cb_preparing);
        else val = L.s(running ? R.string.cb_stop : R.string.cb_start);
        startVal.setText(val);
        // come l'originale: comando possibile solo con la batteria pronta e il cavo/la presa collegati
        boolean can = ok && mode != 0 && !preparing && s.bmsAvailable;
        enable(startBtn, can);
        startBtn.setBackground(Ui.pressable(getContext(), can && running ? t.text : t.chip, 14, t));
        startLabel.setTextColor(can && running ? t.panel : t.sub);
        startVal.setTextColor(can && running ? t.panel : t.text);
        // 1.0.0 (punto 6): sblocca presa - sempre cliccabile (spiega il motivo se non si può), mai disattivato
        unlockVal.setText(s.chargeLock == 1 ? L.s(R.string.cb_unlock_locked) : s.chargeLock == 2 ? L.s(R.string.cb_unlock_unlocked) : "—");
        chargeGaps();
    }

    /** 1.0.0 (punto 6): sblocca la presa di ricarica, con conferma; spiega il motivo se lo stato non è ancora noto. */
    private void unlockSocket() {
        VehicleClient.State s = lastVehicle;
        if (s == null || !s.connected || s.chargeLock <= 0) {
            Confirm.notice(host.overlay(), t, L.s(R.string.cb_unlock_title), "", new String[]{L.s(R.string.cb_unlock_wait)}, L.s(R.string.btn_ok), null);
            return;
        }
        Confirm.show(host.overlay(), t, L.s(R.string.cb_unlock_title), L.s(R.string.cb_unlock_msg),
                L.s(R.string.btn_cancel), L.s(R.string.cb_unlock), () -> vehicle.unlockChargingSocket());
    }

    private void pickLimit() {
        VehicleClient.State s = lastVehicle;
        Confirm.pick(host.overlay(), t, L.s(R.string.cb_limit_title), L.s(R.string.cb_limit_msg), LIMIT_LABELS,
                s.chargeLimitCode - 1, L.s(R.string.btn_cancel), i -> vehicle.setChargeLimitCode(i + 1));
    }

    private static String hhmm(int h, int m) {
        return h < 0 || m < 0 ? "—" : String.format(java.util.Locale.US, "%02d:%02d", h, m);
    }

    private static String reserveRange(VehicleClient.State s) {
        return hhmm(s.reserveStartH, s.reserveStartM) + "–" + hhmm(s.reserveStopH, s.reserveStopM);
    }

    /** Ricarica programmata: attiva/disattiva, ora di inizio e di fine (a mezz'ora, come l'elenco dell'app Energia). */
    private void pickReserve() {
        VehicleClient.State s = lastVehicle;
        boolean on = s.reserve == VehicleClient.RESERVE_ON || s.reserve == VehicleClient.RESERVE_ON_CONTINUE;
        String[] opts = {L.s(on ? R.string.cb_reserve_disable : R.string.cb_reserve_enable),
                L.f(R.string.cb_reserve_start, hhmm(s.reserveStartH, s.reserveStartM)),
                L.f(R.string.cb_reserve_end, hhmm(s.reserveStopH, s.reserveStopM))};
        Confirm.pick(host.overlay(), t, L.s(R.string.cb_reserve_title), L.s(R.string.cb_reserve_msg), opts, -1, L.s(R.string.btn_cancel), i -> {
            if (i == 0) vehicle.setReserve(!on);
            else pickReserveTime(i == 1);
        });
    }

    private void pickReserveTime(boolean start) {
        VehicleClient.State s = lastVehicle;
        String[] times = new String[48];
        int sel = -1, h0 = start ? s.reserveStartH : s.reserveStopH, m0 = start ? s.reserveStartM : s.reserveStopM;
        for (int i = 0; i < 48; i++) {
            times[i] = hhmm(i / 2, (i % 2) * 30);
            if (i / 2 == h0 && (i % 2) * 30 == m0) sel = i;
        }
        Confirm.pick(host.overlay(), t, L.s(start ? R.string.cb_reserve_pick_start : R.string.cb_reserve_pick_end), "", times, sel,
                L.s(R.string.btn_cancel), i -> vehicle.setReserveTime(start, i / 2, (i % 2) * 30));
    }

    private void pickCurrent() {
        VehicleClient.State s = lastVehicle;
        Confirm.pick(host.overlay(), t, L.s(R.string.cb_current_title), L.s(R.string.cb_current_msg), VehicleClient.CURRENT_LABELS,
                s.currentLimit - 1, L.s(R.string.btn_cancel), i -> vehicle.setCurrentLimit(i + 1));
    }

    private void startStop() {
        VehicleClient.State s = lastVehicle;
        int mode = VehicleClient.plugMode(s);
        if (mode == 0) return;
        boolean v2l = mode == 2;
        int ctrl = v2l ? s.dischargeControl : s.chargeControl;
        boolean running = v2l ? ctrl == VehicleClient.CTRL_START || VehicleClient.isDischarging(s.chargingStatus)
                : ctrl == VehicleClient.CTRL_START;
        if (v2l && !running && s.dischargeLimit > 0 && s.soc >= 0 && s.dischargeLimit > s.soc) {
            // come l'originale: il limite di scarica è sopra la batteria attuale, il V2L non partirebbe
            Confirm.show(host.overlay(), t, L.s(R.string.cb_v2l_title), L.f(R.string.cb_v2l_low, s.dischargeLimit + "%"),
                    L.s(R.string.btn_cancel), L.s(R.string.cb_open_energy), () -> host.openEnergy("DischargeManagementFragment"));
            return;
        }
        int title = v2l ? (running ? R.string.cb_v2l_stop_title : R.string.cb_v2l_start_title)
                : (running ? R.string.cb_charge_stop_title : R.string.cb_charge_start_title);
        int msg = v2l ? (running ? R.string.cb_v2l_stop_msg : R.string.cb_v2l_start_msg)
                : (running ? R.string.cb_charge_stop_msg : R.string.cb_charge_start_msg);
        Confirm.show(host.overlay(), t, L.s(title), L.s(msg), L.s(R.string.btn_cancel), L.s(running ? R.string.cb_stop : R.string.cb_start), () -> {
            if (v2l) vehicle.setDischarging(!running);
            else vehicle.setCharging(!running);
        });
    }

    /** 1.0.2 (issue #8): temperatura interna di nuovo come opzione; "--" se l'auto non la fornisce (mai l'esterna). */
    /** 1.0.3: Mostra sempre; Automatico solo se l'auto la fornisce davvero; Nascondi mai. */
    private boolean showInside() {
        // 1.1.0: solo con un valore valido (niente più "--"): se l'auto non la espone non si mostra
        String m = prefs.insideTempMode();
        if (!Prefs.LIMIT_AUTO.equals(m) || prefs.insideTempMissing()) return false;
        VehicleClient.State st = lastInsideState;
        return st != null && !Float.isNaN(st.insideTemp) && !st.insideSource.isEmpty();
    }

    private final long createdAt = System.currentTimeMillis();

    /**
     * 1.0.7: potenza smussata (kW, + consumo, - recupero, NaN non leggibile). Con "Consumo" la riga della batteria lascia
     * il posto a quella del consumo; con "Entrambi" ci sono tutte e due. Se il dato non si legge resta la batteria.
     */
    private void onPower(float kw) {
        // 2.0.2 (punto 3b): stop sulla figura in recupero (solo disegno), con l'opzione delle luci accesa
        if (car != null) {
            boolean br = FigureRule.brake(figure, kw);
            if (br != car.brakeShown()) {
                car.setBrake(br);
                lastLightsLog = "";
                if (lastLightsState != null) noteLights(lastLightsState, lastBeamRead);
            }
        }
        if (powerRow == null) return;
        boolean ok = !Float.isNaN(kw);
        boolean both = Prefs.BESIDE_BOTH.equals(besideMode);
        if (Prefs.BESIDE_BATTERY.equals(besideMode)) return;   // ascoltatore messo solo per la figura
        if (ok && firstPowerAt == 0) firstPowerAt = System.currentTimeMillis();
        // 2.0.2 (aggiunta D): in attesa del primo valore (al massimo 30 s) la barra resta, vuota; poi come prima: se il
        // consumo non si legge torna la sola batteria
        boolean waiting = !ok && firstPowerAt == 0 && System.currentTimeMillis() - createdAt < POWER_WAIT_MS;
        powerRow.setVisibility(ok || waiting ? VISIBLE : GONE);
        batRowView.setVisibility(ok && !both ? GONE : VISIBLE);
        notePowerBar(ok, waiting);
        if (!ok) return;
        powerBar.setKw(kw);
        powerTv.setText(L.f(R.string.power_kw, String.format(L.locale(), "%.1f", Math.abs(kw) < 0.05f ? 0f : kw)));
    }

    private static final long POWER_WAIT_MS = 30_000;
    private long firstPowerAt;
    private String lastPowerBar = "";

    /** 2.0.2 (aggiunta D): verifica.consumoBarra, solo quando cambia. */
    private void notePowerBar(boolean ok, boolean waiting) {
        String line = (ok || waiting ? "✓ " : "· ") + "scelta salvata " + besideMode + " · barra "
                + (ok ? "mostrata" : waiting ? "mostrata vuota (in attesa del primo valore)" : "nascosta: consumo non leggibile")
                + (firstPowerAt > 0 ? String.format(java.util.Locale.US, " · primo valore dopo %.1f s", (firstPowerAt - createdAt) / 1000f) : "");
        if (line.equals(lastPowerBar)) return;
        lastPowerBar = line;
        com.mg4.launcher.svc.Diag.put("verifica.consumoBarra", line);
    }

    // ---- 2.0.5 (punto 2): frecce sulla figura anche in marcia ------------------------------------------------------
    private static final com.mg4.launcher.svc.FigureTurn.Counts TURNS = new com.mg4.launcher.svc.FigureTurn.Counts();
    private final com.mg4.launcher.svc.FigureTurn turn = new com.mg4.launcher.svc.FigureTurn(TURNS);
    private int figureBeam = FigureRule.NONE;
    private final com.mg4.launcher.svc.LevaFrecce.Ascolto turnEar = new com.mg4.launcher.svc.LevaFrecce.Ascolto() {
        @Override
        public void leva(int stato) {
            turn.event(stato, SystemClock.elapsedRealtime());
            showTurn();
        }

        @Override
        public void collegamento(boolean attivo) {
            turn.linked(attivo);
            showTurn();
        }
    };

    /** Home davanti o no: con la voce «Luci e gomme» accesa si ascolta la leva, altrimenti nessun ascolto. */
    private void turnFront(boolean front) {
        boolean want = front && figure && carShown;
        if (want == turn.active()) return;
        turn.active(want, SystemClock.elapsedRealtime());
        removeCallbacks(avmTick);
        avmRunning = false;
        if (want) com.mg4.launcher.svc.LevaFrecce.ascolta(getContext(), turnEar);
        else com.mg4.launcher.svc.LevaFrecce.smetti(turnEar);
        showTurn();
    }

    /** Disegna la freccia adesso (fari come nell'ultima lettura) e aggiorna verifica.frecceFigura. */
    private void showTurn() {
        if (car == null) return;
        car.setFigure(figureBeam, FigureRule.lever(figure, turn.shown()));
        if (!turn.active()) return;
        turn.drawn(car.leverShown());
        if (turn.changed(SystemClock.elapsedRealtime())) com.mg4.launcher.svc.Diag.put("verifica.frecceFigura", turn.line());
        else com.mg4.launcher.svc.Diag.putQuiet("verifica.frecceFigura", turn.line());
    }

    private boolean avmRunning;

    /** Senza avviso, solo in marcia: proprietà di sistema dell'AVM ogni 500 ms (auto con la 360° originale). */
    private void startAvm() {
        if (avmRunning || !com.mg4.launcher.svc.TurnSignal.avmPresent()) return;
        avmRunning = true;
        avmTick.run();
    }

    private final Runnable avmTick = new Runnable() {
        @Override
        public void run() {
            if (!turn.needAvm() || !com.mg4.launcher.svc.TurnSignal.avmPresent()) {
                avmRunning = false;
                turn.avm(-1);   // proprietà sparita: nessuna freccia resta accesa
                showTurn();
                return;
            }
            turn.avm(com.mg4.launcher.svc.TurnSignal.read());
            showTurn();
            postDelayed(this, com.mg4.launcher.svc.FigureTurn.AVM_MS);
        }
    };

    private String lastLightsLog = "";
    private VehicleClient.State lastLightsState;
    private int lastBeamRead = -1;

    /** 2.0.2 (punto 3c): verifica.luci, solo quando cambia. */
    private void noteLights(VehicleClient.State s, int beamRead) {
        lastLightsState = s;
        lastBeamRead = beamRead;
        int beam = car.beamShown(), lv = car.leverShown();
        String drawn = (beam <= 0 ? "fari no" : beam == 1 ? "luci di posizione" : beam == 2 ? "fari" : "abbaglianti")
                + " · frecce " + (lv == 0 ? "no" : lv == 1 ? "sinistra" : lv == 2 ? "destra" : "emergenza")
                + " · temperatura gomme " + (prefs.tyreTemp() ? "sì (suo interruttore)" : "no")
                + " · stop " + (car.brakeShown() ? "acceso (recupero)" : "spento");
        boolean ok = (figure || (beam <= 0 && lv == 0 && !car.brakeShown())) && !FigureRule.lightsMissing(figure, beamRead, s.lights, beam);
        String line = (ok ? "✓ " : "✗ ") + "opzione luci sulla figura " + (figure ? "accesa" : "spenta") + " · disegnato: " + drawn
                + " (livello " + beam + ") · letture: fari " + s.lights + ", posizione " + s.sideLight + ", anabbaglianti " + s.lowBeam
                + ", abbaglianti " + s.highBeam + ", leva luci " + s.lightSwitch + ", livello letto " + beamRead + ", frecce " + s.lever;
        // 2.0.5: le frecce in marcia adesso si vedono: da sole non fanno scrivere una riga nuova (c'è verifica.frecceFigura)
        String key = line.replaceAll("frecce (no|sinistra|destra|emergenza|-?[0-9]+)", "frecce");
        if (key.equals(lastLightsLog)) {
            com.mg4.launcher.svc.Diag.putQuiet("verifica.luci", line);
            return;
        }
        lastLightsLog = key;
        com.mg4.launcher.svc.Diag.put("verifica.luci", line);
    }

    public void onVehicle(VehicleClient.State s) {
        if (!s.connected) {
            boolean early = System.currentTimeMillis() - createdAt < 12000;
            statusTv.setText(L.s(early ? R.string.connecting_vehicle : R.string.vehicle_unavailable));
            statusIcon.setImageResource(R.drawable.ic_info);
            statusIcon.setColorFilter(t.sub);
            return;
        }
        boolean revBefore = wasReverse;
        lastVehicle = s;
        wakeSnow();   // 1.4.1 (punto 8)
        checkReverseCamera(s);
        // 1.1.0: con la retromarcia AA nel riquadro si chiude, e si riapre quando la si toglie
        if (revBefore != wasReverse) {
            updateAaWindow(media.last());
            updateAaSource(media.last());
        }
        // 1.0.0: l'autonomia arriva sempre in km; in miglia si converte (prima cambiava solo la scritta)
        boolean mi = Units.miles(prefs, s.distUnit);
        String km = s.rangeKm > 0 && s.rangeKm < 2000 ? String.valueOf(Units.range(s.rangeKm, mi)) : "—";
        String unit = mi ? "mi" : "km";
        boolean socOk = s.soc >= 0 && s.soc <= 100;
        String soc = prefs.socDecimals() ? String.format(L.locale(), "%.1f", s.soc) : String.valueOf(Math.round(s.soc));
        if (prefs.socBig()) {
            // 0.9: percentuale in grande, autonomia accanto alla barra
            if (socOk) rangeTv.setText(soc);
            rangeUnitTv.setText("%");
            socTv.setText("—".equals(km) ? "—" : km + " " + unit);
        } else {
            rangeTv.setText(km);
            rangeUnitTv.setText(unit);
            if (socOk) socTv.setText(soc + "%");
        }
        if (socOk) battery.setValue(s.soc / 100f);
        boolean limitOn = showLimit(s);
        battery.setLimit(limitOn && s.chargeLimit > 0 && s.chargeLimit < 100 ? s.chargeLimit / 100f : -1);
        // stato solo durante ricarica o scarica (tipo, potenza, tempo rimanente); a riposo lo spazio resta vuoto
        String st = chargeText(s);
        statusTv.setText(st);
        statusIcon.setVisibility(st.isEmpty() ? INVISIBLE : VISIBLE);
        statusIcon.setImageResource(VehicleClient.isDischarging(s.chargingStatus) ? R.drawable.ic_plug : R.drawable.ic_bolt);
        statusIcon.setColorFilter(t.battery);
        styleChargeButtons(s);
        if (s.acTemp > 0 && SystemClock.uptimeMillis() > localTempUntil) {
            acTemp = s.acTemp;
            tempTv.setText(tempLabel(acTemp));
        }
        boolean outOk = s.outsideTemp > -60 && s.outsideTemp < 70;
        outIcon.setVisibility(outOk ? VISIBLE : GONE);
        // 1.0.2: solo numero e unità ("12°C"), senza la scritta "esterni"
        outTv.setText(outOk ? Math.round(s.outsideTemp) + "°C" : "");
        outTv.setVisibility(outOk ? VISIBLE : GONE);
        // temperatura interna (opzione): "--" se l'auto non fornisce un valore valido; mai 0° e mai l'esterna
        lastInsideState = s;
        boolean inShow = showInside();
        boolean inOk = !Float.isNaN(s.insideTemp) && !s.insideSource.isEmpty();
        inTv.setVisibility(inShow ? VISIBLE : GONE);
        if (inShow && inOk) inTv.setText(L.f(R.string.inside_temp, String.valueOf(Math.round(s.insideTemp))));
        if (inShow && !outOk) outIcon.setVisibility(VISIBLE);
        lastOutside = outOk ? s.outsideTemp : Float.NaN;
        updateWeather();
        // 2.0.2 (punto 3a, issue #78): opzione accesa = luci visibili, spenta = nascoste (FigureRule). Prima i fari si
        // disegnavano sempre (1.0.2) e con l'opzione accesa le letture separate potevano spegnerli.
        car.setLights(false);
        // 2.0.4 (punto 6): posizione 3 = fari (l'auto non distingue posizione e anabbaglianti), regola in FigureRule
        int beamRead = FigureRule.beamRead(s.highBeam, s.lowBeam, s.lightSwitch, s.sideLight);
        // 2.0.5 (punto 2): in marcia la freccia arriva dall'avviso dell'auto (FigureTurn), in P anche dalla lettura
        long tn = SystemClock.elapsedRealtime();
        turn.vehicle(s.leverParked, s.lever, s.leverAt == 0 ? tn : s.leverAt, tn);
        figureBeam = FigureRule.beam(figure, beamRead, s.lights);
        showTurn();
        if (turn.needAvm()) startAvm();
        if (!figure) car.setBrake(false);
        // 2.0.2: la temperatura delle gomme ha il suo interruttore e non dipende più da quello della figura
        showTyreTemp(s.tireTemp);
        noteLights(s, beamRead);
        updateChargeAnim(s);
        showTpms(s.tireBar, s.distUnit);
        if (s.fanLevel >= 0 && SystemClock.uptimeMillis() > localFanUntil) {
            fanLevel = s.fanLevel;
            fanTv.setText(fanLabel(fanLevel));
        }
        fanMin = s.fanMin;
        fanMax = s.fanMax;
        styleClima(acBtn, s.acOn < 0 ? 3 : s.acOn == 1 ? 1 : 0);
        styleClima(autoBtn, s.autoOn < 0 ? 3 : s.autoOn == 1 ? 1 : 0);
        styleHeat(seatLeftBtn, s.seatLeft);
        styleHeat(seatRightBtn, s.seatRight);
        styleClima(wheelBtn, s.wheelHeat < 0 ? 3 : s.wheelHeat > 0 ? 2 : 0);
        frontFogBtn.setVisibility(s.hasFrontFog ? VISIBLE : GONE);
        // ricircolo: si nasconde se l'auto non lo supporta (lettura -1)
        recircBtn.setVisibility(s.loopMode >= 0 ? VISIBLE : GONE);
        styleClima(recircBtn, s.loopMode < 0 ? 3 : ClimaIcone.ricircoloAcceso(s.loopMode) ? 1 : 0);
        setRecircIcon(s.loopMode);
        styleToggle(frontFogBtn, s.frontFog, 0xFF34C77B);
        styleToggle(rearFogBtn, s.rearFog, 0xFFFFB020);
        if (grouped) styleGroups(s);
        styleGuida(s);
        if (popup != null) popup.refresh(s);
    }

    /** 1.0.8 (punto 11): soglia della corrente "vera" per il flusso dell'animazione. */
    private static final float FLOW_MIN_KW = 1.4f;
    private String flowLog = "";

    /** Corrente che passa davvero: corrente (codice 7) × tensione (codice 64) del servizio di ricarica. */
    private static boolean chargeFlowing(VehicleClient.State s) {
        return s.chargeKw >= FLOW_MIN_KW;
    }

    /** Ricarica programmata attiva (getReserChrgControl, codice 19) con il cavo inserito e la corrente ferma. */
    private static boolean scheduledWaiting(VehicleClient.State s) {
        boolean resOn = s.reserve == VehicleClient.RESERVE_ON || s.reserve == VehicleClient.RESERVE_ON_CONTINUE;
        return resOn && s.reserveStartH >= 0 && VehicleClient.cablePlugged(s) && !VehicleClient.chargeDone(s) && !chargeFlowing(s);
    }

    /** Log ricarica.flusso: potenza calcolata e scelta, solo quando la scelta cambia. */
    private void noteFlow(VehicleClient.State s, boolean plugged, boolean done) {
        String choice = !plugged ? "" : done ? "carica finita" : chargeFlowing(s) ? "flusso" : scheduledWaiting(s) ? "programmata" : "attesa";
        if (choice.equals(flowLog)) return;
        flowLog = choice;
        if (choice.isEmpty()) return;
        com.mg4.launcher.svc.Diag.put("ricarica.flusso", String.format(java.util.Locale.US, "%.1f kW", s.chargeKw) + " · scelta " + choice
                + (choice.equals("programmata") ? " · inizio " + hhmm(s.reserveStartH, s.reserveStartM) : ""));
    }

    /** Testo di stato: solo durante ricarica o scarica (tipo · potenza · tempo rimanente), altrimenti vuoto. */
    private String chargeText(VehicleClient.State s) {
        // 1.0.8 (punto 11): ricarica programmata in attesa → "Ricarica programmata alle hh:mm"
        if (scheduledWaiting(s)) return L.f(R.string.charge_scheduled_at, hhmm(s.reserveStartH, s.reserveStartM));
        // 1.0.5: ricarica via cavo solo se anche l'animazione la vede (stessa decisione: VehicleClient.cablePlugged)
        int cs = s.chargingStatus;
        if ((cs == 1 || cs == 3 || cs == 10 || cs == 11) && !VehicleClient.cablePlugged(s)) return "";
        String kw = s.chargeKw > 0.3f ? String.format(L.locale(), " · %.1f kW", s.chargeKw) : "";
        switch (s.chargingStatus) {
            case 1: return L.s(R.string.charge_charging) + kw + remaining(s.predictMinutes);
            case 3: return L.s(R.string.charge_balancing) + kw + remaining(s.predictMinutes);
            case 10: return L.s(R.string.charge_fast) + kw + remaining(s.predictMinutes);
            case 11: return s.chargeKw > 0.3f ? L.s(R.string.charge_fast) + kw + remaining(s.predictMinutes) : "";
            case 16: return L.s(R.string.charge_wireless) + kw + remaining(s.predictMinutes);
            case 13: return L.s(R.string.v2l_active) + kw + remaining(s.dischargeMinutes);
            default: return "";
        }
    }

    /** " · 1 h 25 min" (tempo rimanente), vuoto se non disponibile. */
    private static String remaining(int minutes) {
        if (minutes <= 0 || minutes >= 24 * 60) return "";
        int h = minutes / 60, m = minutes % 60;
        return " · " + (h > 0 ? L.f(R.string.time_h_min, h, m) : L.f(R.string.time_min, m));
    }

    private long progAnchorPos = -1, progAnchorAt, progDur, progLastReported = -1;
    private CharSequence progTitle = "";
    private boolean progPlaying;
    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            // solo con il riquadro media visibile: a riquadro nascosto riparte con il prossimo stato media
            if (!progPlaying || progDur <= 0 || mediaPanel == null || mediaPanel.getVisibility() != VISIBLE) return;
            showProgress(Math.min(progDur, progAnchorPos + (SystemClock.uptimeMillis() - progAnchorAt)));
            postDelayed(this, 1000);
        }
    };

    private void showProgress(long positionMs) {
        long pos = Math.max(0, positionMs);
        mProgress.setValue(positionMs >= 0 ? pos / (float) progDur : 0);
        mPos.setText(positionMs >= 0 ? time(pos) : "");
        mDur.setText(time(progDur));
    }

    /** 1.4.3 (punto 1): tema delle feste mostrato da questa home. */
    public int festTheme() {
        return festTheme;
    }

    /** Aggiorna l'orologio (chiamato ogni minuto dall'activity). */
    public void updateClock() {
        if (clockTv == null) return;
        boolean h24 = android.text.format.DateFormat.is24HourFormat(getContext());
        Date now = new Date();
        clockTv.setText(new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", L.locale()).format(now));
        if (sideClock != null) {
            sideClock.setText(clockTv.getText());
            sideDate.setText(longDate(now));
        }
        if (dateTv != null && dateTv.getVisibility() == VISIBLE) dateTv.setText(shortDate(now));
        // 1.4.1 (punto 8): il tema delle feste comincia o finisce (8 dicembre, 7 gennaio, orologio messo a posto)
        if (Festive.current(getContext(), prefs) != festTheme) com.mg4.launcher.MainActivity.rebuildFestive("tema delle feste");
        else wakeSnow();
    }

    /** "Ven 16 ott" nella lingua scelta (giorno e mese abbreviati, senza punti). */
    public static String shortDate(Date d) {
        Locale l = L.locale();
        String day = new SimpleDateFormat("EEE", l).format(d).replace(".", "");
        String mon = new SimpleDateFormat("LLL", l).format(d).replace(".", "");
        String num = new SimpleDateFormat("d", l).format(d);
        day = day.isEmpty() ? day : day.substring(0, 1).toUpperCase(l) + day.substring(1);
        return day + " " + num + " " + mon.toLowerCase(l);
    }

    /** Indicatori in alto a destra: visibili solo se c'è qualcosa da mostrare. */
    public void onConn(com.mg4.launcher.svc.ConnClient.State s) {
        lastConn = s;
        boolean phone = phoneState != com.mg4.launcher.svc.WirelessCharge.HIDDEN;   // 1.3.9: niente interruttore, segue il piatto
        connPhone.setVisibility(phone ? VISIBLE : GONE);
        connBt.setVisibility(s.btOn ? VISIBLE : GONE);
        connBt.setAlpha(s.btConnected ? 1f : 0.4f);
        connWifi.setVisibility(s.wifiConnected ? VISIBLE : GONE);
        connWifi.setAlpha(0.45f + 0.55f * s.wifiLevel / 3f);
        boolean net = s.mobileType >= 0;
        connNet.setVisibility(net ? VISIBLE : GONE);
        connBars.setVisibility(net ? VISIBLE : GONE);
        connNet.setText(s.mobileType >= 2 ? s.mobileType + "G" : "—");
        connBars.setLevel(s.mobileType >= 2 ? s.mobileLevel : 0);
        // margine del primo elemento visibile
        boolean first = true;
        for (View v : new View[]{connPhone, connBt, connWifi, connNet}) {
            if (v.getVisibility() != VISIBLE) continue;
            LayoutParams lp = (LayoutParams) v.getLayoutParams();
            lp.leftMargin = first ? 0 : dp(12);
            v.setLayoutParams(lp);
            first = false;
        }
        connRow.setVisibility(phone || s.btOn || s.wifiConnected || net ? VISIBLE : GONE);
    }

    /** 1.3.9 (punto 3): valore della ricarica wireless (dal servizio dell'auto, sul thread principale). */
    public void onWireless(int v) {
        phoneValue = v;
        phoneState = com.mg4.launcher.svc.WirelessCharge.state(v);
        connPhone.setImageResource(phoneState == com.mg4.launcher.svc.WirelessCharge.WARNING ? R.drawable.ic_phone_warn : R.drawable.ic_phone_charge);
        connPhone.setColorFilter(phoneState == com.mg4.launcher.svc.WirelessCharge.WARNING ? t.warm : t.text);
        connPhone.setClickable(phoneState == com.mg4.launcher.svc.WirelessCharge.WARNING);
        // oggetto estraneo: un messaggio breve una volta per accensione
        if (v == 5 && com.mg4.launcher.svc.WirelessCharge.takeFodToast())
            android.widget.Toast.makeText(getContext(), L.s(R.string.wl_fod), android.widget.Toast.LENGTH_LONG).show();
        if (lastConn != null) onConn(lastConn);
        else {
            connPhone.setVisibility(phoneState != com.mg4.launcher.svc.WirelessCharge.HIDDEN ? VISIBLE : GONE);
            connRow.setVisibility(connPhone.getVisibility());
        }
    }

    /** Motivo dell'avviso (valori 3–7), null se non c'è avviso. */
    static String wirelessReason(int v) {
        switch (v) {
            case 3: return L.s(R.string.wl_over_voltage);
            case 4: return L.s(R.string.wl_low_voltage);
            case 5: return L.s(R.string.wl_fod);
            case 6: return L.s(R.string.wl_over_temp);
            case 7: return L.s(R.string.wl_fault);
            default: return null;
        }
    }

    // =========================================================================================
    // Pannello destro
    // =========================================================================================

    private FrameLayout buildRightPanel(Context c) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.round(t.panel, dp(24)));
        f.setClipToOutline(true);

        mapPanel = buildMapPanel(c);
        mediaPanel = buildMediaPanel(c);
        phonePanel = buildPhonePanel(c);
        f.addView(mapPanel, new FrameLayout.LayoutParams(-1, -1));
        f.addView(mediaPanel, new FrameLayout.LayoutParams(-1, -1));
        f.addView(phonePanel, new FrameLayout.LayoutParams(-1, -1));
        // 2.0.3 (correzione, punto 1): scheda «Consumi», solo se scelta nelle impostazioni
        if (prefs.consumptionChart() == Prefs.CHART_TAB) {
            FrameLayout cp = new FrameLayout(c);
            cp.setPadding(dp(32), tp(SRC_H) + dp(36), dp(24), tp(TABS_H) + dp(40));
            cp.addView(new ConsumptionChart(c, t, false, true), new FrameLayout.LayoutParams(-1, -1));
            cp.setVisibility(GONE);
            chartPanel = cp;
            f.addView(cp, new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout tabs = Ui.row(c);
        tabs.setBackground(Ui.round(t.overlay, dp(16)));
        tabs.setPadding(dp(6), dp(6), dp(6), dp(6));
        tabMap = addTab(c, tabs, L.s(R.string.tab_map), TAB_MAP);
        tabMedia = addTab(c, tabs, L.s(R.string.tab_media), TAB_MEDIA);
        tabPhone = addTab(c, tabs, "CarPlay", TAB_PHONE);
        // 0.9.6: un solo tocco apre CarPlay / Android Auto (prima il primo tocco mostrava solo la scheda)
        // 1.0.4 (punto E5): CarPlay / Android Auto non sono più una scheda: compaiono nella barra in basso a destra
        // con l'icona originale. La terza scheda resta solo per l'app scelta nelle impostazioni (issue #23).
        tabPhone.setVisibility(GONE);
        if (chartPanel != null) tabChart = addTab(c, tabs, L.s(R.string.tab_consumption), TAB_CHART);   // dopo Telefono, che resta dov'è
        // 1.0.2 (issue #23): il pulsante accanto a Mappa/Media si sceglie nelle impostazioni.
        // 1.2.0 (issue #53): diventano da 0 a 3 app rapide. Un'app tolta o che non si apre si salta.
        topMode = 2;
        java.util.List<String> quick = prefs.quickApps();
        int quickWant = Math.min(prefs.quickCount(), quick.size());
        StringBuilder ql = new StringBuilder();
        int shownQuick = 0;
        for (int i = 0; i < quickWant; i++) {
            String pkg = quick.get(i);
            boolean ok = Cam360.installed(c, pkg) && Cam360.launchable(c, pkg);
            if (ql.length() > 0) ql.append(", ");
            ql.append(pkg).append(ok ? "" : " (non apribile: saltata)");
            if (!ok) continue;
            String label = Cam360.label(c, pkg);
            TextView qt = addTab(c, tabs, label, -1);
            qt.setSingleLine(true);
            qt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            qt.setMaxWidth(tp(220));
            qt.setContentDescription(label);
            qt.setOnClickListener(v -> openQuickApp(pkg));
            styleTab(qt, false);
            shownQuick++;
        }
        String qlog = "mostrate " + shownQuick + " di " + quickWant + " scelte" + (ql.length() > 0 ? " · " + ql : "");
        if (!qlog.equals(lastQuickLog)) {
            lastQuickLog = qlog;
            com.mg4.launcher.svc.Diag.put("home.appRapide", qlog);
        }
        // indicatori Bluetooth / Wi-Fi / 4G in alto a destra, alti come i pulsanti delle sorgenti
        LinearLayout topRight = Ui.row(c);
        topRight.setGravity(Gravity.CENTER_VERTICAL);
        connRow = Ui.row(c);
        connRow.setGravity(Gravity.CENTER_VERTICAL);
        connRow.setPadding(dp(14), 0, dp(14), 0);
        connRow.setBackground(Ui.round(t.overlay, dp(16)));
        // 1.3.8 (punto 4A): telefono in ricarica wireless (opzione spenta di serie); con un avviso il tocco dice il motivo
        connPhone = Ui.icon(c, R.drawable.ic_phone_charge, t.text, 22);   // 1.3.9: stessa misura di Bluetooth
        connPhone.setVisibility(GONE);
        connPhone.setContentDescription(L.s(R.string.wl_icon_desc));
        connPhone.setOnClickListener(v -> {
            String why = wirelessReason(phoneValue);
            if (why != null) android.widget.Toast.makeText(getContext(), why, android.widget.Toast.LENGTH_LONG).show();
        });
        connRow.addView(connPhone, new LayoutParams(dp(22), dp(22)));
        connBt = Ui.icon(c, R.drawable.ic_bluetooth, t.text, 22);
        connRow.addView(connBt, Ui.margins(new LayoutParams(dp(22), dp(22)), dp(12), 0, 0, 0));
        connWifi = Ui.icon(c, R.drawable.ic_wifi, t.text, 24);
        connRow.addView(connWifi, Ui.margins(new LayoutParams(dp(24), dp(24)), dp(12), 0, 0, 0));
        connNet = Ui.text(c, "4G", 14, t.text, Ui.MEDIUM);
        connRow.addView(connNet, Ui.margins(new LayoutParams(-2, -2), dp(12), 0, 0, 0));
        connBars = new Bars.Signal(c);
        connBars.setColors(t.text, t.track);
        connRow.addView(connBars, Ui.margins(new LayoutParams(dp(22), dp(18)), dp(5), 0, 0, dp(2)));
        connRow.setVisibility(GONE);
        // 1.4.1 (punto 8g): «Buone feste» nella fascia in alto a destra; 1.4.2: auguri e simbolo del tema
        if (festive) {
            LinearLayout greet = Ui.row(c);
            greet.setGravity(Gravity.CENTER_VERTICAL);
            int gc = Festive.accent(festTheme, t.day);
            greet.addView(Festive.symbol(c, festTheme, gc), new LayoutParams(dp(22), dp(22)));
            greet.addView(Ui.oneLine(Ui.text(c, Festive.greeting(festTheme), 22, gc, Ui.MEDIUM)),
                    Ui.margins(new LayoutParams(-2, -2), dp(10), 0, 0, 0));
            topRight.addView(greet, Ui.margins(new LayoutParams(-2, tp(SRC_H)), 0, 0, dp(28), 0));
        }
        topRight.addView(connRow, new LayoutParams(-2, tp(SRC_H)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        lp.setMargins(0, dp(20), dp(20), 0);
        f.addView(topRight, lp);
        // 1.0.4 (punto E2): Mappa/Media scende in basso a sinistra, sulla riga dei preferiti e prima di loro. Sta sopra
        // a tutti i riquadri (Mappa e Media) sempre nello stesso punto: centrato sulla riga dei preferiti (alta FAV_H).
        // L'ordine in alto della 1.0.3 non serve più (in alto restano solo le sorgenti) e l'opzione è stata tolta.
        int inset = rhd && sysIndicator ? dp(SYSTEM_LIGHT_INSET) : 0;
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        tl.setMargins(dp(28) + inset, 0, 0, tabsBottom());
        f.addView(tabs, tl);
        tabsBox = tabs;
        // 1.3.4 (issue #59): con un'app o Android Auto/CarPlay nel riquadro mappe la fila Mappa/Media si nasconde dopo
        // 3 s e resta una piccola linguetta sul bordo: un tocco la fa ricomparire (prima copriva la parte sinistra)
        TextView handle = Ui.text(c, "›", 26, t.text, Ui.MEDIUM);
        handle.setGravity(Gravity.CENTER);
        handle.setBackground(Ui.pressable(c, t.overlay, 16, t));
        handle.setClickable(true);
        handle.setContentDescription(L.s(R.string.tab_map));
        handle.setOnClickListener(v -> showTabsFor3s());
        handle.setVisibility(GONE);
        // piccola (30×40) e in fondo al pannello: con Android Auto/CarPlay sta nella banda sotto, senza coprire l'app
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(dp(30), dp(40), Gravity.BOTTOM | Gravity.START);
        hl.setMargins(inset, 0, 0, dp(2));
        f.addView(handle, hl);
        tabsHandle = handle;
        // i preferiti partono subito dopo Mappa/Media
        tabs.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            if (favBottom == null || r - l == or - ol) return;
            android.view.ViewGroup.MarginLayoutParams fl = (android.view.ViewGroup.MarginLayoutParams) favScroll.getLayoutParams();
            int want = inset + (r - l) + dp(16);
            if (fl.leftMargin != want) {
                fl.leftMargin = want;
                favScroll.setLayoutParams(fl);
            }
        });
        // Mappa: titolo, ricerca e arrivo restano sopra la riga di Mappa/Media
        int above = tabsBottom() + tp(TABS_H) + dp(12);
        navIdle.setPadding(navIdle.getPaddingLeft(), navIdle.getPaddingTop(), navIdle.getPaddingRight(), above);
        FrameLayout.LayoutParams el = (FrameLayout.LayoutParams) navEta.getLayoutParams();
        el.bottomMargin = above;
        navEta.setLayoutParams(el);
        topRightBox = topRight;
        topRight.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            if (l != ol || r != or) fitSources();
        });
        return f;
    }

    private void openQuickApp(String pkg) {
        com.mg4.launcher.svc.Diag.put("home.appRapide", "aperta " + pkg);
        host.launch(pkg, null);
    }

    private TextView addTab(Context c, LinearLayout parent, String label, int which) {
        TextView tv = Ui.text(c, label, ts(18), t.sub, Ui.MEDIUM);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(tp(22), 0, tp(22), 0);
        tv.setMinHeight(tp(TABS_H - 12));
        tv.setClickable(true);
        tv.setOnClickListener(v -> selectTab(which, true));
        parent.addView(tv, Ui.margins(Ui.lp(-2, tp(TABS_H - 12)), which == 0 ? 0 : dp(6), 0, 0, 0));
        return tv;
    }

    private void selectTab(int which, boolean byUser) {
        tab = which;
        if (byUser) userPickedTab = true;
        mapPanel.setVisibility(which == TAB_MAP ? VISIBLE : GONE);
        mediaPanel.setVisibility(which == TAB_MEDIA ? VISIBLE : GONE);
        phonePanel.setVisibility(which == TAB_PHONE ? VISIBLE : GONE);
        if (chartPanel != null) chartPanel.setVisibility(which == TAB_CHART ? VISIBLE : GONE);
        if (tabChart != null) styleTab(tabChart, which == TAB_CHART);
        if (byUser) chartTabPicked = which == TAB_CHART;
        styleTab(tabMap, which == TAB_MAP);
        styleTab(tabMedia, which == TAB_MEDIA);
        styleTab(tabPhone, which == TAB_PHONE);
        updateAaSource(media.last());
        updateAaWindow(media.last());   // 1.1.0: AA nel riquadro solo con il pannello mappe visibile
        updateTabsAutoHide();   // 1.3.4
        updateBarMusic();   // 2.0.3 (punto 7)
        updateRadioShown();
    }

    /** 2.0.3 (correzione 2b): dice a MediaClient se la radio si vede davvero (home a schermo, pannello Media o mini player). */
    private void updateRadioShown() {
        if (media == null) return;
        boolean onScreen = getWindowVisibility() == VISIBLE;
        boolean panel = tab == TAB_MEDIA && mediaPanel != null && mediaPanel.getVisibility() == VISIBLE;
        boolean bar = miniView != null && miniView.getVisibility() == VISIBLE;
        media.setRadioShown(onScreen && (panel || bar));
    }

    private void styleTab(TextView tv, boolean on) {
        tv.setBackground(on ? Ui.round(t.text, dp(12)) : Ui.pressable(getContext(), 0, 12, t));
        tv.setTextColor(on ? t.panel : t.sub);
    }

    // ---- mappa -------------------------------------------------------------------------------

    private View buildMapPanel(Context c) {
        FrameLayout f = new FrameLayout(c);
        mapFrame = f;
        aaTile = null;
        tileStrip = null;   // 1.4.1
        mapWin = null;   // 1.3.4
        tabsHidden = false;
        Bars.MapDecor decor = new Bars.MapDecor(c);
        decor.setColors(t.map, t.road, t.roadMinor);
        f.addView(decor, new FrameLayout.LayoutParams(-1, -1));

        // velo sfumato da sinistra: il testo resta leggibile sopra la mappa decorativa
        View veil = new View(c);
        veil.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{withAlpha(t.panel, 0xF2), withAlpha(t.panel, 0xC8), withAlpha(t.panel, 0x00)}));
        f.addView(veil, new FrameLayout.LayoutParams(dp(820), -1));

        // nessuna guida: titolo, barra di ricerca, Casa / Lavoro, "Apri con"
        navIdle = Ui.column(c);
        navIdle.setGravity(Gravity.CENTER_VERTICAL);
        navIdle.setPadding(dp(48), dp(30), dp(40), dp(28));

        TextView q = Ui.text(c, L.s(R.string.where_to), 44, t.text, Ui.MEDIUM);
        q.setLetterSpacing(-0.01f);
        navIdle.addView(q);
        navDefaultTv = Ui.oneLine(Ui.text(c, "", 18, t.sub, Ui.REGULAR));
        navIdle.addView(navDefaultTv, Ui.margins(new LayoutParams(-2, -2), 0, dp(6), 0, 0));

        LinearLayout search = Ui.row(c);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setPadding(dp(26), 0, dp(12), 0);
        search.setBackground(Ui.pressable(c, t.chip, 38, t));
        search.setClickable(true);
        search.setContentDescription(L.s(R.string.search_destination));
        search.setOnClickListener(v -> host.launchNavigator());
        search.addView(Ui.icon(c, R.drawable.ic_search, t.sub, 28), new LayoutParams(tp(28), tp(28)));
        search.addView(Ui.oneLine(Ui.text(c, L.s(R.string.search_destination), ts(22), t.sub, Ui.REGULAR)),
                Ui.margins(Ui.lpWeight(0, -2, 1), dp(16), 0, dp(12), 0));
        FrameLayout go = new FrameLayout(c);
        go.setBackground(Ui.round(t.accent, tp(26)));
        go.addView(Ui.icon(c, R.drawable.ic_nav, t.onAccent, 26), new FrameLayout.LayoutParams(tp(26), tp(26), Gravity.CENTER));
        search.addView(go, new LayoutParams(tp(52), tp(52)));
        navIdle.addView(search, Ui.margins(new LayoutParams(dp(640), tp(76)), 0, dp(22), 0, 0));

        navPlaces = Ui.row(c);
        navHomeBtn = placeTile(c, R.drawable.ic_home, L.s(R.string.home_place), v -> nav.goHome());
        navOfficeBtn = placeTile(c, R.drawable.ic_work, L.s(R.string.work_place), v -> nav.goOffice());
        navPlaces.addView(navHomeBtn, Ui.margins(new LayoutParams(dp(312), tp(88)), 0, 0, dp(16), 0));
        navPlaces.addView(navOfficeBtn, new LayoutParams(dp(312), tp(88)));
        navIdle.addView(navPlaces, Ui.margins(new LayoutParams(-2, -2), 0, dp(16), 0, 0));

        // apri con: MG / telefono (CarPlay, Android Auto) / navigatori installati (Waze, Google Maps...)
        navWithBox = Ui.column(c);
        LinearLayout wl = Ui.row(c);
        wl.setGravity(Gravity.BOTTOM);
        TextView wt = Ui.text(c, L.s(R.string.open_with).toUpperCase(L.locale()), 13, t.sub, Ui.MEDIUM);
        wt.setLetterSpacing(0.08f);
        wl.addView(wt);
        wl.addView(Ui.oneLine(Ui.text(c, "· " + L.s(R.string.open_with_hint), 13, t.sub, Ui.REGULAR)),
                Ui.margins(new LayoutParams(-2, -2), dp(8), 0, 0, 0));
        navWithBox.addView(wl);
        navWith = Ui.row(c);
        navWithBox.addView(navWith, Ui.margins(new LayoutParams(-2, -2), -dp(5), dp(8), 0, 0));
        navIdle.addView(navWithBox, Ui.margins(new LayoutParams(-2, -2), 0, dp(22), 0, 0));
        buildNavWith(c, false);
        f.addView(navIdle, new FrameLayout.LayoutParams(-1, -1));

        // guida in corso (1.0.5, proposta di sommistica, PR #31): riquadro al centro in verticale, a sinistra del pannello,
        // largo al massimo 500 dp × dimensione comandi; icona della manovra 76, distanza 30 sp, istruzione 26 sp, via 18 sp
        // (tutto × dimensione comandi). Con la guida a destra e la spia di sistema resta lo spazio della spia.
        navCard = Ui.column(c);
        navCard.setBackground(Ui.round(t.overlay, dp(18)));
        navCard.setPadding(dp(22), dp(16), dp(26), dp(16));
        LinearLayout maneuverRow = Ui.row(c);
        maneuverRow.setGravity(Gravity.CENTER_VERTICAL);
        navManeuverIcon = Ui.icon(c, R.drawable.ic_turn, t.text, 76);
        maneuverRow.addView(navManeuverIcon, new LayoutParams(tp(76), tp(76)));
        LinearLayout txt = Ui.column(c);
        navCardTitle = Ui.oneLine(Ui.text(c, "", ts(30), t.text, Ui.MEDIUM));
        navCardSub = Ui.text(c, "", ts(26), t.text, Ui.REGULAR);
        navCardSub.setMaxLines(2);
        navCardSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        navRoad = Ui.oneLine(Ui.text(c, "", ts(18), t.sub, Ui.REGULAR));
        txt.addView(navCardTitle);
        txt.addView(navCardSub, Ui.margins(new LayoutParams(-1, -2), 0, dp(4), 0, 0));
        txt.addView(navRoad, Ui.margins(new LayoutParams(-1, -2), 0, dp(8), 0, 0));
        maneuverRow.addView(txt, Ui.margins(Ui.lpWeight(0, -2, 1), dp(22), 0, 0, 0));
        navCard.addView(maneuverRow, new LayoutParams(-1, -2));
        // icona non riconosciuta: pulsante per mandare allo sviluppatore il log (solo codice e tipo di istruzione)
        missingIconButton = Ui.text(c, L.s(R.string.nav_missing_send), ts(17), t.onAccent, Ui.MEDIUM);
        missingIconButton.setGravity(Gravity.CENTER_VERTICAL);
        missingIconButton.setBackground(Ui.pressable(c, t.accent, 10, t));
        missingIconButton.setPadding(dp(16), dp(10), dp(16), dp(10));
        missingIconButton.setMinHeight(tp(48));
        missingIconButton.setClickable(true);
        missingIconButton.setVisibility(GONE);
        navCard.addView(missingIconButton, Ui.margins(new LayoutParams(-1, -2), 0, dp(16), 0, 0));
        missingIconStatus = Ui.text(c, "", ts(14), t.sub, Ui.REGULAR);
        missingIconStatus.setVisibility(GONE);
        navCard.addView(missingIconStatus, Ui.margins(new LayoutParams(-1, -2), 0, dp(8), 0, 0));
        navCard.setClickable(true);
        navCard.setOnClickListener(v -> openNavigation());
        int inset = rhd && sysIndicator ? SYSTEM_LIGHT_INSET : 0;
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(Math.round(dp(500) * Ui.K), -2, Gravity.CENTER_VERTICAL | Gravity.START);
        // centro spostato in alto: sotto restano l'arrivo e Mappa/Media (con "Molto grande" il riquadro li toccava)
        cl.setMargins(dp(20 + inset), 0, dp(20), Math.round(dp(70) * Ui.K));
        f.addView(navCard, cl);
        // 1.0.5 (sperimentale): navigatore MG in finestra sopra tutto il pannello, solo da guardare
        // 1.1.0: con Android Auto nel riquadro (Launcher o MG4Link) il navigatore in finestra resta saltato
        if (!aaPanelActive(c) && prefs.mapPanelWindow() && NavWindow.available(c, prefs)) {
            NavWindow[] nw = new NavWindow[1];
            nw[0] = new NavWindow(c, prefs, new NavWindow.Listener() {
                @Override
                public void refused() {
                    post(() -> {
                        if (nw[0].getParent() != null) ((ViewGroup) nw[0].getParent()).removeView(nw[0]);
                        updateTabsAutoHide();   // 1.3.4
                        android.widget.Toast.makeText(getContext(), L.s(R.string.pip_refused), android.widget.Toast.LENGTH_LONG).show();
                    });
                }

                @Override
                public void openFull() {
                    String p = nw[0].pkg();
                    host.launchNavigator(p == null || NavWindow.NAV_PKG.equals(p) ? Prefs.NAV_MG : p);
                }
            });
            f.addView(nw[0], new FrameLayout.LayoutParams(-1, -1));
            mapWin = nw[0];   // 1.3.4: per la linguetta di Mappa/Media
        }
        // patch 1.0.9-aa: mappa Android Auto (MG4Link) come sorgente del pannello mappe (1.1.0: scelta "MG4Link")
        if (prefs.aaMap() && AaTile.available(c)) {
            aaTile = new AaTile(c, t, new AaTile.Listener() {
                @Override
                public void openFull() {
                    media.openProjection();
                }

                @Override
                public void gaveUp() {   // 1.4.4 (punto 4): MG4 Link non risponde: la scheda della musica
                    updateAaSource(media.last());
                    if (tab == TAB_MAP && !userPickedTab) selectTab(TAB_MEDIA, false);
                }
            });
            f.addView(aaTile, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP));
            // 1.4.1 (punto 1, riquadro B): MG4Link riceve la misura della mappa B (larga quanto il pannello, con la forma
            // dello schermo dell'auto) e ci disegna già in quella forma; sotto, la striscia della musica
            tileStrip = newStrip(c, () -> media.openProjection());
            tileStrip.setClickable(true);
            tileStrip.setVisibility(GONE);
            f.addView(tileStrip, new FrameLayout.LayoutParams(-1, 1, Gravity.BOTTOM));
            f.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> layoutTileB(r - l, b - tp));
            updateAaSource(media.last());
        }
        // pannello stretto (guida a destra, comandi grandi): il riquadro non esce dal pannello
        f.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            int w = r - l;
            if (w <= 0 || w == or - ol) return;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) navCard.getLayoutParams();
            int want = Math.min(Math.round(dp(500) * Ui.K), Math.max(dp(200), w - dp(40 + inset)));
            if (lp.width != want) {
                lp.width = want;
                navCard.post(() -> navCard.setLayoutParams(lp));
            }
        });

        navEta = Ui.row(c);
        navEta.setBackground(Ui.round(t.overlay, dp(16)));
        navEta.setPadding(dp(18), dp(12), dp(18), dp(12));
        navEtaArrive = Ui.text(c, "", 18, t.text, Ui.MEDIUM);
        navEtaMin = Ui.text(c, "", 18, t.text, Ui.MEDIUM);
        navEtaKm = Ui.text(c, "", 18, t.text, Ui.MEDIUM);
        navEta.addView(navEtaArrive);
        navEta.addView(navEtaMin, Ui.margins(new LayoutParams(-2, -2), dp(22), 0, 0, 0));
        navEta.addView(navEtaKm, Ui.margins(new LayoutParams(-2, -2), dp(22), 0, 0, 0));
        FrameLayout.LayoutParams el = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        el.setMargins(dp(20), 0, 0, dp(20));
        f.addView(navEta, el);
        navCard.setVisibility(GONE);
        navEta.setVisibility(GONE);

        // non è una mappa in miniatura ma una scorciatoia: lo dice un'etichetta in basso a destra
        f.addView(shortcutHint(c, L.s(R.string.map_shortcut_hint)), hintLp());
        // 1.2.0 (issue SWI69 #2): con un'app nel riquadro nessun elemento del launcher sopra la sua finestra
        // (indicazioni, arrivo, etichetta "scorciatoia"): il riquadro va sopra a tutto
        for (int i = f.getChildCount() - 1; i >= 0; i--) {
            View ch = f.getChildAt(i);
            if (ch instanceof NavWindow || ch instanceof AaTile) {
                ch.bringToFront();
                break;
            }
        }
        if (tileStrip != null) tileStrip.bringToFront();   // 1.4.1: la striscia sopra l'etichetta e l'arrivo
        return f;
    }

    /** Etichetta "scorciatoia": icona + testo su sfondo velato. */
    private View shortcutHint(Context c, String text) {
        LinearLayout h = Ui.row(c);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setBackground(Ui.round(t.overlay, dp(14)));
        h.setPadding(dp(14), dp(8), dp(16), dp(8));
        h.addView(Ui.icon(c, R.drawable.ic_open, t.sub, 18), new LayoutParams(dp(18), dp(18)));
        h.addView(Ui.oneLine(Ui.text(c, text, 15, t.sub, Ui.REGULAR)), Ui.margins(new LayoutParams(-2, -2), dp(10), 0, 0, 0));
        return h;
    }

    private FrameLayout.LayoutParams hintLp() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, dp(20), dp(20));
        return lp;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** Riquadro Casa / Lavoro: icona in un cerchio + nome + "Avvia percorso". */
    private LinearLayout placeTile(Context c, int icon, String label, View.OnClickListener l) {
        LinearLayout tile = Ui.row(c);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(16), 0, dp(18), 0);
        tile.setBackground(Ui.pressable(c, t.chip, 22, t));
        tile.setClickable(true);
        tile.setContentDescription(label);
        tile.setOnClickListener(l);
        FrameLayout ic = new FrameLayout(c);
        ic.setBackground(Ui.round(t.overlay, dp(28)));
        ic.addView(Ui.icon(c, icon, t.text, 26), new FrameLayout.LayoutParams(tp(26), tp(26), Gravity.CENTER));
        tile.addView(ic, new LayoutParams(tp(56), tp(56)));
        LinearLayout tx = Ui.column(c);
        tx.addView(Ui.oneLine(Ui.text(c, label, ts(21), t.text, Ui.MEDIUM)));
        tx.addView(Ui.oneLine(Ui.text(c, L.s(R.string.go_there), ts(15), t.sub, Ui.REGULAR)), Ui.margins(new LayoutParams(-2, -2), 0, dp(2), 0, 0));
        tile.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(16), 0, 0, 0));
        tile.addView(Ui.icon(c, R.drawable.ic_chev_right, t.sub, 22), new LayoutParams(dp(22), dp(22)));
        return tile;
    }

    /** Riga "Apri con": piccoli pulsanti; tieni premuto per renderlo il navigatore predefinito. */
    private void buildNavWith(Context c, boolean phone) {
        navWithPhone = phone;
        navWith.removeAllViews();
        String pref = prefs.navApp();
        addNavChip(c, "MG", Prefs.NAV_MG, pref);
        if (phone) {
            addNavChip(c, media.last().deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay", Prefs.NAV_PHONE, pref);
        }
        String defName = "MG";
        for (com.mg4.launcher.apps.AppCatalog.App a : host.otherNavApps()) {
            addNavChip(c, a.label, a.packageName, pref);
            if (a.packageName.equals(pref)) defName = a.label;
        }
        if (Prefs.NAV_PHONE.equals(pref) || (Prefs.NAV_AUTO.equals(pref) && phone)) {
            defName = media.last().deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay";
        }
        navDefaultTv.setText(L.f(R.string.nav_default, defName));
        navWithBox.setVisibility(navWith.getChildCount() > 1 ? VISIBLE : GONE);
    }

    private void addNavChip(Context c, String label, String value, String pref) {
        boolean def = value.equals(pref) || (Prefs.NAV_AUTO.equals(pref) && value.equals(navWithPhone ? Prefs.NAV_PHONE : Prefs.NAV_MG));
        TextView chip = Ui.text(c, label, ts(16), def ? t.text : t.sub, Ui.MEDIUM);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(tp(18), 0, tp(18), 0);
        chip.setMinHeight(tp(44));
        chip.setBackground(Ui.pressable(c, def ? t.chip : t.overlay, 22, t));
        chip.setClickable(true);
        chip.setOnClickListener(v -> host.launchNavigator(value));
        chip.setOnLongClickListener(v -> {
            prefs.setNavApp(value);
            buildNavWith(getContext(), navWithPhone);
            return true;
        });
        navWith.addView(chip, Ui.margins(Ui.lp(-2, tp(44)), dp(5), 0, dp(5), 0));
        chip.setBackground(Ui.pressable(c, def ? t.text : t.chip, 22, t));
        chip.setTextColor(def ? t.panel : t.text);
    }

    private void openNavigation() {
        MediaClient.State m = media.last();
        if (m.deviceType != 0 && m.tbtActive) {
            media.openProjection();
            media.openRemoteNavigation();
        } else {
            host.launchNavigator();
        }
    }

    public void onNav(NavClient.State n) {
        MediaClient.State m = media.last();
        boolean remote = m.deviceType != 0 && m.tbtActive;
        boolean guiding = n.navigating || remote;
        navHomeBtn.setVisibility(n.connected && n.hasHome ? VISIBLE : GONE);
        navOfficeBtn.setVisibility(n.connected && n.hasOffice ? VISIBLE : GONE);
        navPlaces.setVisibility(n.connected && (n.hasHome || n.hasOffice) ? VISIBLE : GONE);
        navIdle.setVisibility(guiding ? GONE : VISIBLE);
        navCard.setVisibility(guiding ? VISIBLE : GONE);
        navEta.setVisibility(n.navigating && !remote && n.remainSeconds > 0 ? VISIBLE : GONE);
        // 1.0.5: icona della manovra dal codice del navigatore MG (0-39, ManeuverIcons); CarPlay/AA: freccia generica
        int icon = remote ? R.drawable.ic_turn : ManeuverIcons.drawable(n.turnIcon);
        navManeuverIcon.setImageResource(icon);
        boolean missing = n.navigating && !remote && n.turnMeters >= 0 && icon == R.drawable.ic_maneuver_unknown;
        if (missing && !missingIconSending) missingIconStatus.setText(L.f(R.string.nav_missing_code, n.turnIcon));
        missingIconButton.setVisibility(missing ? VISIBLE : GONE);
        missingIconStatus.setVisibility(missing ? VISIBLE : GONE);
        missingIconButton.setEnabled(!missingIconSending);
        missingIconButton.setOnClickListener(v -> {
            if (missingIconSending) return;
            missingIconSending = true;
            missingIconButton.setEnabled(false);
            missingIconStatus.setText(L.f(R.string.nav_missing_sending, n.turnIcon));
            com.mg4.launcher.svc.LogUploader.reportMissingIcon(n.turnIcon, n.turnMeters, n.turnText, r -> {
                missingIconSending = false;
                missingIconButton.setEnabled(true);
                missingIconStatus.setText(L.s(r == com.mg4.launcher.svc.LogUploader.ICON_SENT ? R.string.nav_missing_sent
                        : r == com.mg4.launcher.svc.LogUploader.ICON_QUEUED ? R.string.nav_missing_queued
                        : r == com.mg4.launcher.svc.LogUploader.ICON_RETRY ? R.string.nav_missing_retry
                        : r == com.mg4.launcher.svc.LogUploader.ICON_NOT_CONFIGURED ? R.string.nav_missing_not_configured
                        : R.string.nav_missing_error));
            });
        });
        navRoad.setVisibility(GONE);
        if (remote) {
            navCardTitle.setText(m.tbtDistance.isEmpty() ? (m.deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay") : m.tbtDistance);
            navCardSub.setText(m.tbtRoad.isEmpty() ? L.s(R.string.nav_phone) : m.tbtRoad);
        } else if (n.navigating) {
            if (n.turnMeters >= 0) {
                navCardTitle.setText(km(n.turnMeters));
                navCardSub.setText(!n.turnText.isEmpty() ? n.turnText : !n.road.isEmpty() ? n.road : L.s(R.string.next_maneuver));
                // via sotto l'istruzione (solo a schermo, mai nei log)
                boolean road = !n.turnText.isEmpty() && !n.road.isEmpty() && !n.road.equals(n.turnText);
                navRoad.setText(road ? n.road : "");
                navRoad.setVisibility(road ? VISIBLE : GONE);
            } else {
                navCardTitle.setText(n.road.isEmpty() ? L.s(R.string.navigating) : n.road);
                navCardSub.setText(n.remainMeters > 0 ? L.f(R.string.remaining, km(n.remainMeters)) : L.s(R.string.tap_open_nav));
            }
            if (n.remainSeconds > 0) {
                Date arrive = new Date(System.currentTimeMillis() + n.remainSeconds * 1000L);
                navEtaArrive.setText(L.f(R.string.arrival, new SimpleDateFormat("HH:mm", L.locale()).format(arrive)));
                navEtaMin.setText(Math.max(1, Math.round(n.remainSeconds / 60f)) + " min");
                navEtaKm.setText(n.remainMeters > 0 ? km(n.remainMeters) : "");
            }
        }
        if (sideNavIdle != null) {
            sideNavIdle.setVisibility(guiding ? GONE : VISIBLE);
            sideNavCard.setVisibility(guiding ? VISIBLE : GONE);
            sideNavTitle.setText(navCardTitle.getText());
            sideNavSub.setText(navCardSub.getText());
        }
        // all'avvio di una guida mostra la mappa, a meno che l'utente non abbia scelto un'altra scheda
        if (guiding && !wasNavigating && (!userPickedTab || tab != TAB_PHONE)) selectTab(TAB_MAP, false);
        wasNavigating = guiding;
    }

    /** Distanza del navigatore nell'unità mostrata (1.0.0: anche in miglia). */
    private String km(int meters) {
        return Units.distance(meters, Units.miles(prefs, lastVehicle.distUnit));
    }

    // ---- media -------------------------------------------------------------------------------

    private View buildMediaPanel(Context c) {
        LinearLayout col = Ui.column(c);
        col.setPadding(dp(28), dp(20), dp(20), dp(20));
        mediaCol = col;
        // 2.0.1 (punto 2a, SWI133 #5 punto 2): con la Radio attiva un tocco sul riquadro (fuori dai tasti) apre MG4 Radio,
        // se è installata; senza MG4 Radio resta com'era (nessuna azione). Mai stazione o sorgente cambiate da qui.
        col.setOnClickListener(v -> tapRadioPanel("riquadro"));
        col.setClickable(false);   // toccabile solo con la Radio attiva (onMedia)

        // sorgenti: un pulsante per ciascuna (Radio, USB, Bluetooth, Online, + CarPlay/Android Auto se collegato)
        // 1.0.4 (punto E4): pulsanti più grandi (+15%), ognuno con il suo fondo e un bordo leggero; niente riquadro comune
        srcRow = Ui.row(c);
        // guida a destra con la spia luci: la riga sorgenti parte più a destra (spazio di oggi, SYSTEM_LIGHT_INSET)
        col.addView(srcRow, Ui.margins(new LayoutParams(-2, tp(SRC_H)), rhd && sysIndicator ? dp(SYSTEM_LIGHT_INSET) : 0, 0, 0, 0));
        srcRow.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            alignBand();
            if (r - l != or - ol) fitSources();
        });

        // sotto-opzioni della sorgente (oggi FM/DAB della Radio), sotto il pulsante Radio e allineate al suo bordo
        // sinistro. 1.0.4: tolta la linea a "L" che collegava il pulsante alle bande. Visibile solo con la Radio attiva.
        bandBox = Ui.row(c);
        bandBox.setGravity(Gravity.CENTER_VERTICAL);
        // 1.0.4 (punto E1): FM/DAB torna sotto il pulsante Radio (come nella 1.0.2), con la misura della 1.0.3
        bandBox.setVisibility(GONE);

        // corpo: a sinistra copertina + comandi + preferiti, a destra (solo radio) l'elenco delle stazioni trovate
        LinearLayout body = Ui.row(c);
        mediaBody = body;
        col.addView(body, Ui.margins(Ui.lpWeight(-1, 0, 1), 0, dp(10), 0, 0));
        LinearLayout left = Ui.column(c);
        body.addView(left, Ui.lpWeight(0, -1, 1));
        // 1.0.4: FM/DAB sta in cima alla colonna di sinistra, così l'elenco delle stazioni a destra parte alla sua
        // stessa altezza (subito sotto le sorgenti) e riempie lo spazio che prima restava vuoto
        left.addView(bandBox, Ui.margins(new LayoutParams(-2, tp(BAND_H) + dp(Ui.K > 1.2f ? 2 : 8)), 0, 0, 0, 0));

        LinearLayout main = Ui.row(c);
        main.setGravity(Gravity.CENTER_VERTICAL);
        left.addView(main, Ui.margins(Ui.lpWeight(-1, 0, 1), dp(8), dp(Ui.K > 1.2f ? 0 : 4), 0, 0));

        FrameLayout art = new FrameLayout(c);
        art.setBackground(Ui.pressable(c, t.chip, 26, t));
        art.setClipToOutline(true);
        art.setClickable(true);
        art.setContentDescription(L.s(R.string.open_source_app));
        art.setOnClickListener(v -> {
            if (!tapRadioPanel("copertina")) openCurrentSourceApp();
        });
        artIcon = Ui.icon(c, R.drawable.ic_music, t.sub, 84);
        art.addView(artIcon, new FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER));
        artLogo = new ImageView(c);
        artLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artLogo.setPadding(dp(20), dp(20), dp(20), dp(20));
        art.addView(artLogo, new FrameLayout.LayoutParams(-1, -1));
        // 1.0.2: copertina del brano (Bluetooth), se il telefono la manda
        artCover = new ImageView(c);
        artCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artCover.setVisibility(GONE);
        art.addView(artCover, new FrameLayout.LayoutParams(-1, -1));
        artRadio = Ui.column(c);
        artRadio.setGravity(Gravity.CENTER);
        artBand = Ui.text(c, "FM", 20, t.sub, Ui.MEDIUM);
        artBand.setLetterSpacing(0.12f);
        artBand.setGravity(Gravity.CENTER);
        artFreq = Ui.oneLine(Ui.text(c, "", 54, t.text, Ui.LIGHT));
        artFreq.setGravity(Gravity.CENTER);
        artUnit = Ui.oneLine(Ui.text(c, "MHz", 19, t.sub, Ui.REGULAR));
        artUnit.setGravity(Gravity.CENTER);
        artRadio.addView(artBand, new LayoutParams(-1, -2));
        artRadio.addView(artFreq, Ui.margins(new LayoutParams(-1, -2), 0, dp(2), 0, dp(2)));
        artRadio.addView(artUnit, new LayoutParams(-1, -2));
        artRadio.setPadding(dp(12), 0, dp(12), 0);
        art.addView(artRadio, new FrameLayout.LayoutParams(-1, -1));
        // con i comandi più grandi la copertina si restringe un po' per lasciare spazio ai pulsanti
        int artSize = dp(Ui.K > 1.2f ? 160 : Math.round(208 - 110 * (Ui.K - 1)));   // 1.0.4: in "Molto grande" 160, entra senza tagli
        // 2.0.3 (punto 5B): con il grafico nel pannello Media copertina e spazi più piccoli, così i comandi restano interi
        final boolean chartMedia = prefs.consumptionChart() == Prefs.CHART_MEDIA;
        if (chartMedia) artSize = Math.min(artSize, dp(150));
        main.addView(art, new LayoutParams(artSize, artSize));

        LinearLayout info = Ui.column(c);
        main.addView(info, Ui.margins(Ui.lpWeight(0, -2, 1), dp(28), 0, 0, 0));

        mMeta = Ui.oneLine(Ui.text(c, "", 17, t.sub, Ui.MEDIUM));
        mMeta.setLetterSpacing(0.06f);
        info.addView(mMeta, new LayoutParams(-1, -2));
        // 1.0.6 (issue SWI69 #2): +20% (40 → 48), sempre × dimensione (fino a "Grande"); al massimo 2 righe
        mTitle = Ui.text(c, "", 48 * Math.min(Ui.K, 1.15f), t.text, Ui.MEDIUM);
        mTitle.setMaxLines(chartMedia ? 1 : 2);
        mTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mTitle.setLineSpacing(0, 0.92f);
        info.addView(mTitle, Ui.margins(new LayoutParams(-1, -2), 0, dp(4), 0, 0));
        // 1.0.8 (issue #47): artista e album più grandi (21 → 26), si leggono meglio da lontano
        mSub = Ui.oneLine(Ui.text(c, "", 26, t.sub, Ui.REGULAR));
        info.addView(mSub, Ui.margins(new LayoutParams(-1, -2), 0, dp(4), 0, 0));

        progressRow = Ui.column(c);
        mProgress = new Bars.Progress(c);
        mProgress.setColors(t.track, t.text);
        progressRow.addView(mProgress, new LayoutParams(-1, dp(6)));
        LinearLayout times = Ui.row(c);
        mPos = Ui.text(c, "", 16, t.sub, Ui.REGULAR);
        mDur = Ui.text(c, "", 16, t.sub, Ui.REGULAR);
        times.addView(mPos);
        times.addView(Ui.spacer(c));
        times.addView(mDur);
        progressRow.addView(times, Ui.margins(new LayoutParams(-1, -2), 0, dp(8), 0, 0));
        info.addView(progressRow, Ui.margins(new LayoutParams(-1, -2), 0, dp(chartMedia ? 10 : 16), 0, 0));

        // comandi grandi + banda FM/DAB subito accanto. 1.0.3: la banda torna qui (nella 1.0.2 era sotto la riga delle
        // sorgenti), più grande di prima: alta come i pulsanti avanti/indietro, scritte più grandi
        LinearLayout ctr = Ui.row(c);
        ctr.setGravity(Gravity.CENTER_VERTICAL);
        // 1.0.4: in "Molto grande" questi tasti restano grandi come in "Grande": in altezza non c'è spazio per di più
        // (prima il tasto play usciva tagliato sopra e sotto)
        float cf = Math.min(Ui.K, 1.15f) / Ui.K;
        int prevSz = Math.round(64 * cf), playSz = Math.round(84 * cf);
        ctr.addView(holdSeek(Ui.iconButton(c, t, R.drawable.ic_prev, t.text, t.chip, prevSz, Math.round(28 * cf), 32 * cf, L.s(R.string.previous), v -> media.skip(false)), false));
        FrameLayout play = Ui.iconButton(c, t, R.drawable.ic_pause, t.panel, t.text, playSz, Math.round(36 * cf), 42 * cf, L.s(R.string.play_pause), v -> media.playPause());
        playIcon = (ImageView) play.getChildAt(0);
        if (festive) play.setForeground(Festive.ring(c, 999, Festive.accent(festTheme, t.day)));   // 1.4.1 (punto 8f), 1.4.2: colore del tema
        int gap = dp(Ui.K > 1 ? 14 : 20);
        ctr.addView(play, Ui.margins(Ui.lp(tp(playSz), tp(playSz)), gap, 0, gap, 0));
        ctr.addView(holdSeek(Ui.iconButton(c, t, R.drawable.ic_next, t.text, t.chip, prevSz, Math.round(28 * cf), 32 * cf, L.s(R.string.next), v -> media.skip(true)), true));
        bandRow = Ui.row(c);
        bandRow.setBackground(Ui.round(t.chip, dp(18)));
        bandRow.setPadding(dp(6), dp(6), dp(6), dp(6));
        bandChips = new TextView[2];
        String[] bands = {"FM", "DAB"};
        int[] bandIds = {MediaClient.BAND_FM, MediaClient.BAND_DAB};
        for (int i = 0; i < 2; i++) {
            final int band = bandIds[i];
            TextView b = Ui.text(c, bands[i], ts(22), t.sub, Ui.MEDIUM);
            b.setGravity(Gravity.CENTER);
            b.setMinWidth(tp(80));
            b.setPadding(tp(18), 0, tp(18), 0);
            b.setClickable(true);
            b.setContentDescription(L.s(R.string.src_radio) + " " + bands[i]);
            b.setOnClickListener(v -> {
                pendingBand = band;
                pendingBandUntil = SystemClock.uptimeMillis() + 4000;
                styleBands(band);
                media.switchBand(band);
            });
            bandRow.addView(b, Ui.margins(Ui.lp(-2, tp(60)), i == 0 ? 0 : dp(4), 0, 0, 0));
            bandChips[i] = b;
        }
        bandBox.addView(bandRow, Ui.lp(-2, tp(BAND_H)));
        info.addView(ctr, Ui.margins(new LayoutParams(-1, -2), 0, dp(chartMedia ? 10 : 20), 0, 0));
        // 1.0.6: titolo più grande, ma i comandi non si tagliano mai: se la riga dei comandi non ci sta, prima il titolo
        // passa a una riga sola, poi rimpicciolisce a passi di 2 sp
        final int playPx = tp(playSz);
        info.addOnLayoutChangeListener((v, l, tt, r, b, ol, ot, or, ob) -> {
            if (ctr.getHeight() + 1 >= playPx || ctr.getHeight() == 0) return;
            float min = 30 * Math.min(Ui.K, 1.15f);   // anche sotto la misura di prima, se serve: i comandi vengono prima
            if (mTitle.getMaxLines() > 1) mTitle.setMaxLines(1);
            else if (mTitle.getTextSize() / getResources().getDisplayMetrics().scaledDensity > min + 0.5f)
                mTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Math.max(min,
                        mTitle.getTextSize() / getResources().getDisplayMetrics().scaledDensity - 2));
            else return;
            mTitle.post(mTitle::requestLayout);
        });

        // preferiti radio con i loghi (FM e DAB)
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(OVER_SCROLL_NEVER);
        favRow = Ui.row(c);
        favRow.setGravity(Gravity.CENTER_VERTICAL);
        favRow.setMinimumHeight(tp(FAV_H));   // 1.0.4: tessere (o l'invito senza preferiti) centrate sulla riga
        hs.addView(favRow);
        favScroll = hs;
        // 2.0.1 (punto 2b, SWI133 #5 punto 4): il Pager (home ↔ app) si prendeva lo scorrimento orizzontale prima della
        // riga. Se ci sono preferiti da scorrere, al primo contatto il Pager non deve intromettersi. Il tocco su una
        // stazione parte solo se il dito non scorre (la HorizontalScrollView annulla il tocco quando inizia a scorrere).
        hs.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN
                    && (v.canScrollHorizontally(1) || v.canScrollHorizontally(-1)) && v.getParent() != null) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            return false;
        });
        // 1.0.4 (punto E2): riga in basso alta FAV_H, sempre presente: a sinistra c'è Mappa/Media (sopra, in
        // sovrimpressione), poi i preferiti della radio. Con le altre sorgenti resta solo Mappa/Media.
        FrameLayout bottom = new FrameLayout(c);
        bottom.addView(hs, new FrameLayout.LayoutParams(-1, -1));
        favBottom = bottom;
        // 2.0.3 (punto 5B): grafico dei consumi nel pannello Media, sotto le informazioni della musica, senza toglierle
        if (chartMedia) {
            left.addView(new ConsumptionChart(c, t, false), Ui.margins(new LayoutParams(-1, tp(104)), dp(8), dp(4), 0, 0));
        }
        left.addView(bottom, Ui.margins(new LayoutParams(-1, tp(FAV_H)), 0, dp(10), 0, 0));

        // elenco delle stazioni trovate dalla radio (banda attuale)
        stationPanel = Ui.column(c);
        stationPanel.setBackground(Ui.round(t.overlay, dp(20)));
        stationPanel.setPadding(dp(8), dp(14), dp(8), dp(8));
        LinearLayout sh = Ui.row(c);
        sh.setGravity(Gravity.CENTER_VERTICAL);
        sh.setPadding(dp(12), 0, dp(10), dp(6));
        stationTitle = Ui.text(c, "", ts(15), t.sub, Ui.MEDIUM);
        stationTitle.setLetterSpacing(0.08f);
        sh.addView(stationTitle, Ui.lpWeight(0, -2, 1));
        stationCount = Ui.text(c, "", ts(15), t.sub, Ui.REGULAR);
        sh.addView(stationCount);
        stationPanel.addView(sh, new LayoutParams(-1, -2));
        android.widget.ScrollView ss = new android.widget.ScrollView(c);
        ss.setVerticalScrollBarEnabled(false);
        ss.setOverScrollMode(OVER_SCROLL_NEVER);
        // 1.3.7: si segna quando il dito è sull'elenco (l'elenco non si rifà sotto il dito)
        ss.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) {
                stationTouching = true;
                stationTouchAt = SystemClock.uptimeMillis();
            } else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                stationTouching = false;
                if (pendingStations != null) post(stationRetry);
            }
            return false;
        });
        stationList = Ui.column(c);
        ss.addView(stationList, new FrameLayout.LayoutParams(-1, -2));
        stationScroll = ss;
        stationPanel.addView(ss, Ui.lpWeight(-1, 0, 1));
        stationHead = sh;
        // 1.0.4: solo righe intere (prima in "Molto grande" l'ultima era tagliata a metà)
        stationPanel.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            if (b - tp != ob - ot) fitStationRows();
        });
        stationEmpty = Ui.column(c);
        stationEmpty.setGravity(Gravity.CENTER);
        stationEmpty.setPadding(dp(18), 0, dp(18), 0);
        TextView et = Ui.text(c, L.s(R.string.stations_empty), 16, t.sub, Ui.REGULAR);
        et.setGravity(Gravity.CENTER);
        stationEmpty.addView(et);
        TextView eb = Ui.text(c, L.s(R.string.open_radio_app), ts(17), t.text, Ui.MEDIUM);
        eb.setGravity(Gravity.CENTER);
        eb.setPadding(tp(22), 0, tp(22), 0);
        eb.setBackground(Ui.pressable(c, t.chip, 14, t));
        eb.setClickable(true);
        eb.setOnClickListener(v -> host.launch("com.saicmotor.hmi.radio", "com.saicmotor.hmi.radio.app.RadioHomeActivity"));
        stationEmpty.addView(eb, Ui.margins(new LayoutParams(-2, tp(52)), 0, dp(16), 0, 0));
        stationPanel.addView(stationEmpty, Ui.lpWeight(-1, 0, 1));
        // 1.0.4: la colonna cresce con la dimensione scelta (stesso fattore del testo), così il centro non resta vuoto
        body.addView(stationPanel, Ui.margins(new LayoutParams(dp(STATION_W * Ui.K), -1), dp(18), 0, 0, 0));
        return col;
    }

    private void styleBands(int band) {
        int sel = band == MediaClient.BAND_DAB ? 1 : band == MediaClient.BAND_FM ? 0 : -1;
        for (int i = 0; i < bandChips.length; i++) {
            bandChips[i].setBackground(i == sel ? Ui.round(t.text, dp(14)) : Ui.pressable(getContext(), 0, 14, t));
            bandChips[i].setTextColor(i == sel ? t.panel : t.sub);
        }
    }

    /** 1.0.8: nome dell'app che suona (sorgente "App in riproduzione"), aggiornato a ogni stato media. */
    private static String appLabel = "";

    private static String sourceLabel(int src) {
        switch (src) {
            case MediaClient.SRC_RADIO: return L.s(R.string.src_radio);
            case MediaClient.SRC_USB: return "USB";
            case MediaClient.SRC_BT: return "Bluetooth";
            case MediaClient.SRC_ONLINE: return L.s(R.string.src_online);
            case MediaClient.SRC_CARPLAY: return "CarPlay";
            case MediaClient.SRC_AAUTO: return "Android Auto";
            case MediaClient.SRC_APP: return appLabel.isEmpty() ? L.s(R.string.src_app) : appLabel;
            default: return L.s(R.string.media_generic);
        }
    }

    /** Pulsanti delle sorgenti: si ricreano solo se cambia l'elenco, poi si aggiorna l'evidenziazione. */
    private void showSources(MediaClient.State m) {
        Context c = getContext();
        // 1.0.4 (issue #28): solo le sorgenti scelte nelle impostazioni. CarPlay/Android Auto non stanno qui: hanno la
        // loro icona originale nella barra in basso.
        java.util.List<Integer> shownSrc = new java.util.ArrayList<>();
        for (int src : m.sources) if (!isProjection(src) && prefs.sourceShown(src)) shownSrc.add(src);
        if (shownSrc.isEmpty()) for (int src : m.sources) if (!isProjection(src)) shownSrc.add(src);
        // 1.0.6 (issue #28): CarPlay / Android Auto anche tra le sorgenti, SOLO con il telefono collegato (stessa
        // rilevazione AllGo della barra), con l'icona originale dell'app AllGo
        if (m.deviceType != 0) shownSrc.add(m.deviceType == MediaClient.DEV_AAUTO ? MediaClient.SRC_AAUTO : MediaClient.SRC_CARPLAY);
        StringBuilder sig = new StringBuilder();
        for (int src : shownSrc) sig.append(src).append(',');
        if (!sig.toString().equals(srcSignature)) {
            srcSignature = sig.toString();
            srcRow.removeAllViews();
            // si parte sempre con scritte e spazi normali; fitSources() stringe gli spazi se non c'è posto
            srcCompact = false;
            srcFit = 0;
            boolean compact = false;
            for (int i = 0; i < shownSrc.size(); i++) {
                final int src = shownSrc.get(i);
                TextView b = Ui.text(c, sourceLabel(src), ts(19.5f), t.sub, Ui.MEDIUM);
                b.setGravity(Gravity.CENTER_VERTICAL);
                b.setPadding(tp(compact ? 16 : 20), 0, tp(compact ? 18 : 24), 0);
                b.setCompoundDrawablePadding(dp(11));
                b.setClickable(true);
                b.setTag(src);
                b.setContentDescription(sourceLabel(src));
                b.setOnClickListener(v -> {
                    pendingSource = src;
                    pendingSourceUntil = SystemClock.uptimeMillis() + 3000;
                    styleSources(src);
                    if (isProjection(src)) {
                        // 1.2.0 (issue #28): tra le sorgenti audio il chip passa SOLO l'audio ad Android Auto / CarPlay,
                        // senza aprirlo a tutto schermo (per aprirlo c'è la sua icona nella barra in basso)
                        media.projectionAudio(src);
                    } else {
                        media.selectSource(src);
                    }
                });
                srcRow.addView(b, Ui.margins(Ui.lp(-2, -1), i == 0 ? 0 : dp(8), 0, 0, 0));
            }
        }
        int shown = SystemClock.uptimeMillis() < pendingSourceUntil ? pendingSource : m.source;
        styleSources(shown);
        srcRow.post(this::fitSources);
    }

    /**
     * 1.0.2 (issue #23): le sorgenti restano con la loro scritta se c'è spazio prima dei pulsanti in alto a destra (per
     * esempio con il pulsante in alto a destra su "nessuno"); altrimenti, come prima, solo icone tranne quella scelta.
     */
    private void fitSources() {
        if (srcRow == null || topRightBox == null || srcRow.getWidth() == 0 || srcFit >= 3) return;
        int[] a = new int[2], b = new int[2];
        srcRow.getLocationOnScreen(a);
        topRightBox.getLocationOnScreen(b);
        boolean overlap = topRightBox.getVisibility() == VISIBLE && a[0] + srcRow.getWidth() > b[0] - dp(12)
                && mediaPanel.getVisibility() == VISIBLE;
        if (!overlap) return;
        // 1.0.4: le scritte restano; prima si stringono margini e spazi tra i pulsanti (due passi), solo icone se
        // proprio non basta (con 4 sorgenti e "Molto grande" non succede)
        srcFit++;
        srcCompact = srcFit >= 3;
        if (srcCompact) com.mg4.launcher.svc.Diag.put("home.sorgenti", "solo icone: spazio insufficiente anche con gli spazi stretti");
        applySrcFit();
        styleSources(SystemClock.uptimeMillis() < pendingSourceUntil ? pendingSource : media.last().source);
    }

    private static boolean isProjection(int src) {
        return src == MediaClient.SRC_CARPLAY || src == MediaClient.SRC_AAUTO;
    }

    /** Margini interni e spazi tra i pulsanti delle sorgenti secondo srcFit. */
    private void applySrcFit() {
        int pl = srcFit == 0 ? 20 : srcFit == 1 ? 14 : 10, pr = srcFit == 0 ? 24 : srcFit == 1 ? 16 : 12;
        int gap = srcFit == 0 ? 8 : srcFit == 1 ? 5 : 3;
        for (int i = 0; i < srcRow.getChildCount(); i++) {
            View v = srcRow.getChildAt(i);
            v.setPadding(tp(pl), 0, tp(pr), 0);
            LayoutParams lp = (LayoutParams) v.getLayoutParams();
            lp.leftMargin = i == 0 ? 0 : dp(gap);
            v.setLayoutParams(lp);
        }
    }

    /** Allinea FM/DAB al bordo sinistro del pulsante Radio. */
    private void alignBand() {
        if (bandBox == null || srcRow == null) return;
        bandBox.post(() -> {
            View radioBtn = null;
            for (int i = 0; i < srcRow.getChildCount(); i++) {
                View v = srcRow.getChildAt(i);
                if (Integer.valueOf(MediaClient.SRC_RADIO).equals(v.getTag())) radioBtn = v;
            }
            int x = radioBtn == null ? 0 : radioBtn.getLeft();
            int left = ((LayoutParams) srcRow.getLayoutParams()).leftMargin + x;
            LayoutParams lp = (LayoutParams) bandBox.getLayoutParams();
            if (lp.leftMargin != left) {
                lp.leftMargin = left;
                bandBox.setLayoutParams(lp);
            }
        });
    }

    private void styleSources(int selected) {
        for (int i = 0; i < srcRow.getChildCount(); i++) {
            TextView b = (TextView) srcRow.getChildAt(i);
            int src = (Integer) b.getTag();
            boolean on = src == selected;
            // 1.0.4: ogni pulsante ha il suo fondo (chip) e un bordo leggero (track); quello scelto resta pieno come prima
            b.setBackground(on ? Ui.round(t.text, dp(14)) : sourceBg());
            b.setForeground(festive && on ? Festive.ring(getContext(), dp(14), Festive.accent(festTheme, t.day)) : null);   // 1.4.1 (punto 8f)
            b.setTextColor(on ? t.panel : t.text);
            boolean compact = srcCompact;
            b.setText(compact && !on ? "" : sourceLabel(src));
            b.setCompoundDrawablePadding(compact && !on ? 0 : dp(srcFit == 0 ? 11 : 7));
            android.graphics.drawable.Drawable d = isProjection(src) ? projectionIcon(src) : null;
            if (d == null) {
                d = getContext().getDrawable(sourceIcon(src)).mutate();
                d.setTint(on ? t.panel : t.text);
            }
            d.setBounds(0, 0, tp(25), tp(25));
            b.setCompoundDrawables(d, null, null, null);
        }
    }

    /** Fondo di un pulsante sorgente non scelto: chip + bordo di 1,5 dp color track, angoli 14, effetto al tocco. */
    private android.graphics.drawable.Drawable sourceBg() {
        android.graphics.drawable.GradientDrawable g = Ui.round(t.chip, dp(14));
        g.setStroke(Math.max(1, dp(1.5f)), t.track);
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null);
    }

    /** Riquadro di una stazione preferita: logo (o iniziali) + nome. */
    private View stationTile(Context c, MediaClient.Station st, boolean current) {
        LinearLayout tile = Ui.column(c);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setClickable(true);
        tile.setContentDescription(st.label());
        tile.setBackground(Ui.pressable(c, 0, 16, t));
        tile.setOnClickListener(v -> media.tune(st));
        FrameLayout box = new FrameLayout(c);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(t.chip);
        g.setCornerRadius(dp(18));
        if (current) g.setStroke(dp(2), t.text);
        box.setBackground(g);
        box.setClipToOutline(true);
        if (st.logo != null) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(st.logo);
            iv.setPadding(dp(8), dp(8), dp(8), dp(8));
            box.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            TextView ini = Ui.text(c, initials(st), ts(18), t.text, Ui.MEDIUM);
            ini.setGravity(Gravity.CENTER);
            box.addView(ini, new FrameLayout.LayoutParams(-1, -1));
        }
        TextView band = Ui.text(c, st.band == MediaClient.BAND_DAB ? "DAB" : "FM", ts(10), t.sub, Ui.MEDIUM);
        band.setPadding(dp(5), dp(1), dp(5), dp(1));
        band.setBackground(Ui.round(t.panel, dp(6)));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        blp.setMargins(0, 0, dp(5), dp(5));
        box.addView(band, blp);
        // 1.0.4: le tessere crescono con la dimensione scelta, come il resto (prima restavano fisse)
        tile.addView(box, new LayoutParams(tp(60), tp(60)));
        // sempre nome + frequenza (o DAB+), anche con il logo
        TextView name = Ui.oneLine(Ui.text(c, st.label(), ts(14), current ? t.text : t.sub, Ui.MEDIUM));
        name.setGravity(Gravity.CENTER);
        tile.addView(name, Ui.margins(new LayoutParams(tp(92), -2), 0, dp(4), 0, 0));
        String freq = st.band == MediaClient.BAND_DAB ? "DAB+" : String.format(L.locale(), "%.1f MHz", st.khz / 1000f);
        TextView fq = Ui.oneLine(Ui.text(c, freq, ts(12), t.sub, Ui.REGULAR));
        fq.setGravity(Gravity.CENTER);
        tile.addView(fq, new LayoutParams(tp(92), -2));
        tile.setPadding(dp(4), dp(4), dp(4), dp(4));
        return tile;
    }

    private static String initials(MediaClient.Station st) {
        String n = st.name.trim();
        if (n.isEmpty()) return st.label();
        String[] w = n.split("\\s+");
        if (w.length == 1) return w[0].length() <= 5 ? w[0].toUpperCase(L.locale()) : w[0].substring(0, 4).toUpperCase(L.locale());
        return (w[0].substring(0, 1) + w[1].substring(0, 1)).toUpperCase(L.locale());
    }

    /** Riga dell'elenco stazioni: logo (o iniziali) + nome + frequenza; tocca per sintonizzare. */
    private View stationRow(Context c, MediaClient.Station st, boolean current) {
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(12), 0);
        row.setBackground(current ? Ui.round(t.chip, dp(14)) : Ui.pressable(c, 0, 14, t));
        row.setClickable(true);
        row.setContentDescription(st.label());
        row.setOnClickListener(v -> media.tune(st));
        FrameLayout box = new FrameLayout(c);
        box.setBackground(Ui.round(current ? t.overlay : t.chip, dp(10)));
        box.setClipToOutline(true);
        if (st.logo != null) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(st.logo);
            iv.setPadding(dp(4), dp(4), dp(4), dp(4));
            box.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            TextView ini = Ui.text(c, initials(st), ts(13), t.text, Ui.MEDIUM);
            ini.setGravity(Gravity.CENTER);
            box.addView(ini, new FrameLayout.LayoutParams(-1, -1));
        }
        row.addView(box, new LayoutParams(tp(48), tp(48)));
        LinearLayout tx = Ui.column(c);
        String sub = st.band == MediaClient.BAND_DAB ? "DAB+" : String.format(L.locale(), "FM %.1f MHz", st.khz / 1000f);
        // sempre logo (o iniziali) + nome + frequenza o DAB+
        tx.addView(Ui.oneLine(Ui.text(c, st.label(), ts(20), t.text, current ? Ui.MEDIUM : Ui.REGULAR)));
        tx.addView(Ui.oneLine(Ui.text(c, sub, ts(15.5f), t.sub, Ui.REGULAR)));
        row.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(12), 0, 0, 0));
        if (current) row.addView(Ui.icon(c, R.drawable.ic_wave, t.text, 20), new LayoutParams(tp(22), tp(22)));
        return row;
    }

    /** Altezza dell'elenco stazioni = numero intero di righe (lo spazio che avanza resta vuoto in fondo al riquadro). */
    private void fitStationRows() {
        if (stationScroll == null || stationHead == null) return;
        int inner = stationPanel.getHeight() - stationPanel.getPaddingTop() - stationPanel.getPaddingBottom() - stationHead.getHeight();
        int row = tp(STATION_ROW) + dp(2);
        if (inner <= 0 || row <= 0) return;
        int want = Math.max(1, inner / row) * row;
        LayoutParams lp = (LayoutParams) stationScroll.getLayoutParams();
        if (lp.height == want && lp.weight == 0) return;
        lp.height = want;
        lp.weight = 0;
        stationScroll.setLayoutParams(lp);
    }

    private void showStations(MediaClient.State m) {
        boolean dab = m.radioBand == MediaClient.BAND_DAB;
        stationTitle.setText(L.f(R.string.stations_title, dab ? "DAB" : "FM").toUpperCase(L.locale()));
        stationCount.setText(m.stations.isEmpty() ? "" : String.valueOf(m.stations.size()));
        // 1.3.7 (controllo dalla SWI69 0.6.7): la stazione FM in onda si riconosce dalla frequenza, non dal nome RDS (che
        // su molte radio cambia ogni 2-3 s e faceva rifare l'elenco da zero, anche sotto il dito)
        StringBuilder sig = new StringBuilder(onAirId(m)).append('#').append(m.radioBand);
        for (MediaClient.Station st : m.stations) sig.append('|').append(st.key).append(st.logo != null ? '+' : '-');
        boolean empty = m.stations.isEmpty();
        stationScroll.setVisibility(empty ? GONE : VISIBLE);
        stationEmpty.setVisibility(empty ? VISIBLE : GONE);
        if (sig.toString().equals(stationSignature)) return;
        // 1.3.7: con il dito sull'elenco non si rifà: si aspetta che il dito si alzi (al massimo 1 s)
        long now = SystemClock.uptimeMillis();
        if (stationTouching && now - stationTouchAt < 1000) {
            pendingStations = m;
            removeCallbacks(stationRetry);
            postDelayed(stationRetry, 1000 - (now - stationTouchAt));
            return;
        }
        pendingStations = null;
        int keepScroll = stationScroll.getScrollY();
        boolean firstForBand = m.radioBand != stationBand;
        stationBand = m.radioBand;
        stationSignature = sig.toString();
        stationList.removeAllViews();
        Context c = getContext();
        int currentIndex = -1;
        for (int i = 0; i < m.stations.size(); i++) {
            MediaClient.Station st = m.stations.get(i);
            boolean cur = onAir(st, m);
            if (cur) currentIndex = i;
            View rowV = stationRow(c, st, cur);
            final int idx = i, rows = m.stations.size();
            rowV.setOnClickListener(v -> media.tapStation(st, idx, rows));   // 1.3.7: tocco con verifica (radio.tocco)
            stationList.addView(rowV, Ui.margins(new LayoutParams(-1, tp(STATION_ROW)), 0, 0, 0, dp(2)));
        }
        // 1.3.7: stessa posizione di scorrimento dopo un aggiornamento dell'elenco
        if (!firstForBand) stationScroll.post(() -> stationScroll.scrollTo(0, keepScroll));
        // porta in vista la stazione in onda
        if (currentIndex >= 0) {
            final int idx = currentIndex;
            stationScroll.post(() -> {
                View v = stationList.getChildAt(idx);
                if (v == null) return;
                int y = v.getTop() - (stationScroll.getHeight() - v.getHeight()) / 2;
                if (firstForBand) stationScroll.scrollTo(0, Math.max(0, y));
                else if (v.getTop() < stationScroll.getScrollY() || v.getBottom() > stationScroll.getScrollY() + stationScroll.getHeight())
                    stationScroll.smoothScrollTo(0, Math.max(0, y));
            });
        }
    }

    /** 2.0.3 (punto 6): elenco dei brani della chiavetta, brano in onda evidenziato, tocco = suona quel brano. */
    private void showTracks(MediaClient.State m) {
        stationTitle.setText(L.s(R.string.usb_tracks_title).toUpperCase(L.locale()));
        stationCount.setText(String.valueOf(m.usbTracks.size()));
        stationScroll.setVisibility(VISIBLE);
        stationEmpty.setVisibility(GONE);
        StringBuilder sig = new StringBuilder("usb#").append(m.usbIndex).append('#').append(m.usbTracks.size());
        if (!m.usbTracks.isEmpty()) sig.append('#').append(m.usbTracks.get(0).path).append('#').append(m.usbTracks.get(m.usbTracks.size() - 1).path);
        if (sig.toString().equals(stationSignature)) return;
        long now = SystemClock.uptimeMillis();
        if (stationTouching && now - stationTouchAt < 1000) {
            pendingStations = m;
            removeCallbacks(stationRetry);
            postDelayed(stationRetry, 1000 - (now - stationTouchAt));
            return;
        }
        pendingStations = null;
        boolean first = stationBand != -2;
        stationBand = -2;   // l'elenco mostrato è quello dei brani
        int keepScroll = stationScroll.getScrollY();
        stationSignature = sig.toString();
        stationList.removeAllViews();
        Context c = getContext();
        int currentPos = -1;
        for (int i = 0; i < m.usbTracks.size(); i++) {
            MediaClient.Track tr = m.usbTracks.get(i);
            boolean cur = tr.index == m.usbIndex;
            if (cur) currentPos = i;
            stationList.addView(trackRow(c, tr, cur), Ui.margins(new LayoutParams(-1, tp(STATION_ROW)), 0, 0, 0, dp(2)));
        }
        if (!first) stationScroll.post(() -> stationScroll.scrollTo(0, keepScroll));
        if (currentPos >= 0) {
            final int idx = currentPos;
            stationScroll.post(() -> {
                View v = stationList.getChildAt(idx);
                if (v == null) return;
                int y = v.getTop() - (stationScroll.getHeight() - v.getHeight()) / 2;
                if (first) stationScroll.scrollTo(0, Math.max(0, y));
                else if (v.getTop() < stationScroll.getScrollY() || v.getBottom() > stationScroll.getScrollY() + stationScroll.getHeight())
                    stationScroll.smoothScrollTo(0, Math.max(0, y));
            });
        }
    }

    private View trackRow(Context c, MediaClient.Track tr, boolean current) {
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(12), 0);
        row.setBackground(current ? Ui.round(t.chip, dp(14)) : Ui.pressable(c, 0, 14, t));
        row.setClickable(true);
        row.setContentDescription(tr.label());
        row.setOnClickListener(v -> media.playUsbIndex(tr));
        TextView num = Ui.text(c, String.valueOf(tr.index + 1), ts(15), t.sub, Ui.MEDIUM);
        num.setGravity(Gravity.CENTER);
        row.addView(num, new LayoutParams(tp(48), tp(48)));
        LinearLayout tx = Ui.column(c);
        // 2.0.4 (punto 3): si corregge solo il testo mostrato; il tocco avvia il brano con i dati originali (indice)
        String lang = L.locale().getLanguage();
        tx.addView(Ui.oneLine(Ui.text(c, com.mg4.launcher.svc.TurkishText.shown(tr.label(), lang, true), ts(20), t.text, current ? Ui.MEDIUM : Ui.REGULAR)));
        if (!tr.artist.isEmpty()) tx.addView(Ui.oneLine(Ui.text(c, com.mg4.launcher.svc.TurkishText.shown(tr.artist, lang, true), ts(15.5f), t.sub, Ui.REGULAR)));
        noteTurkish();
        row.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(12), 0, 0, 0));
        if (current) row.addView(Ui.icon(c, R.drawable.ic_wave, t.text, 20), new LayoutParams(tp(22), tp(22)));
        return row;
    }

    /** 1.3.7: stazione in onda: FM/AM dalla frequenza, DAB dal servizio. */
    static String onAirId(MediaClient.State m) {
        return m.radioBand != MediaClient.BAND_DAB && m.radioKhz > 0 ? "khz:" + m.radioKhz : m.stationKey;
    }

    static boolean onAir(MediaClient.Station st, MediaClient.State m) {
        if (st.band != MediaClient.BAND_DAB && m.radioBand != MediaClient.BAND_DAB && m.radioKhz > 0) return st.khz == m.radioKhz;
        return st.key.equals(m.stationKey);
    }

    private boolean stationTouching;
    private long stationTouchAt;
    private MediaClient.State pendingStations;
    private final Runnable stationRetry = () -> {
        MediaClient.State p = pendingStations;
        stationTouching = false;
        if (p != null) {
            if (p.source == MediaClient.SRC_USB) showTracks(p);   // 2.0.3 (punto 6)
            else showStations(p);
        }
    };

    private void showFavorites(MediaClient.State m) {
        StringBuilder sig = new StringBuilder(onAirId(m));
        for (MediaClient.Station st : m.favorites) sig.append('|').append(st.key).append(st.logo != null ? '+' : '-');
        if (sig.toString().equals(favSignature)) return;
        favSignature = sig.toString();
        favRow.removeAllViews();
        for (MediaClient.Station st : m.favorites) {
            favRow.addView(stationTile(getContext(), st, onAir(st, m)), Ui.margins(new LayoutParams(-2, -2), 0, 0, dp(8), 0));
        }
    }

    /** 2.0.1 (punto 2a): true se ha aperto MG4 Radio (sorgente Radio attiva, MG4 Radio installata). */
    private boolean tapRadioPanel(String where) {
        MediaClient.State m = media.last();
        if (m == null || m.source != MediaClient.SRC_RADIO) return false;
        String res = com.mg4.launcher.svc.RadioApp.openInstalled(getContext(), "tocco sul " + where);
        String line = (res == null ? "comportamento di prima (MG4 Radio non installata)" : res) + " · tocco sul " + where
                + " · banda " + (m.radioBand == MediaClient.BAND_DAB ? "DAB" : "FM");
        com.mg4.launcher.svc.Diag.put("verifica.radioTocco", (res == null || res.startsWith("MG4 Radio aperta") ? "✓ " : "✗ ") + line);
        return res != null && res.startsWith("MG4 Radio aperta");
    }

    private void openCurrentSourceApp() {
        MediaClient.State m = media.last();
        switch (m.source) {
            case MediaClient.SRC_RADIO:
                host.launch("com.saicmotor.hmi.radio", "com.saicmotor.hmi.radio.app.RadioHomeActivity");
                break;
            case MediaClient.SRC_ONLINE:
                // 0.9: Amazon Music se c'è, altrimenti Spotify
                if (MediaClient.ONLINE_AMAZON.equals(media.onlinePackage())) media.openOnlineApp("tocco sul lettore");
                else host.launch("com.saicmotor.mediacenter", "com.saicmotor.mediacenter.spotify.MainActivity");
                break;
            case MediaClient.SRC_CARPLAY:
            case MediaClient.SRC_AAUTO:
                media.openProjection();
                break;
            case MediaClient.SRC_APP:
                media.openApp();
                break;
            default:
                host.launch("com.saicmotor.hmi.music", "com.saicmotor.hmi.music.ui.activity.MusicActivity");
                break;
        }
    }

    private static int sourceIcon(int src) {
        switch (src) {
            case MediaClient.SRC_USB: return R.drawable.ic_usb;
            case MediaClient.SRC_BT: return R.drawable.ic_bluetooth;
            case MediaClient.SRC_ONLINE: return R.drawable.ic_wave;
            case MediaClient.SRC_CARPLAY:
            case MediaClient.SRC_AAUTO: return R.drawable.ic_smartphone;
            case MediaClient.SRC_APP: return R.drawable.ic_music;
            default: return R.drawable.ic_radio;
        }
    }

    // ---- 1.0.8 (punto 18): PROVA di Android Auto / CarPlay nel riquadro mappe (spenta di serie) -------------------
    private FrameLayout mapFrame;
    private NavWindow aaWin;
    /** 1.3.4: app (navigatore) nel riquadro mappe, se c'è. */
    private NavWindow mapWin;
    /** patch 1.0.9-aa: mappa Android Auto (MG4Link) nel pannello mappe. */
    private AaTile aaTile;

    /**
     * 1.1.0 (punto 6): errori di fila di Android Auto / CarPlay nel riquadro (indice 0 AA, 1 CarPlay). Dopo 3 l'opzione si
     * sospende per quel tipo fino al prossimo avvio del launcher (sono statici: durano quanto il processo).
     */
    private static final int[] aaFails = new int[2];
    private static final boolean[] aaSuspended = new boolean[2];
    /** 1.1.0: dopo un errore si riprova non prima di 30 s (niente riquadro che lampeggia a ogni aggiornamento media). */
    private static final long[] aaRetryAt = new long[2];
    private static boolean aaSourceLogged;

    /**
     * 1.1.0 (punto 6): "Android Auto nel riquadro mappe" = Launcher. Solo con AA (o CarPlay) collegato e il pannello mappe
     * visibile; mai in chiamata o retromarcia (si chiude e si riapre dopo). Tocco = a tutto schermo; tornando alla home
     * si rimette nel riquadro.
     */
    private void updateAaWindow(MediaClient.State m) {
        if (mapFrame == null || m == null) return;
        VehicleClient.State v = lastVehicle;
        boolean reverse = v != null && v.gearRaw == 2;
        boolean call = inCall();
        int type = m.deviceType == MediaClient.DEV_AAUTO ? 0 : m.deviceType == MediaClient.DEV_CARPLAY ? 1 : -1;
        if (!aaSourceLogged && prefs.aaWindow()) {
            aaSourceLogged = true;
            com.mg4.launcher.svc.Diag.putSettled("aa.finestra", "fonte scelta all'avvio: Launcher (schermo virtuale)");
        }
        boolean want = prefs.aaWindow() && type >= 0 && !aaSuspended[type] && SystemClock.uptimeMillis() >= aaRetryAt[type]
                && mapShown() && !reverse && !call && getWindowVisibility() == VISIBLE;
        if (want && aaWin == null) {
            NavWindow[] w = new NavWindow[1];
            final int ty = type;
            w[0] = new NavWindow(getContext(), prefs, new NavWindow.Listener() {
                @Override
                public void refused() {
                    com.mg4.launcher.svc.AaConnect.tileFailed("non partita o errore");   // 1.3.7 (punto 8C)
                    post(() -> {
                        if (w[0].getParent() != null) ((ViewGroup) w[0].getParent()).removeView(w[0]);
                        if (aaWin == w[0]) {
                            aaWin = null;
                            aaStrip = null;
                        }
                        updateTabsAutoHide();   // 1.3.4
                        aaRetryAt[ty] = SystemClock.uptimeMillis() + 30_000;
                        if (++aaFails[ty] >= 3 && !aaSuspended[ty]) {
                            aaSuspended[ty] = true;
                            com.mg4.launcher.svc.Diag.put("aa.finestra", "fonte Launcher · " + (ty == 0 ? "Android Auto" : "CarPlay")
                                    + ": 3 errori di fila, sospeso fino al prossimo avvio del launcher");
                        }
                    });
                }

                @Override
                public void started() {
                    aaFails[ty] = 0;
                    com.mg4.launcher.svc.AaConnect.tileStarted();   // 1.3.7 (punto 8C)
                }

                @Override
                public void openFull() {
                    if (w[0].getParent() != null) ((ViewGroup) w[0].getParent()).removeView(w[0]);
                    if (aaWin == w[0]) {
                        aaWin = null;
                        aaStrip = null;
                    }
                    updateTabsAutoHide();   // 1.3.4
                    media.openProjection();
                }

                /**
                 * 1.3.7 (SWI69 #12): «ingrandisci» ha spostato la proiezione sullo schermo principale. Dopo 1,5 s si
                 * controlla che sia davvero davanti; se no si apre come prima (mai schermo nero).
                 */
                @Override
                public void movedToMain() {
                    if (w[0].getParent() != null) ((ViewGroup) w[0].getParent()).removeView(w[0]);
                    if (aaWin == w[0]) {
                        aaWin = null;
                        aaStrip = null;
                    }
                    updateTabsAutoHide();
                    com.mg4.launcher.svc.AaConnect.userOpened();
                    String want = MediaClient.projectionComponent(m.deviceType).getPackageName();
                    postDelayed(() -> android.os.AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
                        String top = com.mg4.launcher.svc.StartGuard.topPackage(getContext());
                        if (want.equals(top)) {
                            com.mg4.launcher.svc.Diag.put("aa.finestra", "ingrandisci: " + want + " davanti a tutto schermo");
                            return;
                        }
                        com.mg4.launcher.svc.Diag.put("aa.finestra", "ingrandisci: dopo 1,5 s davanti c'è " + top
                                + " invece di " + want + ": riaperta a tutto schermo come prima");
                        post(() -> media.openProjection());
                    }), 1500);
                }
                /** 1.4.1: la striscia della musica è comparsa o sparita (mappa a tutta altezza). */
                @Override
                public void stripChanged() {
                    post(HomeView.this::updateTabsAutoHide);
                }
            }, MediaClient.projectionComponent(m.deviceType));
            aaWin = w[0];
            // 1.4.1 (punto 1, riquadro B): la striscia della musica sotto la mappa
            // 2.0.2 (aggiunta, SWI69 #21): con «Un solo player» niente striscia: mappa a tutta altezza, musica solo in basso
            if (!onePlayerActive()) {
                aaStrip = newStrip(getContext(), () -> w[0].openFullFromStrip());
                w[0].setStrip(aaStrip);
                updateStrip(m);
            }
            notePlayerUnico("CarPlay/Android Auto nel riquadro");
            mapFrame.addView(aaWin, new FrameLayout.LayoutParams(-1, -1));
            updateTabsAutoHide();   // 1.3.4
        } else if (!want && aaWin != null) {
            NavWindow w = aaWin;
            aaWin = null;
            aaStrip = null;
            w.release(reverse ? "retromarcia" : call ? "chiamata" : type < 0 ? "telefono scollegato" : !mapShown() ? "pannello mappe nascosto"
                    : getWindowVisibility() != VISIBLE ? "home non visibile" : "opzione spenta");
            if (w.getParent() != null) ((ViewGroup) w.getParent()).removeView(w);
            updateTabsAutoHide();   // 1.3.4
        }
    }

    /** 1.4.1 (punto 1): striscia della musica del riquadro B (CarPlay/AA del launcher) e di MG4Link. */
    private MediaStrip aaStrip, tileStrip;
    private String lastProjKey = "";

    private MediaStrip newStrip(Context c, Runnable openFull) {
        return new MediaStrip(c, t, prefs.pipTouchControl(), new MediaStrip.Actions() {
            @Override
            public void prev() {
                media.skip(false);
            }

            @Override
            public void playPause() {
                media.playPause();
            }

            @Override
            public void next() {
                media.skip(true);
            }

            @Override
            public void showMedia() {
                selectTab(TAB_MEDIA, true);
            }

            @Override
            public void openFull() {
                openFull.run();
            }
        });
    }

    /** 2.0.4 (punto 3, issue #89): titoli turchi della musica USB, solo da mostrare (mai per riconoscere il brano). */
    private static String usbShown(String s, MediaClient.State m) {
        if (s == null) return "";
        String out = com.mg4.launcher.svc.TurkishText.shown(s, L.locale().getLanguage(), m.source == MediaClient.SRC_USB);
        noteTurkish();
        return out;
    }

    private static void noteTurkish() {
        if (com.mg4.launcher.svc.TurkishText.takeDirty()) com.mg4.launcher.svc.Diag.putQuiet("verifica.titoliUsb", com.mg4.launcher.svc.TurkishText.line());
    }

    /** Contenuto della striscia: come il pannello Media (radio: logo e banda · frequenza; altro: copertina e artista). */
    private void updateStrip(MediaClient.State m) {
        if (m == null || aaStrip == null && tileStrip == null) return;
        boolean radio = m.source == MediaClient.SRC_RADIO;
        String sub;
        if (radio) {
            boolean dab = m.radioBand == MediaClient.BAND_DAB;
            String band = dab ? "DAB+" : m.radioBand == MediaClient.BAND_AM ? "AM" : "FM";
            sub = dab ? band + (m.radioUnit.isEmpty() ? "" : " · " + m.radioUnit) : band + (m.radioFreq.isEmpty() ? "" : " · " + m.radioFreq + " " + m.radioUnit);
        } else {
            sub = m.subtitle.isEmpty() ? sourceLabel(m.source) : usbShown(m.subtitle, m);
        }
        String title = m.title.isEmpty() ? sourceLabel(m.source) : usbShown(m.title, m);
        android.graphics.Bitmap img = radio ? m.logo : m.art;
        for (MediaStrip s : new MediaStrip[]{aaStrip, tileStrip}) if (s != null) s.set(title, sub, img, sourceIcon(m.source), m.playing);
    }

    /** 1.1.0: una delle due fonti di Android Auto nel riquadro è davvero attiva (MG4Link solo se ha il servizio). */
    private boolean aaPanelActive(Context c) {
        return prefs.aaWindow() || prefs.aaMap() && AaTile.available(c);
    }

    /** 1.1.0: pannello mappe davvero sullo schermo (scheda Mappa o pannello laterale). */
    private boolean mapShown() {
        return mapFrame != null && mapFrame.isShown();
    }

    /** 1.1.0: tornando alla home (dopo AA a tutto schermo, retromarcia, chiamata) il riquadro si rimette. */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateRadioShown();   // 2.0.3 (correzione 2b)
        turnFront(visibility == VISIBLE);   // 2.0.5 (punto 2)
        if (visibility == VISIBLE && media != null) post(() -> {
            updateAaWindow(media.last());
            updateAaSource(media.last());
            wakeSnow();   // 1.4.1 (punto 8)
        });
    }

    private boolean inCall() {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            int mo = am == null ? 0 : am.getMode();
            return mo == android.media.AudioManager.MODE_IN_CALL || mo == android.media.AudioManager.MODE_IN_COMMUNICATION
                    || mo == android.media.AudioManager.MODE_RINGTONE;
        } catch (Throwable e) {
            return false;
        }
    }

    private String lastTileB = "";

    /**
     * 1.4.1: misura della mappa B per MG4Link nel pannello fw×fh: larghezza del pannello, altezza con la forma dello schermo
     * dell'auto; se sotto non resta spazio per la striscia, la mappa prende tutto il pannello come prima.
     */
    private void layoutTileB(int fw, int fh) {
        if (aaTile == null || tileStrip == null || fw <= 0 || fh <= 0) return;
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        int sw = 1920, sh = 720;
        try {
            ((android.view.WindowManager) getContext().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
            if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                sw = Math.max(dm.widthPixels, dm.heightPixels);
                sh = Math.min(dm.widthPixels, dm.heightPixels);
            }
        } catch (Throwable ignored) {
        }
        // 2.0.2 (aggiunta, SWI69 #21): con «Un solo player» la striscia non serve: mappa a tutta altezza come quando non ci sta
        boolean one = onePlayerActive();
        TileFit.Result r = TileFit.fit(fw, fh, sw, sh, 0, 0, sw, sh, one ? Integer.MAX_VALUE : dp(NavWindow.MIN_STRIP_DP));
        int mapH = r.stripH > 0 ? r.mapH : fh;
        FrameLayout.LayoutParams al = (FrameLayout.LayoutParams) aaTile.getLayoutParams();
        FrameLayout.LayoutParams sl = (FrameLayout.LayoutParams) tileStrip.getLayoutParams();
        int stripH = Math.max(1, fh - mapH);
        if (al.height == mapH && sl.height == stripH) return;
        al.height = mapH;
        sl.height = stripH;
        tileB = r.stripH > 0;
        post(() -> {
            aaTile.setLayoutParams(al);
            tileStrip.setLayoutParams(sl);
            updateAaSource(media.last());
        });
        String txt = "riquadro B per MG4Link: mappa " + fw + "×" + mapH + " (forma dello schermo " + sw + "×" + sh + ") · striscia "
                + (r.stripH > 0 ? stripH + " px" : one ? "no (un solo player: musica solo in basso)" : "no (mappa a tutta altezza)");
        if (!txt.equals(lastTileB)) {
            lastTileB = txt;
            com.mg4.launcher.svc.Diag.putSettled("mappa.aa", txt);
        }
    }

    private boolean tileB;
    private String lastAaWhy = "";

    /** 1.4.4 (punto 4): Android Auto va nel riquadro mappe tramite MG4 Link adesso? (con CarPlay mai) */
    /**
     * 2.0.2 (aggiunta Q, PR #85 di rocchellid): con la voce accesa, al collegamento di Android Auto il pannello di destra
     * passa alla mappa di MG4 Link, anche se si era su Media. Una volta per collegamento: lo stato è statico, così una home
     * ridisegnata (tema, impostazioni) con il telefono già collegato non ci torna sopra. Se MG4 Link è pronto un attimo dopo
     * il collegamento, si aspetta fino a 30 s; poi non si cambia più scheda da soli.
     */
    private static boolean aaMapPhone;          // telefono visto collegato (per riconoscere un collegamento nuovo)
    private static long aaMapUntil;
    private static long aaMapStart;             // ora del collegamento (per il log)             // fino a quando si può ancora passare alla mappa per questo collegamento
    private static final long AA_MAP_WAIT_MS = 30_000;

    private void aaConnectMap(MediaClient.State m, boolean phone) {
        long now = android.os.SystemClock.uptimeMillis();
        if (!phone) {
            aaMapPhone = false;
            aaMapUntil = 0;
            return;
        }
        if (!aaMapPhone) {
            aaMapPhone = true;
            aaMapStart = now;
            aaMapUntil = prefs.aaConnectMap() ? now + AA_MAP_WAIT_MS : 0;
        }
        if (aaMapUntil == 0 || now > aaMapUntil || !aaTileUse(m)) return;
        aaMapUntil = 0;
        if (tab != TAB_MAP) {
            userPickedTab = false;
            selectTab(TAB_MAP, false);
        }
        com.mg4.launcher.svc.Diag.put("verifica.aaMappa", "✓ voce accesa · ultimo passaggio alla mappa: al collegamento di Android Auto, "
                + (now - (aaMapStart)) + " ms dopo · " + new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(new java.util.Date()));
    }

    private boolean aaTileUse(MediaClient.State m) {
        return aaTile != null && AaTileLogic.use(prefs.aaMap(), true, m != null && m.deviceType == MediaClient.DEV_AAUTO, AaTile.gaveUpNow());
    }

    /** patch 1.0.9-aa: attiva la mappa Android Auto solo con il telefono collegato e il pannello mappe visibile. */
    private void updateAaSource(MediaClient.State m) {
        if (aaTile == null) return;
        if (!aaSourceLogged) {
            aaSourceLogged = true;
            com.mg4.launcher.svc.Diag.put("mappa.aa", "fonte scelta all'avvio: MG4Link (tile)");
        }
        VehicleClient.State v = lastVehicle;
        boolean reverse = v != null && v.gearRaw == 2;
        boolean use = aaTileUse(m);
        boolean want = use && mapShown() && !inCall() && !reverse;
        String why = m == null || m.deviceType != MediaClient.DEV_AAUTO && m.deviceType != MediaClient.DEV_CARPLAY ? ""
                : m.deviceType == MediaClient.DEV_CARPLAY ? "CarPlay collegato: scheda della musica"
                : use ? "Android Auto collegato: riquadro mappe tramite MG4 Link"
                : AaTile.gaveUpNow() ? "Android Auto collegato: MG4 Link non risponde, scheda della musica" : "Android Auto collegato: voce spenta, scheda della musica";
        if (!why.isEmpty() && !why.equals(lastAaWhy)) com.mg4.launcher.svc.Diag.put("riquadro.aa", why);
        lastAaWhy = why;
        aaTile.shown(want);
        if (tileStrip != null) {
            int sv = want && tileB && !onePlayerActive() ? VISIBLE : GONE;
            if (tileStrip.getVisibility() != sv) tileStrip.setVisibility(sv);
            if (want) updateStrip(m);
        }
        if (want) notePlayerUnico("MG4 Link nel riquadro");
        updateTabsAutoHide();   // 1.3.4
    }

    public void onMedia(MediaClient.State m) {
        boolean radio = m.source == MediaClient.SRC_RADIO;
        if (mediaCol != null && mediaCol.isClickable() != radio) mediaCol.setClickable(radio);   // 2.0.1 (punto 2a)
        appLabel = m.appLabel;
        updateAaWindow(m);
        updateAaSource(m);
        updateStrip(m);   // 1.4.1
        // 1.4.1 (punto 1): cambio di stato della proiezione (telefono, sorgente): la parte utile si rimisura
        String pk = m.deviceType + "/" + m.source + "/" + isProjection(m.source);
        if (!pk.equals(lastProjKey)) {
            boolean had = !lastProjKey.isEmpty();
            // 1.4.2 (punto 3): cambio CarPlay ↔ Android Auto o telefono scollegato/ricollegato: misura da capo
            boolean device = had && !lastProjKey.startsWith(m.deviceType + "/");
            lastProjKey = pk;
            if (had) NavWindow.remeasureActive(device ? "telefono o tipo di proiezione cambiato" : "stato della proiezione cambiato", device);
        }
        // 1.4.1 (punto 7): studio in sola lettura del quadro, una volta per avvio con il telefono collegato
        if (m.deviceType == MediaClient.DEV_AAUTO || m.deviceType == MediaClient.DEV_CARPLAY) com.mg4.launcher.svc.ClusterStudy.maybeRun(getContext());
        showSources(m);
        final String shownTitle = usbShown(m.title, m), shownSub = usbShown(m.subtitle, m);   // 2.0.4 (punto 3)
        if (!shownTitle.contentEquals(mTitle.getText())) {
            // titolo nuovo: si riparte dalla misura grande (2 righe), poi si stringe solo se i comandi non ci stanno
            mTitle.setMaxLines(prefs.consumptionChart() == Prefs.CHART_MEDIA ? 1 : 2);   // 2.0.3: una riga con il grafico
            mTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 48 * Math.min(Ui.K, 1.15f));
            mTitle.setText(shownTitle);
        }
        mSub.setText(shownSub);
        // 1.0.4: riga vuota, o radio con comandi grandi (la banda è già nel riquadro della frequenza) = niente spazio
        // rubato ai comandi (prima in "Molto grande" il tasto play risultava tagliato)
        mSub.setVisibility(m.subtitle.isEmpty() || (m.source == MediaClient.SRC_RADIO && (big || Ui.K > 1.05f)) ? GONE : VISIBLE);
        boolean logo = radio && m.logo != null;
        artLogo.setVisibility(logo ? VISIBLE : GONE);
        if (logo) artLogo.setImageBitmap(m.logo);
        artRadio.setVisibility(radio && !logo ? VISIBLE : GONE);
        boolean cover = !radio && m.art != null;
        artCover.setVisibility(cover ? VISIBLE : GONE);
        if (cover) artCover.setImageBitmap(m.art);
        artIcon.setVisibility(radio || cover ? GONE : VISIBLE);
        android.graphics.drawable.Drawable pi = !cover && isProjection(m.source) ? projectionIcon(m.source) : null;
        if (pi != null) {
            artIcon.clearColorFilter();
            artIcon.setImageDrawable(pi);
        } else {
            artIcon.setColorFilter(t.sub, android.graphics.PorterDuff.Mode.SRC_IN);
            artIcon.setImageResource(sourceIcon(m.source));
        }
        if (radio) {
            boolean dab = m.radioBand == MediaClient.BAND_DAB;
            String band = dab ? "DAB+" : m.radioBand == MediaClient.BAND_AM ? "AM" : "FM";
            artBand.setText(band);
            artFreq.setText(dab ? m.title : m.radioFreq);
            artFreq.setTextSize(dab ? 30 : 56);
            artUnit.setText(m.radioUnit);
            mMeta.setText(dab ? band + (m.radioUnit.isEmpty() ? "" : " · " + m.radioUnit)
                    : band + (m.radioFreq.isEmpty() ? "" : " · " + m.radioFreq + " " + m.radioUnit));
            styleBands(SystemClock.uptimeMillis() < pendingBandUntil ? pendingBand : m.radioBand);
            showFavorites(m);
        } else {
            mMeta.setText("");   // 1.0.8 (issue #47): la sorgente è già sul pulsante scelto, qui non si ripete
        }
        // 1.0.4: banda FM/DAB sotto il pulsante Radio, solo per la Radio
        if ((bandBox.getVisibility() == VISIBLE) != radio) {
            bandBox.setVisibility(radio ? VISIBLE : GONE);
            ((LayoutParams) mediaBody.getLayoutParams()).topMargin = dp(radio ? 2 : 12);
            mediaBody.requestLayout();
            alignBand();
        }
        // con poco spazio in verticale (comandi grandi o barra grande) la riga "FM · 101,5 MHz" lascia posto alla banda
        mMeta.setVisibility(!radio || big || Ui.K > 1.05f ? GONE : VISIBLE);
        // 2.0.3 (punto 6): con la USB, dove in radio c'è l'elenco delle stazioni compare l'elenco dei brani della chiavetta
        // (se il servizio dell'auto lo dà; altrimenti il pannello resta come prima)
        boolean usbList = m.source == MediaClient.SRC_USB && !m.usbTracks.isEmpty();
        stationPanel.setVisibility(radio || usbList ? VISIBLE : GONE);
        if (radio) showStations(m);
        else if (usbList) showTracks(m);
        favScroll.setVisibility(radio && !m.favorites.isEmpty() ? VISIBLE : GONE);
        boolean hasProgress = !radio && m.durationMs > 0;
        progressRow.setVisibility(hasProgress ? VISIBLE : GONE);
        // 1.0.8 (issue #46): tra un aggiornamento e l'altro la barra avanza da sola (ogni secondo, solo se suona)
        // 1.1.0 (issue #53): Spotify manda la posizione di rado e a ogni giro ripete quella vecchia (senza l'ora
        // dell'aggiornamento): se la posizione ricevuta è la stessa di prima, stesso brano e sta suonando, la barra continua
        // dal punto in cui era arrivata invece di tornare indietro. In pausa si ferma.
        boolean playingNow = hasProgress && m.playing && m.positionMs >= 0;
        boolean samePos = playingNow && progPlaying && m.positionMs == progLastReported && m.durationMs == progDur
                && m.title.contentEquals(progTitle);
        progLastReported = m.positionMs;
        progTitle = m.title;
        if (!samePos) {
            progAnchorPos = m.positionMs;
            progAnchorAt = SystemClock.uptimeMillis();
        }
        progDur = m.durationMs;
        progPlaying = playingNow;
        removeCallbacks(progressTick);
        if (hasProgress) {
            showProgress(samePos ? Math.min(progDur, progAnchorPos + (SystemClock.uptimeMillis() - progAnchorAt)) : m.positionMs);
            if (progPlaying) postDelayed(progressTick, 1000);
        }
        playIcon.setImageResource(m.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        miniPlayIcon.setImageResource(m.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        if (sideMediaTitle != null) {
            sideMediaTitle.setText(m.title.isEmpty() ? sourceLabel(m.source) : shownTitle);
            sideMediaSub.setText(sourceLabel(m.source) + (m.subtitle.isEmpty() ? "" : " · " + shownSub));
            sideMediaPlay.setImageResource(m.playing ? R.drawable.ic_pause : R.drawable.ic_play);
            if (radio && m.logo != null || !radio && m.art != null) {
                sideMediaArt.clearColorFilter();
                sideMediaArt.setPadding(0, 0, 0, 0);
                sideMediaArt.setScaleType(radio ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
                sideMediaArt.setImageBitmap(radio ? m.logo : m.art);
            } else {
                // icona della sorgente piccola al centro, come nel pannello Media
                int pad = dp(46);
                sideMediaArt.setPadding(pad, pad, pad, pad);
                sideMediaArt.setScaleType(ImageView.ScaleType.FIT_CENTER);
                sideMediaArt.setColorFilter(t.sub, android.graphics.PorterDuff.Mode.SRC_IN);
                sideMediaArt.setImageResource(sourceIcon(m.source));
            }
        }
        miniTitle.setText(shownTitle);
        miniSub.setText(sourceLabel(m.source) + (m.subtitle.isEmpty() ? "" : " · " + shownSub));
        if (radio) post(() -> noteRadioNome(m));   // 2.0.2 (aggiunta, SWI69 #20): dopo l'impaginazione
        android.graphics.drawable.Drawable mpi;
        if (radio && m.logo != null || !radio && m.art != null) {
            miniArt.clearColorFilter();
            miniArt.setImageBitmap(radio ? m.logo : m.art);
        } else if (isProjection(m.source) && (mpi = projectionIcon(m.source)) != null) {
            miniArt.clearColorFilter();
            miniArt.setImageDrawable(mpi);
        } else {
            miniArt.setColorFilter(t.sub, android.graphics.PorterDuff.Mode.SRC_IN);
            miniArt.setImageResource(sourceIcon(m.source));
        }

        // CarPlay / Android Auto: la scheda compare solo con il telefono collegato
        boolean phone = m.deviceType != 0;
        if (phone != navWithPhone) buildNavWith(getContext(), phone);
        if (topMode == 0) tabPhone.setVisibility(phone ? VISIBLE : GONE);
        if (projBtn != null) {
            projBtn.setVisibility(phone ? VISIBLE : GONE);
            projBtn.setContentDescription(m.deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay");
            if (phone && m.deviceType != projIconType) setProjectionIcon(m.deviceType);
        }
        if (topMode == 0) tabPhone.setText(m.deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay");
        if ((!phone || topMode != 0) && tab == TAB_PHONE) selectTab(TAB_MEDIA, false);
        // 1.4.3 (punto 5): AA/CarPlay nel riquadro nascosto: al collegamento del telefono il riquadro passa alla musica
        // (per aprirlo a tutto schermo restano l'icona nella barra e la scheda in alto: niente pulsante in più, Ernesto)
        // 1.4.4 (punto 4): telefono ricollegato = MG4 Link si riprova da capo. Con Android Auto nel riquadro (MG4 Link) resta
        // la scheda Mappa; altrimenti (CarPlay, voce spenta, MG4 Link assente o che non risponde) la scheda della musica
        AaTile.notePhone(phone);
        if (phone && !lastPhone && !com.mg4.launcher.Features.PROJECTION_TILE && !aaTileUse(m) && tab == TAB_MAP && !userPickedTab) selectTab(TAB_MEDIA, false);
        aaConnectMap(m, phone);
        lastPhone = phone;
        if (phone) {
            phoneTitle.setText(m.deviceName.isEmpty() ? L.s(R.string.phone_connected) : m.deviceName);
            phoneSub.setText(L.f(R.string.projection_ready, m.deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay"));
        }
        boolean tbt = phone && m.tbtActive;
        phoneNav.setVisibility(tbt ? VISIBLE : GONE);
        if (tbt) {
            phoneNavDist.setText(m.tbtDistance.isEmpty() ? L.s(R.string.next_maneuver) : m.tbtDistance);
            phoneNavRoad.setText(m.tbtRoad.isEmpty() ? L.s(R.string.nav_phone) : m.tbtRoad);
        }
    }

    // ---- 1.0.4 (punto F): animazione di ricarica -------------------------------------------------

    private String animLog = "", animColor = "", animWheel = "", animUsed;
    private int animGen = -1;
    private long animEnsureAt;
    private boolean animHave;

    /** Schermo spento o launcher in secondo piano: animazione ferma e decoder rilasciati. */
    public void pauseChargeAnim() {
        if (chargeAnim != null) chargeAnim.pause();
    }

    // ---- 1.0.6: Simula ricarica, storia e invio automatico del log -------------------------------

    private TextView simLabel;
    /** Inizio della simulazione (uptime), -1 = nessuna. Fasi: cavo inserito 25 s → carica finita 10 s → cavo staccato. */
    private long simStart = -1;
    private int simStep = -1;
    private final StringBuilder simLog = new StringBuilder();
    private static final long SIM_PLUG_MS = 25_000, SIM_DONE_MS = 10_000, SIM_UNPLUG_MS = 10_000;
    private static final String[] SIM_STEPS = {"cavo inserito", "carica finita", "cavo staccato"};
    private static final String[] SIM_EXPECT = {"aggancio → loop", "finita", "sgancio → foto"};
    private String simWhy = "";
    private final Runnable simTick = new Runnable() {
        @Override
        public void run() {
            if (simStart < 0) return;
            updateChargeAnim(vehicle.last());
            postDelayed(this, 500);
        }
    };

    /**
     * Simula SOLO i segnali del cavo; READY, marcia e velocità sono quelli letti davvero, quindi in READY, in movimento o
     * fuori da P la simulazione resta ferma e mostra il motivo. Log ricarica.simulazione.
     */
    public boolean simulateCharge() {
        if (chargeAnim == null) return false;
        removeCallbacks(simTick);
        simStart = SystemClock.uptimeMillis();
        simStep = -1;
        simWhy = "";
        simLog.setLength(0);
        chargeAnim.startSimulation();
        if (simLabel != null) {
            simLabel.setText(L.s(R.string.anim_prova_label));
            simLabel.setVisibility(VISIBLE);
            simLabel.bringToFront();
        }
        com.mg4.launcher.svc.Diag.put("ricarica.simulazione", "avviata");
        post(simTick);
        return true;
    }

    /** Chiude la fase simulata precedente nel log: atteso → visto, motivo, fotogrammi e fps. */
    private void simNote(int step) {
        if (step < 0) return;
        long el = Math.max(1, SystemClock.uptimeMillis() - ChargeAnimView.statStart);
        int shown = ChargeAnimView.statShown;
        String fps = shown > 0 ? String.format(java.util.Locale.US, "%.1f", shown * 1000f / el) : "0";
        if (simLog.length() > 0) simLog.append(" | ");
        simLog.append(SIM_STEPS[step]).append(": atteso ").append(SIM_EXPECT[step]).append(" → visto ")
                .append(ChargeAnimView.name(chargeAnim.state())).append(" · motivo ").append(simWhy.isEmpty() ? "nessuno" : simWhy)
                .append(" · fotogrammi mostrati ").append(shown).append(" saltati 0 in ritardo ").append(ChargeAnimView.statLate)
                .append(" · fps ").append(fps);
        com.mg4.launcher.svc.Diag.put("ricarica.simulazione", simLog.toString());
    }

    private void endSimulation() {
        removeCallbacks(simTick);
        simStart = -1;
        simStep = -1;
        if (simLabel != null) simLabel.setVisibility(GONE);
    }

    private static final int STORY_MAX = 30;
    private final java.util.ArrayDeque<String> story = new java.util.ArrayDeque<>();
    private String storyKey = "";
    /** Statici: la home si ricostruisce (impostazioni) senza far ripartire l'invio automatico. */
    private static boolean realPlugged, realDone;
    /** Sul thread principale ma non legato alla vista: l'invio dopo 120 s sopravvive a una ricostruzione della home. */
    private static final android.os.Handler AUTO_LOG = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Invio automatico del log in una ricarica vera: al massimo 4 al giorno (se offline va in coda come gli altri). */
    private static void sendChargeLog(Context c, String why) {
        String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new Date());
        android.content.SharedPreferences sp = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
        int n = day.equals(sp.getString("ricaricaLogGiorno", "")) ? sp.getInt("ricaricaLogInvii", 0) : 0;
        if (n >= 4) {
            com.mg4.launcher.svc.Diag.put("ricarica.invioLog", "non inviato (" + why + "): già 4 invii oggi");
            return;
        }
        sp.edit().putString("ricaricaLogGiorno", day).putInt("ricaricaLogInvii", n + 1).apply();
        com.mg4.launcher.svc.Diag.put("ricarica.invioLog", "inviato (" + why + ") · " + (n + 1) + " di 4 oggi");
        com.mg4.launcher.svc.LogUploader.requestNow();
    }

    /** Storia degli ultimi 30 cambi (solo segnali veri, non la simulazione). */
    private void noteStory(VehicleClient.State s, boolean plugged, boolean done, String why) {
        boolean moving = !Float.isNaN(s.speedKmh) && Math.abs(s.speedKmh) >= 1f;
        String key = s.plugProp + "/" + s.chargingStatus + "/" + s.ready + "/" + s.gearRaw + "/" + moving + "/"
                + ChargeAnimView.name(chargeAnim.state()) + "/" + why;
        if (!key.equals(storyKey)) {
            storyKey = key;
            story.addLast(new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new Date())
                    + " presa " + s.plugProp + " · stato " + s.chargingStatus + " · ready " + (s.ready == Integer.MIN_VALUE ? "?" : s.ready)
                    + " · marcia " + (s.gearRaw == Integer.MIN_VALUE ? "?" : s.gearRaw) + " · vel " + (Float.isNaN(s.speedKmh) ? "?" : Math.round(s.speedKmh))
                    + " · fase " + ChargeAnimView.name(chargeAnim.state()) + " · " + (why.isEmpty() ? "-" : why));
            while (story.size() > STORY_MAX) story.removeFirst();
            com.mg4.launcher.svc.Diag.put("ricarica.storia", android.text.TextUtils.join(" | ", story));
        }
        // invio automatico del log: 120 s dopo l'inserimento vero, poi a carica finita o allo sgancio
        Context app = getContext().getApplicationContext();
        if (plugged && !realPlugged) {
            AUTO_LOG.removeCallbacksAndMessages(null);
            AUTO_LOG.postDelayed(() -> sendChargeLog(app, "120 s dopo l'inserimento del cavo"), 120_000);
        } else if (realPlugged && !plugged) {
            AUTO_LOG.removeCallbacksAndMessages(null);
            sendChargeLog(app, "cavo staccato");
        } else if (plugged && done && !realDone) {
            sendChargeLog(app, "carica finita");
        }
        realPlugged = plugged;
        realDone = done;
    }

    private void updateChargeAnim(VehicleClient.State s) {
        if (chargeAnim == null) return;
        String color = Prefs.CAR_COLORS[prefs.carColorIndex()];
        boolean plugged = VehicleClient.cablePlugged(s), done = VehicleClient.chargeDone(s);
        boolean realP = plugged, realD = done;
        int step = -1;
        if (simStart >= 0) {
            long el = SystemClock.uptimeMillis() - simStart;
            step = el < SIM_PLUG_MS ? 0 : el < SIM_PLUG_MS + SIM_DONE_MS ? 1 : el < SIM_PLUG_MS + SIM_DONE_MS + SIM_UNPLUG_MS ? 2 : 3;
            if (step != simStep) {
                simNote(simStep);
                simStep = step;
            }
            plugged = step <= 1;
            done = step == 1;
        }
        // 1.0.5: READY vero (getEngineState = 1). L'accensione 2 è solo "quadro acceso": non ferma niente.
        // Si ferma con READY confermato, in movimento o con una marcia letta diversa da P; READY sconosciuto non blocca.
        boolean ready = s.ready == 1, moving = !Float.isNaN(s.speedKmh) && Math.abs(s.speedKmh) >= 1f;
        boolean notP = s.gearRaw >= 1 && s.gearRaw <= 4 && s.gearRaw != VehicleClient.GEAR_P;
        // il controllo dei file si rifà solo quando il pacchetto o il colore cambiano (niente disco a ogni lettura)
        // 1.4.4 (punto 8B): pacchetto del colore e del cerchio scelti; ripiego Aero 17" se già scaricato
        String wheel = CarView.WHEEL_KEYS[prefs.wheelIndex()];
        if (animGen != com.mg4.launcher.svc.ChargePack.generation || !color.equals(animColor) || !wheel.equals(animWheel)) {
            animGen = com.mg4.launcher.svc.ChargePack.generation;
            animColor = color;
            animWheel = wheel;
            animUsed = com.mg4.launcher.svc.ChargePack.use(getContext(), color, wheel);
            animHave = animUsed != null;
        }
        boolean have = animHave;
        final String used = animUsed;
        boolean wanted = wheel.equals(used);
        String why = !prefs.chargeAnim() ? "spenta nelle impostazioni" : ready ? "in READY: ferma" : moving ? "in movimento: ferma"
                : notP ? "marcia " + s.gearRaw + " (non P): ferma"
                : !have ? "pacchetto non disponibile" : "";
        // al massimo una volta al minuto (ensure controlla poi il limite di 12 ore tra due download)
        long nowMs = SystemClock.uptimeMillis();
        if (!wanted && plugged && prefs.chargeAnim() && nowMs - animEnsureAt > 60_000) {
            animEnsureAt = nowMs;
            com.mg4.launcher.svc.ChargePack.ensure(getContext(), color, wheel, false);
        }
        Context c = getContext();
        // 1.0.8 (punto 11, issue #48): il flusso verde solo se passa corrente davvero (sopra circa 1,4 kW)
        boolean flowing = simStart >= 0 || chargeFlowing(s);
        if (simStart < 0) noteFlow(s, realP, realD);
        chargeAnim.update((day, phase) -> used == null ? null : com.mg4.launcher.svc.ChargePack.clip(c, color, used, day, phase), t.day, plugged, done,
                flowing, why);
        if (simStart >= 0) {
            simWhy = why;
            if (simLabel != null) simLabel.setText(why.isEmpty() ? L.s(R.string.anim_prova_label) : L.s(R.string.anim_prova_label) + " · " + why);
            if (step == 3) {
                com.mg4.launcher.svc.Diag.put("ricarica.simulazione", simLog + " | finita");
                endSimulation();
            }
        } else {
            noteStory(s, realP, realD, why);
        }
        String txt = (prefs.chargeAnim() ? "attiva" : "spenta") + " · pacchetto " + color + " " + wheel + " "
                + (wanted ? "presente" : have ? "ripiego aero17" : com.mg4.launcher.svc.ChargePack.busy() ? "in download" : "assente") + " · "
                + ChargeAnimView.phaseTxt + " · cavo " + (plugged ? "inserito" : "non inserito") + (done ? " · carica finita" : "")
                + " · stato ricarica " + s.chargingStatus + " · presa " + s.plugProp + " · accensione " + s.ignition
                + " · ready " + (s.ready == Integer.MIN_VALUE ? "? (getEngineState non leggibile)" : s.ready + " (getEngineState)")
                + " · marcia " + (s.gearRaw == Integer.MIN_VALUE ? "?" : String.valueOf(s.gearRaw))
                + (simStart >= 0 ? " · simulazione" : "");
        if (!txt.equals(animLog)) {
            animLog = txt;
            com.mg4.launcher.svc.Diag.put("ricarica.animazione", txt);
        }
    }

    /** Schermo riacceso: se il cavo è già inserito l'animazione parte dal loop. */
    public void onScreenOn() {
        if (chargeAnim != null) chargeAnim.markFresh();
    }

    /** Prova dalla modalità tecnica: pacchetto installato, altrimenti zip dalla chiavetta USB. */
    public void testChargeAnim(java.io.File dir, String slug, Runnable done) {
        if (chargeAnim == null) return;
        chargeAnim.playTest((day, phase) -> com.mg4.launcher.svc.ChargePack.clipIn(dir, slug, day, phase), t.day, done);
    }

    private int projIconType = -1;

    /** 1.0.6: icona originale dell'app AllGo (CarPlay / Android Auto), null se l'app non c'è. Mai loghi nell'APK. */
    private android.graphics.drawable.Drawable projectionIcon(int src) {
        String pkg = src == MediaClient.SRC_AAUTO ? "com.allgo.app.androidauto" : "com.allgo.carplay.service";
        try {
            return getContext().getPackageManager().getApplicationIcon(pkg).mutate();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 1.0.4 (punto E5): nella barra l'icona ORIGINALE dell'app installata sull'auto (Android Auto: com.allgo.app.androidauto,
     * CarPlay: com.allgo.carplay.service), letta dal PackageManager. Nell'APK non c'è nessun logo di Google o Apple:
     * se l'app non ha un'icona si usa l'icona generica del launcher.
     */
    private void setProjectionIcon(int deviceType) {
        projIconType = deviceType;
        ImageView iv = (ImageView) projBtn.getChildAt(0);
        String pkg = deviceType == MediaClient.DEV_AAUTO ? "com.allgo.app.androidauto" : "com.allgo.carplay.service";
        android.graphics.drawable.Drawable d = null;
        try {
            d = getContext().getPackageManager().getApplicationIcon(pkg);
        } catch (Exception ignored) {
        }
        if (d != null) {
            iv.clearColorFilter();
            iv.setImageDrawable(d);
        } else {
            iv.setImageResource(R.drawable.ic_projection);
            iv.setColorFilter(t.text, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        com.mg4.launcher.svc.Diag.put("home.iconaProiezione", (deviceType == MediaClient.DEV_AAUTO ? "Android Auto" : "CarPlay")
                + " · " + (d != null ? "icona originale di " + pkg : "icona generica (" + pkg + " senza icona)"));
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + String.format(L.locale(), "%02d", s % 60);
    }

    // ---- CarPlay / Android Auto --------------------------------------------------------------

    private View buildPhonePanel(Context c) {
        LinearLayout col = Ui.column(c);
        col.setGravity(Gravity.CENTER);
        col.setPadding(dp(40), dp(40), dp(40), dp(40));
        col.addView(Ui.icon(c, R.drawable.ic_smartphone, t.sub, 84));
        phoneTitle = Ui.text(c, L.s(R.string.phone_connected), 30, t.text, Ui.MEDIUM);
        phoneTitle.setGravity(Gravity.CENTER);
        col.addView(phoneTitle, Ui.margins(new LayoutParams(-2, -2), 0, dp(18), 0, 0));
        phoneSub = Ui.text(c, "", 20, t.sub, Ui.REGULAR);
        phoneSub.setGravity(Gravity.CENTER);
        col.addView(phoneSub, Ui.margins(new LayoutParams(-2, -2), 0, dp(12), 0, 0));
        // 1.0.0 (issue #17): pulsante molto più grande ("Tocca per aprire") e tutta la scheda toccabile, per la guida
        TextView open = Ui.text(c, L.s(R.string.tap_to_open), ts(26), t.onAccent, Ui.MEDIUM);
        open.setGravity(Gravity.CENTER);
        open.setPadding(tp(56), 0, tp(56), 0);
        open.setMinWidth(dp(420));
        open.setBackground(Ui.pressable(c, t.accent, 46 * Ui.K, t));
        open.setClickable(true);
        open.setOnClickListener(v -> media.openProjection());
        col.addView(open, Ui.margins(new LayoutParams(-2, tp(92)), 0, dp(26), 0, 0));

        // navigazione di CarPlay / Android Auto in corso: prossima manovra
        phoneNav = Ui.row(c);
        phoneNav.setGravity(Gravity.CENTER_VERTICAL);
        phoneNav.setBackground(Ui.pressable(c, t.chip, 18, t));
        phoneNav.setPadding(dp(22), dp(14), dp(26), dp(14));
        phoneNav.addView(Ui.icon(c, R.drawable.ic_turn, t.text, 40));
        LinearLayout nt = Ui.column(c);
        phoneNavDist = Ui.oneLine(Ui.text(c, "", 28, t.text, Ui.MEDIUM));
        phoneNavRoad = Ui.oneLine(Ui.text(c, "", 18, t.sub, Ui.REGULAR));
        nt.addView(phoneNavDist);
        nt.addView(phoneNavRoad, Ui.margins(new LayoutParams(-2, -2), 0, dp(4), 0, 0));
        phoneNav.addView(nt, Ui.margins(new LayoutParams(-2, -2), dp(16), 0, 0, 0));
        phoneNav.setClickable(true);
        phoneNav.setOnClickListener(v -> {
            media.openProjection();
            media.openRemoteNavigation();
        });
        phoneNav.setVisibility(GONE);
        col.addView(phoneNav, Ui.margins(new LayoutParams(-2, -2), 0, dp(22), 0, 0));

        FrameLayout f = new FrameLayout(c);
        f.addView(col, new FrameLayout.LayoutParams(-1, -1));
        f.addView(shortcutHint(c, L.s(R.string.phone_shortcut_hint)), hintLp());
        // tutta la scheda apre CarPlay / Android Auto (la riga della navigazione resta col suo comando)
        f.setClickable(true);
        f.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), null,
                Ui.round(0xFFFFFFFF, dp(24))));
        f.setContentDescription(L.s(R.string.tap_to_open));
        f.setOnClickListener(v -> media.openProjection());
        return f;
    }

    // =========================================================================================
    // Barra in basso
    // =========================================================================================

    // misure della barra grande (px, densità 1 sull'auto): barra 150, pulsanti 112, frecce 92, icone 46
    private static final int BIG_BAR = 150, BIG_BTN = 112, BIG_ARROW = 92, BIG_ICON = 46, BIG_SHORTCUT = 96;

    /** Misura di un elemento della barra: normale (cresce con Dimensione comandi) o grande (fissa). */
    private int bs(float normal, float bigPx) {
        return big ? dp(bigPx) : tp(normal);
    }

    private float bt(float normalSp, float bigSp) {
        return big ? bigSp : ts(normalSp);
    }

    /** Pulsante-icona della barra (le misure sono già finali). */
    private FrameLayout barIcon(Context c, int res, int iconColor, int bg, int size, int icon, float radiusDp, String desc, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.pressable(c, bg, radiusDp, t));
        f.setContentDescription(desc);
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setColorFilter(iconColor, android.graphics.PorterDuff.Mode.SRC_IN);
        iv.setTag(iconColor);   // 2.0.2: colore leggibile da verifica.frecce
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        f.addView(iv, new FrameLayout.LayoutParams(icon, icon, Gravity.CENTER));
        f.setLayoutParams(new LayoutParams(size, size));
        f.setClickable(true);
        f.setOnClickListener(l);
        return f;
    }

    private View buildBottomBar(Context c) {
        LinearLayout bar = Ui.row(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.round(t.panel, dp(24)));
        bar.setPadding(dp(14), 0, dp(14), 0);
        int btn = bs(76, BIG_BTN), arrow = bs(68, BIG_ARROW), arrowIcon = bs(30, BIG_ICON - 8), icon = bs(32, BIG_ICON);
        float rad = big ? 24 : 20 * Ui.K;

        // temperatura: pulsanti grandi, facili da prendere durante la guida
        LinearLayout tempBox = Ui.row(c);
        tempBox.setGravity(Gravity.CENTER_VERTICAL);
        tempBox.setBackground(Ui.round(t.chip, dp(big ? 24 : 20)));
        // 1.0.8 (issue #45): frecce colorate come MG4 Clima: abbassare = freddo, alzare = caldo.
        // 2.0.2 (punto 7): sempre colorate con la palette (warm FF7A3D, cold del tema), giorno e notte, senza opzione
        FrameLayout tDown = barIcon(c, R.drawable.ic_chev_left, t.cold, 0, arrow, arrowIcon, rad, L.s(R.string.temp_down), v -> changeTemp(-1));
        tempBox.addView(tDown);
        tempTv = Ui.text(c, "—", bt(40, 54), t.text, Ui.REGULAR);
        tempTv.setGravity(Gravity.CENTER);
        tempBox.addView(tempTv, new LayoutParams(bs(112, 136), -2));
        FrameLayout tUp = barIcon(c, R.drawable.ic_chev_right, t.warm, 0, arrow, arrowIcon, rad, L.s(R.string.temp_up), v -> changeTemp(1));
        tempBox.addView(tUp);
        tempDownBtn = tDown;
        tempUpBtn = tUp;
        bar.addView(tempBox, new LayoutParams(-2, btn));

        // ventola: ‹ livello ›, tocca l'icona = app Clima, tieni premuto = accendi/spegni il clima
        LinearLayout fanGroup = Ui.row(c);
        fanGroup.setGravity(Gravity.CENTER_VERTICAL);
        fanGroup.setBackground(Ui.round(t.chip, dp(big ? 24 : 20)));
        fanGroup.addView(barIcon(c, R.drawable.ic_chev_left, t.text, 0, arrow, arrowIcon, rad, L.s(R.string.fan_down), v -> changeFan(-1)));
        LinearLayout fanBox = Ui.row(c);
        fanBox.setGravity(Gravity.CENTER);
        ImageView fanIc = Ui.icon(c, R.drawable.clima_ventola, t.accent, 30);
        fanBox.addView(fanIc, new LayoutParams(bs(30, 40), bs(30, 40)));
        fanTv = Ui.text(c, "—", bt(34, 46), t.text, Ui.REGULAR);
        fanTv.setGravity(Gravity.CENTER);
        fanBox.addView(fanTv, Ui.margins(new LayoutParams(-2, -2), dp(10), 0, 0, 0));
        fanBox.setMinimumWidth(bs(118, 150));
        fanBox.setClickable(true);
        fanBox.setContentDescription(L.s(R.string.climate));
        fanBox.setBackground(Ui.pressable(c, 0, 16, t));
        boolean hvacApp = host.canLaunch("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity");
        boolean sysPanel = !hvacApp && com.mg4.launcher.svc.SysHvacPanel.supported(c);
        com.mg4.launcher.svc.Diag.put("clima.tastoApre", hvacApp ? "app Clima (o MG4 Clima se installata)"
                : sysPanel ? "pannello clima di sistema (app clima assente)" : "niente: app clima e pannello assenti, tasto spento");
        if (hvacApp) fanBox.setOnClickListener(v -> host.launch("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity"));
        else if (sysPanel) fanBox.setOnClickListener(v -> com.mg4.launcher.svc.SysHvacPanel.open(getContext()));
        else {
            fanBox.setClickable(false);
            fanIc.setAlpha(0.35f);
        }
        fanBox.setOnLongClickListener(v -> {
            vehicle.setHvacPower(vehicle.last().hvacPower != 1);
            return true;
        });
        fanGroup.addView(fanBox, new LayoutParams(-2, arrow));
        fanGroup.addView(barIcon(c, R.drawable.ic_chev_right, t.text, 0, arrow, arrowIcon, rad, L.s(R.string.fan_up), v -> changeFan(1)));
        bar.addView(fanGroup, Ui.margins(new LayoutParams(-2, btn), dp(10), 0, 0, 0));

        // A/C, AUTO e ricircolo (lo sbrinamento ha il tasto fisico); riscaldamento: sedile sinistro, volante, sedile destro
        // 1.0.0 (punto 10): icone ufficiali MG4 Clima 1.4.0, colore+sfondo secondo lo stato (non solo il testo)
        acBtn = climaBtn(c, R.drawable.clima_ac, bs(44, 64), L.s(R.string.ac_desc), v -> vehicle.toggleAc());
        autoBtn = climaBtn(c, R.drawable.clima_auto, bs(44, 64), L.s(R.string.auto_desc), v -> vehicle.toggleAuto());
        recircBtn = climaBtn(c, R.drawable.clima_ricircolo_interno, bs(32, BIG_ICON), L.s(R.string.recirc_desc), v -> vehicle.toggleRecirc());
        recircBtn.setVisibility(GONE);   // compare quando l'auto dice di supportarlo
        seatLeftBtn = heatButton(c, R.drawable.clima_sedile_riscaldato, false, L.s(R.string.seat_left), v -> heatTap("sedile sinistro", vehicle::pressSeatLeft));
        wheelBtn = climaBtn(c, R.drawable.clima_volante_riscaldato, bs(32, BIG_ICON), L.s(R.string.wheel_heat), v -> heatTap("volante", vehicle::toggleWheelHeat));
        seatRightBtn = heatButton(c, R.drawable.clima_sedile_riscaldato, true, L.s(R.string.seat_right), v -> heatTap("sedile destro", vehicle::pressSeatRight));
        grouped = prefs.groupedButtons();
        if (grouped) {
            // un pulsante per gruppo: il tocco apre il riquadro sopra la barra, la pressione lunga fa il comando principale
            climaGroup = groupButton(c, true);
            bar.addView(climaGroup, Ui.margins(new LayoutParams(groupWidth(), btn), dp(10), 0, 0, 0));
            comfortGroup = groupButton(c, false);
            comfortGroup.setVisibility(GONE);   // compare quando l'auto dice di avere almeno un comando
            bar.addView(comfortGroup, Ui.margins(new LayoutParams(groupWidth(), btn), dp(8), 0, 0, 0));
        } else {
            bar.addView(acBtn, Ui.margins(new LayoutParams(btn, btn), dp(10), 0, 0, 0));
            bar.addView(autoBtn, Ui.margins(new LayoutParams(btn, btn), dp(8), 0, 0, 0));
            bar.addView(recircBtn, Ui.margins(new LayoutParams(btn, btn), dp(8), 0, 0, 0));
            // in un gruppo unico, così con la guida a destra il sedile sinistro resta a sinistra
            LinearLayout heat = Ui.row(c);
            heat.addView(seatLeftBtn, new LayoutParams(btn, btn));
            heat.addView(wheelBtn, Ui.margins(new LayoutParams(btn, btn), dp(8), 0, 0, 0));
            heat.addView(seatRightBtn, Ui.margins(new LayoutParams(btn, btn), dp(8), 0, 0, 0));
            bar.addView(heat, Ui.margins(new LayoutParams(-2, -2), dp(8), 0, 0, 0));
        }
        // guida (0.9.5): LKA, OPD, assistente e pedale in un gruppo; nascosto se l'auto non ha nessuno dei comandi
        guidaGroup = guidaButton(c);
        guidaGroup.setVisibility(GONE);
        bar.addView(guidaGroup, Ui.margins(new LayoutParams(groupWidth(), btn), dp(8), 0, 0, 0));
        bar.addView(new View(c), new LayoutParams(dp(8), 1));

        // mini-player compatto (unico elemento elastico). Con i comandi molto grandi o la barra grande lascia il posto ai
        // pulsanti: la musica resta nel pannello Media.
        // con i gruppi c'è spazio anche con la barra grande
        boolean showMini = grouped ? Ui.K < 1.5f : !big && Ui.K < 1.25f;
        View miniDiv = null;
        if (showMini) {
            miniDiv = Ui.divider(c, t.track, big ? 72 : 48);
            bar.addView(miniDiv);
        }
        LinearLayout mini = Ui.row(c);
        mini.setGravity(Gravity.CENTER_VERTICAL);
        mini.setPadding(dp(6), 0, dp(4), 0);
        miniArt = Ui.icon(c, R.drawable.ic_radio, t.sub, 26);
        FrameLayout artBox = new FrameLayout(c);
        artBox.setBackground(Ui.round(t.chip, big ? dp(16) : tp(12)));
        artBox.addView(miniArt, new FrameLayout.LayoutParams(bs(26, 40), bs(26, 40), Gravity.CENTER));
        // 1.0.4: in "Molto grande" il riquadro dell'icona lascia il posto al testo (prima "93.8…" troncato)
        boolean tightMini = !big && Ui.K >= 1.25f;
        if (!tightMini) mini.addView(artBox, new LayoutParams(bs(48, 76), bs(48, 76)));
        LinearLayout mt = Ui.column(c);
        miniTitle = Ui.oneLine(Ui.text(c, "", bt(20.4f, 26.4f), t.text, Ui.MEDIUM));   // 1.0.6: +20%
        miniSub = Ui.oneLine(Ui.text(c, "", bt(14, 18), t.sub, Ui.REGULAR));
        mt.addView(miniTitle);
        mt.addView(miniSub, Ui.margins(new LayoutParams(-2, -2), 0, dp(2), 0, 0));
        mini.addView(mt, Ui.margins(Ui.lpWeight(0, -2, 1), dp(tightMini ? 4 : 12), 0, dp(4), 0));
        mini.setClickable(true);
        mini.setOnClickListener(v -> selectTab(TAB_MEDIA, true));
        FrameLayout mp = Ui.iconButton(c, t, R.drawable.ic_pause, t.text, 0, big ? 76 : 52, big ? 36 : 26, 26, L.s(R.string.play_pause), v -> media.playPause());
        miniPlayIcon = (ImageView) mp.getChildAt(0);
        mini.addView(mp);
        mini.addView(Ui.iconButton(c, t, R.drawable.ic_next, t.text, 0, big ? 76 : 52, big ? 34 : 24, 26, L.s(R.string.next), v -> media.skip(true)));
        // 1.0.3 (punto 7): al posto del mini-player si possono avere i preferiti del telefono o scorciatoie alle app
        String tileMode = prefs.tileMode();
        if (showMini && !Prefs.TILE_MEDIA.equals(tileMode)) {
            tileBox = Ui.row(c);
            tileBox.setGravity(Gravity.CENTER_VERTICAL);
            tileBox.setPadding(dp(6), 0, dp(4), 0);
            tileIsPhone = Prefs.TILE_PHONE.equals(tileMode);
            fillTile();
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setFillViewport(true);
            hs.addView(tileBox, new FrameLayout.LayoutParams(-2, -1));
            bar.addView(hs, Ui.lpWeight(0, -1, 1));
            if (tileIsPhone) com.mg4.launcher.svc.PhoneClient.get(c).start(phoneListener);
        } else if (showMini) {
            bar.addView(mini, Ui.lpWeight(0, -1, 1));
            miniInBar = true;   // 2.0.2 (aggiunta): serve a «Un solo player»
            // 2.0.3 (punto 7 e correzione 2c): senza mini player i tasti del clima già presenti si distribuiscono su
            // tutta la larghezza: spazi elastici tra i gruppi (nascosti finché il mini player c'è), nessun comando nuovo
            miniView = mini;
            miniDivider = miniDiv;
            barSpread.clear();
            int end = bar.indexOfChild(miniDiv != null ? miniDiv : mini);
            for (int k = end; k >= 1; k--) {
                View next = bar.getChildAt(k);
                if (next.getClass() == View.class) continue;   // il piccolo margine fisso prima della musica
                View gap = new View(c);
                gap.setVisibility(GONE);
                gap.setTag(next);   // lo spazio si apre solo davanti a un gruppo visibile
                bar.addView(gap, k, Ui.lpWeight(0, 1, 1));
                barSpread.add(gap);
            }
        }
        else bar.addView(Ui.spacer(c));

        bar.addView(Ui.divider(c, t.track, big ? 72 : 48));

        // fendinebbia (sulla MG4 si accendono solo dallo schermo); il retronebbia si può nascondere se l'auto ha il tasto
        int fog = bs(68, BIG_BTN);
        frontFogBtn = toggleIcon(c, R.drawable.ic_fog_front, L.s(R.string.fog_front), v -> vehicle.toggleFrontFog());
        frontFogBtn.setVisibility(GONE);
        bar.addView(frontFogBtn, Ui.margins(new LayoutParams(fog, fog), 0, 0, dp(8), 0));
        rearFogBtn = toggleIcon(c, R.drawable.ic_fog_rear, L.s(R.string.fog_rear), v -> vehicle.toggleRearFog());
        boolean rearFog = prefs.showRearFog();
        if (!rearFog) rearFogBtn.setVisibility(GONE);
        bar.addView(rearFogBtn, new LayoutParams(fog, fog));

        bar.addView(Ui.divider(c, t.track, big ? 72 : 48));

        // scorciatoie; 2.0.1 (SWI133 #5 punto 1): con la barra grande restano tutte, come nella barra normale
        // 0.9.6: CarPlay / Android Auto nella barra, solo con il telefono collegato
        int pj = bs(64, BIG_SHORTCUT);
        projBtn = barIcon(c, R.drawable.ic_projection, t.text, 0, pj, bs(44, BIG_ICON + 16), big ? 22 : 18 * Ui.K, "CarPlay / Android Auto",
                v -> media.openProjection());
        projBtn.setLayoutParams(Ui.margins(Ui.lp(pj, pj), dp(6), 0, 0, 0));
        projBtn.setVisibility(GONE);
        bar.addView(projBtn);
        bar.addView(shortcut(c, R.drawable.ic_phone, L.s(R.string.app_phone), "com.saicmotor.hmi.btcall", "com.saicmotor.hmi.btcall.BtCallActivity"));
        bar.addView(shortcut(c, R.drawable.ic_radio, L.s(R.string.src_radio), "com.saicmotor.hmi.radio", "com.saicmotor.hmi.radio.app.RadioHomeActivity"));
        // 1.0.0: il tasto 360 apre la 360 originale, MG4 360, un'altra app scelta, oppure è nascosto
        Cam360.Target cam = Cam360.resolve(c, prefs);
        if (cam.kind != Cam360.HIDDEN)
            // 1.0.2 (issue #23): scritta "360°" grande al posto della videocamera (non si confonde più con Video USB)
            bar.addView(shortcut(c, 0, cam.label.isEmpty() ? L.s(R.string.app_camera) : cam.label, cam.pkg, cam.cls, v -> open360(c, cam)));
        bar.addView(shortcut(c, R.drawable.ic_gear, L.s(R.string.app_settings), "com.saicmotor.hmi.systemsettings", "com.saicmotor.hmi.systemsettings.SettingsActivity"));
        // 1.0.5: Spegni la vettura (opzione, predefinito spento): stessa conferma delle impostazioni
        if (prefs.powerButton()) {
            int ps = bs(64, BIG_SHORTCUT);
            View pw = barIcon(c, R.drawable.ic_power, t.text, 0, ps, bs(30, BIG_ICON - 2), big ? 22 : 18 * Ui.K, L.s(R.string.power_off),
                    v -> PowerOff.ask(host.overlay(), t, vehicle));
            pw.setLayoutParams(Ui.margins(Ui.lp(ps, ps), dp(6), 0, 0, 0));
            bar.addView(pw);
        }
        // le app si aprono scorrendo la home verso sinistra: niente pulsante dedicato
        if (rhd) mirrorRow(bar);
        barView = bar;
        return bar;
    }

    /**
     * Guida a destra: ordine degli elementi invertito (la temperatura finisce all'estremo destro, vicino al
     * guidatore), mentre dentro ogni elemento tutto resta da sinistra a destra (frecce ‹ › comprese).
     */
    private static void mirrorRow(LinearLayout row) {
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            v.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            if (v.getLayoutParams() instanceof MarginLayoutParams) {
                MarginLayoutParams lp = (MarginLayoutParams) v.getLayoutParams();
                lp.setMarginStart(lp.leftMargin);
                lp.setMarginEnd(lp.rightMargin);
                v.setLayoutParams(lp);
            }
        }
    }

    /**
     * Blocco TPMS: "2,5 · 2,5 bar" (sinistra · destra) sotto le ruote. 1.0.2 (issue #23): niente scritta
     * Anteriori/Posteriori (si capisce dal disegno), numeri più grandi e leggibili; desc resta per l'accessibilità.
     */
    private LinearLayout tpmsBlock(Context c, String desc) {
        LinearLayout b = Ui.column(c);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        b.setContentDescription(desc);
        TextView v = Ui.oneLine(Ui.text(c, "— · — bar", 27, t.text, Ui.MEDIUM));
        v.setGravity(Gravity.CENTER);
        b.addView(v);
        // 1.3.5 (come SWI69 0.6.5): temperatura delle gomme sotto la pressione (solo con «Luci e gomme» e un valore letto)
        TextView temp = Ui.oneLine(Ui.text(c, "", 20, t.sub, Ui.REGULAR));
        temp.setGravity(Gravity.CENTER);
        temp.setVisibility(GONE);
        temp.setTag("tyreTemp");
        b.addView(temp);
        return b;
    }

    /** 1.3.5: "24° · 25°C" sotto la pressione; nascosta se l'auto non dà la temperatura (o in marcia). */
    private void showTyreTemp(float[] c) {
        // 1.4.0 (punto 4): «Temperatura delle gomme» spenta → la riga sparisce, la pressione resta uguale e centrata
        boolean on = prefs.tyreTemp();
        setTyreTemp(tpmsFront, on ? c[0] : Float.NaN, on ? c[1] : Float.NaN);
        setTyreTemp(tpmsRear, on ? c[2] : Float.NaN, on ? c[3] : Float.NaN);
        noteTyreTemp(on);
    }

    private String lastTyreLog = "";

    /** 2.0.2 (aggiunta I): gomme.temp e verifica.gomme solo quando cambia lo stato, e solo con l'interruttore acceso. */
    private void noteTyreTemp(boolean on) {
        VehicleClient.State s = lastVehicle;
        if (!on || s == null) return;
        int st = s.tireTempState;
        String state = st == 0 ? "visibili" : st == 1 ? "ultimo valido (in marcia o lettura non valida, al massimo 10 min)" : "non disponibili";
        if (state.equals(lastTyreLog)) return;
        lastTyreLog = state;
        com.mg4.launcher.svc.Diag.put("gomme.temp", state);
        com.mg4.launcher.svc.Diag.put("verifica.gomme", (st == 2 ? "· " : "✓ ") + "temperature " + state + " · interruttore acceso");
    }

    private static void setTyreTemp(LinearLayout block, float left, float right) {
        if (block == null) return;
        View x = block.findViewWithTag("tyreTemp");
        if (!(x instanceof TextView)) return;
        TextView v = (TextView) x;
        boolean ok = !Float.isNaN(left) || !Float.isNaN(right);
        v.setVisibility(ok ? VISIBLE : GONE);
        if (ok) v.setText((Float.isNaN(left) ? "—" : Math.round(left) + "°") + " · " + (Float.isNaN(right) ? "—" : Math.round(right) + "°") + "C");
    }

    private void showTpms(float[] bar, int distUnit) {
        boolean any = false;
        for (float f : bar) if (!Float.isNaN(f)) any = true;
        // spazio sempre riservato: senza dato la riga è invisibile ma occupa la stessa altezza
        tpmsRow.setVisibility(!prefs.showTpms() || !carShown ? GONE : any ? VISIBLE : INVISIBLE);
        if (!any) return;
        String unit = tyreUnit(prefs.tyreUnit(), distUnit);
        setTpms(tpmsFront, bar[0], bar[1], unit);
        setTpms(tpmsRear, bar[2], bar[3], unit);
    }

    /** Unità effettiva: scelta nelle impostazioni, oppure "Automatica" = psi se il quadro è in miglia, altrimenti bar. */
    static String tyreUnit(String pref, int distUnit) {
        if (!Prefs.TYRE_AUTO.equals(pref)) return pref;
        return distUnit == 1 ? Prefs.TYRE_PSI : Prefs.TYRE_BAR;
    }

    /** Pressione in bar convertita nell'unità scelta (bar con un decimale, kPa e psi interi). */
    static String tyreValue(float bar, String unit) {
        if (Float.isNaN(bar)) return "—";
        if (Prefs.TYRE_KPA.equals(unit)) return String.valueOf(Math.round(bar * 100f));
        if (Prefs.TYRE_PSI.equals(unit)) return String.valueOf(Math.round(bar * 14.5038f));
        return String.format(L.locale(), "%.1f", bar);
    }

    static String tyreUnitLabel(String unit) {
        return Prefs.TYRE_KPA.equals(unit) ? "kPa" : Prefs.TYRE_PSI.equals(unit) ? "psi" : "bar";
    }

    private void setTpms(LinearLayout block, float left, float right, String unit) {
        TextView v = (TextView) block.getChildAt(0);
        v.setText(tyreValue(left, unit) + " · " + tyreValue(right, unit) + " " + tyreUnitLabel(unit));
        // pressione bassa (sotto 2,0 bar): in ambra
        boolean low = (!Float.isNaN(left) && left < 2.0f) || (!Float.isNaN(right) && right < 2.0f);
        v.setTextColor(low ? 0xFFFFB020 : t.text);
    }

    /** Pulsante sedile riscaldato: icona (specchiata per il lato destro) + tre tacche per il livello. */
    private FrameLayout heatButton(Context c, int icon, boolean mirror, String desc, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setContentDescription(desc);
        f.setClickable(true);
        f.setOnClickListener(l);
        ImageView iv = Ui.icon(c, icon, t.text, 32);
        if (mirror) iv.setScaleX(-1f);
        f.addView(iv, new FrameLayout.LayoutParams(bs(32, BIG_ICON), bs(32, BIG_ICON), Gravity.CENTER_HORIZONTAL | Gravity.TOP));
        ((FrameLayout.LayoutParams) iv.getLayoutParams()).topMargin = bs(14, 20);
        LinearLayout dots = Ui.row(c);
        for (int i = 0; i < 3; i++) {
            View d = new View(c);
            d.setBackground(Ui.round(t.track, dp(3)));
            dots.addView(d, Ui.margins(new LayoutParams(bs(12, 18), bs(5, 7)), i == 0 ? 0 : bs(4, 6), 0, 0, 0));
        }
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        dl.bottomMargin = bs(14, 20);
        f.addView(dots, dl);
        styleHeat(f, -1);
        return f;
    }

    /** Livello 0..3 (sedili riscaldati): tacche e icona colorate come "caldo" (MG4 Clima 1.4.0) se accese. */
    private void styleHeat(FrameLayout f, int level) {
        Integer prev = (Integer) f.getTag();
        if (prev != null && prev == level) return;
        f.setTag(level);
        f.setAlpha(1f);
        int state = level < 0 ? 3 : level > 0 ? 2 : 0;
        int fg = climaFg(state);
        float rad = big ? 24 : 20 * Ui.K;
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(climaBg(state));
        g.setCornerRadius(dp(rad));
        if (state == 2) g.setStroke(dp(big ? 3 : 2), fg);
        f.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null));
        ((ImageView) f.getChildAt(0)).setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN);
        LinearLayout dots = (LinearLayout) f.getChildAt(1);
        for (int i = 0; i < 3; i++) dots.getChildAt(i).setBackground(Ui.round(i < level ? fg : t.track, dp(3)));
    }

    private FrameLayout toggleIcon(Context c, int icon, String desc, View.OnClickListener l) {
        FrameLayout f = barIcon(c, icon, t.text, t.chip, bs(76, BIG_BTN), bs(32, BIG_ICON), big ? 24 : 20 * Ui.K, desc, l);
        styleToggle(f, -1);
        return f;
    }

    /** state: 1 acceso, 0 spento, -1 sconosciuto/non disponibile (attenuato). onColor = colore dell'icona da acceso. */
    private void styleToggle(View v, int state) {
        styleToggle(v, state, 0);
    }

    // ---- MG4 Clima 1.4.0 (punto 10): icone e colori ufficiali del pacchetto clima -------------

    /** Colore icona/testo per stato: 0 spento, 1 acceso (blu), 2 caldo (riscaldamenti, arancio), 3 non disponibile. */
    private int climaFg(int state) {
        switch (state) {
            case 1: return getContext().getColor(R.color.clima_acceso);
            case 2: return getContext().getColor(R.color.clima_caldo);
            case 3: return getContext().getColor(R.color.clima_non_disponibile);
            default: return getContext().getColor(R.color.clima_spento);
        }
    }

    /** Colore di sfondo per stato (vedi climaFg). */
    private int climaBg(int state) {
        switch (state) {
            case 1: return getContext().getColor(R.color.clima_acceso_sfondo);
            case 2: return getContext().getColor(R.color.clima_caldo_sfondo);
            default: return getContext().getColor(R.color.clima_spento_sfondo);
        }
    }

    /** Pulsante-icona del clima (bottone della barra): sfondo e icona colorati secondo lo stato, bordo se acceso/caldo. */
    private FrameLayout climaBtn(Context c, int icon, int iconSize, String desc, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setContentDescription(desc);
        ImageView iv = new ImageView(c);
        iv.setImageResource(icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        f.addView(iv, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        f.setClickable(true);
        f.setOnClickListener(l);
        styleClima(f, 3);
        return f;
    }

    /** Colora un pulsante-icona del clima secondo lo stato (0 spento, 1 acceso, 2 caldo, 3 non disponibile). */
    private void styleClima(View v, int state) {
        Integer prev = (Integer) v.getTag();
        if (prev != null && prev == state) return;
        v.setTag(state);
        v.setAlpha(1f);
        float rad = big ? 24 : 20 * Ui.K;
        int bg = climaBg(state), fg = climaFg(state);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(rad));
        if (state == 1 || state == 2) g.setStroke(dp(big ? 3 : 2), fg);
        v.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null));
        ImageView iv = v instanceof FrameLayout ? (ImageView) ((FrameLayout) v).getChildAt(0) : null;
        if (iv != null) iv.setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN);
    }

    private void styleToggle(View v, int state, int onColor) {
        boolean on = state == 1;
        Integer prev = (Integer) v.getTag();
        if (prev != null && prev == state) return;
        v.setTag(state);
        v.setAlpha(state < 0 ? 0.45f : 1f);
        float rad = big ? 24 : 20 * Ui.K;
        if (onColor != 0) {
            // fendinebbia: icona colorata come la spia del quadro (verde anteriori, ambra posteriori)
            v.setBackground(Ui.pressable(getContext(), t.chip, rad, t));
            ((ImageView) ((FrameLayout) v).getChildAt(0)).setColorFilter(on ? onColor : t.text);
            return;
        }
        v.setBackground(on ? Ui.round(t.text, dp(rad)) : Ui.pressable(getContext(), t.chip, rad, t));
        if (v instanceof TextView) ((TextView) v).setTextColor(on ? t.panel : t.text);
        else ((ImageView) ((FrameLayout) v).getChildAt(0)).setColorFilter(on ? t.panel : t.text);
    }

    /**
     * Scorciatoia a un'app originale. Se l'attività esatta non c'è si apre l'app principale; se manca anche quella il
     * pulsante resta attenuato e non fa nulla. icon = 0: scritta "360°" al posto dell'icona.
     */
    private View shortcut(Context c, int icon, String desc, String pkg, String cls) {
        return shortcut(c, icon, desc, pkg, cls, null);
    }

    /** 1.0.9: tasto con un'azione sua (il 360): non si spegne se l'app non si apre, perché l'azione prova a sistemarla. */
    private View shortcut(Context c, int icon, String desc, String pkg, String cls, View.OnClickListener own) {
        int size = bs(64, BIG_SHORTCUT);
        View.OnClickListener l = own != null ? own : v -> host.launch(pkg, cls);
        View f;
        if (icon == 0) {
            TextView tv = Ui.text(c, "360°", bt(22, 30), t.text, Ui.MEDIUM);
            tv.setGravity(Gravity.CENTER);
            tv.setLetterSpacing(-0.02f);
            tv.setBackground(Ui.pressable(c, 0, big ? 22 : 18 * Ui.K, t));
            tv.setContentDescription(desc);
            tv.setClickable(true);
            tv.setOnClickListener(l);
            f = tv;
        } else {
            f = barIcon(c, icon, t.text, 0, size, bs(30, BIG_ICON - 2), big ? 22 : 18 * Ui.K, desc, l);
        }
        f.setLayoutParams(Ui.margins(Ui.lp(size, size), dp(6), 0, 0, 0));
        if (own == null && !host.canLaunch(pkg, cls)) {
            f.setAlpha(0.35f);
            f.setClickable(false);
            f.setOnClickListener(null);
        }
        return f;
    }

    // ---- 1.0.9: retromarcia senza telecamera (solo log: la telecamera in retromarcia la apre il sistema) ------------
    private boolean wasReverse;
    private final Runnable reverseCheck = () -> {
        VehicleClient.State v = lastVehicle;
        if (v == null || v.gearRaw != 2) return;
        Context app = getContext().getApplicationContext();
        new Thread(() -> {
            String top = com.mg4.launcher.svc.StartGuard.topPackage(app);
            // 1.1.0: contano anche MG4 360, le app 360 sostitutive (MG4 Camera Mod) e l'app scelta nel tasto 360
            if (com.mg4.launcher.svc.OrigCamera.isAnyCamera(app, top)) return;
            // 1.4.3 (punto 3b): la telecamera c'è già stata in questa R (anche come finestra sopra le altre)
            if (com.mg4.launcher.svc.RetroNet.cameraSeenInReverse()) return;
            String sub = com.mg4.launcher.svc.OrigCamera.substitute(app);
            com.mg4.launcher.svc.Diag.put("retro.nessunaTelecamera", "marcia R (" + v.gearRaw + ") da 6 s · davanti " + top
                    + " · telecamera originale " + com.mg4.launcher.svc.OrigCamera.read(app).text()
                    + " · app 360 sostitutiva " + (sub == null ? "nessuna" : sub));
        }, "mg4-retro").start();
    };

    /** Inserita la R: dopo 3 s si guarda se davanti c'è una telecamera (con il launcher visibile, che legge la marcia). */
    private void checkReverseCamera(VehicleClient.State s) {
        boolean rev = s.gearRaw == 2;
        if (rev && !wasReverse) {
            // 1.2.2 (PR #56 di lukeet332): la telecamera del riquadro si stacca subito (la retrocamera è un'altra cosa)
            IndicatorCam.releaseActive("retromarcia");
            // 1.2.0: la telecamera originale si apre in circa 5 s: attesa 6 s prima di scrivere retro.nessunaTelecamera
            postDelayed(reverseCheck, 6000);
        }
        if (!rev) removeCallbacks(reverseCheck);
        wasReverse = rev;
    }

    /**
     * 1.0.9: tasto 360. Con la 360 originale prima si controlla che sia davvero attiva (e si riaccende se un'altra app
     * l'aveva spenta e MG4 360 non c'è). 1.4.4 (punto 3): con un'app scelta, se non si apre, solo un avviso (nessun
     * ripiego sull'originale). Una riga di log a ogni pressione (barra.tasto360): cosa ha aperto ed esito.
     */
    private void open360(Context c, Cam360.Target cam) {
        Context app = c.getApplicationContext();
        // 1.1.1: la telecamera del riquadro si stacca prima di aprire la vista 360 (le telecamere sono le stesse)
        IndicatorCam.releaseActive("tasto 360");
        new Thread(() -> {
            String state = cam.kind == Cam360.ORIGINAL ? com.mg4.launcher.svc.OrigCamera.ensure(app, "tasto 360").text()
                    : com.mg4.launcher.svc.OrigCamera.read(app).text();
            post(() -> {
                String what = cam.kind == Cam360.ORIGINAL ? "360 originale" : cam.kind == Cam360.MG4 ? "MG4 360 " + cam.pkg : "app " + cam.pkg;
                String res;
                try {
                    boolean can = host.canLaunch(cam.pkg, cam.cls);
                    // 1.4.2 (punto 1d): la telecamera aperta dall'utente è protetta finché la chiude lui o l'auto
                    // (segnata prima di aprirla: se compare subito, la protezione «in arrivo» non resta appesa)
                    if (can) com.mg4.launcher.svc.Front.noteUser360(cam.pkg);
                    host.launch(cam.pkg, cam.cls);
                    res = can ? "aperta" : "NON apribile (attività non trovata o spenta)";
                } catch (Throwable e) {
                    res = "non aperta: " + e.getClass().getSimpleName();
                }
                com.mg4.launcher.svc.Diag.put("barra.tasto360", "premuto → " + what + " · " + res + " · originale " + state);
                // 1.4.4 (punto 3): niente più ripiego sull'originale. Il tasto 360 apre solo la scelta «Telecamera»; se
                // l'app scelta non si apre, solo un avviso breve e una riga di log
                if (cam.kind != Cam360.MG4 && cam.kind != Cam360.APP) return;
                if (!res.equals("aperta")) {
                    notOpened(app, what, res);
                    return;
                }
                postDelayed(() -> new Thread(() -> {
                    String top = com.mg4.launcher.svc.StartGuard.topPackage(app);
                    if (cam.pkg.equals(top)) return;
                    // 1.4.3 (punto 2a): l'app scelta può mostrarsi come finestra sopra le altre (MG4 Camera Mod, MG4 Vista)
                    String wins = com.mg4.launcher.svc.SysWindows.dumpWindows(1500);
                    if (wins != null && com.mg4.launcher.svc.SysWindows.visiblePackages(wins).contains(cam.pkg)) return;
                    // nel frattempo è partita la retrocamera (o c'è già un'altra telecamera davanti): niente avviso
                    if (com.mg4.launcher.svc.OrigCamera.isAnyCamera(app, top)) return;
                    post(() -> notOpened(app, what, "non davanti dopo 3 s (davanti " + top + ")"));
                }, "mg4-tasto360").start(), 3000);
            });
        }, "mg4-tasto360").start();
    }

    /**
     * 1.4.4 (punto 3): l'app scelta per il tasto 360 non si è aperta. Nessuna telecamera aperta al suo posto: un avviso
     * breve (mai in R, nei 3 s dopo o sopra una telecamera) e la riga barra.tasto360 con l'esito.
     */
    private void notOpened(Context app, String what, String why) {
        boolean blocked = com.mg4.launcher.svc.Front.blockReason(app, false) != null;
        com.mg4.launcher.svc.Diag.put("barra.tasto360", what + " " + why + " · nessun ripiego sull'originale · "
                + (blocked ? "avviso non mostrato (R o telecamera davanti)" : "avviso mostrato"));
        if (blocked) return;
        try {
            android.widget.Toast.makeText(app, L.s(R.string.cam360_not_open), android.widget.Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
    }

    // =========================================================================================
    // Gruppi Clima / Comfort (0.8.2): grafica come gli esempi approvati (esempio-barra, -clima-aperto, -comfort-aperto)
    // =========================================================================================

    private static final int HEAT = 0xFFFF7A3D;
    private static final int CLIMA = 0, COMFORT = 1, GUIDA = 2;

    private int groupWidth() {
        return bs(76, BIG_BTN);
    }

    /**
     * Pulsante del gruppo, grande come AUTO: Clima = "A/C" + icona ricircolo, Comfort = sedile + volante (arancioni se
     * accesi). Sotto, un puntino per ogni comando acceso (bianchi per Clima, arancioni per Comfort).
     */
    private FrameLayout groupButton(Context c, boolean clima) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.pressable(c, t.chip, big ? 24 : 20 * Ui.K, t));
        f.setContentDescription(L.s(clima ? R.string.group_clima : R.string.group_comfort));
        f.setClickable(true);
        LinearLayout content = Ui.row(c);
        content.setGravity(Gravity.CENTER);
        int ic = bs(22, 32);
        if (clima) {
            content.addView(Ui.text(c, "A/C", bt(15, 21), t.text, Ui.MEDIUM));
            content.addView(Ui.icon(c, R.drawable.clima_ricircolo_interno, t.text, 22), Ui.margins(new LayoutParams(ic, ic), bs(5, 7), 0, 0, 0));
        } else {
            content.addView(Ui.icon(c, R.drawable.clima_sedile_riscaldato, t.text, 22), new LayoutParams(ic, ic));
            content.addView(Ui.icon(c, R.drawable.clima_volante_riscaldato, t.text, 22), Ui.margins(new LayoutParams(ic, ic), bs(10, 14), 0, 0, 0));
        }
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        cl.bottomMargin = bs(8, 12);
        f.addView(content, cl);
        LinearLayout dots = Ui.row(c);
        dots.setGravity(Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            View d = new View(c);
            d.setBackground(Ui.round(clima ? t.text : HEAT, dp(3)));
            d.setVisibility(GONE);
            dots.addView(d, Ui.margins(new LayoutParams(bs(6, 9), bs(6, 9)), i == 0 ? 0 : bs(4, 6), 0, 0, 0));
        }
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        dl.bottomMargin = bs(9, 14);
        f.addView(dots, dl);
        if (clima) climaDots = dots;
        else comfortDots = dots;
        f.setOnClickListener(v -> openGroup(clima ? CLIMA : COMFORT));
        f.setOnLongClickListener(v -> {
            if (clima) vehicle.toggleAc();
            else if (rhd) vehicle.pressSeatRight();   // pressione lunga: sedile del guidatore
            else vehicle.pressSeatLeft();
            return true;
        });
        return f;
    }

    private static void showDots(LinearLayout dots, int on) {
        for (int i = 0; i < dots.getChildCount(); i++) dots.getChildAt(i).setVisibility(i < on ? VISIBLE : GONE);
    }

    private void styleGroups(VehicleClient.State s) {
        int recirc = s.loopMode < 0 ? -1 : s.loopMode == 0 ? 1 : 0;
        showDots(climaDots, (s.acOn == 1 ? 1 : 0) + (s.autoOn == 1 ? 1 : 0) + (recirc == 1 ? 1 : 0));
        climaGroup.setAlpha(s.acOn < 0 && s.autoOn < 0 ? 0.45f : 1f);
        boolean seatOn = s.seatLeft > 0 || s.seatRight > 0;
        showDots(comfortDots, (s.seatLeft > 0 ? 1 : 0) + (s.wheelHeat > 0 ? 1 : 0) + (s.seatRight > 0 ? 1 : 0));
        LinearLayout icons = (LinearLayout) comfortGroup.getChildAt(0);
        ((ImageView) icons.getChildAt(0)).setColorFilter(seatOn ? HEAT : t.text);
        ((ImageView) icons.getChildAt(1)).setColorFilter(s.wheelHeat > 0 ? HEAT : t.text);
        icons.getChildAt(0).setVisibility(s.seatLeft >= 0 || s.seatRight >= 0 ? VISIBLE : GONE);
        icons.getChildAt(1).setVisibility(s.wheelHeat >= 0 ? VISIBLE : GONE);
        boolean any = s.seatLeft >= 0 || s.seatRight >= 0 || s.wheelHeat >= 0;
        comfortGroup.setVisibility(any ? VISIBLE : GONE);
        updateBarMusic();   // 2.0.3: gli spazi della barra seguono i gruppi visibili
    }

    /** Icona del ricircolo come l'app clima originale: interno, aria esterna o automatico. */
    static int recircRes(int loopMode) {
        return ClimaIcone.ricircolo(loopMode);
    }

    private void setRecircIcon(int loopMode) {
        int res = recircRes(loopMode);
        if (res == recircIcon) return;
        recircIcon = res;
        ((ImageView) recircBtn.getChildAt(0)).setImageResource(res);
        if (climaGroup != null) {
            LinearLayout content = (LinearLayout) climaGroup.getChildAt(0);
            if (content.getChildCount() > 1) ((ImageView) content.getChildAt(1)).setImageResource(res);
        }
    }

    static String recircName(int loopMode) {
        return loopMode == 0 ? L.s(R.string.recirc_in) : loopMode == 1 ? L.s(R.string.recirc_out) : loopMode == 2 ? "Auto" : "—";
    }

    /** Pulsante del gruppo Guida: icona della strada con le corsie (il volante si confonde col riscaldamento), un puntino per ogni aiuto acceso (LKA, OPD, ACC/TJA). */
    private FrameLayout guidaButton(Context c) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.pressable(c, t.chip, big ? 24 : 20 * Ui.K, t));
        f.setContentDescription(L.s(R.string.group_guida));
        f.setClickable(true);
        int ic = bs(28, 40);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ic, ic, Gravity.CENTER);
        cl.bottomMargin = bs(8, 12);
        f.addView(Ui.icon(c, R.drawable.ic_lanes, t.text, 28), cl);
        guidaDots = Ui.row(c);
        guidaDots.setGravity(Gravity.CENTER);
        for (int i = 0; i < 4; i++) {
            View d = new View(c);
            // 1.2.2: il quarto puntino è il riscaldamento della batteria, ROSSO (come il puntino caldo dei sedili)
            d.setBackground(Ui.round(i == 3 ? Confirm.DANGER : t.text, dp(3)));
            d.setVisibility(GONE);
            guidaDots.addView(d, Ui.margins(new LayoutParams(bs(6, 9), bs(6, 9)), i == 0 ? 0 : bs(4, 6), 0, 0, 0));
        }
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        dl.bottomMargin = bs(9, 14);
        f.addView(guidaDots, dl);
        f.setOnClickListener(v -> openGroup(GUIDA));
        return f;
    }

    /** 1.3.0 (punto 6): voce del gruppo Guida da mostrare (il riscaldamento ha anche l'impostazione di sempre). */
    private boolean gd(String id) {
        return prefs.guidaItems().contains(id) && (!Prefs.GD_HEAT.equals(id) || prefs.heatGuidaButton());
    }

    private Boolean hasProfiles;

    /** Profili salvati: letti una volta per home (la home si ricostruisce quando cambiano), non a ogni lettura dell'auto. */
    private boolean profilesExist() {
        if (hasProfiles == null) hasProfiles = !com.mg4.launcher.svc.DriveProfiles.load(getContext()).isEmpty();
        return hasProfiles;
    }

    /** Ordine delle voci del gruppo Guida aperto (letto all'apertura). */
    private java.util.List<String> guidaShown = new java.util.ArrayList<>();

    private void styleGuida(VehicleClient.State s) {
        // 1.3.0 (punto 6): solo le voci scelte (Impostazioni → Guida); nascoste tutte = niente pulsante Guida
        boolean any = gd(Prefs.GD_LKA) && s.lka >= 0 || gd(Prefs.GD_OPD) && s.opd >= 0 || gd(Prefs.GD_ACC) && s.accTja >= 0
                || gd(Prefs.GD_PEDAL) && (s.pedal >= 0 || s.powertrain >= 0 || s.steering >= 0) || gd(Prefs.GD_MODE) && s.driveMode >= 0
                || gd(Prefs.GD_REGEN) && s.regen >= 0 || gd(Prefs.GD_HEAT) && VehicleClient.heatValid(s.batteryHeat)
                || gd(Prefs.GD_PROFILES) && profilesExist()
                || gd(Prefs.GD_BEAM) && s.autoBeam >= 0 || gd(Prefs.GD_SIGNS) && s.signs >= 0;
        guidaGroup.setVisibility(prefs.showAssist() && any ? VISIBLE : GONE);
        updateBarMusic();   // 2.0.3: gli spazi della barra seguono i gruppi visibili
        int aids = (s.lka == 1 ? 1 : 0) + (s.opd == 1 ? 1 : 0) + (s.accTja == 1 || s.accTja == 2 ? 1 : 0);
        for (int i = 0; i < 3; i++) guidaDots.getChildAt(i).setVisibility(i < aids ? VISIBLE : GONE);
        // 1.2.2: puntino rosso se il riscaldamento della batteria è acceso e sta nel gruppo Guida
        boolean heatDot = gd(Prefs.GD_HEAT) && VehicleClient.heatValid(s.batteryHeat) && VehicleClient.heatOn(s.batteryHeat);
        guidaDots.getChildAt(3).setVisibility(heatDot ? VISIBLE : GONE);
    }

    static String accName(int v) {
        return v == 1 ? "ACC" : v == 2 ? "TJA" : v == 4 ? "OFF" : "—";
    }

    /** 1.4.3 (punto 6): ACC/TJA anche in marcia (mai in R): niente più «solo da fermo». */
    private void guidaTap(boolean pedal) {
        int r = vehicle.cycleAccTja();
        if (r == VehicleClient.ACC_REVERSE)
            android.widget.Toast.makeText(getContext(), L.s(R.string.acc_reverse), android.widget.Toast.LENGTH_LONG).show();
    }

    /** 1.2.0 (punto 10): nome di un valore di modalità, recupero o voce Custom (come l'app Impostazioni veicolo). */
    static String driveName(int kind, int v) {
        switch (kind) {
            case VehicleClient.DRV_MODE:
                return L.s(v == 2 ? R.string.drv_eco : v == 3 ? R.string.drv_normal : v == 4 ? R.string.drv_sport : v == 6 ? R.string.drv_snow : R.string.drv_custom);
            case VehicleClient.DRV_REGEN:
                return L.s(v == 0 ? R.string.drv_low : v == 1 ? R.string.drv_medium : v == 2 ? R.string.drv_high : R.string.drv_adaptive);
            case VehicleClient.DRV_POWER:
                return L.s(v == 1 ? R.string.drv_eco : v == 2 ? R.string.drv_normal : R.string.drv_sport);
            case VehicleClient.DRV_STEER:
                return L.s(v == 1 ? R.string.drv_comfort : v == 2 ? R.string.drv_normal : R.string.drv_sport);
            default:
                return L.s(v == 1 ? R.string.drv_comfort : v == 0 ? R.string.drv_normal : R.string.drv_sport);
        }
    }

    private boolean driveBusy;

    /**
     * 1.2.0 (punto 10): un tocco su una modalità, un livello di recupero o una voce Custom. Il valore vero si rilegge
     * nel comando (VehicleClient.setDriveSync); il messaggio dice il vero se l'auto non l'accetta.
     */
    private void driveTap(int kind, int value) {
        if (driveBusy) return;
        driveBusy = true;
        vehicle.setDrive(kind, value, "tocco sulla home", (val, res) -> {
            driveBusy = false;
            if (popup != null) popup.refresh(vehicle.last());
            int msg = res == VehicleClient.DRV_REFUSED ? R.string.drv_refused : res == VehicleClient.DRV_LOCKED ? R.string.drv_regen_locked
                    : res == VehicleClient.DRV_NOT_STOPPED ? R.string.guida_stopped : res == VehicleClient.DRV_UNAVAILABLE ? R.string.drv_refused : 0;
            if (msg != 0) android.widget.Toast.makeText(getContext(), L.s(msg), android.widget.Toast.LENGTH_LONG).show();
        });
    }

    /** 1.2.0: un tocco sulla home rimanda la ripresa dell'app nel riquadro (non si ruba il fuoco mentre la si usa). */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) NavWindow.launcherTouched();
        return super.dispatchTouchEvent(ev);
    }

    /**
     * 1.3.0 (punto 4): icona del meteo PRIMA della temperatura esterna (al posto del termometro) e una parola accanto.
     * Senza dato recente resta il termometro come prima; gelo e caldo vengono dalla temperatura dell'auto.
     */
    private void updateWeather() {
        if (outIcon == null || wxTv == null) return;
        int k = prefs.weather() ? com.mg4.launcher.svc.Weather.icon(lastOutside) : com.mg4.launcher.svc.Weather.NONE;
        if (k == wxShown) return;
        wxShown = k;
        if (k < 0) {
            outIcon.setImageResource(R.drawable.ic_thermo);
            outIcon.setColorFilter(t.text);
            wxTv.setVisibility(GONE);
            return;
        }
        outIcon.clearColorFilter();
        outIcon.setImageDrawable(new WeatherIcon(k));
        wxTv.setText(L.s(WX_WORDS[k]));
        wxTv.setVisibility(VISIBLE);
    }

    /** Parola di ogni icona (stesso ordine di Weather.CLEAR … Weather.HOT). */
    public static final int[] WX_WORDS = {R.string.wx_clear, R.string.wx_clear, R.string.wx_partly, R.string.wx_cloudy,
            R.string.wx_rain, R.string.wx_storm, R.string.wx_snow, R.string.wx_fog, R.string.wx_wind, R.string.wx_frost, R.string.wx_hot};

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        com.mg4.launcher.svc.Weather.setListener(this::updateWeather);
        // 1.3.9 (punto 1.6): al collegamento del telefono AaConnect chiede alla home di rifare il conto del riquadro
        com.mg4.launcher.svc.AaConnect.homeRetry = aaRetry;
    }

    private final java.util.concurrent.Callable<String> aaRetry = () -> {
        MediaClient.State m = HomeView.this.media == null ? null : HomeView.this.media.last();
        updateAaWindow(m);
        return aaWin != null ? null : aaBlock(m);
    };

    /** 1.3.9: perché il riquadro di Android Auto / CarPlay non si apre adesso (null = si può aprire). */
    private String aaBlock(MediaClient.State m) {
        if (mapFrame == null) return "pannello mappe non ancora creato";
        if (m == null) return "stato dei media non ancora letto";
        int type = m.deviceType == MediaClient.DEV_AAUTO ? 0 : m.deviceType == MediaClient.DEV_CARPLAY ? 1 : -1;
        VehicleClient.State v = lastVehicle;
        if (!prefs.aaWindow()) return "riquadro mappe del launcher non scelto";
        if (type < 0) return "telefono non ancora letto dalla home";
        if (aaSuspended[type]) return "sospeso dopo 3 errori";
        if (SystemClock.uptimeMillis() < aaRetryAt[type]) return "attesa di 30 s dopo un errore";
        if (!mapShown()) return "pannello mappe non visibile";
        if (v != null && v.gearRaw == 2) return "retromarcia";
        if (inCall()) return "chiamata";
        if (getWindowVisibility() != VISIBLE) return "home non visibile";
        return null;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (com.mg4.launcher.svc.AaConnect.homeRetry == aaRetry) com.mg4.launcher.svc.AaConnect.homeRetry = null;
        turnFront(false);   // 2.0.5 (punto 2): nessun ascoltatore resta appeso
        removeCallbacks(simTick);
        removeCallbacks(progressTick);
        removeCallbacks(reverseCheck);
        vehicle.clearPowerListener(powerListener);   // 1.0.7: solo se è ancora la nostra (la home nuova ha la sua)
        super.onDetachedFromWindow();
        // 1.0.6: la chiusura del riquadro (Clima/Comfort/Guida) si rimanda: togliere un'altra vista dalla radice mentre
        // Android sta staccando le viste (home ricostruita o attività chiusa) mandava in errore il launcher (NPE)
        if (popup != null) {
            GroupPopup p = popup;
            popup = null;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(p::close);
        }
        if (tileIsPhone || sideFavBox != null) {
            tileIsPhone = false;
            sideFavBox = null;
            com.mg4.launcher.svc.PhoneClient.get(getContext()).stop(phoneListener);
        }
    }

    // =========================================================================================
    // 1.0.3 (punto 7): riquadro in basso configurabile — preferiti del telefono o scorciatoie alle app
    // =========================================================================================

    private LinearLayout tileBox;
    private boolean tileIsPhone;
    private Boolean tilePhoneShown;
    private final com.mg4.launcher.svc.PhoneClient.Listener phoneListener = () -> {
        boolean conn = com.mg4.launcher.svc.PhoneClient.get(getContext()).phoneConnected();
        if (tilePhoneShown == null || tilePhoneShown != conn) fillTile();
        if (sidePhoneShown == null || sidePhoneShown != conn) fillSideFavs();
    };

    private void fillTile() {
        if (tileBox == null) return;
        Context c = getContext();
        tileBox.removeAllViews();
        // 2.0.1 (punto 1b, issue #77 e SWI133 #5): le scorciatoie hanno il riquadro dei tasti della barra (76, grande 112)
        int h = bs(76, BIG_BTN);
        float rad = big ? 24 : 20 * Ui.K;
        if (tileIsPhone) {
            com.mg4.launcher.svc.PhoneClient pc = com.mg4.launcher.svc.PhoneClient.get(c);
            boolean conn = pc.phoneConnected();
            tilePhoneShown = conn;
            java.util.List<String[]> favs = prefs.tileContacts();
            com.mg4.launcher.svc.Diag.put("home.riquadro", "Preferiti telefono · " + favs.size() + " preferiti · telefono "
                    + (conn ? "collegato" : "non collegato"));
            if (!conn) {
                tileBox.addView(tileHint(c, R.drawable.ic_phone, L.s(R.string.tile_connect_phone), h, rad,
                        v -> host.launch("com.saicmotor.hmi.btcall", "com.saicmotor.hmi.btcall.BtCallActivity")));
                return;
            }
            if (favs.isEmpty()) {
                tileBox.addView(tileHint(c, R.drawable.ic_phone, L.s(R.string.tile_hint_contacts), h, rad, v -> host.openSettings()));
                return;
            }
            for (int i = 0; i < favs.size(); i++) {
                String[] f = favs.get(i);
                LinearLayout chip = Ui.row(c);
                chip.setPadding(dp(6), 0, tp(16), 0);
                chip.setBackground(Ui.pressable(c, t.chip, rad, t));
                chip.setClickable(true);
                chip.setContentDescription(f[0]);
                TextView ini = Ui.text(c, initials(f[0]), bt(16, 22), t.text, Ui.MEDIUM);
                ini.setGravity(Gravity.CENTER);
                ini.setBackground(Ui.round(t.overlay, dp(100)));
                int ic = h - dp(12);
                chip.addView(ini, new LayoutParams(ic, ic));
                TextView nm = Ui.oneLine(Ui.text(c, firstName(f[0]), bt(16, 22), t.text, Ui.MEDIUM));
                nm.setMaxWidth(dp(big ? 180 : 140));
                chip.addView(nm, Ui.margins(new LayoutParams(-2, -2), dp(10), 0, 0, 0));
                chip.setOnClickListener(v -> pc.call(f[1], ok -> {
                    if (!ok) android.widget.Toast.makeText(getContext(), L.s(R.string.tile_call_failed), android.widget.Toast.LENGTH_SHORT).show();
                }));
                tileBox.addView(chip, Ui.margins(new LayoutParams(-2, h), i == 0 ? 0 : dp(8), 0, 0, 0));
            }
            return;
        }
        java.util.List<String> pkgs = prefs.tileApps();
        android.content.pm.PackageManager pm = c.getPackageManager();
        int shown = 0;
        for (String pkg : pkgs) {
            android.graphics.drawable.Drawable icon;
            String label;
            try {
                if (pm.getLaunchIntentForPackage(pkg) == null) continue;   // app tolta o non apribile: si salta
                android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                // 2.0.1 (regola «Icone col tema»): app MG4 con la variante del tema, le altre con l'icona originale
                com.mg4.launcher.apps.ThemedIcon.Pick pick = com.mg4.launcher.apps.ThemedIcon.pick(c, pkg, null, t.day);
                if (pick == null) continue;
                icon = pick.icon;
                label = String.valueOf(pm.getApplicationLabel(ai));
            } catch (Exception e) {
                continue;
            }
            FrameLayout b = new FrameLayout(c);
            b.setBackground(Ui.pressable(c, t.chip, rad, t));
            b.setClickable(true);
            b.setContentDescription(label);
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int is = bs(48, 70);   // 2.0.1: icona dell'app nel riquadro da 76 (grande 112), come i tasti accanto
            b.addView(iv, new FrameLayout.LayoutParams(is, is, Gravity.CENTER));
            b.setOnClickListener(v -> host.launch(pkg, null));
            tileBox.addView(b, Ui.margins(new LayoutParams(h, h), shown == 0 ? 0 : dp(8), 0, 0, 0));
            shown++;
        }
        com.mg4.launcher.svc.Diag.put("home.riquadro", "Scorciatoie app · " + shown + " di " + pkgs.size() + " apribili");
        if (shown == 0) tileBox.addView(tileHint(c, R.drawable.ic_app, L.s(R.string.tile_hint_apps), h, rad, v -> host.openSettings()));
    }

    private View tileHint(Context c, int icon, String text, int h, float rad, View.OnClickListener l) {
        LinearLayout chip = Ui.row(c);
        chip.setPadding(tp(16), 0, tp(18), 0);
        chip.setBackground(Ui.pressable(c, t.chip, rad, t));
        chip.setClickable(true);
        chip.setOnClickListener(l);
        chip.addView(Ui.icon(c, icon, t.sub, bs(24, 32) / 1), new LayoutParams(bs(24, 32), bs(24, 32)));
        chip.addView(Ui.oneLine(Ui.text(c, text, bt(16, 20), t.sub, Ui.MEDIUM)), Ui.margins(new LayoutParams(-2, -2), dp(10), 0, 0, 0));
        chip.setLayoutParams(new LayoutParams(-2, h));
        return chip;
    }

    private static String initials(String name) {
        StringBuilder sb = new StringBuilder();
        for (String w : name.trim().split("\\s+")) {
            if (w.isEmpty()) continue;
            int cp = w.codePointAt(0);
            if (Character.isLetterOrDigit(cp)) sb.appendCodePoint(Character.toUpperCase(cp));
            if (sb.length() >= 2) break;
        }
        return sb.length() == 0 ? "?" : sb.toString();
    }

    private static String firstName(String name) {
        String n = name.trim();
        int sp = n.indexOf(' ');
        return sp > 0 && sp < n.length() - 1 ? n.substring(0, sp) : n;
    }

    /** 1.0.0: chiude il riquadro Clima/Comfort/Guida, se aperto (tasto Home). True se c'era. */
    public boolean closePopup() {
        if (popup == null) return false;
        popup.close();
        return true;
    }

    private void openGroup(int kind) {
        if (popup != null) popup.close();
        popup = new GroupPopup(kind);
        popup.show();
    }

    /** Schermo scurito tranne il pulsante del gruppo aperto, che resta in chiaro con il bordo (bianco o arancione). */
    private final class Dimmer extends FrameLayout {
        final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        final android.graphics.RectF hole = new android.graphics.RectF();
        final android.graphics.Path path = new android.graphics.Path();
        int ring;
        float radius;

        Dimmer(Context c) {
            super(c);
            setWillNotDraw(false);
        }

        @Override
        public boolean dispatchTouchEvent(android.view.MotionEvent event) {
            if (popup != null) popup.touched();
            return super.dispatchTouchEvent(event);
        }

        @Override
        protected void dispatchDraw(android.graphics.Canvas cv) {
            path.reset();
            path.setFillType(android.graphics.Path.FillType.EVEN_ODD);
            path.addRect(0, 0, getWidth(), getHeight(), android.graphics.Path.Direction.CW);
            if (!hole.isEmpty()) path.addRoundRect(hole, radius, radius, android.graphics.Path.Direction.CW);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(t.day ? 0x80000000 : 0x99000000);
            cv.drawPath(path, p);
            if (!hole.isEmpty()) {
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(dp(3));
                p.setColor(ring);
                android.graphics.RectF r = new android.graphics.RectF(hole);
                r.inset(-dp(2), -dp(2));
                cv.drawRoundRect(r, radius + dp(2), radius + dp(2), p);
            }
            super.dispatchDraw(cv);
        }
    }

    /**
     * Riquadro sopra la barra con le caselle grandi, come negli esempi: titolo a sinistra, "tocca fuori per chiudere" a
     * destra, nessuna X, punta verso il pulsante. Si chiude toccando fuori o da solo dopo 6 secondi senza tocchi.
     */
    private final class GroupPopup {
        private static final long AUTO_CLOSE_MS = 6000;
        /** clima: caselle bianche quando accese (Clima e Guida); altrimenti arancioni (Comfort). */
        final boolean clima, guida, expandedClimate;
        final Dimmer catcher;
        final LinearLayout card;
        LinearLayout tiles;
        android.widget.ScrollView climateScroll;
        final View arrow;
        final Runnable closer = this::close;
        final java.util.List<FrameLayout> tileViews = new java.util.ArrayList<>();

        GroupPopup(int kind) {
            this.clima = kind != COMFORT;
            this.guida = kind == GUIDA;
            this.expandedClimate = kind == CLIMA;
            Context c = getContext();
            catcher = new Dimmer(c);
            catcher.ring = clima ? t.text : HEAT;
            catcher.radius = dp(big ? 24 : 20 * Ui.K);
            catcher.setClickable(true);
            catcher.setOnClickListener(v -> close());
            card = Ui.column(c);
            card.setClickable(true);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(t.panel);
            bg.setCornerRadius(dp(28));
            bg.setStroke(dp(1), t.track);
            card.setBackground(bg);
            card.setPadding(dp(32), dp(24), dp(32), dp(30));
            LinearLayout head = Ui.row(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = Ui.text(c, L.s(guida ? R.string.group_guida : clima ? R.string.group_clima : R.string.group_comfort).toUpperCase(L.locale()), 16, t.sub, Ui.MEDIUM);
            title.setLetterSpacing(0.12f);
            head.addView(title, Ui.lpWeight(0, -2, 1));
            head.addView(Ui.text(c, L.s(R.string.tap_outside_close), 15, t.sub, Ui.REGULAR), Ui.margins(new LayoutParams(-2, -2), dp(40), 0, 0, 0));
            card.addView(head, new LayoutParams(-1, -2));
            if (expandedClimate) buildClimate(c);
            else if (guida) buildGuida(c);
            else {
                tiles = Ui.row(c);
                card.addView(tiles, Ui.margins(new LayoutParams(-2, -2), 0, dp(24), 0, 0));
                buildTiles(c);
            }
            arrow = new View(c) {
                final android.graphics.Paint ap = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                final android.graphics.Path tri = new android.graphics.Path();

                @Override
                protected void onDraw(android.graphics.Canvas cv) {
                    tri.reset();
                    tri.moveTo(0, 0);
                    tri.lineTo(getWidth(), 0);
                    tri.lineTo(getWidth() / 2f, getHeight());
                    tri.close();
                    ap.setColor(t.panel);
                    cv.drawPath(tri, ap);
                }
            };
            catcher.addView(card, expandedClimate ? card.getLayoutParams() : new FrameLayout.LayoutParams(-2, -2));
            catcher.addView(arrow, new FrameLayout.LayoutParams(dp(28), dp(14)));
            card.setVisibility(INVISIBLE);
            arrow.setVisibility(INVISIBLE);
            card.addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> place());
            refresh(vehicle.last());
        }

        /**
         * 1.3.0 (punto 5, issue SWI68 #36 opzione 1): menu Clima a 8 tasti in 2 righe da 4: AUTO, A/C, ricircolo,
         * direzione dell'aria (viso → viso+piedi → piedi → parabrezza+piedi), sbrinamento del parabrezza, lunotto,
         * sbrinamento rapido e un tasto che apre MG4 Clima (o il clima originale). Solo i comandi che l'auto ha (gli altri
         * nascosti); stato riletto dopo ogni tocco; comandi del clima di sempre, anche in marcia. Log clima.menu.
         */
        private void buildClimate(Context c) {
            int available = Math.min(getWidth(), c.getResources().getDisplayMetrics().widthPixels) - dp(40);
            card.setLayoutParams(new FrameLayout.LayoutParams(Math.max(dp(300), Math.min(tp(820), available)), -2));
            climateScroll = new android.widget.ScrollView(c);
            climateScroll.setFillViewport(false);
            LinearLayout body = Ui.column(c);
            climateScroll.addView(body, new android.widget.ScrollView.LayoutParams(-1, -2));
            card.addView(climateScroll, new LayoutParams(-1, -2));
            VehicleClient.State s = vehicle.last();
            java.util.List<Object[]> keys = new java.util.ArrayList<>();
            if (s.autoOn >= 0) keys.add(new Object[]{"auto", R.drawable.clima_auto, L.s(R.string.tile_auto), (Runnable) vehicle::toggleAuto});
            if (s.acOn >= 0) keys.add(new Object[]{"ac", R.drawable.clima_ac, L.s(R.string.ac_desc), (Runnable) vehicle::toggleAc});
            if (s.loopMode >= 0) keys.add(new Object[]{"recirc", recircRes(s.loopMode), L.s(R.string.tile_recirc), (Runnable) vehicle::toggleRecirc});
            if (s.blowerMode >= 0) keys.add(new Object[]{"airMode", airRes(s.blowerMode), L.s(R.string.airflow_direction),
                    (Runnable) () -> vehicle.setAirModeChecked(AirCycle.next(vehicle.last().blowerMode, !VehicleClient.windscreenRefused()))});
            if (s.defrostOn == 0 || s.defrostOn == 1) keys.add(new Object[]{"defrostF", R.drawable.clima_sbrinamento_anteriore,
                    L.s(R.string.airflow_front_clear), (Runnable) vehicle::toggleFrontDefrost});
            if (s.rearDefrostOn >= 0) keys.add(new Object[]{"defrostR", R.drawable.clima_sbrinamento_posteriore,
                    L.s(R.string.airflow_rear_heat), (Runnable) vehicle::toggleRearDefrost});
            if (com.mg4.launcher.svc.QuickDefrost.supported(s)) keys.add(new Object[]{"quick", R.drawable.clima_sbrinamento_anteriore,
                    L.s(R.string.clima_quick), (Runnable) () -> com.mg4.launcher.svc.QuickDefrost.toggle(vehicle)});
            if (climaOpenable()) keys.add(new Object[]{"open", R.drawable.clima_ventola, L.s(R.string.clima_open), (Runnable) () -> {
                close();
                openClimaApp();
            }});
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < keys.size(); i++) {
                Object[] k = keys.get(i);
                if (i % 4 == 0) {
                    tiles = Ui.row(c);
                    body.addView(tiles, Ui.margins(new LayoutParams(-1, -2), 0, dp(i == 0 ? 18 : 10), 0, 0));
                }
                String id = (String) k[0];
                Runnable cmd = (Runnable) k[3];
                addTile(c, id, null, (Integer) k[1], (String) k[2], v -> climaTap(id, cmd));
                names.append(names.length() == 0 ? "" : ", ").append(id);
            }
            if (tiles != null) for (int i = keys.size() % 4; i > 0 && i < 4; i++) {
                tiles.addView(new View(c), Ui.margins(new LayoutParams(0, tp(132), 1), dp(10), 0, 0, 0));
            }
            com.mg4.launcher.svc.Diag.put("clima.menu.tasti", keys.size() + " su 8 · " + names + (s.connected ? "" : " · servizio non collegato"));
        }

        /** Tocco di un tasto del menu Clima: comando e, 1,5 s dopo, riga di log con lo stato prima e dopo. */
        private void climaTap(String id, Runnable cmd) {
            // 1.3.1: il tasto "apri" non cambia lo stato del clima: la sua sola riga la scrive openClimaApp()
            if ("open".equals(id)) {
                cmd.run();
                return;
            }
            String before = climaState(id, vehicle.last());
            cmd.run();
            postDelayed(() -> com.mg4.launcher.svc.Diag.put("clima.menu", "tasto " + id + " · prima " + before + " · dopo "
                    + climaState(id, vehicle.last())), 1500);
        }

        // ---- 1.2.0 (punto 10): gruppo Guida con modalità, recupero e voci Custom -----------------------

        /** Scelte a pulsanti per modalità, recupero e voci Custom: {tipo DRV_*, pulsanti}. */
        final java.util.List<Object[]> driveChips = new java.util.ArrayList<>();
        LinearLayout customBox;
        TextView regenNote;

        /**
         * Caselle di sempre (LKA, One Pedal, assistente, riscaldamento della batteria se scelto) e sotto, se l'auto le
         * riporta, MODALITÀ DI GUIDA e RECUPERO (un tocco sceglie, anche in marcia) e, solo in Custom, POTENZA, STERZO e
         * PEDALE DEL FRENO (ad auto ferma). Tutto in un riquadro che scorre se non ci sta (testi grandi).
         */
        private void buildGuida(Context c) {
            climateScroll = new android.widget.ScrollView(c);
            climateScroll.setFillViewport(false);
            LinearLayout body = Ui.column(c);
            climateScroll.addView(body, new android.widget.ScrollView.LayoutParams(-2, -2));
            card.addView(climateScroll, new LayoutParams(-2, -2));
            tiles = Ui.row(c);
            body.addView(tiles, Ui.margins(new LayoutParams(-2, -2), 0, dp(24), 0, 0));
            buildTiles(c);
            VehicleClient.State s = vehicle.last();
            if (tiles.getChildCount() == 0) tiles.setVisibility(GONE);
            // modalità, recupero e profilo sulla stessa riga (scorre di lato se non ci sta)
            LinearLayout r1 = Ui.row(c);
            // 1.3.0 (punto 6): modalità e recupero solo se scelti, nell'ordine scelto
            boolean regenFirst = guidaShown.indexOf(Prefs.GD_REGEN) >= 0 && guidaShown.indexOf(Prefs.GD_REGEN) < guidaShown.indexOf(Prefs.GD_MODE);
            View modeGroup = s.driveMode >= 0 && gd(Prefs.GD_MODE) ? driveGroup(c, VehicleClient.DRV_MODE, R.string.drv_mode) : null;
            if (modeGroup != null && !regenFirst) r1.addView(modeGroup, new LayoutParams(-2, -2));
            if (s.regen >= 0 && gd(Prefs.GD_REGEN)) {
                LinearLayout rg = driveGroup(c, VehicleClient.DRV_REGEN, R.string.drv_regen);
                regenNote = Ui.oneLine(Ui.text(c, L.s(R.string.drv_regen_locked), 14, t.sub, Ui.REGULAR));
                rg.addView(regenNote, Ui.margins(new LayoutParams(-2, -2), 0, dp(6), 0, 0));
                r1.addView(rg, Ui.margins(new LayoutParams(-2, -2), r1.getChildCount() == 0 ? 0 : dp(40), 0, 0, 0));
            }
            if (modeGroup != null && regenFirst) r1.addView(modeGroup, Ui.margins(new LayoutParams(-2, -2), r1.getChildCount() == 0 ? 0 : dp(40), 0, 0, 0));
            // 1.2.0 (punto 11): scelta rapida del profilo di guida, accanto alle caselle (solo ad auto ferma: lo controlla
            // DriveProfiles). Due colonne, così 5 profili stanno nell'altezza delle caselle.
            java.util.List<com.mg4.launcher.svc.DriveProfiles.Profile> prf = com.mg4.launcher.svc.DriveProfiles.load(c);
            if (!prf.isEmpty() && gd(Prefs.GD_PROFILES)) {
                LinearLayout g = Ui.column(c);
                g.addView(Ui.text(c, L.s(R.string.prf_quick).toUpperCase(L.locale()), 14, t.sub, Ui.MEDIUM), Ui.margins(new LayoutParams(-2, -2), 0, 0, 0, dp(10)));
                LinearLayout row = null;
                for (int i = 0; i < prf.size(); i++) {
                    final int idx = i;
                    if (i % 2 == 0) {
                        row = Ui.row(c);
                        g.addView(row, Ui.margins(new LayoutParams(-2, -2), 0, i == 0 ? 0 : dp(8), 0, 0));
                    }
                    String nm = prf.get(i).name.trim().isEmpty() ? L.f(R.string.prf_default_name, i + 1) : prf.get(i).name.trim();
                    if (nm.length() > 16) nm = nm.substring(0, 15) + "…";
                    TextView ch = Ui.text(c, nm, big ? 20 : ts(18), t.text, Ui.MEDIUM);
                    ch.setGravity(Gravity.CENTER);
                    ch.setSingleLine(true);
                    ch.setPadding(tp(20), 0, tp(20), 0);
                    ch.setMinWidth(tp(150));
                    ch.setBackground(Ui.pressable(c, t.chip, 14 * Ui.K, t));
                    ch.setClickable(true);
                    ch.setOnClickListener(v -> {
                        touched();
                        com.mg4.launcher.svc.DriveProfiles.apply(getContext(), idx, com.mg4.launcher.svc.DriveProfiles.WHY_MANUAL, (ok, why) -> {
                            int msg = ok ? R.string.prf_applied : "moving".equals(why) ? R.string.prf_stopped : "busy".equals(why) ? R.string.prf_busy
                                    : R.string.prf_partial;
                            // 1.4.0 (punto 3): in marcia le voci da fermo partono alla prima sosta in P
                            String tx = "rest".equals(why) ? String.format(L.s(R.string.prf_auto_rest), idx + 1) : L.s(msg);
                            android.widget.Toast.makeText(getContext(), tx, android.widget.Toast.LENGTH_LONG).show();
                        });
                    });
                    row.addView(ch, Ui.margins(new LayoutParams(-2, big ? dp(56) : tp(48)), i % 2 == 0 ? 0 : dp(8), 0, 0, 0));
                }
                tiles.setVisibility(VISIBLE);
                tiles.setGravity(Gravity.BOTTOM);
                tiles.addView(g, Ui.margins(new LayoutParams(-2, -2), tiles.getChildCount() == 0 ? 0 : dp(40), 0, 0, 0));
            }
            if (r1.getChildCount() > 0) body.addView(r1, Ui.margins(new LayoutParams(-2, -2), 0, dp(22), 0, 0));
            customBox = Ui.row(c);
            if (!gd(Prefs.GD_PEDAL)) {
                body.addView(customBox, new LayoutParams(0, 0));   // voci Custom nascoste dalle impostazioni
                return;
            }
            if (s.powertrain >= 0) customBox.addView(driveGroup(c, VehicleClient.DRV_POWER, R.string.drv_power), new LayoutParams(-2, -2));
            if (s.steering >= 0) customBox.addView(driveGroup(c, VehicleClient.DRV_STEER, R.string.drv_steer),
                    Ui.margins(new LayoutParams(-2, -2), customBox.getChildCount() == 0 ? 0 : dp(40), 0, 0, 0));
            if (s.pedal >= 0) customBox.addView(driveGroup(c, VehicleClient.DRV_PEDAL, R.string.drv_pedal),
                    Ui.margins(new LayoutParams(-2, -2), customBox.getChildCount() == 0 ? 0 : dp(40), 0, 0, 0));
            body.addView(customBox, Ui.margins(new LayoutParams(-2, -2), 0, dp(22), 0, 0));
        }

        /** Titolo piccolo e una fila di pulsanti, uno per valore che l'auto conosce. */
        private LinearLayout driveGroup(Context c, int kind, int title) {
            LinearLayout g = Ui.column(c);
            TextView label = Ui.text(c, L.s(title).toUpperCase(L.locale()), 14, t.sub, Ui.MEDIUM);
            g.addView(label, Ui.margins(new LayoutParams(-2, -2), 0, 0, 0, dp(10)));
            LinearLayout row = Ui.row(c);
            int[] vals = VehicleClient.DRV_VALUES[kind];
            TextView[] chips = new TextView[vals.length];
            for (int i = 0; i < vals.length; i++) {
                final int value = vals[i];
                TextView ch = Ui.text(c, driveName(kind, value), big ? 20 : ts(18), t.text, Ui.MEDIUM);
                ch.setGravity(Gravity.CENTER);
                ch.setSingleLine(true);
                ch.setPadding(tp(20), 0, tp(20), 0);
                ch.setMinWidth(tp(96));
                ch.setClickable(true);
                ch.setOnClickListener(v -> {
                    touched();
                    driveTap(kind, value);
                });
                row.addView(ch, Ui.margins(new LayoutParams(-2, big ? dp(64) : tp(56)), i == 0 ? 0 : dp(8), 0, 0, 0));
                chips[i] = ch;
            }
            g.addView(row, new LayoutParams(-2, -2));
            driveChips.add(new Object[]{kind, chips});
            return g;
        }

        void refreshDrive(VehicleClient.State s) {
            if (customBox != null) customBox.setVisibility(s.driveMode == 7 && customBox.getChildCount() > 0 ? VISIBLE : GONE);
            if (regenNote != null) regenNote.setVisibility(s.regenLocked ? VISIBLE : GONE);
            for (Object[] o : driveChips) {
                int kind = (Integer) o[0];
                TextView[] chips = (TextView[]) o[1];
                int cur = kind == VehicleClient.DRV_MODE ? s.driveMode : kind == VehicleClient.DRV_REGEN ? s.regen
                        : kind == VehicleClient.DRV_POWER ? s.powertrain : kind == VehicleClient.DRV_STEER ? s.steering : s.pedal;
                boolean usable = s.connected && cur >= 0 && !(kind == VehicleClient.DRV_REGEN && s.regenLocked);
                int[] vals = VehicleClient.DRV_VALUES[kind];
                for (int i = 0; i < chips.length; i++) {
                    boolean sel = vals[i] == cur;
                    chips[i].setTextColor(sel ? t.panel : t.text);
                    chips[i].setBackground(sel ? Ui.round(t.text, tp(14)) : Ui.pressable(getContext(), t.chip, 14 * Ui.K, t));
                    chips[i].setAlpha(usable ? 1f : 0.45f);
                    chips[i].setEnabled(usable);
                }
            }
        }

        private void buildTiles(Context c) {
            VehicleClient.State s = vehicle.last();
            if (guida) {
                // 1.3.0 (punto 6): caselle nell'ordine scelto in Impostazioni → Guida, solo quelle accese
                guidaShown = prefs.guidaItems();
                for (String id : guidaShown) {
                    if (!gd(id)) continue;
                    if (Prefs.GD_LKA.equals(id) && s.lka >= 0) addTile(c, "lka", "LKA", 0, L.s(R.string.tile_lka), v -> vehicle.toggleLka());
                    if (Prefs.GD_OPD.equals(id) && s.opd >= 0) addTile(c, "opd", "OPD", 0, "One Pedal", v -> {
                        VehicleClient.State st = vehicle.last();
                        if (st.opdInhibit > 0 && st.opd == 0) {
                            android.widget.Toast.makeText(getContext(), L.s(R.string.opd_blocked), android.widget.Toast.LENGTH_LONG).show();
                        }
                        vehicle.toggleOpd();
                    });
                    if (Prefs.GD_ACC.equals(id) && s.accTja >= 0) addTile(c, "acc", accName(s.accTja), 0, L.s(R.string.tile_acc), v -> guidaTap(false));
                    // 1.2.0 (punto 10): il "Pedale freno" è la risposta del pedale della modalità Custom: sta sotto, in Custom.
                    // 1.2.0 (punto 8, issue #37/#51): riscaldamento intelligente della batteria, se scelto nelle impostazioni
                    if (Prefs.GD_HEAT.equals(id) && VehicleClient.heatValid(s.batteryHeat))
                        addTile(c, "bheat", null, R.drawable.ic_thermo, L.s(R.string.tile_batt_heat), v -> heatToggle());
                    // 2.0.2 (punto 6): abbaglianti automatici e riconoscimento cartelli (anche in marcia, come l'app originale)
                    if (Prefs.GD_BEAM.equals(id) && s.autoBeam >= 0)
                        addTile(c, "beam", null, R.drawable.ic_auto_beam, L.s(R.string.tile_auto_beam), v -> vehicle.toggleAutoBeam());
                    if (Prefs.GD_SIGNS.equals(id) && s.signs >= 0)
                        addTile(c, "signs", "50", 0, L.s(R.string.tile_signs), v -> vehicle.toggleSigns());
                }
            } else {
                // 0.9.6: caselle nell'ordine fisico dei sedili (sinistro, volante, destro). Con la guida a destra il guidatore
                // è sul sedile destro: cambiano le etichette, non i comandi (ogni casella comanda il sedile che ha davanti).
                // Stesso comando dei pulsanti singoli: 3 → 2 → 1 → spento (prima l'"off" del riquadro non restava).
                // 1.0.0 (punto 10): icone ufficiali MG4 Clima 1.4.0; il sedile destro va specchiato (fisicamente a destra)
                // 2.0.3 (punto 8): un tocco su un altro di questi tasti entro 400 ms dal precedente si ignora
                if (s.seatLeft >= 0) addTile(c, "seatL", null, R.drawable.clima_sedile_riscaldato,
                        L.s(rhd ? R.string.tile_seat_passenger : R.string.tile_seat_driver), v -> heatTap("sedile sinistro", vehicle::pressSeatLeft));
                if (s.wheelHeat >= 0) addTile(c, "wheel", null, R.drawable.clima_volante_riscaldato, L.s(R.string.tile_wheel), v -> heatTap("volante", vehicle::toggleWheelHeat));
                if (s.seatRight >= 0) addTile(c, "seatR", null, R.drawable.clima_sedile_riscaldato,
                        L.s(rhd ? R.string.tile_seat_driver : R.string.tile_seat_passenger), v -> heatTap("sedile destro", vehicle::pressSeatRight));
            }
        }

        /** Casella: scritta grande o icona, nome, stato sotto (Accesa / Spento / Livello 2) e, per Comfort, le tacche. */
        private void addTile(Context c, String id, String text, int icon, String name, View.OnClickListener l) {
            int w = big ? dp(210) : tp(185), h = big ? dp(256) : tp(228);
            if (expandedClimate) { w = tp(170); h = tp(132); }
            FrameLayout f = new FrameLayout(c);
            f.setContentDescription(name);
            f.setClickable(true);
            f.setOnClickListener(v -> {
                l.onClick(v);
                touched();
            });
            LinearLayout col = Ui.column(c);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            View main;
            int mh = expandedClimate ? tp(40) : big ? dp(66) : tp(58);
            if (text != null && id.equals("signs")) {
                // 2.0.2: cartello del limite 50 (fondo bianco, bordo rosso, cifre scure), uguale da acceso e da spento
                TextView tv = Ui.text(c, text, big ? 28 : ts(25), 0xFF111318, Ui.MEDIUM);
                tv.setGravity(Gravity.CENTER);
                android.graphics.drawable.GradientDrawable sign = new android.graphics.drawable.GradientDrawable();
                sign.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                sign.setColor(0xFFFFFFFF);
                sign.setStroke(Math.max(dp(5), Math.round(mh * 0.11f)), Confirm.DANGER);
                tv.setBackground(sign);
                main = tv;
                col.addView(tv, new LayoutParams(mh, mh));
            } else if (text != null) {
                TextView tv = Ui.text(c, text, big ? 50 : ts(44), t.text, Ui.REGULAR);
                tv.setGravity(Gravity.CENTER);
                main = tv;
                col.addView(tv, new LayoutParams(-2, mh));
            } else {
                ImageView iv = Ui.icon(c, icon, t.text, 48);
                iv.setPadding(dp(4), dp(4), dp(4), dp(4));
                if (id.equals("seatR")) iv.setScaleX(-1f);   // sedile destro: icona specchiata (lato fisico)
                main = iv;
                col.addView(iv, new LayoutParams(mh, mh));
            }
            // 2.0.2: «Abbaglianti automatici» e «Riconoscimento cartelli» su due righe (su una sola venivano tagliati)
            boolean twoLines = id.equals("beam") || id.equals("signs");
            TextView nm = Ui.text(c, name, expandedClimate ? ts(17) : twoLines ? (big ? 20 : ts(18)) : big ? 22 : ts(20), t.text, Ui.REGULAR);
            if (expandedClimate || twoLines) {
                nm.setMaxLines(2);
                nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                nm.setLineSpacing(0, 0.92f);
            } else Ui.oneLine(nm);
            nm.setGravity(Gravity.CENTER);
            col.addView(nm, Ui.margins(new LayoutParams(expandedClimate ? -1 : w - dp(10), -2), 0, dp(10), 0, 0));
            TextView st = Ui.oneLine(Ui.text(c, "", big ? 18 : ts(16), t.sub, Ui.REGULAR));
            st.setGravity(Gravity.CENTER);
            col.addView(st, Ui.margins(new LayoutParams(expandedClimate ? -1 : w - dp(10), -2), 0, dp(4), 0, 0));
            LinearLayout notches = Ui.row(c);
            if (!clima) {
                int n = id.equals("wheel") ? 1 : 3;
                for (int i = 0; i < n; i++) {
                    View d = new View(c);
                    notches.addView(d, Ui.margins(new LayoutParams(big ? dp(34) : tp(30), big ? dp(7) : tp(6)), i == 0 ? 0 : dp(7), 0, 0, 0));
                }
            }
            if (!expandedClimate) col.addView(notches, Ui.margins(new LayoutParams(-2, -2), 0, dp(14), 0, 0));
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(expandedClimate ? -1 : -2, -2, Gravity.CENTER);
            if (expandedClimate) col.setPadding(dp(6), 0, dp(6), 0);
            f.addView(col, flp);
            f.setTag(new Object[]{id, main, nm, st, notches});
            LayoutParams tileLp = expandedClimate ? new LayoutParams(0, h, 1) : new LayoutParams(w, h);
            tiles.addView(f, Ui.margins(tileLp, tiles.getChildCount() == 0 ? 0 : dp(expandedClimate ? 10 : 20), 0, 0, 0));
            tileViews.add(f);
        }

        void refresh(VehicleClient.State s) {
            for (FrameLayout v : tileViews) {
                Object[] tag = (Object[]) v.getTag();
                String id = (String) tag[0];
                int state, level = -1;
                switch (id) {
                    case "ac": state = s.acOn; break;
                    case "auto": state = s.autoOn; break;
                    case "recirc": state = s.loopMode < 0 ? -1 : s.loopMode == 0 ? 1 : 0; break;
                    case "defrostF": state = s.defrostOn; break;
                    case "defrostR": state = s.rearDefrostOn; break;
                    case "airMode": state = s.blowerMode < 0 ? -1 : 1; break;
                    case "quick": state = com.mg4.launcher.svc.QuickDefrost.active() ? 1 : 0; break;
                    case "open": state = 0; break;
                    case "lka": state = s.lka; break;
                    case "opd": state = s.opd; break;
                    case "acc": state = s.accTja < 0 ? -1 : s.accTja == 4 ? 0 : 1; break;
                    case "bheat": state = !VehicleClient.heatValid(s.batteryHeat) ? -1 : VehicleClient.heatOn(s.batteryHeat) ? 1 : 0; break;
                    case "beam": state = s.autoBeam; break;
                    case "signs": state = s.signs; break;
                    case "wheel": state = s.wheelHeat; level = s.wheelHeat > 0 ? 1 : 0; break;
                    default:
                        level = id.equals("seatL") ? s.seatLeft : s.seatRight;
                        state = level < 0 ? -1 : level > 0 ? 1 : 0;
                }
                boolean on = state == 1;
                if (expandedClimate) v.setEnabled(id.equals("open") || s.connected && state >= 0);
                float rad = dp(big ? 24 : 20 * Ui.K);
                TextView nm = (TextView) tag[2], st = (TextView) tag[3];
                String stateText = state < 0 ? "—" : (id.equals("seatL") || id.equals("seatR")) && on ? L.f(R.string.tile_level, level)
                        : id.equals("ac") ? L.s(on ? R.string.tile_on_f : R.string.tile_off_f) : L.s(on ? R.string.tile_on_m : R.string.tile_off_m);
                if (state >= 0 && id.equals("airMode")) {
                    stateText = airName(s.blowerMode);
                    ((ImageView) tag[1]).setImageResource(airRes(s.blowerMode));
                }
                if (id.equals("quick")) stateText = on ? L.f(R.string.clima_quick_left, com.mg4.launcher.svc.QuickDefrost.minutesLeft()) : L.s(R.string.tile_off_m);
                if (id.equals("open")) stateText = "";
                if (state >= 0 && id.equals("recirc")) {
                    stateText = recircName(s.loopMode);
                    ((ImageView) tag[1]).setImageResource(recircRes(s.loopMode));
                }
                if (state >= 0 && id.equals("acc")) {
                    stateText = s.accTja == 4 ? L.s(R.string.tile_off_m) : accName(s.accTja);
                    ((TextView) tag[1]).setText(accName(s.accTja));
                }
                st.setText(stateText);
                if (expandedClimate) v.setContentDescription(nm.getText() + ", " + stateText);
                if (guida) {
                    // guida (LKA/OPD/ACC/pedale): grafica originale invariata, non è clima (punto 10 non la tocca).
                    // 1.2.2 (issue #37): il riscaldamento della batteria acceso è tutto ROSSO (rosso degli avvisi, Confirm.DANGER)
                    v.setAlpha(state < 0 ? 0.45f : 1f);
                    boolean warmOn = on && id.equals("bheat");
                    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                    g.setCornerRadius(rad);
                    g.setColor(warmOn ? Confirm.DANGER : on ? t.text : t.chip);
                    int fg = warmOn ? 0xFFFFFFFF : on ? t.panel : t.text;
                    if (tag[1] instanceof TextView) {
                        if (!id.equals("signs")) ((TextView) tag[1]).setTextColor(fg);   // il cartello resta un cartello
                    } else ((ImageView) tag[1]).setColorFilter(fg);
                    nm.setTextColor(fg);
                    // 2.0.2 (punto 6): la scritta piccola dello stato nei riquadri accesi a piena opacità (prima 70%)
                    st.setTextColor(warmOn ? 0xFFFFFFFF : on ? t.panel : t.sub);
                    LinearLayout notches = (LinearLayout) tag[4];
                    for (int i = 0; i < notches.getChildCount(); i++) {
                        notches.getChildAt(i).setBackground(Ui.round(i < level ? t.text : t.track, dp(3)));
                    }
                    v.setBackground(new android.graphics.drawable.RippleDrawable(
                            android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null));
                } else {
                    // Clima (ac/auto/recirc/sbrinamento) e Comfort (sedili/volante): colori ufficiali MG4 Clima 1.4.0.
                    // Clima = acceso (blu); Comfort = caldo (arancio) quando il riscaldamento è a un livello > 0.
                    // "caldo" (arancio): riscaldamenti e sbrinamento; "acceso" (blu): A/C, AUTO, ricircolo
                    boolean heatTile = id.equals("seatL") || id.equals("seatR") || id.equals("wheel") || id.equals("defrostF") || id.equals("defrostR")
                            || id.equals("quick");
                    int cs = state < 0 ? 3 : !on ? 0 : heatTile ? 2 : 1;
                    int fg = climaFg(cs);
                    v.setAlpha(1f);
                    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                    g.setCornerRadius(rad);
                    g.setColor(climaBg(cs));
                    if (cs == 1 || cs == 2) g.setStroke(dp(3), fg);
                    if (tag[1] instanceof TextView) ((TextView) tag[1]).setTextColor(fg);
                    else ((ImageView) tag[1]).setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN);
                    nm.setTextColor(t.text);
                    st.setTextColor(fg);
                    LinearLayout notches = (LinearLayout) tag[4];
                    for (int i = 0; i < notches.getChildCount(); i++) {
                        notches.getChildAt(i).setBackground(Ui.round(i < level ? fg : t.track, dp(3)));
                    }
                    v.setBackground(new android.graphics.drawable.RippleDrawable(
                            android.content.res.ColorStateList.valueOf(t.day ? 0x22000000 : 0x33FFFFFF), g, null));
                }
            }
            if (guida) refreshDrive(s);
        }

        /** Riquadro centrato sopra il pulsante del gruppo (dentro lo schermo), punta sul pulsante, buco nello scuro. */
        private void place() {
            View anchor = guida ? guidaGroup : clima ? climaGroup : comfortGroup;
            if (anchor == null || barView == null || card.getWidth() == 0) return;
            int[] a = new int[2], root = new int[2], bar = new int[2];
            anchor.getLocationOnScreen(a);
            catcher.getLocationOnScreen(root);
            barView.getLocationOnScreen(bar);
            if (climateScroll != null) {
                // EN: Keep the header and controls inside the screen, even at larger sizes.
                // IT: Titolo e comandi dentro lo schermo anche con dimensioni grandi.
                int maxHeight = Math.max(dp(70), bar[1] - root[1] - dp(60)
                        - card.getPaddingTop() - card.getPaddingBottom() - card.getChildAt(0).getHeight());
                int contentHeight = climateScroll.getChildAt(0).getMeasuredHeight();
                int height = Math.min(contentHeight, maxHeight);
                if (climateScroll.getLayoutParams().height != height) {
                    climateScroll.getLayoutParams().height = height;
                    climateScroll.requestLayout();
                }
            }
            float ax = a[0] - root[0], ay = a[1] - root[1];
            catcher.hole.set(ax, ay, ax + anchor.getWidth(), ay + anchor.getHeight());
            float cx = ax + anchor.getWidth() / 2f;
            float x = Math.max(dp(20), Math.min(catcher.getWidth() - card.getWidth() - dp(20), cx - card.getWidth() / 2f));
            float y = bar[1] - root[1] - card.getHeight() - dp(20);
            card.setX(x);
            card.setY(y);
            arrow.setX(cx - arrow.getWidth() / 2f);
            arrow.setY(y + card.getHeight() - 1);
            card.setVisibility(VISIBLE);
            arrow.setVisibility(VISIBLE);
            catcher.invalidate();
        }

        void show() {
            host.overlay().addView(catcher, new FrameLayout.LayoutParams(-1, -1));
            touched();
        }

        void touched() {
            catcher.removeCallbacks(closer);
            catcher.postDelayed(closer, AUTO_CLOSE_MS);
        }

        void close() {
            catcher.removeCallbacks(closer);
            if (catcher.getParent() != null) ((ViewGroup) catcher.getParent()).removeView(catcher);
            if (popup == this) popup = null;
        }
    }

    /** 1.3.0 (punto 5): sequenza della direzione dell'aria: viso(0) → viso+piedi(1) → piedi(2) → parabrezza+piedi(3). */
    static int nextAir(int mode) {
        return AirCycle.next(mode, !VehicleClient.windscreenRefused());   // 2.0.2 (aggiunta C): c'è anche «solo parabrezza»
    }

    static int airRes(int mode) {
        switch (mode) {
            case 2: return R.drawable.clima_aria_piedi;
            case 3: case 4: case 5: case 6: return R.drawable.clima_aria_parabrezza;
            default: return R.drawable.clima_aria_viso;
        }
    }

    static String airName(int mode) {
        switch (mode) {
            case 0: return L.s(R.string.airflow_face);
            case 1: return L.s(R.string.air_face_feet);
            case 2: return L.s(R.string.airflow_feet);
            case 3: return L.s(R.string.air_glass_feet);
            case 4: return L.s(R.string.air_windscreen_only);   // 2.0.2 (aggiunta C)
            default: return L.s(R.string.air_other);
        }
    }

    static String climaState(String id, VehicleClient.State s) {
        switch (id) {
            case "auto": return "AUTO " + s.autoOn;
            case "ac": return "A/C " + s.acOn;
            case "recirc": return "ricircolo " + s.loopMode;
            case "airMode": return "direzione " + s.blowerMode;
            case "defrostF": return "parabrezza " + s.defrostOn;
            case "defrostR": return "lunotto " + s.rearDefrostOn;
            case "quick": return "sbrinamento rapido " + (com.mg4.launcher.svc.QuickDefrost.active() ? "acceso" : "spento") + " · "
                    + "parabrezza " + s.defrostOn + " · lunotto " + s.rearDefrostOn + " · ventola " + s.fanLevel;
            default: return "—";
        }
    }

    /** MG4 Clima (che sostituisce l'app originale) o il clima originale o il pannello clima di sistema. */
    private boolean climaOpenable() {
        return host.canLaunch("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity")
                || com.mg4.launcher.svc.SysHvacPanel.supported(getContext());
    }

    private void openClimaApp() {
        if (host.canLaunch("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity")) {
            com.mg4.launcher.svc.Diag.put("clima.menu", "tasto apri clima → app Clima (o MG4 Clima)");
            host.launch("com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity");
        } else {
            com.mg4.launcher.svc.Diag.put("clima.menu", "tasto apri clima → pannello clima di sistema");
            com.mg4.launcher.svc.SysHvacPanel.open(getContext());
        }
    }

    /** 1.3.0: Controllo funzioni: comandi del menu Clima che l'auto ha. */
    public static String climaMenuCheck(VehicleClient.State s) {
        if (s == null || !s.connected) return "— servizio del clima non collegato";
        StringBuilder sb = new StringBuilder();
        int n = 0;
        String[][] k = {{"AUTO", s.autoOn >= 0 ? "1" : ""}, {"A/C", s.acOn >= 0 ? "1" : ""}, {"ricircolo", s.loopMode >= 0 ? "1" : ""},
                {"direzione", s.blowerMode >= 0 ? "1" : ""}, {"parabrezza", s.defrostOn == 0 || s.defrostOn == 1 ? "1" : ""},
                {"lunotto", s.rearDefrostOn >= 0 ? "1" : ""}, {"sbrinamento rapido", com.mg4.launcher.svc.QuickDefrost.supported(s) ? "1" : ""}};
        for (String[] x : k) {
            if (!x[1].isEmpty()) n++;
            sb.append(" · ").append(x[0]).append(x[1].isEmpty() ? " no" : " sì");
        }
        return "comandi disponibili " + n + " di 7 (+ apri clima)" + sb;
    }

    private static String tempLabel(int v) {
        if (v <= VehicleClient.TEMP_MIN) return "LO";
        if (v >= VehicleClient.TEMP_MAX) return "HI";
        return v + "°";
    }

    private void changeTemp(int delta) {
        if (acTemp <= 0) acTemp = vehicle.last().acTemp;
        if (acTemp <= 0) return;
        acTemp = Math.max(VehicleClient.TEMP_MIN, Math.min(VehicleClient.TEMP_MAX, acTemp + delta));
        localTempUntil = SystemClock.uptimeMillis() + 4000;
        tempTv.setText(tempLabel(acTemp));
        vehicle.setDriverTemp(acTemp);
    }

    private static String fanLabel(int v) {
        if (v == VehicleClient.FAN_AUTO) return "A";
        if (v <= 0) return "OFF";
        return String.valueOf(v);
    }

    /** Come l'originale: da spenta o automatico il primo tocco parte dal minimo/massimo. */
    private void changeFan(int delta) {
        if (fanLevel < 0) fanLevel = vehicle.last().fanLevel;
        int cur = fanLevel;
        int next;
        if (cur == VehicleClient.FAN_AUTO) next = delta > 0 ? fanMax : fanMax - 1;
        else if (cur <= 0) next = delta > 0 ? fanMin : 0;
        else next = cur + delta;
        if (next < fanMin) next = VehicleClient.FAN_OFF;
        if (next > fanMax) next = fanMax;
        if (next == cur) return;
        fanLevel = next;
        localFanUntil = SystemClock.uptimeMillis() + 4000;
        fanTv.setText(fanLabel(fanLevel));
        if (popup != null) popup.refresh(vehicle.last());
        vehicle.setFanLevel(fanLevel);
    }
}
