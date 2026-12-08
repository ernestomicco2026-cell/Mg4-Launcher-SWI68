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

        /** 1.3.7: «ingrandisci» ha spostato la proiezione sullo schermo principale: niente da riaprire (si controlla). */
        default void movedToMain() {
            openFull();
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
        // 1.3.4 (issue #59): la misura della TextureView la decide fitContent() (proiezioni: proporzioni dello schermo
        // dell'auto, centrata); lo sfondo del riquadro fa da bande nel colore del tema (non nero pieno)
        addView(tv, new LayoutParams(-1, -1, android.view.Gravity.CENTER));
        setBackgroundColor(Theme.current(c, prefs).map);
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
            LayoutParams bl = new LayoutParams(Ui.dp(c, 56), Ui.dp(c, 56), android.view.Gravity.TOP | android.view.Gravity.END);
            bl.setMargins(0, Ui.dp(c, 12), Ui.dp(c, 12), 0);
            addView(fullBtn, bl);
        }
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
            MotionEvent c = MotionEvent.obtain(e);
            c.offsetLocation(-tv.getLeft(), -tv.getTop());
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && (c.getX() < 0 || c.getY() < 0 || c.getX() >= tv.getWidth() || c.getY() >= tv.getHeight())) {
                c.recycle();
                return true;   // tocco sulle bande
            }
            // 1.3.7: schermo virtuale più grande del riquadro (proiezioni): il tocco si porta alla sua scala
            if (vdW > 0 && tv.getWidth() > 0 && tv.getHeight() > 0 && (vdW != tv.getWidth() || vdH != tv.getHeight())) {
                android.graphics.Matrix mx = new android.graphics.Matrix();
                mx.setScale(vdW / (float) tv.getWidth(), vdH / (float) tv.getHeight());
                c.transform(mx);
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

    // ---- 1.3.4 (issue #59): misura del contenuto nel riquadro ---------------------------------------------------

    /** Ultima misura (per il Controllo funzioni): null = nessun riquadro con un'app in questo avvio. */
    private static volatile String lastMeasure;
    private static volatile boolean lastMeasureOk;

    public static String lastMeasure() {
        return lastMeasure;
    }

    public static boolean lastMeasureOk() {
        return lastMeasureOk;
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
        Diag.put("riquadro.misura", m);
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
        if (fw > 0 && fh > 0 && (fw != fitW || fh != fitH)) {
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
            Diag.put(projection != null ? "aa.finestra" : "riquadro.app", "misura cambiata · riquadro " + width + "×" + height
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

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
        // 1.1.0: il primo fotogramma vuol dire che Android Auto / CarPlay è partito davvero nel riquadro
        if (projection == null || firstFrame || vd == null) return;
        firstFrame = true;
        removeCallbacks(noFrame);
        Diag.put("aa.finestra", "fonte Launcher · partita · " + nameOf() + " · schermo virtuale " + vdW + "×" + vdH
                + " · riquadro " + w + "×" + h + " · prima immagine dopo " + (SystemClock.uptimeMillis() - startAt) + " ms");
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
        super.onDetachedFromWindow();
    }
}
