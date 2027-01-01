// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Impostazioni del launcher. */
public final class Prefs {
    public static final String[] CAR_COLORS = {
            "Arctic White", "Black Pearl", "Camden Grey", "Cosmic Silver",
            "Ealing Green", "Piccadilly Blue", "Dynamic Red", "Volcano Orange"};
    public static final int[] CAR_COLOR_VALUES = {
            0xFFE8E9E6, 0xFF202227, 0xFF5D6166, 0xFFA9ADB2,
            0xFF4C6A5A, 0xFF2E5597, 0xFFA5161E, 0xFFE1621F};
    /** Cerchi: nomi e immagini per le anteprime delle impostazioni (1.4.4: sulla home il cerchio è già nel render). */
    public static final int[] WHEEL_NAMES = {com.mg4.launcher.R.string.wheel_16, com.mg4.launcher.R.string.wheel_17,
            com.mg4.launcher.R.string.wheel_18_lux, com.mg4.launcher.R.string.wheel_18_xpower};
    public static final int[] WHEEL_RES = {com.mg4.launcher.R.drawable.rim_nero16, com.mg4.launcher.R.drawable.rim_aero17,
            com.mg4.launcher.R.drawable.rim_luxury18, com.mg4.launcher.R.drawable.rim_xpower18};
    /** Cerchio di serie (Aero 17"). */
    public static final int WHEEL_PHOTO = 1;
    public static final String THEME_AUTO = "auto", THEME_NIGHT = "notte", THEME_DAY = "giorno";

    private final SharedPreferences sp;
    private final Context ctx;

    public Prefs(Context c) {
        sp = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
        ctx = c.getApplicationContext() != null ? c.getApplicationContext() : c;
    }

    public int carColorIndex() {
        return Math.max(0, Math.min(CAR_COLORS.length - 1, sp.getInt("carColor", 5)));
    }

    public void setCarColorIndex(int i) {
        sp.edit().putInt("carColor", i).apply();
    }

    public int wheelIndex() {
        return Math.max(0, Math.min(WHEEL_RES.length - 1, sp.getInt("cerchi", WHEEL_PHOTO)));
    }

    public void setWheelIndex(int i) {
        sp.edit().putInt("cerchi", i).apply();
    }

    public boolean blackRoof() {
        return sp.getBoolean("blackRoof", true);
    }

    public void setBlackRoof(boolean b) {
        sp.edit().putBoolean("blackRoof", b).apply();
    }

    public String themeMode() {
        return sp.getString("theme", THEME_AUTO);
    }

    public void setThemeMode(String m) {
        sp.edit().putString("theme", m).apply();
    }

    // 1.1.0: la scelta "solo fari" del tema automatico (1.0.6, chiave temaAutoFonte) non c'è più: decide il sole.

    // --- app installate nascoste dalla griglia ---

    public Set<String> hiddenApps() {
        return new HashSet<>(sp.getStringSet("hiddenApps", new HashSet<>()));
    }

    public void setAppHidden(String key, boolean hide) {
        Set<String> s = hiddenApps();
        if (hide) s.add(key);
        else s.remove(key);
        sp.edit().putStringSet("hiddenApps", s).apply();
    }

    // --- aggiornamenti da GitHub ---
    public static final String DEFAULT_REPO = "ernestomicco2026-cell/Mg4-Launcher-SWI68";
    /** Nomi precedenti del repository (rinominato): si passa da soli al nuovo. */
    private static final String[] OLD_REPOS = {"ernestomicco2026-cell/mg4-launcher", "ernestomicco2026-cell/Mg4-Launcher-SW168"};

    public String updateRepo() {
        String r = sp.getString("ghRepo", DEFAULT_REPO);
        for (String old : OLD_REPOS) {
            if (old.equalsIgnoreCase(r)) {
                sp.edit().putString("ghRepo", DEFAULT_REPO).apply();
                return DEFAULT_REPO;
            }
        }
        return r;
    }

    public void setUpdateRepo(String r) {
        sp.edit().putString("ghRepo", r == null || r.trim().isEmpty() ? DEFAULT_REPO : r.trim()).apply();
    }

    /** Token GitHub di sola lettura: serve perché il repository è privato. */
    public String githubToken() {
        return sp.getString("ghToken", "");
    }

    public void setGithubToken(String tok) {
        sp.edit().putString("ghToken", tok == null ? "" : tok.trim()).apply();
    }

    // --- navigatore predefinito: "auto" (telefono se collegato, altrimenti MG), "mg", "phone" o nome pacchetto ---
    public static final String NAV_AUTO = "auto", NAV_MG = "mg", NAV_PHONE = "phone";

    public String navApp() {
        // 1.0.4 (issue #27): predefinita la navigazione MG
        return sp.getString("navApp", NAV_MG);
    }

    public void setNavApp(String v) {
        sp.edit().putString("navApp", v).apply();
    }

    // --- lingua: "auto" (lingua di sistema) o codice (it, en, es, de, pt, fr, tr) ---
    public String language() {
        return sp.getString("language", com.mg4.launcher.L.AUTO);
    }

    public void setLanguage(String code) {
        sp.edit().putString("language", code).apply();
    }

    // --- visualizzazione ---
    public boolean socDecimals() {
        return sp.getBoolean("socDecimals", false);
    }

    public void setSocDecimals(boolean b) {
        sp.edit().putBoolean("socDecimals", b).apply();
    }

    /** 0.9: percentuale della batteria in grande e autonomia accanto alla barra (km e % invertiti). */
    /** 1.0.7: cosa mostrare accanto alla batteria: "batteria" (di serie), "consumo" (istantaneo) o "entrambi". */
    public static final String BESIDE_BATTERY = "batteria", BESIDE_POWER = "consumo", BESIDE_BOTH = "entrambi";

    /** 1.0.8 (issue #45): frecce della temperatura colorate (caldo/freddo), accese di serie. */
    public boolean tempArrowsColored() {
        return sp.getBoolean("frecceColorate", true);
    }

    public void setTempArrowsColored(boolean b) {
        sp.edit().putBoolean("frecceColorate", b).apply();
    }

    public String besideBattery() {
        String v = sp.getString("accantoBatteria", BESIDE_BATTERY);
        return BESIDE_POWER.equals(v) || BESIDE_BOTH.equals(v) ? v : BESIDE_BATTERY;
    }

    public void setBesideBattery(String v) {
        sp.edit().putString("accantoBatteria", v).apply();
    }

    /** 2.0.3 (punto 5B, PR #86 di rocchellid): grafico dei consumi. Spento di serie. */
    // 2.0.3: i valori 1 e 2 restano quelli della prima build di prova (nessuna scelta persa); 3 = scheda «Consumi»
    public static final int CHART_OFF = 0, CHART_CAR = 1, CHART_MEDIA = 2, CHART_TAB = 3;

    public int consumptionChart() {
        int v = sp.getInt("graficoConsumi", CHART_OFF);
        return v == CHART_CAR || v == CHART_MEDIA || v == CHART_TAB ? v : CHART_OFF;
    }

    /** Grafico: tutto il viaggio invece degli ultimi 10 minuti. */
    public boolean chartTrip() {
        return sp.getBoolean("graficoViaggio", false);
    }

    public void setChartTrip(boolean v) {
        sp.edit().putBoolean("graficoViaggio", v).apply();
    }

    /** Grafico nel riquadro dell'auto nascosto dal pannellino (la raccolta dei dati continua). */
    public boolean chartHidden() {
        return sp.getBoolean("graficoNascosto", false);
    }

    public void setChartHidden(boolean v) {
        sp.edit().putBoolean("graficoNascosto", v).apply();
    }

    public void setConsumptionChart(int v) {
        sp.edit().putInt("graficoConsumi", v).apply();
    }

    /**
     * 2.0.3 (punto 7, issue SWI69 #25): musica nella barra in basso: «Sempre» (di serie, come prima) oppure «Solo se non è
     * già nella home» (il mini player sparisce quando il pannello Media della home la mostra già).
     */
    public boolean barMusicAlways() {
        return !"fuoriHome".equals(sp.getString("musicaBarra", "sempre"));
    }

    public void setBarMusicAlways(boolean always) {
        sp.edit().putString("musicaBarra", always ? "sempre" : "fuoriHome").apply();
    }

    public boolean socBig() {
        return sp.getBoolean("socBig", false);
    }

    public void setSocBig(boolean b) {
        sp.edit().putBoolean("socBig", b).apply();
    }

    /** 1.3.5 (issue SWI69 #10): luci e gomme sulla figura dell'auto, spenta di serie. */
    public boolean carFigure() {
        return sp.getBoolean("figuraLuciGomme", false);
    }

    public void setCarFigure(boolean b) {
        sp.edit().putBoolean("figuraLuciGomme", b).apply();
    }

    public boolean showTpms() {
        return sp.getBoolean("showTpms", true);
    }

    public void setShowTpms(boolean b) {
        sp.edit().putBoolean("showTpms", b).apply();
    }

    /** 1.4.0 (punto 4): temperatura delle gomme sotto la pressione nella home. SPENTA di serie, anche per chi aggiorna
     * (chiave nuova). Non riguarda la figura dell'auto, che ha il suo interruttore. */
    public boolean tyreTemp() {
        return sp.getBoolean("temperaturaGommeHome", false);
    }

    public void setTyreTemp(boolean b) {
        sp.edit().putBoolean("temperaturaGommeHome", b).apply();
    }

    /** Popup discreto quando su GitHub c'è una versione nuova. */
    public boolean updatePopup() {
        return sp.getBoolean("updatePopup", true);
    }

    /** Ultima versione per cui è stato premuto "Più tardi": per quella il popup non ricompare. */
    public String dismissedUpdate() {
        return sp.getString("dismissedUpdate", "");
    }

    public void setDismissedUpdate(String tag) {
        sp.edit().putString("dismissedUpdate", tag == null ? "" : tag).apply();
    }

    /** Dimensione dei comandi: 0 Normale, 1 Grande, 2 Molto grande. */
    public static final float[] UI_SCALES = {1f, 1.15f, 1.3f};

    public int uiScale() {
        return Math.max(0, Math.min(2, sp.getInt("dimensioneComandi", 0)));
    }

    public void setUiScale(int i) {
        sp.edit().putInt("dimensioneComandi", i).apply();
    }

    /** Dimensione della schermata App (icone e testo): 0 Normale, 1 Grande, 2 Molto grande (1.x). */
    public static final float[] APPS_SCALES = {1f, 1.25f, 1.5f};

    public int appsScale() {
        return Math.max(0, Math.min(2, sp.getInt("dimensioneApp", 0)));
    }

    public void setAppsScale(int i) {
        sp.edit().putInt("dimensioneApp", i).apply();
    }

    public float appsScaleFactor() {
        return APPS_SCALES[appsScale()];
    }

    public float uiScaleFactor() {
        return UI_SCALES[uiScale()];
    }

    /** Posizione di guida: "auto" (come l'auto), "left", "right". */
    public static final String DRIVE_AUTO = "auto", DRIVE_LEFT = "left", DRIVE_RIGHT = "right";

    public String driveSide() {
        String v = sp.getString("posizioneGuida", DRIVE_AUTO);
        return DRIVE_LEFT.equals(v) || DRIVE_RIGHT.equals(v) ? v : DRIVE_AUTO;
    }

    public void setDriveSide(String v) {
        sp.edit().putString("posizioneGuida", v).apply();
    }

    /** Temperatura interna sotto quella esterna (spenta di default: molte auto non la forniscono). */
    public boolean showInsideTemp() {
        return sp.getBoolean("showInsideTemp", false);
    }

    public void setShowInsideTemp(boolean b) {
        sp.edit().putBoolean("showInsideTemp", b).apply();
    }

    /** True se l'auto non fornisce la temperatura interna (l'opzione allora si nasconde). */
    public boolean insideTempMissing() {
        return sp.getBoolean("tempInternaAssente", false);
    }

    /**
     * 1.0.3: temperatura interna Automatico (solo se l'auto la fornisce) / Mostra (anche "--") / Nascondi.
     * Chi aveva acceso l'interruttore della 1.0.2 passa ad Automatico, chi non l'aveva toccato resta con Nascondi.
     */
    public String insideTempMode() {
        String v = sp.getString("tempInternaModo", null);
        // 1.1.0: "Mostra" (anche "--") non c'è più: senza un valore valido la temperatura interna non si mostra
        if (LIMIT_SHOW.equals(v)) return LIMIT_AUTO;
        if (LIMIT_AUTO.equals(v) || LIMIT_HIDE.equals(v)) return v;
        return sp.getBoolean("showInsideTemp", false) ? LIMIT_AUTO : LIMIT_HIDE;
    }

    public void setInsideTempMode(String v) {
        sp.edit().putString("tempInternaModo", v).apply();
    }

    // --- novità 0.8.0 ---

    /** Data tra l'autonomia e l'ora (spenta di default). */
    /** 1.3.0 (punto 4): icona e parola del meteo accanto alla temperatura esterna (Sì di serie). */
    public boolean weather() {
        return sp.getBoolean("meteoTemperatura", true);
    }

    public void setWeather(boolean b) {
        sp.edit().putBoolean("meteoTemperatura", b).apply();
    }

    public boolean showDate() {
        return sp.getBoolean("mostraData", false);
    }

    public void setShowDate(boolean b) {
        sp.edit().putBoolean("mostraData", b).apply();
    }

    /** Unità della pressione pneumatici: "auto" (come il quadro), "bar", "kpa", "psi". */
    public static final String TYRE_AUTO = "auto", TYRE_BAR = "bar", TYRE_KPA = "kpa", TYRE_PSI = "psi";

    public String tyreUnit() {
        String v = sp.getString("unitaPressione", TYRE_AUTO);
        return TYRE_BAR.equals(v) || TYRE_KPA.equals(v) || TYRE_PSI.equals(v) ? v : TYRE_AUTO;
    }

    public void setTyreUnit(String v) {
        sp.edit().putString("unitaPressione", v).apply();
    }

    /** Pulsanti di ricarica sotto l'auto (spenti di default: lo spazio va all'auto). */
    public boolean chargeButtons() {
        return sp.getBoolean("pulsantiRicarica", false);
    }

    public void setChargeButtons(boolean b) {
        sp.edit().putBoolean("pulsantiRicarica", b).apply();
    }

    /**
     * 1.0.6 (issue #37): quali pulsanti mostrare nella barra di ricarica (al massimo 5, nell'ordine scelto).
     * Predefiniti = quelli di prima: limite, corrente, avvia/ferma (o V2L), programmata, sblocca presa.
     */
    public static final String CB_LIMIT = "limite", CB_CURRENT = "corrente", CB_START = "avvia", CB_RESERVE = "programmata",
            CB_UNLOCK = "presa", CB_HEAT = "riscaldamento";
    public static final String[] CB_ALL = {CB_LIMIT, CB_CURRENT, CB_START, CB_RESERVE, CB_UNLOCK, CB_HEAT};
    public static final int CB_MAX = 5;

    public java.util.List<String> chargeBar() {
        java.util.List<String> out = new java.util.ArrayList<>();
        String v = sp.getString("barraRicarica", null);
        if (v == null) {
            for (int i = 0; i < CB_MAX; i++) out.add(CB_ALL[i]);
            return out;
        }
        for (String p : v.split(",")) {
            p = p.trim();
            if (java.util.Arrays.asList(CB_ALL).contains(p) && !out.contains(p) && out.size() < CB_MAX) out.add(p);
        }
        return out;
    }

    public void setChargeBar(java.util.List<String> ids) {
        sp.edit().putString("barraRicarica", android.text.TextUtils.join(",", ids)).apply();
    }

    /**
     * 1.3.0 (punto 3): riquadri della tendina dall'alto, al massimo 8, nell'ordine scelto (Gesti → Tendina). Di serie i
     * primi 8; "luminosità automatica" si può aggiungere al posto di un altro. Quelli che l'auto non permette non
     * compaiono comunque.
     */
    public static final String TP_WIFI = "wifi", TP_BT = "bluetooth", TP_DATA = "dati", TP_HOTSPOT = "hotspot", TP_NIGHT = "notte",
            TP_GESTURE = "gesto", TP_NAVVOICE = "voceNav", TP_SCREEN = "schermo", TP_AUTOBRIGHT = "luminositaAuto";
    public static final String[] TP_ALL = {TP_WIFI, TP_BT, TP_DATA, TP_HOTSPOT, TP_NIGHT, TP_GESTURE, TP_NAVVOICE, TP_SCREEN, TP_AUTOBRIGHT};
    public static final int TP_MAX = 8;

    public java.util.List<String> panelTiles() {
        return idList("tendinaRiquadri", TP_ALL, TP_MAX, TP_MAX);
    }

    public void setPanelTiles(java.util.List<String> ids) {
        sp.edit().putString("tendinaRiquadri", android.text.TextUtils.join(",", ids)).apply();
    }

    /**
     * 1.3.0 (punto 6, issue #37): voci del gruppo Guida (caselle e righe), con l'ordine scelto. Di serie tutte, nell'ordine
     * di prima. Le voci che l'auto non ha non compaiono comunque.
     */
    public static final String GD_LKA = "lka", GD_OPD = "opd", GD_ACC = "acc", GD_HEAT = "riscaldamento", GD_PROFILES = "profili",
            GD_MODE = "modalita", GD_REGEN = "recupero", GD_PEDAL = "pedale";
    /** 2.0.2 (punto 6): abbaglianti automatici e riconoscimento cartelli, dopo LKA, ACC e riscaldamento della batteria. */
    public static final String GD_BEAM = "abbaglianti", GD_SIGNS = "cartelli";
    public static final String[] GD_ALL = {GD_LKA, GD_OPD, GD_ACC, GD_HEAT, GD_BEAM, GD_SIGNS, GD_PROFILES, GD_MODE, GD_REGEN, GD_PEDAL};

    /**
     * 2.0.2 (aggiunta, issue SWI69 #21): «Un solo player quando il grande è occupato». Spenta di serie: quando il pannello
     * grande mostra una mappa (CarPlay / Android Auto / MG4 Link), la striscia della musica sotto la mappa non compare e la
     * musica resta solo nella barra in basso.
     */
    public boolean onePlayer() {
        return sp.getBoolean("playerUnico", false);
    }

    public void setOnePlayer(boolean on) {
        sp.edit().putBoolean("playerUnico", on).apply();
    }

    public java.util.List<String> guidaItems() {
        java.util.List<String> l = idList("guidaVoci", GD_ALL, GD_ALL.length, GD_ALL.length);
        // 2.0.2: chi ha già un elenco salvato riceve una volta i due tasti nuovi, subito dopo gli altri tasti
        if (sp.contains("guidaVoci") && !sp.getBoolean("guidaNuovi202", false)) {
            l = GuidaChoice.addNew(l, new String[]{GD_BEAM, GD_SIGNS});
            sp.edit().putString("guidaVoci", android.text.TextUtils.join(",", l)).putBoolean("guidaNuovi202", true).apply();
        }
        return l;
    }

    public void setGuidaItems(java.util.List<String> ids) {
        // 2.0.2: una scelta salvata dall'utente vale così com'è: i tasti nuovi non si riaggiungono più
        sp.edit().putString("guidaVoci", android.text.TextUtils.join(",", ids)).putBoolean("guidaNuovi202", true).apply();
    }

    /** Elenco di id salvato come "a,b,c" (solo id noti, senza doppioni); se manca, i primi defaultN di all. */
    private java.util.List<String> idList(String key, String[] all, int defaultN, int max) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String v = sp.getString(key, null);
        if (v == null) {
            for (int i = 0; i < Math.min(defaultN, all.length); i++) out.add(all[i]);
            return out;
        }
        for (String p : v.split(",")) {
            p = p.trim();
            if (java.util.Arrays.asList(all).contains(p) && !out.contains(p) && out.size() < max) out.add(p);
        }
        return out;
    }

    /** Pulsante retronebbia nella barra (acceso di default; si spegne se l'auto ha già il tasto fisico). */
    /** 1.0.5 (issue SWI132 #4): riquadro auto nel pannello sinistro (predefinito: mostrato). */
    public boolean carPanel() {
        return sp.getBoolean("riquadroAuto", true);
    }

    public void setCarPanel(boolean b) {
        sp.edit().putBoolean("riquadroAuto", b).apply();
    }

    /** 1.2.2 (PR #56): telecamera laterale di MG4 360 nel riquadro auto mentre si mette la freccia.
     * Spenta di default: dipende dall'app MG4 360 con il ponte PreviewTile, quindi va attivata
     * solo quando quell'app è installata (richiesta del maintainer). */
    public boolean indCam() {
        return sp.getBoolean("indicatoreCamera", false);
    }

    public void setIndCam(boolean b) {
        sp.edit().putBoolean("indicatoreCamera", b).apply();
    }

    /** 1.3.4: fonte dell'anteprima delle frecce quando ci sono tutte e due le app 360. */
    public static final String IND_AUTO = "auto", IND_VISTA = "vista", IND_OTHER = "altra";

    public String indSource() {
        return sp.getString("indicatoreFonte", IND_AUTO);
    }

    public void setIndSource(String v) {
        sp.edit().putString("indicatoreFonte", v).apply();
    }

    public static final String SIDE_CLOCK = "orologio", SIDE_MAP = "mappa", SIDE_MEDIA = "media", SIDE_PHONE = "telefono";

    /** 1.0.5: cosa mostrare al posto dell'auto quando il riquadro auto è nascosto. */
    public String sideWidget() {
        return sp.getString("widgetSinistra", SIDE_CLOCK);
    }

    public void setSideWidget(String s) {
        sp.edit().putString("widgetSinistra", s).apply();
    }

    /** 1.0.6 (issue SWI69 #2): "Scorri in su per tornare" sopra le altre app. 1.3.8: acceso di serie. */
    public boolean swipeBack() {
        return sp.getBoolean("scorriPerTornare", true);
    }

    /** 1.3.8 (punto 3): i quattro gesti accesi di serie, una volta per tutti (anche per chi li aveva spenti). */
    static final String GESTURES_ONCE = "gestiSerie138";

    /**
     * 1.3.8 (punto 3): accende UNA volta bordo basso, bordo basso sopra AA/CarPlay, tendina dall'alto e menu rapido, e
     * salva il segno: dopo si rispetta la scelta dell'utente. true = accesi adesso (per la riga nelle novità e il log).
     */
    public synchronized boolean gesturesOnOnce() {
        if (sp.getBoolean(GESTURES_ONCE, false)) return false;
        sp.edit().putBoolean("scorriPerTornare", true).putBoolean("gestoSopraProiezione", true).putBoolean("tendinaDallAlto", true)
                .putBoolean("menuRapido", true).putBoolean(GESTURES_ONCE, true).commit();
        return true;
    }

    public boolean gesturesOnceDone() {
        return sp.getBoolean(GESTURES_ONCE, false);
    }

    public void setSwipeBack(boolean b) {
        sp.edit().putBoolean("scorriPerTornare", b).apply();
    }

    // ---- 1.0.8 (punti 5 e 7): gesti dal bordo -------------------------------------------------------------------
    /** App da riportare davanti con la zona destra del bordo basso ("" = il launcher). */
    public String gestureApp() {
        return sp.getString("gestoAppDestra", "");
    }

    public void setGestureApp(String pkg) {
        sp.edit().putString("gestoAppDestra", pkg == null ? "" : pkg).apply();
    }

    /** 1.2.0 (punto 9): "Apertura…" dopo lo scorrimento a destra, finché la finestra arriva davanti (predefinito: sì). */
    public boolean gestureOpening() {
        return sp.getBoolean("gestoApertura", true);
    }

    public void setGestureOpening(boolean b) {
        sp.edit().putBoolean("gestoApertura", b).apply();
    }

    /** Gesto del bordo basso anche sopra Android Auto / CarPlay. 1.3.8: acceso di serie. */
    public boolean gestureOverProjection() {
        return sp.getBoolean("gestoSopraProiezione", true);
    }

    public void setGestureOverProjection(boolean b) {
        sp.edit().putBoolean("gestoSopraProiezione", b).apply();
    }

    /** Pulsante Indietro galleggiante (predefinito: spento) e sua posizione (-1 = di serie). */
    public boolean floatingBack() {
        return sp.getBoolean("indietroGalleggiante", false);
    }

    public void setFloatingBack(boolean b) {
        sp.edit().putBoolean("indietroGalleggiante", b).apply();
    }

    public int floatingBackX() {
        return sp.getInt("indietroX", -1);
    }

    public int floatingBackY() {
        return sp.getInt("indietroY", -1);
    }

    public void setFloatingBackPos(int x, int y) {
        sp.edit().putInt("indietroX", x).putInt("indietroY", y).apply();
    }

    /** Menu rapido dal bordo sinistro. 1.3.8: acceso di serie. */
    public boolean quickMenu() {
        return sp.getBoolean("menuRapido", true);
    }

    public void setQuickMenu(boolean b) {
        sp.edit().putBoolean("menuRapido", b).apply();
    }

    /** 1.0.6 (issue #42): tendina dall'alto a schermo intero. 1.3.8: accesa di serie. */
    public boolean topSwipe() {
        return sp.getBoolean("tendinaDallAlto", true);
    }

    public void setTopSwipe(boolean b) {
        sp.edit().putBoolean("tendinaDallAlto", b).apply();
    }

    // ---- suoni del launcher (1.4.4) ----------------------------------------------------------------------------
    /** Stile del click dei comandi: "off" (di serie, decisione di Ernesto per la 1.4.4) oppure "modern". */
    public static final String CLICK_OFF = "off", CLICK_MODERN = "modern";

    public String clickStyle() {
        String v = sp.getString("suonoClick", CLICK_OFF);
        return CLICK_MODERN.equals(v) ? CLICK_MODERN : CLICK_OFF;
    }

    public void setClickStyle(String v) {
        sp.edit().putString("suonoClick", CLICK_OFF.equals(v) ? CLICK_OFF : CLICK_MODERN).apply();
    }

    /** Jingle di blocco/sblocco: "off" (di serie), "christmas" oppure "modern". */
    public static final String JINGLE_OFF = "off", JINGLE_CHRISTMAS = "christmas", JINGLE_MODERN = "modern";

    public String jingleStyle() {
        String v = sp.getString("suonoJingle", JINGLE_OFF);
        return JINGLE_CHRISTMAS.equals(v) || JINGLE_MODERN.equals(v) ? v : JINGLE_OFF;
    }

    public void setJingleStyle(String v) {
        sp.edit().putString("suonoJingle", JINGLE_CHRISTMAS.equals(v) || JINGLE_MODERN.equals(v) ? v : JINGLE_OFF).apply();
    }

    /**
     * 1.4.2 (punto 4): «Temi delle feste»: automatico (di serie) o spento. Aggiornamento dalla 1.4.1 («Tema delle feste»
     * automatico/acceso/spento): spento → spento, acceso e automatico → automatico (FestiveCalendar.migrate).
     */
    public String holidayTheme() {
        String v = sp.getString("temiFeste", null);
        if (v == null) {
            String old = sp.getString("temaFeste", null);
            v = FestiveCalendar.migrate(old);
            sp.edit().putString("temiFeste", v).apply();
        }
        return FestiveCalendar.OFF.equals(v) ? FestiveCalendar.OFF : FestiveCalendar.AUTO;
    }

    public void setHolidayTheme(String v) {
        sp.edit().putString("temiFeste", FestiveCalendar.OFF.equals(v) ? FestiveCalendar.OFF : FestiveCalendar.AUTO).apply();
    }

    /** 1.4.2 (punto 4): interruttore di un tema (FestiveCalendar.*), acceso di serie. */
    public boolean holidayOn(int theme) {
        return sp.getBoolean("temaFeste_" + FestiveCalendar.KEY[theme], true);
    }

    public void setHolidayOn(int theme, boolean on) {
        sp.edit().putBoolean("temaFeste_" + FestiveCalendar.KEY[theme], on).apply();
    }

    /** «Animazione che scende» (1.4.1: «Neve che scende», stessa chiave: spenta resta spenta), accesa di serie. */
    public boolean holidaySnow() {
        return sp.getBoolean("temaFesteNeve", true);
    }

    public void setHolidaySnow(boolean b) {
        sp.edit().putBoolean("temaFesteNeve", b).apply();
    }

    /** 1.4.1 (punto 3, SWI68 #65): «Scorrimento dall'alto al centro»: tendina (di serie) o clima. */
    public static final String TOP_CENTER_PANEL = "tendina", TOP_CENTER_CLIMA = "clima";

    public String topCenter() {
        String v = sp.getString("altoCentro", TOP_CENTER_PANEL);
        return TOP_CENTER_CLIMA.equals(v) ? TOP_CENTER_CLIMA : TOP_CENTER_PANEL;
    }

    public void setTopCenter(String v) {
        sp.edit().putString("altoCentro", TOP_CENTER_CLIMA.equals(v) ? TOP_CENTER_CLIMA : TOP_CENTER_PANEL).apply();
    }

    /** 1.3.9 (punto 1): «Nel riquadro mostra solo la mappa (senza la barra di CarPlay)», spenta di serie. */
    public boolean projBarCrop() {
        return sp.getBoolean("riquadroSenzaBarra", false);
    }

    public void setProjBarCrop(boolean b) {
        sp.edit().putBoolean("riquadroSenzaBarra", b).apply();
    }

    /** 1.3.8 (punto 4C): «Richiudi la tendina del clima quando scende da sola», sperimentale, spenta di serie. */
    public boolean hvacAutoClose() {
        return sp.getBoolean("tendinaClimaChiudi", false);
    }

    public void setHvacAutoClose(boolean b) {
        sp.edit().putBoolean("tendinaClimaChiudi", b).apply();
    }

    /** 1.3.4 (issue #57): «Nascondi sempre il dock di sistema», spenta di serie (vedi DockHide). */
    public boolean hideDock() {
        return sp.getBoolean("nascondiDock", false);
    }

    public void setHideDock(boolean b) {
        sp.edit().putBoolean("nascondiDock", b).commit();
    }

    /**
     * 1.1.0 (punto 6): "Android Auto nel riquadro mappe": Spento (di serie) / Launcher (schermo virtuale) / MG4Link (tile).
     * Una sola scelta, così le due fonti non sono mai attive insieme. Da una versione vecchia: la prova 1.0.8 accesa
     * diventa "Launcher", l'opzione "Android Auto map" della PR #52 accesa diventa "MG4Link".
     */
    public static final String AA_PANEL_OFF = "spento", AA_PANEL_LAUNCHER = "launcher", AA_PANEL_MG4LINK = "mg4link";

    /** 1.2.0 (issue #55): "Riprendi l'audio all'accensione" (Sì di serie). Letta anche da MediaClient ("riprendiAudio"). */
    public boolean resumeAudio() {
        return sp.getBoolean("riprendiAudio", true);
    }

    public void setResumeAudio(boolean b) {
        sp.edit().putBoolean("riprendiAudio", b).apply();
    }

    public String aaPanel() {
        // 1.4.4 (punto 4): con il riquadro del launcher nascosto (Features.PROJECTION_TILE) resta solo MG4 Link
        if (!com.mg4.launcher.Features.PROJECTION_TILE) return aaMg4Link() ? AA_PANEL_MG4LINK : AA_PANEL_OFF;
        String v = sp.getString("aaRiquadro", null);
        if (AA_PANEL_OFF.equals(v) || AA_PANEL_LAUNCHER.equals(v) || AA_PANEL_MG4LINK.equals(v)) return v;
        if (sp.getBoolean("mappaAa", false)) return AA_PANEL_MG4LINK;
        if (sp.getBoolean("provaAaFinestra", false)) return AA_PANEL_LAUNCHER;
        return AA_PANEL_OFF;
    }

    /**
     * 1.4.4 (punto 4): «Android Auto nel riquadro mappe (MG4 Link)» acceso/spento. Acceso di serie; uno spento scelto a
     * mano resta agli aggiornamenti. Le scelte vecchie si migrano una volta (AaTileLogic.migrate).
     */
    public boolean aaMg4Link() {
        String saved = sp.getString("aaMg4Link", null);
        if (saved != null) return AaTileLogic.ON.equals(saved);
        String old = sp.getString("aaRiquadro", null);
        boolean oldMap = sp.getBoolean("mappaAa", false), oldWin = sp.getBoolean("provaAaFinestra", false);
        if (old == null && !oldMap && !oldWin) return true;   // mai scelto: acceso di serie (senza chiedere al sistema)
        boolean installed = AaTile.available(ctx);
        String[] r = AaTileLogic.migrate(null, old, oldMap, oldWin, installed);
        if (!r[1].isEmpty()) {
            sp.edit().putString("aaMg4Link", r[1]).apply();
            com.mg4.launcher.svc.Diag.put("riquadro.aa", "aggiornamento 1.4.4: scelta vecchia «" + (old != null ? old : oldMap ? "mappaAa" : "provaAaFinestra")
                    + "» → MG4 Link " + r[1] + (installed ? "" : " (MG4 Link non installata)"));
        }
        return AaTileLogic.ON.equals(r[0]);
    }

    public void setAaMg4Link(boolean on) {
        sp.edit().putString("aaMg4Link", on ? AaTileLogic.ON : AaTileLogic.OFF).apply();
    }

    public void setAaPanel(String v) {
        sp.edit().putString("aaRiquadro", v).remove("mappaAa").remove("provaAaFinestra").apply();
    }

    /** 1.0.5 (sperimentale): navigatore in finestra nel pannello mappe (predefinito: spento = Indicazioni). */
    public boolean mapPanelWindow() {
        return sp.getBoolean("pannelloMappeFinestra", false);
    }

    public void setMapPanelWindow(boolean b) {
        sp.edit().putBoolean("pannelloMappeFinestra", b).apply();
    }

    /** 1.2.0 (issue SWI69 #2): tocco nel riquadro dell'app: true = comanda l'app (di serie), false = apre a tutto schermo. */
    public boolean pipTouchControl() {
        return sp.getBoolean("riquadroToccoComanda", true);
    }

    public void setPipTouchControl(boolean b) {
        sp.edit().putBoolean("riquadroToccoComanda", b).apply();
    }

    /** 1.1.0: mappa Android Auto di MG4Link (tile) scelta nel riquadro mappe (prima "Android Auto map", PR #52). */
    public boolean aaMap() {
        return AA_PANEL_MG4LINK.equals(aaPanel());
    }

    /**
     * 1.3.7 (punto 8C): al collegamento del telefono Android Auto / CarPlay va nel riquadro mappe invece che a tutto
     * schermo. SPENTA di serie (tutto schermo, come prima). Vale solo con il riquadro del launcher (aaWindow).
     */
    /**
     * 2.0.2 (aggiunta Q, PR #85 di rocchellid): al collegamento di Android Auto il pannello di destra passa alla mappa di
     * MG4 Link, una volta per collegamento. Spenta di serie; la voce si vede solo con MG4 Link installato.
     */
    public boolean aaConnectMap() {
        return sp.getBoolean("aaCollegamentoMappa", false);
    }

    public void setAaConnectMap(boolean b) {
        sp.edit().putBoolean("aaCollegamentoMappa", b).apply();
    }

    public boolean aaConnectTile() {
        return sp.getBoolean("aaCollegamentoRiquadro", false);
    }

    public void setAaConnectTile(boolean b) {
        sp.edit().putBoolean("aaCollegamentoRiquadro", b).apply();
    }

    /** 1.1.0: Android Auto / CarPlay nel riquadro dal launcher (schermo virtuale; prima la prova 1.0.8). */
    public boolean aaWindow() {
        return AA_PANEL_LAUNCHER.equals(aaPanel());
    }

    /** 1.0.5: Android ha rifiutato il navigatore in finestra su questa auto: l'opzione non compare più. */
    public boolean pipRefused(String pkg) {
        // 1.0.6: il rifiuto vale per l'app di navigazione provata (la 1.0.5 provava solo il navigatore MG)
        return sp.getBoolean("pipRifiutata", false) && NavWindow.NAV_PKG.equals(pkg) || sp.getBoolean("pipRifiutata:" + pkg, false);
    }

    public void setPipRefused(String pkg) {
        sp.edit().putBoolean("pipRifiutata:" + pkg, true).apply();
    }

    /** 1.0.5: pulsante "Spegni la vettura" nella barra in basso (predefinito: spento). */
    public boolean powerButton() {
        return sp.getBoolean("pulsanteSpegni", false);
    }

    public void setPowerButton(boolean b) {
        sp.edit().putBoolean("pulsanteSpegni", b).apply();
    }

    public boolean showRearFog() {
        return sp.getBoolean("mostraRetronebbia", true);
    }

    public void setShowRearFog(boolean b) {
        sp.edit().putBoolean("mostraRetronebbia", b).apply();
    }

    /** Barra in basso grande (150 px, pulsanti 120 px); senza mini player. */
    public boolean bigBar() {
        return sp.getBoolean("barraGrande", false);
    }

    public void setBigBar(boolean b) {
        sp.edit().putBoolean("barraGrande", b).apply();
    }

    /** 2.0.1 (punto 1d): margini ridotti intorno ai riquadri della home (spenti di serie). */
    public boolean reducedMargins() {
        return sp.getBoolean("marginiRidotti", false);
    }

    public void setReducedMargins(boolean b) {
        sp.edit().putBoolean("marginiRidotti", b).apply();
    }

    /** 0.8.2: A/C, AUTO e ricircolo in "Clima", sedili e volante in "Comfort" (un pulsante per gruppo). */
    public boolean groupedButtons() {
        return sp.getBoolean("pulsantiRaggruppati", true);
    }

    public void setGroupedButtons(boolean b) {
        sp.edit().putBoolean("pulsantiRaggruppati", b).apply();
    }

    /** 0.8.2: pulsanti LKA e OPD nella barra (se l'auto li ha). */
    public boolean showAssist() {
        return sp.getBoolean("mostraAssistenza", true);
    }

    public void setShowAssist(boolean b) {
        sp.edit().putBoolean("mostraAssistenza", b).apply();
    }

    /** Secondi dopo l'accensione per premere Home da soli: 0 = spento, 5/10/15/20/30. */
    public static final int[] AUTO_HOME_SECONDS = {0, 5, 10, 15, 20, 30};

    public int autoHomeSeconds() {
        return autoHomeSeconds(sp);
    }

    public static int autoHomeSeconds(SharedPreferences sp) {
        int v = sp.getInt("premiHomeSecondi", 0);
        for (int s : AUTO_HOME_SECONDS) if (s == v) return v;
        return 0;
    }

    public void setAutoHomeSeconds(int s) {
        sp.edit().putInt("premiHomeSecondi", s).apply();
    }

    // --- 1.0.0 ---

    /** Unità delle distanze: "auto" (come il quadro), "km", "mi". */
    public static final String DIST_AUTO = "auto", DIST_KM = "km", DIST_MI = "mi";

    public String distUnit() {
        String v = sp.getString("unitaDistanza", DIST_AUTO);
        return DIST_KM.equals(v) || DIST_MI.equals(v) ? v : DIST_AUTO;
    }

    public void setDistUnit(String v) {
        sp.edit().putString("unitaDistanza", v).apply();
    }

    /** Tasto 360 della barra: "" predefinito, "orig", "mg4", "app:<pacchetto>", "nascosto". */
    public static final String CAM_ORIGINAL = "orig", CAM_MG4 = "mg4", CAM_APP = "app:", CAM_HIDDEN = "nascosto";
    /** 1.3.7 (issue #62): "Automatica" = l'app 360 sostitutiva installata (MG4 Vista se più d'una), altrimenti l'originale. */
    public static final String CAM_AUTO = "auto";

    public String cam360() {
        return sp.getString("tasto360", "");
    }

    public void setCam360(String v) {
        sp.edit().putString("tasto360", v == null ? "" : v).apply();
    }

    // --- 1.4.2 (punto 1g): sicurezza della telecamera ---

    /** «Ripara la telecamera da sola»: acceso di serie; spento = solo controllo e log. */
    public boolean camGuard() {
        return sp.getBoolean("camSicurezza", true);
    }

    public void setCamGuard(boolean b) {
        sp.edit().putBoolean("camSicurezza", b).apply();
    }

    /** Quando il controllo ha scelto da solo «Originale» (ms, 0 = mai o scelta cambiata a mano dopo). */
    public long camGuardChosenAt() {
        return sp.getLong("camSicurezzaScelta", 0);
    }

    public void setCamGuardChosenAt(long ms) {
        sp.edit().putLong("camSicurezzaScelta", ms).apply();
    }

    /** Ultimo esito del controllo: problema (CameraGuardLogic.P_*) e se è stato riparato. */
    public void setCamGuardState(int problem, boolean fixed) {
        sp.edit().putInt("camSicurezzaProblema", problem).putBoolean("camSicurezzaRiparato", fixed).apply();
    }

    public int camGuardProblem() {
        return sp.getInt("camSicurezzaProblema", 0);
    }

    public boolean camGuardFixed() {
        return sp.getBoolean("camSicurezzaRiparato", false);
    }

    // --- 1.4.3 (punto 2): vale chi risponde davvero, niente battaglia con le app 360 ---

    /** Telecamera che ha risposto all'ultima R ("" = nessuna vista). */
    public String camLastResponder() {
        return sp.getString("camUltimaRisposta", "");
    }

    public void setCamLastResponder(String pkg) {
        sp.edit().putString("camUltimaRisposta", pkg == null ? "" : pkg).apply();
    }

    /** Il launcher ha riacceso l'originale (stato della battaglia). */
    public boolean camRelit() {
        return sp.getBoolean("camRiaccesaDaNoi", false);
    }

    /** App 360 che rispegne l'originale ("" = nessun blocco). */
    public String camBlockedBy() {
        return sp.getString("camBloccataDa", "");
    }

    public void setCamBattle(boolean relit, String blockedBy) {
        sp.edit().putBoolean("camRiaccesaDaNoi", relit).putString("camBloccataDa", blockedBy == null ? "" : blockedBy).apply();
    }

    /** Migrazione 1.4.3 della scelta fatta dal controllo per il difetto vecchio: fatta una volta. */
    public boolean camMigrated143() {
        return sp.getBoolean("camMigrazione143", false);
    }

    public void setCamMigrated143() {
        sp.edit().putBoolean("camMigrazione143", true).apply();
    }

    /** Ultime 5 riparazioni, la più recente per prima: righe "ms|codice|pacchetto". */
    public java.util.List<String[]> camRepairs() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String v = sp.getString("camSicurezzaRiparazioni", "");
        if (v.isEmpty()) return out;
        for (String line : v.split("\n")) {
            String[] f = line.split("\\|", -1);
            if (f.length == 3) out.add(f);
        }
        return out;
    }

    public void addCamRepair(int code, String pkg) {
        java.util.List<String[]> l = camRepairs();
        l.add(0, new String[]{String.valueOf(System.currentTimeMillis()), String.valueOf(code), pkg == null ? "" : pkg.replace("|", "").replace("\n", "")});
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size() && i < 5; i++) {
            if (i > 0) sb.append('\n');
            sb.append(l.get(i)[0]).append('|').append(l.get(i)[1]).append('|').append(l.get(i)[2]);
        }
        sp.edit().putString("camSicurezzaRiparazioni", sb.toString()).apply();
    }

    // --- 1.0.2 ---

    /** Dopo la retromarcia si riapre l'app che era davanti (CarPlay, Android Auto, navigatore...). Attivo di default. */
    public boolean retroReturn() {
        return sp.getBoolean("retroRitorno", true);
    }

    public void setRetroReturn(boolean b) {
        sp.edit().putBoolean("retroRitorno", b).apply();
    }

    /** Limite di ricarica: "auto" (solo se l'auto lo supporta), "mostra", "nascondi". */
    public static final String LIMIT_AUTO = "auto", LIMIT_SHOW = "mostra", LIMIT_HIDE = "nascondi";

    public String chargeLimitMode() {
        String v = sp.getString("limiteRicarica", LIMIT_AUTO);
        return LIMIT_SHOW.equals(v) || LIMIT_HIDE.equals(v) ? v : LIMIT_AUTO;
    }

    public void setChargeLimitMode(String v) {
        sp.edit().putString("limiteRicarica", v).apply();
    }

    // --- 1.0.3 ---

    /**
     * 1.0.4 (issue #28): sorgenti audio da mostrare. Si salvano quelle NASCOSTE (così le sorgenti nuove compaiono da
     * sole); predefinito: nessuna nascosta. CarPlay e Android Auto non si nascondono.
     */
    public boolean sourceShown(int src) {
        return !("," + sp.getString("sorgentiNascoste", "") + ",").contains("," + src + ",");
    }

    public void setSourceShown(int src, boolean shown) {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        for (String x : sp.getString("sorgentiNascoste", "").split(",")) if (!x.trim().isEmpty()) set.add(x.trim());
        if (shown) set.remove(String.valueOf(src));
        else set.add(String.valueOf(src));
        sp.edit().putString("sorgentiNascoste", android.text.TextUtils.join(",", set)).apply();
    }

    /** 1.0.4 (punto F): animazione di ricarica (predefinito: attiva). */
    public boolean chargeAnim() {
        return sp.getBoolean("animazioneRicarica", true);
    }

    public void setChargeAnim(boolean on) {
        sp.edit().putBoolean("animazioneRicarica", on).apply();
    }

    /** Ordine in alto nel riquadro destro: false = sorgenti poi Mappa/Media (attuale, predefinito), true = scambiato. */
    public boolean topSwapped() {
        return sp.getBoolean("ordineAltoScambiato", false);
    }

    public void setTopSwapped(boolean b) {
        sp.edit().putBoolean("ordineAltoScambiato", b).apply();
    }

    /** Riquadro in basso accanto al clima: "media" (come prima, predefinito), "telefono" (preferiti), "app" (scorciatoie). */
    public static final String TILE_MEDIA = "media", TILE_PHONE = "telefono", TILE_APPS = "app";
    public static final int TILE_MAX = 6;

    public String tileMode() {
        String v = sp.getString("riquadroBasso", TILE_MEDIA);
        return TILE_PHONE.equals(v) || TILE_APPS.equals(v) ? v : TILE_MEDIA;
    }

    public void setTileMode(String v) {
        sp.edit().putString("riquadroBasso", v).apply();
    }

    /** Preferiti telefono scelti dall'utente (nome, numero), al massimo 6. Restano solo sull'auto, mai nei log. */
    public java.util.List<String[]> tileContacts() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (String line : sp.getString("riquadroContatti", "").split("\n")) {
            int tab = line.indexOf('\t');
            if (tab <= 0 || tab == line.length() - 1) continue;
            out.add(new String[]{line.substring(0, tab), line.substring(tab + 1)});
            if (out.size() == TILE_MAX) break;
        }
        return out;
    }

    public void setTileContacts(java.util.List<String[]> list) {
        StringBuilder sb = new StringBuilder();
        for (String[] c : list) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(c[0].replace('\t', ' ').replace('\n', ' ')).append('\t').append(c[1]);
        }
        sp.edit().putString("riquadroContatti", sb.toString()).apply();
    }

    /** Scorciatoie app del riquadro (pacchetti), al massimo 6. */
    public java.util.List<String> tileApps() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String p : sp.getString("riquadroApp", "").split(",")) if (!p.trim().isEmpty() && out.size() < TILE_MAX) out.add(p.trim());
        return out;
    }

    public void setTileApps(java.util.List<String> pkgs) {
        sp.edit().putString("riquadroApp", android.text.TextUtils.join(",", pkgs)).apply();
    }

    /** Pulsante in alto a destra del riquadro: "proiezione" (CarPlay/Android Auto, di default), "app:<pacchetto>", "nessuno". */
    public static final String TOP_PROJECTION = "proiezione", TOP_APP = "app:", TOP_NONE = "nessuno";

    public String topButton() {
        String v = sp.getString("pulsanteAltoDestra", TOP_PROJECTION);
        return TOP_NONE.equals(v) || v.startsWith(TOP_APP) ? v : TOP_PROJECTION;
    }

    public void setTopButton(String v) {
        sp.edit().putString("pulsanteAltoDestra", v == null ? TOP_PROJECTION : v).apply();
    }

    /** 1.2.0 (punto 8, issue #37/#51): pulsante del riscaldamento della batteria nel gruppo Guida (spento di serie). */
    public boolean heatGuidaButton() {
        return sp.getBoolean("pulsanteRiscaldamentoGuida", false);
    }

    public void setHeatGuidaButton(boolean b) {
        sp.edit().putBoolean("pulsanteRiscaldamentoGuida", b).apply();
    }

    // ---- 1.2.0 (punto 13): modulo nel quadro strumenti -----------------------------------------------------------
    public static final int CLUSTER_CONSUMPTION = 0, CLUSTER_POWER = 1, CLUSTER_TIRES = 2;

    /** Modulo nel quadro (spento di serie). */
    public boolean clusterModule() {
        return sp.getBoolean("quadroModulo", false);
    }

    public void setClusterModule(boolean b) {
        sp.edit().putBoolean("quadroModulo", b).apply();
    }

    /** Pagine del quadro dove compare: 1 Navigazione, 2 Media, 3 tutte e due (di serie). */
    public int clusterPages() {
        int v = sp.getInt("quadroPagine", 3);
        return v >= 1 && v <= 3 ? v : 3;
    }

    public void setClusterPages(int v) {
        sp.edit().putInt("quadroPagine", v).apply();
    }

    /** Modulo: Consumo (di serie), Potenza, Pneumatici. */
    public int clusterKind() {
        int v = sp.getInt("quadroTipo", CLUSTER_CONSUMPTION);
        return v >= CLUSTER_CONSUMPTION && v <= CLUSTER_TIRES ? v : CLUSTER_CONSUMPTION;
    }

    public void setClusterKind(int v) {
        sp.edit().putInt("quadroTipo", v).apply();
    }

    /** Consumo in kWh/100 km (di serie) oppure Wh/km. */
    public boolean clusterPer100() {
        return sp.getBoolean("quadroKwh100", true);
    }

    public void setClusterPer100(boolean b) {
        sp.edit().putBoolean("quadroKwh100", b).apply();
    }

    /** 1.2.0 (issue #53): app rapide accanto a Mappa/Media, da 0 a 3. */
    public static final int QUICK_MAX = 3;

    /**
     * Pacchetti delle app rapide scelte (al massimo 3, in ordine). Chi arriva da una versione vecchia ritrova l'app
     * del vecchio pulsante unico ("pulsanteAltoDestra" = app:pacchetto).
     */
    public java.util.List<String> quickApps() {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (sp.contains("appRapide")) {
            for (String p : sp.getString("appRapide", "").split(","))
                if (!p.trim().isEmpty() && !out.contains(p.trim()) && out.size() < QUICK_MAX) out.add(p.trim());
        } else {
            String top = topButton();
            if (top.startsWith(TOP_APP) && top.length() > TOP_APP.length()) out.add(top.substring(TOP_APP.length()));
        }
        return out;
    }

    public void setQuickApps(java.util.List<String> pkgs) {
        sp.edit().putString("appRapide", android.text.TextUtils.join(",", pkgs)).apply();
    }

    /** Quante app rapide mostrare (0–3). Senza scelta: quante ne aveva la versione vecchia (0 o 1). */
    public int quickCount() {
        int n = sp.getInt("appRapideNumero", -1);
        if (n < 0) n = quickApps().size();
        return Math.max(0, Math.min(QUICK_MAX, n));
    }

    public void setQuickCount(int n) {
        sp.edit().putInt("appRapideNumero", Math.max(0, Math.min(QUICK_MAX, n))).apply();
    }

    /** Accesso diretto alle impostazioni (per i servizi in svc/ che salvano il proprio stato). */
    public SharedPreferences raw() {
        return sp;
    }

    /** Ultima versione per cui è stato mostrato il popup "Novità". */
    public String newsShownFor() {
        return sp.getString("novitaVersione", "");
    }

    public void setNewsShownFor(String v) {
        sp.edit().putString("novitaVersione", v).apply();
    }
}
