// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.DoorLock;
import com.mg4.launcher.svc.SelfCheck;
import com.mg4.launcher.svc.VehicleClient;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Feedback sonoro del launcher: click dei comandi e jingle di blocco/sblocco, tutto sintetizzato
 * da {@link SoundSynth} e riprodotto con un AudioTrack statico sul canale di sistema
 * (USAGE_ASSISTANCE_SONIFICATION). Non chiede il focus audio, non cambia il volume, non avvia
 * servizi: ogni traccia vive solo per la durata del suono.
 */
public final class SoundFx {
    private static final Object LOCK = new Object();
    private static final Object AUDIO = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View, Boolean> NO_CLICK = new WeakHashMap<>();
    private static final AudioAttributes ATTR = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();

    private static Context app;
    private static Prefs prefs;
    private static View decor;
    private static ViewTreeObserver.OnGlobalLayoutListener layoutListener;
    private static Worker worker;
    private static View down;
    private static float downX, downY;
    private static long downAt, lastClickAt;
    private static boolean moved, multi, upOk, installed;

    private static final DoorLock.Listener LOCK_LISTENER = SoundFx::onDoorLock;

    private SoundFx() {}

    /** Da chiamare una volta in onCreate, dopo setContentView. */
    public static void install(final Activity activity, Prefs p) {
        synchronized (LOCK) {
            app = activity.getApplicationContext();
            prefs = p;
            decor = activity.getWindow().getDecorView();
            if (layoutListener != null) {
                decor.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
            }
            // 1.4.4 (revisione): non a ogni passata di layout (animazioni): una sola volta 300 ms dopo l'ultima. Il comando
            // toccato si zittisce comunque subito in touchBefore
            final View d = decor;
            final Runnable once = () -> suppress(d);
            layoutListener = () -> {
                d.removeCallbacks(once);
                d.postDelayed(once, 300);
            };
            decor.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
            suppress(decor);
            if (!installed) {
                DoorLock.add(LOCK_LISTENER);
                installed = true;
            }
        }
    }

    public static void release() {
        View d;
        ViewTreeObserver.OnGlobalLayoutListener ll;
        synchronized (LOCK) {
            d = decor;
            ll = layoutListener;
            decor = null;
            layoutListener = null;
            app = null;
            prefs = null;
            down = null;
            upOk = false;
            if (installed) {
                DoorLock.remove(LOCK_LISTENER);
                installed = false;
            }
            synchronized (NO_CLICK) {
                NO_CLICK.clear();
            }
        }
        if (d != null && ll != null) d.getViewTreeObserver().removeOnGlobalLayoutListener(ll);
        synchronized (AUDIO) {
            final Worker w = worker;
            worker = null;
            if (w != null) {
                w.handler.post(() -> {
                    for (AudioTrack t : new ArrayList<>(w.tracks)) stopRelease(t);
                    w.tracks.clear();
                    w.jingle = null;
                    w.handler.removeCallbacksAndMessages(null);
                    w.handler.getLooper().quitSafely();
                });
            }
        }
    }

    /** I click di sistema delle viste del launcher sono sempre spenti: il suono lo fa questo dispatcher. */
    private static void suppress(View v) {
        if (v == null) return;
        if (v.isSoundEffectsEnabled()) v.setSoundEffectsEnabled(false);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) suppress(g.getChildAt(i));
        }
    }

    /** Pulsante di prova: non deve aggiungere anche il click dei comandi. */
    public static void noClick(View v) {
        synchronized (NO_CLICK) {
            NO_CLICK.put(v, Boolean.TRUE);
        }
    }

    private static boolean isNoClick(View v) {
        synchronized (NO_CLICK) {
            return NO_CLICK.containsKey(v);
        }
    }

    /** Prima del dispatch: trova il comando sotto il dito, segue spostamenti e pressioni lunghe. */
    public static void touchBefore(Activity a, MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            View root = a.getWindow().getDecorView();
            down = clickableAt(root, ev.getRawX(), ev.getRawY());
            downX = ev.getRawX();
            downY = ev.getRawY();
            downAt = ev.getEventTime();
            moved = false;
            multi = false;
            upOk = false;
            if (down != null) down.setSoundEffectsEnabled(false);
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            multi = true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (down != null) {
                int slop = ViewConfiguration.get(a).getScaledTouchSlop();
                if (Math.hypot(ev.getRawX() - downX, ev.getRawY() - downY) > slop) moved = true;
            }
        } else if (action == MotionEvent.ACTION_UP) {
            upOk = false;
            if (down != null && !moved && !multi) {
                long dt = ev.getEventTime() - downAt;
                Rect r = new Rect();
                upOk = dt >= 0 && dt <= ViewConfiguration.getLongPressTimeout()
                        && down.isAttachedToWindow() && down.isEnabled() && down.isClickable()
                        && down.hasOnClickListeners() && !isNoClick(down)
                        && down.getGlobalVisibleRect(r) && r.contains((int) ev.getRawX(), (int) ev.getRawY());
            }
        } else if (action == MotionEvent.ACTION_CANCEL) {
            down = null;
            upOk = false;
        }
    }

    /** Dopo il dispatch: un click davvero eseguito (non uno swipe o una pressione lunga) suona. */
    public static void touchAfter(Activity a, MotionEvent ev, boolean handled) {
        if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
            boolean ok = upOk && handled;
            down = null;
            upOk = false;
            // Dopo il messaggio di click della View: così il suono segue lo stile appena scelto.
            if (ok) MAIN.post(SoundFx::playClick);
        } else if (ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            down = null;
            upOk = false;
        }
    }

    /** Il comando cliccabile più in basso sotto il punto (o null). */
    private static View clickableAt(View v, float x, float y) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View ch = g.getChildAt(i);
                if (ch.getVisibility() != View.VISIBLE) continue;
                Rect r = new Rect();
                if (!ch.getGlobalVisibleRect(r) || !r.contains((int) x, (int) y)) continue;
                View hit = clickableAt(ch, x, y);
                if (hit != null) return hit;
            }
        }
        return v.isClickable() ? v : null;
    }

    private static void playClick() {
        Prefs p = prefs;
        if (p == null || Prefs.CLICK_OFF.equals(p.clickStyle())) return;
        if (!allowed()) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastClickAt < 35) return;
        lastClickAt = now;
        play(SoundSynth.click(), false);
    }

    private static void onDoorLock(boolean locked) {
        Prefs p = prefs;
        if (p == null) return;
        String style = p.jingleStyle();
        if (Prefs.JINGLE_OFF.equals(style)) return;
        if (!allowed() || !parkedForJingle()) return;
        short[] pcm;
        if (Prefs.JINGLE_CHRISTMAS.equals(style)) pcm = locked ? SoundSynth.christmasLock() : SoundSynth.christmasUnlock();
        else pcm = locked ? SoundSynth.modernLock() : SoundSynth.modernUnlock();
        Diag.put("suoni.jingle", (locked ? "blocco" : "sblocco") + " · " + style);
        play(pcm, true);
    }

    /** Anteprima dalla schermata Impostazioni: ascolta sempre il click moderno. */
    public static void previewClick() {
        if (!allowed()) return;
        Diag.put("suoni.test", "click moderno");
        play(SoundSynth.click(), false);
    }

    /** Anteprima del jingle impostato (blocco o sblocco); spento = nessun suono. */
    public static void previewJingle(boolean locked) {
        Prefs p = prefs;
        if (p == null || Prefs.JINGLE_OFF.equals(p.jingleStyle())) return;
        if (!allowed() || !parkedForJingle()) return;
        boolean christmas = Prefs.JINGLE_CHRISTMAS.equals(p.jingleStyle());
        short[] pcm = christmas ? (locked ? SoundSynth.christmasLock() : SoundSynth.christmasUnlock())
                : (locked ? SoundSynth.modernLock() : SoundSynth.modernUnlock());
        Diag.put("suoni.test", (locked ? "blocco" : "sblocco") + " · " + p.jingleStyle());
        play(pcm, true);
    }

    private static boolean allowed() {
        Context c = app;
        if (c == null) return false;
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int mode = am.getMode();
                if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
                        || mode == AudioManager.MODE_RINGTONE) return false;
            }
            // 1.4.4 (revisione): chiamata di CarPlay/Android Auto che passa dal modulo dell'auto (modo audio normale)
            if (com.mg4.launcher.svc.SelfCheck.remoteCall()) return false;
            return true;
        } catch (Throwable e) {
            return false;   // 1.4.4 (revisione): nel dubbio silenzio
        }
    }

    /** Niente jingle in movimento o fuori dalla P: il blocco automatico in marcia non deve suonare. */
    private static boolean parkedForJingle() {
        // 1.4.4 (revisione): nel dubbio no. Servizio veicolo non collegato o stato non letto = silenzio
        try {
            VehicleClient v = SelfCheck.vehicle();
            if (v == null) return false;
            VehicleClient.State s = v.last();
            if (s == null || !s.connected) return false;
            if (!Float.isNaN(s.speedKmh) && Math.abs(s.speedKmh) >= 1.5f) return false;
            if (s.gearRaw == VehicleClient.GEAR_P) return true;
            if (s.gearRaw >= 1 && s.gearRaw <= 4) return false;
            // marcia non leggibile: suona solo con la velocità letta e ferma
            return !Float.isNaN(s.speedKmh);
        } catch (Throwable e) {
            return false;
        }
    }

    private static void play(final short[] pcm, final boolean jingle) {
        if (pcm == null || pcm.length == 0) return;
        synchronized (AUDIO) {
            if (worker == null) worker = new Worker();
            final Worker w = worker;
            w.handler.post(() -> playOn(w, pcm, jingle));
        }
    }

    private static void playOn(final Worker w, final short[] pcm, final boolean jingle) {
        AudioTrack track = null;
        try {
            if (jingle && w.jingle != null) {
                stopRelease(w.jingle);
                w.tracks.remove(w.jingle);
                w.jingle = null;
            }
            AudioFormat fmt = new AudioFormat.Builder()
                    .setSampleRate(SoundSynth.RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();
            int bytes = pcm.length * 2;
            track = new AudioTrack.Builder()
                    .setAudioAttributes(ATTR)
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(bytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                track.release();
                track = null;
                synchronized (AUDIO) {
                    maybeQuitLocked(w);
                }
                return;
            }
            int written = track.write(pcm, 0, pcm.length, AudioTrack.WRITE_BLOCKING);
            if (written <= 0) {
                track.release();
                track = null;
                synchronized (AUDIO) {
                    maybeQuitLocked(w);
                }
                return;
            }
            track.play();
            w.tracks.add(track);
            if (jingle) w.jingle = track;
            final AudioTrack t = track;
            w.handler.postDelayed(() -> {
                if (w.tracks.contains(t)) {
                    stopRelease(t);
                    w.tracks.remove(t);
                    if (w.jingle == t) w.jingle = null;
                }
                synchronized (AUDIO) {
                    maybeQuitLocked(w);
                }
            }, (long) Math.ceil(pcm.length * 1000.0 / SoundSynth.RATE) + 90);
        } catch (Throwable e) {
            if (track != null) {
                w.tracks.remove(track);
                if (w.jingle == track) w.jingle = null;
                try {
                    track.release();
                } catch (Throwable ignored) {
                }
            }
            Diag.error("suoni.errore", e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()));
            synchronized (AUDIO) {
                maybeQuitLocked(w);
            }
        }
    }

    /** Chiamare con AUDIO bloccato: spegne il thread appena non restano suoni né messaggi in coda. */
    private static void maybeQuitLocked(Worker w) {
        if (worker == w && w.tracks.isEmpty() && w.jingle == null && !w.handler.hasMessages(0)) {
            worker = null;
            w.handler.getLooper().quitSafely();
        }
    }

    /** Un solo thread per generazione di riproduzione; si spegne appena finisce l'ultima traccia. */
    private static final class Worker {
        final Handler handler;
        final Set<AudioTrack> tracks = new HashSet<>();
        AudioTrack jingle;

        Worker() {
            HandlerThread t = new HandlerThread("mg4-suoni");
            t.start();
            handler = new Handler(t.getLooper());
        }
    }

    private static void stopRelease(AudioTrack t) {
        try {
            t.stop();
        } catch (Throwable ignored) {
        }
        try {
            t.release();
        } catch (Throwable ignored) {
        }
    }
}
