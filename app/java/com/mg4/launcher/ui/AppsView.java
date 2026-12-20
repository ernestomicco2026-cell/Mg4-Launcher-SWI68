// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.R;
import com.mg4.launcher.apps.AppCatalog;
import com.mg4.launcher.apps.IconStyler;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Griglia di tutte le app: sezione "Auto" (icone disegnate) e "Installate da te" (icone ridisegnate in automatico). */
public final class AppsView extends LinearLayout {
    private static final int COLUMNS = 9;

    public interface Host {
        void closeApps();

        void openSettings();

        String navPackageHint();

        /** Contenitore per le finestre di conferma (1.0.4). */
        FrameLayout overlayRoot();
    }

    private final Theme t;
    private final AppCatalog catalog;
    private final Host host;
    private final Prefs prefs;
    private final float k;   // scala della schermata App (dimensioneApp)
    private final LinearLayout content;
    private final TextView editBtn;
    private boolean editing;
    private final Handler main = new Handler(Looper.getMainLooper());

    public AppsView(Context c, Theme t, AppCatalog catalog, Prefs prefs, Host host) {
        super(c);
        this.t = t;
        this.catalog = catalog;
        this.host = host;
        this.prefs = prefs;
        this.k = prefs.appsScaleFactor();
        setOrientation(VERTICAL);
        setBackgroundColor(t.bg);
        int pad = dp(20);
        setPadding(pad, pad, pad, pad);

        LinearLayout head = Ui.row(c);
        head.setPadding(dp(8), dp(4), dp(8), dp(4));
        // si torna alla home scorrendo verso destra (o con il tasto Home)
        head.addView(Ui.text(c, L.s(R.string.apps_title), 32, t.text, Ui.MEDIUM), Ui.margins(Ui.lp(-2, -2), dp(12), 0, 0, 0));
        head.addView(Ui.spacer(c));
        editBtn = Ui.text(c, L.s(R.string.edit), 19, t.text, Ui.MEDIUM);
        editBtn.setGravity(Gravity.CENTER);
        editBtn.setPadding(dp(26), 0, dp(26), 0);
        editBtn.setClickable(true);
        editBtn.setContentDescription(L.s(R.string.edit_desc));
        editBtn.setOnClickListener(v -> setEditing(!editing));
        head.addView(editBtn, Ui.margins(Ui.lp(-2, dp(60)), 0, 0, dp(12), 0));
        // 2.0.1 (regola comune «X e ingranaggio»): TASTO GRANDE (riquadro 72, angoli 22, ic_gear 40 colore sub), stessa posizione
        FrameLayout gearBtn = Ui.bigButton(c, t, R.drawable.ic_gear, L.s(R.string.settings_desc), v -> host.openSettings());
        head.addView(gearBtn);
        com.mg4.launcher.svc.Verifiche.tasto("elenco app", gearBtn);
        addView(head);

        ScrollView sv = new ScrollView(c);
        sv.setBackground(Ui.round(t.panel, dp(24)));
        sv.setClipToOutline(true);
        sv.setVerticalScrollBarEnabled(false);
        content = Ui.column(c);
        content.setPadding(dp(32), dp(20), dp(32), dp(24));
        sv.addView(content, new FrameLayout.LayoutParams(-1, -2));
        addView(sv, Ui.margins(Ui.lpWeight(-1, 0, 1), 0, dp(16), 0, 0));
        setEditing(false);
    }

    private void setEditing(boolean on) {
        editing = on;
        editBtn.setText(L.s(on ? R.string.done : R.string.edit));
        editBtn.setTextColor(on ? t.onAccent : t.text);
        editBtn.setBackground(Ui.pressable(getContext(), on ? t.accent : t.panel, 30, t));
        reload();
    }

    private static String key(AppCatalog.App a) {
        return a.packageName + "/" + (a.component != null ? a.component.getClassName() : "");
    }

    private int dp(float v) {
        return Ui.dp(getContext(), v);
    }

    /** Ricarica l'elenco (chiamato anche quando si installa o si rimuove un'app). */
    public void reload() {
        Context c = getContext();
        content.removeAllViews();
        Set<String> hidden = prefs.hiddenApps();
        String note = editing ? L.s(R.string.edit_note) : null;
        // 0.9.5: anche le app dell'auto si possono nascondere in Modifica (stesso elenco delle app nascoste)
        List<AppCatalog.App> car = new ArrayList<>();
        for (AppCatalog.App a : catalog.carApps(host.navPackageHint())) {
            if (editing || !hidden.contains(key(a))) car.add(a);
        }
        if (!car.isEmpty()) {
            content.addView(section(c, L.s(R.string.section_car), note));
            addGrid(c, car, hidden);
        }
        List<AppCatalog.App> all = catalog.userApps();
        List<AppCatalog.App> mine = new ArrayList<>();
        for (AppCatalog.App a : all) {
            if (editing || !hidden.contains(key(a))) mine.add(a);
        }
        content.addView(section(c, L.s(R.string.section_mine), note), Ui.margins(new LayoutParams(-1, -2), car.isEmpty() ? 0 : dp(10), 0, 0, 0));
        if (!mine.isEmpty()) addGrid(c, mine, hidden);
    }

    private View section(Context c, String title, String note) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.BOTTOM);
        TextView tv = Ui.text(c, title, 15, t.sub, Ui.MEDIUM);
        tv.setLetterSpacing(0.07f);
        r.addView(tv);
        if (note != null) r.addView(Ui.text(c, note, 14, t.sub, Ui.REGULAR), Ui.margins(Ui.lp(-2, -2), dp(12), 0, 0, 0));
        r.setPadding(0, 0, 0, dp(6));
        return r;
    }

    /** editable: elenco delle app nascoste; in modalità Modifica ogni app (dell'auto o installata) si può nascondere. */
    private void addGrid(Context c, List<AppCatalog.App> apps, Set<String> editable) {
        LinearLayout row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % COLUMNS == 0) {
                row = Ui.row(c);
                content.addView(row, new LayoutParams(-1, dp(124 * k)));
            }
            row.addView(tile(c, apps.get(i), editable), Ui.lpWeight(0, -1, 1));
        }
        if (row != null) {
            for (int k = apps.size() % COLUMNS; k != 0 && k < COLUMNS; k++) row.addView(new View(c), Ui.lpWeight(0, -1, 1));
        }
    }

    /** App della telecamera 360: quella originale e MG4 360 (com.mg4.* con "360" nel nome o nell'etichetta). */
    private static boolean is360(AppCatalog.App app) {
        String p = app.packageName == null ? "" : app.packageName;
        if (Cam360.ORIG_PKG.equals(p)) return true;
        return p.startsWith("com.mg4.") && (p.contains("360") || String.valueOf(app.label).contains("360"));
    }

    private void askUninstall(AppCatalog.App app) {
        FrameLayout root = host.overlayRoot();
        if (root == null) return;
        String name = String.valueOf(app.label);
        Confirm.show(root, t, L.s(R.string.app_uninstall), L.f(R.string.app_uninstall_q, name), L.s(R.string.btn_cancel),
                L.s(R.string.app_uninstall), () -> com.mg4.launcher.svc.AppUninstall.uninstall(getContext(), app.packageName, ok -> {
                    android.widget.Toast.makeText(getContext(), ok ? L.f(R.string.app_uninstall_done, name)
                            : L.f(R.string.app_uninstall_failed, name), android.widget.Toast.LENGTH_LONG).show();
                    if (ok) reload();
                }));
    }

    private View tile(Context c, AppCatalog.App app, Set<String> editable) {
        LinearLayout col = Ui.column(c);
        col.setGravity(Gravity.CENTER);
        col.setBackground(Ui.pressable(c, 0, 20, t));
        col.setClickable(true);
        col.setContentDescription(app.label);
        boolean edit = editing && editable != null;
        boolean isHidden = edit && editable.contains(key(app));
        if (edit) {
            col.setOnClickListener(v -> {
                prefs.setAppHidden(key(app), !isHidden);
                reload();
            });
        } else if (editing) {
            col.setAlpha(0.3f);   // le app dell'auto restano sempre
            col.setClickable(false);
        } else {
            col.setOnClickListener(v -> {
                // 1.3.3 (blocco 3): anche dall'elenco delle app la Radio dell'auto apre MG4 Radio quando è attiva
                if (com.mg4.launcher.svc.RadioApp.ORIG_PKG.equals(app.packageName)) {
                    com.mg4.launcher.svc.RadioApp.open(getContext(), () -> catalog.launch(app));
                    host.closeApps();
                    return;
                }
                if (catalog.launch(app)) host.closeApps();
            });
            // 1.0.4 (issue #26): pressione lunga → Disinstalla, solo per le app installate dall'utente
            if (com.mg4.launcher.svc.AppUninstall.allowed(c, app.packageName)) {
                col.setOnLongClickListener(v -> {
                    askUninstall(app);
                    return true;
                });
            }
        }

        FrameLayout box = new FrameLayout(c);
        int boxBg = t.chip;
        int fg = t.text;
        box.setBackground(Ui.round(boxBg, dp(22 * k)));
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (is360(app)) {
            // 1.0.2 (issue #23): telecamera 360 = scritta "360°" grande, nello stile delle altre icone (Video USB resta play)
            TextView tx = Ui.text(c, "360°", 26 * k, fg, Ui.MEDIUM);
            tx.setGravity(Gravity.CENTER);
            tx.setLetterSpacing(-0.03f);
            box.addView(tx, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        } else if (app.iconRes != 0) {
            iv.setImageResource(app.iconRes);
            iv.setColorFilter(fg);
            box.addView(iv, new FrameLayout.LayoutParams(dp(34 * k), dp(34 * k), Gravity.CENTER));
        } else if (com.mg4.launcher.apps.ThemedIcon.isMg4(app.packageName)) {
            // 2.0.1 (regola «Icone col tema»): app MG4 con la sua icona chiara o scura, senza ridisegnarla né riquadro
            box.setBackground(null);
            box.addView(iv, new FrameLayout.LayoutParams(dp(72 * k), dp(72 * k), Gravity.CENTER));
            com.mg4.launcher.apps.ThemedIcon.Pick pick = com.mg4.launcher.apps.ThemedIcon.pick(c, app.packageName, app.component, t.day);
            if (pick != null) iv.setImageDrawable(pick.icon);
            else iv.setImageDrawable(catalog.originalIcon(app));
        } else {
            box.addView(iv, new FrameLayout.LayoutParams(dp(40 * k), dp(40 * k), Gravity.CENTER));
            // icona ridisegnata in background (può richiedere qualche millisecondo per app)
            new Thread(() -> {
                Drawable d = catalog.originalIcon(app);
                Bitmap b = IconStyler.style(app.packageName + "/" + app.label, d, fg);
                boolean glyph = IconStyler.isGlyph(b);
                main.post(() -> {
                    iv.setImageBitmap(b);
                    if (!glyph) {
                        box.setBackground(null);
                        iv.setLayoutParams(new FrameLayout.LayoutParams(dp(72 * k), dp(72 * k), Gravity.CENTER));
                    }
                });
            }, "mg4-icon").start();
        }
        if (edit) {
            // segno in alto a destra: ✓ visibile, × nascosta
            FrameLayout badge = new FrameLayout(c);
            badge.setBackground(Ui.round(isHidden ? t.track : t.accent, dp(14)));
            ImageView bi = Ui.icon(c, isHidden ? R.drawable.ic_close : R.drawable.ic_check, isHidden ? t.text : t.onAccent, 18);
            badge.addView(bi, new FrameLayout.LayoutParams(dp(18 * k), dp(18 * k), Gravity.CENTER));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(28 * k), dp(28 * k), Gravity.TOP | Gravity.END);
            FrameLayout wrap = new FrameLayout(c);
            wrap.addView(box, new FrameLayout.LayoutParams(dp(72 * k), dp(72 * k), Gravity.CENTER));
            wrap.addView(badge, blp);
            if (isHidden) box.setAlpha(0.35f);
            col.addView(wrap, new LayoutParams(dp(88 * k), dp(80 * k)));
        } else {
            col.addView(box, new LayoutParams(dp(72 * k), dp(72 * k)));
        }
        TextView label = Ui.oneLine(Ui.text(c, app.label, 16 * k, isHidden ? t.sub : t.text, Ui.MEDIUM));
        label.setGravity(Gravity.CENTER);
        col.addView(label, Ui.margins(new LayoutParams(-1, -2), dp(4), dp(10), dp(4), 0));
        return col;
    }
}
