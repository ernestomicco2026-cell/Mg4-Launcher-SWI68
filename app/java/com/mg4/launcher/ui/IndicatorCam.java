// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import com.mg4.launcher.svc.Diag;
import com.mg4.launcher.svc.LevaFrecce;
import com.mg4.launcher.svc.TurnSignal;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * 1.2.2 (PR #56 di lukeet332, scritta su 1.1.1): la telecamera degli indicatori dentro il riquadro dell'auto.
 * <p>
 * Quando la leva è a sinistra o a destra, tutto il contenuto del riquadro (orologio, autonomia, batteria, auto) sfuma
 * nell'immagine della telecamera laterale e vi ritorna quando la leva si spegne. La telecamera la apre MG4 360, che la
 * possiede già: il launcher le presta la superficie di una {@link TextureView} grande quanto il riquadro e lei ci
 * disegna sopra il lato richiesto (14 = destro, 16 = sinistro). È il ponte "anteprima" di MG4 360, protetto dal
 * permesso signature {@code com.drivehub.kamera.permission.PREVIEW_TILE}, quindi funziona solo fra app firmate con la
 * chiave platform (come questo launcher).
 * <p>
 * Il client è scritto solo dal contratto documentato ({@code docs/PREVIEW_TILE_API.md} di MG4 360): bind esplicito del
 * componente, transazioni Binder con {@code getApiVersion} per prima, poi attach/detach, e interrogazioni
 * {@code frameAgeMs}/{@code isReady} per capire se le immagini arrivano davvero. La dissolvenza parte solo al primo
 * fotogramma <b>nuovo</b>, così non si vede mai un fotogramma fermo del turno precedente né un buco nero. Se il servizio
 * è occupato (l'app 360 sta mostrando la sua anteprima), se le immagini si fermano o se la telecamera non è
 * disponibile, il riquadro torna normale da solo e si riprova alla prossima freccia.
 * <p>
 * Il riquadro attivo è uno solo: {@link #releaseActive} lo chiude prima della retromarcia, del tasto 360 e delle
 * impostazioni, così la telecamera non resta mai accesa sopra un'altra schermata.
 * <p>
 * Provenienza: client scritto solo dal contratto documentato di MG4 360 (nomi, transazioni, parcel, codici di stato e
 * indici delle telecamere sono dati di interoperabilità); nessun codice o commento dell'app 360, che è GPL-3.0, è stato
 * copiato o tradotto.
 */
public final class IndicatorCam extends FrameLayout implements TextureView.SurfaceTextureListener {

    // =========================================================================================
    // Fatti del protocollo del ponte MG4 360 (docs/PREVIEW_TILE_API.md): tutto qui, così un cambio
    // dell'API è una modifica sola. Sono dati di interoperabilità, non codice dell'app 360.
    // =========================================================================================
    private static final String BRIDGE_PACKAGE = "com.drivehub.kamera";
    private static final String BRIDGE_SERVICE = "com.drivehub.kamera.camera.PreviewTileService";
    private static final String BRIDGE_ACTION = "com.drivehub.kamera.action.BIND_PREVIEW_TILE";
    /** Descrittore dell'interfaccia: prima parola di ogni parcel. */
    private static final String DESCRIPTOR = "com.drivehub.kamera.camera.PreviewTileService";

    private static final int API_VERSION = 1;
    private static final int TX_ATTACH = 1, TX_DETACH = 2, TX_FRAME_AGE_MS = 3, TX_IS_READY = 4, TX_API_VERSION = 5;
    /** Telecamere laterali: 16 = sinistra (lato guidatore), 14 = destra (lato passeggero). */
    private static final int CAM_LEFT = 16, CAM_RIGHT = 14;

    private static final int STATUS_OK = 0;
    private static final int STATUS_INVALID_ARGUMENT = -1;
    private static final int STATUS_BUSY = -2;
    private static final int STATUS_BLOCKED = -3;
    private static final int STATUS_CAMERA_UNAVAILABLE = -4;
    private static final int STATUS_NOT_OWNER = -5;
    private static final int STATUS_PERMISSION_DENIED = -6;
    private static final int STATUS_INTERNAL_ERROR = -7;
    /** Solo nostro: il bind è fallito, il servizio non c'è o è troppo vecchio. */
    private static final int STATUS_BIND_FAILED = -100;
    /** 1.3.4, solo nostro: MG4 Vista dice "non disponibile" (esito 2 o stato 4): non si riprova in questa accensione. */
    private static final int STATUS_VISTA_UNAVAILABLE = -101;

    // =========================================================================================
    // 1.3.4: anteprima di MG4 Vista (com.mg4.cam360), scritta solo dal suo contratto docs/ANTEPRIMA_API.md
    // (versione 1). Ogni risposta: readException, poi i valori. Nessun codice di altre app.
    // =========================================================================================
    private static final String VISTA_PACKAGE = "com.mg4.cam360";
    private static final String VISTA_SERVICE = "com.mg4.cam360.Anteprima";
    private static final String VISTA_DESCRIPTOR = "com.mg4.vista.anteprima";
    private static final int VISTA_API = 1;
    private static final int VX_VERSION = 1, VX_SHOW = 2, VX_HIDE = 3, VX_STATE = 4;
    /** Esiti di MOSTRA. */
    private static final int VE_OK = 0, VE_BUSY = 1, VE_UNAVAILABLE = 2, VE_BAD_SIDE = 3, VE_BAD_SURFACE = 4;
    /** Stati di STATO. */
    private static final int VS_READY = 2, VS_BUSY = 3, VS_UNAVAILABLE = 4, VS_ERROR = 5;
    /** Lati di MOSTRA. */
    private static final int VISTA_LEFT = 1, VISTA_RIGHT = 2;
    /** Accensione (boot id) in cui MG4 Vista ha detto "non disponibile" o non ha risposto: lì si usa l'altra app. */
    private static volatile String vistaOffBoot = "";
    private static volatile String vistaOffWhy = "";

    // =========================================================================================
    // Formato e orientamento del fotogramma (docs/PREVIEW_TILE_API.md, "Frame format").
    // =========================================================================================
    /** Il servizio produce 720x240 RGBA (un campo del sensore), non ruotato e non specchiato. */
    private static final int FRAME_W = 720, FRAME_H = 240;
    /** Vista nella direzione di marcia: sinistra -90 (antioraria), destra +90 (oraria). */
    private static final float ROTATION_LEFT = 0f, ROTATION_RIGHT = 0f;
    /**
     * true = riempie il riquadro ritagliando al centro, false = tutto il fotogramma con le bande.
     * Attenzione: con il fotogramma 720x240 ruotato di 90° resterebbe visibile solo la fascia centrale
     * (~26% dell'altezza) del riquadro 720x566; da valutare sulla macchina (rischio R-03 del piano).
     */
    private static final boolean COVER = true;

    // =========================================================================================
    // Tempi
    // =========================================================================================
    private static final long POLL_MS = 100;
    private static final long WATCH_MS = 500;
    private static final long FADE_IN_MS = 200, FADE_OUT_MS = 250;
    /** Un'attesa breve prima di tornare al riquadro: la freccia dura poco e non deve far lampeggiare. */
    private static final long HIDE_DELAY_MS = 400, MIN_ON_MS = 700;
    /** Dopo un attach riuscito il servizio deve mandare il primo fotogramma: oltre, si rinuncia. */
    private static final long FIRST_FRAME_MS = 2500;
    /** attach è sincrono e può bloccare (apertura telecamera): oltre questo tempo il servizio è fermo. */
    private static final long ATTACH_TIMEOUT_MS = 6000;
    /** Il servizio dichiara "pronto" se ha mandato un fotogramma negli ultimi 1500 ms. */
    private static final long STALE_FRAME_MS = 1500;
    /** Attaccati ma senza immagini per troppo: si stacca e si riprova con la prossima freccia. */
    /** Riprova mentre la leva resta accesa (servizio occupato): attesa crescente, poi si rinuncia. */
    private static final long RETRY_MS = 900;
    /** Errore o rinuncia: il prossimo tentativo solo con un nuovo fronte della leva. */
    private static final long QUIET_ATTACH_MS = 15000;
    /** Servizio assente/vecchio: non insistere a ogni giro. */
    private static final long BIND_QUIET_MS = 10000;
    private static final long RECONNECT_MS = 1500;
    /** Chiusura volontaria (retromarcia, tasto 360): non riaprire subito. */
    private static final long ABORT_QUIET_MS = 30000;

    // =========================================================================================
    // Stato
    // =========================================================================================
    private static final int S_IDLE = 0;        // in ascolto della leva
    private static final int S_ATTACHING = 1;   // attach in corso
    private static final int S_WAIT_FRAME = 2;  // attaccata, aspettiamo il primo fotogramma
    private static final int S_SHOWN = 3;       // telecamera visibile nel riquadro
    private static final int S_STALE = 4;       // attaccata ma immagini ferme: si vede il riquadro

    /** Riquadro attivo (al massimo uno): le altre telecamere lo fanno chiudere prima di aprirsi. */
    private static java.lang.ref.WeakReference<IndicatorCam> current;

    private final Context app;
    private TextureView tv;
    /** Tutto il contenuto del riquadro: sfuma insieme, non solo l'auto. */
    private final View content;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Link link = new Link();
    /** 2.0.5: sempre lo stesso ascoltatore, così chi smette toglie solo sé stesso. */
    private final LevaFrecce.Ascolto leva = this::onLampEvent;

    private boolean started;
    private int state = S_IDLE;

    /** Leva letta nell'ultimo giro: serve a riconoscere il fronte. */
    private int signal = TurnSignal.OFF;
    /** 1.3.5 (come SWI69 0.6.5): ultima leva letta e quando (elapsedRealtime), per la figura dell'auto. */
    private static volatile int lastLever = -1;
    private static volatile long lastLeverAt;

    /** 1.3.5: leva letta da meno di 2 s dalla telecamera delle frecce, altrimenti -1 (non si sa). */
    public static int lastLever() {
        return SystemClock.elapsedRealtime() - lastLeverAt < 2000 ? lastLever : -1;
    }
    /** Lato che il riquadro dovrebbe mostrare adesso (0 = nessuno). */
    private int neededSide;
    /** Lato attaccato al servizio (0 = nessuno). */
    private int attachedSide;
    /** Generazione dell'attach: i risultati arrivati in ritardo si buttano. */
    private int attachGen;
    private long attachSentAt, attachOkAt;
    private long onSince, retrySince;
    private int retryCount;
    private long nextAttachAt, quietUntil, lastEventAt;
    private int staleCount;
    private long staleSince, framesAtStale;

    private boolean cameraShown;
    /** Un attach è stato chiesto e non ancora annullato da un detach. */
    private boolean attachIssued;
    /** Il detach è in corso: la superficie si rilascia solo dopo. */
    private boolean detachPending;
    /** Fotogrammi visti dalla TextureView (cresce a ogni immagine nuova). */
    private long framesSeen, framesAtAttach;

    private Surface surface;
    private TextureView frozenTv;
    private Surface frozenSurface;
    private int surfaceW, surfaceH;

    /** Nuova TextureView per ogni attivazione: una superficie riusata dopo il detach non è più scrivibile. */
    private TextureView newPreviewView() {
        TextureView v = new TextureView(getContext());
        v.setAlpha(0f);
        v.setVisibility(VISIBLE);
        v.setSurfaceTextureListener(this);
        v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.setTag(TextureSafe.KEEP);   // 1.4.4 (dalla SWI132 0.6.4): si stacca con il suo ascoltatore (onSurfaceTextureDestroyed)
        return v;
    }

    private void discardPreviewView() {
        clearFrozenView();
        TextureView old = tv;
        tv = null;
        surface = null;
        surfaceW = surfaceH = 0;
        if (old == null) return;
        old.setSurfaceTextureListener(null);
        if (old.getParent() != this) return;
        // 1.4.3 (punto 1): dentro onSurfaceTextureDestroyed la TextureView si sta già staccando; toglierla adesso la
        // staccherebbe due volte (NullPointerException di Android 9 su SurfaceTexture.release): si toglie dopo
        if (inSurfaceDestroy) post(() -> {
            if (old.getParent() == this) removeView(old);
        });
        else removeView(old);
    }

    /** 1.4.3 (punto 1): true mentre si è dentro onSurfaceTextureDestroyed. */
    private boolean inSurfaceDestroy;

    /** Per il cambio lato: il fotogramma vecchio resta congelato sopra/sotto mentre la nuova vista parte. */
    private void freezeView() {
        clearFrozenView();
        frozenTv = tv;
        frozenSurface = surface;
        tv = null;
        surface = null;
        surfaceW = surfaceH = 0;
    }

    private void clearFrozenView() {
        TextureView old = frozenTv;
        Surface oldSurface = frozenSurface;
        frozenTv = null;
        frozenSurface = null;
        if (old != null) {
            old.setSurfaceTextureListener(null);
            if (old.getParent() == this) {
                if (inSurfaceDestroy) post(() -> {   // 1.4.3 (punto 1): mai due distacchi della stessa vista
                    if (old.getParent() == this) removeView(old);
                });
                else removeView(old);
            }
        }
        if (oldSurface != null) oldSurface.release();
    }

    public IndicatorCam(Context c, View contentView) {
        super(c);
        app = c.getApplicationContext();
        content = contentView;
        tv = newPreviewView();
        addView(tv, new LayoutParams(-1, -1));
        setFocusable(false);
        setOnClickListener(v -> {
            // la telecamera copre i comandi del riquadro (ricarica, energia): il tocco non deve arrivare sotto
        });
        setOnLongClickListener(v -> content.performLongClick());   // pressione lunga = impostazioni, come prima
        // a riquadro normale i tocchi passano al contenuto; solo mentre la telecamera è visibile il velo li prende
        // (dopo i listener: setOnClickListener/setOnLongClickListener renderebbero la vista toccabile)
        touchable(false);
        current = new java.lang.ref.WeakReference<>(this);
    }

    /** 1.2.2: un'app 360 con l'anteprima è installata (1.3.4: com.drivehub.kamera oppure MG4 Vista). */
    public static boolean bridgeInstalled(Context c) {
        return Cam360.installed(c, BRIDGE_PACKAGE) || vistaInstalled(c);
    }

    /** 1.3.4: solo l'altra app 360 (com.drivehub.kamera). */
    public static boolean otherInstalled(Context c) {
        return Cam360.installed(c, BRIDGE_PACKAGE);
    }

    /** 1.3.4: MG4 Vista installata. */
    public static boolean vistaInstalled(Context c) {
        return Cam360.installed(c, VISTA_PACKAGE);
    }

    /** 1.2.2: nome dell'app 360 come lo mostra Android (per il testo dell'impostazione): quella che si userà. */
    public static String bridgeLabel(Context c) {
        return Cam360.label(c, useVista(c) ? VISTA_PACKAGE : BRIDGE_PACKAGE);
    }

    /** 1.3.4: nomi per la scelta della fonte: [MG4 Vista, altra app]. */
    public static String[] sourceLabels(Context c) {
        return new String[]{Cam360.label(c, VISTA_PACKAGE), Cam360.label(c, BRIDGE_PACKAGE)};
    }

    /**
     * 1.3.4: si usa MG4 Vista? Automatica = MG4 Vista se c'è (e in questa accensione non ha detto "non disponibile"),
     * altrimenti l'altra app. Scelta a mano: quella, se è installata; se non lo è, l'altra.
     */
    static boolean useVista(Context c) {
        boolean vista = vistaInstalled(c), other = otherInstalled(c);
        if (!vista) return false;
        if (!other) return true;
        String src = new Prefs(c).indSource();
        if (Prefs.IND_OTHER.equals(src)) return false;
        if (Prefs.IND_VISTA.equals(src)) return true;
        return !com.mg4.launcher.svc.BlackBox.bootIdNow().equals(vistaOffBoot);
    }

    /** 1.3.4: MG4 Vista non va usata in questa accensione (non disponibile, bind fallito, API assente). */
    private static void vistaOff(String why) {
        vistaOffBoot = com.mg4.launcher.svc.BlackBox.bootIdNow();
        vistaOffWhy = why;
    }

    /** 1.3.4: riga barra.anteprima solo quando cambia fonte, versione o esito/stato (l'età è quella del momento). */
    private static String lastAnteprima = "";

    private static void anteprima(String pkg, int api, String what, long ageMs) {
        String key = pkg + "|" + api + "|" + what;
        if (key.equals(lastAnteprima)) return;
        lastAnteprima = key;
        Diag.put("barra.anteprima", "fonte " + pkg + " · versione API " + (api < 0 ? "—" : String.valueOf(api)) + " · " + what
                + " · età fotogramma " + (ageMs < 0 ? "—" : ageMs + " ms"));
    }

    /** Un'altra telecamera si apre (tasto 360, retromarcia, impostazioni): chiude il riquadro senza riaprirlo subito. */
    public static void releaseActive(String why) {
        releaseActive(why, ABORT_QUIET_MS);
    }

    public static void releaseActive(String why, long quietMs) {
        IndicatorCam c = current == null ? null : current.get();
        if (c != null) c.abort(why, quietMs);
    }

    private void abort(String why, long quietMs) {
        quietUntil = SystemClock.elapsedRealtime() + quietMs;
        signal = TurnSignal.OFF;
        Diag.put("indicatore.camera", "chiusa per " + why);
        releaseIndication(true);
    }

    // =========================================================================================
    // Ciclo di vita
    // =========================================================================================

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        link.shutdown();
        if (current != null && current.get() == this) current = null;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) start();
        else stop();
    }

    /** Riquadro visibile: si collega al ponte e si aspetta la leva. */
    private void start() {
        if (started) return;
        started = true;
        if (!new Prefs(app).indCam()) {
            Diag.put("indicatore.camera", "spenta dalle impostazioni");
            return;
        }
        if (!bridgeInstalled(app)) {   // 1.2.2: senza l'app 360 il riquadro resta com'è
            Diag.put("indicatore.camera", "app 360 assente · spenta");
            return;
        }
        if (link.isDisabled()) {
            Diag.put("indicatore.camera", "anteprima laterale non disponibile · spenta");
            return;
        }
        Diag.put("indicatore.camera", "in ascolto della leva");
        // tornando sulla home con la leva già accesa il primo giro deve accorgersene
        signal = TurnSignal.OFF;
        quietUntil = 0;
        link.setWanted(true);
        lastEventAt = 0;
        ui.post(poll);
        LevaFrecce.ascolta(app, leva);
    }

    /** Riquadro non più visibile: si stacca, si chiude il collegamento e si ridà tutto al riquadro. */
    private void stop() {
        if (!started) return;
        started = false;
        quietUntil = 0;
        lastEventAt = 0;
        LevaFrecce.smetti(leva);
        releaseIndication(true);
        ui.removeCallbacks(poll);
        ui.removeCallbacks(watch);
        ui.removeCallbacks(hide);
        ui.removeCallbacks(hideOverlay);
        link.setWanted(false);
    }

    /** La leva è la nostra fonte: evento quando disponibile, altrimenti un giro di polling. */
    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            if (!cardOnScreen()) {
                // pagina App o riquadro fuori schermo: niente telecamera che non si vede
                if (neededSide != 0 || attachIssued) releaseIndication(true);
                ui.postDelayed(this, nextPollMs());
                return;
            }
            link.ensureBound();
            long now = SystemClock.elapsedRealtime();
            if (now < quietUntil) {   // errore o chiusura volontaria: la leva non si registra
                ui.postDelayed(this, nextPollMs());
                return;
            }
            // Con il callback CarLampManager gli eventi arrivano subito; il polling resta solo
            // come fallback e come controllo periodico se un evento va perso.
            int lever = (LevaFrecce.inAscolto() && now - lastEventAt < 1500) ? signal : TurnSignal.read();
            lastLever = lever;   // 1.3.5: la figura dell'auto la riusa in marcia (nessuna lettura in più)
            lastLeverAt = SystemClock.elapsedRealtime();
            Diag.putQuiet("indicatore.leva", String.valueOf(lever));   // 1.2.2: solo valore, niente riga a ogni giro
            if (lever != signal) {
                signal = lever;
                try {
                    onSignal(lever);
                } catch (Throwable t) {
                    Diag.put("indicatore.errore", "leva: " + t);
                }
            } else if (neededSide != 0 && state == S_IDLE && now >= nextAttachAt) {
                try {
                    attachNow();   // servizio collegato dopo, oppure si riprova dopo BUSY/BLOCKED
                } catch (Throwable t) {
                    Diag.put("indicatore.errore", "attach: " + t);
                }
            }
            ui.postDelayed(this, nextPollMs());
        }
    };

    private long nextPollMs() {
        return LevaFrecce.inAscolto() ? 1000 : POLL_MS;
    }

    /** Evento dal CarLampManager: il più recente vince e non passa dal polling. */
    private void onLampEvent(int value) {
        if (!started) return;
        long now = SystemClock.elapsedRealtime();
        int lever = value < 0 || value > TurnSignal.HAZARD ? TurnSignal.OFF : value;
        lastEventAt = now;
        lastLever = lever;
        lastLeverAt = now;
        if (now < quietUntil) return;
        Diag.putQuiet("indicatore.leva", "evento=" + lever);
        if (lever == signal) return;
        signal = lever;
        try {
            onSignal(lever);
        } catch (Throwable t) {
            Diag.put("indicatore.errore", "evento: " + t);
        }
    }

    private void onSignal(int lever) {
        if (lever == TurnSignal.HAZARD) return;   // quattro frecce: si lascia com'è, non è una svolta
        // 1.4.1 (punto 10a): con la leva in R la telecamera delle frecce non si apre mai
        if (lever != TurnSignal.OFF && com.mg4.launcher.svc.RetroNet.reverseNow()) {
            signal = TurnSignal.OFF;
            return;
        }
        if (lever == TurnSignal.OFF) {
            scheduleHide();
            return;
        }
        int side = lever == TurnSignal.LEFT ? CAM_LEFT : CAM_RIGHT;
        ui.removeCallbacks(hide);
        if (neededSide == side) return;
        long now = SystemClock.elapsedRealtime();
        if (neededSide == 0) onSince = now;
        retrySince = now;
        retryCount = 0;
        nextAttachAt = 0;
        neededSide = side;
        Diag.put("indicatore.camera", side == CAM_LEFT ? "sinistra" : "destra");
        // Cambio lato con feed già visibile: il fotogramma precedente resta congelato e la nuova
        // vista parte su una superficie nuova (riusare la vecchia fa fallire il lock nativo).
        if (cameraShown && attachedSide != 0 && attachedSide != side) {
            freezeView();
            state = S_IDLE;
            attachedSide = 0;
            nextAttachAt = 0;
        }
        attachNow();
    }

    /** La freccia si è spenta: si tiene l'immagine ancora per un attimo (min-on), poi si torna al riquadro. */
    private void scheduleHide() {
        if (neededSide == 0) return;
        ui.removeCallbacks(hide);
        long waited = SystemClock.elapsedRealtime() - onSince;
        ui.postDelayed(hide, HIDE_DELAY_MS + Math.max(0, MIN_ON_MS - waited));
    }

    private final Runnable hide = new Runnable() {
        @Override
        public void run() {
            // Qui la leva è ancora spenta (un nuovo onSignal avrebbe rimosso questo runnable):
            // neededSide resta il lato attivo finché releaseIndication non lo azzera, quindi il
            // controllo giusto è "già rilasciato" (== 0), non "ancora attivo".
            if (!started || neededSide == 0) return;
            releaseIndication(false);
        }
    };

    /** Chiude l'indicazione: si torna al riquadro e si stacca la telecamera (il detach è sincrono sul worker). */
    private void releaseIndication(boolean immediate) {
        ui.removeCallbacks(watch);
        ui.removeCallbacks(hide);
        neededSide = 0;
        attachedSide = 0;
        state = S_IDLE;
        attachGen++;   // i risultati in volo non valgono più
        fadeCameraOut(immediate);
        requestDetach();
        final Surface old = surface;
        discardPreviewView();
        if (old != null) link.detachAsync(old::release);
    }

    /** Errore o servizio occupato: il riquadro torna normale e si riprova alla prossima freccia. */
    private void giveUp(String why) {
        Diag.put("indicatore.camera", why + " · riquadro normale");
        quietUntil = SystemClock.elapsedRealtime() + QUIET_ATTACH_MS;
        releaseIndication(false);
    }

    /**
     * Errore temporaneo mentre la leva è ancora accesa: si torna al riquadro ma si continua a
     * riprovare (nessun cooldown), così la telecamera ricompare da sola appena è di nuovo libera.
     * Usato per errori transitori del ponte, immagini mancanti/ferme e servizio che non risponde.
     */
    private void retryWhileIndicating(String why, long delayMs) {
        int want = signal == TurnSignal.LEFT ? CAM_LEFT : signal == TurnSignal.RIGHT ? CAM_RIGHT : 0;
        Diag.put("indicatore.camera", why + " · riprovo");
        releaseIndication(false);   // nasconde e stacca; il poll continua a leggere la leva
        neededSide = want;
        if (want == 0) return;
        state = S_IDLE;
        attachedSide = 0;
        retryCount = Math.min(6, retryCount + 1);
        long wait = Math.max(delayMs, RETRY_MS * Math.min(6, retryCount));
        nextAttachAt = SystemClock.elapsedRealtime() + wait;
    }

    /** Errore temporaneo (BUSY/BLOCKED): la leva è ancora accesa, si riprova fra poco. */
    private void retryLater(long now, String why) {
        state = S_IDLE;
        attachedSide = 0;
        retryCount = Math.min(6, retryCount + 1);
        nextAttachAt = now + RETRY_MS * Math.min(6, retryCount);
        Diag.put("indicatore.camera", why + " · riprovo");
    }

    // =========================================================================================
    // Attach / detach
    // =========================================================================================

    private void attachNow() {
        if (!started || neededSide == 0) return;
        // Un nuovo segnale può arrivare mentre è ancora in coda la chiusura della dissolvenza
        // precedente: nascondere la TextureView in quel momento distacca la telecamera appena
        // attaccata. La chiusura in coda non deve mai vincere su un nuovo attach.
        ui.removeCallbacks(hideOverlay);
        long now = SystemClock.elapsedRealtime();
        if (now < nextAttachAt) return;
        final int side = neededSide;
        if (state == S_ATTACHING) return;
        if (attachedSide == side && (state == S_WAIT_FRAME || state == S_SHOWN || state == S_STALE)) return;
        if (!link.ready()) return;   // servizio/API non ancora disponibili: ci pensa il giro dopo
        // 1.3.4: MG4 Vista ha già detto "non disponibile" in questa accensione: non si riprova a ogni freccia
        if (link.vista && com.mg4.launcher.svc.BlackBox.bootIdNow().equals(vistaOffBoot)) return;
        if (tv == null) {
            tv = newPreviewView();
            int index = frozenTv != null ? indexOfChild(frozenTv) + 1 : 0;
            addView(tv, index, new LayoutParams(-1, -1));
            return;   // onSurfaceTextureAvailable crea la Surface e riattacca
        }
        if (tv.getVisibility() != VISIBLE) {
            // la superficie nasce quando la vista è visibile: appena c'è, onSurfaceTextureAvailable riprova
            tv.setVisibility(VISIBLE);
            if (surface == null) return;
        }
        if (detachPending) return;   // si aspetta il detach vecchio prima di riusare una superficie nuova
        Surface s = surface;
        int w = surfaceW, h = surfaceH;
        if (w <= 0 || h <= 0) {
            w = tv.getWidth();
            h = tv.getHeight();
        }
        if (s == null || !s.isValid() || w <= 0 || h <= 0) return;
        applyTransform(side);
        attachGen++;
        final int gen = attachGen;
        state = S_ATTACHING;
        attachSentAt = now;
        attachedSide = 0;
        attachIssued = true;
        framesAtAttach = framesSeen;   // il primo fotogramma deve essere successivo a questo attach
        vistaFrames = -1;
        vistaFreshAt = now;
        link.attachAsync(side, gen, s, w, h);
        ui.removeCallbacks(watch);
        ui.postDelayed(watch, WATCH_MS);
    }

    /** Stacca se c'è un attach da annullare. Il detach non blocca mai il thread grafico. */
    private void requestDetach() {
        if (!attachIssued) return;
        attachIssued = false;
        detachPending = true;
        link.detachAsync(() -> detachPending = false);
    }

    private void onAttachResult(int gen, int side, int status) {
        if (gen != attachGen) return;   // risultato di un attach ormai vecchio
        long now = SystemClock.elapsedRealtime();
        long latency = now - attachSentAt;
        if (status != STATUS_OK) {
            Diag.put("indicatore.bridge", "attach " + side + " → " + status + " · " + latency + " ms");
        }
        if (status == STATUS_OK) {
            attachedSide = side;
            state = S_WAIT_FRAME;
            attachOkAt = now;
            staleCount = 0;
            framesAtAttach = framesSeen;
            Diag.put("indicatore.camera", (side == CAM_LEFT ? "sinistra" : "destra") + " attaccata · " + latency + " ms");
            return;
        }
        if (status == STATUS_VISTA_UNAVAILABLE) {
            // 1.3.4: auto senza 360°, anteprima spenta in MG4 Vista o motore bloccato: una volta per accensione basta;
            // se c'è l'altra app 360 si passa a lei
            vistaOff("non disponibile");
            giveUp("MG4 Vista: anteprima non disponibile");
            if (otherInstalled(app)) link.rebind();
            return;
        }
        if (status == STATUS_PERMISSION_DENIED) {
            link.disable("permesso signature negato · funzione spenta");
            giveUp("permesso negato");
            started = false;               // funzione spenta per questo processo: si smette di leggere la leva
            ui.removeCallbacks(poll);
            return;
        }
        if (status == STATUS_NOT_OWNER) {
            // stato di attacco vecchio: si stacca e si riprova una volta
            attachIssued = true;
            requestDetach();
            if (retryCount < 1) {
                retryLater(now, "stato di attacco non valido");
                return;
            }
            giveUp("stato di attacco non valido");
            return;
        }
        if (status == STATUS_BUSY || status == STATUS_BLOCKED) {
            // l'app 360 sta mostrando la sua anteprima (o la telecamera è occupata): si riprova mentre la leva è accesa
            retryLater(now, status == STATUS_BUSY ? "anteprima occupata" : "telecamera occupata");
            return;
        }
        if (status == STATUS_INVALID_ARGUMENT) {
            giveUp("richiesta di anteprima non valida");
            return;
        }
        if (status == STATUS_CAMERA_UNAVAILABLE) {
            retryWhileIndicating("telecamera laterale non disponibile", 700);
            return;
        }
        if (status == STATUS_BIND_FAILED) {
            retryWhileIndicating("servizio MG4 360 perso", 900);
            return;
        }
        // -7 errore interno del servizio: transitorio, si continua a riprovare mentre la leva è accesa
        retryWhileIndicating("errore dell'anteprima MG4 360 (" + status + ")", 900);
    }

    // =========================================================================================
    // Guardiano delle immagini
    // =========================================================================================

    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            long now = SystemClock.elapsedRealtime();
            if (state == S_ATTACHING) {
                if (now - attachSentAt > ATTACH_TIMEOUT_MS) {
                    retryWhileIndicating("il servizio non risponde", 900);
                    return;
                }
                ui.postDelayed(this, WATCH_MS);
                return;
            }
            if (state == S_WAIT_FRAME || state == S_SHOWN || state == S_STALE) {
                final int gen = attachGen, side = attachedSide;
                ui.postDelayed(this, WATCH_MS);
                link.queryAsync(gen, side);
            }
        }
    };

    /** 1.3.4: fotogrammi disegnati da MG4 Vista all'ultimo STATO (-1 = non ancora letto) e ultimo fotogramma nuovo. */
    private long vistaFrames = -1, vistaFreshAt;
    /** 1.3.4: oltre 1,5 s senza fotogrammi nuovi da MG4 Vista: NASCONDI e riquadro normale (contratto). */
    private static final long VISTA_STALE_MS = 1500;

    /** 1.3.4: risposta di STATO di MG4 Vista ({stato, lato, età, fotogrammi}, null = nessuna risposta). */
    private void onVistaState(int gen, int side, long[] st) {
        if (gen != attachGen || !started || side == 0 || side != attachedSide) return;
        if (st == null) {
            onFrameQuery(gen, side, -1L, false);
            return;
        }
        int stato = (int) st[0];
        if (stato == VS_ERROR) {
            giveUp("MG4 Vista: errore delle telecamere");
            return;
        }
        if (stato == VS_BUSY) {
            giveUp("MG4 Vista occupata");
            return;
        }
        if (stato == VS_UNAVAILABLE) {
            vistaOff("non disponibile (stato 4)");
            giveUp("MG4 Vista: anteprima non disponibile");
            if (otherInstalled(app)) link.rebind();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        // fotogrammi che crescono rispetto all'ultimo STATO (il primo dopo MOSTRA vale se è già sopra zero)
        boolean grew = vistaFrames < 0 ? st[3] > 0 : st[3] > vistaFrames;
        vistaFrames = st[3];
        boolean fresh = stato == VS_READY && grew;
        if (fresh) vistaFreshAt = now;
        if ((state == S_SHOWN || state == S_STALE) && now - vistaFreshAt > VISTA_STALE_MS) {
            giveUp(stato == 0 ? "anteprima chiusa da MG4 Vista" : "MG4 Vista: nessuna immagine nuova da 1,5 s");
            return;
        }
        onFrameQuery(gen, side, fresh ? Math.max(0, st[2]) : -1L, fresh);
    }

    /** Risposta di frameAgeMs/isReady: decide se mostrare, nascondere o rinunciare. */
    private void onFrameQuery(int gen, int side, long ageMs, boolean ready) {
        if (gen != attachGen || !started || side == 0 || side != attachedSide) return;
        long now = SystemClock.elapsedRealtime();
        boolean fresh = ready && ageMs >= 0 && ageMs <= STALE_FRAME_MS;
        if (state == S_WAIT_FRAME) {
            boolean newFrame = framesSeen > framesAtAttach;
            if (fresh && newFrame) {
                state = S_SHOWN;
                staleCount = 0;
                fadeCameraIn();
                Diag.put("indicatore.camera.prima", "prima immagine · " + (now - attachOkAt) + " ms");
            } else if (now - attachOkAt > FIRST_FRAME_MS) {
                retryWhileIndicating("nessuna immagine dalla telecamera", 500);
            }
            return;
        }
        if (state == S_SHOWN) {
            if (!fresh) {
                if (++staleCount >= 2) {   // due letture di fila: l'app 360 ha ceduto la telecamera
                    state = S_STALE;
                    staleSince = now;
                    framesAtStale = framesSeen;
                    // si tiene l'ultimo fotogramma visibile mentre si riprova: la telecamera ha
                    // priorità sul riquadro auto finché la leva è accesa
                    Diag.put("indicatore.camera", "immagine ferma · riprovo");
                }
            } else {
                staleCount = 0;
            }
            return;
        }
        if (state == S_STALE) {
            if (fresh && framesSeen > framesAtStale) {
                state = S_SHOWN;
                staleCount = 0;
                fadeCameraIn();
                Diag.put("indicatore.camera", "immagine di nuovo presente");
            } else if (now - staleSince > 2000) {
                retryWhileIndicating("immagine ferma da troppo", 700);
            }
        }
    }

    // =========================================================================================
    // Dissolvenza e tocchi
    // =========================================================================================

    private void fadeCameraIn() {
        if (tv == null) return;
        if (frozenTv != null) ui.postDelayed(this::clearFrozenView, FADE_IN_MS + 30);
        ui.removeCallbacks(hideOverlay);
        tv.animate().cancel();
        content.animate().cancel();
        tv.setVisibility(VISIBLE);
        touchable(true);
        tv.animate().alpha(1f).setDuration(FADE_IN_MS).start();
        content.animate().alpha(0f).setDuration(FADE_IN_MS).start();
        cameraShown = true;
    }

    private void fadeCameraOut(boolean immediate) {
        touchable(false);
        if (tv == null) return;
        tv.animate().cancel();
        content.animate().cancel();
        cameraShown = false;
        if (immediate) {
            ui.removeCallbacks(hideOverlay);
            tv.setAlpha(0f);
            tv.setVisibility(VISIBLE);
            content.setAlpha(1f);
            return;
        }
        // la TextureView tiene l'ultimo fotogramma mentre sfuma: non si vede un buco nero
        tv.animate().alpha(0f).setDuration(FADE_OUT_MS).start();
        content.animate().alpha(1f).setDuration(FADE_OUT_MS).start();
        ui.removeCallbacks(hideOverlay);
        ui.postDelayed(hideOverlay, FADE_OUT_MS + 50);
    }

    private final Runnable hideOverlay = new Runnable() {
        @Override
        public void run() {
            // Si nasconde solo a leva spenta: nascondere mentre neededSide != 0 distrugge la
            // SurfaceTexture durante l'attach e fa sparire l'anteprima.
            if (cameraShown || neededSide != 0 || tv == null) return;
            tv.setAlpha(0f);
            tv.setVisibility(VISIBLE);
        }
    };

    /** Solo mentre la telecamera è visibile il velo prende i tocchi (sotto restano comandi di ricarica). */
    private void touchable(boolean on) {
        setClickable(on);
        setLongClickable(on);
    }

    /** Il riquadro è davvero sullo schermo? (pagina App o riquadro nascosto: no). */
    private boolean cardOnScreen() {
        if (content.getVisibility() != VISIBLE || !content.isShown()) return false;
        int height = content.getHeight();
        Rect r = new Rect();
        if (!content.getGlobalVisibleRect(r)) return false;
        return height <= 0 || r.height() * 2 >= height;
    }

    // =========================================================================================
    // Superficie del riquadro
    // =========================================================================================

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        surfaceW = width;
        surfaceH = height;
        if (surface != null) {
            // superficie sostituita: quella vecchia si rilascia solo dopo il detach (il servizio ci sta ancora scrivendo)
            final Surface old = surface;
            if (attachIssued || detachPending || state == S_ATTACHING) link.detachAsync(old::release);
            else old.release();
        }
        surface = new Surface(st);
        applyTransform(neededSide != 0 ? neededSide : CAM_RIGHT);
        if (started && neededSide != 0) attachNow();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
        if (width <= 0 || height <= 0) return;
        surfaceW = width;
        surfaceH = height;
        applyTransform(neededSide != 0 ? neededSide : CAM_RIGHT);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        // il servizio non deve più disegnare su una superficie che sparisce: si stacca e solo dopo si rilascia
        boolean waitDetach = attachIssued || detachPending || state == S_ATTACHING;
        inSurfaceDestroy = true;
        try {
            releaseIndication(true);
        } finally {
            inSurfaceDestroy = false;
        }
        Surface s = surface;
        surface = null;
        surfaceW = surfaceH = 0;
        if (!waitDetach) {
            if (s != null) s.release();
            return true;   // la SurfaceTexture la rilascia la TextureView
        }
        // sullo stesso worker: prima il detach (anche quello già in coda), poi il rilascio della superficie
        link.detachAsync(() -> {
            if (s != null) s.release();
            st.release();
        });
        return false;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
        framesSeen++;
    }

    // =========================================================================================
    // Rotazione e scala: il fotogramma è 3:1 orizzontale; per la direzione di marcia il lato
    // sinistro va ruotato di -90° (antiorario) e il destro di +90° (orario) e poi si riempie il
    // riquadro ritagliando al centro. Tutti i numeri sono costanti in cima al file.
    // =========================================================================================

    private void applyTransform(int side) {
        if (tv == null) return;   // 1.3.7 (PR #61): la vista nuova non c'è ancora (cambio lato in corso)
        if (link.vista) {
            // 1.3.4: MG4 Vista disegna già nel verso giusto e riempie la superficie (ritaglio al centro)
            tv.setTransform(null);
            return;
        }
        int vw = tv.getWidth(), vh = tv.getHeight();
        if (vw <= 0 || vh <= 0) return;
        float deg = side == CAM_LEFT ? ROTATION_LEFT : ROTATION_RIGHT;
        boolean quarter = Math.abs(deg % 360f) == 90f;
        float shownW = quarter ? FRAME_H : FRAME_W;   // ingombro del fotogramma dopo la rotazione
        float shownH = quarter ? FRAME_W : FRAME_H;
        float scale = COVER ? Math.max(vw / shownW, vh / shownH) : Math.min(vw / shownW, vh / shownH);
        Matrix m = new Matrix();
        // la TextureView stira il fotogramma sui suoi bordi: si torna alle coordinate del fotogramma, si centra,
        // si applicano scala e rotazione, si riporta al centro della vista
        m.setScale(FRAME_W / (float) vw, FRAME_H / (float) vh);
        m.postTranslate(-FRAME_W / 2f, -FRAME_H / 2f);
        m.postScale(scale, scale);
        m.postRotate(deg);
        m.postTranslate(vw / 2f, vh / 2f);
        tv.setTransform(m);
    }

    // =========================================================================================
    // Collegamento al servizio di MG4 360 (pattern del riquadro MG4Link: ServiceConnection +
    // transazioni Binder a mano). attach/detach girano su un worker: possono bloccare.
    // =========================================================================================

    private final class Link implements ServiceConnection {
        private static final int BIND_NONE = 0, BIND_BINDING = 1, BIND_BOUND = 2;

        private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "mg4-indicatore");
            t.setDaemon(true);
            return t;
        });
        private final IBinder deathToken = new Binder();   // il servizio lo guarda: se moriamo, molla la telecamera

        private volatile IBinder service;   // letto dal worker, scritto qui
        /** 1.3.4: collegati a MG4 Vista (true) o all'altra app 360 (false); deciso a ogni bind. */
        volatile boolean vista;
        private int apiSeen = -1;
        private int bindState = BIND_NONE;
        private boolean want, disabled, destroyed;
        private boolean apiOk;
        private int apiFailures;
        private long quietUntil;

        boolean ready() {
            return bindState == BIND_BOUND && apiOk && service != null;
        }

        boolean isDisabled() {
            return disabled;
        }

        /** Accende o spegne il collegamento (dal thread grafico). */
        void setWanted(boolean on) {
            want = on;
            if (on) ensureBound();
            else release();
        }

        /** Riprova il bind se serve: chiamato a ogni giro del poll, ma con finestra di quiete. */
        void ensureBound() {
            if (!want || disabled || destroyed || bindState != BIND_NONE) return;
            long now = SystemClock.elapsedRealtime();
            if (now < quietUntil) return;
            vista = useVista(app);
            if (!vista && !otherInstalled(app)) return;   // 1.3.4: MG4 Vista non usabile adesso e nessuna altra app
            Intent i = vista ? new Intent().setComponent(new ComponentName(VISTA_PACKAGE, VISTA_SERVICE))
                    : new Intent(BRIDGE_ACTION).setComponent(new ComponentName(BRIDGE_PACKAGE, BRIDGE_SERVICE));
            try {
                if (vista && !app.bindService(i, this, Context.BIND_AUTO_CREATE)) {
                    // 1.3.4: MG4 Vista senza il servizio (versione vecchia): in questa accensione si usa l'altra app
                    vistaOff("bind non riuscito");
                    anteprima(VISTA_PACKAGE, -1, "collegamento non riuscito", -1);
                    quietUntil = now + (otherInstalled(app) ? 0 : BIND_QUIET_MS);
                    return;
                }
                if (!vista && !app.bindService(i, this, Context.BIND_AUTO_CREATE)) {
                    // componente assente: MG4 360 non installata o versione senza anteprima
                    quietUntil = now + BIND_QUIET_MS;
                    Diag.put("indicatore.bridge", "servizio anteprima MG4 360 non disponibile");
                    return;
                }
                bindState = BIND_BINDING;
            } catch (SecurityException denied) {
                if (vista) {
                    // 1.3.4: permesso di MG4 Vista negato: si passa all'altra app (se c'è) per questa accensione
                    vistaOff("permesso negato");
                    anteprima(VISTA_PACKAGE, -1, "permesso negato", -1);
                    quietUntil = now + (otherInstalled(app) ? 0 : BIND_QUIET_MS);
                    return;
                }
                // 360 installata ma firma diversa o permesso non dichiarato: la funzione resta spenta
                disable("permesso anteprima MG4 360 mancante (firma) · funzione spenta");
            } catch (Throwable e) {
                quietUntil = now + BIND_QUIET_MS;
                Diag.put("indicatore.bridge", "collegamento all'anteprima MG4 360 non riuscito · "
                        + e.getClass().getSimpleName());
            }
        }

        /** Stacca (se serve) e chiude il collegamento; il detach viene prima dell'unbind. */
        void release() {
            want = false;
            if (bindState == BIND_NONE) return;
            if (bindState == BIND_BINDING) {
                unbindNow();
                return;
            }
            attachIssued = false;
            detachPending = true;
            ioExecute(() -> {
                detachOnce();
                ui.post(() -> {
                    detachPending = false;
                    if (!want) unbindNow();   // nel frattempo è tornato visibile: il collegamento resta
                });
            });
        }

        /** Chiusura definitiva (vista distrutta): stacca, chiude il collegamento e ferma il worker. */
        void shutdown() {
            destroyed = true;
            want = false;
            try {
                io.execute(() -> {
                    detachOnce();
                    ui.post(() -> {
                        unbindNow();
                        io.shutdown();
                    });
                });
            } catch (RejectedExecutionException e) {
                unbindNow();
                io.shutdown();
            }
        }

        /** 1.3.4: stacca e chiude il collegamento; il prossimo giro si ricollega alla fonte giusta (l'altra app). */
        void rebind() {
            if (bindState == BIND_NONE) return;
            ioExecute(() -> {
                detachOnce();
                ui.post(this::unbindNow);
            });
        }

        /** Spegne la funzione per questo processo (permesso mancante): niente più tentativi. */
        void disable(String why) {
            disabled = true;
            Diag.put("indicatore.bridge", why);
            release();
        }

        private void unbindNow() {
            boolean bound = bindState != BIND_NONE;
            bindState = BIND_NONE;
            apiOk = false;
            service = null;
            if (bound) {
                try {
                    app.unbindService(this);
                } catch (Throwable ignored) {
                }
            }
            if (want && !destroyed) ensureBound();   // se nel frattempo è tornato utile
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (bindState != BIND_BINDING) {   // chiuso mentre si collegava
                try {
                    app.unbindService(this);
                } catch (Throwable ignored) {
                }
                return;
            }
            bindState = BIND_BOUND;
            service = binder;
            Diag.put("indicatore.bridge", vista ? "collegata a MG4 Vista" : "collegata a MG4 360");
            checkApi(binder);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            // 1.2.2: già scollegati (unbind fatto da noi): niente da fare, così non si ripete in giro
            if (bindState == BIND_NONE && service == null) return;
            service = null;
            apiOk = false;
            bindState = BIND_NONE;
            try {
                app.unbindService(this);
            } catch (Throwable ignored) {
            }
            quietUntil = SystemClock.elapsedRealtime() + RECONNECT_MS;
            Diag.put("indicatore.bridge", "MG4 360 scollegata");
            if (started) abort("servizio MG4 360 caduto", RECONNECT_MS);
        }

        @Override
        public void onBindingDied(ComponentName name) {
            if (bindState == BIND_NONE && service == null) return;   // 1.2.2: già chiuso da noi
            service = null;
            apiOk = false;
            Diag.put("indicatore.bridge", "collegamento a MG4 360 caduto");
            bindState = BIND_NONE;
            try {
                app.unbindService(this);
            } catch (Throwable ignored) {
            }
            quietUntil = SystemClock.elapsedRealtime() + RECONNECT_MS;
            if (started) abort("collegamento a MG4 360 caduto", RECONNECT_MS);
            ensureBound();
        }

        @Override
        public void onNullBinding(ComponentName name) {
            onBindingDied(name);
        }

        /** Prima di tutto la versione dell'API: un 360 senza anteprima non va usato. */
        private void checkApi(IBinder binder) {
            final boolean isVista = vista;
            ioExecute(() -> {
                int v = isVista ? vistaVersion(binder) : apiVersion(binder);
                ui.post(() -> {
                    if (binder != service || bindState != BIND_BOUND) return;
                    apiSeen = v;
                    if (isVista) {
                        // 1.3.4: MG4 Vista senza VERSIONE o vecchia: in questa accensione l'altra app (se c'è)
                        if (v < VISTA_API) {
                            vistaOff("versione API " + v);
                            anteprima(VISTA_PACKAGE, v, "versione assente o vecchia", -1);
                            Diag.put("indicatore.bridge", "anteprima non disponibile in MG4 Vista (API " + v + ")");
                            quietUntil = SystemClock.elapsedRealtime() + (otherInstalled(app) ? 0 : BIND_QUIET_MS);
                            unbindNow();
                            return;
                        }
                        apiOk = true;
                        anteprima(VISTA_PACKAGE, v, "collegata", -1);
                        Diag.put("indicatore.bridge", "anteprima MG4 Vista disponibile (API " + v + ")");
                        if (want && started && neededSide != 0) attachNow();
                        return;
                    }
                    if (v < API_VERSION) {
                        apiFailures++;
                        quietUntil = SystemClock.elapsedRealtime() + BIND_QUIET_MS;
                        Diag.put("indicatore.bridge", "anteprima non disponibile in questa MG4 360 (API " + v + ")");
                        if (apiFailures >= 3) disabled = true;
                        unbindNow();
                        return;
                    }
                    apiOk = true;
                    anteprima(BRIDGE_PACKAGE, v, "collegata", -1);
                    Diag.put("indicatore.bridge", "anteprima MG4 360 disponibile (API " + v + ")");
                    if (want && started && neededSide != 0) attachNow();
                });
            });
        }

        void attachAsync(int videoIndex, int gen, Surface target, int width, int height) {
            final IBinder binder = service;
            if (binder == null) {
                ui.post(() -> onAttachResult(gen, videoIndex, STATUS_BIND_FAILED));
                return;
            }
            final boolean isVista = vista;
            final int api = apiSeen;
            ioExecute(() -> {
                int status;
                if (isVista) {
                    int esito = vistaShow(binder, videoIndex == CAM_LEFT ? VISTA_LEFT : VISTA_RIGHT, target, width, height);
                    anteprima(VISTA_PACKAGE, api, "MOSTRA esito " + esito, -1);
                    status = vistaStatus(esito);
                } else {
                    status = attach(binder, videoIndex, width, height, target, deathToken);
                }
                ui.post(() -> onAttachResult(gen, videoIndex, status));
            });
        }

        void detachAsync(Runnable after) {
            try {
                if (destroyed) throw new RejectedExecutionException();
                io.execute(() -> {
                    detachOnce();
                    if (after != null) ui.post(after);
                });
            } catch (RejectedExecutionException e) {
                // worker già fermo (vista in chiusura): si stacca qui e si prosegue, senza lasciare la superficie appesa
                detachOnce();
                if (after != null) after.run();
            }
        }

        /** Interrogazione leggera (frameAgeMs/isReady) per il guardiano: mai sul thread grafico. */
        void queryAsync(int gen, int videoIndex) {
            final IBinder binder = service;
            if (binder == null) {
                ui.post(() -> onFrameQuery(gen, videoIndex, -1L, false));
                return;
            }
            if (vista) {
                final int api = apiSeen;
                ioExecute(() -> {
                    long[] st = vistaState(binder);   // {stato, lato, età, fotogrammi}; null = nessuna risposta
                    anteprima(VISTA_PACKAGE, api, st == null ? "STATO senza risposta" : "stato " + st[0], st == null ? -1 : st[2]);
                    ui.post(() -> onVistaState(gen, videoIndex, st));
                });
                return;
            }
            ioExecute(() -> {
                long age = frameAgeMs(binder, videoIndex);
                boolean ready = isReady(binder);
                ui.post(() -> onFrameQuery(gen, videoIndex, age, ready));
            });
        }

        /** Sincrono sul worker: quando torna, il servizio non disegna più sulla nostra superficie. */
        private void detachOnce() {
            IBinder binder = service;
            if (binder == null) return;
            if (vista) {   // 1.3.4: NASCONDI
                int e = vistaHide(binder);
                anteprima(VISTA_PACKAGE, apiSeen, "NASCONDI esito " + e, -1);
                return;
            }
            int status = detach(binder);
            if (status != STATUS_OK && status != STATUS_NOT_OWNER) {
                Diag.put("indicatore.bridge", "detach → " + status);
            }
        }

        private void ioExecute(Runnable r) {
            if (destroyed) return;
            try {
                io.execute(r);
            } catch (RejectedExecutionException ignored) {
                // vista già chiusa
            }
        }
    }

    // =========================================================================================
    // Transazioni Binder del ponte (parcel scritti a mano: il servizio non ha AIDL)
    // =========================================================================================

    private static int apiVersion(IBinder binder) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!binder.transact(TX_API_VERSION, data, reply, 0)) return -1;
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            return -1;   // servizio più vecchio: la transazione non esiste
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static int attach(IBinder binder, int videoIndex, int width, int height, Surface surface, IBinder deathToken) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(videoIndex);
            data.writeInt(width);
            data.writeInt(height);
            data.writeParcelable(surface, 0);
            data.writeStrongBinder(deathToken);
            if (!binder.transact(TX_ATTACH, data, reply, 0)) return STATUS_INTERNAL_ERROR;
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            return STATUS_INTERNAL_ERROR;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static int detach(IBinder binder) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!binder.transact(TX_DETACH, data, reply, 0)) return STATUS_INTERNAL_ERROR;
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            return STATUS_INTERNAL_ERROR;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static long frameAgeMs(IBinder binder, int videoIndex) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(videoIndex);
            if (!binder.transact(TX_FRAME_AGE_MS, data, reply, 0)) return -1;
            return reply.readLong();
        } catch (RemoteException | RuntimeException e) {
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static boolean isReady(IBinder binder) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!binder.transact(TX_IS_READY, data, reply, 0)) return false;
            return reply.readInt() != 0;
        } catch (RemoteException | RuntimeException e) {
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    // =========================================================================================
    // 1.3.4: transazioni di MG4 Vista (docs/ANTEPRIMA_API.md, versione 1): readException poi i valori
    // =========================================================================================

    /** Esito di MOSTRA → stato interno del riquadro. */
    private static int vistaStatus(int esito) {
        switch (esito) {
            case VE_OK: return STATUS_OK;
            case VE_BUSY: return STATUS_BUSY;
            case VE_UNAVAILABLE: return STATUS_VISTA_UNAVAILABLE;
            case VE_BAD_SIDE:
            case VE_BAD_SURFACE: return STATUS_INVALID_ARGUMENT;
            default: return STATUS_INTERNAL_ERROR;
        }
    }

    private static int vistaVersion(IBinder binder) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(VISTA_DESCRIPTOR);
            if (!binder.transact(VX_VERSION, data, reply, 0)) return -1;
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static int vistaShow(IBinder binder, int side, Surface surface, int width, int height) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(VISTA_DESCRIPTOR);
            data.writeInt(side);
            if (surface != null) {
                data.writeInt(1);
                surface.writeToParcel(data, 0);
            } else {
                data.writeInt(0);
            }
            data.writeInt(width);
            data.writeInt(height);
            if (!binder.transact(VX_SHOW, data, reply, 0)) return -1;
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static int vistaHide(IBinder binder) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(VISTA_DESCRIPTOR);
            if (!binder.transact(VX_HIDE, data, reply, 0)) return -1;
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** STATO: {stato, lato, età dell'ultimo fotogramma in ms, fotogrammi disegnati}; null se non risponde. */
    private static long[] vistaState(IBinder binder) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(VISTA_DESCRIPTOR);
            if (!binder.transact(VX_STATE, data, reply, 0)) return null;
            reply.readException();
            long stato = reply.readInt();
            long lato = reply.readInt();
            long age = reply.readLong();
            long frames = reply.readLong();
            return new long[]{stato, lato, age, frames};
        } catch (RemoteException | RuntimeException e) {
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}
