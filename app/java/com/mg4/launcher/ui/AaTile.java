package com.mg4.launcher.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Riquadro del pannello mappe che mostra l'immagine disegnata da MG4Link.
 * <p>
 * Il launcher non disegna niente qui: presta al servizio di MG4Link una superficie e la sua
 * dimensione in pixel, e il servizio ci disegna sopra l'immagine di Android Auto (o la mappa
 * ridotta, secondo le sue impostazioni). Il velo scuro resta finché non arriva il primo
 * fotogramma, così non si vede mai un fotogramma fermo di una sessione precedente.
 * <p>
 * Protocollo (quello pubblico di MG4Link, permesso signature: vale per le app firmate con la
 * chiave platform, come questo launcher): transazione 1 = prestare la superficie (superficie,
 * binder di risposta, larghezza e altezza in pixel), transazione 2 = riprenderla, da chiamare
 * prima che la superficie venga distrutta; il servizio risponde sul binder con "immagine
 * presente / assente" e la dimensione che sta usando.
 * <p>
 * Se il servizio non c'è (MG4Link assente o troppo vecchio) il riquadro resta invisibile e il
 * pannello continua a mostrare la vista di serie.
 */
public final class AaTile extends FrameLayout {

    /* Fatti del protocollo, non implementazione: servizio, permesso e formato dei messaggi. */
    private static final String SERVICE_PACKAGE = "com.allgo.app.androidauto";
    private static final String SERVICE_ACTION = "com.allgo.app.androidauto.PROJECTION_TILE";
    private static final String IFACE_CALL = "com.allgo.app.androidauto.IProjectionTile";
    private static final String IFACE_BACK = "com.allgo.app.androidauto.IProjectionTileClient";
    private static final int CALL_LEND = 1;      // IBinder.FIRST_CALL_TRANSACTION
    private static final int CALL_RECLAIM = 2;   // IBinder.FIRST_CALL_TRANSACTION + 1
    private static final int BACK_PICTURE = 1;   // IBinder.FIRST_CALL_TRANSACTION

    /** Il servizio disegna alla dimensione del riquadro: un cambio di layout richiede un nuovo prestito. */
    private static final long RESIZE_DEBOUNCE_MS = 320L;
    /** Il collegamento è caduto (MG4Link aggiornato o fermato): si riprova fra poco. */
    private static final long RECONNECT_MS = 1500L;
    /** Servizio assente: non insistere a ogni evento. */
    private static final long QUIET_MS = 10000L;

    public interface Listener {
        /** Tocco sul riquadro: aprire Android Auto a tutto schermo. */
        void openFull();
    }

    /**
     * 1.1.0: MG4Link ha davvero il servizio del riquadro? Si guarda che il pacchetto dichiari un servizio per l'azione
     * PROJECTION_TILE (non il nome dell'app né la versione, che possono cambiare).
     */
    public static boolean available(Context c) {
        try {
            java.util.List<android.content.pm.ResolveInfo> l = c.getPackageManager().queryIntentServices(
                    new Intent(SERVICE_ACTION).setPackage(SERVICE_PACKAGE), 0);
            return l != null && !l.isEmpty();
        } catch (Throwable e) {
            return false;
        }
    }

    private final Context app;
    private final Listener listener;
    private final SurfaceView canvas;
    private final View veil;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Link link;

    /** Il riquadro deve mostrare la mappa (telefono collegato, pannello visibile). */
    private boolean wanted;
    /** Ultimo stato riferito dal servizio, per non ripetere lo stesso messaggio nei log. */
    private boolean picture;

    public AaTile(Context c, Theme t, Listener l) {
        super(c);
        app = c.getApplicationContext();
        listener = l;

        canvas = new SurfaceView(c);
        canvas.setVisibility(INVISIBLE);
        addView(canvas, new LayoutParams(-1, -1));

        veil = new View(c);
        // 1.1.0: segnaposto con la palette MG4 (fondo della mappa e testo secondario, giorno e notte)
        veil.setBackgroundColor(t.map);
        addView(veil, new LayoutParams(-1, -1));

        TextView veilLabel = Ui.text(c, com.mg4.launcher.L.s(com.mg4.launcher.R.string.aa_tile_label), 24, t.sub, Ui.MEDIUM);
        veilLabel.setGravity(Gravity.CENTER);
        addView(veilLabel, new LayoutParams(-1, -1));

        setOnClickListener(v -> {
            if (listener != null) listener.openFull();
        });

        link = new Link();

        canvas.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                link.surfaceReady(true);
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                link.surfaceResized(width, height);
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                link.surfaceReady(false);
            }
        });
    }

    /** Accende o spegne il riquadro: da spento il servizio viene lasciato, non solo nascosto. */
    public void shown(boolean on) {
        if (on == wanted) return;
        wanted = on;
        if (on) {
            setVisibility(VISIBLE);
            canvas.setVisibility(VISIBLE);
            link.connect();
            link.lendIfPossible();
        } else {
            ui.removeCallbacks(relend);
            link.reclaim();
            canvas.setVisibility(INVISIBLE);
            link.disconnect();
            setVisibility(INVISIBLE);
        }
    }

    /** MG4Link ha un'immagine sulla superficie: il velo non serve più. */
    private void picture(boolean present) {
        if (present != this.picture) com.mg4.launcher.svc.Diag.put("mappa.aa",
                present ? "immagine Android Auto presente" : "immagine Android Auto assente");
        this.picture = present;
        veil.setVisibility(present ? GONE : VISIBLE);
        // il velo è un figlio in più: la sua etichetta è il TextView sopra, entrambi vanno spenti
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child != canvas && child != veil) child.setVisibility(present ? GONE : VISIBLE);
        }
    }

    private final Runnable relend = new Runnable() {
        @Override
        public void run() {
            if (!link.isLent()) return;
            link.reclaim();
            link.lendIfPossible();
        }
    };

    @Override
    protected void onDetachedFromWindow() {
        shown(false);
        super.onDetachedFromWindow();
    }

    /**
     * Collegamento al servizio e scambio della superficie. Separato dalla vista: la vista si
     * occupa di cosa è visibile, questo oggetto di cosa è stato prestato a MG4Link.
     */
    private final class Link implements ServiceConnection {

        private IBinder service;
        private boolean connecting;
        private boolean surfaceUp;
        private boolean lent;
        private int lentW, lentH;
        private int nextW, nextH;
        private long quietUntil;

        private final IBinder backChannel = new Binder() {
            @Override
            public boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
                if (code != BACK_PICTURE) return super.onTransact(code, data, reply, flags);
                try {
                    data.enforceInterface(IFACE_BACK);
                    final boolean present = data.readInt() != 0;
                    data.readInt();
                    data.readInt();
                    ui.post(() -> {
                        if (lent) picture(present);
                    });
                } catch (Throwable ignored) {
                }
                return true;
            }
        };

        void connect() {
            if (service != null || connecting) return;
            long now = SystemClock.elapsedRealtime();
            if (now < quietUntil) return;
            try {
                connecting = app.bindService(new Intent(SERVICE_ACTION).setPackage(SERVICE_PACKAGE),
                        this, Context.BIND_AUTO_CREATE);
            } catch (Throwable e) {
                connecting = false;
            }
            if (!connecting) {
                quietUntil = now + QUIET_MS;
                com.mg4.launcher.svc.Diag.put("mappa.aa", "servizio del riquadro non disponibile");
                // niente servizio: il pannello torna la vista di serie
                wanted = false;
                ui.removeCallbacks(relend);
                canvas.setVisibility(INVISIBLE);
                setVisibility(INVISIBLE);
                picture(false);
            }
        }

        void disconnect() {
            ui.removeCallbacks(retry);
            if (!connecting && service == null) return;
            connecting = false;
            service = null;
            lent = false;
            try {
                app.unbindService(this);
            } catch (Throwable ignored) {
            }
        }

        boolean isLent() {
            return lent;
        }

        void surfaceReady(boolean up) {
            surfaceUp = up;
            if (up) lendIfPossible();
            else reclaim();
        }

        void surfaceResized(int width, int height) {
            nextW = width;
            nextH = height;
            ui.removeCallbacks(relend);
            if (!lent || width <= 0 || height <= 0) return;
            if (width == lentW && height == lentH) return;
            // il servizio disegna alla dimensione concordata: nuovo prestito dopo un attimo
            ui.postDelayed(relend, RESIZE_DEBOUNCE_MS);
        }

        void lendIfPossible() {
            IBinder s = service;
            if (s == null || !surfaceUp || lent || !wanted) return;
            SurfaceHolder holder = canvas.getHolder();
            Surface surface = holder.getSurface();
            if (surface == null || !surface.isValid()) return;
            android.graphics.Rect frame = holder.getSurfaceFrame();
            int w = frame != null && frame.width() > 0 ? frame.width() : canvas.getWidth();
            int h = frame != null && frame.height() > 0 ? frame.height() : canvas.getHeight();
            if (w <= 0 || h <= 0) return;
            Parcel call = Parcel.obtain();
            Parcel answer = Parcel.obtain();
            try {
                call.writeInterfaceToken(IFACE_CALL);
                call.writeInt(1);
                surface.writeToParcel(call, 0);
                call.writeStrongBinder(backChannel);
                call.writeInt(w);
                call.writeInt(h);
                s.transact(CALL_LEND, call, answer, 0);
                lent = true;
                lentW = w;
                lentH = h;
                int present = answer.readInt();
                com.mg4.launcher.svc.Diag.put("mappa.aa", "superficie prestata " + w + "x" + h + ", risposta " + present);
                // 1.3.4: misura data a MG4Link (la scala dell'immagine la decide MG4Link, che disegna a questa misura)
                com.mg4.launcher.svc.Diag.putSettled("riquadro.misura", "proiezione MG4Link (com.allgo.app.androidauto) · riquadro "
                        + getWidth() + "×" + getHeight() + " · data all'app " + w + "×" + h + " · scala decisa da MG4Link · bande nessuna");
                picture(present == 1);
            } catch (Throwable e) {
                lent = false;
            } finally {
                call.recycle();
                answer.recycle();
            }
        }

        /** Sincrono: quando torna, MG4Link non disegna più su questa superficie. */
        void reclaim() {
            IBinder s = service;
            if (s == null || !lent) return;
            lent = false;
            Parcel call = Parcel.obtain();
            Parcel answer = Parcel.obtain();
            try {
                call.writeInterfaceToken(IFACE_CALL);
                s.transact(CALL_RECLAIM, call, answer, 0);
                answer.readInt();
            } catch (Throwable ignored) {
            } finally {
                call.recycle();
                answer.recycle();
            }
        }

        private final Runnable retry = new Runnable() {
            @Override
            public void run() {
                if (!wanted) return;
                disconnect();
                connect();
                lendIfPossible();
            }
        };

        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = binder;
            connecting = true;
            lendIfPossible();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
            lent = false;
            picture(false);
        }

        @Override
        public void onBindingDied(ComponentName name) {
            ui.removeCallbacks(retry);
            ui.postDelayed(retry, RECONNECT_MS);
        }

        @Override
        public void onNullBinding(ComponentName name) {
            ui.removeCallbacks(retry);
            ui.postDelayed(retry, RECONNECT_MS);
        }
    }
}
