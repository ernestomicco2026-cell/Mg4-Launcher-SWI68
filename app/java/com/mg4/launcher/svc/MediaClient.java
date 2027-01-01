// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;

import java.util.ArrayList;
import java.util.List;

/**
 * Sorgenti audio dell'auto, come nel launcher MG:
 *  - servizio media SAIC (USB, Bluetooth, musica online) — com.saicmotor.service.media
 *  - servizio radio SAIC (FM/AM/DAB) — com.saicmotor.service.radio
 *  - CarPlay / Android Auto (allgo) — com.allgo.rui + MediaBrowser per i metadati
 */
public final class MediaClient {
    // --- sorgenti del launcher -------------------------------------------------------------
    public static final int SRC_RADIO = 1, SRC_USB = 2, SRC_ONLINE = 3, SRC_BT = 4, SRC_CARPLAY = 5, SRC_AAUTO = 6;
    /** 1.0.8 (punto 12): app installata che suona (Spotify, YouTube Music, Metrolist…), dalle sessioni media attive. */
    public static final int SRC_APP = 7;

    private static volatile int lastActiveSrc;

    /** Sorgente che suona adesso (per il log dei tasti al volante). */
    public static String currentSourceName() {
        return lastActiveSrc == 0 ? "nessuna" : sourceName(lastActiveSrc);
    }

    public static String sourceName(int s) {
        switch (s) {
            case SRC_RADIO: return "RADIO";
            case SRC_USB: return "MUSICA USB";
            case SRC_ONLINE: return "MUSICA ONLINE";
            case SRC_BT: return "BLUETOOTH";
            case SRC_CARPLAY: return "CARPLAY";
            case SRC_AAUTO: return "ANDROID AUTO";
            case SRC_APP: return "APP";
            default: return "MEDIA";
        }
    }

    // --- servizio media SAIC ------------------------------------------------------------------
    private static final String MEDIA_PKG = "com.saicmotor.service.media";
    private static final String MEDIA_CLS = "com.saicmotor.service.media.MediaService";
    private static final String ST = "com.saicmotor.sdk.media.IPlayStatusBinderInterface";
    private static final int ST_GET_PLAYER = 1, ST_GET_SOURCE = 9;
    private static final String USB = "com.saicmotor.sdk.media.IMusicPlayerBinderInterface";
    private static final int USB_PLAY_OR_PAUSE = 12, USB_PLAY = 14, USB_PREV = 25, USB_NEXT = 26, USB_IS_PLAYING = 30,
            USB_DURATION = 31, USB_CURRENT = 33, USB_ADD_LISTENER = 40, USB_FOCUS = 50;
    // 2.0.3 (punto 6): elenco dei brani in onda (getCurrentPlayList) e brano per posizione (startPlayMusicIndex)
    private static final int USB_PLAY_LIST = 34, USB_PLAY_INDEX = 9;
    private static final String BT = "com.saicmotor.sdk.media.IBtMusicBinderInterface";
    private static final int BT_PAUSE = 1, BT_PLAY = 2, BT_PREV = 4, BT_NEXT = 5, BT_META = 6, BT_STATE = 9,
            BT_CONN = 11, BT_REGISTER = 13, BT_FOCUS = 15;
    private static final String ONL = "com.saicmotor.sdk.media.IOnlineMusicBinderInterface";
    private static final int ONL_PAUSE = 1, ONL_PLAY = 2, ONL_PREV = 3, ONL_NEXT = 4, ONL_MUSIC = 5, ONL_STATUS = 6, ONL_FOCUS = 9;
    // callback
    private static final String USB_EVT = "com.saicmotor.sdk.media.callback.IMusicPlayerEventListener";
    private static final String BT_CB = "com.saicmotor.sdk.media.callback.IBtMusicCallback";

    // --- radio --------------------------------------------------------------------------------
    private static final String RADIO_PKG = "com.saicmotor.service.radio";
    private static final String RADIO_ACTION = "com.saicmotor.service.radio.radioservice";
    private static final String RAD = "com.saicmotor.sdk.radio.IRadioAppService";
    /** 1.0.3: callback del servizio radio (elenco stazioni e preferiti cambiati). Codici 1/2 = add/removeListener. */
    private static final String RAD_EVT = "com.saicmotor.sdk.radio.IRadioListener";
    private static final int RAD_ADD_LISTENER = 1, RAD_REMOVE_LISTENER = 2;
    // codici fino a 20: uguali in tutte le versioni del servizio radio SWI68 analizzate
    private static final int RAD_NEXT = 13, RAD_PREV = 14, RAD_CURRENT = 19;
    /**
     * 2.0.2 (punto 4): seek(int radioType, boolean forward, boolean cancel) di IRadioAppService, codice 10 (sotto il 21:
     * uguale in tutte le versioni del servizio). È la ricerca della radio di serie (tenendo premuto ‹ o ›): con cancel
     * false la frequenza scorre di 50 kHz ogni 0,5 s; con cancel true si ferma sulla stazione valida più vicina.
     */
    private static final int RAD_SEEK = 10;
    private static final int RAD_FAVORITES = 7, RAD_TUNE = 8, RAD_TUNE_DAB = 9, RAD_SET_MUTED = 18;
    /**
     * 0.9.1: dal codice 21 in poi la tabella dipende dalla versione del servizio radio (-1 = non usare).
     * In RadioService.3A111 manca getLastRadioInfo (21) e tutti i codici successivi sono spostati di uno: il "22"
     * delle altre versioni (elenco stazioni) lì è orderProgram, e la chiamata del launcher salvava un promemoria DAB
     * vuoto che faceva crashare il servizio radio (e riavviare l'infotainment) a ogni avvio.
     */
    private final int radLastInfo, radList, radPlay, radDabLogo;
    private final String radTable;
    public static final int BAND_AM = 1, BAND_FM = 2, BAND_DAB = 4;

    // --- CarPlay / Android Auto ---------------------------------------------------------------
    private static final String RUI = "com.allgo.rui.IRemoteUIService";
    private static final int RUI_LAUNCH_APP = 8, RUI_ACTIVE_DEVICE = 15, RUI_GET_STATUS = 17, RUI_MEDIA_KEY = 18;
    public static final int DEV_CARPLAY = 1, DEV_AAUTO = 2;

    /** Stazione radio (preferiti FM / DAB). */
    public static final class Station {
        public int band, khz, eid, secId, index;
        public long sid;
        public String name = "";
        public String key = "";
        public Bitmap logo;

        /** Nome breve da mostrare: nome RDS/DAB o frequenza. */
        public String label() {
            if (!name.isEmpty()) return name;
            if (band == BAND_AM) return khz + " kHz";
            return String.format(com.mg4.launcher.L.locale(), "%.1f", khz / 1000f);
        }
    }

    /** 2.0.3 (punto 6): un brano della chiavetta USB nell'elenco a destra. */
    public static final class Track {
        public int index;
        public String title = "", artist = "", path = "";

        /** Titolo, o il nome del file se il titolo manca. */
        public String label() {
            if (!title.isEmpty()) return title;
            String p = path == null ? "" : path;
            int i = p.lastIndexOf('/');
            return i >= 0 && i < p.length() - 1 ? p.substring(i + 1) : p;
        }
    }

    /** Stato media mostrato dal launcher. */
    public static final class State {
        public int source;                 // sorgente attiva o scelta
        public boolean playing;
        public String title = "";
        public String subtitle = "";
        public long positionMs = -1, durationMs = -1;
        public int radioBand = BAND_FM;
        public String radioFreq = "";      // es. "101,5"
        public String radioUnit = "MHz";
        public String stationKey = "";     // stazione in onda (per evidenziarla tra i preferiti)
        /** 1.3.7: frequenza della stazione FM/AM in onda (kHz), 0 per il DAB: l'FM in onda si riconosce da qui, non dal nome RDS. */
        public int radioKhz;
        public Bitmap logo;                // logo della stazione in onda, se disponibile
        public List<Station> favorites = new ArrayList<>();
        public List<Station> stations = new ArrayList<>();   // stazioni trovate sulla banda attuale
        public int deviceType;             // 0 nessuno, 1 CarPlay, 2 Android Auto
        /** 1.0.8: app che suona (sorgente "App in riproduzione"): pacchetto e nome dell'app, vuoti se nessuna. */
        public String appPkg = "", appLabel = "";
        public String deviceName = "";
        public final List<Integer> sources = new ArrayList<>();
        // indicazioni di navigazione da CarPlay/AA
        public boolean tbtActive;
        public String tbtDistance = "", tbtRoad = "";
        // ---- 1.0.2 ----
        /** Sorgente che suona davvero secondo il servizio media (0 = nessuna / non nota). */
        public int activeSrc;
        /** Copertina del brano (Bluetooth: dal telefono, se la manda), null se non c'è. */
        public Bitmap art;
        /** 2.0.3 (punto 6): brani della chiavetta in onda (vuoto se il servizio non dà l'elenco) e posizione di quello in onda. */
        public List<Track> usbTracks = new ArrayList<>();
        public int usbIndex = -1;
    }

    public interface Listener {
        void onMediaState(State s);
    }

    private final Context ctx;
    private final ServiceLink status, usb, bt, online, radio, rui;
    private final HandlerThread thread = new HandlerThread("mg4-media");
    private Handler bg;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    private volatile State last = new State();
    private volatile int chosen;               // sorgente scelta dall'utente con le frecce
    private volatile boolean radioPlaying;
    private volatile int radioState = -1;      // dal servizio radio: 1 in onda, 2 in pausa
    private volatile Station current;          // stazione in onda (per riprendere dopo la pausa)
    private volatile long radioHoldUntil;
    private volatile long usbPos = -1, usbDur = -1, btPos = -1;
    private boolean running;
    private MediaBrowser browser;
    private MediaController controller;
    private volatile Bundle tbt;
    private boolean remoteWasPlaying, appWasPlaying;
    private final StationLogos logos;
    private volatile List<Station> favorites = new ArrayList<>();
    private long favoritesAt;
    private volatile List<Station> stations = new ArrayList<>();
    private long stationsAt;
    private int stationsBand = -1;
    /**
     * 1.3.4 (meno chiamate alla radio): con l'ascolto del servizio radio registrato, elenco (22) e preferiti (7) si
     * rileggono solo quando il servizio dice che sono cambiati, al massimo una volta ogni 10 s (prima: ogni 30 s e a
     * ogni avviso, cioè circa ogni secondo e mezzo su alcune radio: ~180 chiamate al minuto). Senza ascolto resta 30 s.
     */
    static final long LIST_REFRESH_MIN_MS = 10_000;
    private long listRefreshAt;
    /** 1.3.4: logo DAB (codice dipendente dalla tabella) letto solo quando cambia stazione, non a ogni secondo. */
    private String dabLogoKey;
    /** 1.3.4: a schermo spento niente letture a ripetizione; si ricontrolla ogni 5 s se si è riacceso. */
    static final long SCREEN_OFF_CHECK_MS = 5_000;
    /**
     * Profilo radio del firmware. Vecchio (R46/R59, RadioService_eh32_P): il servizio apre i sintonizzatori una sola
     * volta all'avvio e, se fallisce, resta senza fino al riavvio; si comanda solo quando è partito da un po'.
     * Nuovo (R69, radioservice_eh32_eu_P): riapre i sintonizzatori da solo, comportamento normale.
     */
    private final boolean oldRadio;
    private volatile long radioUpAt;
    /** Firmware vecchio: il servizio radio crasha sul promemoria DAB rotto e la riparazione non è ancora fatta. */
    private volatile boolean radioBroken;
    private static final long REPAIR_EVERY_MS = 120_000;
    private static final long OLD_RADIO_SETTLE_MS = 30_000;

    public MediaClient(Context c) {
        ctx = c.getApplicationContext();
        instanceNow = this;
        status = new ServiceLink(ctx, "media", ServiceLink.byComponent(MEDIA_PKG, MEDIA_CLS,
                "com.saicmotor.service.media.PLAY_STATUS_ACTION"));
        usb = new ServiceLink(ctx, "media.usb", ServiceLink.byComponent(MEDIA_PKG, MEDIA_CLS,
                "com.saicmotor.service.media.MUSIC_PLAYER_ACTION"));
        bt = new ServiceLink(ctx, "media.bt", ServiceLink.byComponent(MEDIA_PKG, MEDIA_CLS,
                "com.saicmotor.service.media.BT_MUSIC_ACTION"));
        online = new ServiceLink(ctx, "media.online", ServiceLink.byComponent(MEDIA_PKG, MEDIA_CLS,
                "com.saicmotor.service.media.ONLINE_MUSIC_ACTION"));
        radio = new ServiceLink(ctx, "radio", ServiceLink.byAction(RADIO_PKG, RADIO_ACTION));
        // firmware SWI68 più vecchi (R46/R59, RadioService_eh32_P): il servizio radio cade se è il launcher a farlo
        // ripartire; lì ci si collega solo quando l'auto l'ha già avviato
        String radioApk = "", radioVer = "";
        try {
            radioApk = ctx.getPackageManager().getApplicationInfo(RADIO_PKG, 0).sourceDir;
        } catch (Exception ignored) {
        }
        try {
            android.content.pm.PackageInfo pi = ctx.getPackageManager().getPackageInfo(RADIO_PKG, 0);
            radioVer = nz(pi.versionName) + " (" + pi.versionCode + ")";
        } catch (Exception ignored) {
        }
        oldRadio = radioApk.contains("RadioService_eh32_P") || radioVer.startsWith("RadioService.");
        String vName = radioVer.contains(" (") ? radioVer.substring(0, radioVer.indexOf(" (")) : radioVer;
        int[] t = radioTable(vName);
        radLastInfo = t[0]; radList = t[1]; radPlay = t[2]; radDabLogo = t[3];
        radTable = radioTableName(vName);
        radio.setAutoCreate(!oldRadio);
        SafetyPause.setOldFirmware(oldRadio);   // 1.2.3: pausa di 60 s dopo READY/cambio marcia solo sui firmware vecchi
        Diag.put("radio.servizio", (radioApk.isEmpty() ? "?" : radioApk.substring(radioApk.lastIndexOf('/') + 1))
                + (oldRadio ? " · firmware vecchio: collegamento senza avvio" : ""));
        Diag.put("radio.versione", radioVer.isEmpty() ? "?" : radioVer);
        Diag.put("radio.codici", radTable);
        setResuming(false);   // 1.3.3: nessuna ripresa in corso all'avvio del launcher
        Diag.put("radio.profilo", oldRadio
                ? "vecchio (RadioService.*: R40–R59, 35301, 48071): comandi solo " + (OLD_RADIO_SETTLE_MS / 1000) + " s dopo l'avvio del servizio, altrimenti app Radio"
                : "normale");
        radio.setOnConnected(() -> {
            radioUpAt = android.os.SystemClock.uptimeMillis();
            Diag.put("radio.collegatoAlle", clock());
            post(this::registerRadioListener);
        });
        logos = new StationLogos(ctx);
        logos.setOnUpdate(this::refreshLogosSoon);
        logos.setOnSharedClear(this::clearMg4RadioLogos);   // 2.0.3 (punto 3)
        rui = new ServiceLink(ctx, "carplay", ServiceLink.byComponent("com.allgo.rui", "com.allgo.rui.RemoteUIService", null));
        usb.setOnConnected(() -> post(() -> {
            registerUsbListener();
            try {
                usbPorts(usb.binder(), null, true);
            } catch (Exception e) {
                Diag.error("media.usb2", e.toString());
            }
        }));
        bt.setOnConnected(() -> post(this::registerBtListener));
    }

    public void setListener(Listener l) {
        listener = l;
    }

    /**
     * 1.3.3 (blocco 2): codici del servizio radio dal 21 in su, per versione, verificati sugli APK raccolti in
     * mg4-launcher-logs/SWI68/firmware/com.saicmotor.service.radio (IRadioAppService; IRadioListener 2 e 5 uguali in
     * tutte, RadioBean uguale). {getLastRadioInfo, getRadioList, srcPlayRadio, getRadioDabLogo}, -1 = non usare.
     * Sulle tabelle spostate (3A111, 35301) i codici 22 e 23 sono orderProgram e cancelOrderProgram: il launcher non li
     * chiama mai (nessuno dei quattro valori è 22 o 23 su quelle tabelle).
     * Versione sconosciuta: niente codici dal 21 in su.
     */
    static int[] radioTable(String v) {
        if (v == null) v = "";
        switch (v) {
            case "RadioService.3A111": return new int[]{-1, 21, 26, 51};    // R40: spostata di uno dal 21
            case "RadioService.35301": return new int[]{-1, 21, 26, -1};    // spostata di uno dal 21, senza logo DAB (50 codici)
            case "RadioService.44231":                                       // R46
            case "RadioService.4C051":                                       // R59
            case "RadioService.48071":                                       // Israele, Australia, Malesia (52 codici)
            case "1.0.1_2401301922":                                         // RadioService_my24_P: come SWI133 (57 codici)
                return new int[]{21, 22, 27, 52};
            default:
                // 1.0.0_EH32_SOP_… (R63–R73, TUR, anche con Radio Fix "-radiofixN"): standard
                if (v.startsWith("1.0.0_EH32_SOP_")) return new int[]{21, 22, 27, 52};
                return new int[]{-1, -1, -1, -1};
        }
    }

    /** Nome della tabella per il log radio.codici. */
    static String radioTableName(String v) {
        if (v == null) v = "";
        switch (v) {
            case "RadioService.3A111": return "spostata 3A111 (codici da 21 spostati di uno, logo DAB 51)";
            case "RadioService.35301": return "spostata 35301 (codici da 21 spostati di uno, senza logo DAB)";
            case "RadioService.44231":
            case "RadioService.4C051": return "standard (verificata, R46/R59)";
            case "RadioService.48071": return "standard 48071 (verificata, Israele/Australia/Malesia)";
            case "1.0.1_2401301922": return "standard my24 (verificata, come SWI133: 57 codici, ascolto a 18 eventi)";
            default:
                if (v.startsWith("1.0.0_EH32_SOP_")) return "standard (verificata)" + (v.contains("-radiofix") ? " · Radio Fix" : "");
                return "sconosciuta: elenco, play e logo DAB disattivati";
        }
    }

    // ---- 1.0.3: letture per il Controllo funzioni (solo lettura, nessun comando) ----------------

    /** 1.3.0: profilo radio "vecchio" (R40–R59): il launcher non avvia da solo il servizio radio. */
    public boolean oldRadio() {
        return oldRadio;
    }

    public boolean radioLinked() {
        return radio.binder() != null;
    }

    public boolean mediaLinked() {
        return status.binder() != null && usb.binder() != null;
    }

    /** Da dove arrivano titolo e artista Bluetooth (ultima lettura). */
    public static volatile String btMetaSource = "";

    public boolean btLinked() {
        return bt.binder() != null;
    }

    /** null = CarPlay/Android Auto (Allgo) non installato su questa auto. */
    public Boolean projectionLinked() {
        try {
            ctx.getPackageManager().getPackageInfo("com.allgo.rui", 0);
        } catch (Exception e) {
            return null;
        }
        return rui.binder() != null;
    }

    /** Stato Bluetooth dal servizio media (2 = telefono collegato), -1 se non si legge. */
    public int btState() {
        try {
            IBinder b = bt.binder();
            return b == null ? -1 : Rpc.callInt(b, BT, BT_CONN);
        } catch (Exception e) {
            return -1;
        }
    }

    /** Porte USB viste: [porta, …] (es. "usb3", "usb1"); null se il servizio media non risponde. */
    public List<String> usbPortsSeen() {
        try {
            IBinder b = usb.binder();
            if (b == null) return null;
            return Rpc.call(b, USB, USB_DEVICES, Rpc.NONE, p -> {
                List<String> out = new ArrayList<>();
                int n = p.readInt();
                for (int i = 0; i < n && i < 8; i++) {
                    if (p.readInt() == 0) continue;
                    p.readString();
                    p.readString();
                    out.add(nz(p.readString()));
                    p.readString();
                    p.readInt();
                }
                return out;
            });
        } catch (Exception e) {
            return null;
        }
    }

    /** Chiamata in corso su CarPlay/Android Auto (stato di Allgo: com.allgo.extra.CallStatus diverso da 0). */
    public boolean remoteCallActive() {
        IBinder r = rui.binder();
        if (r == null) return false;
        try {
            android.os.Bundle b = Rpc.call(r, RUI, RUI_GET_STATUS, Rpc.NONE,
                    p -> Rpc.readNullable(p, q -> android.os.Bundle.CREATOR.createFromParcel(q)));
            return b != null && b.getInt("com.allgo.extra.CallStatus", 0) != 0;
        } catch (Exception e) {
            return false;
        }
    }

    public State last() {
        return last;
    }

    public void start() {
        if (running) return;
        running = true;
        if (bg == null) {
            thread.start();
            bg = new Handler(thread.getLooper());
        }
        status.start();
        usb.start();
        bt.start();
        online.start();
        radio.start();
        rui.start();
        connectBrowser();
        WheelKeys.start(ctx);
        if (radioLink == null) radioLink = new Mg4RadioLink(ctx, () -> post(this::poll));
        radioLink.retry("avvio del launcher");
        bg.post(loop);
        String sys = takeSystemPowerOn();
        String pw = pendingPowerOn != null ? pendingPowerOn : sys;
        if (pw != null) {
            pendingPowerOn = null;
            wakeWhy = pw;
        }
        // 1.2.0 (issue #55): la ripresa la decide il controllo del viaggio (auto davvero accesa), non l'accensione
        bg.removeCallbacks(powerWatch);
        bg.postDelayed(powerWatch, pw != null ? 8000 : 1000);
        if (oldRadio) {
            bg.removeCallbacks(repairLoop);
            bg.postDelayed(repairLoop, 5_000);   // 1.3.1: subito dopo l'avvio (prima 15 s)
        }
    }

    /** Firmware vecchio: controlla il crash dei promemoria DAB e ripara il servizio radio (vedi RadioRepair). */
    private final Runnable repairLoop = new Runnable() {
        @Override
        public void run() {
            try {
                radioBroken = RadioRepair.check(ctx);
            } catch (Throwable e) {
                Diag.error("radio.riparazione", e.toString());
            }
            // 1.3.1: con un crash da riparare si ricontrolla presto: ogni 3 s mentre si aspetta la prima lettura di marcia e
            // velocità, ogni 15 s mentre si aspetta la P; altrimenti ogni 2 minuti come prima
            long next = !radioBroken ? REPAIR_EVERY_MS : RadioRepair.waitingForState() ? 3_000 : 15_000;
            if (bg != null) bg.postDelayed(this, next);
        }
    };

    /** Sospende le letture (launcher non visibile) senza scollegarsi dai servizi. */
    public void pause() {
        running = false;
        if (bg != null) bg.removeCallbacks(loop);
        Mg4RadioLink rl = radioLink;
        if (rl != null) rl.setRadioOn(false);   // 2.0.3: home non visibile = nessuna rilettura di MG4 Radio
    }

    private volatile boolean radioShown;

    /** 2.0.3 (correzione 2b): la home mostra la radio (pannello Media aperto o mini player nella barra) ed è a schermo. */
    public void setRadioShown(boolean shown) {
        if (radioShown == shown) return;
        radioShown = shown;
        Mg4RadioLink rl = radioLink;
        if (rl != null) rl.setRadioOn(running && shown && last.activeSrc == SRC_RADIO);
        Diag.put("radio.letturaPeriodica", shown ? "radio visibile nella home o nella barra: rilettura di MG4 Radio ogni 30 s (se collegata)" : "radio non visibile: nessuna rilettura periodica");
    }

    public void resume() {
        if (bg == null || running) return;
        running = true;
        bg.post(loop);
    }

    public void stop() {
        running = false;
        if (radioLink != null) {
            radioLink.stop();
            radioLink = null;
        }
        if (instanceNow == this) instanceNow = null;   // 1.0.7: un'accensione dopo lo stop aspetta il prossimo client
        btGen++;
        if (bg != null) {
            bg.removeCallbacks(loop);
            bg.removeCallbacks(repairLoop);
            bg.removeCallbacks(powerWatch);
        }
        status.stop();
        usb.stop();
        bt.stop();
        online.stop();
        unregisterRadioListener();
        radio.stop();
        rui.stop();
        if (browser != null) {
            try {
                browser.disconnect();
            } catch (Exception ignored) {
            }
            browser = null;
            controller = null;
        }
    }

    private void post(Runnable r) {
        if (bg != null) bg.post(r);
    }

    /**
     * Musica online della SWI68 (0.9): sulle auto europee recenti è Amazon Music (servizio di sistema
     * com.saicmotor.onlinemedia.amazon.v2, con login sulla pagina Amazon al primo uso), su altre è Spotify
     * (com.saicmotor.mediacenter). I comandi passano comunque dall'interfaccia "musica online" del servizio media.
     */
    public static final String ONLINE_AMAZON = "com.saicmotor.onlinemedia.amazon.v2", ONLINE_SPOTIFY = "com.saicmotor.mediacenter";
    private volatile String onlinePkg = null, onlineName = "Spotify";
    private volatile boolean onlineChecked;

    /** App della musica online presente sull'auto (Amazon Music prima di Spotify), null se nessuna. */
    public String onlinePackage() {
        return onlinePkg;
    }

    private void detectOnline() {
        android.content.pm.PackageManager pm = ctx.getPackageManager();
        String pkg = null, name = "Spotify";
        for (String[] c : new String[][]{{ONLINE_AMAZON, "Amazon Music"}, {ONLINE_SPOTIFY, "Spotify"}}) {
            try {
                pm.getPackageInfo(c[0], 0);
                pkg = c[0];
                name = c[1];
                break;
            } catch (Exception ignored) {
            }
        }
        onlinePkg = pkg;
        onlineName = name;
        onlineChecked = true;
        Diag.put("media.online.servizio", pkg == null ? "nessuno (né Amazon Music né Spotify)" : name + " · " + pkg);
    }

    /** Apre l'app della musica online (login, libreria): si usa quando non suona nulla. */
    public void openOnlineApp(String why) {
        String pkg = onlinePkg;
        // 1.4.0 (punto 1): aperture che possono partire da sole (ripresa della sorgente): mai sopra una telecamera
        if (!Front.canTakeFront(ctx, "app della musica online (" + why + ")", why.startsWith("tocco"))) return;
        Diag.put("media.online.appAperta", (pkg == null ? "nessuna app" : pkg) + " · " + why + " · " + clock());
        if (pkg == null) return;
        main.post(() -> {
            try {
                Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (i == null) return;
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            } catch (Throwable e) {
                Diag.error("media.online.app", e.toString());
            }
        });
    }

    private boolean hasOnlineTrack() {
        try {
            Audio a = audio(online.binder(), ONL, ONL_MUSIC);
            return a != null && a.name != null && !a.name.trim().isEmpty();
        } catch (Throwable e) {
            return false;
        }
    }

    /** Diagnostica: app di musica sull'auto e sessioni media attive (ogni 10 minuti). */
    private long musicAppsAt = -1;

    private void musicAppsDiag() {
        long now = android.os.SystemClock.uptimeMillis();
        if (musicAppsAt >= 0 && now - musicAppsAt < 600_000) return;
        musicAppsAt = now;
        detectOnline();
        try {
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            StringBuilder sb = new StringBuilder();
            for (android.content.pm.PackageInfo pi : pm.getInstalledPackages(0)) {
                String p = pi.packageName.toLowerCase(java.util.Locale.ROOT);
                if (!(p.contains("amazon") || p.contains("music") || p.contains("spotify") || p.contains("mediacenter")
                        || p.contains("online") || p.contains("deezer") || p.contains("tidal") || p.contains("audio"))) continue;
                if (sb.length() > 0) sb.append(" | ");
                sb.append(pi.packageName).append(' ').append(pi.versionName)
                        .append(pm.getLaunchIntentForPackage(pi.packageName) != null ? " (apribile)" : "");
            }
            Diag.put("media.appMusica", sb.length() == 0 ? "nessuna" : sb.toString());
        } catch (Throwable e) {
            Diag.error("media.appMusica", e.toString());
        }
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            StringBuilder sb = new StringBuilder();
            for (MediaController mc : msm.getActiveSessions(null)) {
                if (sb.length() > 0) sb.append(" | ");
                android.media.session.PlaybackState ps = mc.getPlaybackState();
                android.media.MediaMetadata md = mc.getMetadata();
                sb.append(mc.getPackageName()).append(" stato ").append(ps == null ? "-" : String.valueOf(ps.getState()));
                if (md != null) {
                    CharSequence t = md.getText(android.media.MediaMetadata.METADATA_KEY_TITLE);
                    if (t != null) sb.append(" \"").append(t).append('"');
                }
            }
            Diag.put("media.sessioni", sb.length() == 0 ? "nessuna" : sb.toString());
        } catch (Throwable e) {
            Diag.error("media.sessioni", e.toString());
        }
    }

    private static String clock() {
        return new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date());
    }

    /** Annota l'ultima chiamata al servizio radio, con l'ora (diagnostica: quale chiamata lo fa cadere). */
    private void markRadio(String what) {
        radio.lastCall = what + " alle " + clock();
        // 0.8.8-beta: senza evento (ogni secondo riempiva il registro eventi e copriva l'avvio)
        Diag.putQuiet("radio.ultimaChiamata", radio.lastCall);
    }

    /**
     * Firmware vecchio: motivo per cui ora la radio non va comandata (servizio non avviato o avviato da meno di 30 s),
     * oppure null se si può. Sui firmware nuovi sempre null.
     */
    private String oldRadioBlock() {
        return oldRadioBlock(true);
    }

    /**
     * auto = chiamata del launcher da solo (letture, ripresa): sui firmware vecchi si ferma anche per la pausa di
     * sicurezza di 60 s dopo READY o un cambio di marcia (1.2.3). I tasti dell'utente (auto = false) non la sentono.
     */
    private String oldRadioBlock(boolean auto) {
        if (!oldRadio) return null;
        if (radioBroken) return "servizio radio da riparare (promemoria DAB rotto), riparazione in corso";
        if (auto && SafetyPause.why() != null) return SafetyPause.why();
        if (radio.binder() == null) return "servizio radio non avviato";
        long left = radioUpAt + OLD_RADIO_SETTLE_MS - android.os.SystemClock.uptimeMillis();
        if (left > 0) return "servizio radio avviato da poco (ancora " + (left / 1000 + 1) + " s)";
        return null;
    }

    /** Apre l'app Radio originale: è lei ad avviare il servizio radio, come fa la home MG. */
    private void openRadioApp(String why) {
        if (radioBroken) {
            // aprire l'app avvierebbe il servizio radio, che crasha subito e può far riavviare l'infotainment
            Diag.put("radio.appAperta", "no (riparazione in corso): " + why + " · " + clock());
            return;
        }
        if (!Front.canTakeFront(ctx, "app radio originale (" + why + ")", false)) return;   // 1.4.0 (punto 1)
        Diag.put("radio.appAperta", why + " · " + clock());
        main.post(() -> {
            try {
                Intent i = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName("com.saicmotor.hmi.radio",
                        "com.saicmotor.hmi.radio.app.RadioHomeActivity"));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            } catch (Exception e) {
                Diag.error("radio.app", e.toString());
            }
        });
    }

    /** True se il comando radio va fermato (firmware vecchio, servizio non pronto): al suo posto si apre l'app Radio. */
    private boolean radioBlocked(String what) {
        String why = oldRadioBlock(false);
        if (why == null) return false;
        Diag.put("media.comando", what + " · " + why + (radioBroken ? ": comando non inviato" : ": comando non inviato, aperta l'app Radio"));
        openRadioApp(what + " · " + why);
        return true;
    }

    private boolean radioMarked;

    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            // 1.3.4: schermo spento = nessuna lettura (solo gli eventi del servizio); si riprende appena si riaccende
            if (!screenOn()) {
                bg.postDelayed(this, SCREEN_OFF_CHECK_MS);
                return;
            }
            poll();
            if (!radioMarked && radio.binder() != null) {
                radioMarked = true;
                BootLog.mark(ctx, "radio", null);
            }
            bg.postDelayed(this, 1000);
        }
    };

    // ------------------------------------------------------------------------------------------
    // Lettura stato
    // ------------------------------------------------------------------------------------------

    private static final class Audio {
        long duration;
        String name, artist, album, playTime, cover, path;
        int playState, playerType;
    }

    private static Audio readAudio(Parcel p) {
        Audio a = new Audio();
        p.readLong();                 // id
        a.duration = p.readLong();
        a.name = p.readString();
        a.cover = p.readString();     // copertina (percorso o URL)
        a.path = p.readString();      // percorso del file (dice da quale porta USB suona)
        a.artist = p.readString();
        p.readString();               // userId
        p.readString();               // avatar
        a.album = p.readString();
        p.readLong();                 // addTime
        p.readLong();                 // lastPlayTime
        a.playTime = p.readString();
        a.playState = p.readInt();
        a.playerType = p.readInt();
        return a;
    }

    // --- 2.0.3 (punto 6): elenco dei brani della chiavetta -------------------------------------------------------
    static final int USB_LIST_MAX = 500;
    private static final long USB_LIST_EVERY_MS = 60_000, USB_LIST_SLOW_MS = 1000;
    private List<Track> usbTracks = new ArrayList<>();
    private long usbListAt, usbListTook;
    private String usbListFor = "";

    /**
     * Elenco preso dal servizio media dell'auto (la stessa fonte del brano in onda): getCurrentPlayList, al massimo 500
     * voci. Si rilegge al cambio di cartella/chiavetta o ogni minuto, mai a ogni giro. In marcia, se l'ultima lettura è
     * stata lenta (oltre 1 s), si aspetta la sosta.
     */
    private void usbList(IBinder b, String path) {
        long now = android.os.SystemClock.uptimeMillis();
        String dir = path == null ? "" : path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : path;
        boolean changed = !dir.equals(usbListFor);
        if (!changed && now - usbListAt < USB_LIST_EVERY_MS) return;
        if (usbListTook > USB_LIST_SLOW_MS && SafetyPause.moving() && !usbTracks.isEmpty()) return;
        usbListAt = now;
        usbListFor = dir;
        long t0 = android.os.SystemClock.uptimeMillis();
        List<Track> out = new ArrayList<>();
        String err = null;
        try {
            List<Audio> l = Rpc.call(b, USB, USB_PLAY_LIST, Rpc.NONE, MediaClient::readAudioList);
            if (l != null) for (int i = 0; i < l.size() && out.size() < USB_LIST_MAX; i++) {
                Audio a = l.get(i);
                if (a == null) continue;
                Track tr = new Track();
                tr.index = i;
                tr.title = nz(a.name);
                tr.artist = nz(a.artist);
                tr.path = nz(a.path);
                out.add(tr);
            }
        } catch (Exception e) {
            err = e.getClass().getSimpleName();
        }
        usbListTook = android.os.SystemClock.uptimeMillis() - t0;
        usbTracks = out;
        Diag.put("media.usbElenco", out.size() + " voci" + (out.size() >= USB_LIST_MAX ? " (le prime " + USB_LIST_MAX + ")" : "")
                + " · fonte servizio media dell'auto (getCurrentPlayList, codice " + USB_PLAY_LIST + ") · lettura " + usbListTook + " ms"
                + (err != null ? " · errore " + err + ": il pannello resta come prima" : out.isEmpty() ? " · nessun elenco: il pannello resta come prima" : ""));
    }

    private int usbIndexOf(String path) {
        if (path == null || path.isEmpty()) return -1;
        for (Track tr : usbTracks) if (path.equals(tr.path)) return tr.index;
        return -1;
    }

    /** Lista di AudioInfoBean (createTypedArrayList): numero, poi per ognuno 1 = presente + i campi. */
    private static List<Audio> readAudioList(Parcel p) {
        int n = p.readInt();
        List<Audio> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(p.readInt() != 0 ? readAudio(p) : null);
        return out;
    }

    /** 2.0.3 (punto 6): tocco su un brano dell'elenco USB: suona quel brano. */
    public void playUsbIndex(Track tr) {
        command("brano USB " + (tr.index + 1), () -> {
            Rpc.call(usb.binder(), USB, USB_PLAY_INDEX, p -> p.writeInt(tr.index));
            Diag.put("media.usbElenco", "toccato il brano " + (tr.index + 1) + " di " + usbTracks.size() + " · comando startPlayMusicIndex (" + USB_PLAY_INDEX + ")");
        });
    }

    private static Audio audio(IBinder b, String desc, int code) throws RemoteException {
        return Rpc.call(b, desc, code, Rpc.NONE, p -> Rpc.readNullable(p, MediaClient::readAudio));
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    private static String join(String a, String b) {
        a = nz(a);
        b = nz(b);
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        return a + " · " + b;
    }

    /**
     * 1.0.6 (issue #28): sessione media dell'app AllGo (com.allgo.app.androidauto o com.allgo.carplay.service), null se
     * non c'è. Lo studio della 1.0.5 (media.proiezione) dice che dà titolo e artista anche quando la sessione di
     * RemoteUIMediaBrowserService è vuota.
     */
    /**
     * 1.0.8 (issue #46): posizione attuale dallo stato della sessione: quella inviata più il tempo passato da allora (se
     * suona), come fa Android. Mai oltre la durata. -1 se non c'è.
     */
    private static long position(PlaybackState ps, long durationMs) {
        long pos = ps.getPosition();
        if (pos < 0) return -1;
        long at = ps.getLastPositionUpdateTime();
        if (ps.getState() == PlaybackState.STATE_PLAYING && at > 0) {
            long el = android.os.SystemClock.elapsedRealtime() - at;
            if (el > 0) pos += (long) (el * (ps.getPlaybackSpeed() > 0 ? ps.getPlaybackSpeed() : 1f));
        }
        return durationMs > 0 ? Math.min(pos, durationMs) : pos;
    }

    static final PosGuard POS = new PosGuard();

    /**
     * 1.4.0 (punto 5, SWI68 #59 W4DDA): posizione del brano di CarPlay / Android Auto. La barra avanza da sola
     * dall'ultima posizione valida; torna indietro solo se cambia il brano, oppure se la posizione nuova è aggiornata
     * davvero (lastPositionUpdateTime più recente) e diversa di oltre 3 s. Una posizione rimandata a 0 con lo stesso brano
     * in riproduzione non conta (è il ritorno a zero segnalato). Log media.posizione: una riga per brano e una a ogni
     * posizione che torna indietro (sorgente, posizione, durata, velocità, età dell'aggiornamento, stato; nessun titolo).
     */
    static final class PosGuard {
        /** 1.4.3 (punto 4): le regole stanno in {@link TrackClock} (senza Android, provate in tests/). */
        private final TrackClock clock = new TrackClock();
        /** Per le prove: ora finta (elapsedRealtime). */
        java.util.function.LongSupplier testNow;

        private long now() {
            java.util.function.LongSupplier t = testNow;
            return t != null ? t.getAsLong() : android.os.SystemClock.elapsedRealtime();
        }

        synchronized long next(String src, String title, long dur, PlaybackState ps, long raw) {
            float sp = ps.getPlaybackSpeed() > 0 ? ps.getPlaybackSpeed() : 1f;
            boolean play = ps.getState() == PlaybackState.STATE_PLAYING;
            long r = clock.next(src, title, dur, ps.getPosition(), raw, ps.getLastPositionUpdateTime(), sp, play, now(), ps.getState());
            if (clock.log != null) Diag.put("media.posizione", clock.log);
            return r;
        }
    }

    // ---- 1.0.8 (punto 12): sorgente "App in riproduzione" ------------------------------------------------------
    private volatile MediaController appController;
    private String appLog = "";
    private final java.util.Map<String, String> appLabels = new java.util.HashMap<>();

    private static boolean isPlaying(MediaController c) {
        try {
            PlaybackState ps = c.getPlaybackState();
            return ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Sessione media attiva di un'app installata dall'utente (non di sistema, non AllGo/SAIC, non nostra): prima quella che suona. */
    private MediaController appSession() {
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            MediaController paused = null;
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            for (MediaController mc : msm.getActiveSessions(null)) {
                String p = mc.getPackageName();
                if (p == null || p.startsWith("com.allgo.") || p.startsWith("com.saicmotor.") || p.startsWith("com.mg4.")) continue;
                android.content.pm.ApplicationInfo ai;
                try {
                    ai = pm.getApplicationInfo(p, 0);
                } catch (Exception e) {
                    continue;
                }
                if ((ai.flags & (android.content.pm.ApplicationInfo.FLAG_SYSTEM | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0) continue;
                PlaybackState ps = mc.getPlaybackState();
                int st = ps == null ? PlaybackState.STATE_NONE : ps.getState();
                if (st == PlaybackState.STATE_PLAYING) return mc;
                if (paused == null && (st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_BUFFERING) && mc.getMetadata() != null) paused = mc;
            }
            return paused;
        } catch (Throwable e) {
            return null;
        }
    }

    private String appLabel(String pkg) {
        String l = appLabels.get(pkg);
        if (l != null) return l;
        try {
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            l = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            l = pkg;
        }
        appLabels.put(pkg, l);
        return l;
    }

    /** Log media.app: pacchetto e stato della sessione quando cambiano (mai i titoli). */
    private void noteApp(MediaController app) {
        String txt;
        if (app == null) txt = "nessuna app in riproduzione";
        else {
            PlaybackState ps = app.getPlaybackState();
            txt = app.getPackageName() + " · stato " + (ps == null ? "?" : String.valueOf(ps.getState()));
        }
        if (txt.equals(appLog)) return;
        appLog = txt;
        Diag.put("media.app", txt);
    }

    /** Apre l'app che suona (tocco sulla copertina). */
    public boolean openApp() {
        String pkg = last.appPkg;
        if (pkg.isEmpty()) return false;
        if (!Front.canTakeFront(ctx, "app che suona (tocco)", true)) return false;   // 1.4.0: in R o subito dopo no
        try {
            Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            Diag.error("media.app", "apertura: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private MediaController.TransportControls appControls() throws RemoteException {
        MediaController c = appController;
        if (c == null) throw new RemoteException("nessuna app in riproduzione");
        return c.getTransportControls();
    }

    private MediaController allgoSession() {
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            for (MediaController mc : msm.getActiveSessions(null)) {
                String p = mc.getPackageName();
                if ("com.allgo.app.androidauto".equals(p) || "com.allgo.carplay.service".equals(p)) return mc;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ---- 1.0.7 (issue #30): copertina con CarPlay -----------------------------------------------------------------
    private static final String[][] ART_KEYS = {
            {MediaMetadata.METADATA_KEY_ALBUM_ART, "ALBUM_ART"}, {MediaMetadata.METADATA_KEY_ART, "ART"},
            {MediaMetadata.METADATA_KEY_DISPLAY_ICON, "DISPLAY_ICON"}};
    private static final String[][] ART_URI_KEYS = {
            {MediaMetadata.METADATA_KEY_ALBUM_ART_URI, "ALBUM_ART_URI"}, {MediaMetadata.METADATA_KEY_ART_URI, "ART_URI"},
            {MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI, "DISPLAY_ICON_URI"}};
    private String artUri = "";
    private Bitmap artFromUri;
    private String artLog = "";

    /**
     * Copertina di CarPlay / Android Auto, solo in lettura. Si provano, in ordine: la sessione di RemoteUI (quella di
     * sempre), poi le sessioni delle app AllGo (CarPlay e Android Auto). In ognuna: le immagini ALBUM_ART, ART e
     * DISPLAY_ICON, l'icona della descrizione, poi gli indirizzi (…_URI, icona della descrizione) se sono locali
     * (content://, file://, android.resource://): mai internet. L'immagine da un indirizzo si legge una volta e si
     * ricorda finché l'indirizzo non cambia. Log media.copertina quando cambia l'esito (nomi delle chiavi e dimensioni,
     * mai titoli).
     */
    private Bitmap projectionArt(MediaController main, int src) {
        java.util.List<MediaController> list = new ArrayList<>();
        if (main != null) list.add(main);
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            for (MediaController mc : msm.getActiveSessions(null)) {
                String p = mc.getPackageName();
                if (p.startsWith("com.allgo.") && (main == null || !mc.getSessionToken().equals(main.getSessionToken()))) list.add(mc);
            }
        } catch (Throwable ignored) {
        }
        StringBuilder seen = new StringBuilder();
        Bitmap found = null;
        String how = "nessuna";
        for (MediaController mc : list) {
            MediaMetadata m;
            try {
                m = mc.getMetadata();
            } catch (Throwable e) {
                continue;
            }
            if (m == null) continue;
            String pk = mc.getPackageName().replace("com.allgo.", "");
            for (String[] k : ART_KEYS) {
                Bitmap b = m.getBitmap(k[0]);
                if (b == null) continue;
                seen.append(' ').append(pk).append(':').append(k[1]).append(' ').append(b.getWidth()).append('×').append(b.getHeight());
                if (found == null) {
                    found = b;
                    how = pk + " " + k[1];
                }
            }
            android.media.MediaDescription d = m.getDescription();
            if (d != null && d.getIconBitmap() != null) {
                Bitmap b = d.getIconBitmap();
                seen.append(' ').append(pk).append(":icona ").append(b.getWidth()).append('×').append(b.getHeight());
                if (found == null) {
                    found = b;
                    how = pk + " icona della descrizione";
                }
            }
            java.util.List<String> uris = new ArrayList<>();
            for (String[] k : ART_URI_KEYS) {
                String u = m.getString(k[0]);
                if (u == null || u.isEmpty()) continue;
                seen.append(' ').append(pk).append(':').append(k[1]).append('(').append(scheme(u)).append(')');
                uris.add(u);
            }
            if (d != null && d.getIconUri() != null) {
                seen.append(' ').append(pk).append(":iconaUri(").append(scheme(d.getIconUri().toString())).append(')');
                uris.add(d.getIconUri().toString());
            }
            if (found == null) {
                for (String u : uris) {
                    Bitmap b = loadLocalArt(u);
                    if (b != null) {
                        found = b;
                        how = pk + " indirizzo " + scheme(u);
                        break;
                    }
                }
            }
        }
        String log = (src == SRC_CARPLAY ? "CarPlay" : "Android Auto") + " · sessioni " + list.size() + " · chiavi:"
                + (seen.length() == 0 ? " nessuna" : seen.toString()) + " · esito " + (found != null ? "copertina da " + how : "nessuna copertina");
        if (!log.equals(artLog)) {
            artLog = log;
            Diag.put("media.copertina", log);
        }
        return found;
    }

    private static String scheme(String u) {
        int i = u.indexOf(':');
        return i > 0 && i < 20 ? u.substring(0, i) : "?";
    }

    /** Immagine da un indirizzo locale (content, file, android.resource), ridotta a 512 px; null altrimenti. */
    private Bitmap loadLocalArt(String u) {
        if (u.equals(artUri)) return artFromUri;
        artUri = u;
        artFromUri = null;
        String sc = scheme(u);
        if (!"content".equals(sc) && !"file".equals(sc) && !"android.resource".equals(sc)) return null;
        try {
            android.net.Uri uri = android.net.Uri.parse(u);
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (java.io.InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
            int sample = 1;
            while (o.outWidth / (sample * 2) >= 512 && o.outHeight / (sample * 2) >= 512) sample *= 2;
            o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = sample;
            try (java.io.InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                artFromUri = android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
        } catch (Throwable e) {
            Diag.putQuiet("media.copertinaUri", sc + ": " + e.getClass().getSimpleName());
            artFromUri = null;
        }
        return artFromUri;
    }

    /** 1.0.6: tocco sul pulsante CarPlay/AA tra le sorgenti: play alla sessione AllGo, altrimenti il tasto del servizio. */
    /**
     * 1.2.0 (issue #28): chip AA/CarPlay tra le sorgenti = solo l'audio. Play alla sessione AllGo (o comando remoto); dopo
     * 3 s, se non suona, un secondo tentativo con il comando remoto. Log media.sorgente con chip ed esito.
     */
    public void projectionAudio(int src) {
        chosen = src;
        btGen++;
        String name = sourceName(src);
        post(() -> {
            String how;
            try {
                MediaController a = allgoSession();
                if (a != null) {
                    a.getTransportControls().play();
                    how = "play alla sessione " + a.getPackageName();
                } else {
                    remotePlay(true);
                    how = "comando remoto play";
                }
            } catch (Exception e) {
                how = "errore " + e.getClass().getSimpleName();
            }
            final String h = how;
            if (bg != null) bg.postDelayed(() -> {
                poll();
                State s = last;
                boolean ok = s.playing && s.activeSrc == src;
                String extra = "";
                if (!ok) {
                    try {
                        remotePlay(true);
                        extra = " · secondo tentativo con il comando remoto";
                    } catch (Exception e) {
                        extra = " · secondo tentativo non riuscito: " + e.getClass().getSimpleName();
                    }
                }
                Diag.put("media.sorgente", "chip " + name + " toccato · solo audio (nessuna schermata aperta) · " + h + " · "
                        + (ok ? "suona dopo 3 s" : "non suona dopo 3 s") + extra);
            }, 3000);
        });
    }

    /** Riserva: CarPlay / Android Auto dalla sessione media attiva delle app AllGo (0 se nessuna). */
    private int projectionFromSessions() {
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            for (MediaController mc : msm.getActiveSessions(null)) {
                String p = mc.getPackageName();
                if ("com.allgo.app.androidauto".equals(p)) return DEV_AAUTO;
                if ("com.allgo.carplay.service".equals(p)) return DEV_CARPLAY;
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private void poll() {
        State s = new State();

        // CarPlay / Android Auto collegato?
        // 1.0.4 (punto E5): fonte principale il servizio AllGo (getActiveRemoteDevice, codice 15: null = nessuna
        // sessione; tipo 1 CarPlay, 2 Android Auto). Se non risponde, le sessioni media delle app AllGo.
        IBinder r = rui.binder();
        String projSrc = "AllGo (codice 15)";
        boolean ruiOk = false;
        if (r != null) {
            try {
                int[] dev = Rpc.call(r, RUI, RUI_ACTIVE_DEVICE, Rpc.NONE, p -> Rpc.readNullable(p, q -> {
                    int session = q.readInt();
                    String name = q.readString();
                    q.readString();
                    q.readString();
                    int type = q.readInt();
                    s.deviceName = nz(name);
                    return new int[]{type, session};
                }));
                s.deviceType = dev == null ? 0 : dev[0];
                ruiOk = true;
                // nel log niente nome del telefono (dato personale)
                Diag.put("carplay.dispositivo", dev == null ? "nessuno" : ("tipo " + dev[0] + ", sessione " + dev[1]));
            } catch (Exception e) {
                Diag.error("carplay", e.toString());
            }
        }
        if (!ruiOk) {
            projSrc = "sessioni media AllGo (servizio AllGo non risponde)";
            s.deviceType = projectionFromSessions();
        }
        Diag.putQuiet("proiezione", "fonte " + projSrc + " · " + (s.deviceType == DEV_AAUTO ? "AA" : s.deviceType == DEV_CARPLAY ? "CarPlay" : "nessuna"));
        if (radioInsteadOfPhoneAt != 0 && s.deviceType != 0) phoneArrivedLate(s);
        AaConnect.onDevice(ctx, s.deviceType);   // 1.3.7 (punto 8C): collegamento del telefono

        // sorgenti disponibili (come la lista dell'originale)
        s.sources.add(SRC_RADIO);
        s.sources.add(SRC_USB);
        s.sources.add(SRC_BT);
        musicAppsDiag();
        // 0.9.1: "Musica online" solo se l'auto ha Amazon Music o Spotify (i firmware vecchi non hanno nessuno dei due)
        if (!onlineChecked || onlinePkg != null) s.sources.add(SRC_ONLINE);
        if (s.deviceType == DEV_CARPLAY) s.sources.add(SRC_CARPLAY);
        if (s.deviceType == DEV_AAUTO) s.sources.add(SRC_AAUTO);
        // 1.0.8 (punto 12): "App in riproduzione", solo con una sessione attiva di un'app non di sistema
        MediaController app = appSession();
        appController = app;
        if (app != null) {
            s.appPkg = app.getPackageName();
            s.appLabel = appLabel(s.appPkg);
            s.sources.add(SRC_APP);
        }
        noteApp(app);

        // sorgente attiva secondo il servizio media
        int active = 0;
        IBinder st = status.binder();
        if (st != null) {
            try {
                int player = Rpc.callInt(st, ST, ST_GET_PLAYER);
                int source = Rpc.callInt(st, ST, ST_GET_SOURCE);
                Diag.put("media.player", player);
                Diag.put("media.sorgenteAudio", source);
                active = mapSource(source, player);
            } catch (Exception e) {
                Diag.error("media.stato", e.toString());
            }
        }
        if (active == 0 && radioPlaying) active = SRC_RADIO;
        // CarPlay / Android Auto: il servizio media continua a dire "radio" (sorgente 3, player 4) anche quando suona il
        // telefono. Se la sessione di RemoteUIMediaBrowserService è in riproduzione, quella è la sorgente attiva (come SWI69).
        boolean remotePlaying = false;
        MediaController rc = controller;
        if (s.deviceType != 0 && rc != null) {
            try {
                PlaybackState ps = rc.getPlaybackState();
                remotePlaying = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
                Diag.put("carplay.riproduzione", ps == null ? "nessuno stato" : "stato " + ps.getState());
            } catch (Exception ignored) {
            }
        }
        if (remotePlaying) {
            int remoteSrc = s.deviceType == DEV_AAUTO ? SRC_AAUTO : SRC_CARPLAY;
            if (!remoteWasPlaying && chosen != remoteSrc) chosen = 0;   // il telefono ha appena iniziato a suonare: si mostra lui
            active = remoteSrc;
        }
        remoteWasPlaying = remotePlaying;
        boolean appPlaying = !remotePlaying && app != null && isPlaying(app);
        if (appPlaying) {
            if (!appWasPlaying && chosen != SRC_APP) chosen = 0;   // l'app ha appena iniziato a suonare: si mostra lei
            active = SRC_APP;
        }
        appWasPlaying = appPlaying;
        Diag.put("media.attiva", sourceName(active) + (remotePlaying ? " (sessione CarPlay/AA in riproduzione)" : ""));
        // di default si vede la sorgente in riproduzione, altrimenti la radio; con i pulsanti se ne sceglie un'altra
        int shown = chosen != 0 ? chosen : (active != 0 ? active : SRC_RADIO);
        if (!s.sources.contains(shown)) shown = active != 0 && s.sources.contains(active) ? active : SRC_RADIO;
        s.source = shown;
        s.activeSrc = active;

        try {
            fill(s, shown, active == shown);
        } catch (Exception e) {
            Diag.error("media." + sourceName(shown), e.toString());
        }
        noteRealSource(s);
        if (s.deviceType != 0) projectionStudy(s);

        Bundle t = tbt;
        if (t != null && (s.deviceType != 0)) {
            s.tbtActive = t.getBoolean("IS_TBT_ACTIVE", false);
            s.tbtDistance = (nz(String.valueOf(t.get("DIST_TO_NEXT_JUNCTION"))) + " "
                    + nz(String.valueOf(t.get("DIST_TO_NEXT_JUNCTION_UNIT")))).replace("null", "").trim();
            s.tbtRoad = nz(t.getString("ROAD_AFTER_JUNCTION"));
        }

        Mg4RadioLink rl = radioLink;
        if (rl != null) {
            if (s.activeSrc != lastActiveSrc && !rl.active()) rl.retry("cambio di sorgente");
            // 2.0.3 (correzione 2b): rilettura ogni 30 s solo se la home o la barra mostrano davvero la radio
            rl.setRadioOn(running && radioShown && s.activeSrc == SRC_RADIO);
        }
        last = s;
        lastActiveSrc = s.activeSrc;
        main.post(() -> {
            if (listener != null) listener.onMediaState(s);
        });
    }

    private String lastProjStudy;

    /**
     * 1.0.5 (issue #30, solo studio): con CarPlay/Android Auto attivo, quali sorgenti di metadati esistono. Nel log solo
     * pacchetti e sì/no (titolo, artista, copertina), MAI i testi. Riga media.proiezione, scritta quando cambia.
     */
    private void projectionStudy(State s) {
        StringBuilder sb = new StringBuilder(s.deviceType == DEV_AAUTO ? "AA" : "CarPlay");
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            java.util.List<MediaController> list = msm.getActiveSessions(null);
            sb.append(" · sessioni ").append(list.size());
            for (MediaController mc : list) {
                android.media.MediaMetadata md = mc.getMetadata();
                PlaybackState ps = mc.getPlaybackState();
                boolean ti = md != null && md.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) != null;
                boolean ar = md != null && md.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) != null;
                boolean co = md != null && (md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART) != null
                        || md.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART) != null
                        || md.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART_URI) != null);
                sb.append(" | ").append(mc.getPackageName()).append(" stato ").append(ps == null ? "?" : String.valueOf(ps.getState()))
                        .append(" titolo ").append(ti ? "sì" : "no").append(" artista ").append(ar ? "sì" : "no")
                        .append(" copertina ").append(co ? "sì" : "no");
            }
        } catch (Exception e) {
            sb.append(" · sessioni non leggibili (").append(e.getClass().getSimpleName()).append(")");
        }
        boolean remoteShown = s.source == SRC_CARPLAY || s.source == SRC_AAUTO;
        sb.append(" · riquadro media del launcher: ").append(remoteShown ? "titolo " + (s.title.isEmpty() ? "no" : "sì")
                + " artista " + (s.subtitle.isEmpty() ? "no" : "sì") + " copertina " + (s.art != null ? "sì" : "no") : "sorgente mostrata non CarPlay/AA");
        boolean cluster;
        try {
            ctx.getPackageManager().getPackageInfo("com.saicmotor.hmi.clusterprojection", 0);
            cluster = true;
        } catch (Exception e) {
            cluster = false;
        }
        sb.append(" · clusterprojection ").append(cluster ? "installato (nessuna sessione media propria se non è nell'elenco)" : "assente");
        String txt = sb.toString();
        if (!txt.equals(lastProjStudy)) {
            lastProjStudy = txt;
            Diag.put("media.proiezione", txt);
        }
    }

    /** Codici sorgente del servizio media → sorgente del launcher (dall'analisi dell'originale). */
    private static int mapSource(int audioSource, int player) {
        switch (audioSource) {
            case 3: return SRC_RADIO;   // MEDIA_SOURCE_RAIDO
            case 6: return SRC_USB;
            case 5: return SRC_BT;
            case 14: return SRC_ONLINE;
            case 50: return SRC_CARPLAY;
            case 70: return SRC_AAUTO;
            default:
                break;
        }
        // sorgente nota ma non gestita (es. video USB): non indovinare dal tipo di player
        if (audioSource > 0) return 0;
        switch (player) {
            case 2: return SRC_USB;
            case 3: return SRC_ONLINE;
            case 4: return SRC_BT;
            default: return 0;
        }
    }

    // --- 2.0.4 (punto 7, issue SWI132 #7): copertina della musica USB ---------------------------------------------
    private static final int COVER_PX = 512;   // lato più lungo tenuto in memoria (riquadro Media e barra)
    private String coverTrack = "", coverKey = "", coverLast = "";
    private android.graphics.Bitmap coverBmp;
    private final java.util.Set<Integer> coverWith = new java.util.HashSet<>(), coverWithout = new java.util.HashSet<>();

    /** Copertina del brano USB in onda, o null (icona di oggi). Solo quella del brano in onda resta in memoria. */
    private android.graphics.Bitmap usbCover(Audio a) {
        String track = a == null ? "" : nz(a.path), cover = a == null ? "" : nz(a.cover);
        if (!track.equals(coverTrack)) {   // brano nuovo: la copertina vecchia sparisce subito
            coverTrack = track;
            coverKey = "";
            coverBmp = null;
        }
        if (cover.equals(coverKey)) return coverBmp;
        coverKey = cover;
        coverBmp = null;
        UsbCover.Kind k = UsbCover.kind(cover, track);
        String esito, misure = "";
        if (UsbCover.readable(k)) {
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                decodeCover(k, cover, o);
                if (UsbCover.tooBig(o.outWidth, o.outHeight)) {
                    esito = o.outWidth <= 0 ? "immagine non leggibile: icona generica" : "immagine enorme: icona generica";
                } else {
                    misure = o.outWidth + "×" + o.outHeight;
                    o.inJustDecodeBounds = false;
                    o.inSampleSize = UsbCover.sample(o.outWidth, o.outHeight, COVER_PX);
                    android.graphics.Bitmap bm = decodeCover(k, cover, o);
                    if (bm != null && Math.max(bm.getWidth(), bm.getHeight()) > COVER_PX) {
                        float f = COVER_PX / (float) Math.max(bm.getWidth(), bm.getHeight());
                        bm = android.graphics.Bitmap.createScaledBitmap(bm, Math.max(1, Math.round(bm.getWidth() * f)), Math.max(1, Math.round(bm.getHeight() * f)), true);
                    }
                    coverBmp = bm;
                    esito = bm == null ? "locale non leggibile: icona generica" : "mostrata";
                }
            } catch (Throwable e) {   // anche OutOfMemoryError: mai un arresto per una copertina
                coverBmp = null;
                esito = "locale non leggibile (" + e.getClass().getSimpleName() + "): icona generica";
            }
        } else {
            esito = k == UsbCover.Kind.EMPTY ? "campo vuoto: icona generica" : "non usato: icona generica";
        }
        if (!track.isEmpty() && coverWith.size() + coverWithout.size() < 5000) {   // solo conteggi, con un tetto
            int h = track.hashCode();
            if (coverBmp != null) {
                coverWith.add(h);
                coverWithout.remove(h);
            } else if (!coverWith.contains(h)) coverWithout.add(h);
        }
        String tipo = k == UsbCover.Kind.EMPTY ? "vuoto" : k == UsbCover.Kind.INTERNET ? "internet"
                : UsbCover.readable(k) ? (coverBmp != null ? "locale leggibile" : "locale non leggibile") : "altro";
        String key = tipo + " · " + UsbCover.label(k) + " · " + esito;
        if (!key.equals(coverLast)) {   // solo quando cambia l'esito (le misure non contano); mai titoli, file o percorsi
            coverLast = key;
            Diag.put("media.copertina", "USB · campo «cover» di USB_CURRENT: " + key + (misure.isEmpty() ? "" : " · misure " + misure));
        }
        Diag.putQuiet("verifica.copertinaUsb", (coverWith.isEmpty() ? "· " : "✓ ") + "brani USB con copertina " + coverWith.size()
                + ", senza " + coverWithout.size() + " in questo avvio · fonte: campo «cover» del servizio media SAIC (i file musicali non si aprono)");
        return coverBmp;
    }

    private android.graphics.Bitmap decodeCover(UsbCover.Kind k, String cover, android.graphics.BitmapFactory.Options o) throws Exception {
        if (k == UsbCover.Kind.PATH || k == UsbCover.Kind.FILE_URI) {
            String p = k == UsbCover.Kind.FILE_URI ? android.net.Uri.parse(cover).getPath() : cover;
            java.io.File f = new java.io.File(p);
            if (!f.isFile() || f.length() > 20_000_000L) return null;
            return android.graphics.BitmapFactory.decodeFile(p, o);
        }
        try (java.io.InputStream in = ctx.getContentResolver().openInputStream(android.net.Uri.parse(cover))) {
            return in == null ? null : android.graphics.BitmapFactory.decodeStream(in, null, o);
        }
    }

    private void fill(State s, int src, boolean isActive) throws RemoteException {
        switch (src) {
            case SRC_USB: {
                IBinder b = usb.binder();
                if (b == null) return;
                Audio a = audio(b, USB, USB_CURRENT);
                s.playing = Rpc.callBool(b, USB, USB_IS_PLAYING);
                usbPorts(b, a == null ? null : a.path, false);
                if (a != null) {
                    s.title = nz(a.name);
                    s.subtitle = join(a.artist, a.album);
                }
                s.art = usbCover(a);   // 2.0.4 (punto 7): campo «cover» di USB_CURRENT, solo locale
                usbList(b, a == null ? null : a.path);
                s.usbTracks = usbTracks;
                s.usbIndex = usbIndexOf(a == null ? null : a.path);
                long dur = Rpc.call(b, USB, USB_DURATION, Rpc.NONE, Parcel::readLong);
                s.durationMs = usbDur > 0 ? usbDur : dur;
                s.positionMs = usbPos;
                if (s.title.isEmpty()) s.title = com.mg4.launcher.L.s(com.mg4.launcher.R.string.no_track);
                if (s.subtitle.isEmpty()) s.subtitle = com.mg4.launcher.L.s(com.mg4.launcher.R.string.plug_usb);
                break;
            }
            case SRC_BT: {
                IBinder b = bt.binder();
                if (b == null) return;
                Audio a = audio(b, BT, BT_META);
                s.playing = Rpc.callBool(b, BT, BT_STATE);
                int conn = Rpc.callInt(b, BT, BT_CONN);
                Diag.put("media.bt.connessione", conn);
                // 1.0.3: titolo e artista prima dalla sessione Bluetooth (A2DP/AVRCP), poi dal servizio media SAIC
                btInfo(s, a);
                s.positionMs = btPos;
                if (s.title.isEmpty()) s.title = com.mg4.launcher.L.s(com.mg4.launcher.R.string.bt_music);
                if (s.subtitle.isEmpty()) s.subtitle = com.mg4.launcher.L.s(com.mg4.launcher.R.string.bt_start);
                break;
            }
            case SRC_ONLINE: {
                IBinder b = online.binder();
                if (b == null) return;
                Audio a = audio(b, ONL, ONL_MUSIC);
                int stt = Rpc.callInt(b, ONL, ONL_STATUS);
                Diag.put("media.online.stato", stt);
                s.playing = isActive && stt == 1;
                if (a != null) {
                    s.title = nz(a.name);
                    s.subtitle = join(a.artist, onlineName);
                    s.durationMs = a.duration;
                }
                if (s.title.isEmpty()) s.title = com.mg4.launcher.L.s(com.mg4.launcher.R.string.online_music);
                if (s.subtitle.isEmpty()) s.subtitle = onlineName;
                break;
            }
            case SRC_RADIO: {
                IBinder b = radio.binder();
                if (radio.fragile()) {
                    s.title = com.mg4.launcher.L.s(com.mg4.launcher.R.string.src_radio);
                    s.subtitle = com.mg4.launcher.L.s(com.mg4.launcher.R.string.radio_protected);
                    return;
                }
                if (oldRadio && !radioBroken && radio.binder() != null && oldRadioBlock(false) == null && SafetyPause.why() != null) {
                    // 1.2.3: pausa di sicurezza (60 s dopo READY o un cambio marcia): nessuna lettura, a schermo resta
                    // l'ultima stazione letta invece della scritta di attesa
                    State p = last;
                    if (p != null && p.source == SRC_RADIO) {
                        s.title = p.title;
                        s.subtitle = p.subtitle;
                        s.radioFreq = p.radioFreq;
                        s.radioUnit = p.radioUnit;
                        s.radioBand = p.radioBand;
                        s.stationKey = p.stationKey;
                        s.radioKhz = p.radioKhz;
                        s.logo = p.logo;
                        s.favorites = p.favorites;
                        s.stations = p.stations;
                        s.playing = p.playing;
                    }
                    Diag.put("radio.attesa", SafetyPause.why().replaceAll(" \\(ancora [0-9]+ s\\)", ""));
                    return;
                }
                if (oldRadio && oldRadioBlock() != null) {
                    s.title = com.mg4.launcher.L.s(com.mg4.launcher.R.string.src_radio);
                    s.subtitle = com.mg4.launcher.L.s(radioBroken ? com.mg4.launcher.R.string.radio_repairing
                            : com.mg4.launcher.R.string.radio_waiting);
                    s.radioUnit = "";
                    Diag.put("radio.attesa", oldRadioBlock());
                    return;
                }
                if (oldRadio) Diag.put("radio.attesa", "nessuna: servizio pronto, comandi attivi");   // 0.8.7-beta
                if (b == null) return;
                markRadio("stazione corrente (19)");
                Rpc.call(b, RAD, RAD_CURRENT, Rpc.NONE, p -> Rpc.readNullable(p, q -> {
                    q.readInt();                       // enable (byte)
                    String name = q.readString();
                    q.readInt();                       // isRds (byte)
                    q.readString();                    // cover
                    int khz = q.readInt();
                    int type = q.readInt();
                    int state = q.readInt();           // 1 = in onda, 2 = in pausa
                    q.readInt();                       // isCollection (byte)
                    String sub = q.readString();
                    curRssi = q.readInt();             // rssi (2.0.3: nel log del logo DAB)
                    int eid = q.readInt();             // ensembleId
                    long sid = q.readLong();           // serviceId
                    q.readInt();                       // pty
                    int secId = q.readInt();           // secondaryServiceId
                    int fIndex = q.readInt();          // frequencyIndex
                    Station cur = new Station();
                    cur.band = type;
                    cur.khz = khz;
                    cur.sid = sid;
                    cur.eid = eid;
                    cur.secId = secId;
                    cur.index = fIndex;
                    current = cur;
                    radioState = state;
                    Diag.put("radio.stato", state);
                    char[] service = q.createCharArray();
                    char[] ensemble = q.createCharArray();
                    q.createCharArray();               // dlPlus
                    char[] dls = q.createCharArray();
                    s.radioBand = type;
                    String stName = type == BAND_DAB && service != null ? new String(service).trim() : nz(name);
                    s.stationKey = StationLogos.key(type, sid, khz, stName);
                    s.radioKhz = type == BAND_DAB ? 0 : khz;
                    if (type == BAND_DAB) {
                        s.radioFreq = "DAB";
                        s.radioUnit = ensemble != null ? new String(ensemble).trim() : "";
                        s.title = service != null ? new String(service).trim() : nz(name);
                    } else if (type == BAND_AM) {
                        s.radioFreq = String.valueOf(khz);
                        s.radioUnit = "kHz";
                        s.title = nz(name);
                    } else {
                        s.radioFreq = String.format(com.mg4.launcher.L.locale(), "%.1f", khz / 1000f);
                        s.radioUnit = "MHz";
                        s.title = nz(name);
                    }
                    String text = dls != null ? new String(dls).trim() : "";
                    s.subtitle = !text.isEmpty() ? text : nz(sub);
                    Diag.put("radio.corrente", "banda " + type + ", " + khz + " kHz, " + s.title);
                    return null;
                }));
                // stato reale del servizio radio (1 = in onda); il comando appena dato prevale per 3 s
                long now = android.os.SystemClock.uptimeMillis();
                s.playing = now < radioHoldUntil ? radioPlaying : (radioState > 0 ? radioState == 1 : isActive || radioPlaying);
                // 2.0.3 (punto 2, issue SWI68 #81): un logo trasmesso in DAB si salva solo se è davvero della stazione in
                // onda. Con ricezione debole arrivava l'immagine di un'altra stazione del multiplex («90s90s»). Prima
                // lettura al cambio di stazione, seconda almeno 3 s dopo: si salva solo se la stazione (SId) non è
                // cambiata nel frattempo e le due immagini sono uguali (segnale stabile); altrimenti si scarta.
                if (s.radioBand == BAND_DAB && current != null && radDabLogo >= 0) {
                    long tNow = android.os.SystemClock.uptimeMillis();
                    boolean newStation = s.stationKey == null || !s.stationKey.equals(dabLogoKey);
                    boolean confirm = !newStation && dabLogoFirst != null && tNow - dabLogoAt >= DAB_LOGO_CONFIRM_MS;
                    if (newStation || confirm) {
                        try {
                            markRadio("logo DAB (" + radDabLogo + ")");
                            Bitmap logo = Rpc.call(b, RAD, radDabLogo, Rpc.NONE, p -> Rpc.readNullable(p, Bitmap.CREATOR::createFromParcel));
                            if (newStation) {
                                dabLogoKey = s.stationKey;
                                dabLogoSid = current.sid;
                                dabLogoFirst = logo;
                                dabLogoAt = tNow;
                            } else {
                                boolean same = logo != null && logo.sameAs(dabLogoFirst);
                                boolean sidOk = current.sid == dabLogoSid;
                                if (same && sidOk) logos.put(s.stationKey, s.title, logo);
                                Diag.put("radio.logoDab", (same && sidOk ? "salvato" : "scartato (" + (!sidOk ? "stazione cambiata mentre arrivava"
                                        : logo == null ? "seconda lettura vuota" : "immagine diversa alla seconda lettura: segnale instabile") + ")")
                                        + " · " + s.title + " · SId " + Long.toHexString(current.sid) + " · rssi " + curRssi);
                                dabLogoFirst = null;
                            }
                        } catch (Exception e) {
                            Diag.error("radio.logo", e.toString());
                        }
                    }
                }
                s.logo = logos.get(s.stationKey, s.title);
                loadFavorites(b);
                s.favorites = favorites;
                fromMg4Radio(s);   // 2.0.3 (punto 3): con MG4 Radio collegata stazione, nome, testo, preferite e loghi da lei
                loadStations(b, s.radioBand);
                s.stations = stations;
                if (s.title.isEmpty()) s.title = s.radioFreq.isEmpty() ? com.mg4.launcher.L.s(com.mg4.launcher.R.string.src_radio) : s.radioFreq + " " + s.radioUnit;
                break;
            }
            case SRC_APP: {
                MediaController c = appController;
                if (c == null) break;
                MediaMetadata m = c.getMetadata();
                PlaybackState ps = c.getPlaybackState();
                if (m != null) {
                    s.title = nz(m.getString(MediaMetadata.METADATA_KEY_TITLE));
                    s.subtitle = join(m.getString(MediaMetadata.METADATA_KEY_ARTIST), m.getString(MediaMetadata.METADATA_KEY_ALBUM));
                    s.durationMs = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
                    Bitmap a = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                    if (a == null) a = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
                    s.art = a;
                }
                if (ps != null) {
                    s.playing = ps.getState() == PlaybackState.STATE_PLAYING;
                    s.positionMs = position(ps, s.durationMs);
                }
                if (s.title.isEmpty()) s.title = s.appLabel;
                break;
            }
            case SRC_CARPLAY:
            case SRC_AAUTO: {
                MediaController c = controller;
                if (c != null) {
                    MediaMetadata m = c.getMetadata();
                    PlaybackState ps = c.getPlaybackState();
                    if (m != null) {
                        s.title = nz(m.getString(MediaMetadata.METADATA_KEY_TITLE));
                        s.subtitle = join(m.getString(MediaMetadata.METADATA_KEY_ARTIST), m.getString(MediaMetadata.METADATA_KEY_ALBUM));
                        s.durationMs = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
                    }
                    if (ps != null) {
                        s.playing = ps.getState() == PlaybackState.STATE_PLAYING;
                        // 1.0.8 (issue #46): AA manda la posizione di rado: si fa avanzare dall'ora dell'ultimo aggiornamento
                        // 1.4.0 (punto 5): e non torna indietro per sbaglio (Spotify su CarPlay tornava a zero dopo 4–14 s)
                        s.positionMs = POS.next(src == SRC_CARPLAY ? "CarPlay" : "Android Auto", s.title, s.durationMs, ps, position(ps, s.durationMs));
                    }
                }
                // 1.0.6: se la sessione RemoteUI è vuota, titolo e artista dalla sessione dell'app AllGo; copertina se c'è
                if (s.title.isEmpty()) {
                    MediaController a = allgoSession();
                    MediaMetadata m = a == null ? null : a.getMetadata();
                    if (m != null) {
                        s.title = nz(m.getString(MediaMetadata.METADATA_KEY_TITLE));
                        s.subtitle = join(m.getString(MediaMetadata.METADATA_KEY_ARTIST), m.getString(MediaMetadata.METADATA_KEY_ALBUM));
                        if (s.durationMs <= 0) s.durationMs = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
                    }
                }
                if (s.art == null) s.art = projectionArt(c, src);
                if (s.title.isEmpty()) s.title = src == SRC_CARPLAY ? "CarPlay" : "Android Auto";
                if (s.subtitle.isEmpty()) s.subtitle = s.deviceName.isEmpty() ? com.mg4.launcher.L.s(com.mg4.launcher.R.string.from_phone) : s.deviceName;
                break;
            }
            default:
                break;
        }
    }

    // ------------------------------------------------------------------------------------------
    // Comandi
    // ------------------------------------------------------------------------------------------

    /** Frecce ‹ ›: passa alla sorgente precedente/successiva e la avvia, come l'originale. */
    public void cycleSource(int dir) {
        State s = last;
        List<Integer> list = s.sources;
        if (list.isEmpty()) return;
        int i = list.indexOf(s.source);
        int next = list.get(((i < 0 ? 0 : i) + dir + list.size()) % list.size());
        selectSource(next);
    }

    public void selectSource(int src) {
        chosen = src;
        btGen++;   // 1.0.3: un avvio Bluetooth ancora in attesa non deve più rubare l'audio alla sorgente scelta
        command("avvio " + sourceName(src), () -> startSource(src));
    }

    // ---- comandi con nuovo tentativo -------------------------------------------------------

    private interface Cmd {
        void run() throws Exception;
    }

    /** 1.0.2 (punto 3): nuovi tentativi con attesa crescente (1, 2, 4 s) se il servizio non è ancora pronto. */
    private static final long[] RETRY_WAIT_MS = {1000, 2000, 4000};

    /**
     * Esegue un comando media. Subito dopo l'accensione il servizio può non essere ancora pronto
     * ("binder non disponibile", "servizio radio non collegato", "Result::NOT_INITIALIZED"): si riprova in background
     * con attesa crescente, senza bloccare l'interfaccia e senza errori se un tentativo successivo riesce.
     * L'esito di play e salto finisce nella diagnostica (media.comando); i tentativi in media.attesa / radio.tentativi.
     */
    private void command(String what, Cmd cmd) {
        post(() -> {
            // comando per la radio: "avvio RADIO", oppure play/salto con la radio come sorgente mostrata
            // (passare dalla radio a USB/Bluetooth non è un comando radio)
            boolean toRadio = what.startsWith("avvio ") ? what.endsWith(sourceName(SRC_RADIO)) : last.source == SRC_RADIO;
            if (toRadio && radio.fragile()) {
                Diag.put("media.comando", what + " · radio protetta: comando non inviato (usa l'app Radio)");
                return;
            }
            if (toRadio && radioBlocked(what)) return;
            // "sorgente radio su" al nuovo tentativo solo per i comandi che fanno partire la radio, mai per pausa o salto
            boolean startLike = toRadio && (what.startsWith("avvio ") || what.equals("play") && !last.playing);
            attempt(what, cmd, 0, toRadio, startLike, null);
        });
    }

    /** Comando radio (banda, sintonia) con lo stesso nuovo tentativo. */
    private void radioCommand(String what, Cmd cmd) {
        post(() -> {
            if (radio.fragile()) {
                Diag.put("media.comando", what + " · radio protetta: comando non inviato (usa l'app Radio)");
                return;
            }
            if (radioBlocked(what)) return;
            attempt(what, cmd, 0, true, true, null);
        });
    }

    private static boolean notReady(Exception e) {
        String msg = String.valueOf(e.getMessage()) + " " + e;
        return msg.contains("NOT_INITIALIZED") || msg.contains("binder non disponibile") || msg.contains("non collegato");
    }

    /**
     * 1.0.4 (punto C1): all'accensione su 5 auto "avvio RADIO: non riuscito (Result::NOT_INITIALIZED)": il sintonizzatore
     * non era ancora pronto. 1.0.8 (punto 10): invece di 8 tentativi a tempo fisso, 2 tentativi vicini e poi si aspetta
     * che la radio sia pronta (stazione corrente o elenco delle stazioni arrivato), fino a 4 giri.
     */
    private static final long[] RESUME_SHORT_WAIT_MS = {2000, 3000};

    /** onDone: chiamato con true/false a fine tentativi (sul thread di lavoro), può essere null. */
    private void attempt(String what, Cmd cmd, int n, boolean isRadio, boolean startLike, java.util.function.Consumer<Boolean> onDone) {
        attempt(what, cmd, n, isRadio, startLike, onDone, RETRY_WAIT_MS);
    }

    private void attempt(String what, Cmd cmd, int n, boolean isRadio, boolean startLike, java.util.function.Consumer<Boolean> onDone,
                         long[] waits) {
        State before = last;
        Boolean result = null;
        try {
            // dal secondo tentativo di un avvio radio si riattiva la sorgente radio (srcPlayRadio), che apre il
            // sintonizzatore; se la sorgente attiva non è la radio ci pensa già il comando stesso (niente doppio invio)
            if (startLike && n > 0 && last.activeSrc == SRC_RADIO) radioSourceUp("nuovo tentativo " + (n + 1));
            cmd.run();
            if (n > 0) {
                Diag.put("media.attesa", what + ": eseguito al tentativo " + (n + 1));
                if (isRadio) Diag.put("radio.tentativi", what + ": riuscito al tentativo " + (n + 1) + " · " + clock());
            } else if (isRadio) {
                Diag.put("radio.tentativi", what + ": riuscito al primo tentativo · " + clock());
            }
            String src = sourceName(before.source);
            boolean wasPlaying = before.playing;
            String b = before.title;
            if (bg != null) bg.postDelayed(() -> {
                State a = last;
                Diag.put("media.comando", what + " · " + src + " · prima " + (wasPlaying ? "in riproduzione" : "in pausa")
                        + " \"" + b + "\" · dopo " + (a.playing ? "in riproduzione" : "in pausa") + " \"" + a.title + "\"");
            }, 1500);
            result = true;
        } catch (Exception e) {
            if (notReady(e) && n < waits.length && bg != null) {
                Diag.put("media.attesa", what + ": servizio non ancora pronto, nuovo tentativo " + (n + 2) + " tra " + (waits[n] / 1000) + " s");
                bg.postDelayed(() -> attempt(what, cmd, n + 1, isRadio, startLike, onDone, waits), waits[n]);
                return;
            }
            if (isRadio) Diag.put("radio.tentativi", what + ": non riuscito dopo " + (n + 1) + " tentativi (" + e.getMessage() + ") · " + clock());
            Diag.error(what.startsWith("radio.") ? what : "media." + what, e.toString());
            result = false;
        }
        // l'esito si comunica una sola volta, fuori dal try (un errore nella callback non lo ribalta)
        if (onDone != null) {
            try {
                onDone.accept(result);
            } catch (Exception e) {
                Diag.error("media." + what + ".esito", e.toString());
            }
        }
        poll();
    }

    /**
     * Sorgente radio "su": srcPlayRadio del servizio radio (IRadioAppService 27, 26 su 3A111), lo stesso metodo con cui il
     * sistema passa l'audio alla radio. Serve quando prima suonava un'altra sorgente (Bluetooth, USB): la sola sintonia
     * non prende l'audio e il servizio risponde NOT_INITIALIZED finché il sintonizzatore non è aperto.
     */
    private void radioSourceUp(String why) throws RemoteException {
        IBinder b = radio.binder();
        if (b == null) throw new RemoteException("servizio radio non collegato");
        if (radPlay < 0) return;
        markRadio("sorgente radio (" + radPlay + ") · " + why);
        Rpc.call(b, RAD, radPlay, Rpc.NONE, Parcel::readInt);
    }

    private void startSource(int src) throws RemoteException {
        if (src != SRC_RADIO && radioPlaying) radioPlaying = false;
        switch (src) {
            case SRC_USB: {
                IBinder b = usb.binder();
                Rpc.call(b, USB, USB_FOCUS, Rpc.NONE);
                Rpc.call(b, USB, USB_PLAY, Rpc.NONE, Parcel::readInt);
                break;
            }
            case SRC_BT:
                btStart(0, true, null);
                break;
            case SRC_ONLINE: {
                IBinder b = online.binder();
                Rpc.call(b, ONL, ONL_FOCUS, Rpc.NONE);
                Rpc.call(b, ONL, ONL_PLAY, Rpc.NONE, Parcel::readInt);
                // 0.9: se dopo qualche secondo non suona nulla (es. Amazon Music senza login) si apre l'app
                if (bg != null) bg.postDelayed(() -> {
                    State a = last;
                    if (chosen == SRC_ONLINE && !a.playing && !hasOnlineTrack()) openOnlineApp("nessun brano dopo la scelta");
                }, 3500);
                break;
            }
            case SRC_RADIO:
                radioResume();
                break;
            case SRC_CARPLAY:
            case SRC_AAUTO:
                remotePlay(true);
                break;
            case SRC_APP:
                appControls().play();
                break;
            default:
                break;
        }
    }

    // ---- radio: pausa e ripresa come la home originale ---------------------------------------

    /** Pausa: setMuted(false, banda), lo stesso comando usato dal launcher MG. */
    private void radioPause() throws RemoteException {
        Station cur = current;
        int band = cur != null ? cur.band : BAND_FM;
        markRadio("pausa (18)");
        Rpc.call(radio.binder(), RAD, RAD_SET_MUTED, p -> {
            p.writeInt(0);
            p.writeInt(band);
        });
        radioPlaying = false;
        radioHoldUntil = android.os.SystemClock.uptimeMillis() + 3000;
    }

    /**
     * Avvio/ripresa della radio (1.0.2, punto 9b): se prima suonava un'altra sorgente si riattiva la sorgente radio
     * (srcPlayRadio: cambio sorgente e fuoco audio, come fa il sistema), poi si risintonizza l'ultima stazione
     * (FM/AM per frequenza, DAB per servizio). Con un servizio non ancora pronto ci pensa attempt() a riprovare.
     */
    private void radioResume() throws RemoteException {
        IBinder b = radio.binder();
        if (b == null) throw new RemoteException("servizio radio non collegato");
        Station cur = current;
        boolean otherSource = last.activeSrc != SRC_RADIO;
        // 1.4.0 (punto 6, SWI133 e43336ec): alla ripresa dell'accensione, se la radio è GIÀ in onda (anche su un'altra
        // stazione) non si risintonizza: il cambio fm_9860fm → fm_mdueo a 1–2 s dalla ripresa veniva da qui
        if (resuming && !otherSource && last.playing && !stationId(last).isEmpty()) {
            Diag.put("media.ripresa", "radio già in onda su " + stationId(last) + ": nessun cambio di stazione · " + clock());
            radioPlaying = true;
            return;
        }
        if (otherSource && radPlay >= 0) radioSourceUp("prima suonava " + sourceName(last.activeSrc));
        if (cur != null && cur.band == BAND_DAB && cur.sid != 0) {
            markRadio("ripresa DAB (9)");
            Rpc.call(b, RAD, RAD_TUNE_DAB, p -> {
                p.writeInt(cur.index);
                p.writeLong(cur.sid);
                p.writeInt(cur.eid);
                p.writeInt(cur.secId);
            });
        } else if (cur != null && cur.khz > 0) {
            markRadio("ripresa FM/AM (8)");
            Rpc.call(b, RAD, RAD_TUNE, p -> {
                p.writeInt(cur.band);
                p.writeInt(cur.khz);
            });
        } else {
            if (radPlay < 0) {
                // servizio radio non verificato: niente codice di play; su richiesta dell'utente si apre l'app Radio
                if (!autoRadio) openRadioApp("play · servizio radio non verificato");
                return;
            }
            if (!otherSource) radioSourceUp("play senza stazione nota");
        }
        radioPlaying = true;
        radioHoldUntil = android.os.SystemClock.uptimeMillis() + 3000;
    }

    // ---- 1.0.2 (punto 9): Bluetooth affidabile, comandi e informazioni del brano --------------------

    private static final long[] BT_RETRY_MS = {1000, 2000};

    /**
     * Avvio del Bluetooth come la home originale: fuoco audio Bluetooth (requestBtAudioFocus), una breve attesa perché il
     * servizio media prenda l'audio, poi play. Dopo 2,5 s si controlla che suoni: se no si riprova (attesa 1 e 2 s) e solo
     * alla fine, se l'ha chiesto l'utente, si apre l'app Musica originale. onDone (può essere null) riceve l'esito.
     */
    private void btStart(int n, boolean byUser, java.util.function.Consumer<Boolean> onDone) {
        // 1.0.3: al primo tentativo si aspetta che il telefono sia collegato davvero (A2DP e AVRCP): all'accensione al
        // massimo 30 s, se l'ha chiesto l'utente al massimo 5 s (poi, se non va, si apre l'app Musica come prima)
        int gen = ++btGen;   // un nuovo avvio annulla quello eventualmente ancora in attesa
        if (n == 0) {
            long max = byUser ? 5000 : BT_WAIT_MAX_MS;
            post(() -> btWaitConnected(gen, android.os.SystemClock.uptimeMillis(), -1, max, () -> btStartNow(gen, n, byUser, onDone)));
            return;
        }
        btStartNow(gen, n, byUser, onDone);
    }

    /** 1.0.3: cresce a ogni avvio Bluetooth, a ogni scelta di sorgente e a stop(): i passi vecchi si fermano da soli. */
    private volatile int btGen;

    /** True (e nel log) se questo avvio Bluetooth è stato superato da un'altra scelta. */
    private boolean btCancelled(int gen, java.util.function.Consumer<Boolean> onDone) {
        if (gen == btGen) return false;
        Diag.put("media.bt.esito", "avvio annullato: nel frattempo è stata scelta un'altra sorgente · " + clock());
        if (onDone != null) setResuming(false);   // ripresa all'accensione: niente ripiego sulla radio, decide l'utente
        return true;
    }

    private static final long BT_WAIT_MAX_MS = 30_000, BT_WAIT_STEP_MS = 1000, BT_AVRCP_GRACE_MS = 3000;
    /** Profili Bluetooth lato auto (costanti nascoste di BluetoothProfile): A2DP sink 11, AVRCP controller 12. */
    private static final int PROFILE_A2DP_SINK = 11, PROFILE_AVRCP_CTRL = 12;

    /**
     * Aspetta (sul thread di lavoro, a passi di 1 s) che il servizio media dica "Bluetooth collegato" (getBluetoothState
     * = 2) e che anche il profilo AVRCP risulti collegato (o non leggibile, o 3 s dopo A2DP). Al massimo 30 s, poi si
     * prova comunque. In media.bt.attesa: quanti secondi ha aspettato e perché si è fermato.
     */
    private void btWaitConnected(int gen, long since, long a2dpAt, long max, Runnable then) {
        if (gen != btGen) {
            then.run();   // btStartNow se ne accorge e si ferma (scrive il log)
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        int conn = -1;
        try {
            IBinder b = bt.binder();
            if (b != null) conn = Rpc.callInt(b, BT, BT_CONN);
        } catch (Exception ignored) {
        }
        int a2dp = profileState(PROFILE_A2DP_SINK), avrcp = profileState(PROFILE_AVRCP_CTRL);
        boolean a2dpOk = conn == 2 || a2dp == 2;
        if (a2dpOk && a2dpAt < 0) a2dpAt = now;
        boolean avrcpOk = avrcp == 2 || avrcp < 0 || a2dpAt >= 0 && now - a2dpAt >= BT_AVRCP_GRACE_MS;
        long waited = now - since;
        String states = "servizio media " + conn + " · A2DP " + profileTxt(a2dp) + " · AVRCP " + profileTxt(avrcp);
        if (a2dpOk && avrcpOk || waited >= max) {
            Diag.put("media.bt.attesa", "aspettato " + Math.round(waited / 1000.0) + " s · "
                    + (a2dpOk && avrcpOk ? "collegato" : "non collegato dopo " + (max / 1000) + " s: provo lo stesso") + " · " + states + " · " + clock());
            then.run();
            return;
        }
        final long at = a2dpAt;
        bg.postDelayed(() -> btWaitConnected(gen, since, at, max, then), BT_WAIT_STEP_MS);
    }

    /** Stato di un profilo Bluetooth: 2 collegato, 0 scollegato, -1 non leggibile. */
    private static int profileState(int profile) {
        try {
            android.bluetooth.BluetoothAdapter ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (ad == null || !ad.isEnabled()) return ad == null ? -1 : 0;
            return ad.getProfileConnectionState(profile);
        } catch (Throwable e) {
            return -1;
        }
    }

    private static String profileTxt(int st) {
        return st == 2 ? "collegato" : st == 1 ? "in collegamento" : st == 0 ? "scollegato" : st < 0 ? "non leggibile" : String.valueOf(st);
    }

    /** Controller della sessione media Bluetooth attiva (A2DP sink), null se non c'è. */
    private MediaController btSession() {
        try {
            android.media.session.MediaSessionManager msm =
                    (android.media.session.MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            for (MediaController mc : msm.getActiveSessions(null)) {
                if (mc.getPackageName().toLowerCase(java.util.Locale.ROOT).contains("bluetooth")) return mc;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void btStartNow(int gen, int n, boolean byUser, java.util.function.Consumer<Boolean> onDone) {
        post(() -> {
            if (btCancelled(gen, onDone)) return;
            String err = null;
            try {
                IBinder b = bt.binder();
                if (b == null) throw new RemoteException("binder non disponibile");
                Rpc.call(b, BT, BT_FOCUS, Rpc.NONE);
                Thread.sleep(500);
                // 1.0.3: play dalla sessione media Bluetooth (come fa il servizio media), altrimenti dal servizio SAIC
                MediaController mc = btSession();
                if (mc != null) {
                    mc.getTransportControls().play();
                    btCommand("play (avvio, sessione Bluetooth)", null);
                } else {
                    Integer r = Rpc.call(b, BT, BT_PLAY, Rpc.NONE, Parcel::readInt);
                    btCommand("play (avvio, servizio media)", r);
                }
            } catch (Exception e) {
                err = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
            }
            final String error = err;
            bg.postDelayed(() -> {
                if (btCancelled(gen, onDone)) return;
                boolean playing = false;
                try {
                    IBinder b = bt.binder();
                    playing = b != null && Rpc.callBool(b, BT, BT_STATE);
                } catch (Exception ignored) {
                }
                if (playing) {
                    Diag.put("media.bt.esito", "partito al tentativo " + (n + 1) + " · " + clock());
                    if (onDone != null) onDone.accept(true);
                    poll();
                    return;
                }
                if (n < BT_RETRY_MS.length) {
                    Diag.put("media.bt.esito", "non partito al tentativo " + (n + 1) + (error == null ? "" : " (" + error + ")")
                            + ": riprovo tra " + (BT_RETRY_MS[n] / 1000) + " s");
                    bg.postDelayed(() -> btStartNow(gen, n + 1, byUser, onDone), BT_RETRY_MS[n]);
                    return;
                }
                Diag.put("media.bt.esito", "non partito dopo " + (n + 1) + " tentativi" + (error == null ? "" : " (" + error + ")")
                        + (byUser ? ": apro l'app Musica" : ""));
                if (byUser && Front.canTakeFront(ctx, "app Musica (Bluetooth non partito)", true)) {
                    main.post(() -> {
                        try {
                            ctx.startActivity(new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName("com.saicmotor.hmi.music",
                                    "com.saicmotor.hmi.music.ui.activity.MusicActivity")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Exception e) {
                            Diag.error("media.bt.app", e.toString());
                        }
                    });
                }
                if (onDone != null) onDone.accept(false);
                poll();
            }, 2500);
        });
    }

    private final java.util.Map<String, String> btCmds = new java.util.TreeMap<>();

    /** media.bt.comandi: esito dell'ultimo play/pausa/avanti/indietro (valore restituito dal servizio media). */
    private void btCommand(String what, Integer result) {
        synchronized (btCmds) {
            btCmds.put(what, (result == null ? "inviato" : "risposta " + result) + " alle " + clock());
            StringBuilder sb = new StringBuilder();
            for (java.util.Map.Entry<String, String> e : btCmds.entrySet()) sb.append(sb.length() == 0 ? "" : " · ").append(e.getKey()).append(' ').append(e.getValue());
            Diag.put("media.bt.comandi", sb.toString());
        }
    }

    private String btArtKey = "";
    private Bitmap btArt;
    private long btSessionAt;
    private String btSessTitle = "", btSessArtist = "", btSessAlbum = "";
    private long btSessDur;
    private Bitmap btSessArt;

    /**
     * Titolo, artista e copertina del brano Bluetooth: dal servizio media (metadati AVRCP) e, se manca qualcosa, dalla
     * sessione media del Bluetooth di Android. Se il telefono non manda nulla la card mostra l'icona Bluetooth.
     */
    private void btInfo(State s, Audio a) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - btSessionAt > 3000) {
            btSessionAt = now;
            btSessTitle = "";
            btSessArtist = "";
            btSessAlbum = "";
            btSessDur = 0;
            btSessArt = null;
            try {
                android.media.session.MediaSessionManager msm =
                        (android.media.session.MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
                for (MediaController mc : msm.getActiveSessions(null)) {
                    String pkg = mc.getPackageName().toLowerCase(java.util.Locale.ROOT);
                    if (!pkg.contains("bluetooth")) continue;
                    MediaMetadata md = mc.getMetadata();
                    if (md == null) continue;
                    btSessTitle = nz(md.getString(MediaMetadata.METADATA_KEY_TITLE));
                    btSessArtist = nz(md.getString(MediaMetadata.METADATA_KEY_ARTIST));
                    btSessAlbum = nz(md.getString(MediaMetadata.METADATA_KEY_ALBUM));
                    btSessDur = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
                    Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                    if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
                    btSessArt = art;
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        String metaSrc;
        if (!btSessTitle.isEmpty()) {
            s.title = btSessTitle;
            s.subtitle = join(btSessArtist, btSessAlbum);
            if (btSessDur > 0) s.durationMs = btSessDur;
            metaSrc = "sessione Bluetooth";
        } else if (a != null && !nz(a.name).isEmpty()) {
            s.title = nz(a.name);
            s.subtitle = join(a.artist, a.album);
            s.durationMs = a.duration;
            metaSrc = "servizio media SAIC (la sessione non li dà)";
        } else {
            metaSrc = "nessuna";
        }
        String artSrc = "no";
        String cover = a == null ? "" : nz(a.cover);
        if (!cover.isEmpty() && !cover.startsWith("http")) {
            if (!cover.equals(btArtKey)) {
                btArtKey = cover;
                btArt = null;
                try {
                    java.io.File f = new java.io.File(cover);
                    if (f.isFile() && f.length() < 4_000_000) {
                        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                        o.inSampleSize = f.length() > 600_000 ? 2 : 1;
                        btArt = android.graphics.BitmapFactory.decodeFile(cover, o);
                    }
                } catch (Throwable ignored) {
                }
            }
            if (btArt != null) {
                s.art = btArt;
                artSrc = "sì (servizio media)";
            }
        }
        if (s.art == null && btSessArt != null) {
            s.art = btSessArt;
            artSrc = "sì (sessione Bluetooth)";
        }
        boolean title = a != null && !nz(a.name).isEmpty() || !btSessTitle.isEmpty();
        boolean artist = a != null && !nz(a.artist).isEmpty() || !btSessArtist.isEmpty();
        btMetaSource = metaSrc;
        Diag.put("media.bt.info", "titolo " + (title ? "sì" : "no") + " · artista " + (artist ? "sì" : "no") + " · copertina " + artSrc
                + " · titolo/artista da " + metaSrc);
    }

    // ---- 1.0.2 (punto 9a): ultima sorgente usata davvero, ripresa all'accensione -------------------

    private static final String K_LAST_SRC = "ultimaSorgenteAudio";
    private int realCandidate;
    private long realSince;

    /**
     * 2.0.2 (aggiunta K, issue MG4 Radio #1): la sorgente salvata era in pausa? Si segna «in pausa» solo dopo 5 s di pausa
     * con l'auto accesa (la pausa che fa l'auto spegnendosi non conta), e «non in pausa» dopo 5 s che suona.
     */
    private static final String K_LAST_PAUSED = "ultimaSorgenteInPausa";
    private long pauseSince = -1;

    private void notePaused(State s, boolean playing, long now) {
        android.content.SharedPreferences sp = ctx.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
        int saved = sp.getInt(K_LAST_SRC, 0);
        boolean onSaved = saved != 0 && (s.activeSrc == saved || s.source == saved || saved == SRC_RADIO && chosen == SRC_RADIO);
        if (playing || !onSaved || resuming || tripState != 1) {
            pauseSince = -1;
            return;
        }
        if (pauseSince < 0) {
            pauseSince = now;
            return;
        }
        if (now - pauseSince >= 5000 && !sp.getBoolean(K_LAST_PAUSED, false)) {
            sp.edit().putBoolean(K_LAST_PAUSED, true).apply();
            Diag.put("media.ultimaSorgente", sourceName(saved) + " in pausa (alla prossima accensione resta in pausa) · " + clock());
        }
    }

    /** Una sorgente che suona per almeno 5 s diventa "l'ultima usata davvero" (salvata per la prossima accensione). */
    private void noteRealSource(State s) {
        int src = s.activeSrc;
        if (src == SRC_APP) return;   // 1.0.8: l'app che suona non si riprende all'accensione (la apre l'utente)
        boolean playing = src != 0 && src == s.source && s.playing;
        long now = android.os.SystemClock.uptimeMillis();
        notePaused(s, playing || src == SRC_RADIO && radioPlaying, now);
        if (!playing || resuming) {
            realCandidate = 0;
            return;
        }
        if (src != realCandidate) {
            realCandidate = src;
            realSince = now;
            return;
        }
        if (now - realSince >= 5000) {
            android.content.SharedPreferences sp = ctx.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
            if (sp.getInt(K_LAST_SRC, 0) != src || sp.getBoolean(K_LAST_PAUSED, false)) {
                sp.edit().putInt(K_LAST_SRC, src).putBoolean(K_LAST_PAUSED, false).apply();
                Diag.put("media.ultimaSorgente", sourceName(src) + " · " + clock());
            }
        }
    }

    private volatile boolean resuming;

    /**
     * 1.3.3 (blocco 4): ripresa della sorgente all'accensione in corso. Si scrive anche in Settings.Global
     * "mg4_ripresa_sorgente" ("1" durante la ripresa, "0" alla fine), così MG4 Radio e MG4 Voice non fanno verifiche o
     * comandi automatici sulla radio mentre il launcher sta riprendendo la sorgente.
     */
    public static final String KEY_RESUMING = "mg4_ripresa_sorgente";

    /** 1.4.0 (punto 6): fine dell'ultima ripresa all'accensione (uptime), per non contarla come «ritorno nella home». */
    private volatile long resumeEndAt;

    private void setResuming(boolean on) {
        if (resuming && !on) resumeEndAt = android.os.SystemClock.uptimeMillis();
        resuming = on;
        try {
            String v = on ? "1" : "0";
            if (!v.equals(android.provider.Settings.Global.getString(ctx.getContentResolver(), KEY_RESUMING)))
                android.provider.Settings.Global.putString(ctx.getContentResolver(), KEY_RESUMING, v);
        } catch (Throwable ignored) {
        }
    }
    /**
     * 1.0.6 (issue #43): prima valeva 0 e, con il launcher partito nei primi 30 s di Android (uptime < 30 s), la prima
     * accensione veniva scartata come "doppia": la ripresa della sorgente non partiva e media.avvio mancava.
     */
    private long lastPowerOn = Long.MIN_VALUE / 2;
    private String lastPowerOnWhy = "";

    // ---- 1.0.6 (issue #43): ripresa a OGNI accensione, qualunque strada prenda l'avvio ---------------------------
    private static volatile MediaClient instanceNow;
    // 2.0.3 (punto 3): collegamento con MG4 Radio (contratto 1); null finché start() non lo crea
    private Mg4RadioLink radioLink;
    // 2.0.3 (punto 2): conferma del logo DAB prima di salvarlo
    private static final long DAB_LOGO_CONFIRM_MS = 3000;
    private Bitmap dabLogoFirst;
    private long dabLogoAt, dabLogoSid;
    private int curRssi;

    /**
     * 2.0.3 (punto 1): stato della sorgente in onda per l'instradamento della levetta (LeverRoute): sorgente,
     * stazione/frequenza o brano, in riproduzione sì/no. null se il servizio media non c'è ancora.
     */
    /** 2.0.3 (punto 1): lettura in più subito dopo un tasto della levetta (la lettura normale è ogni secondo). */
    static void pollSoon() {
        MediaClient m = instanceNow;
        if (m != null) m.post(m::poll);
    }

    static LeverRoute.Snap keySnap() {
        MediaClient m = instanceNow;
        if (m == null) return null;
        State s = m.last;
        if (s == null) return null;
        int src = s.activeSrc != 0 ? s.activeSrc : s.source;
        String item = src == SRC_RADIO ? (s.radioKhz > 0 ? s.radioBand + ":" + s.radioKhz : s.stationKey) + "|" + s.title
                : s.title + "|" + s.subtitle;
        return new LeverRoute.Snap(src, item, s.playing);
    }
    private static volatile String systemPowerOn;
    private static final Handler MAIN = new Handler(android.os.Looper.getMainLooper());
    private static final long SYSTEM_WAIT_MS = 4 * 60_000L;

    /**
     * Accensione vista dal sistema (BOOT_COMPLETED o servizio di accessibilità), anche se la schermata del launcher non
     * è ancora stata creata: la ripresa parte appena i servizi media sono avviati. Se in 4 minuti non partono,
     * media.avvio lo scrive comunque ("non eseguita").
     */
    public static void powerOnFromSystem(String why) {
        MediaClient m = instanceNow;
        if (m != null && m.bg != null) {
            m.onPowerOn(why);
            return;
        }
        if (systemPowerOn != null) return;
        systemPowerOn = why;
        MAIN.postDelayed(() -> {
            String w = systemPowerOn;
            if (w == null) return;
            systemPowerOn = null;
            Diag.put("media.avvio", "ripresa non eseguita: servizi media del launcher non partiti entro 4 min (" + w + ") · " + clock());
        }, SYSTEM_WAIT_MS);
    }

    private static String takeSystemPowerOn() {
        String w = systemPowerOn;
        systemPowerOn = null;
        return w;
    }

    /** Accensione in cui la ripresa non si fa: media.avvio lo dice lo stesso, con il motivo. */
    public static void powerOnSkipped(String why) {
        if (systemPowerOn != null) return;   // c'è un'accensione del sistema in attesa: la ripresa partirà da lì
        MediaClient m = instanceNow;
        if (m != null && android.os.SystemClock.uptimeMillis() - m.lastPowerOn < 5 * 60_000L) return;
        Diag.put("media.avvio", "ripresa non eseguita: " + why + " · " + clock());
    }

    /**
     * Accensione (avvio del launcher o risveglio dello schermo): dopo 8 s, se non suona già niente, si riprende l'ultima
     * sorgente usata davvero, come fa l'app Media originale. Se non è disponibile (telefono non collegato) si passa alla
     * radio, avviata davvero (sorgente, fuoco audio, ultima stazione).
     */
    public void onPowerOn(String why) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastPowerOn < 30_000) {
            Diag.putQuiet("media.avvioDoppio", "\"" + why + "\" ignorata: ripresa già avviata " + (now - lastPowerOn) / 1000 + " s fa (" + lastPowerOnWhy + ")");
            return;
        }
        lastPowerOn = now;
        lastPowerOnWhy = why;
        if (bg == null) {
            pendingPowerOn = why;   // i servizi partono subito dopo il primo disegno: la ripresa si programma in start()
            return;
        }
        // 1.2.0 (issue #55): si segna l'accensione; la ripresa parte solo se l'auto è davvero accesa (powerWatch)
        wakeWhy = why;
        bg.removeCallbacks(powerWatch);
        bg.postDelayed(powerWatch, 8000);
    }

    private volatile String pendingPowerOn;

    // ---- 1.2.0 (issue #55, SWI69 #7/#8, #43): ripresa solo ad auto accesa, una volta per viaggio ---------------------

    private VehicleClient vehicle;
    /** Accensione vista (avvio di Android, del launcher, risveglio dello schermo) in attesa dell'auto accesa. Solo su bg. */
    private String wakeWhy;
    /** Stato del viaggio, solo sul thread bg: -1 non ancora letto, 0 auto spenta, 1 auto accesa. */
    private int tripState = -1;
    private int tripNo, tripResumes;
    private boolean offLogged;
    /** Sorgente avviata dal launcher in questo viaggio (0 = nessuna): allo spegnimento dell'auto si ferma. */
    private volatile int launcherStartedSrc;
    /** Per il Controllo funzioni: riprese nel viaggio in corso (più di 1 = errore) e ultima riga. */
    private static volatile int tripResumesNow;
    private static volatile String tripLast = "";
    private static final String K_TRIP = "viaggioNumero", K_RESUME_AUDIO = "riprendiAudio";
    private static final long POWER_EVERY_MS = 10_000;

    public void setVehicle(VehicleClient v) {
        vehicle = v;
    }

    /** Per il Controllo funzioni: riprese nel viaggio in corso. */
    public static int tripResumes() {
        return tripResumesNow;
    }

    public static String tripLast() {
        return tripLast;
    }

    private void tripLog(String key, String line) {
        tripLast = line;
        Diag.put(key, line + " · " + clock());
    }

    /**
     * Ogni 10 s, sul thread bg (anche con il launcher dietro): legge se l'auto è accesa e segue il viaggio.
     * spenta → accesa = nuovo viaggio (la ripresa può partire una volta); accesa → spenta = fine del viaggio (quello che
     * ha avviato il launcher si ferma). Alla prima lettura dopo l'avvio del processo, "accesa" conta come inizio del
     * viaggio solo se c'è un'accensione segnata (wakeWhy): un riavvio del launcher a metà viaggio non riprende niente.
     */
    private final Runnable powerWatch = new Runnable() {
        @Override
        public void run() {
            try {
                watchPower();
            } catch (Throwable e) {
                Diag.error("media.ripresa", e.getClass().getSimpleName());
            }
            if (bg != null && instanceNow == MediaClient.this) bg.postDelayed(this, POWER_EVERY_MS);
        }
    };

    private void watchPower() {
        VehicleClient v = vehicle;
        int on = v == null ? -1 : v.carOnNow();
        if (on < 0) return;   // servizio non pronto: si riprova al giro dopo
        if (on == 1 && tripState != 1) {
            boolean fresh = tripState == 0 || wakeWhy != null;
            tripState = 1;
            offLogged = false;
            android.content.SharedPreferences sp = ctx.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
            if (fresh) {
                tripNo = sp.getInt(K_TRIP, 0) + 1;
                sp.edit().putInt(K_TRIP, tripNo).apply();
                notifyTrip(tripNo, true);
                tripResumes = 0;
                tripResumesNow = 0;
                String why = wakeWhy != null ? wakeWhy : "auto riaccesa";
                wakeWhy = null;
                if (!sp.getBoolean(K_RESUME_AUDIO, true)) {
                    tripLog("media.ripresa", "viaggio " + tripNo + " · auto accesa (" + VehicleClient.powerText() + ") · " + why
                            + " · saltata: \"Riprendi l'audio all'accensione\" spento");
                    Diag.put("media.avvio", "auto accesa (" + VehicleClient.powerText() + ") · niente avviato: opzione spenta · " + clock());
                    return;
                }
                tripLog("media.ripresa", "viaggio " + tripNo + " · auto accesa (" + VehicleClient.powerText() + ") · " + why + " · ripresa");
                tripResumes++;
                tripResumesNow = tripResumes;
                resumeAfterPowerOn(why);
            } else {
                // primo controllo dopo un riavvio del launcher a metà viaggio: niente ripresa
                tripNo = sp.getInt(K_TRIP, 0);
                notifyTrip(tripNo, false);
                tripLog("media.ripresa", "viaggio " + tripNo + " in corso (launcher riavviato) · saltata: ripresa già fatta all'accensione");
            }
        } else if (on == 0 && tripState != 0) {
            boolean wasOn = tripState == 1;
            tripState = 0;
            if (wakeWhy != null && !offLogged) {
                // accensione dell'infotainment con l'auto spenta (risveglio notturno, ricarica): non si avvia niente
                offLogged = true;
                Diag.put("media.avvio", "auto spenta (" + VehicleClient.powerText() + ") · niente avviato · " + wakeWhy + " · " + clock());
                BootLog.mark(ctx, "ripresa", "auto spenta: niente avviato");
            }
            if (wasOn) stopLauncherAudio();
        }
    }

    /** 1.2.0 (punto 11): chi vuole sapere dell'accensione (profili di guida). fresh = viaggio nuovo, false = già in corso. */
    public interface TripHook {
        void trip(int tripNo, boolean fresh);
    }

    private static volatile TripHook tripHook;

    public static void setTripHook(TripHook h) {
        tripHook = h;
    }

    private static void notifyTrip(int no, boolean fresh) {
        TripHook h = tripHook;
        if (h == null) return;
        try {
            h.trip(no, fresh);
        } catch (Throwable e) {
            Diag.error("profilo.viaggio", e.getClass().getSimpleName());
        }
    }

    /** Fine del viaggio: se suona ancora la sorgente avviata dal launcher, la si ferma. */
    private void stopLauncherAudio() {
        int src = launcherStartedSrc;
        launcherStartedSrc = 0;
        if (src == 0) {
            tripLog("media.ripresa", "viaggio " + tripNo + " finito (auto spenta) · niente da fermare");
            return;
        }
        try {
            poll();
        } catch (Throwable ignored) {
        }
        State s = last;
        boolean playing = s.playing && s.activeSrc == src || src == SRC_RADIO && radioPlaying;
        if (!playing) {
            tripLog("media.ripresa", "viaggio " + tripNo + " finito (auto spenta) · " + sourceName(src) + " già ferma");
            return;
        }
        String res = "fermata";
        try {
            switch (src) {
                case SRC_RADIO:
                    radioPause();
                    break;
                case SRC_BT:
                    Rpc.call(bt.binder(), BT, BT_PAUSE, Rpc.NONE, Parcel::readInt);
                    break;
                case SRC_USB:
                    Rpc.call(usb.binder(), USB, USB_PLAY_OR_PAUSE, Rpc.NONE);
                    break;
                case SRC_ONLINE:
                    Rpc.call(online.binder(), ONL, ONL_PAUSE, Rpc.NONE, Parcel::readInt);
                    break;
                case SRC_CARPLAY:
                case SRC_AAUTO:
                    remotePlay(false);
                    break;
                default:
                    res = "non fermata (sorgente sconosciuta)";
            }
        } catch (Exception e) {
            res = "non fermata: " + e.getClass().getSimpleName();
        }
        tripLog("media.ripresa", "viaggio " + tripNo + " finito (auto spenta) · " + sourceName(src) + " avviata dal launcher " + res);
    }

    private void resumeAfterPowerOn(String why) {
        State s = last;
        android.content.SharedPreferences rsp = ctx.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
        int saved = rsp.getInt(K_LAST_SRC, 0);
        boolean wasPaused = saved != 0 && rsp.getBoolean(K_LAST_PAUSED, false);
        String head = "auto accesa (" + VehicleClient.powerText() + ") · viaggio " + tripNo + " · sorgente salvata "
                + (saved == 0 ? "nessuna" : sourceName(saved)) + " · in pausa allo spegnimento: " + (wasPaused ? "sì" : "no") + " (" + why + ")";
        // 2.0.2 (aggiunta K): era in pausa → si riprende in pausa: sorgente pronta (mostrata), nessun suono, nessun comando
        if (wasPaused && !(s.activeSrc != 0 && s.playing)) {
            chosen = saved;
            Diag.put("media.avvio", head + " · ripresa in pausa: " + sourceName(saved) + " pronta, nessun suono · " + clock());
            Diag.put("verifica.media", "✓ ripresa all'accensione: " + sourceName(saved) + " in pausa come allo spegnimento (nessun suono)");
            BootLog.mark(ctx, "ripresa", "in pausa come allo spegnimento");
            return;
        }
        // 1.2.0 (SWI69 #7/#8): mai sopra un'altra sorgente che suona già (CarPlay, Android Auto, Bluetooth, app)
        if (s.deviceType != 0 && (saved == SRC_RADIO || saved == SRC_USB || saved == SRC_ONLINE) && (s.playing || s.activeSrc == SRC_AAUTO
                || s.activeSrc == SRC_CARPLAY)) {
            Diag.put("media.avvio", head + " · ripresa saltata: suona già " + (s.deviceType == DEV_AAUTO ? "Android Auto" : "CarPlay") + " · " + clock());
            BootLog.mark(ctx, "ripresa", "saltata: telefono già attivo");
            return;
        }
        if (s.activeSrc != 0 && s.playing) {
            Diag.put("media.avvio", head + " · ripresa: già in riproduzione " + sourceName(s.activeSrc) + " (lasciata) · " + clock());
            BootLog.mark(ctx, "ripresa", "già in riproduzione");
            return;
        }
        if (saved == 0) {
            Diag.put("media.avvio", head + " · ripresa: niente da riprendere · " + clock());
            BootLog.mark(ctx, "ripresa", "niente da riprendere");
            return;
        }
        setResuming(true);
        chosen = saved;   // si mostra subito la sorgente giusta, non la radio
        switch (saved) {
            case SRC_BT:
                btStart(0, false, ok -> {
                    if (ok) finishResume(head, "BLUETOOTH", "riuscita", 0);
                    else fallbackRadio(head, "Bluetooth non disponibile (telefono non collegato?)");
                });
                break;
            case SRC_CARPLAY:
            case SRC_AAUTO:
                // 1.0.8 (punto 10, issue #43): all'accensione il telefono non è ancora collegato. Si aspetta fino a 90 s
                // SENZA accendere la radio; la radio parte solo se il telefono non arriva.
                waitPhone(head, saved, android.os.SystemClock.uptimeMillis(), btGen);
                break;
            case SRC_USB:
            case SRC_ONLINE:
                attempt("avvio " + sourceName(saved), () -> startSource(saved), 0, false, false, ok -> bg.postDelayed(() -> {
                    if (last.playing && last.activeSrc == saved) finishResume(head, sourceName(saved), "riuscita", 0);
                    else fallbackRadio(head, sourceName(saved) + " non parte");
                }, 3000));
                break;
            default:
                startRadioForResume(head, "radio");
                break;
        }
    }

    private static final long PHONE_WAIT_MS = 90_000, PHONE_LATE_MS = 5 * 60_000L;
    /** Radio partita perché il telefono (AA/CarPlay) non era arrivato: se arriva dopo, la radio si ferma (0 = no). */
    private volatile long radioInsteadOfPhoneAt;

    private void waitPhone(String head, int saved, long since, int gen) {
        if (bg == null || !running) {
            setResuming(false);
            return;
        }
        long waited = android.os.SystemClock.uptimeMillis() - since;
        if (gen != btGen) {
            finishResume(head, sourceName(saved), "annullata: l'utente ha scelto un'altra sorgente · attesa " + waited / 1000 + " s", 0);
            return;
        }
        if (last.deviceType != 0) {
            try {
                remotePlay(true);
                finishResume(head, sourceName(saved), "inviato · telefono arrivato dopo " + waited / 1000 + " s", 0);
            } catch (Exception e) {
                fallbackRadio(head, "comando non riuscito: " + e.getClass().getSimpleName());
            }
            return;
        }
        if (waited >= PHONE_WAIT_MS) {
            radioInsteadOfPhoneAt = android.os.SystemClock.uptimeMillis();
            fallbackRadio(head, "scaduti i 90 s senza telefono");
            return;
        }
        bg.postDelayed(() -> waitPhone(head, saved, since, gen), 2000);
    }

    /** 1.0.8 (punto 10): AA/CarPlay arrivato dopo che la radio è partita al suo posto → la radio si ferma. */
    private void phoneArrivedLate(State s) {
        long at = radioInsteadOfPhoneAt;
        if (at == 0 || s.deviceType == 0) return;
        radioInsteadOfPhoneAt = 0;
        long late = android.os.SystemClock.uptimeMillis() - at;
        if (late > PHONE_LATE_MS || chosen != SRC_RADIO) return;   // troppo tardi o l'utente ha già scelto altro
        try {
            if (radioPlaying || s.activeSrc == SRC_RADIO) radioPause();
            remotePlay(true);
            chosen = s.deviceType == DEV_AAUTO ? SRC_AAUTO : SRC_CARPLAY;
            Diag.put("media.avvio", "radio fermata perché " + (s.deviceType == DEV_AAUTO ? "Android Auto" : "CarPlay")
                    + " è arrivato dopo (" + late / 1000 + " s dopo la radio) · " + clock());
        } catch (Exception e) {
            Diag.error("media.avvio", "radio da fermare: " + e.getClass().getSimpleName());
        }
    }

    private void fallbackRadio(String head, String why) {
        // il sistema potrebbe aver ripreso da solo qualcosa nel frattempo: in quel caso non si tocca
        State s = last;
        if (s.activeSrc != 0 && s.playing) {
            finishResume(head, sourceName(s.activeSrc), "ripresa dal sistema", 0);
            return;
        }
        chosen = SRC_RADIO;
        startRadioForResume(head, why + " → radio");
    }

    private void startRadioForResume(String head, String what) {
        startRadioForResume(head, what, 0);
    }

    private void startRadioForResume(String head, String what, int waits) {
        startRadioForResume(head, what, waits, 0);
    }

    /** 1.0.6: giri in più dopo un avvio non riuscito (al massimo 2), quando la radio è pronta o dopo 60 s. */
    private static final int RADIO_EXTRA_ROUNDS = 4;
    private static final long RADIO_ROUND_MAX_WAIT_MS = 60_000;

    private void startRadioForResume(String head, String what, int waits, int round) {
        if (radio.fragile()) {
            finishResume(head, "RADIO", "non avviata: radio protetta", 0);
            return;
        }
        String block = oldRadioBlock();
        if (block != null) {
            // firmware vecchio: il servizio radio va comandato solo dopo 30 s dal suo avvio; si riprova quando è pronto
            if (waits < 12 && bg != null) {
                Diag.put("media.avvio", head + " · ripresa RADIO in attesa: " + block);
                bg.postDelayed(() -> startRadioForResume(head, what, waits + 1, round), 10_000);
            } else {
                finishResume(head, "RADIO", "non avviata: " + block, 0);
            }
            return;
        }
        // 1.0.4 (punto C1): prima si aspetta che il servizio radio sia pronto (collegato e con una stazione corrente,
        // fino a 20 s), poi si avvia con nuovi tentativi per circa 49 s. All'accensione l'app Radio non si apre mai.
        long since = android.os.SystemClock.uptimeMillis();
        // se nel frattempo l'utente sceglie un'altra sorgente (selectSource fa crescere btGen) la ripresa si ferma
        final int gen = btGen;
        waitRadioReady(since, gen, () -> {
            if (gen != btGen) {
                finishResume(head, "RADIO", "annullata: l'utente ha scelto un'altra sorgente", 0);
                return;
            }
            long waited = android.os.SystemClock.uptimeMillis() - since;
            final int[] tries = {0};
            attempt("avvio RADIO", () -> {
                if (gen != btGen) throw new IllegalStateException("annullata: scelta un'altra sorgente");
                tries[0]++;
                autoRadio = true;
                try {
                    radioResume();
                    // srcPlayRadio risponde "sì" anche quando non fa niente (nessuna stazione corrente): si riprova
                    if (currentRadioBean() == null) throw new RemoteException("Result::NOT_INITIALIZED (nessuna stazione corrente)");
                } finally {
                    autoRadio = false;
                }
            }, 0, true, true, ok -> {
                if (gen != btGen) {
                    finishResume(head, "RADIO", "annullata: l'utente ha scelto un'altra sorgente", tries[0]);
                    return;
                }
                long total = android.os.SystemClock.uptimeMillis() - since;
                Diag.put("radio.tentativi", "avvio RADIO: " + (ok ? "riuscito" : "non riuscito") + " · giro " + (round + 1)
                        + " · attesa servizio " + Math.round(waited / 1000.0) + " s · tentativi " + tries[0] + " · totale "
                        + Math.round(total / 1000.0) + " s · " + clock());
                if (!ok && round < RADIO_EXTRA_ROUNDS && bg != null && running) {
                    // 1.0.6: un altro giro quando il servizio radio dice di essere pronto, o comunque dopo 60 s
                    Diag.put("radio.tentativi", "avvio RADIO: nuovo giro " + (round + 2) + " quando la radio è pronta (al massimo 60 s) · " + clock());
                    waitRadioRound(android.os.SystemClock.uptimeMillis(), gen, () -> {
                        if (gen != btGen) {
                            finishResume(head, "RADIO", "annullata: l'utente ha scelto un'altra sorgente", tries[0]);
                            return;
                        }
                        startRadioForResume(head, what, 0, round + 1);
                    });
                    return;
                }
                finishResume(head, "RADIO (" + what + ")", ok ? "riuscita" : "non riuscita", tries[0]);
            }, RESUME_SHORT_WAIT_MS);
        });
    }

    private static final long RADIO_READY_MAX_MS = 60_000;

    /**
     * 1.0.8 (punto 10): radio pronta = servizio collegato e una stazione corrente OPPURE l'elenco delle stazioni arrivato
     * (dopo NOT_INITIALIZED "nessuna stazione corrente" si aspetta questo, non un tempo fisso).
     * 1.1.0 (punto 8): "elenco arrivato" vuol dire il callback del servizio radio (onProgramListChanged) arrivato DOPO
     * il collegamento, non il nostro elenco in memoria: quello può essere fatto dai preferiti (salvati) e c'è anche con il
     * sintonizzatore non ancora aperto. Nei log "radio.pronta = pronta dopo 0 s" seguito da NOT_INITIALIZED veniva da lì.
     */
    private boolean radioReady() {
        return radio.binder() != null && (currentRadioBean() != null || radioListEventSeen);
    }

    /** 1.1.0: il servizio radio ha mandato onProgramListChanged dopo l'ultimo collegamento (sintonizzatore attivo). */
    private volatile boolean radioListEventSeen;

    /** Aspetta (a passi di 1 s, sul thread di lavoro) che il servizio radio sia collegato e abbia una stazione corrente. */
    private void waitRadioReady(long since, int gen, Runnable then) {
        long waited = android.os.SystemClock.uptimeMillis() - since;
        boolean ready = radioReady();
        if (ready || waited >= RADIO_READY_MAX_MS || bg == null || !running || gen != btGen) {
            Diag.put("radio.pronta", (ready ? "pronta (" + (currentRadioBean() != null ? "stazione corrente" : "elenco dal servizio") + ")"
                    : "non ancora pronta, provo lo stesso") + " dopo " + Math.round(waited / 1000.0) + " s");
            then.run();
            return;
        }
        bg.postDelayed(() -> waitRadioReady(since, gen, then), 1000);
    }

    /** 1.0.6: attesa tra due giri: si riparte appena la radio è pronta, al massimo dopo 60 s. */
    private void waitRadioRound(long since, int gen, Runnable then) {
        long waited = android.os.SystemClock.uptimeMillis() - since;
        boolean ready = waited >= 3000 && radioReady();   // almeno 3 s tra due giri
        if (bg == null || !running) {
            setResuming(false);
            return;
        }
        if (ready || waited >= RADIO_ROUND_MAX_WAIT_MS || gen != btGen) {
            then.run();
            return;
        }
        bg.postDelayed(() -> waitRadioRound(since, gen, then), 2000);
    }

    /** Stazione corrente del servizio radio (codice 19), null se non c'è o il servizio non risponde. */
    private Station currentRadioBean() {
        if (oldRadio && SafetyPause.why() != null) return null;   // 1.2.3: pausa di sicurezza, nessuna lettura
        try {
            IBinder b = radio.binder();
            if (b == null) return null;
            Station st = Rpc.call(b, RAD, RAD_CURRENT, Rpc.NONE, p -> Rpc.readNullable(p, MediaClient::readStationHead));
            return st != null && (st.khz > 0 || st.sid != 0) ? st : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Avvio radio automatico (accensione): mai aprire l'app Radio sopra il launcher. */
    private volatile boolean autoRadio;

    private void finishResume(String head, String resumed, String result, int tries) {
        setResuming(false);
        // 1.2.0: sorgente avviata dal launcher in questo viaggio (si ferma se l'auto si spegne mentre suona)
        if (result.startsWith("riuscita") || result.startsWith("inviato")) launcherStartedSrc = chosen;
        BootLog.mark(ctx, "ripresa", resumed + " " + result);
        Diag.put("media.avvio", head + " · ripresa " + resumed + " · esito " + result + (tries > 0 ? " · tentativi " + tries : "") + " · " + clock());
        Diag.put("verifica.media", (result.startsWith("riuscita") || result.startsWith("inviato") ? "✓ " : "· ") + "ripresa all'accensione: " + resumed
                + " " + result + " · non era in pausa allo spegnimento (in pausa = ripresa senza suono)");
        poll();
    }

    // ---- preferiti radio -------------------------------------------------------------------

    /** Legge i preferiti FM e DAB dal servizio radio (al massimo ogni 30 s). */
    private void loadFavorites(IBinder b) {
        long now = android.os.SystemClock.uptimeMillis();
        // 1.3.4: prima, con i preferiti vuoti (nessun preferito salvato) si rileggevano a OGNI giro, cioè 2 chiamate al
        // secondo (codice 7 per FM e DAB): era la gran parte delle ~180 chiamate al minuto. Ora vuoti o no stesso ritmo.
        if (favoritesAt != 0 && now - favoritesAt < listEveryMs()) {
            for (Station st : favorites) if (st.logo == null) st.logo = logos.get(st.key, st.name);
            return;
        }
        favoritesAt = now;
        List<Station> out = new ArrayList<>();
        for (int band : new int[]{BAND_FM, BAND_DAB}) {
            try {
                markRadio("preferiti (7)");
                List<Station> l = Rpc.call(b, RAD, RAD_FAVORITES, p -> p.writeInt(band), MediaClient::readStations);
                if (l != null) out.addAll(l);
            } catch (Exception e) {
                Diag.error("radio.preferiti", e.toString());
            }
        }
        for (Station st : out) {
            st.key = StationLogos.key(st.band, st.sid, st.khz, st.name);
            st.logo = logos.get(st.key, st.name);
        }
        Diag.put("radio.preferiti", out.size() + " stazioni");
        favorites = out;
    }

    /**
     * Stazioni trovate dalla radio sulla banda attuale (getRadioList), al massimo ogni 30 s o al cambio di banda.
     * FM in ordine di frequenza, DAB in ordine alfabetico; doppioni tolti.
     */
    private void loadStations(IBinder b, int band) {
        long now = android.os.SystemClock.uptimeMillis();
        if (band == stationsBand && stationsAt != 0 && now - stationsAt < listEveryMs()) {
            for (Station st : stations) if (st.logo == null) st.logo = logos.get(st.key, st.name);
            return;
        }
        stationsAt = now;
        stationsBand = band;
        List<Station> out = new ArrayList<>();
        String src = "elenco della ricerca (" + radList + ")";
        if (radList < 0) src = "nessuna (codici sconosciuti)";
        else try {
            markRadio("elenco stazioni (" + radList + ")");
            List<Station> l = Rpc.call(b, RAD, radList, p -> p.writeInt(band), MediaClient::readStations);
            java.util.Set<String> seen = new java.util.HashSet<>();
            if (l != null) {
                for (Station st : l) {
                    if (st.band != band) continue;
                    if (band == BAND_DAB ? st.sid == 0 : st.khz <= 0) continue;
                    st.key = StationLogos.key(st.band, st.sid, st.khz, st.name);
                    if (!seen.add(st.key)) continue;
                    st.logo = logos.get(st.key, st.name);
                    out.add(st);
                }
            }
        } catch (Exception e) {
            Diag.error("radio.elenco", e.toString());
        }
        // 1.0.3: elenco della ricerca vuoto (mai fatta una ricerca, o codici sconosciuti) → i preferiti di questa banda
        if (out.isEmpty()) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Station st : favorites) if (st.band == band && st.key != null && seen.add(st.key)) out.add(st);
            if (!out.isEmpty()) src = "preferiti (elenco della ricerca vuoto)";
        }
        // paese RDS dalle stazioni trovate (conferma o corregge il paese automatico dei loghi)
        LogoPacks.noteStations(band, out);
        if (band == BAND_DAB) {
            java.util.Collections.sort(out, (x, y) -> x.label().compareToIgnoreCase(y.label()));
        } else {
            java.util.Collections.sort(out, (x, y) -> Integer.compare(x.khz, y.khz));
        }
        Diag.put("radio.elenco", "fonte " + src + " · " + (band == BAND_DAB ? "DAB " : "FM ") + out.size() + " stazioni · aggiornato: " + radioListWhy);
        stations = out;
    }

    /**
     * 1.0.3: rilegge elenco stazioni e preferiti al prossimo giro (ritorno dall'app Radio nel launcher, callback del
     * servizio radio). Prima l'elenco restava quello vecchio fino a 30 s.
     */
    public void refreshRadioLists(String why) {
        Handler h = bg;
        if (h == null) return;
        if (HOME_RETURN.equals(why)) {
            // 1.3.5 (come la SWI69 0.6.5): al ritorno nella home nessuna richiesta al servizio radio con la radio in onda.
            // Sulla SWI68 l'elenco (21/22) e i preferiti (7) sono letture della memoria del servizio in tutte le versioni
            // (RadioService.getRadioList / getCollectionList), ma la regola è la stessa delle altre varianti: con la radio
            // in onda si tiene l'elenco che il launcher ha già (aggiornato dagli eventi del servizio o ogni 30 s sulle
            // radio senza eventi) e si controlla che la stazione non cambi.
            // stazione "di prima" presa dopo il primo giro di lettura (0,5 s, come la SWI69 dopo poll): così un cambio
            // fatto nell'app Radio mentre il launcher era dietro non viene contato come cambio dovuto al tasto Home
            h.postDelayed(() -> homeReturnCheck(why), 500);
            if (last.activeSrc == SRC_RADIO) return;
        }
        radioListWhy = why;
        // durante una ricerca il servizio radio avvisa a ogni stazione trovata: si rilegge una volta sola, 0,5 s dopo
        h.removeCallbacks(radioRefresh);
        h.postDelayed(radioRefresh, 500);
    }

    private final Runnable radioRefresh = () -> {
        // 1.3.4: al massimo una rilettura ogni 10 s anche se il servizio avvisa di continuo; quella in più si fa dopo
        long now = android.os.SystemClock.uptimeMillis();
        long wait = listRefreshAt + LIST_REFRESH_MIN_MS - now;
        Handler h = bg;
        if (wait > 0 && listRefreshAt != 0) {
            if (h != null) {
                h.removeCallbacks(this.radioRefreshLater);
                h.postDelayed(this.radioRefreshLater, wait);
            }
            return;
        }
        listRefreshAt = now;
        stationsAt = 0;
        favoritesAt = 0;
        // 1.3.4: nessuna lettura in più qui: ci pensa il giro di ogni secondo (solo se il launcher è davanti)
    };
    private final Runnable radioRefreshLater = () -> {
        listRefreshAt = 0;
        Handler h = bg;
        if (h != null) h.post(this.radioRefresh);
    };

    /** 1.3.4: con l'ascolto attivo l'elenco non si rilegge a tempo (solo quando cambia); senza, ogni 30 s come prima. */
    private long listEveryMs() {
        return radioListenerOn ? Long.MAX_VALUE / 4 : 30_000;
    }

    /** 1.3.4: schermo acceso? In dubbio (errore) sì, come prima. */
    private boolean screenOn() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Throwable e) {
            return true;
        }
    }

    private volatile String radioListWhy = "avvio";
    /** 1.3.5: motivo di MainActivity.onResume (ritorno nella home). */
    public static final String HOME_RETURN = "ritorno nel launcher";

    // ---- 1.3.5 (come la SWI69 0.6.5): controllo "Home senza cambio stazione" (solo letture già fatte) ----------

    private String homeStationBefore = "";
    private int homeReturns, homeChanges;
    private String homeChangeLast = "";

    private static String stationId(State st) {
        if (st == null || st.activeSrc != SRC_RADIO) return "";
        // 2.0.1 (punto 7b): lettura completa (banda, frequenza, chiave, nome): il confronto lo fa StationIdentity
        return StationIdentity.of(st.radioBand, st.radioKhz, st.stationKey, st.title);
    }

    /** 2.0.1 (punto 7b): ultimo cambio di stazione chiesto dal launcher (tocco, preferito, salto), per «chi l'ha chiesto». */
    private volatile long launcherTuneAt;
    private volatile String launcherTuneWhat = "";

    private void noteLauncherTune(String what) {
        launcherTuneAt = android.os.SystemClock.uptimeMillis();
        launcherTuneWhat = what;
    }

    /** Chi ha chiesto un cambio di stazione negli ultimi 5 s (solo nomi di pacchetti e tasti, niente dati personali). */
    private String whoAsked() {
        StringBuilder b = new StringBuilder();
        if (android.os.SystemClock.uptimeMillis() - launcherTuneAt < 5000) b.append("launcher (").append(launcherTuneWhat).append(")");
        String keys = WheelKeys.recent(5000);
        if (keys != null && !keys.isEmpty() && !keys.startsWith("nessun")) b.append(b.length() == 0 ? "" : " · ").append("tasto al volante ").append(keys);
        String top;
        try {
            top = StartGuard.topPackage(ctx);
        } catch (Throwable e) {
            top = null;
        }
        if (top != null && !top.equals(ctx.getPackageName())) b.append(b.length() == 0 ? "" : " · ").append("app davanti ").append(top);
        return b.length() == 0 ? "nessun tasto e nessuna app: dal servizio radio" : b.toString();
    }

    /** Al ritorno nella home: stazione di prima, poi la stessa dopo 3 s (il giro di ogni secondo la rilegge già). */
    private void homeReturnCheck(String why) {
        Handler h = bg;
        String before = stationId(last);
        if (h == null || before.isEmpty() || !HOME_RETURN.equals(why)) return;
        // 1.4.0 (punto 6): la ripresa dell'accensione (e i 10 s dopo) non è un «ritorno nella home»
        if (resuming || android.os.SystemClock.uptimeMillis() - resumeEndAt < 10_000 && resumeEndAt > 0) {
            Diag.put("radio.ritornoHome", "non contato: ripresa della sorgente all'accensione in corso o appena finita");
            return;
        }
        homeStationBefore = before;
        h.postDelayed(() -> {
            String after = stationId(last);
            if (after.isEmpty() || homeStationBefore.isEmpty()) return;
            homeReturns++;
            // 2.0.1 (punto 7b): stessa frequenza con nome RDS nuovo, o identificativo DAB aggiornato, non è un cambio
            if (!StationIdentity.same(after, homeStationBefore)) {
                homeChanges++;
                // 1.3.6: ora del cambio e ultimo tasto al volante; 2.0.1: chi l'ha chiesto
                homeChangeLast = StationIdentity.text(homeStationBefore) + " → " + StationIdentity.text(after) + " alle "
                        + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date())
                        + " · chiesto da: " + whoAsked();
            }
            Diag.put("radio.ritornoHome", homeReturns + " ritorni con la radio in onda · stazione cambiata " + homeChanges
                    + (homeChanges > 0 ? " (ultima: " + homeChangeLast + ")" : ""));
        }, 3000);
    }

    /** 1.3.5: per il Controllo funzioni: {ritorni con la radio in onda, volte in cui la stazione è cambiata, ultimo cambio}. */
    public Object[] homeReturnStats() {
        return new Object[]{homeReturns, homeChanges, homeChangeLast};
    }
    private volatile boolean radioListenerOn;

    /**
     * Callback IRadioListener (solo con la tabella codici verificata): 2 = onProgramListChanged (elenco della ricerca),
     * 5 = onCollectionListChange (preferiti). Non si legge il contenuto: si rilegge l'elenco con i codici 22 e 7.
     * Agli altri codici si risponde senza leggere niente.
     */
    private final Binder radioListener = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(RAD_EVT);
                return true;
            }
            if (code == 2) {
                if (!radioListEventSeen) Diag.put("radio.pronta", "elenco stazioni arrivato dal servizio radio (callback)");
                radioListEventSeen = true;
                refreshRadioLists("evento del servizio: elenco cambiato (non chiesto dal launcher)");   // 1.3.5: testi della SWI69 0.6.5
            }
            else if (code == 5) refreshRadioLists("evento del servizio: preferiti cambiati (non chiesto dal launcher)");
            if (reply != null) reply.writeNoException();
            return true;
        }
    };

    private void registerRadioListener() {
        // 1.3.7: riga come la SWI69 0.6.7; sulla SWI68 la home non ha il pulsante Cerca
        Diag.putQuiet("radio.ricerca", "pulsante Cerca non presente sulla SWI68: il launcher non chiede mai una ricerca al servizio "
                + "(si fa dall'app Radio); l'elenco si rilegge quando il servizio avvisa");
        if (radList != 22) {
            Diag.put("radio.ascolto", "non registrato: tabella codici " + radTable + " (elenco riletto ogni 30 s e al ritorno nel launcher)");
            return;
        }
        try {
            radioListEventSeen = false;   // 1.1.0: vale solo un callback arrivato dopo questo collegamento
            Rpc.call(radio.binder(), RAD, RAD_ADD_LISTENER, p -> p.writeStrongBinder(radioListener));
            radioListenerOn = true;
            Diag.put("radio.ascolto", "registrato (aggiornamento automatico di elenco e preferiti)");
            // 1.3.5: stessa riga della SWI69 0.6.5; qui il launcher non chiede mai una ricerca al servizio
            Diag.put("radio.elenco.primo", "non serve: sulla SWI68 l'elenco si legge dalla memoria del servizio (codice " + radList
                    + ", sola lettura), nessuna ricerca");
        } catch (Exception e) {
            Diag.error("radio.ascolto", e.toString());
        }
    }

    private void unregisterRadioListener() {
        if (!radioListenerOn) return;
        radioListenerOn = false;
        IBinder b = radio.binder();
        if (b == null) return;
        new Thread(() -> {
            try {
                Rpc.call(b, RAD, RAD_REMOVE_LISTENER, p -> p.writeStrongBinder(radioListener));
            } catch (Exception ignored) {
            }
        }, "mg4-radio-ascolto").start();
    }

    // ---- 1.0.3: seconda porta USB --------------------------------------------------------------

    /** getUsbDevices() di IMusicPlayerBinderInterface: lista di UsbDevicesInfoBean (uuid, label, port, path, scanState). */
    private static final int USB_DEVICES = 3;
    private long usbPortsAt;
    private String usbPortsLast = "";

    /**
     * Sulla SWI68 non esiste un servizio USB2 separato (né com.saicmotor.media né Usb2MediaBrowserService): un solo
     * lettore del servizio media suona da entrambe le porte. USB 2 quindi non diventa una sorgente a parte; si scrive
     * nel log quali porte sono montate e da quale suona il brano (dal percorso del file). Porte del firmware: "usb3" è
     * USB 1 e "usb1" è USB 2 secondo l'SDK SAIC (da confermare in auto con questo log). Il nome del disco non si scrive.
     */
    private void usbPorts(IBinder b, String playingPath, boolean force) throws RemoteException {
        long now = android.os.SystemClock.uptimeMillis();
        if (b == null || !force && now - usbPortsAt < 60_000) return;
        usbPortsAt = now;
        List<String[]> devs = Rpc.call(b, USB, USB_DEVICES, Rpc.NONE, p -> {
            List<String[]> out = new ArrayList<>();
            int n = p.readInt();
            for (int i = 0; i < n && i < 8; i++) {
                if (p.readInt() == 0) continue;
                p.readString();                         // uuid
                p.readString();                         // etichetta del disco (non si scrive)
                String port = p.readString(), path = p.readString();
                int scan = p.readInt();
                out.add(new String[]{nz(port), nz(path), String.valueOf(scan)});
            }
            return out;
        });
        StringBuilder sb = new StringBuilder("SWI68: nessun servizio USB2 separato (un solo lettore per le due porte): USB 2 non mostrata a parte");
        sb.append(" · dispositivi ");
        String playing = "—";
        if (devs == null || devs.isEmpty()) sb.append("nessuno");
        else for (int i = 0; i < devs.size(); i++) {
            String[] d = devs.get(i);
            String name = "usb3".equals(d[0]) ? "USB 1" : "usb1".equals(d[0]) ? "USB 2" : "porta ?";
            sb.append(i == 0 ? "" : ", ").append(name).append(" (porta ").append(d[0]).append(", scansione ").append(d[2]).append(')');
            if (playingPath != null && !d[1].isEmpty() && playingPath.startsWith(d[1])) playing = name + " (porta " + d[0] + ")";
        }
        sb.append(" · brano da ").append(playingPath == null ? "—" : playing);
        String txt = sb.toString();
        if (!txt.equals(usbPortsLast)) {
            usbPortsLast = txt;
            Diag.put("media.usb2", txt);
        }
    }

    /** Lista di RadioBean (createTypedArrayList): legge ogni elemento per intero. */
    private static List<Station> readStations(Parcel p) {
        List<Station> out = new ArrayList<>();
        int n = p.readInt();
        for (int i = 0; i < n && i < 60; i++) {
            if (p.readInt() == 0) continue;
            Station st = readStationHead(p);
            p.createCharArray();                      // ensemble
            p.createCharArray();                      // dlPlus
            p.createCharArray();                      // dls
            p.readInt();                              // isTitle
            int slides = p.readInt();                 // slideshow DAB (Bitmap)
            for (int k = 0; k < slides; k++) if (p.readInt() != 0) Bitmap.CREATOR.createFromParcel(p);
            int subs = p.readInt();                   // sotto-programmi DAB
            for (int k = 0; k < subs; k++) {
                if (p.readInt() == 0) continue;
                p.readString();
                p.readString();
                p.readInt();
                p.readLong();
                p.readInt();
                p.readInt();
                p.readInt();
            }
            p.readParcelable(null);                   // RadioMetadata (classe di sistema)
            out.add(st);
        }
        return out;
    }

    /** Prima parte di un RadioBean, fino al nome del servizio DAB compreso (il resto non serve). */
    private static Station readStationHead(Parcel p) {
        Station st = new Station();
        p.readInt();                              // enable
        String name = p.readString();
        p.readInt();                              // isRds
        p.readString();                           // cover
        st.khz = p.readInt();
        st.band = p.readInt();
        p.readInt();                              // state
        p.readInt();                              // isCollection
        p.readString();                           // subStationName
        p.readInt();                              // rssi
        st.eid = p.readInt();
        st.sid = p.readLong();
        p.readInt();                              // pty
        st.secId = p.readInt();
        st.index = p.readInt();
        char[] service = p.createCharArray();
        String sv = service != null ? new String(service).trim() : "";
        st.name = rdsName(st.band == BAND_DAB && !sv.isEmpty() ? sv : nz(name));
        return st;
    }

    /**
     * 1.0.8 (punto 16): nomi RDS illeggibili come "〱‶䵋䱅": il servizio radio ha letto i byte RDS come UTF-16. Si
     * ricostruiscono i byte (prima il byte basso, poi l'alto: "〱‶䵋䱅" → "106 KMEL") e si leggono come Latin-1. Se il
     * risultato non è testo leggibile, il nome si lascia vuoto: si mostra la frequenza e non si cerca il logo con quel nome.
     */
    static String rdsName(String name) {
        if (name == null || name.isEmpty()) return "";
        boolean wide = false;
        for (int i = 0; i < name.length(); i++) if (name.charAt(i) >= 0x2000) wide = true;
        if (!wide) return name;
        StringBuilder sb = new StringBuilder(name.length() * 2);
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch < 0x2000 && ch >= 0x20) {   // carattere già normale in mezzo al nome
                sb.append(ch);
                continue;
            }
            int lo = ch & 0xFF, hi = (ch >> 8) & 0xFF;
            if (lo != 0) sb.append((char) lo);
            if (hi != 0) sb.append((char) hi);
        }
        String out = sb.toString().replaceAll("^ +| +$", "");   // solo gli spazi: un byte di controllo resta e rende illeggibile
        if (out.isEmpty()) return "";
        for (int i = 0; i < out.length(); i++) {
            char ch = out.charAt(i);
            boolean ok = ch >= 0x20 && ch <= 0x7E || ch >= 0xC0 && ch <= 0xFF;
            if (!ok) return "";
        }
        return out;
    }

    /**
     * Cambia banda (FM / DAB) come l'app Radio: riprende l'ultima stazione ascoltata su quella banda
     * (getLastRadioInfo), altrimenti il primo preferito o la prima stazione trovata.
     */
    public void switchBand(int band) {
        chosen = SRC_RADIO;
        radioCommand("radio.banda", () -> {
            {
                IBinder b = radio.binder();
                if (b == null) throw new RemoteException("servizio radio non collegato");
                Station st = null;
                try {
                    st = radLastInfo < 0 ? null
                            : Rpc.call(b, RAD, radLastInfo, p -> p.writeInt(band), p -> Rpc.readNullable(p, MediaClient::readStationHead));
                } catch (Exception e) {
                    Diag.error("radio.banda.ultima", e.toString());
                }
                if (!valid(st, band)) {
                    st = null;
                    for (Station f : favorites) if (f.band == band) { st = f; break; }
                }
                if (st == null) {
                    try {
                        List<Station> list = radList < 0 ? null
                                : Rpc.call(b, RAD, radList, p -> p.writeInt(band), MediaClient::readStations);
                        if (list != null) for (Station f : list) if (valid(f, band)) { st = f; break; }
                    } catch (Exception e) {
                        Diag.error("radio.banda.elenco", e.toString());
                    }
                }
                Diag.put("radio.banda.scelta", band + (st == null ? " (nessuna stazione)" : " → " + st.label()));
                if (st == null && band == BAND_FM) {
                    Station fm = new Station();
                    fm.band = BAND_FM;
                    fm.khz = 87500;
                    st = fm;
                }
                if (last.activeSrc != SRC_RADIO) radioSourceUp("cambio banda");
                if (st != null) tuneNow(b, st);
            }
        });
    }

    private static boolean valid(Station st, int band) {
        if (st == null || st.band != band) return false;
        return band == BAND_DAB ? st.sid != 0 : st.khz > 0;
    }

    private void tuneNow(IBinder b, Station st) throws RemoteException {
        markRadio(st.band == BAND_DAB ? "sintonia DAB (9)" : "sintonia FM/AM (8)");
        if (st.band == BAND_DAB) {
            Rpc.call(b, RAD, RAD_TUNE_DAB, p -> {
                p.writeInt(st.index);
                p.writeLong(st.sid);
                p.writeInt(st.eid);
                p.writeInt(st.secId);
            });
        } else {
            Rpc.call(b, RAD, RAD_TUNE, p -> {
                p.writeInt(st.band);
                p.writeInt(st.khz);
            });
        }
        radioPlaying = true;
        radioHoldUntil = android.os.SystemClock.uptimeMillis() + 3000;
    }

    /** 1.3.7: esito dell'ultimo tocco sull'elenco (per il Controllo funzioni): null = nessun tocco in questo avvio. */
    private static volatile String lastTap;
    private static volatile boolean lastTapOk;

    public static String lastTap() {
        return lastTap;
    }

    public static boolean lastTapOk() {
        return lastTapOk;
    }

    /**
     * 1.3.7 (controllo dalla SWI69 0.6.7): tocco su una riga dell'elenco stazioni. Sintonizza esattamente quella
     * stazione (stessa frequenza FM, stesso servizio DAB); dopo 2 s rilegge la stazione in onda e, se non è quella,
     * riprova UNA volta con la stessa sintonia diretta. Log radio.tocco.
     */
    public void tapStation(Station st, int row, int rows) {
        tune(st);
        Handler h = bg;
        if (h == null) return;
        h.postDelayed(() -> checkTap(st, row, rows, false), 2000);
    }

    private void checkTap(Station st, int row, int rows, boolean retried) {
        State l = last;
        boolean same = l != null && l.radioBand == st.band && (st.band == BAND_DAB ? st.key.equals(l.stationKey) : l.radioKhz == st.khz);
        if (!same && !retried) {
            tune(st);
            Handler h = bg;
            if (h != null) {
                h.postDelayed(() -> checkTap(st, row, rows, true), 2000);
                return;
            }
        }
        String band = st.band == BAND_DAB ? "DAB" : st.band == BAND_AM ? "AM" : "FM";
        String what = st.band == BAND_DAB ? st.label() + " (servizio " + Long.toHexString(st.sid) + ")"
                : st.label() + " " + String.format(java.util.Locale.ROOT, "%.1f", st.khz / 1000f) + " (" + st.khz + ")";
        String now = l == null ? "—" : l.radioBand == BAND_DAB ? l.stationKey : l.radioKhz + " kHz";
        String r = "toccata " + band + " " + what + " · riga " + (row + 1) + " di " + rows + " · in onda dopo 2 s: " + now
                + " · uguale " + (same ? "sì" : "no") + " · riprovato " + (retried ? "sì" : "no");
        lastTap = r;
        lastTapOk = same;
        Diag.put("radio.tocco", r);
    }

    /**
     * 2.0.3 (punto 3): con il contratto attivo, stazione in onda, nome già pulito, testo RDS/DLS, riproduzione, logo e
     * preferite arrivano da MG4 Radio, così home e app mostrano la stessa cosa. L'elenco delle stazioni resta quello
     * del servizio radio.
     */
    private void fromMg4Radio(State s) {
        Mg4RadioLink rl = radioLink;
        if (rl == null || !rl.active()) return;
        Mg4RadioLink.Now n = rl.now();
        if (n == null || n.band.isEmpty()) return;
        int band = RadioLinkRule.band(n.band, BAND_FM, BAND_DAB);
        if (band == 0) return;
        s.radioBand = band;
        s.radioKhz = band == BAND_DAB ? 0 : n.khz;
        s.stationKey = StationLogos.key(band, n.sid, n.khz, n.name);
        if (band == BAND_DAB) {
            s.radioFreq = "DAB";
        } else {
            s.radioFreq = String.format(com.mg4.launcher.L.locale(), "%.1f", n.khz / 1000f);
            s.radioUnit = "MHz";
        }
        s.title = !n.name.isEmpty() ? n.name : s.radioFreq + " " + s.radioUnit;
        s.subtitle = n.text;
        s.playing = n.playing;
        Bitmap lg = rl.logo(n.logo);
        s.logo = lg != null ? lg : logos.get(s.stationKey, n.name);   // senza logo di MG4 Radio: quello del launcher
        List<Station> fl = new ArrayList<>();
        for (Mg4RadioLink.Fav f : rl.favorites()) {
            int fb = RadioLinkRule.band(f.band, BAND_FM, BAND_DAB);
            if (fb == 0) continue;
            Station st = new Station();
            st.band = fb;
            st.khz = f.khz;
            st.sid = f.sid;
            st.eid = f.eid;
            st.index = f.index;
            st.name = f.name;
            st.key = StationLogos.key(fb, f.sid, f.khz, f.name);
            st.logo = rl.logo(f.logo);
            if (st.logo == null) st.logo = logos.get(st.key, st.name);
            fl.add(st);
        }
        s.favorites = fl;
    }

    /** 2.0.3 (punto 3): comando della radio a MG4 Radio se il contratto è attivo; false = lo fa il launcher come prima. */
    private boolean mg4Radio(String cmd, Station st, String why) {
        Mg4RadioLink rl = radioLink;
        if (rl == null || !rl.active() || last.source != SRC_RADIO && st == null) return false;
        String band = st == null ? "" : st.band == BAND_DAB ? "DAB" : "FM";
        return rl.command(cmd, band, st == null ? 0 : st.khz, st == null ? 0 : st.sid, why);
    }

    private boolean mg4RadioTune(Station st, Runnable own) {
        Mg4RadioLink rl = radioLink;
        if (rl == null || !rl.active()) return false;
        return rl.command("sintonizza", st.band == BAND_DAB ? "DAB" : "FM", st.khz, st.sid, "stazione scelta nella home", () -> post(own));
    }

    /** 2.0.3 (punto 1): MG4 Radio collegata (per l'instradamento della levetta). */
    public boolean mg4RadioActive() {
        Mg4RadioLink rl = radioLink;
        return rl != null && rl.active();
    }

    /** 2.0.3 (punto 2): «Aggiorna» dei loghi svuota anche i loghi presi da MG4 Radio. */
    public void clearMg4RadioLogos() {
        Mg4RadioLink rl = radioLink;
        if (rl != null) rl.clearLogos();
    }

    /** Sintonizza una stazione dei preferiti e passa alla radio. */
    public void tune(Station st) {
        chosen = SRC_RADIO;
        noteLauncherTune("stazione scelta nella home");
        Runnable own = () -> radioCommand("radio.sintonia", () -> {
            IBinder b = radio.binder();
            if (b == null) throw new RemoteException("servizio radio non collegato");
            if (last.activeSrc != SRC_RADIO) radioSourceUp("sintonia stazione");
            tuneNow(b, st);
        });
        // 2.0.3 (punto 3): con MG4 Radio collegata sintonizza lei; se rifiuta (stazione che non ha), lo fa il launcher
        if (st != null && st.band != BAND_AM && mg4RadioTune(st, own)) return;
        own.run();
    }

    private void refreshLogosSoon() {
        post(() -> {
            for (Station st : favorites) if (st.logo == null) st.logo = logos.get(st.key, st.name);
            for (Station st : stations) if (st.logo == null) st.logo = logos.get(st.key, st.name);
            poll();
        });
    }

    public void playPause() {
        command("play", () -> {
            State s = last;
            {
                switch (s.source) {
                    case SRC_USB:
                        Rpc.call(usb.binder(), USB, USB_PLAY_OR_PAUSE, Rpc.NONE);
                        break;
                    case SRC_BT: {
                        if (!s.playing && s.activeSrc != SRC_BT) {
                            // il Bluetooth non è la sorgente attiva: play = avvio vero (fuoco audio + play, con verifica)
                            btStart(0, true, null);
                            break;
                        }
                        Integer r = Rpc.call(bt.binder(), BT, s.playing ? BT_PAUSE : BT_PLAY, Rpc.NONE, Parcel::readInt);
                        btCommand(s.playing ? "pausa" : "play", r);
                        break;
                    }
                    case SRC_ONLINE:
                        Rpc.call(online.binder(), ONL, s.playing ? ONL_PAUSE : ONL_PLAY, Rpc.NONE, Parcel::readInt);
                        break;
                    case SRC_RADIO:
                        if (mg4Radio(s.playing ? "pausa" : "play", null, "tasto play della home")) break;
                        if (s.playing) radioPause();
                        else radioResume();
                        break;
                    case SRC_CARPLAY:
                    case SRC_AAUTO:
                        remotePlay(!s.playing);
                        break;
                    case SRC_APP:
                        if (s.playing) appControls().pause();
                        else appControls().play();
                        break;
                    default:
                        break;
                }
            }
        });
    }

    /**
     * 2.0.2 (punto 4): ricerca FM tenendo premuto avanti/indietro, come la radio di serie. Solo FM, mai il DAB.
     * start = tasto tenuto premuto (la frequenza scorre), !start = tasto lasciato (si ferma sulla stazione valida).
     */
    public void seekFm(boolean forward, boolean start, String why) {
        State s0 = last;
        // il comando di fine parte sempre: una ricerca iniziata non deve restare accesa se nel frattempo cambia sorgente
        if (start && (s0.source != SRC_RADIO || s0.radioBand != BAND_FM)) {
            Diag.put("verifica.radioRicerca", "· tasto " + (forward ? "›" : "‹") + " tenuto premuto · non inviato: sorgente non FM");
            return;
        }
        if (start) noteLauncherTune(forward ? "ricerca avanti" : "ricerca indietro");
        // 2.0.3 (punto 3): con MG4 Radio collegata la ricerca la fa lei («cerca_su» / «cerca_giu», come il suo «Aggiorna»)
        if (start && mg4Radio(forward ? "cerca_su" : "cerca_giu", null, "tasto tenuto premuto")) {
            Diag.put("verifica.radioRicerca", "✓ tasto " + (forward ? "›" : "‹") + " " + why + " · comando «" + (forward ? "cerca_su" : "cerca_giu") + "» a MG4 Radio");
            return;
        }
        if (!start && mg4RadioActive() && s0.source == SRC_RADIO) return;   // la fine della ricerca non serve a MG4 Radio
        command(start ? "ricerca FM " + (forward ? "avanti" : "indietro") : "fine ricerca FM", () -> {
            String res;
            try {
                Rpc.call(radio.binder(), RAD, RAD_SEEK, p -> {
                    p.writeInt(BAND_FM);
                    p.writeInt(forward ? 1 : 0);
                    p.writeInt(start ? 0 : 1);
                });
                res = "inviato";
            } catch (Exception e) {
                res = "errore " + e.getClass().getSimpleName();
            }
            Diag.put("verifica.radioRicerca", ("inviato".equals(res) ? "✓ " : "✗ ") + "tasto " + (forward ? "›" : "‹") + " " + why
                    + " · comando seek(FM, " + (forward ? "avanti" : "indietro") + ", " + (start ? "inizio" : "fine") + ") al servizio radio (codice "
                    + RAD_SEEK + ") · esito " + res);
        });
    }

    public void skip(boolean forward) {
        if (last.source == SRC_RADIO) noteLauncherTune(forward ? "salto avanti" : "salto indietro");
        command(forward ? "salto avanti" : "salto indietro", () -> {
            State s = last;
            {
                switch (s.source) {
                    case SRC_USB:
                        Rpc.call(usb.binder(), USB, forward ? USB_NEXT : USB_PREV, Rpc.NONE);
                        break;
                    case SRC_BT: {
                        Integer r = Rpc.call(bt.binder(), BT, forward ? BT_NEXT : BT_PREV, Rpc.NONE, Parcel::readInt);
                        btCommand(forward ? "avanti" : "indietro", r);
                        break;
                    }
                    case SRC_ONLINE:
                        Rpc.call(online.binder(), ONL, forward ? ONL_NEXT : ONL_PREV, Rpc.NONE, Parcel::readInt);
                        break;
                    case SRC_RADIO: {
                        if (mg4Radio(forward ? "avanti" : "indietro", null, forward ? "tasto avanti" : "tasto indietro")) break;
                        int band = s.radioBand > 0 ? s.radioBand : BAND_FM;
                        markRadio(forward ? "avanti (13)" : "indietro (14)");
                        Rpc.call(radio.binder(), RAD, forward ? RAD_NEXT : RAD_PREV, p -> p.writeInt(band), Parcel::readInt);
                        // 2.0.2 (punto 4): il tocco breve passa alla stazione successiva dell'ELENCO (come la radio di serie);
                        // con l'elenco vuoto il servizio non fa niente: per cercare si tiene premuto
                        if (band == BAND_FM) Diag.put("verifica.radioRicerca", "· tasto " + (forward ? "›" : "‹") + " tocco breve · comando "
                                + (forward ? "next (13)" : "previous (14)") + ": stazione successiva dell'elenco salvato; per la ricerca si tiene premuto");
                        break;
                    }
                    case SRC_CARPLAY:
                    case SRC_AAUTO:
                        remoteKey(forward ? 7 : 8, forward ? 11 : 12, forward ? "avanti" : "indietro");
                        break;
                    case SRC_APP:
                        if (forward) appControls().skipToNext();
                        else appControls().skipToPrevious();
                        break;
                    default:
                        break;
                }
            }
        });
    }

    /** True se la sessione CarPlay/Android Auto dice di essere in riproduzione. */
    private boolean remoteIsPlaying() {
        MediaController c = controller;
        if (c == null) return false;
        try {
            PlaybackState ps = c.getPlaybackState();
            return ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
        } catch (Exception e) {
            return false;
        }
    }

    /** Play/pausa di CarPlay/AA: il tasto è uno solo (commuta), quindi si preme solo se serve. */
    private void remotePlay(boolean play) throws RemoteException {
        if (play == remoteIsPlaying() && controller != null) {
            Diag.put("carplay.tasto", (play ? "play" : "pausa") + ": già in quello stato, nessun tasto");
            return;
        }
        remoteKey(20, 21, play ? "play" : "pausa");
    }

    /**
     * Tasti multimediali di CarPlay/Android Auto come il launcher MG originale: sendMediaPlayControlKey del servizio
     * RemoteUI (premuto e poi rilasciato: play/pausa 20/21, avanti 7/11, indietro 8/12). Il controller multimediale di
     * Android con alcuni adattatori wireless viene ignorato, quindi si usa solo se il servizio RemoteUI non c'è.
     */
    private void remoteKey(int down, int up, String what) throws RemoteException {
        IBinder r = rui.binder();
        MediaController c = controller;
        if (r == null && c != null) {
            MediaController.TransportControls tc = c.getTransportControls();
            if (down == 7) tc.skipToNext();
            else if (down == 8) tc.skipToPrevious();
            else if (remoteIsPlaying()) tc.pause();
            else tc.play();
            Diag.put("carplay.tasto", what + " · controller Android (servizio RemoteUI assente)");
            return;
        }
        int a = Rpc.call(r, RUI, RUI_MEDIA_KEY, p -> p.writeInt(down), Parcel::readInt);
        int b = Rpc.call(r, RUI, RUI_MEDIA_KEY, p -> p.writeInt(up), Parcel::readInt);
        Diag.put("carplay.tasto", what + " · sendMediaPlayControlKey " + down + "/" + up + " → " + a + "/" + b);
    }

    /** 1.0.8: schermata di AllGo per CarPlay o Android Auto (stessa dell'apertura a schermo intero). */
    public static ComponentName projectionComponent(int deviceType) {
        return deviceType == DEV_AAUTO ? new ComponentName("com.allgo.app.androidauto", "com.allgo.app.androidauto.ProjectionActivity")
                : new ComponentName("com.allgo.carplay.service", "com.allgo.carplay.service.CarPlayActivity");
    }

    /** Apre CarPlay o Android Auto a schermo intero. */
    public boolean openProjection() {
        if (!Front.canTakeFront(ctx, "CarPlay/Android Auto a tutto schermo", true)) return false;   // 1.4.0 (punto 1)
        AaConnect.userOpened();   // 1.3.7: aperta dall'utente: niente riquadro automatico
        // 1.1.0: se AA/CarPlay è nel riquadro mappe (schermo virtuale) lo si chiude prima, così si apre davvero a tutto
        // schermo e non resta "agganciato" allo schermo del riquadro
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
            com.mg4.launcher.ui.NavWindow.releaseActive("AA/CarPlay aperto a tutto schermo");
        int type = last.deviceType;
        Intent i = new Intent(Intent.ACTION_MAIN);
        if (type == DEV_AAUTO) {
            i.setComponent(new ComponentName("com.allgo.app.androidauto", "com.allgo.app.androidauto.ProjectionActivity"));
        } else {
            i.setComponent(new ComponentName("com.allgo.carplay.service", "com.allgo.carplay.service.CarPlayActivity"));
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            Diag.error("carplay.apri", e.toString());
            return false;
        }
    }

    /** Apre l'app di navigazione di CarPlay/AA (launchApp 2, tipo dispositivo). */
    public void openRemoteNavigation() {
        int type = last.deviceType;
        post(() -> {
            try {
                Rpc.call(rui.binder(), RUI, RUI_LAUNCH_APP, p -> {
                    p.writeInt(2);
                    p.writeInt(type);
                }, Parcel::readInt);
            } catch (Exception e) {
                Diag.error("carplay.navigazione", e.toString());
            }
        });
    }

    // ------------------------------------------------------------------------------------------
    // Callback dal servizio media (avanzamento brano)
    // ------------------------------------------------------------------------------------------

    private final Binder usbListener = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(USB_EVT);
                return true;
            }
            try {
                data.enforceInterface(USB_EVT);
                if (code == 6) {           // onTaskRuntime(total, current, buffer, info)
                    usbDur = data.readLong();
                    usbPos = data.readLong();
                } else if (code == 2) {    // onPrepared(total)
                    usbDur = data.readLong();
                    usbPos = 0;
                }
            } catch (Exception ignored) {
            }
            if (reply != null) reply.writeNoException();
            return true;
        }
    };

    private final Binder btListener = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(BT_CB);
                return true;
            }
            try {
                data.enforceInterface(BT_CB);
                if (code == 2) btPos = data.readLong();   // onPlayProgressChanged(progress, info)
            } catch (Exception ignored) {
            }
            if (reply != null) reply.writeNoException();
            return true;
        }
    };

    private void registerUsbListener() {
        try {
            Rpc.call(usb.binder(), USB, USB_ADD_LISTENER, p -> p.writeStrongBinder(usbListener));
        } catch (Exception e) {
            Diag.error("media.usb.listener", e.toString());
        }
    }

    private void registerBtListener() {
        try {
            Rpc.call(bt.binder(), BT, BT_REGISTER, p -> p.writeStrongBinder(btListener));
        } catch (Exception e) {
            Diag.error("media.bt.listener", e.toString());
        }
    }

    // ------------------------------------------------------------------------------------------
    // CarPlay / Android Auto: metadati via MediaBrowser (come il launcher originale)
    // ------------------------------------------------------------------------------------------

    private void connectBrowser() {
        main.post(() -> {
            if (browser != null) return;
            ComponentName cn = new ComponentName("com.allgo.remoteui.mediabrowserservice",
                    "com.allgo.remoteui.mediabrowserservice.RemoteUIMediaBrowserService");
            browser = new MediaBrowser(ctx, cn, new MediaBrowser.ConnectionCallback() {
                @Override
                public void onConnected() {
                    try {
                        controller = new MediaController(ctx, browser.getSessionToken());
                        controller.registerCallback(sessionCallback, main);
                        Diag.put("carplay.media", "collegato");
                    } catch (Exception e) {
                        Diag.error("carplay.media", e.toString());
                    }
                }

                @Override
                public void onConnectionSuspended() {
                    controller = null;
                    Diag.put("carplay.media", "sospeso");
                }

                @Override
                public void onConnectionFailed() {
                    Diag.put("carplay.media", "non disponibile");
                    browser = null;
                    if (running) main.postDelayed(MediaClient.this::connectBrowser, 15000);
                }
            }, null);
            try {
                browser.connect();
            } catch (Exception e) {
                Diag.error("carplay.media", e.toString());
            }
        });
    }

    private final MediaController.Callback sessionCallback = new MediaController.Callback() {
        @Override
        public void onSessionEvent(String event, Bundle extras) {
            if ("ACTION_CARPLAY_NAVI_METADATA".equals(event) && extras != null) {
                tbt = extras;
                Diag.put("carplay.navigazione", extras.toString());
            }
        }

        @Override
        public void onExtrasChanged(Bundle extras) {
            if (extras != null && extras.containsKey("IS_TBT_ACTIVE")) tbt = extras;
        }

        @Override
        public void onSessionDestroyed() {
            controller = null;
            browser = null;
            if (running) main.postDelayed(MediaClient.this::connectBrowser, 5000);
        }
    };
}
