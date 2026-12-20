// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 1.3.2 (issue #57): pannelli della SystemUI SAIC visti quando si apre e si chiude la tendina del launcher.
 * <p>
 * Causa trovata (codice della SystemUI SWI68 e log del 06/12): il "menu SAIC a sinistra" è il dock di sistema, cioè la
 * barra di navigazione di Android (finestra "NavigationBar", 142 px, in basso a sinistra). Il launcher la nasconde con
 * lo schermo intero (SYSTEM_UI_FLAG_HIDE_NAVIGATION). La finestra della tendina prendeva il fuoco senza chiedere lo
 * schermo intero: Android allora rimostrava dock e barra di stato (nel log "finestra … margini sistema 142,0,0,0" nello
 * stesso istante di "tendina aperta"). La SystemUI SAIC non le rinasconde mai da sola (setSystemUiVisibility vuoto),
 * quindi restavano lì finché l'app davanti non richiedeva lo schermo intero; sopra le altre app potevano restare.
 * <p>
 * Qui: elenco delle finestre della SystemUI visibili (dal servizio di accessibilità, solo nome e misura, nessun
 * contenuto), confronto prima/dopo, azione e riga tendina.sistema. L'esito dell'ultima apertura serve al Controllo
 * funzioni ("Tendina senza pannelli di sistema").
 */
public final class SystemPanels {
    private static final String SYSUI = "com.android.systemui";
    static final long CHECK_MS = 300;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static List<String> beforeOpen = new ArrayList<>();
    /** Esito dell'ultima apertura: null = non ancora aperta in questo avvio. */
    private static volatile String lastOpen;
    private static volatile boolean lastOpenOk;
    /** Solo per le prove: finestre finte al posto di quelle vere. */
    static volatile List<String> testWindows;
    /** Chi rimette lo schermo intero del launcher (MainActivity), se è davanti. */
    private static volatile Runnable relauncherFullscreen;

    private SystemPanels() {}

    public static void setLauncherFullscreen(Runnable r) {
        relauncherFullscreen = r;
    }

    /** Finestre della SystemUI visibili adesso: nomi come "NavigationBar (dock)", "StatusBar", "hvac page". */
    public static List<String> visible(AccessibilityService s) {
        List<String> t = testWindows;
        if (t != null) return new ArrayList<>(t);
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        try {
            List<AccessibilityWindowInfo> ws = s.getWindows();
            if (ws == null) return out;
            for (AccessibilityWindowInfo w : ws) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) continue;
                CharSequence title = w.getTitle();
                AccessibilityNodeInfo n = w.getRoot();
                CharSequence pkg = n == null ? null : n.getPackageName();
                if (n != null) n.recycle();
                String tt = title == null ? "" : title.toString();
                boolean sysui = pkg != null ? SYSUI.contentEquals(pkg) : known(tt);
                if (!sysui) continue;
                Rect b = new Rect();
                w.getBoundsInScreen(b);
                out.add(name(tt, b));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static boolean known(String t) {
        String l = t.toLowerCase(Locale.ROOT);
        return l.contains("navigationbar") || l.contains("statusbar") || l.contains("expand page") || l.contains("hvac page")
                || l.contains("dockbartip");
    }

    /** Nome della finestra: il titolo se c'è, altrimenti dalla posizione (dock a sinistra, barra in alto). */
    static String name(String title, Rect b) {
        if (title != null && !title.isEmpty()) {
            return "NavigationBar".equals(title) ? "NavigationBar (dock)" : title;
        }
        if (b.left <= 0 && b.width() <= 220 && b.height() >= 300) return "NavigationBar (dock)";
        if (b.top <= 0 && b.height() <= 120 && b.width() >= 600) return "StatusBar";
        return "finestra di sistema " + b.width() + "×" + b.height();
    }

    static List<String> added(List<String> now, List<String> before) {
        List<String> out = new ArrayList<>(now);
        for (String x : before) out.remove(x);
        return out;
    }

    private static String list(List<String> l) {
        return l.isEmpty() ? "nessuno" : android.text.TextUtils.join(", ", l);
    }

    /** Subito prima di aggiungere la finestra della tendina: cosa c'era già. */
    public static void beforeOpen(AccessibilityService s) {
        beforeOpen = visible(s);
    }

    /**
     * 1.3.4: per quanto tempo si guarda dopo l'apertura e ogni quanto. Prima si guardava una volta sola dopo 300 ms e
     * un dock comparso per un attimo (meno di 300 ms) non si vedeva: ora si guarda ogni 100 ms per 1,5 s e si scrive il
     * nome della finestra comparsa e per quanti ms è rimasta (circa, al decimo di secondo).
     */
    static final long WATCH_MS = 1500, SAMPLE_MS = 100;
    private static int watchGen;

    /** Dopo l'apertura: comparso qualcosa? Se sì, a 300 ms lo si chiude come prima; esito e riga alla fine. */
    public static void afterOpen(AccessibilityService s) {
        final int gen = ++watchGen;
        final long t0 = android.os.SystemClock.uptimeMillis();
        final java.util.LinkedHashMap<String, long[]> seen = new java.util.LinkedHashMap<>();   // nome → {primo, ultimo}
        final String[] act = {null};
        Runnable sample = new Runnable() {
            @Override
            public void run() {
                if (gen != watchGen) return;   // nel frattempo un'altra apertura: conta quella
                long now = android.os.SystemClock.uptimeMillis();
                List<String> extra = added(visible(s), beforeOpen);
                for (String x : extra) {
                    long[] r = seen.get(x);
                    if (r == null) seen.put(x, new long[]{now - t0, now - t0});
                    else r[1] = now - t0;
                }
                if (act[0] == null && now - t0 >= CHECK_MS && !extra.isEmpty()) act[0] = fix(s, extra);
                if (now - t0 < WATCH_MS) {
                    MAIN.postDelayed(this, SAMPLE_MS);
                    return;
                }
                report(seen, extra, act[0]);
            }
        };
        MAIN.post(sample);
    }

    /** Riga tendina.sistema ed esito per il Controllo funzioni. */
    static void report(java.util.Map<String, long[]> seen, List<String> still, String act) {
        if (seen.isEmpty()) {
            lastOpenOk = true;
            lastOpen = "nessun pannello di sistema comparso";
            Diag.put("tendina.sistema", "apertura: nessun pannello di sistema comparso (controllato per " + WATCH_MS
                    + " ms) · già visibili prima: " + list(beforeOpen));
            return;
        }
        List<String> parts = new ArrayList<>();
        for (java.util.Map.Entry<String, long[]> e : seen.entrySet()) {
            long[] r = e.getValue();
            boolean on = still.contains(e.getKey());
            parts.add(e.getKey() + " per " + (on ? "più di " + (r[1] - r[0] + SAMPLE_MS) + " ms (ancora visibile)"
                    : "circa " + (r[1] - r[0] + SAMPLE_MS) + " ms") + " (comparso dopo " + r[0] + " ms)");
        }
        lastOpenOk = false;   // è comparso qualcosa: il controllo lo segnala anche se poi è sparito
        // 1.4.0 (punto 7, issue #57): riga dedicata al menu SAIC a sinistra (il dock)
        for (String k : seen.keySet()) if (k.startsWith("NavigationBar"))
            Diag.put("tendina.menuSaic", "comparso all'apertura della tendina" + (still.contains(k) ? " (ancora visibile)" : " (sparito da solo)")
                    + (act != null ? " → " + act : ""));
        lastOpen = "comparsi all'apertura: " + android.text.TextUtils.join(", ", parts);
        Diag.put("tendina.sistema", "apertura: comparso " + android.text.TextUtils.join(", ", parts)
                + (act != null ? " → " + act : ""));
    }

    /** 300 ms dopo la chiusura: deve restare solo quello che c'era prima dell'apertura. */
    public static void afterClose(AccessibilityService s) {
        MAIN.postDelayed(() -> {
            List<String> left = added(visible(s), beforeOpen);
            if (left.isEmpty()) {
                Diag.put("tendina.sistema", "chiusura: nessun pannello di sistema rimasto");
                return;
            }
            String act = fix(s, left);
            // 1.4.0 (punto 7): sulla SWI68 l'unico comando sicuro già usato è rimettere lo schermo intero del launcher
            // (com.system.menu.visibility = 3 è il comando della famiglia B, non verificato su questo firmware): niente altri comandi
            for (String k : left) if (k.startsWith("NavigationBar")) Diag.put("tendina.menuSaic", "rimasto dopo la chiusura → " + act);
            MAIN.postDelayed(() -> {
                List<String> still = added(visible(s), beforeOpen);
                Diag.put("tendina.sistema", "chiusura: rimasti " + list(left) + " → " + act + " · dopo 300 ms: "
                        + (still.isEmpty() ? "chiusi" : "ancora " + list(still)));
            }, CHECK_MS);
        }, CHECK_MS);
    }

    /** Chiude quello che si può chiudere: il pannello clima con il comando del sistema, le barre col launcher davanti. */
    private static String fix(AccessibilityService s, List<String> extra) {
        List<String> done = new ArrayList<>();
        boolean bars = false;
        for (String x : extra) {
            if (x.toLowerCase(Locale.ROOT).contains("hvac page")) done.add(SysHvacPanel.close(s) ? "pannello clima chiuso" : "pannello clima: comando non pronto");
            else if (x.startsWith("NavigationBar") || x.startsWith("StatusBar")) bars = true;
        }
        if (bars) {
            Runnable r = relauncherFullscreen;
            if (r != null) {
                r.run();
                done.add("schermo intero del launcher rimesso");
            } else {
                done.add("barre lasciate all'app davanti");
            }
        }
        return done.isEmpty() ? "nessuna azione possibile" : android.text.TextUtils.join(", ", done);
    }

    /**
     * 1.3.4: prova automatica del Controllo funzioni: la tendina si apre e si chiude n volte di fila e si conta quante
     * aperture sono state senza pannelli di sistema. Da un thread di lavoro (aspetta); solo con l'auto in P (lo decide
     * chi chiama). Restituisce {aperture pulite, aperture fatte, dettaglio della prima non pulita o ""}.
     */
    public static Object[] openTest(int n) throws InterruptedException {
        AccessibilityService svc = EdgeGestures.service();
        if (svc == null) return new Object[]{0, 0, "servizio di accessibilità non collegato"};
        int ok = 0, done = 0;
        String first = "";
        for (int i = 0; i < n; i++) {
            if (com.mg4.launcher.ui.TopPanel.isOpen()) MAIN.post(() -> com.mg4.launcher.ui.TopPanel.close("prova automatica"));
            Thread.sleep(700);
            lastOpen = null;
            MAIN.post(() -> com.mg4.launcher.ui.TopPanel.open(svc));
            Thread.sleep(WATCH_MS + 300);
            String r = lastOpen;
            if (r == null) break;   // non si è aperta: inutile continuare
            done++;
            if (lastOpenOk) ok++;
            else if (first.isEmpty()) first = "apertura " + (i + 1) + ": " + r;
            MAIN.post(() -> com.mg4.launcher.ui.TopPanel.close("prova automatica"));
        }
        Thread.sleep(700);
        lastOpen = done == 0 ? null : ok == done ? "nessun pannello di sistema in " + done + " aperture di fila"
                : "pannelli di sistema in " + (done - ok) + " aperture su " + done + " · " + first;
        lastOpenOk = done > 0 && ok == done;
        Diag.put("tendina.prova", ok + " aperture pulite su " + done + (first.isEmpty() ? "" : " · " + first));
        return new Object[]{ok, done, first};
    }

    /** Per il Controllo funzioni: esito dell'ultima apertura (null = non ancora aperta in questo avvio). */
    public static String lastOpen() {
        return lastOpen;
    }

    public static boolean lastOpenOk() {
        return lastOpenOk;
    }

    /** 1.3.4: titoli delle finestre della SystemUI SAIC che si possono scrivere nel log (nomi tecnici, nessun testo). */
    private static final String[] SAFE_TITLES = {"NavigationBar", "StatusBar", "expand page", "hvac page", "PhoneTitle",
            "DockBarTip", "VolumeDialog", "Toast", "NotificationShade", "RecentsPanel"};

    /**
     * 1.3.4 (riavvii dell'auto 8b65a5fc): nome della finestra di sistema arrivata davanti, per la scatola nera.
     * Solo la classe (nome del codice, mai testo), il titolo se è nell'elenco dei nomi tecnici noti e il tipo di
     * finestra. Esempio: "classe android.app.Dialog · finestra hvac page · tipo sistema". Mai il contenuto.
     */
    public static String describe(AccessibilityService s, android.view.accessibility.AccessibilityEvent e) {
        StringBuilder sb = new StringBuilder();
        try {
            CharSequence cls = e.getClassName();
            sb.append("classe ").append(cls == null ? "?" : cls.toString().replaceAll("[^A-Za-z0-9_.$]", ""));
            int id = e.getWindowId();
            List<AccessibilityWindowInfo> ws = s == null ? null : s.getWindows();
            if (ws != null) {
                for (AccessibilityWindowInfo w : ws) {
                    if (w == null || w.getId() != id) continue;
                    CharSequence t = w.getTitle();
                    String tt = t == null ? "" : t.toString();
                    String shown = "titolo non in elenco";
                    if (tt.isEmpty()) shown = "senza titolo";
                    else for (String k : SAFE_TITLES) if (tt.equalsIgnoreCase(k)) shown = k;
                    Rect b = new Rect();
                    w.getBoundsInScreen(b);
                    sb.append(" · finestra ").append(shown).append(" · tipo ").append(typeName(w.getType()))
                            .append(" · ").append(b.width()).append('×').append(b.height());
                    break;
                }
            }
        } catch (Throwable ex) {
            sb.append(" · finestra non letta (").append(ex.getClass().getSimpleName()).append(')');
        }
        return sb.toString();
    }

    private static String typeName(int t) {
        switch (t) {
            case AccessibilityWindowInfo.TYPE_APPLICATION: return "app";
            case AccessibilityWindowInfo.TYPE_INPUT_METHOD: return "tastiera";
            case AccessibilityWindowInfo.TYPE_SYSTEM: return "sistema";
            case AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY: return "accessibilità";
            default: return String.valueOf(t);
        }
    }

    /** Solo per le prove. */
    static void resetForTest() {
        watchGen++;
        beforeOpen = new ArrayList<>();
        lastOpen = null;
        lastOpenOk = false;
        testWindows = null;
        relauncherFullscreen = null;
    }

    /** Flag dello schermo intero per le finestre del launcher sopra le altre (tendina). */
    public static final int IMMERSIVE = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
}
