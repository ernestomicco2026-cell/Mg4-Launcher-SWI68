// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

/**
 * Pagine affiancate a scorrimento orizzontale (Home ↔ App). Il trascinamento verticale resta ai figli
 * (es. la griglia delle app che scorre in verticale).
 * <p>
 * Il dito sposta le pagine dalla posizione di partenza (senza perdere lo slop all'avvio) e può riprendere
 * l'assestamento precedente; il rilascio sceglie la pagina con {@link SwipeLogic#pagerTarget}. I livelli hardware
 * restano accesi per gesto e animazione e si costruiscono una volta sola, non a ogni rilascio.
 */
public final class Pager extends ViewGroup {
    public interface Listener {
        void onPageChanged(int page);
    }

    private final int slop;
    private final float minFling;
    private float downX, downY, downOffset;
    private boolean dragging;
    private VelocityTracker vt;
    private int page;
    private float offset;          // 0 = pagina 0, larghezza = pagina 1, ...
    private ValueAnimator anim;
    private int notified;
    private Listener listener;

    public Pager(Context c) {
        super(c);
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity() * 8f;   // 400 dp/s: un dito che scivola non cambia pagina
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public int page() {
        return page;
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).layout(i * w, 0, (i + 1) * w, b - t);
        if (w <= 0) return;
        // durante gesto o animazione un layout (es. un testo aggiornato) non deve riportare la pagina a pagina intera
        if (!dragging && anim == null) offset = page * (float) w;
        offset = SwipeLogic.clamp(offset, 0f, Math.max(0, (getChildCount() - 1) * (float) w));
        apply();
    }

    private void apply() {
        setScrollX(Math.round(offset));
    }

    private float maxOffset() {
        return Math.max(0f, (getChildCount() - 1) * (float) Math.max(1, getWidth()));
    }

    private void cancelAnim() {
        ValueAnimator a = anim;
        anim = null;
        if (a != null) a.cancel();
    }

    private void notifyPage(int p) {
        if (p != notified && listener != null) {
            notified = p;
            listener.onPageChanged(p);
        }
    }

    /** Va alla pagina indicata, con animazione. */
    public void show(int p, boolean animate) {
        p = Math.max(0, Math.min(getChildCount() - 1, p));
        page = p;
        float target = p * (float) getWidth();
        if (!animate || getWidth() == 0 || Math.abs(target - offset) < 0.5f) {
            cancelAnim();
            offset = target;
            apply();
            if (!dragging) layers(false);
            notifyPage(p);
            return;
        }
        // 1.0.2 (issue SWI69 #2): animazione più fluida. Le pagine diventano "livelli hardware" (disegnati una volta in
        // una texture e solo spostati durante lo scorrimento) e la pagina App si ricarica a fine animazione, non
        // all'inizio (prima il ricaricamento cadeva sui primi fotogrammi e dava lo scatto). Durata corta e morbida:
        // con 2 GB di RAM due texture 1920×720 sono circa 11 MB e si liberano subito dopo.
        float dist = Math.abs(target - offset);
        long dur = Math.max(180, Math.min(320, Math.round(320 * dist / Math.max(1f, getWidth()))));
        ValueAnimator a = ValueAnimator.ofFloat(offset, target);
        a.setDuration(dur);
        a.setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f));
        a.addUpdateListener(v -> {
            offset = (float) v.getAnimatedValue();
            apply();
        });
        final int newPage = p;
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationStart(android.animation.Animator animation) {
                layers(true);
            }

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (anim == a) anim = null;
                if (!dragging && anim == null) layers(false);
                // notifica anche se un trascinamento aveva interrotto l'animazione che cambiava pagina
                if (!cancelled && page == newPage) notifyPage(newPage);
            }
        });
        ValueAnimator old = anim;
        anim = a;
        if (old != null) old.cancel();
        a.start();
    }

    /** Livelli hardware sulle pagine durante animazione e trascinamento. */
    private void layers(boolean on) {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int type = on ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE;
            if (v.getLayerType() != type) {
                v.setLayerType(type, null);
                if (on) v.buildLayer();
            }
        }
    }

    private boolean startDrag(MotionEvent e) {
        float dx = e.getX() - downX, dy = e.getY() - downY;
        if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
            dragging = true;
            layers(true);
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        return false;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            if (vt != null) vt.recycle();
            vt = VelocityTracker.obtain();
        }
        if (vt != null) vt.addMovement(ev);
        boolean r = super.dispatchTouchEvent(ev);
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            if (vt != null) {
                vt.recycle();
                vt = null;
            }
        }
        return r;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downOffset = offset;
                dragging = false;
                if (anim != null) {
                    dragging = true;
                    cancelAnim();
                    layers(true);
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return dragging;
            case MotionEvent.ACTION_MOVE:
                if (dragging) return true;
                if (startDrag(e)) {
                    offset = SwipeLogic.clamp(downOffset - (e.getX() - downX), 0f, maxOffset());
                    apply();
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && !startDrag(e)) return true;
                offset = SwipeLogic.clamp(downOffset - (e.getX() - downX), 0f, maxOffset());
                apply();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    float v = 0;
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && vt != null) {
                        vt.computeCurrentVelocity(1000);
                        v = vt.getXVelocity();
                    }
                    int target = SwipeLogic.pagerTarget(offset, Math.max(1, getWidth()), getChildCount(), v, minFling);
                    show(target, true);
                }
                return true;
        }
        return true;
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }

    @Override
    public void addView(View child) {
        super.addView(child, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }
}
