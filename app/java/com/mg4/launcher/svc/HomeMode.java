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
 * "Usa come home predefinita" e "Modalità officina".
 * <ul>
 *   <li>Interruttore spento (permanente): home predefinita = home MG, niente avvio all'accensione, niente
 *       riconferma della home. Il launcher resta usabile come app normale.</li>
 *   <li>Officina (1/3/7 giorni): salva lo stato dell'interruttore, lo spegne, sospende aggiornamenti e popup.
 *       Finisce alla scadenza (controllata all'accensione e periodicamente), se l'utente la annulla aprendo il
 *       launcher, o se riaccende l'interruttore; alla fine l'interruttore torna com'era.</li>
 * </ul>
 */
public final class HomeMode {
    private static final String K_ENABLED = "homePredefinita", K_UNTIL = "officinaFinoA", K_PREV = "officinaHomePrima";

    private HomeMode() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
    }

    /** Valore dell'interruttore (spento anche durante l'officina). */
    public static boolean enabled(Context c) {
        return sp(c).getBoolean(K_ENABLED, true) && !officina(c);
    }

    /** Logica di avvio e riconferma della home attive? */
    public static boolean active(Context c) {
        return enabled(c) && !HomeLock.uninstalling(c);   // 1.0.4: durante la disinstallazione comanda la home MG
    }

    public static String reason(Context c) {
        if (HomeLock.uninstalling(c)) return "disinstallazione in corso";
        if (officina(c)) return "officina (" + source(c) + ")";
        return sp(c).getBoolean(K_ENABLED, true) ? "attiva" : "interruttore spento";
    }

    /** Officina attiva: quella del launcher OPPURE quella comune scritta dallo Store (2.0.2, aggiunta G). */
    public static boolean officina(Context c) {
        return ownOfficina(c) || commonUntil(c) > 0;
    }

    /** Officina del launcher (1/3/7 giorni; la scadenza la chiude da sola). Non scrive mai la chiave comune. */
    public static boolean ownOfficina(Context c) {
        long until = sp(c).getLong(K_UNTIL, 0);
        if (until <= 0) return false;
        if (System.currentTimeMillis() >= until) {
            end(c, "scadenza");
            return false;
        }
        return true;
    }

    /** 2.0.2 (aggiunta G): chiave comune con MG4 Store in Settings.Global (ora di fine in ms UTC, come testo). */
    public static final String COMMON_KEY = "mg4_officina_fino";

    /** Fine dell'officina comune in ms, 0 se non c'è (vuota, 0, non valida o già passata). */
    public static long commonUntil(Context c) {
        try {
            return OfficinaRule.until(android.provider.Settings.Global.getString(c.getContentResolver(), COMMON_KEY), System.currentTimeMillis());
        } catch (Throwable e) {
            return 0;
        }
    }

    private static boolean observing;
    private static long commonSeen = -1;   // ultimo stato visto della chiave comune (0 = nessuna)
    private static android.os.Handler commonH;

    /**
     * 2.0.2 (aggiunta G): segue la chiave comune (all'avvio e a ogni cambio, ContentObserver) e la sua scadenza. Entrando:
     * home MG di nuovo attiva, aggiornamenti e popup sospesi (come l'officina del launcher). Uscendo (scadenza o 0): la
     * home torna com'era, se non c'è anche l'officina del launcher.
     */
    public static synchronized void watchCommon(Context ctx) {
        Context c = ctx.getApplicationContext();
        if (!observing) {
            observing = true;
            commonH = new android.os.Handler(android.os.Looper.getMainLooper());
            try {
                c.getContentResolver().registerContentObserver(android.provider.Settings.Global.getUriFor(COMMON_KEY), false,
                        new android.database.ContentObserver(commonH) {
                            @Override
                            public void onChange(boolean selfChange) {
                                checkCommon(c, "cambio della chiave");
                            }
                        });
            } catch (Throwable e) {
                Diag.error("officina.comune", e.toString());
            }
        }
        checkCommon(c, "avvio");
    }

    private static final Runnable EXPIRY = () -> {};

    static synchronized void checkCommon(Context c, String why) {
        String raw;
        try {
            raw = android.provider.Settings.Global.getString(c.getContentResolver(), COMMON_KEY);
        } catch (Throwable e) {
            raw = null;
        }
        long now = System.currentTimeMillis(), until = OfficinaRule.until(raw, now);
        if (commonH != null) {
            commonH.removeCallbacksAndMessages(EXPIRY);
            if (until > 0) commonH.postAtTime(() -> checkCommon(c, "scadenza"), EXPIRY,
                    android.os.SystemClock.uptimeMillis() + Math.min(until - now + 1000, 24L * 60 * 60 * 1000));
        }
        boolean was = commonSeen > 0, is = until > 0;
        long prev = commonSeen;
        commonSeen = until;
        if (is && (!was || prev != until)) {
            Diag.put("officina.comune", "attiva fino al " + new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(until)) + " (" + why + ")");
            if (!was && !ownOfficina(c)) {
                apply(c, false);
                if (!"avvio".equals(why)) openMg(c);   // all'avvio non si scaccia chi ha aperto il launcher a mano
            }
        } else if (!is && was) {
            boolean expired = OfficinaRule.expired(raw, now);
            Diag.put("officina.comune", (expired ? "finita (scadenza)" : "annullata dallo Store") + " (" + why + ")");
            if (!ownOfficina(c)) {
                boolean on = sp(c).getBoolean(K_ENABLED, true);
                apply(c, on);
                if (on) openOurs(c);
            }
        } else if (prev < 0) {
            Diag.put("officina.comune", is ? "attiva" : "nessuna (chiave " + (raw == null || raw.isEmpty() ? "vuota" : raw) + ")");
        }
        diag(c);
    }

    public static long officinaUntil(Context c) {
        return sp(c).getLong(K_UNTIL, 0);
    }

    public static String officinaDate(Context c) {
        return new SimpleDateFormat("dd/MM", Locale.US).format(new Date(officinaUntil(c)));
    }

    /** Controllo della scadenza (all'accensione e periodicamente). */
    public static void checkExpiry(Context c) {
        officina(c);
    }

    /** Interruttore "Usa come home predefinita". Riaccenderlo durante l'officina la annulla. */
    public static void setEnabled(Context c, boolean on) {
        if (on) HomeDefault.request(c);   // 2.0.0: solo un gesto dell'utente toglie la home a un altro launcher
        if (on && sp(c).getLong(K_UNTIL, 0) > 0) {
            sp(c).edit().putBoolean(K_PREV, true).apply();
            end(c, "interruttore");
            return;
        }
        sp(c).edit().putBoolean(K_ENABLED, on).apply();
        apply(c, on);
        if (on) openOurs(c);
        else openMg(c);
    }

    /** Attiva l'officina per alcuni giorni. */
    public static void startOfficina(Context c, int days) {
        boolean prev = sp(c).getBoolean(K_ENABLED, true);
        long until = System.currentTimeMillis() + days * 24L * 60 * 60 * 1000;
        sp(c).edit().putBoolean(K_PREV, prev).putBoolean(K_ENABLED, false).putLong(K_UNTIL, until).apply();
        Diag.put("officina", "attiva fino al " + new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(until)));
        apply(c, false);
        openMg(c);
    }

    /** Fine dell'officina: interruttore com'era, aggiornamenti di nuovo attivi, launcher riaperto se serve. */
    public static void end(Context c, String why) {
        SharedPreferences s = sp(c);
        if (s.getLong(K_UNTIL, 0) <= 0) return;
        boolean prev = s.getBoolean(K_PREV, true);
        s.edit().remove(K_UNTIL).remove(K_PREV).putBoolean(K_ENABLED, prev).apply();
        // 2.0.2 (aggiunta G): se c'è ancora l'officina comune dello Store, si resta in officina finché non finisce anche quella
        if (commonUntil(c) > 0) {
            Diag.put("officina", "disattiva (motivo: " + why + ") · resta l'officina comune di MG4 Store");
            diag(c);
            return;
        }
        Diag.put("officina", "disattiva (motivo: " + why + ")");
        apply(c, prev);
        if (prev) openOurs(c);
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
            diag(c);
        }, "mg4-home").start();
    }

    /** 2.0.2 (aggiunta G): fonte dell'officina attiva: launcher, comune, tutte e due, nessuna. */
    public static String source(Context c) {
        boolean own = ownOfficina(c), common = commonUntil(c) > 0;
        return own && common ? "launcher e comune" : own ? "launcher" : common ? "comune (MG4 Store)" : "nessuna";
    }

    public static void diag(Context c) {
        String v = active(c) ? "nostra" : "MG (" + (officina(c) ? "officina" : "interruttore spento") + ")";
        Diag.put("home.predefinita", v);
        boolean on = officina(c);
        long u = Math.max(ownOfficina(c) ? officinaUntil(c) : 0, commonUntil(c));
        Diag.put("verifica.officina", "✓ officina " + (on ? "attiva fino al " + new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(u)) : "spenta")
                + " · fonte " + source(c) + " · chiave comune " + COMMON_KEY + " seguita (meta-data mg4.officina_comune = 1)");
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
