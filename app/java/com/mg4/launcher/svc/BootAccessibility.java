// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.SystemClock;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;

/**
 * Servizio di accessibilità del launcher, usato SOLO per sapere quale app passa in primo piano
 * (TYPE_WINDOW_STATE_CHANGED, nessun contenuto delle finestre). Android lo collega all'avvio del sistema, prima
 * di BOOT_COMPLETED: così la home MG aperta dal firmware si sostituisce prima.
 */
public final class BootAccessibility extends AccessibilityService {
    private static final long EXPIRY_CHECK_MS = 30 * 60_000L;
    private final Handler h = new Handler(Looper.getMainLooper());

    /** Attiva il servizio in modo permanente (WRITE_SECURE_SETTINGS, firma platform), senza toccare gli altri. */
    // --- 0.9.6: se un'altra app riscrive l'elenco dei servizi di accessibilità e ci toglie, ci si rimette ---
    private static volatile boolean watching;
    private static final java.util.ArrayDeque<Long> readds = new java.util.ArrayDeque<>();

    public static synchronized void watchList(Context ctx) {
        if (watching) return;
        watching = true;
        Context c = ctx.getApplicationContext();
        try {
            c.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                    false, new android.database.ContentObserver(new Handler(Looper.getMainLooper())) {
                        @Override
                        public void onChange(boolean selfChange) {
                            if (!StartGuard.unlocked(c) || !HomeMode.active(c)) return;
                            String me = new ComponentName(c, BootAccessibility.class).flattenToString();
                            String cur = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                            if (cur != null && cur.toLowerCase().contains(me.toLowerCase())) return;
                            long now = android.os.SystemClock.elapsedRealtime();
                            while (!readds.isEmpty() && now - readds.peekFirst() > 10 * 60_000L) readds.removeFirst();
                            if (readds.size() >= 5) {
                                Diag.put("avvio.accessibilitaTolta", "tolta di nuovo da un'altra app: smetto per 10 minuti");
                                return;
                            }
                            readds.addLast(now);
                            Diag.put("avvio.accessibilitaTolta", "un'altra app l'aveva tolta (elenco: " + cur + "): rimessa");
                            ensureEnabled(c);
                        }
                    });
        } catch (Throwable e) {
            Diag.put("avvio.accessibilitaTolta", "controllo non disponibile: " + e);
        }
    }

    public static void ensureEnabled(Context c) {
        try {
            String me = new ComponentName(c, BootAccessibility.class).flattenToString();
            String cur = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            boolean listed = false;
            if (!TextUtils.isEmpty(cur)) for (String s : cur.split(":")) if (s.equalsIgnoreCase(me)) listed = true;
            int on = Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0);
            if (listed && on == 1) {
                Diag.put("avvio.accessibilita", StartGuard.a11yConnected ? "attivo" : "abilitato, in attesa di collegamento");
                return;
            }
            if (!listed) {
                Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                        TextUtils.isEmpty(cur) ? me : cur + ":" + me);
            }
            Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            Diag.put("avvio.accessibilita", "attivato ora");
        } catch (Throwable e) {
            Diag.put("avvio.accessibilita", "errore: " + e);
        }
    }

    private final BroadcastReceiver screenOn = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            HomeMode.checkExpiry(c);
            StartGuard.openWindow(c, "risveglio schermo");
            scheduleAutoHome("risveglio");
        }
    };

    // ---- "Premi Home da solo dopo l'accensione" (opzione) ---------------------------------------

    private final Runnable autoHome = this::autoHomeNow;
    private String autoHomeWhy = "";
    /** Fino a quando riprovare se la home MG non è ancora comparsa (0.8.6-beta). */
    private long autoHomeUntil;
    private static final long AUTO_HOME_RETRY_MS = 5000, AUTO_HOME_WAIT_MS = 180_000;

    /** Una sola volta dopo l'accensione o il risveglio, dopo i secondi scelti nelle impostazioni. */
    private void scheduleAutoHome(String why) {
        h.removeCallbacks(autoHome);
        int sec = com.mg4.launcher.ui.Prefs.autoHomeSeconds(getSharedPreferences("mg4launcher", MODE_PRIVATE));
        if (sec <= 0) {
            Diag.put("avvio.premiHome", "spento");
            return;
        }
        autoHomeWhy = why;
        autoHomeUntil = android.os.SystemClock.elapsedRealtime() + AUTO_HOME_WAIT_MS;
        Diag.put("avvio.premiHome", "tra " + sec + " s (" + why + ")");
        h.postDelayed(autoHome, sec * 1000L);
    }

    /**
     * Preme Home solo se in primo piano c'è la home MG: non interviene se il launcher è già davanti o se c'è un'altra app
     * (retrocamera, 360°, CarPlay/Android Auto, chiamata...).
     */
    private void autoHomeNow() {
        String top = StartGuard.topPackage(this);
        String result;
        if (getPackageName().equals(top)) {
            // la home MG può arrivare dopo: si ricontrolla finché non compare (al massimo 3 minuti)
            if (!StartGuard.mgSeenInWindow() && android.os.SystemClock.elapsedRealtime() < autoHomeUntil) {
                Diag.put("avvio.premiHome", "launcher davanti, in attesa della home MG · " + autoHomeWhy);
                h.postDelayed(autoHome, AUTO_HOME_RETRY_MS);
                return;
            }
            result = "non serviva (launcher già davanti)";
        } else if (BootWatcher.MG_HOME.equals(top)) {
            boolean ok = performGlobalAction(GLOBAL_ACTION_HOME);
            result = ok ? "premuto Home (c'era la home MG)" : "Home non riuscito";
        } else {
            result = "no: in primo piano " + (top == null ? "sconosciuto" : top);
        }
        Diag.put("avvio.premiHome", result + " · " + autoHomeWhy);
    }

    private final Runnable expiry = new Runnable() {
        @Override
        public void run() {
            HomeMode.checkExpiry(BootAccessibility.this);
            h.postDelayed(this, EXPIRY_CHECK_MS);
        }
    };

    /** 0.8.7-beta: collegato prima dello sblocco → si parte all'arrivo di USER_UNLOCKED. */
    private boolean started, unlockRegistered;
    private boolean hvacPanel;
    private final BroadcastReceiver unlock = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            Diag.put("avvio.accessibilita", "utente sbloccato: avvio");
            start();   // 2.0.3: start() fa anche il controllo dell'officina rimandato (HomeMode.onUnlocked)
        }
    };

    @Override
    protected void onServiceConnected() {
        // 2.0.2 (aggiunta G): officina comune anche con il launcher chiuso. 2.0.3: prima dello sblocco registra solo
        // l'osservatore di Settings.Global (niente preferenze: il crash all'accensione della 2.0.2)
        HomeMode.watchCommon(this);
        if (Firmware.wrong(this)) {
            Diag.put("avvio.accessibilita", "inattivo (firmware non SWI68)");
            return;
        }
        BlackBox.start(this);   // 1.2.3: scatola nera, anche prima dello sblocco (memoria device protected)
        StartGuard.markA11y();
        BottomSwipe.start(this);   // 1.2.0 (punto 9): la striscia c'è anche prima che si apra il launcher
        hvacPanel = SysHvacPanel.supported(this);
        if (hvacPanel) SysHvacPanel.bind(this);
        Salvavita.avvia(this);
        watchList(this);
        if (!StartGuard.unlocked(this)) {
            Diag.put("avvio.accessibilita", "collegato prima dello sblocco: aspetto lo sblocco");
            try {
                registerReceiver(unlock, new IntentFilter(Intent.ACTION_USER_UNLOCKED));
                unlockRegistered = true;
            } catch (Throwable ignored) {
            }
            // sblocco avvenuto nel frattempo?
            if (StartGuard.unlocked(this)) start();
            return;
        }
        start();
    }

    /** Avvio vero e proprio, una sola volta, a utente sbloccato. */
    private void start() {
        if (started) return;
        started = true;
        StartGuard.a11yConnected = true;
        VehicleEvents.start();   // 1.3.8: avvisi del servizio dell'auto (clima, ricarica wireless, marcia), solo ascolto
        Studio.start(this);   // 1.3.7 (punti 8A, 8B, 9): studi in sola lettura
        RetroNet.start(this);   // 1.3.8 (punto 6): rete di sicurezza della retromarcia
        Front.start();   // 1.4.0 (punto 1): regola «mai sopra una telecamera» (uscita dalla R anche in secondo piano)
        HvacAutoClose.start(this);   // 1.3.8 (punto 4C): chiusura della tendina del clima (spenta di serie)
        WirelessCharge.start(this);   // 1.3.8 (punto 4A): icona della ricarica wireless (spenta di serie)
        Diag.put("avvio.accessibilita", "attivo");
        HomeMode.onUnlocked(this);   // 2.0.3: passaggio dalla vecchia officina e controllo completo, una volta, a utente sbloccato
        StartGuard.openWindow(this, "accensione");
        // 1.3.4: dock di sistema d'accordo con l'opzione (spenta = valore di prima rimesso, se era rimasto il nostro)
        new Thread(() -> DockHide.sync(this, "avvio"), "mg4-dock").start();
        // 1.0.6 (issue #43): ripresa della sorgente a ogni accensione (solo se Android è partito da poco)
        if (SystemClock.elapsedRealtime() < 4 * 60_000L) MediaClient.powerOnFromSystem("accensione (servizio di accessibilità)");
        // la home MG potrebbe essere già in primo piano
        StartGuard.onForeground(this, StartGuard.topPackage(this));
        scheduleAutoHome("accensione");
        try {
            registerReceiver(screenOn, new IntentFilter(Intent.ACTION_SCREEN_ON));
        } catch (Throwable ignored) {
        }
        try {
            IntentFilter pf = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
            pf.addAction(Intent.ACTION_PACKAGE_REPLACED);
            pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
            pf.addAction(Intent.ACTION_PACKAGE_REMOVED);   // 1.0.9: telecamera originale
            pf.addDataScheme("package");
            registerReceiver(packages, pf);
            packagesRegistered = true;
        } catch (Throwable ignored) {
        }
        h.postDelayed(expiry, EXPIRY_CHECK_MS);
        // 0.9.6: avvio sicuro riconfermato a ogni accensione; se la home MG non compare, si apre comunque il launcher
        new Thread(() -> {
            HomeLock.apply(this, "accensione");
            HomeLock.verificaAvvio(this, "servizio di accessibilità");   // 2.0.0 (punto 2b)
        }, "mg4-homelock").start();
        h.postDelayed(() -> StartGuard.lateCheck(this), 8000);
        h.postDelayed(() -> StartGuard.lateCheck(this), 20000);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (hvacPanel) SysHvacPanel.onEvent(this, e);   // 0.9.6: pannello clima di sistema sopra MG4 Clima
        if (e == null || e.getPackageName() == null) return;
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            onSystemUiClick(e);
            return;
        }
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED && started) {
            Studio.onWindows();   // 1.3.7: tendina «expand page» e pannello «hvac page» (solo lettura)
            EdgeGestures.onWindowsChanged(this);   // 1.0.8: tastiera aperta/chiusa → i gesti si nascondono/ricompaiono
            return;
        }
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        // 1.3.7 (issue #59): una finestra del launcher SOPRA un'altra app (striscia del gesto, «Apertura…», Indietro
        // galleggiante, menu rapido, tendina) non vuol dire che il launcher è tornato davanti. Prima contava come
        // «davanti: com.mg4.launcher» 0,3 s dopo l'app rapida: Indietro galleggiante e gesti sparivano sopra l'app e il
        // ritorno dopo la retromarcia non la riapriva. Contano solo le attività vere del launcher.
        if (getPackageName().equals(e.getPackageName().toString()) && !ourActivity(this, e.getClassName())) {
            overlayEvent(e.getClassName());
            return;
        }
        if (!StartGuard.otherDisplay(e.getPackageName().toString())) {
            String fp = e.getPackageName().toString();
            // 1.3.4: per la SystemUI anche il nome della finestra (classe, titolo noto, tipo): mai il contenuto
            BlackBox.foreground(fp, "com.android.systemui".equals(fp) ? SystemPanels.describe(this, e) : null);   // 1.2.3
            AaConnect.onForeground(this, fp);   // 1.3.7 (punto 8C)
            Studio.onForeground(fp);
            RetroNet.onForeground(fp);   // 1.3.8 (punto 6): chi risponde alla R
        }
        if (!started || !StartGuard.a11yConnected) return;   // firmware sbagliato o utente non ancora sbloccato
        String pkg = e.getPackageName().toString();
        if ("android".equals(pkg)) onResolver(e);   // 1.0.8: finestra "Sempre / Solo questa volta"
        if (StartGuard.otherDisplay(pkg)) return;   // 1.0.6: proiezione sul quadro (display 1), non è "davanti"
        guardAndroidSettings(pkg);
        EdgeGestures.onForeground(this, pkg);   // 1.0.8: gesti dal bordo (bordo basso a due zone, Indietro, menu rapido)
        TopSwipe.onForeground(this, pkg);    // 1.0.6 (issue #42): tendina dall'alto a schermo intero (opzione)
        RetroReturn.onForeground(this, pkg);   // 1.0.2: prima di StartGuard, che altrimenti riaprirebbe il launcher
        StartGuard.onForeground(this, pkg);
        // il nostro launcher deve restare in primo piano 5 s: si ricontrolla senza aspettare un altro evento
        if (getPackageName().equals(pkg) && StartGuard.windowOpen()) {
            h.postDelayed(() -> StartGuard.onForeground(this, StartGuard.topPackage(this)), 5200);
        }
    }

    // ---- 1.3.7 (issue #59): finestre del launcher sopra le altre app -------------------------------------------------

    private static volatile java.util.Set<String> activities;
    private int overlayEvents;
    private String lastOverlay = "";

    /** true se la classe è un'attività del launcher (MainActivity…), letta dal manifest una volta. */
    static boolean ourActivity(Context c, CharSequence cls) {
        if (cls == null) return false;
        java.util.Set<String> a = activities;
        if (a == null) {
            a = new java.util.HashSet<>();
            try {
                android.content.pm.ActivityInfo[] ai = c.getPackageManager().getPackageInfo(c.getPackageName(),
                        android.content.pm.PackageManager.GET_ACTIVITIES).activities;
                if (ai != null) for (android.content.pm.ActivityInfo x : ai) a.add(x.name);
            } catch (Throwable ignored) {
            }
            // riserva: se il manifest non si legge, conta tutto come prima
            if (a.isEmpty()) return true;
            activities = a;
        }
        return a.contains(cls.toString());
    }

    private void overlayEvent(CharSequence cls) {
        overlayEvents++;
        String k = String.valueOf(cls);
        if (!k.equals(lastOverlay)) {
            lastOverlay = k;
            Diag.putQuiet("davanti.finestraLauncher", "finestra del launcher sopra l'app davanti (" + k + "): non conta come launcher davanti · "
                    + overlayEvents + " eventi");
        }
    }

    // ---- 1.0.4 (issue #29): impostazioni di Android aperte → home MG riaccesa in anticipo -------------------------
    //
    // Se il launcher viene tolto dal menu App di Android non ha modo di riaccendere la home MG (l'auto resterebbe su
    // "Smartphone starting"). Per questo, appena davanti ci sono le impostazioni di Android o la conferma di
    // disinstallazione, la schermata della home MG si riaccende subito: la home predefinita resta la nostra, quindi
    // non cambia niente per chi guida. Tornati nel launcher l'avvio sicuro la rispegne (MainActivity.onResume).
    private static final java.util.Set<String> ANDROID_SETTINGS = new java.util.HashSet<>(java.util.Arrays.asList(
            "com.android.settings", "com.android.packageinstaller", "com.google.android.packageinstaller"));
    private long settingsGuardAt;

    private void guardAndroidSettings(String pkg) {
        if (!ANDROID_SETTINGS.contains(pkg)) return;
        long now = SystemClock.uptimeMillis();
        if (now - settingsGuardAt < 3000) return;
        settingsGuardAt = now;
        // 1.0.8 (punto 1): l'installatore che riguarda un'altra app non riaccende la home MG (con due home attive
        // Android dimentica quella predefinita e chiede "Sempre / Solo questa volta"). Per il launcher stesso, o se la
        // finestra non si legge ancora, la protezione resta quella di prima.
        String other = !"com.android.settings".equals(pkg) && !HomeLock.uninstalling(this) ? installerForOtherApp() : null;
        if (other != null) {
            Diag.putQuiet("home.avvioSicuro", "installatore aperto per un'altra app: home MG lasciata spenta (" + other + ")");
            return;
        }
        new Thread(() -> {
            if (HomeLock.mgDisabled(this)) HomeLock.release(this, "impostazioni di Android aperte (" + pkg + ")");
        }, "mg4-homelock").start();
    }

    /**
     * Legge la finestra dell'installatore: se c'è scritto il nome del launcher riguarda noi (null). Se la finestra c'è e
     * il nome non compare, riguarda un'altra app: restituisce un motivo breve per il log (mai il nome dell'altra app).
     */
    private String installerForOtherApp() {
        android.view.accessibility.AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root == null || root.getPackageName() == null || !ANDROID_SETTINGS.contains(root.getPackageName().toString())) return null;
            for (String label : ourLabels()) {
                java.util.List<android.view.accessibility.AccessibilityNodeInfo> hit = root.findAccessibilityNodeInfosByText(label);
                boolean found = hit != null && !hit.isEmpty();
                if (hit != null) for (android.view.accessibility.AccessibilityNodeInfo n : hit) n.recycle();
                if (found) return null;
            }
            return root.getChildCount() > 0 ? "nome del launcher non presente nella finestra" : null;
        } catch (Throwable e) {
            return null;
        } finally {
            if (root != null) root.recycle();
        }
    }

    /** Nomi con cui Android mostra il launcher (etichetta dell'app e della schermata home). */
    private java.util.List<String> ourLabels() {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            android.content.pm.PackageManager pm = getPackageManager();
            String app = String.valueOf(pm.getApplicationLabel(getApplicationInfo()));
            if (!app.isEmpty()) out.add(app);
            String act = String.valueOf(pm.getActivityInfo(HomeDefault.ours(this), 0).loadLabel(pm));
            if (!act.isEmpty() && !out.contains(act)) out.add(act);
        } catch (Throwable ignored) {
        }
        return out;
    }

    // ---- 1.0.8 (punto 1): finestra "Sempre / Solo questa volta" -------------------------------------------------
    //
    // Se la domanda della home compare lo stesso (ResolverActivity del pacchetto android con il launcher tra le
    // scelte), si rimette la nostra home predefinita, si chiude la finestra e si preme Home: torna il launcher.
    private long resolverAt;

    private void onResolver(AccessibilityEvent e) {
        CharSequence cls = e.getClassName();
        if (cls == null || !cls.toString().contains("ResolverActivity")) return;
        long now = SystemClock.uptimeMillis();
        if (now - resolverAt < 5000) return;
        if (!HomeMode.active(this)) return;
        if (HomeDefault.leaveAlone(this)) {   // 2.0.0: più launcher installati, sceglie l'utente
            resolverAt = now;
            Diag.put("home.scelta", "domanda della home lasciata all'utente");
            return;
        }
        boolean ours = false;
        android.view.accessibility.AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root != null) for (String label : ourLabels()) {
                java.util.List<android.view.accessibility.AccessibilityNodeInfo> hit = root.findAccessibilityNodeInfosByText(label);
                if (hit != null && !hit.isEmpty()) ours = true;
                if (hit != null) for (android.view.accessibility.AccessibilityNodeInfo n : hit) n.recycle();
            }
        } catch (Throwable ignored) {
        } finally {
            if (root != null) root.recycle();
        }
        if (!ours) return;   // un'altra scelta ("Apri con…"): non è la home, non si tocca
        resolverAt = now;
        String cause = HomeDefault.lastCause();
        new Thread(() -> {
            HomeDefault.ensure(this, "finestra di scelta della home");
            h.post(() -> {
                boolean back = performGlobalAction(GLOBAL_ACTION_BACK);
                h.postDelayed(() -> {
                    boolean home = performGlobalAction(GLOBAL_ACTION_HOME);
                    Diag.put("home.scelta", "comparsa la domanda della home · causa: " + cause
                            + " · scelta rimessa, finestra " + (back ? "chiusa" : "non chiusa") + ", Home " + (home ? "premuto" : "non riuscito"));
                }, 300);
            });
        }, "mg4-home").start();
    }

    // ---- 1.0.8 (punto 1): app installate o aggiornate → home predefinita riconfermata subito ----------------------
    private boolean packagesRegistered;
    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction() == null ? "" : i.getAction();
            Context app = c.getApplicationContext();
            String pkg = i.getData() == null ? "" : String.valueOf(i.getData().getSchemeSpecificPart());
            // 1.0.9: telecamera originale riaccesa se un'app (MG4 360) tolta o cambiata l'aveva spenta
            boolean removed = Intent.ACTION_PACKAGE_REMOVED.equals(a) && !i.getBooleanExtra(Intent.EXTRA_REPLACING, false);
            if (removed || Intent.ACTION_PACKAGE_CHANGED.equals(a) && (OrigCamera.PKG.equals(pkg) || pkg.startsWith("com.mg4.")))
                OrigCamera.ensureAsync(app, removed ? "app disinstallata (" + pkg + ")" : "app cambiata (" + pkg + ")");
            if (Intent.ACTION_PACKAGE_REMOVED.equals(a)) return;
            String what = Intent.ACTION_PACKAGE_ADDED.equals(a) ? "app installata"
                    : Intent.ACTION_PACKAGE_REPLACED.equals(a) ? "app aggiornata" : "app cambiata";
            HomeDefault.noteCause(what);
            new Thread(() -> HomeDefault.ensure(app, what), "mg4-home").start();
        }
    };

    // ---- tasto Home del dock di sistema (0.9.9... 1.0.0, punto 1) -------------------------------
    //
    // Verificato nella SystemUI SWI68 (com.android.systemui.saicmotor.dock.DockBar.bindHomeButton): la casetta
    // del dock di sistema (visibile sopra qualunque app, anche dentro le impostazioni dell'auto) lancia un Intent
    // con il componente esplicito com.saicmotor.hmi.launcher/.ui.MainActivity, cioè la home MG - non chiede "qual è
    // la home predefinita". Con l'avvio sicuro quella home è disattivata, quindi il tocco non fa nulla. Non si può
    // correggere la SystemUI (app di sistema), quindi si riconosce il tocco (testo della voce "Home" del dock,
    // preso dalle risorse della SystemUI così vale in ogni lingua dell'auto) e, se dopo un attimo il launcher non è
    // ancora comparso, si preme Home da soli con il servizio di accessibilità.
    private static final String SYSTEMUI_PKG = "com.android.systemui";
    private String dockHomeLabel;
    private boolean dockHomeLabelTried;

    private String dockHomeLabel() {
        if (dockHomeLabelTried) return dockHomeLabel;
        dockHomeLabelTried = true;
        try {
            android.content.res.Resources r = getPackageManager().getResourcesForApplication(SYSTEMUI_PKG);
            int id = r.getIdentifier("dock_home_name", "string", SYSTEMUI_PKG);
            if (id != 0) dockHomeLabel = r.getString(id);
        } catch (Throwable ignored) {
        }
        return dockHomeLabel;
    }

    private void onSystemUiClick(AccessibilityEvent e) {
        if (!started || !StartGuard.a11yConnected) return;
        if (!SYSTEMUI_PKG.equals(e.getPackageName().toString())) return;
        Studio.sysUiClick();   // 1.3.7: per sapere se il pannello clima è sceso dopo un tocco
        HvacAutoClose.userOpened("tocco sulla barra della SystemUI");   // 1.3.8
        String label = dockHomeLabel();
        if (label == null || e.getText() == null || e.getText().isEmpty() || !label.contentEquals(e.getText().get(0))) return;
        RetroReturn.userPressedHome("casetta del dock");
        if (getPackageName().equals(StartGuard.topPackage(this))) return;   // siamo già davanti, niente da fare
        h.postDelayed(() -> {
            if (getPackageName().equals(StartGuard.topPackage(this))) return;
            boolean ok = performGlobalAction(GLOBAL_ACTION_HOME);
            Diag.put("home.tastoTouch", "casetta del dock toccata, l'avvio diretto alla home MG non è arrivato · Home "
                    + (ok ? "premuto" : "non riuscito"));
        }, 400);
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        StartGuard.a11yConnected = false;
        h.removeCallbacksAndMessages(null);
        if (started) {
            try {
                unregisterReceiver(screenOn);
            } catch (Throwable ignored) {
            }
        }
        if (packagesRegistered) {
            try {
                unregisterReceiver(packages);
            } catch (Throwable ignored) {
            }
        }
        if (unlockRegistered) {
            try {
                unregisterReceiver(unlock);
            } catch (Throwable ignored) {
            }
        }
        super.onDestroy();
    }
}
