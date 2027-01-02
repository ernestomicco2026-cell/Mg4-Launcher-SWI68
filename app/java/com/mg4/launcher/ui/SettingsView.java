// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.svc.CarFeatures;
import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.LogUploader;
import com.mg4.launcher.svc.Updater;

/**
 * Impostazioni a schermo intero: menu delle sezioni a sinistra (a destra con la guida a destra), contenuto della
 * sezione dall'altra parte, versione e stato degli aggiornamenti sempre visibili in fondo al menu.
 * Interruttori e pulsanti seguono "Dimensione comandi" (Ui.K).
 */
public final class SettingsView extends FrameLayout {

    public interface Host {
        void closeSettings();

        void settingsChanged(boolean rebuild);

        void openOriginalHome();

        Updater updater();

        LogUploader logs();

        /** La lingua è cambiata: ricostruire tutta l'interfaccia. */
        void languageChanged();

        /** 1.0.0 (punto 8): elenco delle app installate, per scegliere cosa apre il tasto 360. */
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> allLaunchableApps();

        /** 1.0.4: app installate che gestiscono la navigazione (per "App di navigazione"). */
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> navCandidateApps();

        /** 1.0.4: prova dell'animazione di ricarica sulla home. */
        void testChargeAnimation();

        /** 1.0.6: simulazione dei soli segnali del cavo, con READY, marcia e velocità veri. */
        void simulateCharge();

        /** 1.0.5: servizio veicolo (Spegni la vettura). */
        com.mg4.launcher.svc.VehicleClient vehicle();

        /** 1.4.2 (punto 4): «Prova» di un tema delle feste, 10 s sulla home. */
        void previewFestive(int theme);
    }

    // 1.0.8 (punto 4): 8 sezioni nello stesso ordine su tutte le versioni - Auto, Home, Barra in basso, Ricarica,
    // Media e navigazione, Gesti, Aspetto e lingua, Sistema. Le chiavi delle preferenze non cambiano: cambia solo dove
    // stanno a schermo. In Sistema due sottomenu: "Altre opzioni di avvio ›" e "Prove e diagnostica ›".
    // 1.2.0 (punto 10): 9 sezioni, "Guida" subito dopo "Auto".
    // 1.4.4: 10 sezioni, "Suoni" tra "Aspetto e lingua" e "Sistema".
    public static final int SEC_CAR = 0, SEC_DRIVE = 1, SEC_HOME = 2, SEC_BAR = 3, SEC_CHARGE = 4, SEC_MEDIA = 5, SEC_GESTURES = 6,
            SEC_LOOK = 7, SEC_SOUNDS = 8, SEC_SYSTEM = 9;
    /**
     * Sottomenu di Sistema (0 = nessuno). SUB_DIAG = "Diagnostica servizi auto", dentro Prove e diagnostica.
     * 1.2.0: SUB_PROFILE = un profilo di guida aperto, dentro Guida.
     */
    private static final int SUB_NONE = 0, SUB_LAUNCH_MORE = 1, SUB_TESTS = 2, SUB_DIAG = 3, SUB_PROFILE = 4, SUB_LICENSE = 5, SUB_LICENSE_TEXT = 6;
    /** 1.2.0: profilo aperto in SUB_PROFILE. */
    private static int profileIdx = -1;

    /** Sezione da mostrare alla prossima apertura (es. Sistema dal popup degli aggiornamenti). */
    public static void openAt(int s) {
        section = s;
    }
    private static final int[] SEC_ICON = {R.drawable.ic_car, R.drawable.ic_steering, R.drawable.ic_home, R.drawable.ic_buttons, R.drawable.ic_bolt,
            R.drawable.ic_music, R.drawable.ic_gesture, R.drawable.ic_palette, R.drawable.ic_volume, R.drawable.ic_gear};
    private static final int[] SEC_NAME = {R.string.sec_car2, R.string.sec_drive, R.string.sec_home, R.string.sec_bar2, R.string.sec_charge,
            R.string.sec_media, R.string.sec_gestures, R.string.sec_look2, R.string.sec_sounds, R.string.sec_system};
    private static final int[] SEC_SUB = {R.string.sec_car_sub3, R.string.sec_drive_sub, R.string.sec_home_sub2, R.string.sec_bar_sub3, R.string.sec_charge_sub,
            R.string.sec_media_sub, R.string.sec_gestures_sub, R.string.sec_look_sub2, R.string.sec_sounds_sub, R.string.sec_system_sub2};
    /** Spazio in alto a sinistra per la spia luci del sistema (come nella home). */
    private static final int SYSTEM_LIGHT_INSET = 64;
    private static final long QUIET_CHECK_MS = 30 * 60_000L;

    /** Sezione aperta: resta la stessa quando la schermata si ricostruisce (tema, lingua, dimensione…). */
    private static int section = SEC_CAR;
    /** Ultimo risultato del controllo aggiornamenti, condiviso tra le aperture. */
    private static Updater.Release lastRelease;
    private static long lastQuietCheck;
    private static String lastStatus;

    private final Theme t;
    private final Prefs prefs;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final boolean rhd, sysIndicator;

    // 1.0.1: le voci del menu stanno in un ScrollView; l'altezza di ogni voce si adatta allo spazio (tra MIN e MAX),
    // il riquadro aggiornamenti (footer) resta fisso in basso, fuori dallo scorrimento.
    private static final int ITEM_MAX_DP = 76, ITEM_MIN_DP = 60, ITEM_GAP_DP = 6, ITEM_SUB_MIN_DP = 68;
    private final LinearLayout menuItems;
    private final ScrollView menuScroll;
    private int itemDp = ITEM_MAX_DP;
    private boolean revealPending = true;
    private final FrameLayout footer;
    private final LinearLayout content;
    /** Sottomenu aperto (SUB_*): ricordato come la sezione, così resta aperto se la pagina si ricostruisce. */
    private static int sub = SUB_NONE;

    // viste aggiornate di continuo
    private TextView diagText, logUploadSub, logSaveSub, updSub;
    private View logSaveBtn, updCheckBtn, updInstallBtn;

    public SettingsView(Context c, Theme t, Prefs prefs, Host host) {
        super(c);
        this.t = t;
        this.prefs = prefs;
        this.host = host;
        boolean carRhd = CarFeatures.isRightHandDrive(c);
        String side = prefs.driveSide();
        rhd = Prefs.DRIVE_RIGHT.equals(side) || (Prefs.DRIVE_AUTO.equals(side) && carRhd);
        sysIndicator = CarFeatures.hasSystemLightIndicator(c) || carRhd;

        setBackgroundColor(t.bg);
        setClickable(true);

        LinearLayout card = Ui.row(c);
        card.setGravity(Gravity.NO_GRAVITY);
        card.setBackground(Ui.round(t.panel, dp(28)));
        card.setClipToOutline(true);
        LayoutParams clp = new LayoutParams(-1, -1);
        clp.setMargins(dp(20), dp(20), dp(20), dp(20));
        addView(card, clp);

        // --- menu delle sezioni ---
        LinearLayout menu = Ui.column(c);
        menu.setBackgroundColor(t.day ? 0xFFF6F7F9 : 0xFF111317);
        menu.setPadding(dp(24), dp(24), dp(24), dp(20));
        TextView title = Ui.text(c, L.s(R.string.set_menu_title), 32, t.text, Ui.MEDIUM);
        title.setPadding(dp(12) + (sysIndicator && !rhd ? dp(SYSTEM_LIGHT_INSET) : 0), 0, dp(12), dp(18));
        menu.addView(title);
        menuItems = Ui.column(c);
        menuScroll = new ScrollView(c);
        menuScroll.setVerticalScrollBarEnabled(false);
        menuScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        menuScroll.addView(menuItems, new FrameLayout.LayoutParams(-1, -2));
        menu.addView(menuScroll, Ui.lpWeight(-1, 0, 1));
        // appena si conosce lo spazio, si adatta l'altezza delle voci e si mostra quella selezionata
        menuScroll.addOnLayoutChangeListener((v, left, topY, right, bottomY, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottomY - topY <= 0) return;
            fitMenu();
            if (revealPending) {
                revealPending = false;
                menuScroll.post(this::revealSelected);
            }
        });
        footer = new FrameLayout(c);
        menu.addView(footer, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(8), 0, 0));

        View sep = new View(c);
        sep.setBackgroundColor(t.track);

        // --- contenuto ---
        content = Ui.column(c);
        int insetLeft = sysIndicator && rhd ? dp(SYSTEM_LIGHT_INSET) : 0;
        content.setPadding(dp(44) + insetLeft, dp(34), dp(44), dp(30));

        if (!rhd) {
            card.addView(menu, new LinearLayout.LayoutParams(dp(440), -1));
            card.addView(sep, new LinearLayout.LayoutParams(dp(1), -1));
            card.addView(content, Ui.lpWeight(0, -1, 1));
        } else {
            card.addView(content, Ui.lpWeight(0, -1, 1));
            card.addView(sep, new LinearLayout.LayoutParams(dp(1), -1));
            card.addView(menu, new LinearLayout.LayoutParams(dp(440), -1));
        }

        Updater up = host.updater();
        up.setListener((text, r, busy) -> {
            if (r != null) lastRelease = r;
            lastStatus = text;
            refreshUpdateViews(busy);
        });
        if (SystemClock.elapsedRealtime() - lastQuietCheck > QUIET_CHECK_MS || lastQuietCheck == 0) {
            lastQuietCheck = SystemClock.elapsedRealtime();
            up.checkSilent(prefs.updateRepo(), prefs.githubToken(), r -> {
                if (r != null) lastRelease = r;
                refreshUpdateViews(up.isBusy());
            });
        }

        buildMenu();
        buildFooter(up.isBusy());
        showSection(section);
    }

    // =========================================================================================
    // Menu
    // =========================================================================================

    private void buildMenu() {
        Context c = getContext();
        menuItems.removeAllViews();
        for (int i = 0; i < SEC_NAME.length; i++) {
            final int idx = i;
            boolean on = i == section;
            FrameLayout item = new FrameLayout(c);
            item.setBackground(Ui.pressable(c, on ? t.chip : 0x00000000, 20, t));
            item.setClickable(true);
            item.setOnClickListener(v -> {
                if (section == idx && sub == SUB_NONE) return;
                section = idx;
                sub = SUB_NONE;
                logOpen(idx, SUB_NONE);
                curScroll = null;      // sezione nuova: si parte in cima
                keptSection = -1;
                buildMenu();
                showSection(idx);
            });
            if (on) {
                View bar = new View(c);
                bar.setBackground(Ui.round(t.text, dp(3)));
                item.addView(bar, new LayoutParams(dp(5), dp(Math.max(28, itemDp - 32)), Gravity.CENTER_VERTICAL | (rhd ? Gravity.RIGHT : Gravity.LEFT)));
            }
            LinearLayout r = Ui.row(c);
            r.setPadding(dp(20), 0, dp(20), 0);
            // 1.0.1: voci più compatte (riquadro icona 44 dp, o 40 se lo spazio è poco)
            int boxDp = itemDp >= ITEM_SUB_MIN_DP ? 44 : 40;
            FrameLayout box = new FrameLayout(c);
            box.setBackground(Ui.round(on ? t.text : t.chip, dp(14)));
            box.addView(Ui.icon(c, SEC_ICON[i], on ? t.panel : t.text, 26), new LayoutParams(dp(26), dp(26), Gravity.CENTER));
            r.addView(box, Ui.lp(dp(boxDp), dp(boxDp)));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, L.s(SEC_NAME[i]), 23, t.text, on ? Ui.MEDIUM : Ui.REGULAR)));
            // il sottotitolo si nasconde quando lo spazio non basta
            if (itemDp >= ITEM_SUB_MIN_DP) {
                TextView sub = Ui.oneLine(Ui.text(c, L.s(SEC_SUB[i]), 15, t.sub, Ui.REGULAR));
                tx.addView(sub, Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(3), 0, 0));
            }
            r.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(16), 0, 0, 0));
            item.addView(r, new LayoutParams(-1, -1));
            item.setContentDescription(L.s(SEC_NAME[i]));
            menuItems.addView(item, Ui.margins(new LinearLayout.LayoutParams(-1, dp(itemDp)), 0, 0, 0, i == SEC_NAME.length - 1 ? 0 : dp(ITEM_GAP_DP)));
        }
    }

    /**
     * Adatta l'altezza delle voci allo spazio che resta sopra il riquadro aggiornamenti: se le 7 sezioni ci stanno
     * tutte si vedono senza scorrere; altrimenti restano ad altezza minima e il menu scorre.
     */
    private void fitMenu() {
        int avail = menuScroll.getHeight();
        int n = SEC_NAME.length;
        float perDp = (avail / (float) dp(1) - (n - 1) * ITEM_GAP_DP) / n;
        int want = Math.max(ITEM_MIN_DP, Math.min(ITEM_MAX_DP, (int) perDp));
        if (want == itemDp) return;
        itemDp = want;
        menuScroll.post(() -> {
            buildMenu();
            menuScroll.post(this::revealSelected);
        });
    }

    /** Fa scorrere il menu quanto basta perché la sezione selezionata sia tutta visibile. */
    private void revealSelected() {
        View it = menuItems.getChildAt(section);
        if (it == null) return;
        int vh = menuScroll.getHeight(), sy = menuScroll.getScrollY(), pad = dp(8);
        if (it.getTop() < sy) menuScroll.scrollTo(0, Math.max(0, it.getTop() - pad));
        else if (it.getBottom() > sy + vh) menuScroll.scrollTo(0, it.getBottom() - vh + pad);
    }

    /** Riquadro in fondo al menu: versione installata, oppure nuova versione con "Installa". */
    private void buildFooter(boolean busy) {
        Context c = getContext();
        footer.removeAllViews();
        Updater up = host.updater();
        Updater.Release r = lastRelease;
        boolean newer = r != null && r.newer && r.apkUrl != null;
        LinearLayout box = Ui.row(c);
        box.setPadding(dp(18), dp(14), dp(14), dp(14));
        box.setMinimumHeight(dp(70));
        if (newer) {
            box.setBackground(Ui.round(t.text, dp(20)));
            box.addView(Ui.icon(c, R.drawable.ic_download, t.panel, 28));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, L.f(R.string.upd_new_short, r.tag), 18, t.panel, Ui.MEDIUM)));
            String sub = busy && lastStatus != null ? lastStatus : L.f(R.string.upd_installed_ver, up.currentVersion());
            tx.addView(Ui.oneLine(Ui.text(c, sub, 14, t.panel, Ui.REGULAR)), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(4), 0, 0));
            tx.getChildAt(1).setAlpha(0.75f);
            box.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, dp(10), 0));
            TextView inst = Ui.text(c, L.s(R.string.btn_install), Ui.ts(18), t.text, Ui.MEDIUM);
            inst.setGravity(Gravity.CENTER);
            inst.setPadding(tp(20), 0, tp(20), 0);
            inst.setBackground(Ui.pressable(c, t.panel, 14 * Ui.K, t));
            inst.setClickable(!busy);
            inst.setAlpha(busy ? 0.5f : 1f);
            inst.setOnClickListener(v -> up.install(r, prefs.githubToken()));
            box.addView(inst, Ui.lp(-2, tp(52)));
        } else {
            box.setBackground(Ui.round(t.chip, dp(20)));
            boolean known = r != null;
            box.addView(Ui.icon(c, known ? R.drawable.ic_check : R.drawable.ic_info, known ? t.battery : t.sub, 26));
            LinearLayout tx = Ui.column(c);
            tx.addView(Ui.oneLine(Ui.text(c, "MG4 Launcher " + up.currentVersion(), 18, t.text, Ui.MEDIUM)));
            String sub = busy && lastStatus != null ? lastStatus : L.s(known ? R.string.upd_current : R.string.upd_unknown);
            tx.addView(Ui.oneLine(Ui.text(c, sub, 14, t.sub, Ui.REGULAR)), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(4), 0, 0));
            box.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), dp(14), 0, 0, 0));
        }
        footer.addView(box, new LayoutParams(-1, -2));
    }

    private void refreshUpdateViews(boolean busy) {
        buildFooter(busy);
        if (updSub != null) {
            Context c = getContext();
            updSub.setVisibility(VISIBLE);
            updSub.setText(lastStatus != null ? lastStatus
                    : lastRelease == null ? L.s(R.string.upd_unknown)
                    : lastRelease.newer ? L.f(R.string.upd_new, lastRelease.tag)
                    : L.s(R.string.upd_current));
            updCheckBtn.setEnabled(!busy);
            updCheckBtn.setAlpha(busy ? 0.5f : 1f);
            boolean canInstall = !busy && lastRelease != null && lastRelease.newer && lastRelease.apkUrl != null;
            updInstallBtn.setVisibility(canInstall ? VISIBLE : GONE);
        }
    }

    // =========================================================================================
    // Contenuto delle sezioni
    // =========================================================================================

    /**
     * 1.0.4 (issue #33): posizione della pagina. Cambiando un'opzione la sezione si ricostruisce: si rimette lo
     * scorrimento dov'era. Statico perché alcune opzioni (tema, dimensione) ricreano tutte le impostazioni: in quel caso
     * si salva la posizione quando le vecchie impostazioni si chiudono e vale se le nuove si aprono entro pochi secondi. Cambiando sezione dal menu si parte sempre in cima.
     */
    private static int keptSection = -1, keptY;
    private static long keptAt;
    private ScrollView curScroll;
    private int curKey = -1;

    /** 1.3.0: impostazioni già aperte: mostra quella sezione (-1 = resta dove sei). */
    public void showSectionFromOutside(int s) {
        if (s >= SEC_CAR && s <= SEC_SYSTEM) showSection(s);
    }

    private void showSection(int s) {
        Context c = getContext();
        if (s != SEC_SYSTEM && !(s == SEC_DRIVE && sub == SUB_PROFILE)) sub = SUB_NONE;   // sottomenu: Sistema, e il profilo in Guida
        int key = s + sub * 100;
        int keep = 0;
        if (curScroll != null && curKey == key) keep = curScroll.getScrollY();
        else if (curScroll == null && keptSection == key && SystemClock.uptimeMillis() - keptAt < 5000) keep = keptY;
        curScroll = null;
        curKey = key;
        content.removeAllViews();
        diagText = null;
        logUploadSub = null;
        logSaveSub = null;
        updSub = null;

        // intestazione: titolo + chiudi
        LinearLayout head = Ui.row(c);
        if (sub != SUB_NONE) {
            // "‹ Sistema" (o "‹ Prove e diagnostica" dalla pagina dei servizi auto) per tornare indietro
            int back = sub == SUB_DIAG ? SUB_TESTS : sub == SUB_LICENSE_TEXT ? SUB_LICENSE : SUB_NONE;
            String backName = L.s(back == SUB_TESTS ? R.string.set_tests : back == SUB_LICENSE ? R.string.lic_title : SEC_NAME[s]);
            TextView bk = Ui.text(c, "‹ " + backName, Ui.ts(20), t.text, Ui.MEDIUM);
            bk.setGravity(Gravity.CENTER_VERTICAL);
            bk.setPadding(tp(18), 0, tp(22), 0);
            bk.setBackground(Ui.pressable(c, t.chip, 32 * Ui.K, t));
            bk.setClickable(true);
            bk.setContentDescription(L.s(R.string.btn_back) + " " + backName);
            bk.setOnClickListener(v -> {
                sub = back;
                curScroll = null;
                showSection(section);
            });
            head.addView(bk, Ui.margins(Ui.lp(-2, tp(64)), 0, 0, dp(20), 0));
        }
        int titleRes = sub == SUB_LAUNCH_MORE ? R.string.set_launch_more : sub == SUB_TESTS ? R.string.set_tests
                : sub == SUB_DIAG ? R.string.set_diag_title : sub == SUB_LICENSE ? R.string.lic_title
                : sub == SUB_LICENSE_TEXT ? R.string.lic_full : SEC_NAME[s];
        String title = sub == SUB_PROFILE ? profileTitle(profileIdx) : L.s(titleRes);
        head.addView(Ui.oneLine(Ui.text(c, title, 34, t.text, Ui.MEDIUM)), Ui.lpWeight(0, -2, 1));
        head.addView(Ui.iconButton(c, t, R.drawable.ic_close, t.text, t.chip, 64, 30, 32, L.s(R.string.close), v -> host.closeSettings()));
        content.addView(head, new LinearLayout.LayoutParams(-1, -2));

        if (sub == SUB_DIAG) {
            buildDiag(c);
            refreshTick.run();
            return;
        }

        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(OVER_SCROLL_NEVER);
        curScroll = sv;
        if (keep > 0) {
            final int y0 = keep;
            // dopo il layout (prima la pagina ha altezza 0 e lo scorrimento verrebbe azzerato), senza animazione
            sv.addOnLayoutChangeListener(new OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int tp, int r, int b, int ol, int ot, int or, int ob) {
                    if (sv.getChildCount() == 0 || sv.getChildAt(0).getHeight() == 0) return;
                    sv.removeOnLayoutChangeListener(this);
                    sv.scrollTo(0, y0);
                }
            });
        }
        LinearLayout col = Ui.column(c);
        col.setPadding(0, dp(26), 0, 0);
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));
        content.addView(sv, Ui.lpWeight(-1, 0, 1));

        switch (s) {
            case SEC_CAR: buildCar(c, col); break;
            case SEC_DRIVE:
                if (sub == SUB_PROFILE) buildProfile(c, col);
                else buildDrive(c, col);
                break;
            case SEC_HOME: buildHome(c, col); break;
            case SEC_BAR: buildBar(c, col); break;
            case SEC_CHARGE: buildCharge(c, col); break;
            case SEC_MEDIA: buildMedia(c, col); break;
            case SEC_GESTURES: buildGestures(c, col); break;
            case SEC_LOOK: buildLook(c, col); break;
            case SEC_SOUNDS: buildSounds(c, col); break;
            default:
                if (sub == SUB_LAUNCH_MORE) buildLaunchMore(c, col);
                else if (sub == SUB_TESTS) buildTests(c, col);
                else if (sub == SUB_LICENSE) buildLicense(c, col);
                else if (sub == SUB_LICENSE_TEXT) buildLicenseText(c, col);
                else buildSystem(c, col);
                break;
        }
        refreshTick.run();
    }

    private void buildCar(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_car_color)));
        LinearLayout sw = Ui.row(c);
        int sel = prefs.carColorIndex();
        for (int i = 0; i < Prefs.CAR_COLORS.length; i++) {
            final int idx = i;
            sw.addView(swatch(c, Prefs.CAR_COLOR_VALUES[i], i == sel, Prefs.CAR_COLORS[i], v -> {
                prefs.setCarColorIndex(idx);
                com.mg4.launcher.svc.CarColorShare.publish(c, Prefs.CAR_COLORS[idx]);   // 1.0.8: per le altre app MG4
                // 1.0.4: col nuovo colore si scarica il suo pacchetto e si cancella il vecchio
                if (prefs.chargeAnim()) com.mg4.launcher.svc.ChargePack.ensure(c, Prefs.CAR_COLORS[idx], CarView.WHEEL_KEYS[prefs.wheelIndex()], true);
                host.settingsChanged(false);
                reshow();
            }), Ui.margins(Ui.lp(tp(72), tp(72)), 0, 0, dp(16), 0));
        }
        col.addView(sw, top(14));
        col.addView(Ui.text(c, Prefs.CAR_COLORS[sel], 18, t.sub, Ui.REGULAR), top(14));
        // cerchi (0.9.3): miniature come i colori, quelli della foto sono "di serie"
        col.addView(label(c, L.s(R.string.set_wheels).toUpperCase(java.util.Locale.getDefault())), top(30));
        LinearLayout wr = Ui.row(c);
        int wsel = prefs.wheelIndex();
        for (int i = 0; i < Prefs.WHEEL_RES.length; i++) {
            final int idx = i;
            wr.addView(wheelThumb(c, i, i == wsel, v -> {
                prefs.setWheelIndex(idx);
                com.mg4.launcher.svc.CarColorShare.publishWheel(c, CarView.WHEEL_KEYS[idx]);   // 1.4.4: per le altre app MG4
                // 1.4.4 (punto 8B): animazione di ricarica del nuovo cerchio
                if (prefs.chargeAnim()) com.mg4.launcher.svc.ChargePack.ensure(c, Prefs.CAR_COLORS[prefs.carColorIndex()], CarView.WHEEL_KEYS[idx], true);
                host.settingsChanged(false);
                reshow();
            }), Ui.margins(Ui.lp(tp(92), tp(92)), 0, 0, dp(18), 0));
        }
        col.addView(wr, top(14));
        col.addView(Ui.text(c, L.s(Prefs.WHEEL_NAMES[wsel]), 18, t.sub, Ui.REGULAR), top(14));

        col.addView(label(c, L.s(R.string.set_bodywork)), top(30));
        LinearLayout card = card(c);
        card.addView(row(c, L.s(R.string.set_black_roof), L.s(R.string.set_black_roof_sub),
                toggle(c, prefs.blackRoof(), on -> {
                    prefs.setBlackRoof(on);
                    host.settingsChanged(false);
                    reshow();
                }), true));
        col.addView(card, topFull(14));
        // anteprima dell'auto con colore e tetto scelti
        CarView car = new CarView(c);
        car.setLook(Prefs.CAR_COLOR_VALUES[sel], prefs.blackRoof(), prefs.wheelIndex(), t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(520), dp(230));
        lp.gravity = rhd ? Gravity.LEFT : Gravity.RIGHT;
        lp.topMargin = dp(10);
        col.addView(car, lp);

        // 1.0.0 (punto 11): lato guida, spostato qui da "Avvio e app"
        col.addView(label(c, L.s(R.string.set_drive_side)), top(30));
        boolean carRight = CarFeatures.isRightHandDrive(c);
        String[][] sides = {
                {Prefs.DRIVE_AUTO, L.s(R.string.drive_auto) + " · " + L.s(carRight ? R.string.drive_right : R.string.drive_left)},
                {Prefs.DRIVE_LEFT, L.s(R.string.drive_left)},
                {Prefs.DRIVE_RIGHT, L.s(R.string.drive_right)}};
        Flow fd = new Flow(c);
        for (String[] m : sides) {
            fd.addView(choice(c, m[1], m[0].equals(prefs.driveSide()), v -> {
                if (m[0].equals(prefs.driveSide())) return;
                prefs.setDriveSide(m[0]);
                host.settingsChanged(true);   // ricostruisce la home (e le impostazioni) nella nuova disposizione
            }));
        }
        col.addView(fd, topFull(14));
        col.addView(Ui.text(c, L.s(R.string.drive_hint), 17, t.sub, Ui.REGULAR), top(14));
        buildCamera(c, col);   // 1.4.2 (punto 1b, 1g)
        col.addView(label(c, L.s(R.string.power_off)), top(30));
        // 1.0.5: Spegni la vettura (solo in P, conferma in basso)
        LinearLayout pc = card(c);
        TextView pb = Ui.text(c, L.s(R.string.power_off_btn), Ui.ts(20), 0xFFFFFFFF, Ui.MEDIUM);
        pb.setGravity(Gravity.CENTER);
        pb.setPadding(tp(28), 0, tp(28), 0);
        pb.setBackground(Ui.pressable(c, Confirm.DANGER, 16 * Ui.K, t));
        pb.setClickable(true);
        pb.setOnClickListener(v -> PowerOff.ask(this, t, host.vehicle()));
        pb.setLayoutParams(new LinearLayout.LayoutParams(-2, tp(60)));
        pc.addView(row(c, L.s(R.string.power_off), L.s(R.string.power_off_sub), pb, true));
        col.addView(pc, topFull(14));
    }

    /**
     * 1.4.2 (punto 1b): scelta «Telecamera», una sola per la retromarcia e per il tasto 360 (decisione di Ernesto):
     * Automatica (di serie), Originale, ogni app 360 esterna installata; «Altra app…» e «Nascosto» in fondo valgono solo
     * per il tasto 360. Sotto, la sicurezza della telecamera (punto 1g): interruttore, stato e ultime riparazioni.
     */
    private void buildCamera(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_camera)), top(30));
        LinearLayout card = card(c);
        String cam = prefs.cam360();
        java.util.List<String[]> known = Cam360.knownInstalled(c);
        String camPkg = cam.startsWith(Prefs.CAM_APP) ? cam.substring(Prefs.CAM_APP.length())
                : Prefs.CAM_MG4.equals(cam) ? Cam360.mg4Package(c) : null;
        int knownSel = -1;
        for (int i = 0; i < known.size(); i++) if (known.get(i)[0].equals(camPkg)) knownSel = i;
        boolean camOther = knownSel < 0 && (cam.startsWith(Prefs.CAM_APP) || Prefs.CAM_MG4.equals(cam));
        // prima riga: Automatica, Originale e le app 360 note installate
        LinearLayout camRow = Ui.row(c);
        java.util.List<String[]> first = new java.util.ArrayList<>();
        first.add(new String[]{Prefs.CAM_AUTO, L.s(R.string.cam360_auto)});
        if (Cam360.hasOriginal(c)) first.add(new String[]{Prefs.CAM_ORIGINAL, L.s(R.string.cam_original)});
        for (String[] k : known) first.add(new String[]{Prefs.CAM_APP + k[0], k[1]});
        for (int i = 0; i < first.size(); i++) {
            final String val = first.get(i)[0];
            boolean on = val.equals(cam) || (Prefs.CAM_AUTO.equals(val) && cam.isEmpty())
                    || (knownSel >= 0 && val.equals(Prefs.CAM_APP + camPkg));
            TextView ch = choice(c, first.get(i)[1], on, v -> {
                if (on) return;
                setCamera(c, val);
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (!on) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            camRow.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        LinearLayout camBox = Ui.column(c);
        camBox.addView(camRow);
        // in fondo, solo per il tasto 360: Altra app… e Nascosto
        LinearLayout only = Ui.row(c);
        only.setGravity(Gravity.CENTER_VERTICAL);
        only.addView(Ui.text(c, L.s(R.string.set_camera_only360), 17, t.sub, Ui.REGULAR), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, 0, dp(12), 0));
        String appLabel = camOther && camPkg != null ? Cam360.label(c, camPkg) : L.s(R.string.cam360_app);
        TextView other = choice(c, appLabel, camOther, v -> pickCam360App(c));   // sempre apre l'elenco
        other.setPadding(tp(20), 0, tp(20), 0);
        other.setMaxWidth(tp(340));
        other.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (!camOther) other.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
        only.addView(other, new LinearLayout.LayoutParams(-2, tp(60)));
        boolean hidden = Prefs.CAM_HIDDEN.equals(cam);
        TextView hid = choice(c, L.s(R.string.cam360_hidden), hidden, v -> {
            if (!Prefs.CAM_HIDDEN.equals(prefs.cam360())) setCamera(c, Prefs.CAM_HIDDEN);
        });
        hid.setPadding(tp(20), 0, tp(20), 0);
        if (!hidden) hid.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
        only.addView(hid, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), dp(8), 0, 0, 0));
        camBox.addView(only, Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(10), 0, 0));
        // riga di aiuto e, se l'ha scelta il controllo, quando
        String help = L.s(R.string.set_camera_help);
        long at = prefs.camGuardChosenAt();
        if (at > 0 && Prefs.CAM_ORIGINAL.equals(cam))
            help += "  " + String.format(L.s(R.string.set_camera_chosen), new java.text.SimpleDateFormat("d MMM yyyy", L.locale()).format(new java.util.Date(at)));
        camBox.addView(Ui.text(c, help, 17, t.sub, Ui.REGULAR), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(10), 0, 0));
        card.addView(rowBelow(c, L.s(R.string.set_camera_pick), L.s(R.string.set_camera_pick_sub), camBox, false));
        // 1.4.2 (punto 1g): sicurezza della telecamera
        card.addView(row(c, L.s(R.string.camguard_title), L.s(R.string.camguard_sub),
                toggle(c, prefs.camGuard(), on -> {
                    prefs.setCamGuard(on);
                    com.mg4.launcher.svc.Diag.put("retro.sicurezza", "«Ripara la telecamera da sola» " + (on ? "acceso" : "spento") + " dall'utente");
                    reshow();
                }), false));
        card.addView(row(c, L.s(R.string.camguard_state), camGuardStateText(), spacer0(c), false));
        card.addView(row(c, L.s(R.string.camguard_recent), camRepairsText(c), spacer0(c), true));
        col.addView(card, topFull(14));
    }

    /**
     * 1.4.2 (punto 4): «Temi delle feste» Automatico / Spento; con Automatico «Adesso:/Prossimo:», una riga per tema
     * (periodo di quest'anno come sottotitolo, «Prova» e interruttore) e «Animazione che scende».
     */
    private void buildHolidays(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_holidays)), top(28));
        String hm = prefs.holidayTheme();
        String[][] hms = {{FestiveCalendar.AUTO, L.s(R.string.holiday_auto)}, {FestiveCalendar.OFF, L.s(R.string.holiday_off)}};
        Flow fh = new Flow(c);
        for (String[] m : hms) {
            fh.addView(choice(c, m[1], m[0].equals(hm), v -> {
                if (m[0].equals(prefs.holidayTheme())) return;
                prefs.setHolidayTheme(m[0]);
                Festive.current(c, prefs);   // riga tema.feste
                host.settingsChanged(true);
            }));
        }
        col.addView(fh, topFull(14));
        if (!FestiveCalendar.AUTO.equals(hm)) return;
        java.time.LocalDate today = Festive.today();
        String cc = Festive.countryCode();
        FestiveCalendar.Enabled en = prefs::holidayOn;
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d MMM", L.locale());
        LinearLayout hc = card(c);
        String state;
        if (today.getYear() < FestiveCalendar.MIN_YEAR) state = L.s(R.string.holiday_clock);
        else {
            int now = FestiveCalendar.pick(hm, today, cc, en);
            Object[] nx = FestiveCalendar.next(hm, today, cc, en);
            state = now != FestiveCalendar.NONE ? String.format(L.s(R.string.fest_now), Festive.name(now))
                    : nx != null ? String.format(L.s(R.string.fest_next), Festive.name((Integer) nx[0]), fmt(df, (java.time.LocalDate) nx[1]))
                    : L.s(R.string.fest_none);
        }
        hc.addView(row(c, state, "", spacer0(c), false));
        for (int i = 0; i < FestiveCalendar.ALL.length; i++) {
            final int th = FestiveCalendar.ALL[i];
            String sub;
            if (th == FestiveCalendar.COUNTRY && FestiveCalendar.country(cc) == null) sub = L.s(R.string.fest_country_none);
            else {
                java.time.LocalDate[] per = today.getYear() < FestiveCalendar.MIN_YEAR ? null
                        : FestiveCalendar.periodFrom(th, periodYearStart(th, today), cc);
                sub = per == null ? "" : per[0].equals(per[1]) ? String.format(L.s(R.string.fest_day), fmt(df, per[0]))
                        : String.format(L.s(R.string.fest_period), fmt(df, per[0]), fmt(df, per[1]));
                if (th == FestiveCalendar.COUNTRY) {   // Polonia e Portogallo: due giorni
                    FestiveCalendar.Country k = FestiveCalendar.country(cc);
                    if (k != null && k.days.length > 1) {
                        StringBuilder sb = new StringBuilder();
                        for (int[] dd : k.days) {
                            if (sb.length() > 0) sb.append(", ");
                            sb.append(fmt(df, java.time.LocalDate.of(Math.max(today.getYear(), FestiveCalendar.MIN_YEAR), dd[0], dd[1])));
                        }
                        sub = String.format(L.s(R.string.fest_day), sb.toString());
                    }
                }
            }
            LinearLayout right = Ui.row(c);
            right.setGravity(Gravity.CENTER_VERTICAL);
            boolean canTry = th != FestiveCalendar.COUNTRY || FestiveCalendar.country(cc) != null;
            if (canTry) {
                TextView tryB = choice(c, L.s(R.string.fest_try), false, v -> tryHoliday(c, th));
                tryB.setPadding(tp(18), 0, tp(18), 0);
                tryB.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
                right.addView(tryB, Ui.margins(new LinearLayout.LayoutParams(-2, tp(52)), 0, 0, dp(16), 0));
            }
            right.addView(toggle(c, prefs.holidayOn(th), on -> {
                prefs.setHolidayOn(th, on);
                Festive.current(c, prefs);   // riga tema.feste
                host.settingsChanged(true);
            }));
            hc.addView(row(c, Festive.name(th), sub, right, i == FestiveCalendar.ALL.length - 1));
        }
        col.addView(hc, topFull(14));
        LinearLayout sc = card(c);
        sc.addView(row(c, L.s(R.string.fest_anim), L.s(R.string.fest_anim_sub), toggle(c, prefs.holidaySnow(), on -> {
            prefs.setHolidaySnow(on);
            Festive.current(c, prefs);
            host.settingsChanged(true);
        }), true));
        col.addView(sc, topFull(14));
    }

    /** Inizio della ricerca del periodo «di quest'anno»: Natale e Capodanno guardano da dicembre, gli altri da gennaio. */
    private static java.time.LocalDate periodYearStart(int th, java.time.LocalDate today) {
        if (FestiveCalendar.inPeriod(th, today, Festive.countryCode())) return today;   // periodo in corso (es. 2 gennaio)
        if (th == FestiveCalendar.CHRISTMAS || th == FestiveCalendar.NEW_YEAR) return java.time.LocalDate.of(today.getYear(), 12, 1);
        return java.time.LocalDate.of(today.getYear(), 1, 1);
    }

    private static String fmt(java.text.SimpleDateFormat df, java.time.LocalDate d) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.clear();
        cal.set(d.getYear(), d.getMonthValue() - 1, d.getDayOfMonth());
        return df.format(cal.getTime()).replace(".", "");
    }

    /** «Prova»: solo da fermi (velocità sotto 1 km/h, o non letta con la leva in P). */
    private void tryHoliday(Context c, int theme) {
        com.mg4.launcher.svc.VehicleClient v = host.vehicle();
        boolean stopped = true;
        if (v != null) {
            com.mg4.launcher.svc.VehicleClient.State st = v.last();
            stopped = !Float.isNaN(st.speedKmh) ? st.speedKmh < 1f : st.gearRaw == 1;   // velocità non letta: solo in P
        }
        if (!stopped) {
            android.widget.Toast.makeText(c, L.s(R.string.fest_try_moving), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        host.previewFestive(theme);
    }

    /** Nuova scelta «Telecamera» fatta dall'utente: l'etichetta «scelta dal controllo» non vale più. */
    private void setCamera(Context c, String v) {
        prefs.setCam360(v);
        prefs.setCamGuardChosenAt(0);
        com.mg4.launcher.svc.CameraGuard.userChoiceChanged(c);   // 1.4.3 (punto 2c): si riprova da capo
        Cam360.resolve(c, prefs);   // riga barra.tasto360 con la scelta nuova
        if (Prefs.CAM_ORIGINAL.equals(v)) com.mg4.launcher.svc.OrigCamera.ensureAsync(c, "scelta Telecamera = Originale");
        host.settingsChanged(false);
        reshow();
    }

    static String camProblemText(int p) {
        return camProblemText(p, "");
    }

    static String camProblemText(int p, String blocked) {
        switch (p) {
            case 1: return L.s(R.string.camguard_p1);
            case 2: return L.s(R.string.camguard_p2);
            case 3: return L.s(R.string.camguard_p3);
            case 4: return L.s(R.string.camguard_p4);
            case 5: return L.s(R.string.camguard_p5);
            case 6: return L.s(R.string.camguard_p6);
            case 7: return L.s(R.string.camguard_p7);
            case 8: return blocked == null || blocked.isEmpty() ? L.s(R.string.camguard_p2) : String.format(L.s(R.string.camguard_p8), Cam360.nameOf(blocked));
            default: return "";
        }
    }

    private String camGuardStateText() {
        int p = prefs.camGuardProblem();
        if (p == 0) return L.s(prefs.camRepairs().isEmpty() && "—".equals(com.mg4.launcher.svc.Diag.value("retro.sicurezza"))
                ? R.string.camguard_none : R.string.camguard_ok);
        String b = prefs.camBlockedBy();
        return prefs.camGuardFixed() ? String.format(L.s(R.string.camguard_fixed), camProblemText(p, b)) : camProblemText(p, b);
    }

    private String camRepairsText(Context c) {
        java.util.List<String[]> l = prefs.camRepairs();
        if (l.isEmpty()) return L.s(R.string.camguard_recent_none);
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d MMM", L.locale()),
                tf = new java.text.SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a", L.locale());
        StringBuilder sb = new StringBuilder();
        for (String[] r : l) {
            long ms;
            int code;
            try {
                ms = Long.parseLong(r[0]);
                code = Integer.parseInt(r[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            String what = code == 1 ? L.s(R.string.camguard_r1) : code == 2 ? L.s(R.string.camguard_r2)
                    : String.format(L.s(R.string.camguard_r3), Cam360.nameOf(r[2]));
            java.util.Date d = new java.util.Date(ms);
            if (sb.length() > 0) sb.append('\n');
            sb.append(df.format(d)).append(' ').append(tf.format(d)).append(" · ").append(what);
        }
        return sb.toString();
    }

    // =========================================================================================
    // 1.2.0 (punti 8, 10, 11, 13): sezione Guida
    // =========================================================================================

    /** Riga con titolo e spiegazione sopra e il comando sotto, che scorre di lato se non ci sta. */
    private LinearLayout rowBelow(Context c, String title, String subTxt, View below, boolean last) {
        LinearLayout r = row(c, title, subTxt, null, last);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setGravity(Gravity.START);
        r.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(-1, -2));   // in colonna: testo a tutta larghezza
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(below);
        r.addView(hs, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(14), 0, 0));
        return r;
    }

    /** Nomi dei valori di una voce di guida, nell'ordine di VehicleClient.DRV_VALUES. */
    private static String[] driveNames(int kind) {
        int[] v = com.mg4.launcher.svc.VehicleClient.DRV_VALUES[kind];
        String[] out = new String[v.length];
        for (int i = 0; i < v.length; i++) out[i] = HomeView.driveName(kind, v[i]);
        return out;
    }

    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return -1;
    }

    /** Comando dal pulsante delle impostazioni: stesso comando della home, messaggio vero se l'auto non lo accetta. */
    private void driveFromSettings(int kind, int value) {
        com.mg4.launcher.svc.VehicleClient v = host.vehicle();
        if (v == null) return;
        v.setDrive(kind, value, "impostazioni", (val, res) -> {
            int msg = res == com.mg4.launcher.svc.VehicleClient.DRV_REFUSED || res == com.mg4.launcher.svc.VehicleClient.DRV_UNAVAILABLE
                    ? R.string.drv_refused : res == com.mg4.launcher.svc.VehicleClient.DRV_LOCKED ? R.string.drv_regen_locked
                    : res == com.mg4.launcher.svc.VehicleClient.DRV_NOT_STOPPED ? R.string.guida_stopped : 0;
            if (msg != 0) android.widget.Toast.makeText(getContext(), L.s(msg), android.widget.Toast.LENGTH_LONG).show();
            reshow();
        });
    }

    /**
     * 1.3.0 (punto 6): voci del gruppo Guida che l'auto ha, con interruttore e ordine trascinabile.
     * 2.0.1 (punto 4a, issue #76): due schede. «Tasti del menu Guida» (LKA, One Pedal, ACC, riscaldamento della batteria:
     * quali e in che ordine) e le righe (profilo, Modalità di guida, Recupero, personalizzata) come prima. Di serie tutto
     * come oggi. Logica in {@link GuidaChoice}.
     */
    private View guidaList(Context c, com.mg4.launcher.svc.VehicleClient.State s) {
        LinearLayout box = Ui.column(c);
        LinearLayout card = card(c);
        box.addView(card, new LinearLayout.LayoutParams(-1, -2));
        java.util.List<String> avail = new java.util.ArrayList<>();
        boolean prof = !com.mg4.launcher.svc.DriveProfiles.load(c).isEmpty();
        for (String id : Prefs.GD_ALL) if (guidaSupported(s, id, prof)) avail.add(id);
        if (!s.connected || avail.isEmpty()) {
            card.addView(row(c, L.s(R.string.set_charge_pick_wait), "", spacer0(c), true));
            return box;
        }
        java.util.List<String> saved = prefs.guidaItems();
        // tasti
        java.util.List<String> kOrder = new java.util.ArrayList<>();
        java.util.Set<String> kOn = new java.util.HashSet<>();
        for (String id : GuidaChoice.keys(saved)) if (avail.contains(id)) {
            kOrder.add(id);
            if (!Prefs.GD_HEAT.equals(id) || prefs.heatGuidaButton()) kOn.add(id);
        }
        for (String id : avail) if (GuidaChoice.isKey(id) && !kOrder.contains(id)) kOrder.add(id);
        java.util.Map<String, String> names = new java.util.HashMap<>();
        for (String id : Prefs.GD_ALL) names.put(id, guidaName(id));
        card.addView(row(c, L.s(R.string.set_guida_keys), L.s(R.string.set_guida_keys_sub), spacer0(c), false));
        if (kOrder.isEmpty()) card.addView(row(c, L.s(R.string.set_guida_keys_none), "", spacer0(c), true));
        else card.addView(orderList(c, kOrder, names, kOn, GuidaChoice.KEYS.length, out -> {
            // il riscaldamento ha anche la sua impostazione di sempre (pulsante nel gruppo Guida)
            // 2.0.5 (punto 3, issue #92): con lo stato non leggibile la voce non è in elenco: la scelta resta com'era
            boolean heatKept = !avail.contains(Prefs.GD_HEAT);
            boolean heat = GuidaChoice.heatChoice(out, avail, prefs.heatGuidaButton());
            if (heat != prefs.heatGuidaButton()) {
                prefs.setHeatGuidaButton(heat);
                com.mg4.launcher.svc.Diag.put("ricarica.riscaldamento", "pulsante nel gruppo Guida: " + (heat ? "acceso" : "spento"));
            }
            java.util.List<String> now = prefs.guidaItems();
            prefs.setGuidaItems(GuidaChoice.saveKeysKeepingHeat(out, now, avail));
            com.mg4.launcher.svc.Diag.put("verifica.guida", "✓ tasti scelti: " + (out.isEmpty() ? "nessuno" : android.text.TextUtils.join(", ", out))
                    + " · righe: " + android.text.TextUtils.join(", ", GuidaChoice.rows(prefs.guidaItems()))
                    + (heatKept ? " · riscaldamento: scelta conservata (stato non leggibile)" : ""));
            host.settingsChanged(false);
        }));
        // righe (come prima)
        java.util.List<String> rOrder = new java.util.ArrayList<>();
        java.util.Set<String> rOn = new java.util.HashSet<>();
        for (String id : GuidaChoice.rows(saved)) if (avail.contains(id)) {
            rOrder.add(id);
            rOn.add(id);
        }
        for (String id : avail) if (!GuidaChoice.isKey(id) && !rOrder.contains(id)) rOrder.add(id);
        if (!rOrder.isEmpty()) {
            LinearLayout rc = card(c);
            rc.addView(row(c, L.s(R.string.set_guida_rows), L.s(R.string.set_guida_rows_sub), spacer0(c), false));
            rc.addView(orderList(c, rOrder, names, rOn, GuidaChoice.ROWS.length, out -> {
                java.util.List<String> now = prefs.guidaItems();
                prefs.setGuidaItems(GuidaChoice.saveRows(out, now, avail));
                com.mg4.launcher.svc.Diag.put("guida.voci", "righe mostrate: " + (out.isEmpty() ? "nessuna" : android.text.TextUtils.join(", ", out)));
                host.settingsChanged(false);
            }));
            box.addView(rc, topFull(14));
        }
        return box;
    }

    static boolean guidaSupported(com.mg4.launcher.svc.VehicleClient.State s, String id, boolean profiles) {
        switch (id) {
            case Prefs.GD_LKA: return s.lka >= 0;
            case Prefs.GD_OPD: return s.opd >= 0;
            case Prefs.GD_ACC: return s.accTja >= 0;
            case Prefs.GD_HEAT: return com.mg4.launcher.svc.VehicleClient.heatValid(s.batteryHeat);
            case Prefs.GD_BEAM: return s.autoBeam >= 0;   // 2.0.2
            case Prefs.GD_SIGNS: return s.signs >= 0;
            case Prefs.GD_PROFILES: return profiles;
            case Prefs.GD_MODE: return s.driveMode >= 0;
            case Prefs.GD_REGEN: return s.regen >= 0;
            default: return s.powertrain >= 0 || s.steering >= 0 || s.pedal >= 0;
        }
    }

    private static String guidaName(String id) {
        switch (id) {
            case Prefs.GD_LKA: return L.s(R.string.tile_lka) + " (LKA)";
            case Prefs.GD_OPD: return "One Pedal";
            case Prefs.GD_ACC: return L.s(R.string.tile_acc);
            case Prefs.GD_HEAT: return L.s(R.string.tile_batt_heat);
            case Prefs.GD_BEAM: return L.s(R.string.tile_auto_beam);
            case Prefs.GD_SIGNS: return L.s(R.string.tile_signs);
            case Prefs.GD_PROFILES: return L.s(R.string.prf_quick);
            case Prefs.GD_MODE: return L.s(R.string.drv_mode);
            case Prefs.GD_REGEN: return L.s(R.string.drv_regen);
            default: return L.s(R.string.gd_custom);
        }
    }

    private void buildDrive(Context c, LinearLayout col) {
        com.mg4.launcher.svc.VehicleClient v = host.vehicle();
        com.mg4.launcher.svc.VehicleClient.State s = v == null ? new com.mg4.launcher.svc.VehicleClient.State() : v.last();
        // modalità, recupero e voci Custom: lo stato vero dell'auto, un tocco cambia (come il gruppo Guida della home)
        col.addView(label(c, L.s(R.string.drv_mode_card)));
        LinearLayout card = card(c);
        boolean any = false;
        int[][] vals = com.mg4.launcher.svc.VehicleClient.DRV_VALUES;
        if (s.driveMode >= 0) {
            card.addView(rowBelow(c, L.s(R.string.drv_mode), L.s(R.string.drv_mode_sub),
                    choices(c, driveNames(0), indexOf(vals[0], s.driveMode), i -> driveFromSettings(0, vals[0][i])), false));
            any = true;
        }
        if (s.regen >= 0) {
            LinearLayout r = rowBelow(c, L.s(R.string.drv_regen), L.s(s.regenLocked ? R.string.drv_regen_locked : R.string.drv_regen_sub),
                    choices(c, driveNames(1), indexOf(vals[1], s.regen), i -> {
                        if (!host.vehicle().last().regenLocked) driveFromSettings(1, vals[1][i]);
                    }), false);
            if (s.regenLocked) r.getChildAt(1).setAlpha(0.45f);
            card.addView(r);
            any = true;
        }
        if (s.driveMode == 7) {
            int[] kinds = {2, 3, 4};
            int[] names = {R.string.drv_power, R.string.drv_steer, R.string.drv_pedal};
            int[] cur = {s.powertrain, s.steering, s.pedal};
            for (int k = 0; k < 3; k++) {
                if (cur[k] < 0) continue;
                final int kind = kinds[k];
                card.addView(rowBelow(c, L.s(names[k]), k == 2 ? L.s(R.string.drv_pedal_sub) : L.s(R.string.drv_custom_sub),
                        choices(c, driveNames(kind), indexOf(vals[kind], cur[k]), i -> driveFromSettings(kind, vals[kind][i])), false));
            }
        }
        if (!any) card.addView(row(c, L.s(R.string.drv_none), L.s(R.string.drv_none_sub), spacer0(c), false));
        col.addView(card, topFull(14));

        // 1.3.8 (punto 4A e 4C): icona della ricarica wireless e chiusura della tendina del clima, spente di serie. Si
        // vedono solo se l'auto ha il caricatore (primo valore diverso da 0) e il servizio del pannello clima è riconosciuto.
        // 1.3.9 (punto 3): l'icona della ricarica wireless non ha più un interruttore (segue lo stato del piatto)
        boolean hv = com.mg4.launcher.svc.HvacAutoClose.unavailable(c) == null;
        if (hv) {
            col.addView(label(c, L.s(R.string.set_sys_card2)), top(30));
            LinearLayout sc = card(c);
            sc.addView(row(c, L.s(R.string.set_hvac_close), L.s(R.string.set_hvac_close_sub),
                    toggle(c, prefs.hvacAutoClose(), on -> {
                        prefs.setHvacAutoClose(on);
                        Diag.put("tendina.clima", "opzione " + (on ? "accesa" : "spenta") + " dalle impostazioni");
                    }), true));
            col.addView(sc, topFull(14));
        }

        // 1.3.0 (punto 6, issue #37): voci del gruppo Guida della barra in basso, con interruttore e ordine. Il pulsante del
        // riscaldamento della batteria (1.2.0, punto 8) è una di queste voci (stessa impostazione di prima).
        col.addView(label(c, L.s(R.string.set_guida_items)), top(30));
        col.addView(guidaList(c, s), topFull(14));

        // profili di guida (punto 11)
        col.addView(label(c, L.s(R.string.prf_card)), top(30));
        LinearLayout pc = card(c);
        java.util.List<com.mg4.launcher.svc.DriveProfiles.Profile> list = com.mg4.launcher.svc.DriveProfiles.load(c);
        int def = com.mg4.launcher.svc.DriveProfiles.defaultIndex(c);
        for (int i = 0; i < list.size(); i++) {
            final int idx = i;
            com.mg4.launcher.svc.DriveProfiles.Profile p = list.get(i);
            StringBuilder sum = new StringBuilder(profileSummary(p));
            if (i == def) sum.insert(0, L.s(R.string.prf_is_default) + " · ");
            if (!p.phone.isEmpty()) sum.append(" · ").append(L.s(R.string.prf_has_phone));
            LinearLayout btns = Ui.row(c);
            btns.addView(button(c, L.s(R.string.prf_apply), b -> com.mg4.launcher.svc.DriveProfiles.apply(c, idx,
                    com.mg4.launcher.svc.DriveProfiles.WHY_MANUAL, (ok, why) -> profileToast(ok, why))));
            btns.addView(button(c, L.s(R.string.prf_edit), b -> {
                profileIdx = idx;
                sub = SUB_PROFILE;
                curScroll = null;
                showSection(section);
            }), Ui.margins(Ui.lp(-2, tp(60)), dp(8), 0, 0, 0));
            pc.addView(row(c, profileTitle(i), sum.toString(), btns, false));
        }
        if (list.size() < com.mg4.launcher.svc.DriveProfiles.MAX) {
            pc.addView(row(c, L.s(R.string.prf_new), L.f(R.string.prf_new_sub, com.mg4.launcher.svc.DriveProfiles.MAX),
                    button(c, L.s(R.string.prf_add), b -> {
                        java.util.List<com.mg4.launcher.svc.DriveProfiles.Profile> l = com.mg4.launcher.svc.DriveProfiles.load(c);
                        com.mg4.launcher.svc.DriveProfiles.Profile np = new com.mg4.launcher.svc.DriveProfiles.Profile();
                        np.name = L.f(R.string.prf_default_name, l.size() + 1);
                        l.add(np);
                        com.mg4.launcher.svc.DriveProfiles.save(c, l);
                        com.mg4.launcher.svc.Diag.put("profilo.salvati", "nuovo profilo " + l.size());
                        profileIdx = l.size() - 1;
                        sub = SUB_PROFILE;
                        curScroll = null;
                        showSection(section);
                    }), false));
        }
        if (!list.isEmpty()) {
            String[] dn = new String[list.size() + 1];
            dn[0] = L.s(R.string.prf_none);
            for (int i = 0; i < list.size(); i++) dn[i + 1] = profileTitle(i);
            pc.addView(rowBelow(c, L.s(R.string.prf_default), L.s(R.string.prf_default_sub), choices(c, dn, def + 1, i -> {
                com.mg4.launcher.svc.DriveProfiles.setDefaultIndex(c, i - 1);
                com.mg4.launcher.svc.Diag.put("profilo.salvati", "predefinito: " + (i == 0 ? "nessuno" : "profilo " + i));
                reshow();
            }), false));
        }
        boolean control = com.mg4.launcher.svc.DriveProfiles.controlInstalled(c);
        pc.addView(row(c, L.s(R.string.prf_auto), L.s(control ? R.string.prf_auto_control : R.string.prf_auto_sub),
                toggle(c, com.mg4.launcher.svc.DriveProfiles.autoOn(c), on -> {
                    com.mg4.launcher.svc.DriveProfiles.setAutoOn(c, on);
                    com.mg4.launcher.svc.Diag.put("profilo.salvati", "profili automatici: " + (on ? "accesi" : "spenti") + (control ? " (MG4 Control installata)" : ""));
                }), false));
        LinearLayout fileBtns = Ui.row(c);
        fileBtns.addView(button(c, L.s(R.string.prf_export), b -> new Thread(() -> {
            String path = com.mg4.launcher.svc.DriveProfiles.exportFile(c);
            main.post(() -> android.widget.Toast.makeText(c, path != null ? L.f(R.string.prf_exported, path) : L.s(R.string.prf_file_failed),
                    android.widget.Toast.LENGTH_LONG).show());
        }, "mg4-profili-file").start()));
        fileBtns.addView(button(c, L.s(R.string.prf_import), b -> Confirm.show(this, t, L.s(R.string.prf_import), L.s(R.string.prf_import_confirm),
                L.s(R.string.btn_cancel), L.s(R.string.prf_import), () -> new Thread(() -> {
                    int n = com.mg4.launcher.svc.DriveProfiles.importFile(c);
                    main.post(() -> {
                        android.widget.Toast.makeText(c, n >= 0 ? L.f(R.string.prf_imported, n) : L.s(R.string.prf_file_failed),
                                android.widget.Toast.LENGTH_LONG).show();
                        reshow();
                    });
                }, "mg4-profili-file").start())), Ui.margins(Ui.lp(-2, tp(60)), dp(8), 0, 0, 0));
        pc.addView(row(c, L.s(R.string.prf_file), L.s(R.string.prf_file_sub), fileBtns, true));
        col.addView(pc, topFull(14));
        buildClusterModule(c, col);
    }

    /** 1.2.0 (punto 13): modulo nel quadro strumenti (vedi ClusterModule). */
    private void buildClusterModule(Context c, LinearLayout col) {
        // 1.2.1 (come la SWI69): senza schermo 1 o senza l'app del quadro la voce resta NASCOSTA; il Controllo funzioni
        // scrive "non disponibile su questa auto" (riga quadro)
        String missing = com.mg4.launcher.svc.ClusterModule.missing(c);
        if (missing != null) return;
        col.addView(label(c, L.s(R.string.cl_card)));
        LinearLayout cc = card(c);
        boolean control = com.mg4.launcher.svc.DriveProfiles.controlInstalled(c);
        if (control) {
            cc.addView(row(c, L.s(R.string.cl_title), L.s(R.string.cl_control), spacer0(c), true));
            col.addView(cc, topFull(14));
            return;
        }
        boolean on = prefs.clusterModule();
        cc.addView(row(c, L.s(R.string.cl_title), L.s(R.string.cl_sub), toggle(c, on, v -> {
            prefs.setClusterModule(v);
            com.mg4.launcher.svc.Diag.put("quadro.modulo", "opzione " + (v ? "accesa" : "spenta"));
            com.mg4.launcher.svc.ClusterModule.refresh();
            reshow();
        }), !on));
        if (on) {
            String[] pn = {L.s(R.string.cl_page_nav), L.s(R.string.cl_page_media), L.s(R.string.cl_page_both)};
            cc.addView(rowBelow(c, L.s(R.string.cl_pages), L.s(R.string.cl_pages_sub), choices(c, pn, prefs.clusterPages() - 1, i -> {
                prefs.setClusterPages(i + 1);
                com.mg4.launcher.svc.ClusterModule.refresh();
                reshow();
            }), false));
            String[] kn = {L.s(R.string.cl_consumption), L.s(R.string.cl_power), L.s(R.string.cl_tires)};
            cc.addView(rowBelow(c, L.s(R.string.cl_kind), L.s(R.string.cl_kind_sub), choices(c, kn, prefs.clusterKind(), i -> {
                prefs.setClusterKind(i);
                com.mg4.launcher.svc.Diag.put("quadro.modulo", "modulo scelto: " + kn[i]);
                com.mg4.launcher.svc.ClusterModule.refresh();
                reshow();
            }), prefs.clusterKind() != Prefs.CLUSTER_CONSUMPTION));
            if (prefs.clusterKind() == Prefs.CLUSTER_CONSUMPTION) {
                cc.addView(rowBelow(c, L.s(R.string.cl_unit), "", choices(c, new String[]{"kWh/100 km", "Wh/km"}, prefs.clusterPer100() ? 0 : 1, i -> {
                    prefs.setClusterPer100(i == 0);
                    com.mg4.launcher.svc.ClusterModule.refresh();
                    reshow();
                }), true));
            }
        }
        col.addView(cc, topFull(14));
    }

    /** Nome del profilo per lo schermo ("Profilo N" se è vuoto). */
    private String profileTitle(int idx) {
        java.util.List<com.mg4.launcher.svc.DriveProfiles.Profile> l = com.mg4.launcher.svc.DriveProfiles.load(getContext());
        String n = idx >= 0 && idx < l.size() ? l.get(idx).name.trim() : "";
        return n.isEmpty() ? L.f(R.string.prf_default_name, idx + 1) : n;
    }

    private String profileSummary(com.mg4.launcher.svc.DriveProfiles.Profile p) {
        StringBuilder sb = new StringBuilder();
        if (p.drive) {
            if (p.mode >= 0) sb.append(HomeView.driveName(0, p.mode));
            if (p.regen >= 0) sb.append(sb.length() > 0 ? " · " : "").append(L.s(R.string.drv_regen)).append(' ').append(HomeView.driveName(1, p.regen));
            if (p.opd >= 0) sb.append(sb.length() > 0 ? " · " : "").append("One Pedal ").append(L.s(p.opd == 1 ? R.string.on : R.string.off));
        }
        if (p.assist && (p.lka >= 0 || p.acc >= 0 || p.beam >= 0 || p.signs >= 0)) sb.append(sb.length() > 0 ? " · " : "").append(L.s(R.string.prf_part_assist));
        if (p.comfort && (p.heat >= 0 || p.temp >= 0)) sb.append(sb.length() > 0 ? " · " : "").append(L.s(R.string.prf_part_comfort));
        return sb.length() == 0 ? L.s(R.string.prf_empty) : sb.toString();
    }

    private void profileToast(boolean ok, String why) {
        int msg = ok ? R.string.prf_applied : "moving".equals(why) ? R.string.prf_stopped : "level".equals(why) ? R.string.prf_level
                : "busy".equals(why) ? R.string.prf_busy : R.string.prf_partial;
        // 1.4.0 (punto 3): applicato in marcia, il resto alla prima sosta in P
        String tx = "rest".equals(why) ? L.s(R.string.prf_rest_manual) : L.s(msg);
        android.widget.Toast.makeText(getContext(), tx, android.widget.Toast.LENGTH_LONG).show();
    }

    /** Scelte "Non cambiare" + valori: indice 0 = -1. */
    private LinearLayout keepChoices(Context c, String[] names, int[] values, int cur, OnChoice l) {
        String[] all = new String[names.length + 1];
        all[0] = L.s(R.string.prf_keep);
        System.arraycopy(names, 0, all, 1, names.length);
        int sel = cur < 0 ? 0 : indexOf(values, cur) + 1;
        return choices(c, all, sel, i -> l.chosen(i == 0 ? -1 : values[i - 1]));
    }

    private interface ProfileEdit {
        void edit(com.mg4.launcher.svc.DriveProfiles.Profile p);
    }

    /** Cambia il profilo aperto, lo salva e ridisegna la pagina. */
    private void editProfile(ProfileEdit e) {
        java.util.List<com.mg4.launcher.svc.DriveProfiles.Profile> l = com.mg4.launcher.svc.DriveProfiles.load(getContext());
        if (profileIdx < 0 || profileIdx >= l.size()) return;
        e.edit(l.get(profileIdx));
        com.mg4.launcher.svc.DriveProfiles.save(getContext(), l);
        reshow();
    }

    private void buildProfile(Context c, LinearLayout col) {
        java.util.List<com.mg4.launcher.svc.DriveProfiles.Profile> l = com.mg4.launcher.svc.DriveProfiles.load(c);
        if (profileIdx < 0 || profileIdx >= l.size()) {
            sub = SUB_NONE;
            main.post(() -> showSection(section));
            return;
        }
        com.mg4.launcher.svc.DriveProfiles.Profile p = l.get(profileIdx);
        int[][] vals = com.mg4.launcher.svc.VehicleClient.DRV_VALUES;
        LinearLayout nc = card(c);
        nc.addView(row(c, L.s(R.string.prf_name), profileTitle(profileIdx), button(c, L.s(R.string.prf_rename),
                b -> Confirm.input(this, t, L.s(R.string.prf_name), L.s(R.string.prf_name_sub), p.name, L.f(R.string.prf_default_name, profileIdx + 1),
                        L.s(R.string.btn_cancel), L.s(R.string.btn_save), txt -> editProfile(x -> x.name = txt.trim().length() > 30
                                ? txt.trim().substring(0, 30) : txt.trim()))), false));
        // telefono legato: si riconosce dal Bluetooth; il nome del telefono si vede solo qui, mai nei log
        String[] ph = com.mg4.launcher.svc.DriveProfiles.connectedPhone();
        String phoneSub = !p.phone.isEmpty() ? (ph != null && com.mg4.launcher.svc.DriveProfiles.phoneKey(ph[0]).equals(p.phone)
                ? L.f(R.string.prf_phone_linked_now, ph[1]) : L.s(R.string.prf_phone_linked))
                : ph != null ? L.f(R.string.prf_phone_can_link, ph[1]) : L.s(R.string.prf_phone_none);
        View phBtn = !p.phone.isEmpty() ? button(c, L.s(R.string.prf_phone_unlink), b -> editProfile(x -> x.phone = ""))
                : ph != null ? button(c, L.s(R.string.prf_phone_link), b -> {
                    String key = com.mg4.launcher.svc.DriveProfiles.phoneKey(ph[0]);
                    java.util.List<com.mg4.launcher.svc.DriveProfiles.Profile> all = com.mg4.launcher.svc.DriveProfiles.load(c);
                    for (int i = 0; i < all.size(); i++) if (i != profileIdx && key.equals(all.get(i).phone)) all.get(i).phone = "";   // un telefono, un profilo
                    all.get(profileIdx).phone = key;
                    com.mg4.launcher.svc.DriveProfiles.save(c, all);
                    com.mg4.launcher.svc.Diag.put("profilo.salvati", "profilo " + (profileIdx + 1) + " legato al telefono collegato");
                    reshow();
                }) : spacer0(c);
        nc.addView(row(c, L.s(R.string.prf_phone), phoneSub, phBtn, false));
        nc.addView(row(c, L.s(R.string.prf_delete), "", button(c, L.s(R.string.prf_delete), b -> Confirm.show(this, t, L.s(R.string.prf_delete),
                profileTitle(profileIdx), L.s(R.string.btn_cancel), L.s(R.string.prf_delete), () -> {
                    java.util.List<com.mg4.launcher.svc.DriveProfiles.Profile> all = com.mg4.launcher.svc.DriveProfiles.load(c);
                    if (profileIdx < all.size()) all.remove(profileIdx);
                    int d = com.mg4.launcher.svc.DriveProfiles.defaultIndex(c);
                    if (d == profileIdx) com.mg4.launcher.svc.DriveProfiles.setDefaultIndex(c, -1);
                    else if (d > profileIdx) com.mg4.launcher.svc.DriveProfiles.setDefaultIndex(c, d - 1);
                    com.mg4.launcher.svc.DriveProfiles.save(c, all);
                    com.mg4.launcher.svc.Diag.put("profilo.salvati", "profilo " + (profileIdx + 1) + " tolto");
                    sub = SUB_NONE;
                    profileIdx = -1;
                    curScroll = null;
                    showSection(section);
                })), true));
        col.addView(nc, topFull(0));

        // Guida
        col.addView(label(c, L.s(R.string.prf_part_drive)));
        LinearLayout dc = card(c);
        dc.addView(row(c, L.s(R.string.prf_part_drive), L.s(R.string.prf_part_drive_sub), toggle(c, p.drive, on -> editProfile(x -> x.drive = on)), !p.drive));
        if (p.drive) {
            dc.addView(rowBelow(c, L.s(R.string.drv_mode), "", keepChoices(c, driveNames(0), vals[0], p.mode, v -> editProfile(x -> x.mode = v)), false));
            dc.addView(rowBelow(c, L.s(R.string.drv_regen), "", keepChoices(c, driveNames(1), vals[1], p.regen, v -> editProfile(x -> x.regen = v)), false));
            dc.addView(rowBelow(c, "One Pedal", "", keepChoices(c, new String[]{L.s(R.string.on), L.s(R.string.off)}, new int[]{1, 0}, p.opd,
                    v -> editProfile(x -> x.opd = v)), p.mode != 7));
            if (p.mode == 7) {
                dc.addView(rowBelow(c, L.s(R.string.drv_power), "", keepChoices(c, driveNames(2), vals[2], p.power, v -> editProfile(x -> x.power = v)), false));
                dc.addView(rowBelow(c, L.s(R.string.drv_steer), "", keepChoices(c, driveNames(3), vals[3], p.steer, v -> editProfile(x -> x.steer = v)), false));
                dc.addView(rowBelow(c, L.s(R.string.drv_pedal), "", keepChoices(c, driveNames(4), vals[4], p.pedal, v -> editProfile(x -> x.pedal = v)), true));
            }
        }
        col.addView(dc, topFull(14));
        // Assistenza
        col.addView(label(c, L.s(R.string.prf_part_assist)));
        LinearLayout ac = card(c);
        ac.addView(row(c, L.s(R.string.prf_part_assist), L.s(R.string.prf_part_assist_sub), toggle(c, p.assist, on -> editProfile(x -> x.assist = on)), !p.assist));
        if (p.assist) {
            ac.addView(rowBelow(c, "LKA", "", keepChoices(c, new String[]{L.s(R.string.on), L.s(R.string.off)}, new int[]{1, 0}, p.lka,
                    v -> editProfile(x -> x.lka = v)), false));
            ac.addView(rowBelow(c, L.s(R.string.tile_acc), "", keepChoices(c, new String[]{"ACC", "TJA", L.s(R.string.off)}, new int[]{1, 2, 4}, p.acc,
                    v -> editProfile(x -> x.acc = v)), false));
            // 2.0.2 (punto 6)
            ac.addView(rowBelow(c, L.s(R.string.tile_auto_beam), "", keepChoices(c, new String[]{L.s(R.string.on), L.s(R.string.off)}, new int[]{1, 0}, p.beam,
                    v -> editProfile(x -> x.beam = v)), false));
            ac.addView(rowBelow(c, L.s(R.string.tile_signs), "", keepChoices(c, new String[]{L.s(R.string.on), L.s(R.string.off)}, new int[]{1, 0}, p.signs,
                    v -> editProfile(x -> x.signs = v)), true));
        }
        col.addView(ac, topFull(14));
        // Comfort
        col.addView(label(c, L.s(R.string.prf_part_comfort)));
        LinearLayout cc = card(c);
        cc.addView(row(c, L.s(R.string.prf_part_comfort), L.s(R.string.prf_part_comfort_sub), toggle(c, p.comfort, on -> editProfile(x -> x.comfort = on)), !p.comfort));
        if (p.comfort) {
            cc.addView(rowBelow(c, L.s(R.string.tile_batt_heat_long), "", keepChoices(c, new String[]{L.s(R.string.on), L.s(R.string.off)}, new int[]{1, 0}, p.heat,
                    v -> editProfile(x -> x.heat = v)), false));
            int n = com.mg4.launcher.svc.VehicleClient.TEMP_MAX - com.mg4.launcher.svc.VehicleClient.TEMP_MIN + 1;
            String[] tn = new String[n];
            int[] tv = new int[n];
            for (int i = 0; i < n; i++) {
                tv[i] = com.mg4.launcher.svc.VehicleClient.TEMP_MIN + i;
                tn[i] = tv[i] == com.mg4.launcher.svc.VehicleClient.TEMP_MIN ? "LO" : tv[i] == com.mg4.launcher.svc.VehicleClient.TEMP_MAX ? "HI" : tv[i] + "°";
            }
            cc.addView(row(c, L.s(R.string.prf_temp), "", button(c, p.temp < 0 ? L.s(R.string.prf_keep) : tn[p.temp - tv[0]], b -> {
                String[] opts = new String[n + 1];
                opts[0] = L.s(R.string.prf_keep);
                System.arraycopy(tn, 0, opts, 1, n);
                Confirm.pick(this, t, L.s(R.string.prf_temp), "", opts, p.temp < 0 ? 0 : p.temp - tv[0] + 1, L.s(R.string.btn_cancel),
                        i -> editProfile(x -> x.temp = i == 0 ? -1 : tv[i - 1]));
            }), true));
        }
        col.addView(cc, topFull(14));
    }

    private void buildHome(Context c, LinearLayout col) {
        // 1.0.8 (punto 4): riquadri della home (riquadro dell'auto visibile di serie)
        col.addView(label(c, L.s(R.string.set_home_panels)));
        LinearLayout card = card(c);
        // 1.0.5 (issue SWI132 #4): riquadro auto Mostra / Nascondi, e cosa mettere al suo posto
        card.addView(row(c, L.s(R.string.set_car_panel), L.s(R.string.set_car_panel_sub),
                choices(c, new String[]{L.s(R.string.car_panel_show), L.s(R.string.car_panel_hide)}, prefs.carPanel() ? 0 : 1, i -> {
                    prefs.setCarPanel(i == 0);
                    host.settingsChanged(true);
                }), false));
        if (prefs.carPanel() && IndicatorCam.bridgeInstalled(c)) {
            // 1.2.2 (PR #56 di lukeet332): telecamera degli indicatori nel riquadro auto; senza l'app 360 la voce non c'è
            card.addView(row(c, L.s(R.string.set_ind_cam), L.f(R.string.set_ind_cam_sub, IndicatorCam.bridgeLabel(c)),
                    toggle(c, prefs.indCam(), on -> {
                        prefs.setIndCam(on);
                        Diag.put("indicatore.camera", on ? "accesa" : "spenta");
                        host.settingsChanged(true);
                    }), false));
            // 1.3.4: con MG4 Vista e l'altra app 360 installate si sceglie la fonte (automatica = MG4 Vista se c'è)
            if (prefs.indCam() && IndicatorCam.vistaInstalled(c) && IndicatorCam.otherInstalled(c)) {
                String[] lb = IndicatorCam.sourceLabels(c);
                String[] sv = {Prefs.IND_AUTO, Prefs.IND_VISTA, Prefs.IND_OTHER};
                card.addView(row(c, L.s(R.string.set_ind_source), L.s(R.string.set_ind_source_sub),
                        choices(c, new String[]{L.s(R.string.ind_source_auto), lb[0], lb[1]},
                                Math.max(0, java.util.Arrays.asList(sv).indexOf(prefs.indSource())), i -> {
                                    prefs.setIndSource(sv[i]);
                                    Diag.put("indicatore.fonte", sv[i]);
                                    host.settingsChanged(true);
                                }), false));
            }
        }
        if (!prefs.carPanel()) {
            String[] sv = {Prefs.SIDE_CLOCK, Prefs.SIDE_MAP, Prefs.SIDE_MEDIA, Prefs.SIDE_PHONE};
            String[] sn = {L.s(R.string.side_clock), L.s(R.string.tab_map), L.s(R.string.tab_media), L.s(R.string.tile_phone)};
            card.addView(row(c, L.s(R.string.set_side_widget), L.s(R.string.set_side_widget_sub),
                    choices(c, sn, Math.max(0, java.util.Arrays.asList(sv).indexOf(prefs.sideWidget())), i -> {
                        prefs.setSideWidget(sv[i]);
                        host.settingsChanged(true);
                    }), false));
        }
        // 1.0.5 (sperimentale): contenuto del pannello mappe; non compare se il navigatore MG manca o Android ha rifiutato
        // 1.1.0: con Android Auto nel riquadro (Launcher o MG4Link) il navigatore in finestra resta saltato
        if (NavWindow.available(c, prefs) && !prefs.aaWindow() && !(prefs.aaMap() && AaTile.available(c))) {
            card.addView(row(c, L.s(R.string.set_map_panel), L.s(R.string.set_map_panel_sub),
                    choices(c, new String[]{L.s(R.string.map_panel_directions), L.s(R.string.map_panel_window)}, prefs.mapPanelWindow() ? 1 : 0, i -> {
                        prefs.setMapPanelWindow(i == 1);
                        com.mg4.launcher.svc.Diag.put("pip.stato", "opzione " + (i == 1 ? "accesa" : "spenta"));
                        host.settingsChanged(true);
                        reshow();
                    }), false));
            // 1.2.0 (issue SWI69 #2): tocco nel riquadro: comanda l'app (di serie) / apre a tutto schermo
            if (prefs.mapPanelWindow()) {
                card.addView(row(c, L.s(R.string.pip_touch), L.s(R.string.pip_touch_sub),
                        choices(c, new String[]{L.s(R.string.pip_touch_control), L.s(R.string.pip_touch_full)}, prefs.pipTouchControl() ? 0 : 1, i -> {
                            prefs.setPipTouchControl(i == 0);
                            com.mg4.launcher.svc.Diag.put("riquadro.app", "tocco nel riquadro: " + (i == 0 ? "comanda l'app" : "apre a tutto schermo"));
                            host.settingsChanged(true);
                        }), false));
            }
        }
        // 1.2.0 (issue #53): app rapide accanto a Mappa/Media, da 0 a 3 (prima un solo pulsante, issue #23)
        int qn = prefs.quickCount();
        card.addView(row(c, L.s(R.string.set_quick_count), L.s(R.string.set_quick_count_sub),
                choices(c, new String[]{"0", "1", "2", "3"}, qn, i -> {
                    prefs.setQuickCount(i);
                    com.mg4.launcher.svc.Diag.put("home.appRapide", "numero scelto: " + i);
                    host.settingsChanged(true);
                    if (i > prefs.quickApps().size()) pickQuickApps(c);
                    else reshow();
                }), qn == 0));
        if (qn > 0) {
            java.util.List<String> qa = prefs.quickApps();
            StringBuilder names = new StringBuilder();
            java.util.List<String> broken = new java.util.ArrayList<>();
            for (int i = 0; i < Math.min(qn, qa.size()); i++) {
                if (names.length() > 0) names.append(" · ");
                names.append(Cam360.label(c, qa.get(i)));
                // 1.4.0 (punto 6): installata ma non apribile (es. app.mg4dash): lo si dice e si propone di toglierla
                if (Cam360.installed(c, qa.get(i)) && c.getPackageManager().getLaunchIntentForPackage(qa.get(i)) == null) {
                    names.append(" (").append(L.s(R.string.quick_not_openable)).append(')');
                    broken.add(qa.get(i));
                }
            }
            card.addView(row(c, L.s(R.string.set_quick_apps), names.length() > 0 ? names.toString() : L.s(R.string.set_quick_apps_none),
                    button(c, L.s(R.string.set_quick_apps_pick), v -> pickQuickApps(c)), broken.isEmpty()));
            for (String bp : broken) {
                card.addView(row(c, String.format(L.s(R.string.quick_broken_title), Cam360.label(c, bp)), L.s(R.string.quick_broken_sub),
                        button(c, L.s(R.string.quick_remove), v -> {
                            java.util.List<String> now = new java.util.ArrayList<>(prefs.quickApps());
                            now.remove(bp);
                            prefs.setQuickApps(now);
                            prefs.setQuickCount(Math.min(prefs.quickCount(), now.size()));
                            com.mg4.launcher.svc.Diag.put("home.appRapide", "tolta un'app non apribile dalle impostazioni");
                            host.settingsChanged(true);
                            reshow();
                        }), bp.equals(broken.get(broken.size() - 1))));
            }
        }
        col.addView(card, topFull(14));

        // informazioni accanto all'orologio e alla batteria
        col.addView(label(c, L.s(R.string.set_home_info)), top(30));
        card = card(c);
        card.addView(row(c, L.s(R.string.set_show_date), L.s(R.string.set_show_date_sub),
                toggle(c, prefs.showDate(), on -> {
                    prefs.setShowDate(on);
                    host.settingsChanged(true);
                }), false));
        // 1.3.0 (punto 4): icona e parola del meteo accanto alla temperatura esterna (Sì di serie)
        card.addView(row(c, L.s(R.string.set_weather), L.s(R.string.set_weather_sub),
                toggle(c, prefs.weather(), on -> {
                    prefs.setWeather(on);
                    com.mg4.launcher.svc.Diag.put("meteo.impostazione", on ? "acceso" : "spento");
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_soc_decimals), L.s(R.string.set_soc_decimals_sub),
                toggle(c, prefs.socDecimals(), on -> {
                    prefs.setSocDecimals(on);
                    host.settingsChanged(false);
                }), false));
        card.addView(row(c, L.s(R.string.set_soc_big), L.s(R.string.set_soc_big_sub),
                toggle(c, prefs.socBig(), on -> {
                    prefs.setSocBig(on);
                    host.settingsChanged(true);
                }), false));
        // 1.0.7: accanto alla batteria: batteria / consumo istantaneo / entrambi. Compare solo se l'auto dà la potenza della
        // batteria (o se l'utente l'aveva già scelta).
        {
            com.mg4.launcher.svc.VehicleClient vc = host.vehicle();
            boolean readable = vc != null && com.mg4.launcher.svc.VehicleClient.powerReadable(vc.last());
            String cur = prefs.besideBattery();
            if (readable || !Prefs.BESIDE_BATTERY.equals(cur)) {
                String[] bVals = {Prefs.BESIDE_BATTERY, Prefs.BESIDE_POWER, Prefs.BESIDE_BOTH};
                String[] bNames = {L.s(R.string.beside_battery), L.s(R.string.beside_power), L.s(R.string.beside_both)};
                int bSel = Prefs.BESIDE_POWER.equals(cur) ? 1 : Prefs.BESIDE_BOTH.equals(cur) ? 2 : 0;
                card.addView(row(c, L.s(R.string.set_beside), L.s(R.string.set_beside_sub),
                        choices(c, bNames, bSel, i -> {
                            prefs.setBesideBattery(bVals[i]);
                            com.mg4.launcher.svc.Diag.put("consumo.opzione", bVals[i]);
                            host.settingsChanged(true);
                        }), false));
            } else com.mg4.launcher.svc.Diag.putQuiet("consumo.opzione", "non mostrata: potenza della batteria non letta");
        }
        // 2.0.3 (punto 5B, PR #86 di rocchellid): grafico dei consumi. Servono potenza e velocità: se l'auto non le dà la
        // voce resta nascosta (o visibile se l'utente l'aveva già accesa, così la si può spegnere)
        {
            com.mg4.launcher.svc.VehicleClient vc = host.vehicle();
            boolean readable = vc != null && com.mg4.launcher.svc.VehicleClient.powerReadable(vc.last()) && !Float.isNaN(vc.last().speedKmh);
            int cur = prefs.consumptionChart();
            if (readable || cur != Prefs.CHART_OFF) {
                // 2.0.3 (correzione): Spento · Scheda «Consumi» · Nel riquadro dell'auto · Nel pannello Media
                int[] vals = {Prefs.CHART_OFF, Prefs.CHART_TAB, Prefs.CHART_CAR, Prefs.CHART_MEDIA};
                String[] names = {L.s(R.string.off), L.s(R.string.chart_in_tab), L.s(R.string.chart_in_car), L.s(R.string.chart_in_media)};
                String[] logs = {"spento", "scheda Consumi", "nel riquadro dell'auto", "nel pannello media"};
                int sel = 0;
                for (int k = 0; k < vals.length; k++) if (vals[k] == cur) sel = k;
                card.addView(rowBelow(c, L.s(R.string.chart_title), L.s(R.string.chart_sub),
                        choices(c, names, sel, i -> {
                            prefs.setConsumptionChart(vals[i]);
                            com.mg4.launcher.svc.Diag.put("impostazioni.graficoConsumi", logs[i]);
                            host.settingsChanged(true);
                        }), false));
            } else com.mg4.launcher.svc.Diag.putQuiet("verifica.grafico", "· voce nascosta: potenza o velocità non lette");
        }
        // 1.0.2 (issue #8): temperatura interna come opzione, mai l'esterna.
        // 1.0.3: Automatico / Mostra / Nascondi; se l'auto non ha la proprietà la riga non si vede proprio
        // (se era su "Mostra" la riga resta, così si può sempre passare a Nascondi)
        // 1.1.0: solo Automatico / Nascondi ("Mostra" anche senza valore non c'è più)
        if (!prefs.insideTempMissing()) {
            String[] inVals = {Prefs.LIMIT_AUTO, Prefs.LIMIT_HIDE};
            String[] inNames = {L.s(R.string.limit_auto), L.s(R.string.limit_hide)};
            int inSel = java.util.Arrays.asList(inVals).indexOf(prefs.insideTempMode());
            card.addView(row(c, L.s(R.string.set_show_inside_temp), L.s(R.string.set_inside_sub),
                    choices(c, inNames, inSel, i -> {
                        prefs.setInsideTempMode(inVals[i]);
                        host.settingsChanged(true);
                        reshow();
                    }), false));
        }
        col.addView(card, topFull(14));

        // pneumatici
        col.addView(label(c, L.s(R.string.set_home_tyres)), top(30));
        card = card(c);
        card.addView(row(c, L.s(R.string.set_tpms_title), L.s(R.string.set_tpms_sub),
                toggle(c, prefs.showTpms(), on -> {
                    prefs.setShowTpms(on);
                    host.settingsChanged(true);
                    reshow();
                }), false));
        // 1.4.0 (punto 4): temperatura delle gomme sotto la pressione, spenta di serie (la pressione resta sempre)
        if (prefs.showTpms()) {
            card.addView(row(c, L.s(R.string.set_tyre_temp), L.s(R.string.set_tyre_temp_sub),
                    toggle(c, prefs.tyreTemp(), on -> {
                        prefs.setTyreTemp(on);
                        com.mg4.launcher.svc.Diag.put("home.temperaturaGomme", on ? "accesa" : "spenta");
                        host.settingsChanged(true);
                    }), false));
        }
        // 1.3.5 (issue SWI69 #10, come SWI69 0.6.5): luci e gomme sulla figura dell'auto (spenta di serie)
        card.addView(row(c, L.s(R.string.set_figure_title), L.s(R.string.set_figure_sub),
                toggle(c, prefs.carFigure(), on -> {
                    prefs.setCarFigure(on);
                    com.mg4.launcher.svc.Diag.put("home.figura", on ? "accesa dalle impostazioni" : "spenta dalle impostazioni");
                    host.settingsChanged(true);
                    reshow();
                }), true));
        col.addView(card, topFull(14));
    }

    /** 1.2.0 (issue #53): scelta delle app rapide, nell'ordine in cui si toccano, quante ne dice il numero scelto. */
    private void pickQuickApps(Context c) {
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = host.allLaunchableApps();
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).label;
        java.util.List<Integer> preset = new java.util.ArrayList<>();
        for (String pkg : prefs.quickApps()) for (int i = 0; i < apps.size(); i++) if (apps.get(i).packageName.equals(pkg)) { preset.add(i); break; }
        int max = Math.max(1, prefs.quickCount());
        while (preset.size() > max) preset.remove(preset.size() - 1);
        Confirm.pickMany(this, t, L.s(R.string.set_quick_apps), L.f(R.string.set_quick_pick_sub, max), names, preset, max,
                L.s(R.string.btn_cancel), L.s(R.string.btn_save), chosen -> {
                    java.util.List<String> out = new java.util.ArrayList<>();
                    for (int i : chosen) if (!out.contains(apps.get(i).packageName)) out.add(apps.get(i).packageName);
                    prefs.setQuickApps(out);
                    if (out.size() < prefs.quickCount()) prefs.setQuickCount(out.size());
                    com.mg4.launcher.svc.Diag.put("home.appRapide", "scelte " + out.size() + ": " + android.text.TextUtils.join(", ", out));
                    host.settingsChanged(true);
                    reshow();
                });
    }

    private void buildBar(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_bar_card)));
        LinearLayout card = card(c);
        card.addView(row(c, L.s(R.string.set_big_bar), L.s(R.string.set_big_bar_sub),
                toggle(c, prefs.bigBar(), on -> {
                    prefs.setBigBar(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_grouped), L.s(R.string.set_grouped_sub),
                toggle(c, prefs.groupedButtons(), on -> {
                    prefs.setGroupedButtons(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_assist), L.s(R.string.set_assist_sub),
                toggle(c, prefs.showAssist(), on -> {
                    prefs.setShowAssist(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_rear_fog), L.s(R.string.set_rear_fog_sub),
                toggle(c, prefs.showRearFog(), on -> {
                    prefs.setShowRearFog(on);
                    host.settingsChanged(true);
                }), false));
        card.addView(row(c, L.s(R.string.set_power_btn), L.s(R.string.set_power_btn_sub),
                toggle(c, prefs.powerButton(), on -> {
                    prefs.setPowerButton(on);
                    host.settingsChanged(true);
                }), false));
        // 2.0.3 (punto 7, issue SWI69 #25): musica nella barra: Sempre (di serie) / Solo se non è già nella home
        card.addView(row(c, L.s(R.string.bar_music), L.s(R.string.bar_music_sub),
                choices(c, new String[]{L.s(R.string.bar_music_always), L.s(R.string.bar_music_outside)}, prefs.barMusicAlways() ? 0 : 1, i -> {
                    prefs.setBarMusicAlways(i == 0);
                    com.mg4.launcher.svc.Diag.put("impostazioni.musicaBarra", i == 0 ? "sempre" : "solo se non è già nella home");
                    host.settingsChanged(true);
                }), false));
        // 1.0.3 (punto 7): riquadro accanto al clima: Media (come prima) / Preferiti telefono / Scorciatoie app
        String tile = prefs.tileMode();
        String[] tileNames = {L.s(R.string.tile_media), L.s(R.string.tile_phone), L.s(R.string.tile_apps)};
        int tileSel = Prefs.TILE_PHONE.equals(tile) ? 1 : Prefs.TILE_APPS.equals(tile) ? 2 : 0;
        LinearLayout tileRow = Ui.row(c);
        for (int i = 0; i < tileNames.length; i++) {
            final int idx = i;
            boolean on = i == tileSel;
            TextView ch = choice(c, tileNames[i], on, v -> {
                if (idx == 1) { pickTileContacts(c); return; }   // apre sempre la scelta, anche se già selezionato
                if (idx == 2) { pickTileApps(c); return; }
                if (idx == tileSel) return;
                prefs.setTileMode(Prefs.TILE_MEDIA);
                host.settingsChanged(true);
                reshow();
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (!on) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            tileRow.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        // 1.2.3: tre pulsanti sotto il testo (in tedesco la riga diventava troppo alta)
        card.addView(rowBelow(c, L.s(R.string.set_tile), L.s(R.string.set_tile_sub), tileRow, true));
        // 1.4.2 (punto 1b): la scelta del tasto 360 è diventata «Telecamera» in Impostazioni → Auto (buildCamera)
        col.addView(card, topFull(14));
    }

    /**
     * 1.0.3: preferiti del telefono (al massimo 6) dalla rubrica del telefono Bluetooth collegato. La rubrica si legge
     * fuori dal thread principale; i preferiti già scelti restano anche se il telefono ora non è collegato.
     */
    private void pickTileContacts(Context c) {
        com.mg4.launcher.svc.PhoneClient pc = com.mg4.launcher.svc.PhoneClient.get(c);
        pc.start(null);
        new Thread(() -> {
            java.util.List<com.mg4.launcher.svc.PhoneClient.Contact> book = pc.contacts();
            post(() -> {
                pc.stop(null);
                if (!isAttachedToWindow()) return;
                java.util.List<String[]> cur = prefs.tileContacts();
                // elenco: rubrica + i preferiti già scelti che non ci sono (telefono non collegato)
                java.util.List<String[]> all = new java.util.ArrayList<>();
                java.util.Set<String> keys = new java.util.HashSet<>();
                for (com.mg4.launcher.svc.PhoneClient.Contact k : book) if (keys.add(k.name + "|" + k.number)) all.add(new String[]{k.name, k.number});
                for (String[] f : cur) if (keys.add(f[0] + "|" + f[1])) all.add(0, f);
                if (all.isEmpty()) {
                    prefs.setTileMode(Prefs.TILE_PHONE);
                    host.settingsChanged(true);
                    reshow();
                    android.widget.Toast.makeText(c, L.s(R.string.tile_no_contacts), android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                String[] names = new String[all.size()];
                for (int i = 0; i < all.size(); i++) {
                    String num = all.get(i)[1];
                    // con più numeri per la stessa persona si vedono le ultime 3 cifre
                    names[i] = all.get(i)[0] + (num.length() > 3 ? "  ·" + num.substring(num.length() - 3) : "");
                }
                java.util.List<Integer> preset = new java.util.ArrayList<>();
                for (String[] f : cur) for (int i = 0; i < all.size(); i++) if (all.get(i)[0].equals(f[0]) && all.get(i)[1].equals(f[1])) preset.add(i);
                Confirm.pickMany(this, t, L.s(R.string.tile_pick_contacts), L.s(R.string.tile_pick_contacts_sub), names, preset, Prefs.TILE_MAX,
                        L.s(R.string.btn_cancel), L.s(R.string.btn_save), chosen -> {
                            java.util.List<String[]> out = new java.util.ArrayList<>();
                            for (int i : chosen) out.add(all.get(i));
                            prefs.setTileContacts(out);
                            prefs.setTileMode(Prefs.TILE_PHONE);
                            com.mg4.launcher.svc.Diag.put("home.riquadro", "Preferiti telefono · " + out.size() + " preferiti scelti");
                            host.settingsChanged(true);
                            reshow();
                        });
            });
        }, "mg4-rubrica").start();
    }

    /** 1.0.3: scorciatoie alle app per il riquadro (al massimo 6), nell'ordine in cui si toccano. */
    private void pickTileApps(Context c) {
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = host.allLaunchableApps();
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).label;
        java.util.List<Integer> preset = new java.util.ArrayList<>();
        for (String pkg : prefs.tileApps()) for (int i = 0; i < apps.size(); i++) if (apps.get(i).packageName.equals(pkg)) { preset.add(i); break; }
        Confirm.pickMany(this, t, L.s(R.string.tile_pick_apps), L.s(R.string.tile_pick_apps_sub), names, preset, Prefs.TILE_MAX,
                L.s(R.string.btn_cancel), L.s(R.string.btn_save), chosen -> {
                    java.util.List<String> out = new java.util.ArrayList<>();
                    for (int i : chosen) if (!out.contains(apps.get(i).packageName)) out.add(apps.get(i).packageName);
                    prefs.setTileApps(out);
                    prefs.setTileMode(Prefs.TILE_APPS);
                    host.settingsChanged(true);
                });
    }

    private String sourcesTxt(int[] ids, String[] names) {
        StringBuilder sb = new StringBuilder("mostrate:");
        for (int i = 0; i < ids.length; i++) if (prefs.sourceShown(ids[i])) sb.append(' ').append(names[i]);
        return sb.toString();
    }

    /**
     * 1.0.4 (issue #27): scelta dell'app di navigazione tra le app installate che gestiscono la navigazione
     * (Google Maps, Waze, ABRP, OsmAnd...): quelle che aprono un indirizzo "geo:" o "google.navigation:" più quelle note.
     */
    private void pickNavApp(Context c) {
        // 1.3.9 (punto 7, SWI68 #59 DeegayuA): i navigatori come prima PIÙ le app di proiezione CarPlay/Android Auto
        // conosciute (MG4CPlay non è un navigatore per Android), più «Mostra tutte le app…» con tutte le app avviabili
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> nav = host.navCandidateApps();
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> all = host.allLaunchableApps();
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = new java.util.ArrayList<>();
        java.util.List<String> kinds = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (com.mg4.launcher.apps.AppCatalog.App a : nav)
            if (a.packageName != null && seen.add(a.packageName)) {
                apps.add(a);
                kinds.add("navigatore");
            }
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> proj = new java.util.ArrayList<>();
        for (com.mg4.launcher.apps.AppCatalog.App a : all)
            if (a.packageName != null && com.mg4.launcher.apps.AppCatalog.isProjection(a.packageName, a.label) && seen.add(a.packageName)) proj.add(a);
        java.util.Collections.sort(proj, (x, y) -> x.label.compareToIgnoreCase(y.label));
        for (com.mg4.launcher.apps.AppCatalog.App a : proj) {
            apps.add(a);
            kinds.add("proiezione");
        }
        String[] names = new String[apps.size() + 1];
        int sel = -1;
        for (int i = 0; i < apps.size(); i++) {
            names[i] = apps.get(i).label + ("proiezione".equals(kinds.get(i)) ? " · " + L.s(R.string.nav_kind_projection) : "");
            if (apps.get(i).packageName.equals(prefs.navApp())) sel = i;
        }
        names[apps.size()] = L.s(R.string.nav_show_all);
        Confirm.pick(this, t, L.s(R.string.nav_other_app), L.s(R.string.nav_other_app_sub2), names, sel, L.s(R.string.btn_cancel), i -> {
            if (i == apps.size()) {
                pickNavAll(c, all);
                return;
            }
            chooseNav(c, apps.get(i), kinds.get(i));
        });
    }

    /** 1.3.9 (punto 7): tutte le app avviabili in ordine alfabetico. */
    private void pickNavAll(Context c, java.util.List<com.mg4.launcher.apps.AppCatalog.App> all) {
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (com.mg4.launcher.apps.AppCatalog.App a : all) if (a.packageName != null && seen.add(a.packageName)) apps.add(a);
        java.util.Collections.sort(apps, (x, y) -> x.label.compareToIgnoreCase(y.label));
        if (apps.isEmpty()) {
            android.widget.Toast.makeText(c, L.s(R.string.nav_no_apps), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String[] names = new String[apps.size()];
        int sel = -1;
        for (int i = 0; i < apps.size(); i++) {
            names[i] = apps.get(i).label;
            if (apps.get(i).packageName.equals(prefs.navApp())) sel = i;
        }
        Confirm.pick(this, t, L.s(R.string.nav_show_all), "", names, sel, L.s(R.string.btn_cancel), i -> {
            com.mg4.launcher.apps.AppCatalog.App a = apps.get(i);
            chooseNav(c, a, com.mg4.launcher.apps.AppCatalog.isProjection(a.packageName, a.label) ? "proiezione" : "altra");
        });
    }

    private void chooseNav(Context c, com.mg4.launcher.apps.AppCatalog.App a, String kind) {
        prefs.setNavApp(a.packageName);
        com.mg4.launcher.svc.Diag.put("nav.appScelta", a.packageName + " (dalle impostazioni)");
        // l'app che non si ridimensiona si apre a tutto schermo, come prima: lo si dice subito
        boolean fits = com.mg4.launcher.svc.EmbedCheck.resizeable(c, a.packageName);
        com.mg4.launcher.svc.Diag.put("navigatore.scelta", a.packageName + " · tipo " + kind + " · riquadro " + (fits ? "sì" : "no: si apre a tutto schermo"));
        if (!fits) android.widget.Toast.makeText(c, L.s(R.string.nav_full_screen), android.widget.Toast.LENGTH_LONG).show();
        host.settingsChanged(false);
        reshow();
    }

    /** Elenco delle app installate (escluso noi) per scegliere "un'altra app" per il tasto 360. */
    private void pickCam360App(Context c) {
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = host.allLaunchableApps();
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).label;
        String cur = prefs.cam360();
        int sel = -1;
        if (cur.startsWith(Prefs.CAM_APP)) {
            String pkg = cur.substring(Prefs.CAM_APP.length());
            for (int i = 0; i < apps.size(); i++) if (apps.get(i).packageName.equals(pkg)) sel = i;
        }
        Confirm.pick(this, t, L.s(R.string.cam360_pick_app), "", names, sel, L.s(R.string.btn_cancel), i -> {
            prefs.setCam360(Prefs.CAM_APP + apps.get(i).packageName);
            prefs.setCamGuardChosenAt(0);
            com.mg4.launcher.svc.CameraGuard.userChoiceChanged(getContext());   // 1.4.3 (punto 2c)
            host.settingsChanged(false);
            reshow();
        });
    }

    /** 1.1.0 (punto 6) … 1.4.1: Android Auto / CarPlay nel riquadro mappe. 1.4.3: mostrata solo con Features.PROJECTION_TILE. */
    private void buildAaPanel(Context c, LinearLayout card) {
        boolean tile = AaTile.available(c);
        String cur = prefs.aaPanel();
        if (Prefs.AA_PANEL_MG4LINK.equals(cur) && !tile) cur = Prefs.AA_PANEL_OFF;   // MG4Link tolto: si vede Spento
        java.util.List<String> aaVals = new java.util.ArrayList<>(java.util.Arrays.asList(Prefs.AA_PANEL_OFF, Prefs.AA_PANEL_LAUNCHER));
        java.util.List<String> aaNames = new java.util.ArrayList<>(java.util.Arrays.asList(L.s(R.string.off), L.s(R.string.aa_panel_launcher)));
        if (tile) {
            aaVals.add(Prefs.AA_PANEL_MG4LINK);
            aaNames.add("MG4Link");
        }
        card.addView(row(c, L.s(R.string.aa_panel), L.s(tile ? R.string.aa_panel_sub_tile : R.string.aa_panel_sub),
                choices(c, aaNames.toArray(new String[0]), Math.max(0, aaVals.indexOf(cur)), i -> {
                    String v = aaVals.get(i);
                    if (v.equals(prefs.aaPanel())) return;
                    prefs.setAaPanel(v);
                    com.mg4.launcher.svc.Diag.put(Prefs.AA_PANEL_MG4LINK.equals(v) ? "mappa.aa" : "aa.finestra", "riquadro mappe: scelta " + v);
                    host.settingsChanged(true);
                    reshow();
                }), true));
        // 1.3.7 (punto 8C): dove si apre AA/CarPlay quando il telefono si collega; solo con il riquadro del launcher.
        // Di serie «tutto schermo», come prima.
        if (prefs.aaWindow()) {
            card.addView(row(c, L.s(R.string.set_aa_connect), L.s(R.string.set_aa_connect_sub),
                    choices(c, new String[]{L.s(R.string.aa_connect_full), L.s(R.string.aa_connect_tile)}, prefs.aaConnectTile() ? 1 : 0, i -> {
                        boolean on = i == 1;
                        if (on == prefs.aaConnectTile()) return;
                        prefs.setAaConnectTile(on);
                        com.mg4.launcher.svc.Diag.put("aa.avvio", "opzione al collegamento del telefono: " + (on ? "nel riquadro mappe" : "tutto schermo"));
                        reshow();
                    }), true));
            // 1.4.1 (punto 1): tolta la scelta Riempi / Intera / Allarga della 1.4.0: il riquadro prende la forma dell'immagine
            // 1.3.9 (punto 1, danlotfy): nel riquadro solo la mappa, senza la barra delle scorciatoie di CarPlay. Spenta di serie
            card.addView(row(c, L.s(R.string.set_proj_bar), L.s(R.string.set_proj_bar_sub), toggle(c, prefs.projBarCrop(), on -> {
                prefs.setProjBarCrop(on);
                com.mg4.launcher.svc.Diag.put("riquadro.barra", "opzione " + (on ? "accesa" : "spenta") + " dalle impostazioni (vale dal prossimo collegamento)");
            }), true));
        }
    }

    // ---- loghi radio -----------------------------------------------------------------------

    private final com.mg4.launcher.svc.LogoPacks.Listener logoListener = () -> {
        if (section == SEC_MEDIA && sub == SUB_NONE && isAttachedToWindow()) reshow();
    };

    private void logosCards(Context c, LinearLayout col) {
        com.mg4.launcher.svc.LogoPacks lp = com.mg4.launcher.svc.LogoPacks.get(c);
        col.addView(label(c, L.s(R.string.set_logos_card)), top(30));
        LinearLayout card = card(c);
        java.util.List<String> chosen = lp.chosen();
        StringBuilder names = new StringBuilder();
        for (String cc : chosen) names.append(names.length() == 0 ? "" : ", ").append(com.mg4.launcher.svc.LogoPacks.countryName(cc));
        boolean auto = com.mg4.launcher.svc.LogoPacks.AUTO.equals(lp.choice());
        String sub = auto ? L.f(R.string.logos_auto_sub, names) : names.toString();
        card.addView(row(c, L.s(R.string.set_logos_country), sub, logoButtons(c, lp), false));

        // stato dei pacchetti dei paesi scelti (e di quelli installati da chiavetta)
        java.util.Map<String, com.mg4.launcher.svc.LogoPacks.Pack> inst = lp.installed();
        StringBuilder st = new StringBuilder();
        java.util.LinkedHashSet<String> show = new java.util.LinkedHashSet<>(chosen);
        show.addAll(inst.keySet());
        for (String cc : show) {
            com.mg4.launcher.svc.LogoPacks.Pack p = inst.get(cc);
            if (st.length() > 0) st.append('\n');
            st.append(com.mg4.launcher.svc.LogoPacks.countryName(cc)).append(": ");
            if (p == null) st.append(L.s(R.string.logos_not_downloaded));
            else st.append(L.f(R.string.logos_pack_state, p.version > 0 ? String.valueOf(p.version) : "–", p.logos,
                    String.format(L.locale(), "%.1f MB", p.size / 1048576f)));
        }
        String state = lp.status();
        if (lp.isBusy()) st.append('\n').append(L.s(R.string.logos_downloading));
        else if ("offline".equals(state)) st.append('\n').append(L.s(R.string.logos_offline));
        else if ("error".equals(state)) st.append('\n').append(L.s(R.string.logos_error));
        LinearLayout btns = Ui.row(c);
        TextView upd = button(c, L.s(R.string.btn_update), v -> lp.refresh(true));
        upd.setEnabled(!lp.isBusy());
        upd.setAlpha(lp.isBusy() ? 0.4f : 1f);
        btns.addView(upd);
        if (!inst.isEmpty()) {
            TextView del = button(c, L.s(R.string.btn_delete), v -> {
                String[] ccs = inst.keySet().toArray(new String[0]);
                if (ccs.length == 1) {
                    Confirm.show(this, t, L.s(R.string.logos_delete_title), L.f(R.string.logos_delete_msg,
                            com.mg4.launcher.svc.LogoPacks.countryName(ccs[0])), L.s(R.string.btn_cancel), L.s(R.string.btn_delete),
                            () -> lp.delete(ccs[0]));
                    return;
                }
                String[] nm = new String[ccs.length];
                for (int i = 0; i < ccs.length; i++) nm[i] = com.mg4.launcher.svc.LogoPacks.countryName(ccs[i]);
                Confirm.pick(this, t, L.s(R.string.logos_delete_title), L.s(R.string.logos_delete_pick), nm, -1,
                        L.s(R.string.btn_cancel), i -> lp.delete(ccs[i]));
            });
            btns.addView(del, Ui.margins(Ui.lp(-2, tp(60)), dp(12), 0, 0, 0));
        }
        card.addView(row(c, L.s(R.string.set_logos_state), st.toString(), btns, true));
        col.addView(card, topFull(14));

        // 1.0.0 (punto 11): cartella loghi personali - solo informativa, l'installazione è automatica
        col.addView(label(c, L.s(R.string.set_logos_usb)), top(30));
        LinearLayout uc = card(c);
        uc.addView(row(c, L.s(R.string.set_logos_usb), L.s(R.string.set_logos_usb_sub), spacer0(c), true));
        col.addView(uc, topFull(14));
    }

    /** "Cambia" (elenco dei paesi) e, dalla 0.9.6, "Codice" per scrivere a mano un paese qualsiasi (es. US, NZ). */
    private LinearLayout logoButtons(Context c, com.mg4.launcher.svc.LogoPacks lp) {
        LinearLayout b = Ui.row(c);
        b.addView(button(c, L.s(R.string.btn_change), v -> pickLogoCountries(lp)));
        b.addView(button(c, L.s(R.string.btn_logo_code), v -> {
            String cur = com.mg4.launcher.svc.LogoPacks.AUTO.equals(lp.choice()) ? "" : lp.choice();
            Confirm.input(this, t, L.s(R.string.logos_code_title), L.s(R.string.logos_code_msg), cur, "AU, NZ",
                    L.s(R.string.btn_cancel), L.s(R.string.btn_ok), text -> {
                        StringBuilder v2 = new StringBuilder();
                        for (String p : text.toUpperCase(java.util.Locale.ROOT).split("[^A-Z]+")) {
                            if (p.length() == 2 && v2.indexOf(p) < 0) v2.append(v2.length() == 0 ? "" : ",").append(p);
                        }
                        lp.setChoice(v2.length() == 0 ? com.mg4.launcher.svc.LogoPacks.AUTO : v2.toString());
                        reshow();
                    });
        }), Ui.margins(Ui.lp(-2, tp(60)), dp(12), 0, 0, 0));
        return b;
    }

    private void pickLogoCountries(com.mg4.launcher.svc.LogoPacks lp) {
        String[] codes = com.mg4.launcher.svc.LogoPacks.COUNTRIES;
        String[] opts = new String[codes.length + 1];
        boolean[] on = new boolean[opts.length];
        opts[0] = L.s(R.string.unit_auto);
        boolean auto = com.mg4.launcher.svc.LogoPacks.AUTO.equals(lp.choice());
        on[0] = auto;
        java.util.List<String> chosen = lp.chosen();
        // ordine alfabetico per nome nella lingua del launcher
        Integer[] order = new Integer[codes.length];
        for (int i = 0; i < codes.length; i++) order[i] = i;
        java.text.Collator col = java.text.Collator.getInstance(L.locale());
        java.util.Arrays.sort(order, (a, b) -> col.compare(com.mg4.launcher.svc.LogoPacks.countryName(codes[a]),
                com.mg4.launcher.svc.LogoPacks.countryName(codes[b])));
        for (int i = 0; i < codes.length; i++) {
            String cc = codes[order[i]];
            opts[i + 1] = com.mg4.launcher.svc.LogoPacks.countryName(cc);
            on[i + 1] = !auto && chosen.contains(cc);
        }
        Confirm.multi(this, t, L.s(R.string.set_logos_country), L.s(R.string.logos_pick_msg), opts, on,
                L.s(R.string.btn_cancel), L.s(R.string.btn_ok), idx -> {
                    StringBuilder v = new StringBuilder();
                    for (int i : idx) v.append(v.length() == 0 ? "" : ",").append(codes[order[i - 1]]);
                    lp.setChoice(v.length() == 0 ? com.mg4.launcher.svc.LogoPacks.AUTO : v.toString());
                    reshow();
                });
    }

    /** 1.0.6 (issue #37): nome di ogni pulsante della barra di ricarica (stesso ordine di Prefs.CB_ALL). */
    private static String chargeBarName(String id) {
        switch (id) {
            case Prefs.CB_LIMIT: return L.s(R.string.cb_limit);
            case Prefs.CB_CURRENT: return L.s(R.string.cb_current);
            case Prefs.CB_START: return L.s(R.string.cb_charge) + " / V2L";
            case Prefs.CB_RESERVE: return L.s(R.string.cb_reserve);
            case Prefs.CB_UNLOCK: return L.s(R.string.cb_unlock);
            default: return L.s(R.string.cb_heat);
        }
    }

    private static String chargeBarNames(java.util.List<String> ids) {
        StringBuilder sb = new StringBuilder();
        for (String id : ids) sb.append(sb.length() == 0 ? "" : " · ").append(chargeBarName(id));
        return sb.toString();
    }

    /** 1.3.0 (punto 6): pulsanti sotto l'auto, con interruttore e ordine trascinabile. */
    private View chargeBarList(Context c) {
        com.mg4.launcher.svc.VehicleClient v = host.vehicle();
        com.mg4.launcher.svc.VehicleClient.State s = v == null ? null : v.last();
        LinearLayout card = card(c);
        if (s == null || !s.connected) {
            card.addView(row(c, L.s(R.string.set_charge_pick_wait), chargeBarNames(prefs.chargeBar()), spacer0(c), true));
            return card;
        }
        java.util.List<String> avail = new java.util.ArrayList<>();
        StringBuilder why = new StringBuilder();
        for (String id : Prefs.CB_ALL) {
            if (chargeSupported(s, id)) avail.add(id);
            else why.append(why.length() == 0 ? "" : ", ").append(id);
        }
        java.util.List<String> order = new java.util.ArrayList<>();
        java.util.Set<String> on = new java.util.HashSet<>();
        for (String id : prefs.chargeBar()) if (avail.contains(id)) {
            order.add(id);
            on.add(id);
        }
        for (String id : avail) if (!order.contains(id)) order.add(id);
        java.util.Map<String, String> names = new java.util.HashMap<>();
        for (String id : order) names.put(id, chargeBarName(id));
        com.mg4.launcher.svc.Diag.put("ricarica.barraScelta", "sceglibili: " + android.text.TextUtils.join(", ", avail)
                + (why.length() == 0 ? "" : " · non supportati dall'auto: " + why));
        card.addView(row(c, L.s(R.string.set_charge_pick), L.s(R.string.set_charge_pick_sub2), spacer0(c), false));
        card.addView(orderList(c, order, names, on, Prefs.CB_MAX, out -> {
            prefs.setChargeBar(out);
            com.mg4.launcher.svc.Diag.put("ricarica.barra", "scelti: " + (out.isEmpty() ? "nessuno (riga nascosta)" : android.text.TextUtils.join(", ", out)));
            host.settingsChanged(false);
        }));
        return card;
    }

    private boolean chargeSupported(com.mg4.launcher.svc.VehicleClient.State s, String id) {
        switch (id) {
            case Prefs.CB_LIMIT: return s.limitSupported || Prefs.LIMIT_SHOW.equals(prefs.chargeLimitMode());
            case Prefs.CB_CURRENT: return s.currentLimit != 0;
            case Prefs.CB_RESERVE: return s.reserveSupported;
            case Prefs.CB_HEAT: return com.mg4.launcher.svc.VehicleClient.heatValid(s.batteryHeat);
            default: return true;
        }
    }

    private interface OnChoice {
        void chosen(int index);
    }

    /** Piccole scelte in una riga della scheda (selezionata = colori invertiti, le altre su sfondo pannello). */
    private LinearLayout choices(Context c, String[] names, int sel, OnChoice l) {
        LinearLayout r = Ui.row(c);
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView ch = choice(c, names[i], i == sel, v -> {
                if (idx != sel) l.chosen(idx);
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (i != sel) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            r.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        return r;
    }

    /**
     * 1.0.8 (punto 4): Ricarica. Animazione, limite, pulsanti della barra di ricarica e scelta dei 5, riscaldamento
     * intelligente della batteria (punto 9, come l'app originale). "Simula ricarica" sta in Prove e diagnostica.
     */
    private void buildCharge(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_charge_anim)));
        // 1.0.4 (punto F): animazione di ricarica (pacchetto del colore scelto, scaricato a parte)
        LinearLayout animCard = card(c);
        animCard.addView(row(c, L.s(R.string.set_charge_anim), L.s(R.string.set_charge_anim_sub),
                toggle(c, prefs.chargeAnim(), on -> {
                    prefs.setChargeAnim(on);
                    if (on) com.mg4.launcher.svc.ChargePack.ensure(c, Prefs.CAR_COLORS[prefs.carColorIndex()], CarView.WHEEL_KEYS[prefs.wheelIndex()], true);
                    host.settingsChanged(false);
                }), true));
        col.addView(animCard, topFull(14));


        col.addView(label(c, L.s(R.string.set_charge_card)), top(30));
        LinearLayout card = card(c);
        // 1.0.2 (issue SWI69 #2): limite di ricarica Automatico (solo se l'auto lo supporta) / Mostra / Nascondi
        String[] limVals = {Prefs.LIMIT_AUTO, Prefs.LIMIT_SHOW, Prefs.LIMIT_HIDE};
        String[] limNames = {L.s(R.string.limit_auto), L.s(R.string.limit_show), L.s(R.string.limit_hide)};
        int limSel = java.util.Arrays.asList(limVals).indexOf(prefs.chargeLimitMode());
        card.addView(row(c, L.s(R.string.set_charge_limit), L.s(R.string.set_charge_limit_sub),
                choices(c, limNames, limSel, i -> {
                    prefs.setChargeLimitMode(limVals[i]);
                    host.settingsChanged(false);
                    reshow();
                }), false));
        card.addView(row(c, L.s(R.string.set_charge_buttons), L.s(R.string.set_charge_buttons_sub),
                toggle(c, prefs.chargeButtons(), on -> {
                    prefs.setChargeButtons(on);
                    host.settingsChanged(true);   // 1.0.6: ricostruisce anche questa pagina (compare la scelta dei pulsanti)
                }), !prefs.chargeButtons()));
        col.addView(card, topFull(14));
        // 1.0.6 (issue #37): quali 5 pulsanti nella barra di ricarica. 1.3.0 (punto 6): elenco con un interruttore per
        // voce e l'ordine trascinabile; solo le voci che l'auto ha; nascoste tutte = la riga sparisce
        if (prefs.chargeButtons()) {
            col.addView(label(c, L.s(R.string.set_charge_pick)), top(30));
            col.addView(chargeBarList(c), topFull(14));
        }

        // 1.0.8 (punto 9): riscaldamento intelligente della batteria. Riletto ogni volta che si apre la sezione (se lo si
        // cambia nell'app originale qui si vede al ritorno); voce nascosta se l'auto non ha la funzione.
        com.mg4.launcher.svc.VehicleClient vc = host.vehicle();
        int heat = vc == null ? Integer.MIN_VALUE : vc.last().batteryHeat;
        if (com.mg4.launcher.svc.VehicleClient.heatValid(heat)) {   // 1.1.0: solo 0 (acceso) e 1 (spento) sono validi
            col.addView(label(c, L.s(R.string.set_battery_card)), top(30));
            LinearLayout hc = card(c);
            hc.addView(row(c, L.s(R.string.cb_heat_title), L.s(R.string.set_heat_sub),
                    toggle(c, com.mg4.launcher.svc.VehicleClient.heatOn(heat), on -> vc.setBatteryHeat(on, (val, changed, why) -> {
                        // 1.1.0 (issue #51): il messaggio dice il vero; 1.2.2: anche in marcia, resta solo "non accettato"
                        if (!changed && why == com.mg4.launcher.svc.VehicleClient.HEAT_REFUSED)
                            android.widget.Toast.makeText(c, L.s(R.string.heat_refused), android.widget.Toast.LENGTH_LONG).show();
                        if (isAttachedToWindow() && section == SEC_CHARGE) reshow();
                    })), true));
            col.addView(hc, topFull(14));
        }
        if (vc != null && !heatReread) {
            heatReread = true;
            new Thread(() -> {
                int now = vc.batteryHeat();
                post(() -> {
                    if (now != Integer.MIN_VALUE && now != vc.last().batteryHeat) vc.last().batteryHeat = now;
                    if (isAttachedToWindow() && section == SEC_CHARGE && sub == SUB_NONE && now != heat) reshow();
                });
            }, "mg4-riscaldamento").start();
        }
    }

    /** Rilettura del riscaldamento batteria: una volta per apertura della sezione Ricarica (si azzera in logOpen). */
    private boolean heatReread;

    /** 1.0.8 (punto 4): Media e navigazione - sorgenti, navigatore predefinito, loghi radio, CarPlay/AA con dongle. */
    private void buildMedia(Context c, LinearLayout col) {
        final boolean mg4Link = !com.mg4.launcher.Features.PROJECTION_TILE && AaTile.available(c);   // 1.4.4 (punto 4)
        // 1.2.3: titolo generale della scheda (prima ripeteva "Navigatore predefinito", che è la prima riga)
        col.addView(label(c, L.s(R.string.set_nav_audio_title)));
        LinearLayout card = card(c);
        // 1.0.4 (issue #27): app di navigazione: MG (predefinita), quella del telefono, oppure un'app installata
        String navPref = prefs.navApp();
        boolean navOther = !Prefs.NAV_AUTO.equals(navPref) && !Prefs.NAV_MG.equals(navPref) && !Prefs.NAV_PHONE.equals(navPref);
        String otherName = navOther ? com.mg4.launcher.ui.Cam360.label(c, navPref) : L.s(R.string.nav_other_app);
        String[] navNames = {L.s(R.string.nav_default_mg), L.s(R.string.nav_default_phone), otherName, L.s(R.string.unit_auto)};
        int navSel = navOther ? 2 : Prefs.NAV_PHONE.equals(navPref) ? 1 : Prefs.NAV_AUTO.equals(navPref) ? 3 : 0;
        LinearLayout navRow = Ui.row(c);
        for (int i = 0; i < navNames.length; i++) {
            final int idx = i;
            TextView ch = choice(c, navNames[i], i == navSel, v -> {
                if (idx == 2) {   // apre sempre la scelta dell'app
                    pickNavApp(c);
                    return;
                }
                if (idx == navSel) return;
                prefs.setNavApp(idx == 0 ? Prefs.NAV_MG : idx == 1 ? Prefs.NAV_PHONE : Prefs.NAV_AUTO);
                host.settingsChanged(false);
                reshow();
            });
            // 1.2.3: pulsanti come le altre scelte sulle schede (choices(): non scelti con lo sfondo del pannello, che
            // sulla scheda color chip si vede), nome dell'app lungo accorciato con i puntini
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (i != navSel) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            if (i == 2) {
                ch.setMaxWidth(tp(340));
                ch.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
            navRow.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        // 1.2.3: titolo e spiegazione sopra a tutta larghezza, pulsanti sotto (prima la riga diventava altissima)
        card.addView(rowBelow(c, L.s(R.string.set_nav_default), L.s(R.string.set_nav_default_sub), navRow, false));
        // 1.0.4 (issue #28): sorgenti audio da mostrare (almeno una)
        int[] srcIds = {com.mg4.launcher.svc.MediaClient.SRC_RADIO, com.mg4.launcher.svc.MediaClient.SRC_USB,
                com.mg4.launcher.svc.MediaClient.SRC_BT, com.mg4.launcher.svc.MediaClient.SRC_ONLINE};
        String[] srcNames = {L.s(R.string.src_radio), "USB", "Bluetooth", L.s(R.string.src_online)};
        LinearLayout srcSel = Ui.row(c);
        for (int i = 0; i < srcIds.length; i++) {
            final int src = srcIds[i];
            boolean on = prefs.sourceShown(src);
            TextView ch = choice(c, srcNames[i], on, v -> {
                boolean now = prefs.sourceShown(src);
                if (now) {   // almeno una sorgente deve restare
                    int left = 0;
                    for (int x : srcIds) if (prefs.sourceShown(x)) left++;
                    if (left <= 1) return;
                }
                prefs.setSourceShown(src, !now);
                com.mg4.launcher.svc.Diag.put("home.sorgenti", sourcesTxt(srcIds, srcNames));
                host.settingsChanged(true);
                reshow();
            });
            ch.setPadding(tp(20), 0, tp(20), 0);
            if (!on) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
            srcSel.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
        }
        card.addView(row(c, L.s(R.string.set_sources), L.s(R.string.set_sources_sub), srcSel, false));
        // 2.0.2 (aggiunta Q, PR #85 di rocchellid): al collegamento di Android Auto mostra la mappa (solo con MG4 Link)
        if (mg4Link) {
            card.addView(row(c, L.s(R.string.set_aa_connect), L.s(R.string.set_aa_map_sub),
                    choices(c, new String[]{L.s(R.string.off), L.s(R.string.aa_connect_map)}, prefs.aaConnectMap() ? 1 : 0, i -> {
                        boolean on = i == 1;
                        if (on == prefs.aaConnectMap()) return;
                        prefs.setAaConnectMap(on);
                        com.mg4.launcher.svc.Diag.put("impostazioni.aaMappa", "voce «Al collegamento di Android Auto mostra la mappa» " + (on ? "accesa" : "spenta"));
                        reshow();
                    }), false));
        }
        // 1.2.0 (issue #55): ripresa dell'audio all'accensione (solo con l'auto davvero accesa, una volta per viaggio)
        card.addView(row(c, L.s(R.string.set_resume_audio), L.s(R.string.set_resume_audio_sub), toggle(c, prefs.resumeAudio(), on -> {
            prefs.setResumeAudio(on);
            com.mg4.launcher.svc.Diag.put("media.ripresa", "opzione \"Riprendi l'audio all'accensione\" " + (on ? "accesa" : "spenta"));
        }), false));
        // 2.0.2 (aggiunta, issue SWI69 #21): un solo player quando il pannello grande mostra una mappa (spenta di serie)
        card.addView(row(c, L.s(R.string.set_one_player), L.s(R.string.set_one_player_sub), toggle(c, prefs.onePlayer(), on -> {
            prefs.setOnePlayer(on);
            com.mg4.launcher.svc.Diag.put("impostazioni.playerUnico", "voce «Un solo player quando il grande è occupato» " + (on ? "accesa" : "spenta"));
            host.settingsChanged(true);
        }), !com.mg4.launcher.Features.PROJECTION_TILE && !mg4Link));   // 1.4.3: ultima riga se la voce del riquadro è nascosta
        // 1.1.0 (punto 6): Android Auto nel riquadro mappe: Spento / Launcher / MG4Link (solo se MG4Link ha il servizio).
        // Una scelta sola: le due fonti non sono mai attive insieme.
        // 1.4.3 (punto 5): nascosta per ora (Features.PROJECTION_TILE), il codice resta
        if (com.mg4.launcher.Features.PROJECTION_TILE) buildAaPanel(c, card);
        else if (mg4Link) {
            // 1.4.4 (punto 4): Android Auto nel riquadro mappe solo tramite MG4 Link (visibile solo se MG4 Link c'è)
            card.addView(row(c, L.s(R.string.aa_mg4link), L.s(R.string.aa_mg4link_sub), toggle(c, prefs.aaMg4Link(), on -> {
                prefs.setAaMg4Link(on);
                com.mg4.launcher.svc.Diag.put("riquadro.aa", "voce «Android Auto nel riquadro mappe (MG4 Link)» " + (on ? "accesa" : "spenta"));
                host.settingsChanged(true);
            }), true));
        }
        col.addView(card, topFull(14));
        logosCards(c, col);
        // CarPlay / Android Auto: riavvio del dongle wireless che non si collega
        com.mg4.launcher.svc.DongleWatch dw = com.mg4.launcher.svc.DongleWatch.peek();
        if (dw != null) {
            col.addView(label(c, L.s(R.string.set_projection_card)), top(30));
            LinearLayout pc = card(c);
            pc.addView(row(c, L.s(R.string.set_dongle), L.s(R.string.set_dongle_sub),
                    toggle(c, dw.enabled(), on -> {
                        dw.setEnabled(on);
                        reshow();
                    }), false));
            if (dw.enabled()) {
                int[] ds = {15, 20, 30, 45};
                String[] dn = new String[ds.length];
                int dsel = 1;
                for (int i = 0; i < ds.length; i++) {
                    dn[i] = ds[i] + " s";
                    if (ds[i] == dw.delaySeconds()) dsel = i;
                }
                pc.addView(row(c, L.s(R.string.set_dongle_delay), L.s(R.string.set_dongle_delay_sub), choices(c, dn, dsel, i -> {
                    dw.setDelaySeconds(ds[i]);
                    reshow();
                }), false));
            }
            pc.addView(row(c, L.s(R.string.set_dongle_now), L.s(R.string.set_dongle_now_sub), button(c, L.s(R.string.btn_restart), v -> {
                if (dw.inCall()) {
                    Confirm.notice(this, t, L.s(R.string.set_dongle_now), "", new String[]{L.s(R.string.dongle_in_call)}, L.s(R.string.btn_ok), null);
                    return;
                }
                Confirm.show(this, t, L.s(R.string.set_dongle_now), L.s(R.string.dongle_confirm), L.s(R.string.btn_cancel),
                        L.s(R.string.btn_restart), () -> dw.restartNow(null));
            }), true));
            col.addView(pc, topFull(14));
        }
    }

    /**
     * 1.0.8 (punti 4-7): Gesti - zone del bordo basso, app della zona destra, sopra AA/CarPlay, tendina dall'alto, menu
     * rapido, Indietro galleggiante. Con MG4 Swipe attivo i nostri gesti restano spenti: in cima c'è l'avviso.
     */
    private void buildGestures(Context c, LinearLayout col) {
        boolean swipe = com.mg4.launcher.svc.EdgeGestures.mg4SwipeActive(c);
        if (swipe) {
            LinearLayout wc = card(c);
            TextView warn = Ui.text(c, "⚠", 26, t.warm, Ui.MEDIUM);
            wc.addView(row(c, L.s(R.string.gest_swipe_title), L.s(R.string.gest_swipe_sub), warn, true));
            col.addView(wc, topFull(0));
        }
        col.addView(label(c, L.s(R.string.gest_bottom_card)), top(swipe ? 30 : 0));
        LinearLayout card = card(c);
        card.addView(row(c, L.s(R.string.gest_bottom), L.s(rhd ? R.string.gest_bottom_sub_rhd : R.string.gest_bottom_sub),
                toggle(c, prefs.swipeBack(), on -> {
                    prefs.setSwipeBack(on);
                    com.mg4.launcher.svc.Diag.put("home.gesto", "opzione bordo basso " + (on ? "accesa" : "spenta"));
                    com.mg4.launcher.svc.EdgeGestures.refresh(c);
                    reshow();
                }), !prefs.swipeBack()));
        if (prefs.swipeBack()) {
            // "Apertura…": la zona destra riporta davanti il launcher oppure un'altra app (mai il launcher stesso)
            String app = prefs.gestureApp();
            boolean other = !app.isEmpty();
            String[] names = {L.s(R.string.gest_right_launcher), other ? Cam360.label(c, app) : L.s(R.string.gest_right_app)};
            LinearLayout r = Ui.row(c);
            for (int i = 0; i < names.length; i++) {
                final int idx = i;
                boolean on = idx == (other ? 1 : 0);
                TextView ch = choice(c, names[i], on, v -> {
                    if (idx == 1) {
                        pickGestureApp(c);
                        return;
                    }
                    if (!prefs.gestureApp().isEmpty()) {
                        prefs.setGestureApp("");
                        com.mg4.launcher.svc.Diag.put("home.gesto", "zona destra → launcher");
                        reshow();
                    }
                });
                ch.setPadding(tp(20), 0, tp(20), 0);
                if (!on) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
                r.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), i == 0 ? 0 : dp(8), 0, 0, 0));
            }
            card.addView(row(c, L.s(R.string.gest_right), L.s(R.string.gest_right_sub), r, false));
            // 1.2.0 (punto 9): "Apertura…" come MG4 Swipe
            card.addView(row(c, L.s(R.string.gest_opening_opt), L.s(R.string.gest_opening_sub),
                    toggle(c, prefs.gestureOpening(), on -> prefs.setGestureOpening(on)), false));
            card.addView(row(c, L.s(R.string.gest_projection), L.s(R.string.gest_projection_sub),
                    toggle(c, prefs.gestureOverProjection(), on -> {
                        prefs.setGestureOverProjection(on);
                        com.mg4.launcher.svc.EdgeGestures.refresh(c);
                    }), true));
        }
        col.addView(card, topFull(14));

        col.addView(label(c, L.s(R.string.gest_other_card)), top(30));
        card = card(c);
        // 1.0.6 (issue #42), 1.0.8 (punto 6): tendina del launcher dal bordo alto
        card.addView(row(c, L.s(R.string.gest_top), L.s(R.string.gest_top_sub),
                toggle(c, prefs.topSwipe(), on -> {
                    prefs.setTopSwipe(on);
                    com.mg4.launcher.svc.Diag.put("tendina.gesto", "opzione " + (on ? "accesa" : "spenta"));
                    com.mg4.launcher.svc.TopSwipe.refresh(c);
                    reshow();   // 1.3.0: compare/sparisce la scelta dei riquadri
                }), false));
        // 1.4.1 (punto 3, SWI68 #65): al centro del bordo alto la tendina (di serie) o il clima
        if (prefs.topSwipe()) {
            card.addView(row(c, L.s(R.string.gest_top_center), L.s(R.string.gest_top_center_sub),
                    choices(c, new String[]{L.s(R.string.gest_top_center_panel), L.s(R.string.gest_top_center_clima)},
                            Prefs.TOP_CENTER_CLIMA.equals(prefs.topCenter()) ? 1 : 0, i -> {
                                String v = i == 1 ? Prefs.TOP_CENTER_CLIMA : Prefs.TOP_CENTER_PANEL;
                                if (v.equals(prefs.topCenter())) return;
                                prefs.setTopCenter(v);
                                com.mg4.launcher.svc.Diag.put("gesto.alto", "opzione centro: " + v);
                            }), false));
        }
        // 1.0.8 (punto 7): menu rapido dal bordo sinistro
        card.addView(row(c, L.s(R.string.qm_title), L.s(R.string.gest_quick_sub),
                toggle(c, prefs.quickMenu(), on -> {
                    prefs.setQuickMenu(on);
                    com.mg4.launcher.svc.Diag.put("menuRapido", "opzione " + (on ? "accesa" : "spenta"));
                    com.mg4.launcher.svc.EdgeGestures.refresh(c);
                    com.mg4.launcher.svc.TopSwipe.refresh(c);   // angolo morto in alto a sinistra
                }), false));
        // 1.0.8 (punto 5): Indietro galleggiante
        card.addView(row(c, L.s(R.string.gest_back), L.s(R.string.gest_back_sub),
                toggle(c, prefs.floatingBack(), on -> {
                    prefs.setFloatingBack(on);
                    com.mg4.launcher.svc.Diag.put("home.gesto", "opzione Indietro galleggiante " + (on ? "accesa" : "spenta"));
                    com.mg4.launcher.svc.EdgeGestures.refresh(c);
                }), false));
        // 1.3.4 (issue #57): dock di sistema nascosto su tutte le app (policy_control), spento di serie; il valore di
        // prima si rimette spegnendola, alla disinstallazione e a ogni avvio con l'opzione spenta (vedi DockHide)
        card.addView(row(c, L.s(R.string.gest_hide_dock), L.s(R.string.gest_hide_dock_sub),
                toggle(c, prefs.hideDock(), on -> {
                    prefs.setHideDock(on);
                    new Thread(() -> com.mg4.launcher.svc.DockHide.sync(c, "opzione " + (on ? "accesa" : "spenta")), "mg4-dock").start();
                }), true));
        col.addView(card, topFull(14));

        // 1.3.0 (punto 3): riquadri della tendina, quali 8 e in che ordine. Si mostrano tutti subito; quelli che l'auto
        // non permette spariscono appena letti (letture su un thread di lavoro, mai su quello dell'interfaccia)
        if (prefs.topSwipe()) {
            col.addView(label(c, L.s(R.string.set_panel_tiles)), top(30));
            LinearLayout tc = card(c);
            tc.addView(row(c, L.s(R.string.set_panel_tiles), L.s(R.string.set_panel_tiles_sub), spacer0(c), false));
            java.util.List<String> order = new java.util.ArrayList<>(prefs.panelTiles());
            java.util.Set<String> on = new java.util.HashSet<>(order);
            for (String id : Prefs.TP_ALL) if (!order.contains(id)) order.add(id);
            java.util.Map<String, String> names = new java.util.HashMap<>();
            for (String id : order) names.put(id, TopPanel.nameOf(id));
            LinearLayout list = orderList(c, order, names, on, Prefs.TP_MAX, out -> {
                prefs.setPanelTiles(out);
                com.mg4.launcher.svc.Diag.put("tendina.riquadri", "scelti: " + android.text.TextUtils.join(", ", out));
            });
            tc.addView(list);
            col.addView(tc, topFull(14));
            new Thread(() -> {
                java.util.Set<String> no = TopPanel.unsupported(c);
                post(() -> {
                    for (int i = list.getChildCount() - 1; i >= 0; i--) {
                        if (no.contains(list.getChildAt(i).getTag())) list.getChildAt(i).setVisibility(GONE);
                    }
                });
            }, "mg4-tendina-voci").start();
        }
    }

    /** App per la zona destra del bordo basso: tutte le app avviabili tranne il launcher. */
    private void pickGestureApp(Context c) {
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> all = host.allLaunchableApps();
        java.util.List<com.mg4.launcher.apps.AppCatalog.App> apps = new java.util.ArrayList<>();
        for (com.mg4.launcher.apps.AppCatalog.App a : all) if (!c.getPackageName().equals(a.packageName)) apps.add(a);
        String[] names = new String[apps.size()];
        int sel = -1;
        for (int i = 0; i < apps.size(); i++) {
            names[i] = apps.get(i).label;
            if (apps.get(i).packageName.equals(prefs.gestureApp())) sel = i;
        }
        Confirm.pick(this, t, L.s(R.string.gest_right_app), L.s(R.string.gest_right_pick_sub), names, sel, L.s(R.string.btn_cancel), i -> {
            prefs.setGestureApp(apps.get(i).packageName);
            com.mg4.launcher.svc.Diag.put("home.gesto", "zona destra → " + apps.get(i).packageName);
            reshow();
        });
    }

    private void buildLook(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_theme)));
        String mode = prefs.themeMode();
        String[][] modes = {{Prefs.THEME_AUTO, L.s(R.string.theme_auto)}, {Prefs.THEME_NIGHT, L.s(R.string.theme_night)}, {Prefs.THEME_DAY, L.s(R.string.theme_day)}};
        Flow f = new Flow(c);
        for (String[] m : modes) {
            f.addView(choice(c, m[1], m[0].equals(mode), v -> {
                if (m[0].equals(prefs.themeMode())) return;
                prefs.setThemeMode(m[0]);
                com.mg4.launcher.svc.DayNight.get(c).syncSystem("scelta manuale " + m[0]);
                host.settingsChanged(true);
            }));
        }
        col.addView(f, topFull(14));
        // 1.1.0: il tema automatico lo decide il sole (niente più scelta "solo fari"): qui solo la spiegazione
        if (Prefs.THEME_AUTO.equals(mode)) {
            LinearLayout srcCard = card(c);
            srcCard.addView(row(c, L.s(R.string.theme_src), L.s(R.string.theme_src_sub), null, true));
            col.addView(srcCard, topFull(14));
        }

        // 1.4.1 (punto 8), 1.4.2 (punto 4): temi delle feste (Automatico di serie), uno per festa con il suo interruttore
        buildHolidays(c, col);

        col.addView(label(c, L.s(R.string.set_apps_size)), top(28));
        int[] appNames = {R.string.ui_size_normal, R.string.ui_size_large, R.string.ui_size_xlarge};
        Flow fa = new Flow(c);
        for (int i = 0; i < appNames.length; i++) {
            final int idx = i;
            fa.addView(choice(c, L.s(appNames[i]), prefs.appsScale() == i, v -> {
                if (prefs.appsScale() == idx) return;
                prefs.setAppsScale(idx);
                host.settingsChanged(true);   // ricostruisce la schermata App con la nuova dimensione
            }));
        }
        col.addView(fa, topFull(14));

        col.addView(label(c, L.s(R.string.set_ui_size)), top(28));
        int[] names = {R.string.ui_size_normal, R.string.ui_size_large, R.string.ui_size_xlarge};
        f = new Flow(c);
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            f.addView(choice(c, L.s(names[i]), prefs.uiScale() == i, v -> {
                if (prefs.uiScale() == idx) return;
                prefs.setUiScale(idx);
                host.settingsChanged(true);   // ricostruisce home e impostazioni con la nuova dimensione
            }));
        }
        col.addView(f, topFull(14));
        // 2.0.1 (punto 1d, SWI68 #74): margini ridotti intorno ai riquadri della home, spenti di serie
        LinearLayout mc = card(c);
        mc.addView(row(c, L.s(R.string.set_margins), L.s(R.string.set_margins_sub),
                toggle(c, prefs.reducedMargins(), on -> {
                    prefs.setReducedMargins(on);
                    com.mg4.launcher.svc.Diag.put("home.margini", on ? "ridotti" : "normali");
                    host.settingsChanged(true);
                }), true));
        col.addView(mc, topFull(14));

        col.addView(label(c, L.s(R.string.set_language)), top(28));
        String cur = prefs.language();
        f = new Flow(c);
        f.addView(choice(c, L.s(R.string.lang_auto) + " · " + L.nameOf(L.resolve(L.AUTO)), L.AUTO.equals(cur), v -> setLang(L.AUTO)));
        for (int i = 0; i < L.CODES.length; i++) {
            final String code = L.CODES[i];
            f.addView(choice(c, L.NAMES[i], code.equals(cur), v -> setLang(code)));
        }
        col.addView(f, topFull(14));

        // 1.0.8 (punto 4): unità (distanza e pressione degli pneumatici) e frecce della temperatura
        col.addView(label(c, L.s(R.string.set_units)), top(28));
        LinearLayout card = card(c);
        // 1.0.0 (punto 2): unità distanza (autonomia e distanze), prima del resto della scheda
        String[] distVals = {Prefs.DIST_AUTO, Prefs.DIST_KM, Prefs.DIST_MI};
        String[] distNames = {L.s(R.string.unit_auto), "km", "mi"};
        int distSel = java.util.Arrays.asList(distVals).indexOf(prefs.distUnit());
        card.addView(row(c, L.s(R.string.set_dist_unit), L.s(R.string.set_dist_unit_sub),
                choices(c, distNames, distSel, i -> {
                    prefs.setDistUnit(distVals[i]);
                    host.settingsChanged(true);
                    reshow();
                }), false));
        {
            String[] units = {Prefs.TYRE_AUTO, Prefs.TYRE_BAR, Prefs.TYRE_KPA, Prefs.TYRE_PSI};
            String[] tyreNames = {L.s(R.string.unit_auto), "bar", "kPa", "psi"};
            int sel = java.util.Arrays.asList(units).indexOf(prefs.tyreUnit());
            card.addView(row(c, L.s(R.string.set_tyre_unit), L.s(R.string.set_tyre_unit_sub),
                    choices(c, tyreNames, sel, i -> {
                        prefs.setTyreUnit(units[i]);
                        host.settingsChanged(false);
                        reshow();
                    }), true));
        }
        col.addView(card, topFull(14));
        // 2.0.2 (punto 7): le frecce della temperatura sono sempre colorate, l'interruttore non serve più
    }

    /** 1.4.4: click dei comandi e jingle di blocco/sblocco, con prova. Preferenze in Prefs. */
    private void buildSounds(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.snd_click_label)));
        String click = prefs.clickStyle();
        Flow f = new Flow(c);
        f.addView(choice(c, L.s(R.string.snd_click_off), Prefs.CLICK_OFF.equals(click), v -> {
            if (Prefs.CLICK_OFF.equals(prefs.clickStyle())) return;
            prefs.setClickStyle(Prefs.CLICK_OFF);
            com.mg4.launcher.svc.Diag.put("suoni.click", "click dei comandi spento");
        }));
        f.addView(choice(c, L.s(R.string.snd_click_modern), Prefs.CLICK_MODERN.equals(click), v -> {
            if (Prefs.CLICK_MODERN.equals(prefs.clickStyle())) return;
            prefs.setClickStyle(Prefs.CLICK_MODERN);
            com.mg4.launcher.svc.Diag.put("suoni.click", "click dei comandi moderno");
        }));
        col.addView(f, topFull(14));

        // 1.4.5 (dalla SWI133 0.6.4): se l'auto non espone lo stato delle porte (0x11403800) la voce «Blocco e sblocco» non compare
        boolean lockOk = com.mg4.launcher.svc.DoorLock.availability() != -1;
        String jingle = prefs.jingleStyle();
        if (lockOk) col.addView(label(c, L.s(R.string.snd_jingle_label)), top(28));
        f = new Flow(c);
        String[][] styles = {
                {Prefs.JINGLE_OFF, L.s(R.string.snd_jingle_off)},
                {Prefs.JINGLE_CHRISTMAS, L.s(R.string.snd_jingle_christmas)},
                {Prefs.JINGLE_MODERN, L.s(R.string.snd_jingle_modern)}
        };
        for (String[] st : styles) {
            final String value = st[0];
            f.addView(choice(c, st[1], value.equals(jingle), v -> {
                if (value.equals(prefs.jingleStyle())) return;
                prefs.setJingleStyle(value);
                com.mg4.launcher.svc.Diag.put("suoni.jingle", "stile " + value);
                reshow();   // abilita o spegne i pulsanti di prova
            }));
        }
        if (lockOk) col.addView(f, topFull(14));

        LinearLayout note = card(c);
        TextView nt = Ui.text(c, L.s(R.string.snd_note), 17, t.sub, Ui.REGULAR);
        nt.setLineSpacing(0, 1.15f);
        nt.setPadding(dp(26), dp(20), dp(26), dp(20));
        note.addView(nt);
        col.addView(note, topFull(14));

        col.addView(label(c, L.s(R.string.snd_test_label)), top(28));
        boolean jingleOff = Prefs.JINGLE_OFF.equals(jingle);
        f = new Flow(c);
        TextView tc = choice(c, L.s(R.string.snd_test_click), false, v -> SoundFx.previewClick());
        SoundFx.noClick(tc);
        f.addView(tc);
        TextView tl = choice(c, L.s(R.string.snd_test_lock), false, v -> SoundFx.previewJingle(true));
        SoundFx.noClick(tl);
        tl.setEnabled(!jingleOff);
        tl.setAlpha(jingleOff ? 0.4f : 1f);
        if (lockOk) f.addView(tl);
        TextView tu = choice(c, L.s(R.string.snd_test_unlock), false, v -> SoundFx.previewJingle(false));
        SoundFx.noClick(tu);
        tu.setEnabled(!jingleOff);
        tu.setAlpha(jingleOff ? 0.4f : 1f);
        if (lockOk) f.addView(tu);
        col.addView(f, topFull(14));
    }

    private void setLang(String code) {
        if (code.equals(prefs.language())) return;
        prefs.setLanguage(code);
        host.languageChanged();   // riapplica la lingua e ricostruisce l'interfaccia
    }

    private static int officinaDays = 3;

    /** 1.0.0 (punto 11): "Avvio e app" - avvio sicuro, premi Home da solo, altri launcher, app originali, dongle. */
    /**
     * 1.0.8 (punto 4): Sistema - aggiornamenti e MG4 Store, avvio (con "Altre opzioni di avvio ›"), "Prove e
     * diagnostica ›", Disinstalla in rosso in fondo.
     */
    private void buildSystem(Context c, LinearLayout col) {
        Updater up = host.updater();
        col.addView(label(c, L.s(R.string.set_updates)));
        LinearLayout card = card(c);
        LinearLayout btns = Ui.row(c);
        updInstallBtn = button(c, L.s(R.string.btn_install), v -> {
            if (lastRelease != null) up.install(lastRelease, prefs.githubToken());
        });
        ((TextView) updInstallBtn).setTextColor(t.panel);
        updInstallBtn.setBackground(Ui.pressable(c, t.text, 16 * Ui.K, t));
        btns.addView(updInstallBtn, Ui.margins(Ui.lp(-2, tp(60)), 0, 0, dp(12), 0));
        updCheckBtn = button(c, L.s(R.string.btn_check), v -> up.check(prefs.updateRepo(), prefs.githubToken()));
        btns.addView(updCheckBtn, Ui.lp(-2, tp(60)));
        LinearLayout ur = row(c, "MG4 Launcher " + up.currentVersion(), "", btns, true);
        updSub = (TextView) ((ViewGroup) ur.getChildAt(0)).getChildAt(1);
        card.addView(ur);
        col.addView(card, topFull(14));
        adbCard(c, col);   // 1.3.9 (punto 4)


        // 1.0.4 (punto D): MG4 Store. Se l'utente l'ha tolto il launcher non lo rimette da solo: si reinstalla da qui
        if (com.mg4.launcher.svc.StoreSetup.installedCode(c) < 0
                && com.mg4.launcher.svc.StoreSetup.hasBundledStore(c)) {
            card = card(c);
            View stBtn = button(c, L.s(R.string.store_install), v -> {
                android.widget.Toast.makeText(c, L.s(R.string.store_installing), android.widget.Toast.LENGTH_SHORT).show();
                com.mg4.launcher.svc.StoreSetup.install(c, true, (ok, msg) -> post(() -> {
                    com.mg4.launcher.svc.Diag.put("store", ok ? "installato ora dalle impostazioni" : "installazione non riuscita (" + msg + ")");
                    android.widget.Toast.makeText(c, L.s(ok ? R.string.store_installed : R.string.store_failed), android.widget.Toast.LENGTH_LONG).show();
                    if (isAttachedToWindow()) reshow();
                }));
            });
            card.addView(row(c, L.s(R.string.store_install), L.s(R.string.store_install_sub), stBtn, true));
            col.addView(card, topFull(14));
        }


        // home predefinita e modalità officina
        Context app = c.getApplicationContext();
        boolean officina = com.mg4.launcher.svc.HomeMode.officina(app);
        col.addView(label(c, L.s(R.string.set_start_section)), top(30));
        LinearLayout hc = card(c);
        boolean homeOn = com.mg4.launcher.svc.HomeMode.enabled(app) && !com.mg4.launcher.svc.HomeDefault.leaveAlone(app);   // 2.0.0: spento anche quando Android chiede
        // 2.0.3 (Regola officina comune): una sola officina per tutte le app MG4
        String ofDate = com.mg4.launcher.svc.HomeMode.officinaDate(app), ofTime = com.mg4.launcher.svc.HomeMode.officinaTime(app);
        String homeSub = officina ? L.f(R.string.ofc_until, ofDate, ofTime)
                : L.s(homeOn ? R.string.home_default_sub : R.string.home_default_off_sub);
        hc.addView(row(c, L.s(R.string.home_default_title), homeSub, toggle(c, homeOn, on -> {
            if (on) {
                com.mg4.launcher.svc.HomeMode.setEnabled(app, true);
                reshow();
            } else {
                Confirm.show(this, t, L.s(R.string.confirm_home_off_title), L.s(R.string.confirm_home_off_msg),
                        L.s(R.string.btn_cancel), L.s(R.string.btn_turn_off), () -> com.mg4.launcher.svc.HomeMode.setEnabled(app, false));
                reshow();   // finché non si conferma l'interruttore resta acceso
            }
        }), false));
        // 0.9.6: avvio sicuro (la schermata della home MG si disattiva) e avviso altri launcher
        if (com.mg4.launcher.svc.HomeLock.mgExists(app)) {
            String safeSub = com.mg4.launcher.svc.Salvavita.sospeso(app) ? L.s(R.string.set_safe_start_tripped)
                    : L.s(R.string.set_safe_start_sub);
            hc.addView(row(c, L.s(R.string.set_safe_start), safeSub, toggle(c, com.mg4.launcher.svc.HomeLock.option(app), on -> {
                if (on) com.mg4.launcher.svc.Salvavita.riparti(app);
                com.mg4.launcher.svc.HomeLock.setOption(app, on);
                postDelayed(() -> reshow(), 400);
            }), false));
        }
        java.util.List<String> others = com.mg4.launcher.svc.HomeLock.otherLaunchers(app);
        if (!others.isEmpty()) {
            TextView warn = Ui.text(c, "⚠", 26, 0xFFFFB020, Ui.MEDIUM);
            hc.addView(row(c, L.s(R.string.set_other_launchers), L.f(R.string.set_other_launchers_sub, android.text.TextUtils.join(", ", others)),
                    warn, false));
        }
        // 2.0.3 (Regola officina comune): «Modalità officina (tutte le app MG4)», uguale in tutte le app MG4
        LinearLayout oc = Ui.row(c);
        boolean canWrite = com.mg4.launcher.svc.HomeMode.canWrite(app);
        if (!canWrite) {
            // non si può scrivere la chiave comune: solo lo stato e il tasto per lo Store, mai un errore in rosso
            oc.addView(button(c, L.s(R.string.ofc_store), v -> openStoreApp()));
            com.mg4.launcher.svc.Diag.put("officina.stato", "la voce mostra solo lo stato: il launcher non può scrivere la chiave comune");
        } else if (officina) {
            oc.addView(button(c, L.s(R.string.ofc_end), v -> Confirm.show(this, t, L.s(R.string.ofc_end_title),
                    L.f(R.string.ofc_end_text, ofDate, ofTime), L.s(R.string.btn_cancel), L.s(R.string.ofc_end), () -> {
                        com.mg4.launcher.svc.HomeMode.endOfficina(app);
                        reshow();
                    })));
        } else {
            int[] days = {1, 3, 7};
            int[] names = {R.string.ofc_d1, R.string.ofc_d3, R.string.ofc_d7};
            for (int i = 0; i < 3; i++) {
                final int d = days[i];
                TextView ch = choice(c, L.s(names[i]), officinaDays == d, v -> {
                    officinaDays = d;
                    reshow();
                });
                // sulla scheda (sfondo chip) le scelte non selezionate hanno lo sfondo del pannello
                if (officinaDays != d) ch.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
                oc.addView(ch, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), 0, 0, dp(10), 0));
            }
            TextView act = button(c, L.s(R.string.ofc_go), v -> {
                long end = com.mg4.launcher.svc.OfficinaRule.end(System.currentTimeMillis(), officinaDays);
                java.util.Date ed = new java.util.Date(end);
                Confirm.show(this, t, L.s(R.string.ofc_q_title), L.f(R.string.ofc_q_text,
                        new java.text.SimpleDateFormat("dd/MM", java.util.Locale.US).format(ed),
                        new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(ed)),
                        L.s(R.string.btn_cancel), L.s(R.string.ofc_go), () -> {
                            com.mg4.launcher.svc.HomeMode.startOfficina(app, officinaDays);
                            reshow();
                        });
            });
            act.setTextColor(t.panel);
            act.setBackground(Ui.pressable(c, t.text, 16 * Ui.K, t));
            oc.addView(act, Ui.margins(new LinearLayout.LayoutParams(-2, tp(60)), dp(6), 0, 0, 0));
        }
        hc.addView(rowBelow(c, L.s(R.string.ofc_title), officina   // 1.2.3: scelte e pulsante sotto il testo
                ? L.f(R.string.ofc_until, ofDate, ofTime) : L.s(R.string.ofc_sub), oc, false));
        hc.addView(subRow(c, L.s(R.string.set_launch_more), L.s(R.string.set_launch_more_sub), SUB_LAUNCH_MORE, true));
        col.addView(hc, topFull(14));

        LinearLayout tc = card(c);
        tc.addView(subRow(c, L.s(R.string.set_tests), L.s(R.string.set_tests_sub), SUB_TESTS, true));
        col.addView(tc, topFull(14));

        // 2.0.1 (regola comune «Licenza GPL-3.0 o successive»): voce Licenza sopra Disinstalla
        LinearLayout lc = card(c);
        lc.addView(subRow(c, L.s(R.string.lic_title), L.s(R.string.lic_row_sub), SUB_LICENSE, true));
        col.addView(lc, topFull(14));

        // 0.8.6-beta: disinstallazione dall'auto (rimette la home MG e toglie il launcher)
        card = card(c);
        TextView unBtn = button(c, L.s(R.string.btn_uninstall), v -> askUninstall());
        unBtn.setTextColor(0xFFFFFFFF);
        unBtn.setBackground(Ui.pressable(c, Confirm.DANGER, 16 * Ui.K, t));
        card.addView(row(c, L.s(R.string.uninstall_title), L.s(R.string.uninstall_sub), unBtn, false));
        col.addView(card, topFull(14));

        refreshUpdateViews(up.isBusy());
    }

    // ---- 2.0.1: Licenza (GNU GPL-3.0 o successive), senza bisogno di internet ------------------------------------------

    /** Indirizzo del codice sorgente della variante (solo testo). */
    static final String SOURCE_URL = "https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI68";
    /** Copia del file LICENSE dentro l'APK (build.sh la mette in assets). */
    public static final String LICENSE_ASSET = "LICENSE";

    private void buildLicense(Context c, LinearLayout col) {
        LinearLayout card = card(c);
        card.addView(row(c, L.s(R.string.lic_copyright), L.s(R.string.lic_free), null, false));
        card.addView(row(c, L.s(R.string.lic_warranty_title), L.s(R.string.lic_warranty), null, false));
        card.addView(row(c, L.s(R.string.lic_source), SOURCE_URL, null, false));
        TextView read = button(c, L.s(R.string.lic_read), v -> {
            sub = SUB_LICENSE_TEXT;
            curScroll = null;
            showSection(section);
        });
        card.addView(row(c, L.s(R.string.lic_full), L.s(R.string.lic_full_sub), read, true));
        col.addView(card, topFull(0));
        col.addView(label(c, L.s(R.string.lic_third)), top(30));
        LinearLayout tc = card(c);
        tc.addView(row(c, "MG4Dash · Skittle6938 · GNU GPL-3.0", L.s(R.string.lic_third_mg4dash), null, false));
        tc.addView(row(c, "MG4 Store", L.s(R.string.lic_third_store), null, false));
        tc.addView(row(c, L.s(R.string.lic_third_marks_title), L.s(R.string.lic_third_marks), null, true));
        col.addView(tc, topFull(14));
        com.mg4.launcher.svc.Diag.put("verifica.licenza", licenseCheck(c));
    }

    private void buildLicenseText(Context c, LinearLayout col) {
        String txt = licenseText(c);
        LinearLayout card = card(c);
        TextView tv = Ui.text(c, txt == null ? L.s(R.string.lic_missing) : txt, 15, t.text, Ui.REGULAR);
        tv.setTextIsSelectable(false);
        tv.setPadding(dp(24), dp(20), dp(24), dp(20));
        card.addView(tv, new LinearLayout.LayoutParams(-1, -2));
        col.addView(card, topFull(0));
        com.mg4.launcher.svc.Diag.put("verifica.licenza", licenseCheck(c));
    }

    /** Testo della licenza dall'APK, null se manca. */
    static String licenseText(Context c) {
        try (java.io.InputStream in = c.getAssets().open(LICENSE_ASSET)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Riga verifica.licenza: ✓ se il testo è nell'APK e la voce c'è. */
    public static String licenseCheck(Context c) {
        String txt = licenseText(c);
        boolean ok = txt != null && txt.contains("GNU GENERAL PUBLIC LICENSE") && txt.contains("Version 3");
        return (ok ? "✓" : "✗") + " voce Licenza in Sistema presente · testo della licenza nell'APK "
                + (txt == null ? "assente" : ok ? "presente (" + txt.length() + " caratteri)" : "non riconosciuto") + " · GPL-3.0-or-later";
    }

    /** Riga che apre un sottomenu di Sistema (con la freccia, come "Altre opzioni di avvio ›"). */
    private LinearLayout subRow(Context c, String title, String subTxt, int which, boolean last) {
        LinearLayout r = row(c, title, subTxt, Ui.icon(c, R.drawable.ic_chev_right, t.sub, Math.round(30 * Ui.K)), last);
        r.setBackground(Ui.pressable(c, 0x00000000, 0, t));
        r.setClickable(true);
        r.setOnClickListener(v -> {
            sub = which;
            curScroll = null;
            logOpen(section, which);
            showSection(section);
        });
        return r;
    }

    /** 1.0.8: Sistema › Altre opzioni di avvio - premi Home da solo, home originale, retromarcia. */
    private void buildLaunchMore(Context c, LinearLayout col) {
        LinearLayout hc = card(c);
        // premi Home da solo dopo l'accensione (servizio di accessibilità)
        int[] secs = Prefs.AUTO_HOME_SECONDS;
        String[] secNames = new String[secs.length];
        int secSel = 0;
        for (int i = 0; i < secs.length; i++) {
            secNames[i] = secs[i] == 0 ? L.s(R.string.off) : secs[i] + " s";
            if (secs[i] == prefs.autoHomeSeconds()) secSel = i;
        }
        LinearLayout ah = Ui.column(c);
        ah.setPadding(dp(28), dp(18), dp(28), dp(20));
        ah.addView(Ui.text(c, L.s(R.string.set_auto_home), 24, t.text, Ui.REGULAR));
        ah.addView(Ui.text(c, L.s(R.string.set_auto_home_sub), 17, t.sub, Ui.REGULAR), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(6), 0, 0));
        ah.addView(choices(c, secNames, secSel, i -> {
            prefs.setAutoHomeSeconds(secs[i]);
            reshow();
        }), Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(14), 0, 0));
        hc.addView(ah);
        col.addView(hc, topFull(0));

        // app originali (apri la home MG per verifiche/officina)
        col.addView(label(c, L.s(R.string.set_original_label)), top(30));
        LinearLayout oac = card(c);
        oac.addView(row(c, L.s(R.string.set_open_original), L.s(R.string.set_original_sub),
                button(c, L.s(R.string.btn_open), v -> host.openOriginalHome()), true));
        col.addView(oac, topFull(14));

        // 1.0.2 (punto 5): dopo la retromarcia si torna all'app di prima (CarPlay, Android Auto, navigatore...)
        col.addView(label(c, L.s(R.string.set_retro_label)), top(30));
        LinearLayout rc = card(c);
        rc.addView(row(c, L.s(R.string.set_retro_return), L.s(R.string.set_retro_return_sub),
                toggle(c, prefs.retroReturn(), on -> prefs.setRetroReturn(on)), true));
        col.addView(rc, topFull(14));

    }

    /**
     * 1.0.8 (punto 4): Sistema › Prove e diagnostica. PROVE: Controllo funzioni, Simula ricarica, Prova animazione,
     * prova di Android Auto/CarPlay in finestra (punto 18). DIAGNOSTICA: completa (Avvia), automatica, servizi auto.
     * LOG: invio dei log anonimi (con l'ora dell'ultimo invio), Salva log (anche su chiavetta USB).
     */
    private void buildTests(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.set_tests_card)));
        LinearLayout card = card(c);
        View chkBtn = button(c, L.s(R.string.check_start), v -> CheckPanel.show(this, t));
        card.addView(row(c, L.s(R.string.check_title), L.s(R.string.check_sub), chkBtn, false));
        View animBtn = button(c, L.s(R.string.anim_test), v -> host.testChargeAnimation());
        card.addView(row(c, L.s(R.string.anim_test), L.s(R.string.anim_test_sub), animBtn, false));
        View simBtn = button(c, L.s(R.string.anim_sim), v -> host.simulateCharge());
        card.addView(row(c, L.s(R.string.anim_sim), L.s(R.string.anim_prova_sub), simBtn, true));
        // 1.1.0: la prova di Android Auto nel riquadro è diventata una funzione vera (Media e navigazione)
        col.addView(card, topFull(14));

        col.addView(label(c, L.s(R.string.set_diag_section)), top(30));
        card = card(c);
        // 1.0.7: diagnostica completa (solo letture, invia il rapporto da sola)
        View deepBtn = button(c, L.s(R.string.deep_start), v -> startDeepCheck());
        LinearLayout deepRow = row(c, L.s(R.string.deep_title), deepStatus != null ? deepStatus : L.s(R.string.deep_sub), deepBtn, false);
        TextView deepSub = (TextView) ((ViewGroup) deepRow.getChildAt(0)).getChildAt(1);
        deepSub.setSingleLine(false);
        deepSubRef = new java.lang.ref.WeakReference<>(deepSub);
        deepButtonRef = new java.lang.ref.WeakReference<>(deepBtn);
        if (com.mg4.launcher.svc.DeepCheck.running()) {
            deepBtn.setEnabled(false);
            deepBtn.setAlpha(0.5f);
        }
        card.addView(deepRow);
        // 1.0.7: diagnostica automatica dopo ogni aggiornamento (accesa di serie)
        card.addView(row(c, L.s(R.string.deep_auto), L.s(R.string.deep_auto_sub),
                toggle(c, com.mg4.launcher.svc.DeepCheck.autoEnabled(c), on -> com.mg4.launcher.svc.DeepCheck.setAutoEnabled(c, on)), false));
        LinearLayout dr = row(c, L.s(R.string.set_diag_title), L.s(R.string.set_diag_sub),
                Ui.icon(c, R.drawable.ic_chev_right, t.sub, Math.round(30 * Ui.K)), true);
        dr.setBackground(Ui.pressable(c, 0x00000000, 0, t));
        dr.setClickable(true);
        dr.setOnClickListener(v -> {
            sub = SUB_DIAG;
            curScroll = null;
            showSection(SEC_SYSTEM);
        });
        card.addView(dr);
        col.addView(card, topFull(14));

        col.addView(label(c, L.s(R.string.set_log_card)), top(30));
        card = card(c);
        LinearLayout lr = row(c, L.s(R.string.log_upload_on), "", toggle(c, host.logs().enabled(), on -> host.logs().setEnabled(on)), false);
        if (!LogUploader.configured()) lr.getChildAt(1).setEnabled(false);
        logUploadSub = (TextView) ((ViewGroup) lr.getChildAt(0)).getChildAt(1);
        card.addView(lr);
        logSaveBtn = button(c, L.s(R.string.btn_save), v -> saveLog());
        LinearLayout sr = row(c, L.s(R.string.save_log), L.s(R.string.save_log_sub), logSaveBtn, true);
        logSaveSub = (TextView) ((ViewGroup) sr.getChildAt(0)).getChildAt(1);
        card.addView(sr);
        col.addView(card, topFull(14));
    }

    /** Ricostruisce la sezione (o il sottomenu) aperta, tenendo la posizione. */
    // ---- 1.3.9 (punto 4): Debug ADB, tramite MG4 ADB --------------------------------------------------------------
    private android.os.Bundle adbState;
    /** 2.0.3 (Regola officina comune): apre MG4 Store quando il launcher non può scrivere la chiave comune. */
    private void openStoreApp() {
        Context c = getContext();
        try {
            android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage("com.mg4.store");
            if (i == null || !com.mg4.launcher.svc.Front.canTakeFront(c, "Store (officina)", true)) {
                android.widget.Toast.makeText(c, L.s(R.string.store_failed), android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            c.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable e) {
            android.widget.Toast.makeText(c, L.s(R.string.store_failed), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private String adbErr;
    private boolean adbAsked;

    private void adbCard(Context c, LinearLayout col) {
        col.addView(label(c, L.s(R.string.adb_title)), top(30));
        LinearLayout card = card(c);
        if (!com.mg4.launcher.svc.AdbClient.installed(c)) {
            card.addView(row(c, L.s(R.string.adb_title), L.s(R.string.adb_about), button(c, L.s(R.string.adb_install), v -> {
                boolean ok = com.mg4.launcher.svc.AdbClient.openStore(c);
                Diag.put("adb.launcher", "MG4 ADB non installata · apertura dello Store " + (ok ? "riuscita" : "non riuscita (Store assente)"));
                if (!ok) android.widget.Toast.makeText(c, L.s(R.string.store_failed), android.widget.Toast.LENGTH_LONG).show();
            }), true));
            col.addView(card, topFull(14));
            return;
        }
        android.os.Bundle b = adbState;
        if (b == null) {
            card.addView(row(c, L.s(R.string.adb_title), adbErr != null ? L.s(R.string.adb_unreachable) + " (" + adbErr + ")" : L.s(R.string.adb_reading),
                    spacer0(c), false));
        } else {
            boolean busy = com.mg4.launcher.svc.AdbClient.busy() || b.getBoolean("occupato");
            if (b.getBoolean("usbDisponibile", true)) {
                card.addView(row(c, L.s(R.string.adb_usb), L.s(b.getBoolean("usb") ? R.string.adb_on : R.string.adb_off), toggle(c, b.getBoolean("usb"), on -> {
                    if (busy) {
                        reshow();
                        return;
                    }
                    if (on) Confirm.show(this, t, L.s(R.string.adb_usb), L.s(R.string.adb_usb_warn), L.s(R.string.btn_cancel), L.s(R.string.adb_turn_on),
                            () -> adbSet(c, false, true));
                    else adbSet(c, false, false);
                    if (on) post(this::reshowIfIdle);
                }), false));
            }
            if (b.getBoolean("wifiDisponibile", true)) {
                String addr = com.mg4.launcher.svc.AdbClient.address(b);
                String sub = b.getBoolean("wifi") ? (addr != null ? addr + " · adb connect " + addr : L.s(R.string.adb_on) + " · " + L.s(R.string.adb_no_ip))
                        : L.s(R.string.adb_off) + " · " + L.s(R.string.adb_wifi_park);
                card.addView(row(c, L.s(R.string.adb_wifi), sub, toggle(c, b.getBoolean("wifi"), on -> {
                    if (busy) {
                        reshow();
                        return;
                    }
                    if (on) {
                        if (!parked()) {   // solo ad auto ferma: P o quadro spento
                            Diag.put("adb.launcher", "wifi acceso · esito rifiutato · auto non in P (controllo del launcher)");
                            Confirm.notice(this, t, L.s(R.string.adb_wifi), "", new String[]{L.s(R.string.adb_wifi_park)}, L.s(R.string.btn_ok), null);
                            reshow();
                            return;
                        }
                        Confirm.show(this, t, L.s(R.string.adb_wifi), L.s(R.string.adb_wifi_warn), L.s(R.string.btn_cancel), L.s(R.string.adb_turn_on),
                                () -> adbSet(c, true, true));
                        post(this::reshowIfIdle);
                    } else adbSet(c, true, false);
                }), false));
            }
            card.addView(row(c, L.s(R.string.adb_open), "MG4 ADB " + b.getString("versione", ""), button(c, L.s(R.string.adb_open_btn), v -> {
                if (!com.mg4.launcher.svc.AdbClient.openApp(c)) Diag.put("adb.launcher", "apertura di MG4 ADB non riuscita");
            }), true));
        }
        col.addView(card, topFull(14));
        main.removeCallbacks(adbTick);
        if (!adbAsked) {
            adbAsked = true;
            adbRefresh(c);
        } else main.postDelayed(adbTick, 3000);
    }

    /** Dopo la finestra di conferma annullata l'interruttore torna allo stato riletto. */
    private void reshowIfIdle() {
        if (!com.mg4.launcher.svc.AdbClient.busy()) reshow();
    }

    /** Auto ferma: marcia P letta, oppure quadro spento. Marcia non letta = no (MG4 ADB rifiuta comunque). */
    private boolean parked() {
        com.mg4.launcher.svc.VehicleClient v = com.mg4.launcher.svc.SelfCheck.vehicle();
        if (v == null) return false;
        com.mg4.launcher.svc.VehicleClient.State s = v.last();
        return s.gearRaw == com.mg4.launcher.svc.VehicleClient.GEAR_P || s.ignition == 0;
    }

    private void adbSet(Context c, boolean wifi, boolean on) {
        android.widget.Toast.makeText(c, L.s(R.string.adb_working), android.widget.Toast.LENGTH_SHORT).show();
        com.mg4.launcher.svc.AdbClient.Cb cb = (b, err) -> {
            if (b != null) adbState = b;
            adbErr = err;
            String msg = b == null ? null : b.getString("messaggio", "");
            String esito = b == null ? "errore" : b.getString("esito", "");
            if (msg != null && !msg.isEmpty() && !"ok".equals(esito)) android.widget.Toast.makeText(c, msg, android.widget.Toast.LENGTH_LONG).show();
            if (isAttachedToWindow()) reshow();
        };
        if (wifi) com.mg4.launcher.svc.AdbClient.wifi(c, on, cb);
        else com.mg4.launcher.svc.AdbClient.usb(c, on, cb);
    }

    /** Stato riletto da MG4 ADB all'apertura della pagina e ogni 3 s mentre è aperta. */
    private void adbRefresh(Context c) {
        if (!isAttachedToWindow() && adbState != null) return;
        com.mg4.launcher.svc.AdbClient.stato(c, (b, err) -> {
            boolean changed = b == null ? adbState != null || !String.valueOf(err).equals(String.valueOf(adbErr))
                    : adbState == null || b.getBoolean("usb") != adbState.getBoolean("usb") || b.getBoolean("wifi") != adbState.getBoolean("wifi")
                    || !String.valueOf(com.mg4.launcher.svc.AdbClient.address(b)).equals(String.valueOf(com.mg4.launcher.svc.AdbClient.address(adbState)));
            if (b != null) adbState = b;
            adbErr = err;
            if (!isAttachedToWindow()) return;
            if (changed && !com.mg4.launcher.svc.AdbClient.busy()) reshow();
            main.removeCallbacks(adbTick);
            if (curKey == SEC_SYSTEM) main.postDelayed(adbTick, 3000);
        });
    }

    private final Runnable adbTick = () -> adbRefresh(getContext());

    private void reshow() {
        showSection(section);
    }

    /** Log impostazioni.apri: solo quando si apre una sezione o un sottomenu, mai a ogni disegno. */
    private void logOpen(int sec, int which) {
        heatReread = false;
        String[] secs = {"Auto", "Guida", "Home", "Barra in basso", "Ricarica", "Media e navigazione", "Gesti", "Aspetto e lingua", "Suoni", "Sistema"};
        String[] subs = {"", " › Altre opzioni di avvio", " › Prove e diagnostica", " › Diagnostica servizi auto", " › profilo"};
        com.mg4.launcher.svc.Diag.put("impostazioni.apri", secs[Math.max(0, Math.min(secs.length - 1, sec))]
                + subs[Math.max(0, Math.min(subs.length - 1, which))]);
    }

    private void buildDiag(Context c) {
        ScrollView ds = new ScrollView(c);
        ds.setBackground(Ui.round(t.chip, dp(22)));
        diagText = Ui.text(c, "", 14, t.sub, Typeface.MONOSPACE);
        diagText.setPadding(dp(22), dp(18), dp(22), dp(18));
        diagText.setTextIsSelectable(true);
        diagText.setLineSpacing(0, 1.15f);
        ds.addView(diagText);
        content.addView(ds, Ui.margins(Ui.lpWeight(-1, 0, 1), 0, dp(24), 0, 0));
    }

    /** Salva il log completo (in background) e mostra dove è finito. */
    /** Conferma e disinstallazione del launcher; se non riesce lo si dice. */
    private void askUninstall() {
        Confirm.show(this, t, L.s(R.string.uninstall_title), L.s(R.string.uninstall_confirm),
                L.s(R.string.btn_cancel), L.s(R.string.btn_uninstall),
                () -> com.mg4.launcher.svc.SelfUninstall.run(getContext(), why -> post(() ->
                        Confirm.show(this, t, L.s(R.string.uninstall_title), L.f(R.string.uninstall_failed, why),
                                L.s(R.string.btn_cancel), "OK", () -> { }))));
    }

    /** Riga della pagina visibile adesso: la diagnostica aggiorna sempre quella, anche se la pagina si è ricostruita. */
    private static java.lang.ref.WeakReference<TextView> deepSubRef = new java.lang.ref.WeakReference<>(null);
    private static java.lang.ref.WeakReference<View> deepButtonRef = new java.lang.ref.WeakReference<>(null);
    /** Ultimo stato della diagnostica, per quando la pagina si ricostruisce mentre è in corso. */
    private static String deepStatus;

    /** 1.0.7: Diagnostica completa. Solo letture; alla fine il rapporto parte da solo (o resta in coda senza rete). */
    private void startDeepCheck() {
        if (com.mg4.launcher.svc.DeepCheck.running()) return;
        deepButtonEnabled(false);
        Context app = getContext().getApplicationContext();
        com.mg4.launcher.svc.DeepCheck.run(app, new com.mg4.launcher.svc.DeepCheck.Listener() {
            @Override
            public void step(int done, int total, String name) {
                deepStatus = L.f(R.string.deep_running, done + 1, total);
                TextView sub = deepSubRef.get();
                if (sub != null) sub.setText(deepStatus);
            }

            @Override
            public void done(int result) {
                int msg = result == com.mg4.launcher.svc.DeepCheck.NOT_SENT ? R.string.deep_not_sent
                        : result == LogUploader.ICON_SENT ? R.string.deep_sent
                        : result == LogUploader.ICON_QUEUED || result == LogUploader.ICON_RETRY ? R.string.deep_queued
                        : result == LogUploader.ICON_NOT_CONFIGURED ? R.string.deep_no_logs : R.string.deep_failed;
                deepStatus = L.s(msg);
                TextView sub = deepSubRef.get();
                if (sub != null) sub.setText(deepStatus);
                deepButtonEnabled(true);
                android.widget.Toast.makeText(app, deepStatus, android.widget.Toast.LENGTH_LONG).show();
            }

            @Override
            public void askSend(java.util.function.Consumer<Boolean> answer) {
                // 1.0.8 (punto 17): "Invio log" spento → si chiede se inviare questo rapporto
                if (!isAttachedToWindow()) {
                    answer.accept(false);
                    return;
                }
                Confirm.show2(SettingsView.this, t, L.s(R.string.deep_ask_title), L.s(R.string.deep_ask_msg),
                        L.s(R.string.deep_ask_no), () -> answer.accept(false), L.s(R.string.deep_ask_yes), () -> answer.accept(true));
            }
        }, "a mano", !LogUploader.enabled(app));
    }

    private static void deepButtonEnabled(boolean on) {
        View b = deepButtonRef.get();
        if (b == null) return;
        b.setEnabled(on);
        b.setAlpha(on ? 1f : 0.5f);
    }

    private void saveLog() {
        logSaveBtn.setEnabled(false);
        logSaveBtn.setAlpha(0.5f);
        if (logSaveSub != null) logSaveSub.setText(L.s(R.string.log_saving));
        Context app = getContext().getApplicationContext();
        new Thread(() -> {
            Diag.Saved r = Diag.saveLog(app);
            main.post(() -> {
                if (logSaveBtn != null) {
                    logSaveBtn.setEnabled(true);
                    logSaveBtn.setAlpha(1f);
                }
                if (logSaveSub == null) return;
                if (r.paths.isEmpty()) {
                    logSaveSub.setText(L.s(R.string.log_failed));
                    return;
                }
                StringBuilder sb = new StringBuilder(L.s(r.onUsb ? R.string.log_saved_usb : R.string.log_saved)).append(' ');
                sb.append(r.paths.get(0));
                if (!r.onUsb) sb.append('\n').append(L.s(R.string.log_usb_hint));
                logSaveSub.setSingleLine(false);
                logSaveSub.setText(sb.toString());
            });
        }, "mg4-log").start();
    }

    // =========================================================================================
    // Elementi grafici
    // =========================================================================================

    private int dp(float v) {
        return Ui.dp(getContext(), v);
    }

    private int tp(float v) {
        return Ui.tp(getContext(), v);
    }

    private LinearLayout.LayoutParams top(int m) {
        return Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(m), 0, 0);
    }

    private LinearLayout.LayoutParams topFull(int m) {
        return Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, dp(m), 0, 0);
    }

    private TextView label(Context c, String s) {
        TextView tv = Ui.text(c, s.toUpperCase(L.locale()), 15, t.sub, Ui.MEDIUM);
        tv.setLetterSpacing(0.08f);
        return tv;
    }

    private LinearLayout card(Context c) {
        LinearLayout l = Ui.column(c);
        l.setBackground(Ui.round(t.chip, dp(22)));
        l.setClipToOutline(true);
        return l;
    }

    /** Riga grande: titolo + spiegazione a sinistra, comando a destra; separatore sotto se non è l'ultima. */
    /** Vista vuota a larghezza zero, per le righe solo informative (senza misure prendeva tutta la riga). */
    private static View spacer0(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 0));
        return v;
    }

    private LinearLayout row(Context c, String title, String sub, View right, boolean last) {
        // 1.4.2 (punto 2): titolo o spiegazione null (la riga del tema delle feste passava null) facevano chiudere il
        // launcher aprendo «Aspetto e lingua»
        if (title == null) title = "";
        if (sub == null) sub = "";
        LinearLayout r = Ui.row(c);
        r.setMinimumHeight(tp(96));
        r.setPadding(dp(28), dp(14), dp(28), dp(14));
        if (!last) {
            GradientDrawable line = new GradientDrawable();
            line.setColor(t.chip);
            r.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                    new android.graphics.drawable.ColorDrawable(t.track), line}) {{
                setLayerInset(1, 0, 0, 0, dp(1));
            }});
        }
        LinearLayout tx = Ui.column(c);
        tx.addView(Ui.text(c, title, 24, t.text, Ui.REGULAR));
        TextView st = Ui.text(c, sub, 17, t.sub, Ui.REGULAR);
        tx.addView(st, Ui.margins(new LinearLayout.LayoutParams(-2, -2), 0, dp(6), 0, 0));
        if (sub.isEmpty()) st.setVisibility(GONE);
        r.addView(tx, Ui.margins(Ui.lpWeight(0, -2, 1), 0, 0, dp(20), 0));
        if (right != null) r.addView(right);   // 1.1.0: riga solo di spiegazione (tema automatico)
        return r;
    }

    /** Pulsante secondario di una riga (sfondo pannello sulla scheda). */
    private TextView button(Context c, String text, View.OnClickListener l) {
        TextView b = Ui.text(c, text, Ui.ts(20), t.text, Ui.MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setPadding(tp(26), 0, tp(26), 0);
        b.setMinHeight(tp(60));
        b.setBackground(Ui.pressable(c, t.panel, 16 * Ui.K, t));
        b.setClickable(true);
        b.setOnClickListener(l);
        b.setLayoutParams(Ui.lp(-2, tp(60)));
        return b;
    }

    /** Scelta a pulsanti (tema, dimensione, lingua, guida): selezionata = colori invertiti. */
    private TextView choice(Context c, String text, boolean on, View.OnClickListener l) {
        TextView b = Ui.text(c, text, Ui.ts(20), on ? t.panel : t.text, Ui.MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setPadding(tp(26), 0, tp(26), 0);
        b.setSingleLine(true);
        b.setBackground(on ? Ui.round(t.text, tp(16)) : Ui.pressable(c, t.chip, 16 * Ui.K, t));
        b.setClickable(true);
        b.setOnClickListener(l);
        b.setLayoutParams(new ViewGroup.LayoutParams(-2, tp(60)));
        return b;
    }

    /** Miniatura di un cerchio: cerchio con la gomma intorno, bordo come i colori se è quello scelto. */
    private View wheelThumb(Context c, int idx, boolean selected, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xFF1B1B1C);   // gomma
        g.setStroke(dp(selected ? 4 : 1), selected ? t.text : t.track);
        f.setBackground(g);
        android.widget.ImageView iv = new android.widget.ImageView(c);
        iv.setImageResource(Prefs.WHEEL_RES[idx]);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        int pad = tp(13);
        f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        ((FrameLayout.LayoutParams) iv.getLayoutParams()).setMargins(pad, pad, pad, pad);
        f.setContentDescription(L.s(Prefs.WHEEL_NAMES[idx]));
        f.setClickable(true);
        f.setOnClickListener(l);
        return f;
    }

    private View swatch(Context c, int color, boolean selected, String desc, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        g.setStroke(dp(selected ? 4 : 1), selected ? t.text : t.track);
        f.setBackground(g);
        f.setContentDescription(desc);
        f.setClickable(true);
        f.setOnClickListener(l);
        return f;
    }

    private interface OnToggle {
        void changed(boolean on);
    }

    private interface OnOrder {
        void saved(java.util.List<String> visible);
    }

    /**
     * 1.3.0 (punto 6, issue #37): elenco con un interruttore per voce e l'ordine trascinabile dalla maniglia "≡" a
     * sinistra. order = tutte le voci da mostrare (già filtrate su quelle che l'auto ha), on = quelle accese, max =
     * quante se ne possono accendere. A ogni cambio si salvano le voci accese nell'ordine dell'elenco.
     */
    private LinearLayout orderList(Context c, java.util.List<String> order, java.util.Map<String, String> names,
                                   java.util.Set<String> on, int max, OnOrder cb) {
        LinearLayout box = Ui.column(c);
        Runnable save = () -> {
            java.util.List<String> out = new java.util.ArrayList<>();
            for (int i = 0; i < box.getChildCount(); i++) {
                Object id = box.getChildAt(i).getTag();
                if (id instanceof String && on.contains(id)) out.add((String) id);
            }
            cb.saved(out);
        };
        for (int k = 0; k < order.size(); k++) {
            String id = order.get(k);
            LinearLayout r = Ui.row(c);
            r.setTag(id);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(tp(84));
            r.setPadding(dp(10), dp(6), dp(28), dp(6));
            r.setBackground(Ui.round(t.chip, 0));
            TextView handle = Ui.text(c, "≡", 34, t.sub, Ui.REGULAR);
            handle.setGravity(Gravity.CENTER);
            handle.setContentDescription(L.s(R.string.order_drag));
            r.addView(handle, Ui.lp(tp(64), tp(64)));
            TextView nm = Ui.text(c, names.get(id), 22, t.text, Ui.REGULAR);
            r.addView(nm, Ui.margins(Ui.lpWeight(0, -2, 1), dp(8), 0, dp(16), 0));
            Toggle[] tg = new Toggle[1];
            tg[0] = toggle(c, on.contains(id), v -> {
                if (v && on.size() >= max) {
                    tg[0].force(false);
                    android.widget.Toast.makeText(getContext(), L.f(R.string.order_max, max), android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                if (v) on.add(id);
                else on.remove(id);
                save.run();
            });
            r.addView(tg[0]);
            handle.setOnTouchListener(dragger(box, r, save));
            box.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
        return box;
    }

    /**
     * Trascinamento di una riga dell'elenco: la riga segue il dito, le altre si spostano per farle posto; lasciando la
     * riga va al suo nuovo posto (le viste si spostano solo a gesto finito, così il tocco non si interrompe).
     */
    private View.OnTouchListener dragger(LinearLayout box, View row, Runnable save) {
        final float[] down = {0};
        final int[] start = {0}, target = {0};
        return (v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawY();
                    start[0] = box.indexOfChild(row);
                    target[0] = start[0];
                    row.setElevation(dp(8));
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float dy = e.getRawY() - down[0];
                    int h = Math.max(1, row.getHeight());
                    row.setTranslationY(dy);
                    target[0] = Math.max(0, Math.min(box.getChildCount() - 1, start[0] + Math.round(dy / h)));
                    for (int i = 0; i < box.getChildCount(); i++) {
                        View o = box.getChildAt(i);
                        if (o == row) continue;
                        float shift = start[0] < i && i <= target[0] ? -h : target[0] <= i && i < start[0] ? h : 0;
                        o.setTranslationY(shift);
                    }
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL: {
                    for (int i = 0; i < box.getChildCount(); i++) box.getChildAt(i).setTranslationY(0);
                    row.setElevation(0);
                    int to = target[0], from = start[0];
                    if (to != from) box.post(() -> {
                        box.removeView(row);
                        box.addView(row, to);
                        save.run();
                    });
                    return true;
                }
                default:
                    return true;
            }
        };
    }

    private Toggle toggle(Context c, boolean on, OnToggle l) {
        Toggle tg = new Toggle(c, on, l);
        tg.setLayoutParams(Ui.lp(tp(76), tp(44)));
        return tg;
    }

    /** Interruttore disegnato con i colori del tema (acceso = colore testo, spento = binario). */
    private final class Toggle extends View {
        private boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Toggle(Context c, boolean on, OnToggle l) {
            super(c);
            this.on = on;
            setClickable(true);
            setOnClickListener(v -> {
                this.on = !this.on;
                invalidate();
                l.changed(this.on);
            });
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.4f);
        }

        /** 1.3.0: rimette l'interruttore senza chiamare l'ascoltatore (scelta rifiutata). */
        void force(boolean v) {
            on = v;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), pad = h * 4f / 44f, d = h - 2 * pad;
            r.set(0, 0, w, h);
            p.setColor(on ? t.text : t.track);
            cv.drawRoundRect(r, h / 2, h / 2, p);
            p.setColor(on ? t.panel : t.sub);
            float cx = on ? w - pad - d / 2 : pad + d / 2;
            cv.drawCircle(cx, h / 2, d / 2, p);
        }
    }

    /** Riga di pulsanti che va a capo quando non c'è spazio (lingue, guida a dimensioni grandi). */
    private final class Flow extends ViewGroup {
        private final int gap = dp(12);

        Flow(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int max = MeasureSpec.getSize(ws);
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                v.measure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(v.getLayoutParams().height, MeasureSpec.EXACTLY));
                if (x > 0 && x + v.getMeasuredWidth() > max) {
                    x = 0;
                    y += lineH + gap;
                    lineH = 0;
                }
                x += v.getMeasuredWidth() + gap;
                lineH = Math.max(lineH, v.getMeasuredHeight());
            }
            setMeasuredDimension(max, y + lineH);
        }

        @Override
        protected void onLayout(boolean changed, int l, int tt, int rr, int b) {
            int max = rr - l, x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                if (x > 0 && x + w > max) {
                    x = 0;
                    y += lineH + gap;
                    lineH = 0;
                }
                int left = rhd ? max - x - w : x;   // con la guida a destra le scelte partono da destra
                v.layout(left, y, left + w, y + h);
                x += w + gap;
                lineH = Math.max(lineH, h);
            }
        }
    }

    // =========================================================================================
    // Aggiornamento continuo (stato log e diagnostica)
    // =========================================================================================

    private String logUploadText() {
        Context c = getContext();
        if (!LogUploader.configured()) return L.s(R.string.log_upload_nokey);
        if (!host.logs().enabled()) return L.s(R.string.log_upload_off);
        String st = LogUploader.status();
        if (st.startsWith("ok ")) return L.f(R.string.log_upload_last, st.substring(3));
        if (st.startsWith("errore ")) return L.f(R.string.log_upload_error, st.substring(7));
        return L.s(R.string.log_upload_never);
    }

    private final Runnable refreshTick = new Runnable() {
        @Override
        public void run() {
            main.removeCallbacks(this);
            if (diagText == null && logUploadSub == null) return;
            if (diagText != null) {
                String d = Diag.dump();
                diagText.setText(d.isEmpty() ? L.s(R.string.diag_waiting) : d);
            }
            if (logUploadSub != null) {
                logUploadSub.setVisibility(VISIBLE);
                logUploadSub.setText(logUploadText());
            }
            if (isAttachedToWindow()) main.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshTick.run();
        com.mg4.launcher.svc.LogoPacks.get(getContext()).addListener(logoListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        main.removeCallbacks(refreshTick);
        // posizione al momento della chiusura: se le impostazioni si ricreano subito (tema, dimensione) si riparte da qui
        if (curScroll != null) {
            keptSection = curKey;
            keptY = curScroll.getScrollY();
            keptAt = SystemClock.uptimeMillis();
        }
        host.updater().setListener(null);
        com.mg4.launcher.svc.LogoPacks.get(getContext()).removeListener(logoListener);
        main.removeCallbacks(adbTick);   // 1.3.9
        com.mg4.launcher.svc.AdbClient.release(getContext());
    }
}
