// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * "Usa come home predefinita" e "Modalità officina (tutte le app MG4)" (2.0.3: solo l'officina comune).
 * <ul>
 *   <li>Interruttore spento (permanente): home predefinita = home MG, niente avvio all'accensione, niente
 *       riconferma della home. Il launcher resta usabile come app normale.</li>
 *   <li>Officina comune (1/3/7 giorni, Settings.Global mg4_officina_fino): home MG predefinita, aggiornamenti e
 *       popup sospesi. Finisce alla scadenza o con «Termina» da qualsiasi app MG4; alla fine l'interruttore torna
 *       com'era.</li>
 * </ul>
 */
public final class HomeMode {
    private static final String K_ENABLED = "homePredefinita", K_UNTIL = "officinaFinoA", K_PREV = "officinaHomePrima";

    private HomeMode() {}

    /**
     * 2.0.3 (correzione del crash all'accensione): le preferenze stanno nella memoria cifrata (CE). Prima dello sblocco
     * dell'utente restituisce null (accesso contato e rimandato); ogni chiamante gestisce il null.
     */
    private static SharedPreferences sp(Context c) {
        if (!StartGuard.unlocked(c)) {
            FLOW.deferAccess(android.os.SystemClock.elapsedRealtime());
            return null;
        }
        return c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
    }

    /** Valore dell'interruttore (spento anche durante l'officina). Prima dello sblocco: valore di serie (acceso). */
    public static boolean enabled(Context c) {
        SharedPreferences s = sp(c);
        return (s == null || s.getBoolean(K_ENABLED, true)) && !officina(c);
    }

    /** Logica di avvio e riconferma della home attive? */
    public static boolean active(Context c) {
        // 1.0.4: durante la disinstallazione comanda la home MG (il segno sta nelle preferenze: prima dello sblocco no)
        return enabled(c) && !HomeLock.uninstalling(c);
    }

    public static String reason(Context c) {
        if (HomeLock.uninstalling(c)) return "disinstallazione in corso";
        if (officina(c)) return "officina (" + source(c) + ")";
        SharedPreferences s = sp(c);
        if (s == null) return "attiva (in attesa dello sblocco)";
        return s.getBoolean(K_ENABLED, true) ? "attiva" : "interruttore spento";
    }

    /**
     * 2.0.3 (Regola officina comune, punto 4): c'è una sola officina, quella comune a tutte le app MG4 e allo Store.
     * Settings.Global «mg4_officina_fino» = ora di fine in ms UTC come testo (vuota, 0, non numerica o passata = spenta),
     * «mg4_officina_da» = pacchetto che l'ha accesa (solo per i log). L'officina propria del launcher (1/3/7 giorni, fino
     * alla 2.0.2) non esiste più: se era attiva all'aggiornamento passa nella chiave comune (migrateOld).
     */
    public static boolean officina(Context c) {
        return commonUntil(c) > 0;
    }

    public static final String COMMON_KEY = "mg4_officina_fino";
    public static final String FROM_KEY = "mg4_officina_da";

    /** Fine dell'officina comune in ms, 0 se non c'è (vuota, 0, non valida o già passata). */
    public static long commonUntil(Context c) {
        try {
            return OfficinaRule.until(android.provider.Settings.Global.getString(c.getContentResolver(), COMMON_KEY), System.currentTimeMillis());
        } catch (Throwable e) {
            return 0;
        }
    }

    /** Pacchetto che ha acceso l'officina (facoltativo, solo per i log). */
    static String from(Context c) {
        try {
            String v = android.provider.Settings.Global.getString(c.getContentResolver(), FROM_KEY);
            return v == null || v.trim().isEmpty() ? "app sconosciuta" : v.trim();
        } catch (Throwable e) {
            return "app sconosciuta";
        }
    }

    /** Il launcher può scrivere la chiave comune (WRITE_SECURE_SETTINGS, firma platform). */
    public static boolean canWrite(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private static boolean observing;
    private static long commonSeen = -1;   // ultimo stato visto della chiave comune (0 = nessuna)
    private static android.os.Handler commonH;
    private static String lastDayLine = "";
    private static String lastAction = "nessuna";

    /**
     * Segue la chiave comune (all'avvio e a ogni cambio, ContentObserver) e la sua scadenza. Entrando: home MG di nuovo
     * predefinita, il launcher non viene più davanti da solo, aggiornamenti e popup sospesi. Uscendo (scadenza o
     * «Termina» da qualsiasi app): interruttore «Usa come home predefinita» com'era e launcher riaperto se lo era.
     */
    public static void watchCommon(Context ctx) {
        app = ctx.getApplicationContext();
        FLOW.connected(android.os.SystemClock.elapsedRealtime());   // prima dello sblocco solo l'osservatore
    }

    /** 2.0.3: ACTION_USER_UNLOCKED (o avvio a utente sbloccato): passaggio dalla vecchia officina e controllo, una volta. */
    public static void onUnlocked(Context ctx) {
        app = ctx.getApplicationContext();
        FLOW.unlockedEvent(android.os.SystemClock.elapsedRealtime());
    }

    private static volatile Context app;

    private static final BootLockFlow FLOW = new BootLockFlow(new BootLockFlow.Ops() {
        @Override
        public boolean unlocked() {
            return app == null || StartGuard.unlocked(app);
        }

        @Override
        public void registerObserver() {
            registerCommon(app);
        }

        @Override
        public void migrateOld() {
            HomeMode.migrateOld(app);
        }

        @Override
        public void check(String why) {
            checkCommon(app, why);
        }

        @Override
        public void lockedLine(String why, int deferred) {
            lockedDiag(app, why, deferred);
        }

        @Override
        public void summary(String line) {
            Diag.put("verifica.avvioBloccato", line);
        }
    });

    private static synchronized void registerCommon(Context c) {
        if (c == null) return;
        if (!observing) {
            observing = true;
            commonH = new android.os.Handler(android.os.Looper.getMainLooper());
            try {
                c.getContentResolver().registerContentObserver(android.provider.Settings.Global.getUriFor(COMMON_KEY), false,
                        new android.database.ContentObserver(commonH) {
                            @Override
                            public void onChange(boolean selfChange) {
                                app = c;
                                FLOW.changed("cambio della chiave", android.os.SystemClock.elapsedRealtime());   // bloccato: rimandato
                            }
                        });
            } catch (Throwable e) {
                observing = false;
                Diag.error("officina.stato", e.toString());
            }
        }
    }

    /** Prima dello sblocco: riga ridotta, senza leggere le preferenze (solo la chiave comune, sempre leggibile). */
    private static void lockedDiag(Context c, String why, int deferred) {
        if (c == null) return;
        String raw;
        try {
            raw = android.provider.Settings.Global.getString(c.getContentResolver(), COMMON_KEY);
        } catch (Throwable e) {
            raw = "non leggibile";
        }
        long until = commonUntil(c);
        String common = until > 0 ? "accesa da " + from(c) + " fino al " + fmt(until) : "spenta («" + (raw == null ? "" : raw) + "»)";
        Diag.put("officina.stato", "in attesa dello sblocco · comune: " + common + " (" + why + ")");
        Diag.put("verifica.officina", "· in attesa dello sblocco · chiave " + COMMON_KEY + " «" + (raw == null ? "" : raw) + "» · osservatore "
                + (observing ? "registrato" : "NON registrato") + " · controllo completo allo sblocco · accessi rimandati " + deferred);
    }

    /**
     * Passaggio dalla vecchia officina propria (fino alla 2.0.2): se era attiva, la sua fine va nella chiave comune
     * (solo se è più lontana di quella già scritta); l'interruttore torna com'era prima dell'officina; il vecchio stato
     * si cancella. Una riga nel log.
     */
    private static void migrateOld(Context c) {
        SharedPreferences s = sp(c);
        if (s == null) return;   // solo dopo lo sblocco (lo garantisce BootLockFlow)
        if (!s.contains(K_UNTIL) && !s.contains(K_PREV)) return;
        long old = s.getLong(K_UNTIL, 0);
        boolean prev = s.getBoolean(K_PREV, s.getBoolean(K_ENABLED, true));
        long now = System.currentTimeMillis();
        String raw = null;
        try {
            raw = android.provider.Settings.Global.getString(c.getContentResolver(), COMMON_KEY);
        } catch (Throwable ignored) {
        }
        long write = OfficinaRule.migrate(old, raw, now);
        String res;
        if (write > 0) {
            res = writeCommon(c, String.valueOf(write)) ? "scritta nella chiave comune fino al " + fmt(write) : "chiave comune non scritta (permesso mancante)";
        } else {
            res = old > now ? "la chiave comune ha già una fine più lontana" : "vecchia officina già scaduta";
        }
        s.edit().remove(K_UNTIL).remove(K_PREV).putBoolean(K_ENABLED, prev).apply();
        Diag.put("officina.stato", "passaggio dalla vecchia officina del launcher: " + res + " · interruttore della home " + (prev ? "acceso" : "spento") + " come prima");
    }

    private static boolean writeCommon(Context c, String value) {
        try {
            android.provider.Settings.Global.putString(c.getContentResolver(), COMMON_KEY, value);
            if (!"0".equals(value)) android.provider.Settings.Global.putString(c.getContentResolver(), FROM_KEY, c.getPackageName());
            return true;
        } catch (Throwable e) {
            Diag.put("officina.stato", "chiave comune non scritta: " + e.getClass().getSimpleName() + " (manca WRITE_SECURE_SETTINGS o la firma platform)");
            return false;
        }
    }

    private static String fmt(long ms) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(new Date(ms));
    }

    private static final Runnable EXPIRY = () -> {};

    static synchronized void checkCommon(Context c, String why) {
        if (c == null) return;
        if (!StartGuard.unlocked(c)) {   // mai prima dello sblocco: lo decide BootLockFlow, qui la seconda sicurezza
            FLOW.deferAccess(android.os.SystemClock.elapsedRealtime());
            lockedDiag(c, why, FLOW.deferred());
            return;
        }
        String raw;
        try {
            raw = android.provider.Settings.Global.getString(c.getContentResolver(), COMMON_KEY);
        } catch (Throwable e) {
            raw = null;
        }
        long now = System.currentTimeMillis(), until = OfficinaRule.until(raw, now);
        if (commonH != null) {
            commonH.removeCallbacksAndMessages(EXPIRY);
            if (until > 0) commonH.postAtTime(() -> FLOW.changed("scadenza", android.os.SystemClock.elapsedRealtime()), EXPIRY,
                    android.os.SystemClock.uptimeMillis() + Math.min(until - now + 1000, 24L * 60 * 60 * 1000));
        }
        boolean was = commonSeen > 0, is = until > 0;
        long prev = commonSeen;
        commonSeen = until;
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(now));
        if (is && (!was || prev != until)) {
            Diag.put("officina.stato", "accesa da " + from(c) + " fino al " + fmt(until) + " (" + why + ")");
            lastDayLine = day;
            if (!was) {
                apply(c, false);
                lastAction = "home MG ridata, launcher non più davanti da solo, aggiornamenti e avvisi sospesi";
                if (!"avvio".equals(why)) openMg(c);   // all'avvio non si scaccia chi ha aperto il launcher a mano
            }
        } else if (!is && was) {
            boolean expired = OfficinaRule.expired(raw, now);
            Diag.put("officina.stato", "spenta (" + (expired ? "scaduta" : "Termina da " + from(c)) + ")");
            SharedPreferences sp = sp(c);
            boolean on = sp == null || sp.getBoolean(K_ENABLED, true);
            apply(c, on);
            lastAction = "fine: interruttore della home " + (on ? "acceso" : "spento") + " com'era" + (on ? ", launcher riaperto" : "");
            if (on) openOurs(c);
        } else if (is && OfficinaRule.dayLine(lastDayLine, day)) {
            lastDayLine = day;   // mentre è attiva al massimo una riga al giorno
            Diag.put("officina.stato", "accesa da " + from(c) + " fino al " + fmt(until) + " (riga del giorno)");
        } else if (prev < 0) {
            Diag.put("officina.stato", is ? "accesa da " + from(c) + " fino al " + fmt(until) : "spenta (chiave " + (raw == null || raw.isEmpty() ? "vuota" : raw) + ")");
        }
        diag(c);
    }

    /** Controllo della scadenza (all'accensione e periodicamente). */
    public static void checkExpiry(Context c) {
        app = c.getApplicationContext();
        FLOW.changed("controllo", android.os.SystemClock.elapsedRealtime());   // il primo a utente sbloccato fa anche il passaggio
    }

    /** Interruttore "Usa come home predefinita" (durante l'officina vale alla fine dell'officina). */
    public static void setEnabled(Context c, boolean on) {
        SharedPreferences s = sp(c);
        if (s == null) return;   // le impostazioni si aprono solo a utente sbloccato: qui per sicurezza
        if (on) HomeDefault.request(c);   // 2.0.0: solo un gesto dell'utente toglie la home a un altro launcher
        s.edit().putBoolean(K_ENABLED, on).apply();
        if (officina(c)) {
            diag(c);
            return;
        }
        apply(c, on);
        if (on) openOurs(c);
        else openMg(c);
    }

    /** Accende l'officina comune per 1, 3 o 7 giorni. false se la chiave non si può scrivere. */
    public static boolean startOfficina(Context c, int days) {
        long until = OfficinaRule.end(System.currentTimeMillis(), days);
        boolean ok = writeCommon(c, String.valueOf(until));
        if (ok) checkCommon(c.getApplicationContext(), "accesa dal launcher");
        return ok;
    }

    /** «Termina»: scrive «0», per tutte le app MG4. */
    public static boolean endOfficina(Context c) {
        boolean ok = writeCommon(c, "0");
        if (ok) {
            try {
                android.provider.Settings.Global.putString(c.getContentResolver(), FROM_KEY, c.getPackageName());
            } catch (Throwable ignored) {
            }
            checkCommon(c.getApplicationContext(), "Termina dal launcher");
        }
        return ok;
    }

    public static String officinaDate(Context c) {
        return new SimpleDateFormat("dd/MM", Locale.US).format(new Date(commonUntil(c)));
    }

    public static String officinaTime(Context c) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(commonUntil(c)));
    }

    /** Effetto dell'interruttore sulla home predefinita. */
    private static void apply(Context c, boolean on) {
        new Thread(() -> {
            if (on) {
                HomeLock.apply(c, "interruttore acceso");
            } else {
                HomeLock.release(c, officina(c) ? "officina" : "interruttore spento");
                HomeDefault.setMg(c);
            }
            ThemeKey.sync(c, on ? "home del launcher di nuovo predefinita" : officina(c) ? "officina" : "home MG predefinita");   // 2.0.3
            diag(c);
        }, "mg4-home").start();
    }

    /** Fonte dell'officina attiva (per i log). */
    public static String source(Context c) {
        return officina(c) ? "comune (accesa da " + from(c) + ")" : "nessuna";
    }

    public static void diag(Context c) {
        if (!StartGuard.unlocked(c)) {   // 2.0.3: niente preferenze prima dello sblocco
            Diag.put("home.predefinita", "in attesa dello sblocco");
            lockedDiag(c, "diagnosi", FLOW.deferred());
            return;
        }
        String v = active(c) ? "nostra" : "MG (" + (officina(c) ? "officina" : "interruttore spento") + ")";
        Diag.put("home.predefinita", v);
        boolean on = officina(c);
        String raw;
        try {
            raw = android.provider.Settings.Global.getString(c.getContentResolver(), COMMON_KEY);
        } catch (Throwable e) {
            raw = "non leggibile";
        }
        Diag.put("verifica.officina", (observing ? "✓ " : "✗ ") + "chiave " + COMMON_KEY + " letta («" + (raw == null ? "" : raw) + "»)"
                + " · permesso di scrivere " + (canWrite(c) ? "sì" : "no") + " · osservatore " + (observing ? "registrato" : "NON registrato")
                + " · officina " + (on ? "accesa da " + from(c) + " fino al " + fmt(commonUntil(c)) : "spenta")
                + " · cosa ha fatto il launcher: " + lastAction + " · meta-data mg4.officina_comune = 1");
    }

    private static void openMg(Context c) {
        HomeLock.release(c, "home MG aperta");
        try {
            c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(HomeDefault.MG)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable e) {
            Diag.error("home MG", e.toString());
        }
    }

    public static void openOurs(Context c) {
        try {
            c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(HomeDefault.ours(c))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (Throwable e) {
            Diag.error("avvio launcher", e.toString());
        }
    }
}
