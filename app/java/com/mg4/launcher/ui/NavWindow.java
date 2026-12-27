// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.graphics.SurfaceTexture;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Debug;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.Surface;
import com.mg4.launcher.svc.TileConfig;
import android.view.TextureView;
import android.widget.FrameLayout;

import com.mg4.launcher.svc.Diag;

/**
 * 1.0.5 (punto 6, SPERIMENTALE): il navigatore MG (Telenav) dentro il pannello mappe, su uno schermo virtuale del
 * launcher grande quanto il pannello (come ActivityView di Android 9: densità 160, PUBLIC + OWN_CONTENT_ONLY +
 * DESTROY_CONTENT_ON_REMOVAL). Solo da guardare: i tocchi non passano al navigatore; un tocco lo apre a tutto schermo.
 * <p>
 * Quando lo schermo virtuale si chiude (opzione spenta, launcher chiuso o in pausa per più di 60 s, tocco per il
 * tutto schermo) Android chiude le attività che c'erano sopra (DESTROY_CONTENT_ON_REMOVAL): il navigatore non può
 * comparire da solo a tutto schermo sopra la home. Log pip.prova / pip.stato / pip.memoria.
 * Se Android rifiuta l'avvio, l'opzione viene segnata come non disponibile e il pannello torna quello di sempre.
 * <p>
 * 1.2.0 (issue SWI69 #2, app nel riquadro):
 * <ul>
 * <li>"Tocco nel riquadro: comanda l'app" (di serie): i tocchi passano all'app sullo schermo virtuale con l'inoltro
 * degli eventi di Android 9 (InputManager.createInputForwarder, come ActivityView; serve INJECT_EVENTS, firma platform),
 * e un pulsantino nell'angolo la apre a tutto schermo. Se l'inoltro non si crea, il tocco apre a tutto schermo (log).</li>
 * <li>app tenuta attiva: Android 9 tiene "in pausa" le attività degli schermi non a fuoco; ogni 3 minuti (se nessuno
 * tocca il launcher da 20 s) l'app nel riquadro viene ripresa (riportata davanti sul suo schermo) e il fuoco torna al
 * launcher. Log riquadro.app con tempo.</li>
 * <li>salto a tutto schermo: se l'app compare a tutto schermo sullo schermo centrale senza che lo si sia chiesto, il
 * riquadro si chiude; alla seconda volta l'app è segnata come "non si tiene nel riquadro", l'opzione si spegne se non
 * resta niente da mettere, con un messaggio.</li>
 * </ul>
 */
public final class NavWindow extends FrameLayout implements TextureView.SurfaceTextureListener {
    public static final String NAV_PKG = "com.telenav.app.arp";
    /** DisplayManager.VIRTUAL_DISPLAY_FLAG_DESTROY_CONTENT_ON_REMOVAL (nascosto in Android 9). */
    private static final int FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 << 8;
    private static final int DENSITY = 160;
    private static final long PAUSE_RELEASE_MS = 60_000;

    public interface Listener {
        /** Android ha rifiutato: il pannello torna quello di sempre. */
        void refused();

        /** Tocco sul riquadro: aprire il navigatore a tutto schermo. */
        void openFull();

        /** 1.1.0: Android Auto / CarPlay è partito nel riquadro (primo fotogramma arrivato). */
        default void started() {
        }

        /** 1.3.7: «ingrandisci» ha spostato la proiezione sullo schermo principale: niente da riaprire (si controlla). */
        default void movedToMain() {
            openFull();
        }

        /** 1.4.1: la striscia della musica sotto la mappa è comparsa o sparita. */
        default void stripChanged() {
        }
    }

    private final TextureView tv;
    private final Prefs prefs;
    private final Listener listener;
    /**
     * 1.0.8 (punto 18, solo PROVA): schermata di AllGo (Android Auto / CarPlay) da aprire nel riquadro al posto del
     * navigatore; null = navigatore come sempre. Come per il navigatore, quando lo schermo virtuale si toglie la schermata
     * si chiude con lui (non deve mai comparire da sola sopra la retrocamera): il collegamento del telefono resta nel
     * servizio AllGo e AA/CarPlay si riapre a tutto schermo dalla sua icona o con il tocco sul riquadro.
     */
    private final android.content.ComponentName projection;
    private VirtualDisplay vd;
    private Surface surface;
    private SurfaceTexture st;
    private int w, h;
    /**
     * 1.3.7 (SWI69 #12): misura dello schermo virtuale. Per Android Auto / CarPlay è quella dello schermo dell'auto
     * (1920×720): AllGo disegna sempre come a tutto schermo e con uno schermo virtuale piccolo (1144×429) si vedeva solo
     * la parte in alto. Il riquadro mostra l'immagine ridotta (la TextureView la scala). Per le app è la misura del
     * riquadro, come prima.
     */
    private int vdW, vdH, vdDpi;
    /** 1.3.7: lo schermo virtuale si crea solo quando la misura del riquadro è ferma da SETTLE_MS. */
    static final long SETTLE_MS = 400;
    private final Runnable startSettled = this::start;
    /** App messa nel riquadro (1.0.6: anche l'app di navigazione scelta). */
    private String pkg;
    /** 1.2.0: inoltro dei tocchi allo schermo virtuale (null = non disponibile: il tocco apre a tutto schermo). */
    private Object forwarder;
    private java.lang.reflect.Method forwardEvent;
    private android.widget.ImageView fullBtn;
    private long startedAt, lastLauncherTouch;
    private Intent launchIntent;
    /** 1.2.0: salti a tutto schermo per app in questa esecuzione del launcher. */
    private static final java.util.Map<String, Integer> jumps = new java.util.HashMap<>();
    private static final long KEEP_ALIVE_MS = 3 * 60_000L, JUMP_CHECK_MS = 3000;

    public String pkg() {
        return pkg;
    }
    private final Runnable pauseRelease = () -> release("launcher in pausa da più di 60 s");
    /** 1.1.0: tempo massimo per il primo fotogramma di Android Auto / CarPlay nel riquadro. */
    private static final long START_TIMEOUT_MS = 3000;
    private long startAt;
    private boolean firstFrame;
    private final Runnable noFrame = this::onNoFrame;

    private void onNoFrame() {
        if (vd == null || firstFrame) return;
        if (projection != null) com.mg4.launcher.svc.ProjectionStudy.tile(projection.getPackageName(), vdW, vdH, vdDpi, null, "nessuna immagine entro 3 s (nera)");
        Diag.put("aa.finestra", "fonte Launcher · non partita entro 3 s (nessuna immagine) · " + nameOf() + " · " + w + "×" + h
                + " · riquadro normale");
        release("non partita entro 3 s");
        listener.refused();
    }

    private String nameOf() {
        return projection == null ? String.valueOf(pkg) : projection.flattenToShortString();
    }
    /** Riquadro attivo (al massimo uno): va chiuso prima di aprire il navigatore in altro modo. */
    private static java.lang.ref.WeakReference<NavWindow> current;

    public NavWindow(Context c, Prefs prefs, Listener l) {
        this(c, prefs, l, null);
    }

    public NavWindow(Context c, Prefs prefs, Listener l, android.content.ComponentName projection) {
        super(c);
        this.prefs = prefs;
        this.listener = l;
        this.projection = projection;
        tv = new TextureView(c);
        tv.setSurfaceTextureListener(this);
        // 1.3.4 (issue #59): la misura della TextureView la decide fitContent() per le app e, dalla 1.3.9, layoutProjection()
        // per Android Auto / CarPlay (schermo virtuale intero alla stessa scala nei due versi, parte utile in alto a
        // sinistra); lo sfondo del riquadro fa da bande nel colore del tema (non nero pieno)
        addView(tv, new LayoutParams(-1, -1, android.view.Gravity.CENTER));
        setBackgroundColor(Theme.current(c, prefs).map);
        // 1.4.1 (punto 1): finché la parte utile non è misurata, sopra la mappa lo sfondo del pannello con «Collegamento…»
        // (mai la fascia vuota). La TextureView resta disegnata sotto, così il primo fotogramma arriva lo stesso
        if (projection != null) {
            Theme t = Theme.current(c, prefs);
            veil = Ui.text(c, com.mg4.launcher.L.s(com.mg4.launcher.R.string.proj_connecting), 22, t.sub, Ui.MEDIUM);
            veil.setGravity(android.view.Gravity.CENTER);
            veil.setBackgroundColor(t.map);
            veil.setClickable(true);   // un tocco qui non va alla proiezione
            addView(veil, new LayoutParams(-1, -1, android.view.Gravity.TOP | android.view.Gravity.LEFT));
            mapRadius = Ui.dp(c, 24);
        }
        setClickable(true);
        setOnClickListener(v -> openFullNow(projection != null ? "tocco: Android Auto/CarPlay a tutto schermo" : "tocco: navigatore a tutto schermo"));
        // 1.2.0: con "comanda l'app" un pulsantino nell'angolo apre a tutto schermo (1.3.4: anche per AA/CarPlay, che ora
        // ricevono i tocchi)
        if (prefs.pipTouchControl()) {
            Theme t = Theme.current(c, prefs);
            fullBtn = new android.widget.ImageView(c);
            fullBtn.setImageResource(com.mg4.launcher.R.drawable.ic_open);
            fullBtn.setColorFilter(t.text);
            int pad = Ui.dp(c, 12);
            fullBtn.setPadding(pad, pad, pad, pad);
            fullBtn.setBackground(Ui.round(t.overlay, Ui.dp(c, 14)));
            fullBtn.setContentDescription(com.mg4.launcher.L.s(com.mg4.launcher.R.string.pip_full));
            fullBtn.setOnClickListener(v -> openFullNow("pulsante: a tutto schermo"));
            // 1.3.9 (punto 1.5): in basso a destra. In alto a destra stava sotto la fila di Bluetooth/Wi-Fi della home, che lo
            // copriva: con «comanda l'app» il tocco va all'app e il pulsante non si vedeva (SWI68 #59, gundam-70)
            LayoutParams bl = new LayoutParams(Ui.dp(c, 56), Ui.dp(c, 56), android.view.Gravity.BOTTOM | android.view.Gravity.END);
            bl.setMargins(0, 0, Ui.dp(c, 12), Ui.dp(c, 12));
            addView(fullBtn, bl);
        }
    }

    /** 1.4.1: velo «Collegamento…» (solo proiezioni) e striscia della musica sotto la mappa (la dà HomeView). */
    private android.widget.TextView veil;
    private android.view.View strip;
    private int mapRadius;

    /**
     * 1.4.1 (punto 1): striscia della musica sotto la mappa B. NavWindow ne decide solo l'altezza (lo spazio che resta sotto
     * la mappa) e la nasconde quando la mappa usa tutta l'altezza. I tocchi sulla striscia restano alla striscia.
     */
    public void setStrip(android.view.View v) {
        if (projection == null || v == null) return;
        if (strip != null) removeView(strip);
        strip = v;
        v.setClickable(true);   // un tocco sullo sfondo della striscia non va alla proiezione
        v.setVisibility(GONE);
        addView(v, new LayoutParams(-1, 0, android.view.Gravity.BOTTOM));
        if (fullBtn != null) fullBtn.bringToFront();
    }

    /** 1.4.1: il pulsante «a tutto schermo» della striscia. */
    public void openFullFromStrip() {
        openFullNow("pulsante della striscia: a tutto schermo");
    }

    private void openFullNow(String why) {
        // 1.3.7 (SWI69 #12): Android Auto / CarPlay si sposta sullo schermo principale invece di chiudersi con lo schermo
        // virtuale (prima, chiuso e riaperto, poteva restare nero). Se lo spostamento non riesce: come prima
        if (projection != null && vd != null && moveToMain()) {
            release(why + " · spostata sullo schermo principale");
            listener.movedToMain();
            return;
        }
        release(why);
        listener.openFull();
    }

    /**
     * 1.3.7: sposta la pila con la proiezione dallo schermo virtuale allo schermo principale (display 0), con le API di
     * Android 9 per i launcher di sistema (MANAGE_ACTIVITY_STACKS, INTERNAL_SYSTEM_WINDOW: firma platform). false se
     * non riesce (si fa come prima).
     */
    private boolean moveToMain() {
        long t0 = SystemClock.uptimeMillis();
        try {
            int id = vd.getDisplay().getDisplayId();
            Object am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
            java.util.List<?> stacks = (java.util.List<?>) am.getClass().getMethod("getAllStackInfos").invoke(am);
            Integer stackId = null;
            for (Object si : stacks) {
                int disp = si.getClass().getField("displayId").getInt(si);
                if (disp != id) continue;
                android.content.ComponentName top = (android.content.ComponentName) si.getClass().getField("topActivity").get(si);
                if (top == null || pkg == null || pkg.equals(top.getPackageName())) {
                    stackId = si.getClass().getField("stackId").getInt(si);
                    break;
                }
            }
            if (stackId == null) throw new IllegalStateException("nessuna pila sullo schermo " + id);
            am.getClass().getMethod("moveStackToDisplay", int.class, int.class).invoke(am, stackId, 0);
            Diag.put("aa.finestra", "ingrandisci: " + nameOf() + " spostata dallo schermo " + id + " allo schermo principale (pila "
                    + stackId + ") · " + (SystemClock.uptimeMillis() - t0) + " ms");
            return true;
        } catch (Throwable e) {
            Throwable r = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            Diag.put("aa.finestra", "ingrandisci: spostamento non riuscito (" + r.getClass().getSimpleName()
                    + (r.getMessage() == null ? "" : ": " + r.getMessage()) + "): riquadro chiuso e proiezione aperta a tutto schermo come prima");
            return false;
        }
    }

    /**
     * 1.2.0: con "comanda l'app" e l'inoltro pronto i tocchi vanno all'app nel riquadro. 1.3.4: anche ad Android Auto e
     * CarPlay; lo schermo virtuale è grande quanto la TextureView, quindi basta togliere lo spostamento delle bande
     * (stesse proporzioni: un tocco su "Cerca" apre "Cerca"). Un tocco sulle bande non va all'app.
     */
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        Object f = forwarder;
        java.lang.reflect.Method m = forwardEvent;
        if (f != null && m != null && vd != null && prefs.pipTouchControl()) {
            // 1.3.9: un gesto cominciato sulle bande o nella parte tagliata resta tutto fuori dall'app (anche il sollevamento)
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) dropGesture = false;
            else if (dropGesture) return true;
            MotionEvent c = MotionEvent.obtain(e);
            c.offsetLocation(-tv.getLeft(), -tv.getTop());
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && (c.getX() < 0 || c.getY() < 0 || c.getX() >= tv.getWidth() || c.getY() >= tv.getHeight())) {
                c.recycle();
                dropGesture = true;
                return true;   // tocco sulle bande
            }
            // 1.3.7: schermo virtuale più grande del riquadro (proiezioni): il tocco si porta alla sua scala. 1.3.9: la
            // TextureView è lo schermo virtuale intero ridotto con la stessa scala nei due versi e spostato (vedi
            // layoutProjection), quindi basta questa scala: stessa trasformazione dell'immagine, al contrario
            if (vdW > 0 && tv.getWidth() > 0 && tv.getHeight() > 0 && (vdW != tv.getWidth() || vdH != tv.getHeight())) {
                android.graphics.Matrix mx = new android.graphics.Matrix();
                mx.setScale(vdW / (float) tv.getWidth(), vdH / (float) tv.getHeight());
                c.transform(mx);
            }
            // 1.3.9: nella parte tagliata (fascia in alto, barra di CarPlay tolta) non si tocca niente
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && projection != null && !inShown(c.getX(), c.getY())) {
                c.recycle();
                dropGesture = true;
                return true;
            }
            try {
                m.invoke(f, c);
                touches++;
                return true;
            } catch (Throwable ex) {
                forwarder = null;
                Diag.put("riquadro.app", pkg + " · inoltro dei tocchi non riuscito (" + ex.getClass().getSimpleName() + "): il tocco apre a tutto schermo");
            } finally {
                c.recycle();
            }
        }
        return super.onTouchEvent(e);
    }

    private int touches;
    private boolean dropGesture;

    /** 1.2.0: chiude il riquadro se ci sta proprio quell'app (l'utente la apre a tutto schermo da un'altra parte). */
    public static void releaseIfPkg(String p, String why) {
        NavWindow n = current == null ? null : current.get();
        if (n != null && p != null && p.equals(n.pkg) && n.vd != null) n.release(why);
    }

    /** Tocchi sul launcher (fuori dal riquadro): niente ripresa dell'app mentre l'utente usa la home. */
    public static void launcherTouched() {
        NavWindow n = current == null ? null : current.get();
        if (n != null) n.lastLauncherTouch = SystemClock.uptimeMillis();
    }

    /** 1.2.0: inoltro dei tocchi (API nascosta di Android 9, come ActivityView). */
    private void initForwarder(int displayId) {
        forwarder = null;
        forwardEvent = null;
        if (!prefs.pipTouchControl()) return;
        try {
            Class<?> imc = Class.forName("android.hardware.input.InputManager");
            Object im = imc.getMethod("getInstance").invoke(null);
            Object f = imc.getMethod("createInputForwarder", int.class).invoke(im, displayId);
            if (f == null) throw new IllegalStateException("inoltro nullo");
            forwardEvent = Class.forName("android.app.IInputForwarder").getMethod("forwardEvent", android.view.InputEvent.class);
            forwarder = f;
        } catch (Throwable e) {
            Throwable r = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            Diag.put("riquadro.app", pkg + " · inoltro dei tocchi non disponibile (" + r.getClass().getSimpleName()
                    + "): il tocco apre a tutto schermo");
        }
    }

    /**
     * 1.2.0: controllo periodico dell'app nel riquadro (solo app, non AA/CarPlay): salto a tutto schermo e ripresa ogni
     * 3 minuti. Le letture di Android (app davanti) in un thread a parte.
     */
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            if (vd == null || projection != null) return;
            final String p = pkg;
            android.os.AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
                String top = com.mg4.launcher.svc.StartGuard.topPackage(getContext());
                post(() -> afterWatch(p, top));
            });
        }
    };

    private void afterWatch(String p, String top) {
        if (vd == null || p == null || !p.equals(pkg)) return;
        long now = SystemClock.uptimeMillis();
        if (p.equals(top)) {
            // l'app è comparsa a tutto schermo sullo schermo centrale senza che lo si chiedesse
            int n = jumps.containsKey(p) ? jumps.get(p) + 1 : 1;
            jumps.put(p, n);
            Diag.put("riquadro.app", p + " · saltata a tutto schermo dopo " + (now - startedAt) / 1000 + " s (volta " + n + ")"
                    + (n >= 2 ? " · non si tiene nel riquadro su questa auto: tolta" : " · riquadro chiuso, si riprova"));
            release("l'app è saltata a tutto schermo");
            if (n >= 2) {
                prefs.setPipRefused(p);
                if (!available(getContext(), prefs)) prefs.setMapPanelWindow(false);
                android.widget.Toast.makeText(getContext(), com.mg4.launcher.L.s(com.mg4.launcher.R.string.pip_jumped), android.widget.Toast.LENGTH_LONG).show();
                listener.refused();
            }
            return;
        }
        // 2.0.2 (aggiunta M, issue SWI69 #23): Android 9 tiene in pausa le app degli schermi senza fuoco (la ripresa di più
        // app insieme arriva con Android 10). Se l'immagine è ferma da più di 20 s con l'auto in marcia, l'app si rianima
        // subito (davanti sul suo schermo, senza riaprirla da zero), non solo ogni 3 minuti
        long since = lastFrameAt > 0 ? now - lastFrameAt : now - startedAt;
        boolean frozen = since > FROZEN_MS && now - startedAt > FROZEN_MS && com.mg4.launcher.svc.SafetyPause.moving();
        if (frozen && now - lastRevive >= REVIVE_GAP_MS && now - lastLauncherTouch >= 3000 && getWindowVisibility() == VISIBLE) {
            lastRevive = now;
            revives++;
            Diag.put("riquadro.app", p + " · pausa vista: immagine ferma da " + since / 1000 + " s in marcia (Android 9 tiene in pausa le app"
                    + " degli schermi senza fuoco) · rianimata (volta " + revives + ")");
            keepAlive(now, "immagine ferma in marcia");
            noteRiquadro(p);
        } else if (now - startedAt >= KEEP_ALIVE_MS && now - lastKeepAlive >= KEEP_ALIVE_MS && now - lastLauncherTouch >= 20_000
                && getWindowVisibility() == VISIBLE) keepAlive(now);
        postDelayed(watch, JUMP_CHECK_MS);
    }

    private long lastKeepAlive;

    /** 2.0.2 (aggiunta M): verifica.riquadro con le rianimazioni fatte. */
    private void noteRiquadro(String p) {
        Diag.put("verifica.riquadro", "app " + p + " nel riquadro da " + (SystemClock.uptimeMillis() - startedAt) / 60_000 + " min · ripresa ogni 3 min"
                + " · rianimata " + revives + " volte per immagine ferma (oltre 20 s in marcia) · ultimo fotogramma "
                + (lastFrameAt > 0 ? (SystemClock.uptimeMillis() - lastFrameAt) / 1000 + " s fa" : "mai"));
    }

    private static android.app.Activity activityOf(Context c) {
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof android.app.Activity) return (android.app.Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** Ripresa dell'app nel riquadro: davanti sul suo schermo (onResume), poi il fuoco torna al launcher. */
    private void keepAlive(long now) {
        keepAlive(now, "ogni 3 min");
    }

    /** 2.0.2 (aggiunta M): il motivo va nel log (ripresa ogni 3 min o rianimazione per immagine ferma). */
    private void keepAlive(long now, String why) {
        lastKeepAlive = now;
        Intent i = launchIntent;
        if (i == null || vd == null) return;
        long t0 = SystemClock.uptimeMillis();
        try {
            Intent again = new Intent(i).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchDisplayId(vd.getDisplay().getDisplayId());
            getContext().startActivity(again, o.toBundle());
            postDelayed(() -> {
                try {
                    android.app.Activity a = activityOf(getContext());
                    // 1.4.0 (punto 1): il fuoco torna al launcher SOLO se il launcher è già davanti e la regola lo
                    // permette: con la telecamera davanti (o in R) un moveTaskToFront la coprirebbe
                    String top = com.mg4.launcher.svc.StartGuard.topPackage(getContext());
                    if (a != null && getContext().getPackageName().equals(top)
                            && com.mg4.launcher.svc.Front.blockReason(getContext(), false) == null) {
                        android.app.ActivityManager am = (android.app.ActivityManager) getContext().getSystemService(Context.ACTIVITY_SERVICE);
                        am.moveTaskToFront(a.getTaskId(), 0);
                    }
                } catch (Throwable ignored) {
                }
                Diag.putQuiet("riquadro.app", pkg + " · ripresa (" + why + ") · attiva da " + (now - startedAt) / 60_000 + " min · "
                        + (SystemClock.uptimeMillis() - t0) + " ms · tocchi inoltrati " + touches);
            }, 1200);
        } catch (Throwable e) {
            Diag.put("riquadro.app", pkg + " · ripresa non riuscita: " + e.getClass().getSimpleName());
        }
    }

    public boolean isProjection() {
        return projection != null;
    }

    /**
     * 1.0.6: app da mettere nel riquadro. L'app di navigazione scelta nelle impostazioni se la sua schermata principale è
     * ridimensionabile (resizeMode diverso da 0, come segna EmbedCheck), altrimenti il navigatore MG. Android Auto e
     * CarPlay no. null se nessuna delle due si può usare.
     */
    public static String target(Context c, Prefs p) {
        String nav = p.navApp();
        if (!Prefs.NAV_AUTO.equals(nav) && !Prefs.NAV_MG.equals(nav) && !Prefs.NAV_PHONE.equals(nav) && !p.pipRefused(nav)
                && !nav.startsWith("com.allgo.") && com.mg4.launcher.svc.EmbedCheck.resizeable(c, nav)) return nav;
        if (!p.pipRefused(NAV_PKG) && c.getPackageManager().getLaunchIntentForPackage(NAV_PKG) != null) return NAV_PKG;
        return null;
    }

    /** true se c'è un'app di navigazione da mettere nel riquadro (e la prova non è già stata rifiutata). */
    public static boolean available(Context c, Prefs p) {
        return target(c, p) != null;
    }

    /** Chiude il riquadro, se c'è, prima di aprire il navigatore a tutto schermo da un altro comando. */
    public static void releaseActive(String why) {
        NavWindow n = current == null ? null : current.get();
        if (n != null) n.release(why);
    }

    // ---- 1.3.4 (issue #59): misura del contenuto nel riquadro ---------------------------------------------------

    /** Ultima misura (per il Controllo funzioni): null = nessun riquadro con un'app in questo avvio. */
    private static volatile String lastMeasure;
    private static volatile boolean lastMeasureOk;

    public static String lastMeasure() {
        return lastMeasure;
    }

    public static boolean lastMeasureOk() {
        return lastMeasureOk && lastSurfaceOk;
    }

    /**
     * Rettangolo {x, y, larghezza, altezza} del contenuto nel riquadro fw×fh: con cw×ch &gt; 0 la stessa scala nei due
     * versi (mai deformato) e tutto dentro (mai tagliato), centrato; altrimenti tutto il riquadro.
     */
    static int[] fit(int fw, int fh, int cw, int ch) {
        if (fw <= 0 || fh <= 0 || cw <= 0 || ch <= 0) return new int[]{0, 0, Math.max(0, fw), Math.max(0, fh)};
        double s = Math.min(fw / (double) cw, fh / (double) ch);
        int w = Math.min(fw, (int) Math.round(cw * s)), h = Math.min(fh, (int) Math.round(ch * s));
        return new int[]{(fw - w) / 2, (fh - h) / 2, w, h};
    }

    /** Schermo dell'auto (misura vera del display principale): [larghezza, altezza, densità]. */
    private int[] screen() {
        try {
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            ((android.view.WindowManager) getContext().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
            int a = Math.max(dm.widthPixels, dm.heightPixels), b = Math.min(dm.widthPixels, dm.heightPixels);
            return new int[]{a, b, dm.densityDpi > 0 ? dm.densityDpi : DENSITY};
        } catch (Throwable e) {
            return new int[]{0, 0, DENSITY};
        }
    }

    /**
     * Proiezioni (Android Auto, CarPlay): l'app di AllGo disegna l'immagine del telefono come sullo schermo intero,
     * quindi lo schermo virtuale ha le proporzioni dello schermo dell'auto, ridotte per stare nel riquadro (bande ai
     * lati o sopra e sotto). Prima aveva le proporzioni del riquadro (1144×516 contro 1920×720) e l'immagine veniva
     * deformata o tagliata. App normali: la misura vera del riquadro, come prima.
     */
    private void fitContent(int fw, int fh) {
        int[] sc = projection != null ? screen() : new int[]{0, 0, DENSITY};
        int[] r = fit(fw, fh, sc[0], sc[1]);
        // chiamata da onMeasure, prima di misurare la TextureView: basta cambiare i parametri (niente requestLayout)
        LayoutParams lp = (LayoutParams) tv.getLayoutParams();
        lp.width = r[2];
        lp.height = r[3];
        density = projection != null && sc[0] > 0 ? Math.max(80, Math.round(sc[2] * r[2] / (float) sc[0])) : DENSITY;
        String bands = r[2] == fw && r[3] == fh ? "nessuna" : r[2] < fw ? (fw - r[2]) / 2 + " px a sinistra e a destra"
                : (fh - r[3]) / 2 + " px sopra e sotto";
        String scale = projection != null && sc[0] > 0 ? String.format(java.util.Locale.ROOT, "%.3f × %.3f", r[2] / (double) sc[0], r[3] / (double) sc[1])
                : "1 (misura vera del riquadro)";
        boolean ok = projection == null || sc[0] <= 0
                || Math.abs(r[2] / (double) sc[0] - r[3] / (double) sc[1]) < 0.01;
        ok = ok && r[0] >= 0 && r[1] >= 0 && r[2] <= fw && r[3] <= fh;
        // 1.3.7: le proiezioni hanno uno schermo virtuale grande come lo schermo dell'auto, ridotto nel riquadro
        boolean proj = projection != null && sc[0] > 0;
        String m = (projection != null ? "proiezione " + projection.getPackageName() + " (schermo dell'auto " + sc[0] + "×" + sc[1] + ")"
                : "app " + target(getContext(), prefs)) + " · riquadro " + fw + "×" + fh
                + (proj ? " · data all'app " + sc[0] + "×" + sc[1] + " densità " + sc[2] + ", mostrata " + r[2] + "×" + r[3]
                : " · data all'app " + r[2] + "×" + r[3] + " densità " + density) + " · scala " + scale + " · bande " + bands;
        lastMeasure = m;
        lastMeasureOk = ok;
        lastFitText = "";   // 1.4.1: l'adattamento B vale solo per le proiezioni
        Diag.putSettled("riquadro.misura", m);   // 1.3.9: solo a misura ferma
    }

    private int density = DENSITY;

    private int fitW, fitH;

    /**
     * La misura del contenuto si decide qui, prima di misurare la TextureView: così la superficie nasce già alla misura
     * giusta e lo schermo virtuale non viene creato grande e poi ridimensionato.
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int fw = MeasureSpec.getSize(widthSpec), fh = MeasureSpec.getSize(heightSpec);
        if (projection != null) {
            // 1.3.9: proiezioni a ogni misura (anche quando cambia solo la parte utile), log solo a misura finale (onLayout)
            if (fw > 0 && fh > 0) layoutProjection(fw, fh);
        } else if (fw > 0 && fh > 0 && (fw != fitW || fh != fitH)) {
            fitW = fw;
            fitH = fh;
            fitContent(fw, fh);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        w = width;
        h = height;
        this.st = st;
        surface = new Surface(st);
        // 1.3.7: si parte quando la misura è ferma (il riquadro passa per 2-3 misure nei primi millisecondi)
        removeCallbacks(startSettled);
        postDelayed(startSettled, SETTLE_MS);
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
        w = width;
        h = height;
        this.st = st;
        if (vd == null) {
            removeCallbacks(startSettled);
            postDelayed(startSettled, SETTLE_MS);
            return;
        }
        // 1.3.7: a ogni cambio di misura nuova superficie (e per le app anche lo schermo virtuale alla misura nuova)
        try {
            if (projection == null) {
                vdW = width;
                vdH = height;
                vdDpi = density;
                vd.resize(width, height, density);
            }
            Surface old = surface;
            surface = new Surface(st);
            vd.setSurface(surface);
            if (old != null) old.release();
            surfaceAt = SystemClock.uptimeMillis();   // 1.4.2: i pixel della superficie nuova non valgono subito
            if (projection != null && firstFrame && useful == null) {
                // 1.3.9: la parte utile è nello schermo virtuale, che non cambia: con il nuovo formato del riquadro
                // l'impaginazione la rifà da sola (layoutProjection); senza misura si rilegge (1.4.1: subito, 1, 3, 10 s)
                scheduleMeasures("misura del riquadro cambiata");
            }
            Diag.putSettled(projection != null ? "aa.finestra" : "riquadro.app", "misura cambiata · riquadro " + width + "×" + height
                    + " · schermo virtuale " + vdW + "×" + vdH + " densità " + vdDpi + " · superficie nuova");
        } catch (Throwable e) {
            Diag.put(projection != null ? "aa.finestra" : "riquadro.app", "misura cambiata " + width + "×" + height
                    + ": ridimensionamento non riuscito (" + e.getClass().getSimpleName() + "), riquadro chiuso");
            release("ridimensionamento non riuscito");
            listener.refused();
        }
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        removeCallbacks(startSettled);
        this.st = null;
        release("superficie chiusa");
        if (surface != null) surface.release();
        surface = null;
        return true;
    }

    /** 2.0.2 (aggiunta M): ultimo fotogramma dell'app nel riquadro (uptime ms) e ultima rianimazione. */
    private volatile long lastFrameAt;
    private long lastRevive;
    private int revives;
    /** Immagine ferma da più di 20 s con l'auto in marcia = app in pausa; tra due rianimazioni almeno 30 s. */
    static final long FROZEN_MS = 20_000, REVIVE_GAP_MS = 30_000;

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
        lastFrameAt = SystemClock.uptimeMillis();
        // 1.1.0: il primo fotogramma vuol dire che Android Auto / CarPlay è partito davvero nel riquadro
        if (projection == null || firstFrame || vd == null) return;
        firstFrame = true;
        removeCallbacks(noFrame);
        Diag.put("aa.finestra", "fonte Launcher · partita · " + nameOf() + " · schermo virtuale " + vdW + "×" + vdH
                + " · riquadro " + w + "×" + h + " · prima immagine dopo " + (SystemClock.uptimeMillis() - startAt) + " ms");
        listener.started();
        // 1.3.8 (punto 5): si legge dove l'app disegna davvero il video nello schermo virtuale (1.4.1: al primo
        // fotogramma e dopo 1, 3 e 10 s)
        scheduleMeasures("primo fotogramma");
    }

    // ---- 1.3.8 (punto 5) / 1.4.1 / 1.4.2 (punto 3): misura della parte utile ----------------------------------------
    /**
     * 1.4.2: quando si misura dopo il primo fotogramma (o un cambio di stato): subito, dopo 1 s, poi ogni 3 s fino a 30 s.
     * Le regole della misura stanno in {@link TileMeasure} (si provano in tests/).
     */
    static final long[] MEASURE_AT_MS = {0, 1000, 3000, 6000, 9000, 12_000, 15_000, 18_000, 21_000, 24_000, 27_000, 30_000};
    /** Parte utile ancora da misurare dopo 30 s: si riprova ogni 10 s, al massimo 27 volte (in tutto 5 minuti). */
    static final long WAIT_RETRY_MS = 10_000;
    static final int WAIT_RETRIES = 27;
    /** 1.4.2: dopo una superficie nuova i pixel restano neri o a metà finché l'app non ridisegna: si aspetta 1,5 s. */
    static final long SURFACE_SETTLE_MS = 1500;
    private int measureGen, waitRetries;
    private boolean measuring;
    private String measureWhy = "";
    private long surfaceAt;
    private final TileMeasure.Confirm confirm = new TileMeasure.Confirm();
    /** Colori delle fasce della misura in uso (per riconoscerle alla lettura dopo). */
    private int[] bandColors;
    private static volatile String lastSurface;
    private String lastLayers = "", lastSurfaceKey = "";
    private static volatile boolean lastSurfaceOk = true;

    public static String lastSurface() {
        return lastSurface;
    }

    /** Programma le misure (subito, 1 s, poi ogni 3 s fino a 30 s); quelle programmate prima si annullano. */
    void scheduleMeasures(String why) {
        if (projection == null || vd == null) return;
        final int gen = ++measureGen;
        measureWhy = why;
        waitRetries = 0;
        for (long at : MEASURE_AT_MS) {
            final boolean last = at == MEASURE_AT_MS[MEASURE_AT_MS.length - 1];
            postDelayed(() -> {
                if (gen == measureGen) measure(gen, last);
            }, at);
        }
    }

    /**
     * Una misura: lettura del rettangolo del video da SurfaceFlinger (dumpsys, solo lettura, in un thread a parte), poi
     * sul thread principale la copia ridotta dei pixel. Dopo l'ultima misura programmata, se la parte utile non è ancora
     * misurata si riprova ogni 10 s.
     */
    private void measure(final int gen, final boolean last) {
        android.content.ComponentName pj = projection;
        if (pj == null || vd == null || gen != measureGen) return;
        if (measuring) {
            if (last) postDelayed(() -> measure(gen, true), 500);
            return;
        }
        measuring = true;
        final String p = pj.getPackageName();
        final int dw = vdW, dh = vdH;
        new Thread(() -> {
            long t0 = SystemClock.uptimeMillis();
            String out = null;
            try {
                out = com.mg4.launcher.svc.SysWindows.dumpFor("SurfaceFlinger", 1500);
            } catch (Throwable ignored) {
            }
            long ms = SystemClock.uptimeMillis() - t0;
            int[][] r = out == null ? null : surfaceRect(out, p);
            String layers = out == null ? "" : layersOf(out, p);
            final String err = out == null ? "dumpsys SurfaceFlinger non riuscito o oltre 1,5 s" : r == null ? "strato SurfaceView non trovato" : null;
            post(() -> {
                measuring = false;
                if (gen != measureGen || vd == null) return;
                lastLayers = layers;
                StringBuilder why = new StringBuilder();
                int[] size = new int[2];
                int[] pix = pixels(dw, dh, why, size);
                applyMeasure(p, dw, dh, r, err, ms, pix, size[0], size[1], why.toString());
                if (last && useful == null && waitRetries < WAIT_RETRIES) {
                    waitRetries++;
                    postDelayed(() -> measure(gen, true), WAIT_RETRY_MS);
                }
            });
        }, "mg4-riquadro-misura").start();
    }

    /**
     * 1.4.2 (punto 3): copia ridotta dei pixel della TextureView (480 px di larghezza, altezza intera dello schermo
     * virtuale: le righe restano esatte). null con il motivo in why se l'immagine non c'è o la superficie è appena cambiata.
     */
    private int[] pixels(int dw, int dh, StringBuilder why, int[] size) {
        if (dw <= 0 || dh <= 0) {
            why.append("schermo virtuale senza misura");
            return null;
        }
        long since = SystemClock.uptimeMillis() - surfaceAt;
        if (surfaceAt > 0 && since < SURFACE_SETTLE_MS) {
            why.append("superficie nuova da ").append(since).append(" ms");
            return null;
        }
        android.graphics.Bitmap bm = null;
        try {
            bm = tv.getBitmap(480, dh);
            if (bm == null) {
                why.append("immagine non disponibile");
                return null;
            }
            int bw = bm.getWidth(), bh = bm.getHeight();
            int[] px = new int[bw * bh];
            bm.getPixels(px, 0, bw, 0, 0, bw, bh);
            size[0] = bw;
            size[1] = bh;
            return px;
        } catch (Throwable e) {
            why.append("lettura dei pixel non riuscita (").append(e.getClass().getSimpleName()).append(')');
            return null;
        } finally {
            if (bm != null) bm.recycle();
        }
    }

    /**
     * Dal dump di SurfaceFlinger (Android 9): il primo strato "SurfaceView - pkg/…" → {visibile [l,t,r,b] nello
     * schermo, pieno [l,t,r,b] da pos, size e tr}. null se non trovato.
     */
    static int[][] surfaceRect(String dump, String pkg) {
        String[] lines = dump.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            if (!(l.contains("SurfaceView") && l.contains(pkg) && l.trim().startsWith("+"))) continue;
            int[] vis = null, full = null;
            for (int j = i + 1; j < lines.length && j < i + 40; j++) {
                String m = lines[j];
                if (m.trim().startsWith("+")) break;
                if (vis == null && m.contains("visibleRegion") && j + 1 < lines.length) vis = box(lines[j + 1]);
                int pi = m.indexOf("pos=(");
                if (full == null && pi >= 0) {
                    try {
                        String[] pos = m.substring(pi + 5, m.indexOf(')', pi)).split(",");
                        int si = m.indexOf("size=(");
                        String[] size = m.substring(si + 6, m.indexOf(')', si)).split(",");
                        float sx = 1f, sy = 1f;
                        int ti = m.indexOf("tr=[");
                        if (ti >= 0) {
                            String tr = m.substring(ti + 4);
                            sx = Float.parseFloat(tr.substring(0, tr.indexOf(',')).trim());
                            int b2 = tr.indexOf('[');
                            String row2 = tr.substring(b2 + 1, tr.indexOf(']', b2));
                            sy = Float.parseFloat(row2.split(",")[1].trim());
                        }
                        int x = Math.round(Float.parseFloat(pos[0].trim())), y = Math.round(Float.parseFloat(pos[1].trim()));
                        int w = Math.round(Integer.parseInt(size[0].trim()) * (sx == 0 ? 1 : sx));
                        int h = Math.round(Integer.parseInt(size[1].trim()) * (sy == 0 ? 1 : sy));
                        full = new int[]{x, y, x + w, y + h};
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (vis != null || full != null) return new int[][]{vis, full};
        }
        return null;
    }

    /** "    [  0, 108, 1920, 828]" → {0,108,1920,828}. */
    static int[] box(String s) {
        try {
            String in = s.substring(s.indexOf('[') + 1, s.indexOf(']'));
            String[] p = in.split(",");
            return new int[]{Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()), Integer.parseInt(p[3].trim())};
        } catch (Throwable e) {
            return null;
        }
    }

    /** 1.3.9: strati SurfaceFlinger dell'app (nome breve, posizione e misura), al massimo 6, per capire il layout. */
    static String layersOf(String dump, String pkg) {
        StringBuilder sb = new StringBuilder();
        String[] lines = dump.split("\n");
        int n = 0;
        for (int i = 0; i < lines.length && n < 6; i++) {
            String l = lines[i].trim();
            if (!l.startsWith("+") || !l.contains(pkg)) continue;
            int a = l.indexOf('('), z = l.lastIndexOf(')');
            String name = (a >= 0 && z > a ? l.substring(a + 1, z) : l).replace(pkg + "/", "").replace(pkg, "");
            String geo = "";
            for (int j = i + 1; j < lines.length && j < i + 12; j++) {
                String m = lines[j];
                if (m.trim().startsWith("+")) break;
                int pi = m.indexOf("pos=("), si = m.indexOf("size=(");
                if (pi >= 0 && si > pi) {
                    geo = m.substring(pi, Math.min(m.length(), m.indexOf(')', si) + 1)).replaceAll("\\s+", "");
                    break;
                }
            }
            sb.append(sb.length() == 0 ? "" : " | ").append(name).append(' ').append(geo);
            n++;
        }
        return sb.toString();
    }

    // ---- 1.3.9 (punto 1): parte utile e barra delle scorciatoie di CarPlay ------------------------------------------
    /** Barra a sinistra: al massimo 1/4 della larghezza (TileMeasure). */
    static final float MAX_BAR_PART = TileMeasure.MAX_BAR_PART;
    static final long BAR_CHECK_MS = 1200;
    /** Parte utile del video nello schermo virtuale [l,t,r,b] (null = tutto); barra tolta a sinistra in px. */
    private int[] useful;
    private int barCut;

    /**
     * Parte mostrata nello schermo virtuale [l,t,r,b]: la parte utile, senza la barra tolta e senza i margini di
     * riquadro.json (1.4.0). 1.4.1: finché non è misurata si impagina con lo schermo virtuale intero, ma sopra la mappa
     * c'è il velo «Collegamento…» (mai la fascia vuota sullo schermo).
     */
    private int[] shownRect() {
        int dw = vdW > 0 ? vdW : scW, dh = vdH > 0 ? vdH : scH;
        int[] u = useful == null ? new int[]{0, 0, dw, dh} : useful.clone();
        u[0] += barCut;
        TileConfig.Entry e = tileEntry(dw, dh);
        int[] m = e.margins;
        if (u[2] - u[0] - m[0] - m[2] >= 100 && u[3] - u[1] - m[1] - m[3] >= 100) {
            u[0] += m[0];
            u[1] += m[1];
            u[2] -= m[2];
            u[3] -= m[3];
        }
        return u;
    }

    private TileConfig.Entry tileEntry(int dw, int dh) {
        return TileConfig.entry(getContext(), projection == null ? null : projection.getPackageName(), dw, dh);
    }

    /** Punto dello schermo virtuale dentro la parte mostrata (margine di 2 px). */
    private boolean inShown(float x, float y) {
        int[] u = shownRect();
        return x >= u[0] - 2 && y >= u[1] - 2 && x < u[2] + 2 && y < u[3] + 2;
    }

    private int scW, scH;
    private String lastPlace, lastFit;

    /** 1.4.1: altezza minima della striscia della musica (sotto resta una banda). */
    static final int MIN_STRIP_DP = 48;

    private TileFit.Result fitFor(int fw, int fh) {
        if (scW <= 0) {
            int[] sc = screen();
            scW = sc[0] > 0 ? sc[0] : 1920;
            scH = sc[1] > 0 ? sc[1] : 720;
        }
        int dw = vdW > 0 ? vdW : scW, dh = vdH > 0 ? vdH : scH;
        int[] u = shownRect();
        return TileFit.fit(fw, fh, dw, dh, u[0], u[1], u[2], u[3], strip != null ? Ui.dp(getContext(), MIN_STRIP_DP) : Integer.MAX_VALUE);
    }

    private static void place(android.view.View v, int x, int y, int w, int h) {
        if (v == null) return;
        LayoutParams lp = (LayoutParams) v.getLayoutParams();
        if (lp.width != w || lp.height != h || lp.leftMargin != x || lp.topMargin != y || lp.gravity != (android.view.Gravity.TOP | android.view.Gravity.LEFT)) {
            lp.width = w;
            lp.height = h;
            lp.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
            lp.leftMargin = x;
            lp.topMargin = y;
            lp.rightMargin = lp.bottomMargin = 0;
        }
    }

    /** 1.3.9/1.4.1: mappa B, velo e striscia per le proiezioni (da onMeasure: basta cambiare i parametri). */
    private void layoutProjection(int fw, int fh) {
        TileFit.Result p = fitFor(fw, fh);
        place(tv, p.x, p.y, p.tw, p.th);
        // si vede solo la parte utile, con gli angoli in basso arrotondati come il pannello
        final android.graphics.Rect clip = new android.graphics.Rect(p.mapX - p.x, p.mapY - p.y, p.mapX - p.x + p.mapW, p.mapY - p.y + p.mapH);
        final float rad = mapRadius;
        tv.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(android.view.View v, android.graphics.Outline o) {
                o.setRoundRect(clip, rad);
            }
        });
        tv.setClipToOutline(true);
        place(veil, p.mapX, p.mapY, p.mapW, p.mapH);
        if (veil != null) {
            int vv = useful == null ? VISIBLE : GONE;
            if (veil.getVisibility() != vv) veil.setVisibility(vv);
        }
        if (strip != null) {
            LayoutParams sl = (LayoutParams) strip.getLayoutParams();
            if (sl.height != Math.max(1, p.stripH)) sl.height = Math.max(1, p.stripH);
            int sv = p.stripH > 0 ? VISIBLE : GONE;
            if (strip.getVisibility() != sv) {
                strip.setVisibility(sv);
                listener.stripChanged();
            }
        }
        // con la striscia il pulsante «a tutto schermo» sta nella striscia; senza, in basso a destra sulla mappa
        if (fullBtn != null) {
            int fv = strip != null && p.stripH > 0 ? GONE : VISIBLE;
            if (fullBtn.getVisibility() != fv) fullBtn.setVisibility(fv);
        }
        lastResult = p;
    }

    private TileFit.Result lastResult;

    /** Come è stata misurata la parte utile: «in attesa», «SurfaceFlinger», «pixel», «SurfaceFlinger + pixel». */
    private String measuredHow = "in attesa";
    private String lastVideo = "non letto";

    /** 1.3.9: misura REALE e finale (dopo l'impaginazione): solo qui si scrivono riquadro.misura e riquadro.adatta. */
    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (projection == null) return;
        int fw = right - left, fh = bottom - top;
        int dw = vdW > 0 ? vdW : scW, dh = vdH > 0 ? vdH : scH;
        TileFit.Result p = fitFor(fw, fh);
        TileConfig.Entry e = tileEntry(dw, dh);
        int[] u = shownRect();
        // controllo: la TextureView deve stare davvero dove l'impaginazione la vuole
        boolean where = tv.getLeft() == p.x && tv.getTop() == p.y && tv.getWidth() == p.tw && tv.getHeight() == p.th;
        boolean waiting = useful == null;
        String m = "proiezione " + projection.getPackageName() + " (schermo virtuale " + dw + "×" + dh + ") · pannello " + fw + "×" + fh
                + " (misura finale) · parte utile [" + u[0] + "," + u[1] + "][" + u[2] + "," + u[3] + "]"
                + (waiting ? " (non ancora misurata: «Collegamento…»)" : "")
                + " · immagine " + p.tw + "×" + p.th + " spostata di " + p.x + "," + p.y + " · " + p.text()
                + (where ? "" : " · TextureView NON al suo posto (" + tv.getLeft() + "," + tv.getTop() + " " + tv.getWidth() + "×" + tv.getHeight() + ")");
        lastMeasure = m;
        // controllo.riquadroMappe: parte utile misurata, bande 0, taglio 0
        boolean good = !waiting && p.noBands() && p.noCrop();
        lastMeasureOk = where && good;
        lastFitText = TileConfig.appKey(projection.getPackageName()) + " · parte utile " + (waiting ? "non ancora misurata" : (u[2] - u[0]) + "×" + (u[3] - u[1]))
                + " · " + p.text() + (good ? "" : waiting ? "" : " · NON come previsto");
        if (!m.equals(lastPlace)) {
            lastPlace = m;
            Diag.putSettled("riquadro.misura", m);
        }
        // 1.4.1 (punto 1): app · fonte · video · parte utile · mappa · striscia · bande · come è stata misurata, solo quando cambia
        String a = TileConfig.appKey(projection.getPackageName()) + " · fonte " + sourceName() + " · video " + lastVideo
                + " · parte utile " + (u[2] - u[0]) + "×" + (u[3] - u[1]) + " [" + u[0] + "," + u[1] + "][" + u[2] + "," + u[3] + "]"
                + " · pannello " + fw + "×" + fh + " · " + p.text() + " · misura " + measuredHow
                + (e.source.equals("serie") ? "" : " · margini da " + e.source)
                + (barCut > 0 ? " · barra di CarPlay tolta " + barCut + " px" : "");
        if (!a.equals(lastFit)) {
            lastFit = a;
            Diag.putSettled("riquadro.adatta", a);
        }
    }

    private static volatile String lastFitText = "";

    /** Ultimo adattamento (per controllo.riquadroMappe). */
    public static String lastFit() {
        return lastFitText;
    }

    /** Riquadro aperto: si reimpagina subito (es. margini nuovi). */
    public static void relayoutActive() {
        NavWindow n = current == null ? null : current.get();
        if (n != null && n.projection != null) n.post(n::requestLayout);
    }

    /**
     * 1.4.1 (punto 1): cambio di stato della proiezione (telefono, sorgente, schermata): si rimisura la parte utile subito
     * e dopo 1, 3 e 10 s. Senza riquadro aperto non fa niente.
     */
    public static void remeasureActive(String why) {
        remeasureActive(why, false);
    }

    /**
     * 1.4.2 (punto 3): con reset = true (cambio CarPlay ↔ Android Auto o di telefono) la parte utile torna in attesa
     * («Collegamento…») e si rimisura da capo: mai la misura del collegamento di prima.
     */
    public static void remeasureActive(String why, boolean reset) {
        NavWindow n = current == null ? null : current.get();
        if (n == null || n.projection == null || n.vd == null) return;
        n.post(() -> {
            if (reset) {
                n.useful = null;
                n.barCut = 0;
                n.bandColors = null;
                n.confirm.reset();
                n.removeCallbacks(n.measureBar);
                n.measuredHow = "in attesa";
                n.lastPlace = null;
                n.requestLayout();
            }
            if (n.firstFrame) n.scheduleMeasures(why);
        });
    }

    // ---- 1.4.1 (punto 1): fonte della proiezione -------------------------------------------------------------------
    private String source;

    private String sourceName() {
        if (source == null && projection != null) source = sourceOf(getContext(), projection.getPackageName());
        return source == null ? "?" : source;
    }

    /**
     * «MG4Link» se il pacchetto com.allgo.app.androidauto è in realtà MG4Link (codice com.andrerinas.openheadunit, stesso
     * nome di pacchetto di AllGo), «AllGo» altrimenti. Si guardano solo i nomi delle schermate e dei servizi dichiarati.
     */
    static String sourceOf(Context c, String pkg) {
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(pkg,
                    android.content.pm.PackageManager.GET_ACTIVITIES | android.content.pm.PackageManager.GET_SERVICES);
            String v = pi.versionName == null ? "" : " " + pi.versionName;
            if (isOpenHeadunit(pi.applicationInfo == null ? null : pi.applicationInfo.className)) return "MG4Link" + v;
            if (pi.activities != null) for (android.content.pm.ActivityInfo a : pi.activities) if (isOpenHeadunit(a.name)) return "MG4Link" + v;
            if (pi.services != null) for (android.content.pm.ServiceInfo s : pi.services) if (isOpenHeadunit(s.name)) return "MG4Link" + v;
            return "AllGo" + v;
        } catch (Throwable e) {
            return "AllGo";
        }
    }

    static boolean isOpenHeadunit(String name) {
        return name != null && (name.contains("andrerinas") || name.contains("openheadunit"));
    }

    /** 1.3.9: Android Auto / CarPlay è nel riquadro con la prima immagine arrivata (per AaConnect). */
    public static boolean projectionRunning() {
        NavWindow n = current == null ? null : current.get();
        return n != null && n.projection != null && n.vd != null && n.firstFrame;
    }

    /** Larghezza salvata della barra per l'app (px dello schermo virtuale), 0 se nessuna. */
    static int savedBar(Context c, String pkg) {
        try {
            return c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).getInt("riquadroBarra_" + pkg, 0);
        } catch (Throwable e) {
            return 0;
        }
    }

    /** 1.4.2: parte utile con cui è stata salvata la barra («l,t,r,b»), null se non c'è. */
    static int[] savedBarUseful(Context c, String pkg) {
        try {
            String v = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).getString("riquadroBarraParte_" + pkg, "");
            String[] a = v.split(",");
            if (a.length != 4) return null;
            return new int[]{Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3])};
        } catch (Throwable e) {
            return null;
        }
    }

    static void saveBar(Context c, String pkg, int w, int[] u) {
        try {
            c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).edit().putInt("riquadroBarra_" + pkg, w)
                    .putString("riquadroBarraParte_" + pkg, u[0] + "," + u[1] + "," + u[2] + "," + u[3]).apply();
        } catch (Throwable ignored) {
        }
    }

    static final String[] BAR_WHY = {"misurata dai colori", "uso quella salvata con la stessa parte utile", "nessuna barra chiara nei colori: niente ritaglio",
            "Android Auto senza una barra chiara nei colori: niente ritaglio", "troppo larga (oltre 1/4): niente ritaglio",
            "parte utile non ancora misurata: niente ritaglio"};

    /**
     * Misura della barra (opzione «Nel riquadro solo la mappa», sul thread principale) e ritaglio nel riquadro. 1.4.2
     * (punto 3c): si fa SOLO dopo che la parte utile è misurata e non la cambia MAI (nella 1.4.1 la fissava allo schermo
     * virtuale intero e la fascia tornava). La larghezza salvata vale solo con la stessa parte utile dello stesso
     * pacchetto; su Android Auto si taglia solo con una misura chiara dai colori.
     */
    private final Runnable measureBar = () -> {
        android.content.ComponentName pj = NavWindow.this.projection;
        if (pj == null || vd == null || !new Prefs(getContext()).projBarCrop()) return;
        String p = pj.getPackageName();
        int[] u = useful;
        int measured = 0;
        String how = "";
        if (u != null) {
            try {
                android.graphics.Bitmap bm = NavWindow.this.tv.getBitmap(480, Math.max(1, Math.round(480f * vdH / vdW)));
                if (bm == null) throw new IllegalStateException("immagine non disponibile");
                int bw = bm.getWidth(), bh = bm.getHeight();
                int x0 = u[0] * bw / vdW, x1 = u[2] * bw / vdW, y0 = u[1] * bh / vdH, y1 = u[3] * bh / vdH;
                int cw = Math.max(1, x1 - x0), ch = Math.max(1, y1 - y0);
                int[] px = new int[cw * ch];
                bm.getPixels(px, 0, cw, x0, y0, cw, ch);
                bm.recycle();
                int e = TileMeasure.barEdge(px, cw, ch);
                measured = Math.round(e * (u[2] - u[0]) / (float) cw);
            } catch (Throwable ex) {
                how = "misura non riuscita (" + ex.getClass().getSimpleName() + ") · ";
            }
        }
        boolean carplay = TileConfig.appKey(p).equals("carplay");
        int saved = savedBar(getContext(), p);
        int[] cut = TileMeasure.barCut(u, measured, saved, savedBarUseful(getContext(), p), carplay);
        if (cut[1] == 0 && u != null && carplay) saveBar(getContext(), p, measured, u);
        int before = barCut;
        barCut = cut[0];
        if (barCut != before) requestLayout();
        Diag.putSettled("riquadro.barra", p + " · " + how + BAR_WHY[cut[1]] + (cut[0] > 0 ? " · tolti " + cut[0] + " px a sinistra solo nel riquadro (a tutto schermo la barra resta)" : "")
                + (measured > 0 ? " · misura " + measured + " px" : "") + (saved > 0 ? " · salvata " + saved + " px" : ""));
    };

    /**
     * 1.4.2 (punto 3): applica una lettura (sul thread principale). La parte utile la sceglie {@link TileMeasure#choose}
     * (SurfaceFlinger MENO le fasce trovate nei pixel dentro il suo rettangolo; mai lo schermo virtuale intero per
     * ripiego) e cambia solo se due letture di fila sono uguali. riquadro.superficie solo quando cambia.
     */
    void applyMeasure(String p, int dw, int dh, int[][] r, String err, long ms, int[] pix, int pw, int ph, String pixWhy) {
        if (vd == null || projection == null || !p.equals(projection.getPackageName())) return;
        String head = "proiezione " + p + " · fonte " + sourceName() + " · schermo virtuale " + dw + "×" + dh;
        int[] full = r == null ? null : r[1] != null ? r[1] : r[0];
        String video = full != null ? "[" + full[0] + "," + full[1] + "][" + full[2] + "," + full[3] + "]" : "non letto (" + (err == null ? "?" : err) + ")";
        boolean outside = full != null && (full[0] < -4 || full[1] < -4 || full[2] > dw + 4 || full[3] > dh + 4);
        TileMeasure.Result res = TileMeasure.choose(dw, dh, full, pix, pw, ph, bandColors, pixWhy.isEmpty() ? null : pixWhy);
        int[] use = confirm.offer(res.useful, useful);
        boolean changed = use != null;
        if (changed) {
            useful = use;
            bandColors = res.bands == null ? null : res.bands.color.clone();
            measuredHow = res.how;
            lastPlace = null;   // la riga riquadro.misura si riscrive con la parte utile nuova
            requestLayout();
        } else if (useful == null) {
            measuredHow = "in attesa";
        }
        lastVideo = video;
        // 1.4.2: controllo.riquadroMappe ✓ solo se l'ultima lettura non trova fasce rimaste nella parte mostrata
        lastSurfaceOk = (full == null || res.sf != null) && useful != null && TileMeasure.same(res.useful, useful);
        String bandsTxt = res.bands == null ? "pixel non letti" : res.bands.uniform ? "immagine tutta di un colore"
                : res.bands.text(pw > 0 ? dw / (float) pw : 1f, ph > 0 ? dh / (float) ph : 1f);
        int[] u = res.useful;
        String key = head + " · SurfaceFlinger " + video + (full != null && res.sf == null ? " (non credibile: ignorato)" : "")
                + " · fasce nei pixel: " + bandsTxt
                + (u == null ? "" : " · lettura [" + u[0] + "," + u[1] + "][" + u[2] + "," + u[3] + "]")
                + " · come " + res.how + (outside ? " · video più grande dello schermo virtuale (lo taglia l'app)" : "")
                + (useful == null ? " · parte utile: in attesa («Collegamento…»)"
                : " · parte utile [" + useful[0] + "," + useful[1] + "][" + useful[2] + "," + useful[3] + "]" + (changed ? " (nuova)" : confirm.pending() ? " (lettura diversa: si aspetta la conferma)" : ""));
        lastSurface = key + " · lettura " + ms + " ms · perché: " + measureWhy + (lastLayers.isEmpty() ? "" : " · strati: " + lastLayers);
        if (!key.equals(lastSurfaceKey)) {
            lastSurfaceKey = key;
            Diag.put("riquadro.superficie", lastSurface);
        }
        // 2.0.1 (punto 6): studio.proiezione con misura richiesta e misura reale del contenuto
        com.mg4.launcher.svc.ProjectionStudy.tile(p, dw, dh, vdDpi, full, outside ? "video più grande dello schermo virtuale"
                : full == null ? "video non letto" : useful == null ? "parte utile in attesa" : "immagine presente");
        // barra delle scorciatoie («solo la mappa», spenta di serie): solo dopo che la parte utile è misurata
        if (changed) {
            removeCallbacks(measureBar);
            if (new Prefs(getContext()).projBarCrop()) postDelayed(measureBar, BAR_CHECK_MS);
        }
    }

    private void start() {
        if (vd != null || surface == null || w <= 0 || h <= 0) return;
        if (projection != null) {
            startProjection();
            return;
        }
        long t0 = SystemClock.uptimeMillis();
        long pss0 = Debug.getPss();
        try {
            DisplayManager dm = (DisplayManager) getContext().getSystemService(Context.DISPLAY_SERVICE);
            vdW = w;
            vdH = h;
            vdDpi = density;
            vd = dm.createVirtualDisplay("mg4-navigatore", w, h, density, surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                            | FLAG_DESTROY_CONTENT_ON_REMOVAL);
            int id = vd.getDisplay().getDisplayId();
            pkg = target(getContext(), prefs);
            Intent i = pkg == null ? null : getContext().getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) throw new IllegalStateException("nessuna app di navigazione da mettere nel riquadro");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            launchIntent = new Intent(i);
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchDisplayId(id);
            getContext().startActivity(i, o.toBundle());
            current = new java.lang.ref.WeakReference<>(this);
            startedAt = SystemClock.uptimeMillis();
            lastKeepAlive = startedAt;
            lastFrameAt = 0;   // 2.0.2 (aggiunta M)
            revives = 0;
            noteRiquadro(pkg);
            initForwarder(id);
            Diag.put("pip.prova", "riuscita · " + pkg + " · schermo " + id + " · " + w + "×" + h + " · " + (SystemClock.uptimeMillis() - t0) + " ms");
            Diag.put("pip.stato", "navigatore nel riquadro");
            Diag.put("riquadro.app", pkg + " · schermo virtuale " + id + " · " + w + "×" + h + " · tocco "
                    + (prefs.pipTouchControl() ? (forwarder != null ? "comanda l'app (inoltro pronto)" : "apre a tutto schermo (inoltro non disponibile)")
                    : "apre a tutto schermo (scelto)") + " · attiva");
            removeCallbacks(watch);
            postDelayed(watch, JUMP_CHECK_MS);
            postDelayed(() -> Diag.put("pip.memoria", "launcher PSS " + pss0 / 1024 + " → " + Debug.getPss() / 1024
                    + " MB · superficie circa " + (w * h * 4 * 3) / (1024 * 1024) + " MB (3 buffer da " + w + "×" + h + ")"), 5000);
        } catch (Throwable e) {
            Diag.put("pip.prova", "rifiutata · " + pkg + " (" + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage())
                    + ") · " + w + "×" + h + " · " + (SystemClock.uptimeMillis() - t0) + " ms");
            release("prova rifiutata");
            if (pkg != null) prefs.setPipRefused(pkg);
            // con l'app scelta rifiutata resta il navigatore MG; senza niente l'opzione si spegne
            if (!available(getContext(), prefs)) prefs.setMapPanelWindow(false);
            listener.refused();
        }
    }

    /**
     * 1.0.8 (punto 18): Android Auto / CarPlay nel riquadro. 1.1.0: funzione vera. Se non parte entro 3 s (nessuna
     * immagine) o va in errore: riquadro normale e log; dopo 3 errori di fila HomeView sospende l'opzione fino al
     * prossimo avvio del launcher.
     */
    private void startProjection() {
        long t0 = SystemClock.uptimeMillis();
        startAt = t0;
        firstFrame = false;
        try {
            DisplayManager dm = (DisplayManager) getContext().getSystemService(Context.DISPLAY_SERVICE);
            // 1.3.7 (SWI69 #12): schermo virtuale grande quanto lo schermo dell'auto, l'immagine si riduce nel riquadro
            int[] sc = screen();
            boolean full = sc[0] > 0 && sc[1] > 0;
            vdW = full ? sc[0] : w;
            vdH = full ? sc[1] : h;
            vdDpi = full ? sc[2] : density;
            vd = dm.createVirtualDisplay("mg4-aa-riquadro", vdW, vdH, vdDpi, surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                            | FLAG_DESTROY_CONTENT_ON_REMOVAL);
            int id = vd.getDisplay().getDisplayId();
            pkg = projection.getPackageName();
            Intent i = new Intent(Intent.ACTION_MAIN).setComponent(projection).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchDisplayId(id);
            getContext().startActivity(i, o.toBundle());
            current = new java.lang.ref.WeakReference<>(this);
            initForwarder(id);   // 1.3.4: i tocchi vanno anche ad Android Auto / CarPlay (con "comanda l'app")
            Diag.put("aa.finestra", "fonte Launcher · avviata · schermo virtuale " + id + " " + vdW + "×" + vdH + " densità " + vdDpi
                    + " · " + projection.flattenToShortString() + " · riquadro " + w + "×" + h + " · "
                    + (SystemClock.uptimeMillis() - t0) + " ms · attesa della prima immagine (3 s)");
            removeCallbacks(noFrame);
            postDelayed(noFrame, START_TIMEOUT_MS);
            com.mg4.launcher.svc.ProjectionStudy.tile(pkg, vdW, vdH, vdDpi, null, "avviata, in attesa della prima immagine");   // 2.0.1 (punto 6)
        } catch (Throwable e) {
            com.mg4.launcher.svc.ProjectionStudy.tile(projection.getPackageName(), vdW, vdH, vdDpi, null, "errore " + e.getClass().getSimpleName());
            Diag.put("aa.finestra", "fonte Launcher · errore · " + projection.flattenToShortString() + " · " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage()) + " · " + w + "×" + h + " · riquadro normale");
            release("errore all'avvio");
            listener.refused();
        }
    }

    /** Chiude lo schermo virtuale: il navigatore che c'era sopra si chiude con lui, non va a tutto schermo. */
    public void release(String why) {
        removeCallbacks(pauseRelease);
        removeCallbacks(noFrame);
        measureGen++;
        measuring = false;
        removeCallbacks(measureBar);
        measuredHow = "in attesa";
        lastVideo = "non letto";
        lastSurfaceKey = "";
        if (projection != null && (useful != null || barCut != 0)) requestLayout();
        useful = null;
        barCut = 0;
        bandColors = null;
        confirm.reset();
        surfaceAt = 0;
        lastSurfaceOk = true;
        lastPlace = null;
        removeCallbacks(watch);
        forwarder = null;
        if (vd == null) return;
        try {
            vd.release();
        } catch (Throwable ignored) {
        }
        vd = null;
        Diag.put(projection != null ? "aa.finestra" : "pip.stato", "riquadro chiuso: " + why);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            removeCallbacks(pauseRelease);
            if (vd == null && surface != null) {
                removeCallbacks(startSettled);
                postDelayed(startSettled, SETTLE_MS);
            }
        } else {
            postDelayed(pauseRelease, PAUSE_RELEASE_MS);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(startSettled);
        release("riquadro tolto dalla home");
        // 1.4.3 (punto 1): se la TextureView è stata staccata senza ascoltatore (TextureSafe), la superficie si chiude qui
        if (surface != null) {
            try {
                surface.release();
            } catch (Throwable ignored) {
            }
            surface = null;
        }
        super.onDetachedFromWindow();
    }
}
