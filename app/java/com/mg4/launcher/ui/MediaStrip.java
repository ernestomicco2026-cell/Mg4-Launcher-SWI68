// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mg4.launcher.L;
import com.mg4.launcher.R;

/**
 * 1.4.1 (punto 1, «riquadro B»): striscia della musica sotto la mappa di CarPlay / Android Auto nel riquadro mappe.
 * Copertina o logo della sorgente, titolo e riga sotto (stazione/frequenza o artista), indietro / play-pausa / avanti,
 * l'interruttore Mappa/Media e (con «Tocco nel riquadro: comanda l'app») il pulsante «a tutto schermo». Le misure si
 * adattano all'altezza che resta sotto la mappa (circa 135 px con CarPlay, 87 con Android Auto sulla SWI68). I tocchi
 * qui comandano la musica, mai la proiezione.
 */
public final class MediaStrip extends FrameLayout {

    public interface Actions {
        void prev();

        void playPause();

        void next();

        void showMedia();

        void showChart();

        void openFull();
    }

    private final Theme t;
    private final LinearLayout row;
    private final FrameLayout art;
    private final ImageView artImg;
    private final LinearLayout info;
    private final TextView title, sub, tabMap, tabMedia;
    private final FrameLayout prev, play, next, full;
    private final ImageView playIcon;
    private final LinearLayout tabs;
    private int sizedFor = -1;

    public MediaStrip(Context c, Theme t, boolean fullButton, Actions a) {
        super(c);
        this.t = t;
        setBackgroundColor(t.panel);
        setContentDescription(L.s(R.string.tab_media));
        row = Ui.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        addView(row, new LayoutParams(-1, -1));

        art = new FrameLayout(c);
        art.setBackground(Ui.round(t.chip, Ui.dp(c, 16)));
        art.setClipToOutline(true);
        artImg = new ImageView(c);
        artImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.addView(artImg, new LayoutParams(-1, -1));
        row.addView(art, new LinearLayout.LayoutParams(1, 1));

        info = Ui.column(c);
        title = Ui.oneLine(Ui.text(c, "", 30, t.text, Ui.MEDIUM));
        sub = Ui.oneLine(Ui.text(c, "", 19, t.sub, Ui.REGULAR));
        info.addView(title, new LinearLayout.LayoutParams(-1, -2));
        info.addView(sub, Ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, Ui.dp(c, 2), 0, 0));
        row.addView(info, Ui.lpWeight(0, -2, 1));

        prev = Ui.iconButton(c, t, R.drawable.ic_prev, t.text, t.chip, 60, 26, 30, L.s(R.string.previous), v -> a.prev());
        play = Ui.iconButton(c, t, R.drawable.ic_pause, t.panel, t.text, 64, 30, 32, L.s(R.string.play_pause), v -> a.playPause());
        playIcon = (ImageView) play.getChildAt(0);
        next = Ui.iconButton(c, t, R.drawable.ic_next, t.text, t.chip, 60, 26, 30, L.s(R.string.next), v -> a.next());
        row.addView(prev);
        row.addView(play);
        row.addView(next);

        // interruttore Mappa/Media come quello della home (Mappa scelta)
        tabs = Ui.row(c);
        tabs.setBackground(Ui.round(t.overlay, Ui.dp(c, 16)));
        int p6 = Ui.dp(c, 6);
        tabs.setPadding(p6, p6, p6, p6);
        tabMap = tab(c, L.s(R.string.tab_map), true);
        tabMedia = tab(c, L.s(R.string.tab_media), false);
        tabMedia.setOnClickListener(v -> a.showMedia());
        tabs.addView(tabMap);
        tabs.addView(tabMedia, Ui.margins(new LinearLayout.LayoutParams(-2, -1), Ui.dp(c, 4), 0, 0, 0));
        TextView tabChart = tab(c, L.s(R.string.cl_consumption), false);
        tabChart.setOnClickListener(v -> a.showChart());
        tabs.addView(tabChart, Ui.margins(new LinearLayout.LayoutParams(-2, -1), Ui.dp(c, 4), 0, 0, 0));
        row.addView(tabs, new LinearLayout.LayoutParams(-2, 1));

        full = Ui.iconButton(c, t, R.drawable.ic_open, t.text, t.overlay, 52, 24, 14, L.s(R.string.pip_full), v -> a.openFull());
        full.setVisibility(fullButton ? VISIBLE : GONE);
        row.addView(full);
    }

    private TextView tab(Context c, String label, boolean on) {
        TextView tv = Ui.text(c, label, 18, on ? t.panel : t.sub, Ui.MEDIUM);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(Ui.dp(c, 18), 0, Ui.dp(c, 18), 0);
        tv.setBackground(on ? Ui.round(t.text, Ui.dp(c, 12)) : Ui.pressable(c, 0, 12, t));
        tv.setClickable(true);
        return tv;
    }

    /** Contenuto: titolo, riga sotto, copertina/logo (null = icona della sorgente), play o pausa. */
    public void set(String titleText, String subText, Bitmap cover, int iconRes, boolean playing) {
        title.setText(titleText == null ? "" : titleText);
        sub.setText(subText == null ? "" : subText);
        sub.setVisibility(subText == null || subText.isEmpty() || sizedFor > 0 && sizedFor < Ui.dp(getContext(), 80) ? GONE : VISIBLE);
        if (cover != null) {
            artImg.clearColorFilter();
            artImg.setPadding(0, 0, 0, 0);
            artImg.setImageBitmap(cover);
        } else {
            int pad = Math.max(0, art.getLayoutParams().width / 4);
            artImg.setPadding(pad, pad, pad, pad);
            artImg.setColorFilter(t.sub, android.graphics.PorterDuff.Mode.SRC_IN);
            artImg.setImageResource(iconRes);
        }
        playIcon.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (h > 0 && h != sizedFor) post(() -> fit(h));
    }

    /** Misure secondo l'altezza: copertina e pulsanti al massimo 96 / 64 px, margini proporzionati. */
    void fit(int h) {
        sizedFor = h;
        Context c = getContext();
        int pad = Math.max(Ui.dp(c, 6), Math.min(Ui.dp(c, 20), h / 7));
        int side = Ui.dp(c, 28);
        row.setPadding(side, pad, Ui.dp(c, 20), pad);
        int inner = Math.max(1, h - 2 * pad);
        int artS = Math.min(Ui.dp(c, 96), inner);
        boolean showArt = artS >= Ui.dp(c, 44);
        art.setVisibility(showArt ? VISIBLE : GONE);
        size(art, artS, artS, 0, 0);
        size(info, 0, -2, showArt ? Ui.dp(c, 20) : 0, 0);
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.min(Ui.dp(c, 30), Math.max(Ui.dp(c, 18), inner * 0.34f)));
        sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.min(Ui.dp(c, 19), Math.max(Ui.dp(c, 14), inner * 0.21f)));
        sub.setVisibility(h < Ui.dp(c, 80) || sub.getText().length() == 0 ? GONE : VISIBLE);
        int btn = Math.min(Ui.dp(c, 60), inner), pl = Math.min(Ui.dp(c, 64), inner);
        size(prev, btn, btn, Ui.dp(c, 12), 0);
        size(play, pl, pl, Ui.dp(c, 14), 0);
        size(next, btn, btn, Ui.dp(c, 14), 0);
        size(tabs, -2, Math.min(Ui.dp(c, 60), inner), Ui.dp(c, 40), 0);
        size(full, Math.min(Ui.dp(c, 52), inner), Math.min(Ui.dp(c, 52), inner), Ui.dp(c, 12), 0);
        requestLayout();
    }

    private static void size(View v, int w, int h, int left, int right) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.width = w;
        lp.height = h;
        lp.leftMargin = left;
        lp.rightMargin = right;
        if (w == 0) lp.weight = 1;
        v.setLayoutParams(lp);
    }

    /** Per le prove: altezza per cui sono state calcolate le misure. */
    int sizedFor() {
        return sizedFor;
    }
}
