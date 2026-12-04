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
    private int w, h;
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
        addView(tv, new LayoutParams(-1, -1));
        setClickable(true);
        setOnClickListener(v -> openFullNow(projection != null ? "tocco: Android Auto/CarPlay a tutto schermo" : "tocco: navigatore a tutto schermo"));
        // 1.2.0: con "comanda l'app" un pulsantino nell'angolo apre a tutto schermo (solo app, non AA/CarPlay)
        if (projection == null && prefs.pipTouchControl()) {
            Theme t = Theme.current(c, prefs);
            fullBtn = new android.widget.ImageView(c);
            fullBtn.setImageResource(com.mg4.launcher.R.drawable.ic_open);
            fullBtn.setColorFilter(t.text);
            int pad = Ui.dp(c, 12);
            fullBtn.setPadding(pad, pad, pad, pad);
            fullBtn.setBackground(Ui.round(t.overlay, Ui.dp(c, 14)));
            fullBtn.setContentDescription(com.mg4.launcher.L.s(com.mg4.launcher.R.string.pip_full));
            fullBtn.setOnClickListener(v -> openFullNow("pulsante: a tutto schermo"));
            LayoutParams bl = new LayoutParams(Ui.dp(c, 56), Ui.dp(c, 56), android.view.Gravity.TOP | android.view.Gravity.END);
            bl.setMargins(0, Ui.dp(c, 12), Ui.dp(c, 12), 0);
            addView(fullBtn, bl);
        }
    }

    private void openFullNow(String why) {
        release(why);
        listener.openFull();
    }

    /** 1.2.0: con "comanda l'app" e l'inoltro pronto i tocchi vanno all'app nel riquadro (stesse coordinate: stessa misura). */
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        Object f = forwarder;
        java.lang.reflect.Method m = forwardEvent;
        if (projection == null && f != null && m != null && vd != null && prefs.pipTouchControl()) {
            MotionEvent c = MotionEvent.obtain(e);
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
        if (now - startedAt >= KEEP_ALIVE_MS && now - lastKeepAlive >= KEEP_ALIVE_MS && now - lastLauncherTouch >= 20_000
                && getWindowVisibility() == VISIBLE) keepAlive(now);
        postDelayed(watch, JUMP_CHECK_MS);
    }

    private long lastKeepAlive;

    private static android.app.Activity activityOf(Context c) {
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof android.app.Activity) return (android.app.Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** Ripresa dell'app nel riquadro: davanti sul suo schermo (onResume), poi il fuoco torna al launcher. */
    private void keepAlive(long now) {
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
                    if (a != null) {
                        android.app.ActivityManager am = (android.app.ActivityManager) getContext().getSystemService(Context.ACTIVITY_SERVICE);
                        am.moveTaskToFront(a.getTaskId(), 0);
                    }
                } catch (Throwable ignored) {
                }
                Diag.putQuiet("riquadro.app", pkg + " · ripresa (ogni 3 min) · attiva da " + (now - startedAt) / 60_000 + " min · "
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

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        w = width;
        h = height;
        surface = new Surface(st);
        start();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
        w = width;
        h = height;
        if (vd != null) vd.resize(width, height, DENSITY);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        release("superficie chiusa");
        if (surface != null) surface.release();
        surface = null;
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
        // 1.1.0: il primo fotogramma vuol dire che Android Auto / CarPlay è partito davvero nel riquadro
        if (projection == null || firstFrame || vd == null) return;
        firstFrame = true;
        removeCallbacks(noFrame);
        Diag.put("aa.finestra", "fonte Launcher · partita · " + nameOf() + " · " + w + "×" + h + " · prima immagine dopo "
                + (SystemClock.uptimeMillis() - startAt) + " ms");
        listener.started();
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
            vd = dm.createVirtualDisplay("mg4-navigatore", w, h, DENSITY, surface,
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
            vd = dm.createVirtualDisplay("mg4-aa-riquadro", w, h, DENSITY, surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                            | FLAG_DESTROY_CONTENT_ON_REMOVAL);
            int id = vd.getDisplay().getDisplayId();
            pkg = projection.getPackageName();
            Intent i = new Intent(Intent.ACTION_MAIN).setComponent(projection).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchDisplayId(id);
            getContext().startActivity(i, o.toBundle());
            current = new java.lang.ref.WeakReference<>(this);
            Diag.put("aa.finestra", "fonte Launcher · avviata · schermo virtuale " + id + " · " + projection.flattenToShortString()
                    + " · " + w + "×" + h + " · " + (SystemClock.uptimeMillis() - t0) + " ms · attesa della prima immagine (3 s)");
            removeCallbacks(noFrame);
            postDelayed(noFrame, START_TIMEOUT_MS);
        } catch (Throwable e) {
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
            if (vd == null && surface != null) start();
        } else {
            postDelayed(pauseRelease, PAUSE_RELEASE_MS);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        release("riquadro tolto dalla home");
        super.onDetachedFromWindow();
    }
}
