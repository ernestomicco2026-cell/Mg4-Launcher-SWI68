// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Avvio sicuro (0.9.6 / 0.3.9 / 0.2.6): la home MG ha una priorità che le app installate non possono battere e il
 * firmware la apre per nome all'accensione. Si disattiva SOLO la sua schermata principale (il resto
 * dell'app MG, con i suoi servizi, resta attivo): così è Android stesso ad aprire il nostro launcher all'accensione e
 * col tasto Home, senza inseguire la home MG.
 * <p>
 * La schermata MG torna attiva da sola: interruttore "home predefinita" spento, officina, apertura apposta della home
 * MG, "Disinstalla", launcher che non resta aperto ({@link Salvavita}) e opzione "Avvio sicuro" spenta.
 * 2.0.0: si spegne solo se Android ha la sua home di riserva ({@link #systemFallback}), che regge lo schermo nei primi
 * secondi prima dello sblocco; e mai al posto di un altro launcher scelto dall'utente ({@link HomeRule}).
 * Firma platform: il permesso CHANGE_COMPONENT_ENABLED_STATE è concesso dalla firma.
 */
public final class HomeLock {
    public static final String K_ON = "avvioSicuro";
    /** 1.0.4 (issue #29): disinstallazione in corso (istante di inizio). Finché vale, la home MG non si spegne mai. */
    private static final String K_UNINSTALL = "disinstallazioneInCorso";
    /** Dopo 10 minuti senza esito (es. conferma di sistema lasciata a metà) il segno scade da solo. */
    private static final long UNINSTALL_MAX_MS = 10 * 60_000L;

    private HomeLock() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
    }

    /** Opzione "Avvio sicuro" (accesa di default). */
    public static boolean option(Context c) {
        return sp(c).getBoolean(K_ON, true);
    }

    public static void setOption(Context c, boolean on) {
        sp(c).edit().putBoolean(K_ON, on).apply();
        new Thread(() -> apply(c, on ? "opzione accesa" : "opzione spenta"), "mg4-homelock").start();
    }

    /** Disinstallazione in corso? Con il segno attivo la home MG resta accesa e la nostra non si riconferma. */
    public static boolean uninstalling(Context c) {
        if (!StartGuard.unlocked(c)) return false;   // 2.0.3: il segno sta nella memoria CE, leggibile solo dopo lo sblocco
        SharedPreferences s = sp(c);
        long at = s.getLong(K_UNINSTALL, 0);
        if (at <= 0) return false;
        long age = System.currentTimeMillis() - at;
        if (age >= 0 && age < UNINSTALL_MAX_MS) return true;
        s.edit().remove(K_UNINSTALL).apply();
        Diag.put("disinstalla", "segno scaduto dopo 10 minuti senza esito: launcher di nuovo normale");
        return false;
    }

    /** Segno "disinstallazione in corso", scritto subito su disco (commit) prima di toccare la home. */
    public static void beginUninstall(Context c) {
        sp(c).edit().putLong(K_UNINSTALL, System.currentTimeMillis()).commit();
        ThemeKey.clear(c, "disinstallazione del launcher");   // 2.0.3 (Regola tema dal launcher)
    }

    /** Toglie il segno (disinstallazione annullata o non riuscita). */
    public static void endUninstall(Context c) {
        sp(c).edit().remove(K_UNINSTALL).commit();
        ThemeKey.sync(c, "disinstallazione annullata");
    }

    /** Schermata principale MG disattivata in questo momento? */
    public static boolean mgDisabled(Context c) {
        try {
            return c.getPackageManager().getComponentEnabledSetting(HomeDefault.MG)
                    == PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * Stato giusto per le impostazioni attuali: home MG disattivata se launcher attivo + opzione accesa + nessun
     * blocco del salvavita; altrimenti riattivata. Poi riconferma della home predefinita. Da un thread di lavoro.
     */
    public static synchronized void apply(Context c, String why) {
        Context app = c.getApplicationContext();
        if (uninstalling(app)) {   // issue #29: mai spegnere la home MG mentre si disinstalla (conferma a schermo)
            release(app, "disinstallazione in corso · " + why);
            Diag.put("home.avvioSicuro", "non attivato: disinstallazione in corso (" + why + ")");
            return;
        }
        boolean want = HomeMode.active(app) && option(app) && !Salvavita.sospeso(app);
        // 2.0.0 (revisione): la home di riserva si controlla PRIMA della scelta dell'utente. Con un altro launcher scelto
        // (di solito non attivo prima dello sblocco) e la home MG spenta da una versione vecchia, senza riserva lo schermo
        // resterebbe sul logo: la home MG si riaccende comunque
        if ((want || mgDisabled(app)) && !systemFallback(app)) {
            release(app, "manca la home di riserva di Android");
            Diag.put("home.avvioSicuro", "non attivato: manca la home di riserva di Android (" + why + ")");
            if (HomeMode.active(app)) HomeDefault.ensure(app);
            return;
        }
        String other = want ? HomeDefault.otherChoice(app) : null;
        if (other != null) {   // l'utente usa un altro launcher: lo stato della home MG non si tocca
            Diag.put("home.avvioSicuro", "lasciato com'è: home scelta dall'utente " + other + " (" + why + ")");
            return;
        }
        if (want) lock(app, why);
        else release(app, why);
        if (HomeMode.active(app)) HomeDefault.ensure(app);
    }

    /** 2.0.1 (punto 7c): prima configurazione di Android, che all'avvio può risultare home per qualche secondo. */
    static final String PROVISION = "com.android.provision";
    private static final String RICONTROLLO = " · ricontrollo dopo 60 s";

    /** 2.0.0: verifica.avvio scritta una volta per accensione (BOOT_COUNT). */
    private static int verificaFatta = -1;

    /**
     * 2.0.0 (punto 2b): riga verifica.avvio a ogni accensione, dopo {@link #apply}. Nessun dato personale: solo stato
     * della home MG, nome del pacchetto della home attuale e sì/no.
     */
    public static synchronized void verificaAvvio(Context c, String da) {
        Context app = c.getApplicationContext();
        int boot;
        try {
            boot = android.provider.Settings.Global.getInt(app.getContentResolver(), android.provider.Settings.Global.BOOT_COUNT, -1);
        } catch (Throwable e) {
            boot = -1;
        }
        if (boot >= 0 && boot == verificaFatta) return;
        verificaFatta = boot;
        try {
            boolean riserva = systemFallback(app), mgOff = mgDisabled(app), sospeso = Salvavita.sospeso(app);
            String other = HomeDefault.otherChoice(app);
            String cur = HomeDefault.current(app);
            boolean active = HomeMode.active(app);
            HomeRule.Action a = HomeDefault.rule(app);
            boolean dovrebbe = active && (a == HomeRule.Action.KEEP || a == HomeRule.Action.TAKE);
            // 2.0.0: con la home MG accesa (manca la riserva, avvio sicuro spento, salvavita) Android sceglie lei per
            // priorità e la sostituisce StartGuard: home attuale MG non è un errore. ✗ solo se è spenta e la home non è nostra
            boolean nostra = app.getPackageName().equals(cur) || !mgOff && HomeDefault.MG.getPackageName().equals(cur);
            boolean ok = HomeRule.avvioOk(riserva, mgOff, dovrebbe, nostra);
            // 2.0.1 (punto 7c): subito dopo l'accensione la home può essere ancora la prima configurazione di Android
            // (com.android.provision, poi sparisce da sola): prima del ✗ si ricontrolla dopo 60 s
            if (!ok && PROVISION.equals(cur) && !da.endsWith(RICONTROLLO)) {
                Diag.put("verifica.avvio", "in attesa: home attuale " + PROVISION + " all'avvio, si ricontrolla dopo 60 s · " + da);
                final int b0 = boot;
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    synchronized (HomeLock.class) {
                        if (verificaFatta == b0) verificaFatta = -2;   // permette il secondo giro della stessa accensione
                    }
                    verificaAvvio(app, da + RICONTROLLO);
                }, 60_000);
                return;
            }
            // 2.0.2 (aggiunta P): la prima configurazione di Android è ancora la home dopo il ricontrollo: ha priorità più alta
            // della scelta del launcher. Si spegne la sua schermata home (come fa da sola a fine configurazione e come
            // Avvio sicuro con la home MG), solo con l'auto già configurata e la home di riserva presente
            String fix = "";
            if (!ok && PROVISION.equals(cur) && dovrebbe && riserva) {
                fix = fixProvision(app);
                cur = HomeDefault.current(app);
                nostra = app.getPackageName().equals(cur) || !mgOff && HomeDefault.MG.getPackageName().equals(cur);
                ok = HomeRule.avvioOk(riserva, mgOff, dovrebbe, nostra);
            }
            Diag.put("verifica.avvio", (ok ? "✓" : "✗") + " home di riserva di Android " + (riserva ? "trovata" : "non trovata")
                    + (fix.isEmpty() ? "" : " · prima configurazione: " + fix)
                    + " · home MG " + (!mgExists(app) ? "assente" : mgOff ? "spenta" : "accesa")
                    + " · home attuale " + (cur.isEmpty() ? "nessuna" : "android".equals(cur) ? "domanda di Android" : cur)
                    + " · altro launcher scelto " + (other != null ? "sì" : "no")
                    + " · salvavita sospeso " + (sospeso ? "sì" : "no")
                    + (dovrebbe ? "" : " · home lasciata (" + (active ? a == HomeRule.Action.ASK ? "sceglie l'utente" : "altro launcher" : HomeMode.reason(app)) + ")")
                    + " · " + da);
        } catch (Throwable e) {
            Diag.put("verifica.avvio", "✗ verifica non riuscita: " + e.getClass().getSimpleName() + " · " + da);
        }
    }

    /**
     * 2.0.2 (aggiunta P, log SWI69 di 3 auto): spegne la schermata home di com.android.provision rimasta accesa e riconferma
     * il launcher come home. Mai senza una home funzionante: si fa solo con device_provisioned = 1, con il launcher che
     * dovrebbe essere la home e con la home di riserva di Android presente. Log avvio.home. Restituisce l'esito.
     */
    static String fixProvision(Context app) {
        String st = HomeDefault.provisionState(app);
        if (!st.contains("device_provisioned=1")) {
            Diag.put("avvio.home", "home attuale " + PROVISION + " · non toccata: l'auto non risulta configurata (" + st + ")");
            return "non toccata (" + st + ")";
        }
        try {
            android.content.pm.PackageManager pm = app.getPackageManager();
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            int n = 0;
            for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(home, 0)) {
                if (ri.activityInfo == null || !PROVISION.equals(ri.activityInfo.packageName)) continue;
                pm.setComponentEnabledSetting(new android.content.ComponentName(PROVISION, ri.activityInfo.name),
                        android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP);
                n++;
            }
            HomeDefault.ensure(app, "home di riserva della prima configurazione spenta");
            String now = HomeDefault.current(app);
            String res = n == 0 ? "nessuna schermata home da spegnere" : "schermata home spenta (" + n + "), home attuale ora " + now;
            Diag.put("avvio.home", "home trovata " + PROVISION + " (" + st + ") · " + res);
            return res;
        } catch (Throwable e) {
            Diag.put("avvio.home", "home trovata " + PROVISION + " · non spenta: " + e.getClass().getSimpleName());
            return "non spenta (" + e.getClass().getSimpleName() + ")";
        }
    }

    /**
     * Android ha la sua home di riserva (FallbackHome delle Impostazioni), attiva anche prima dello sblocco? Senza,
     * con la home MG spenta, all'accensione non ci sarebbe niente da aprire e lo schermo resterebbe sul logo.
     */
    public static boolean systemFallback(Context c) {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            for (ResolveInfo ri : c.getPackageManager().queryIntentActivities(home,
                    PackageManager.MATCH_DIRECT_BOOT_AWARE | PackageManager.MATCH_SYSTEM_ONLY)) {
                if (ri.activityInfo != null && ri.activityInfo.directBootAware
                        && !HomeDefault.MG.getPackageName().equals(ri.activityInfo.packageName)
                        && !HomeDefault.isProvision(ri.activityInfo.packageName)) {
                    Diag.putQuiet("home.riserva", ri.activityInfo.packageName + "/" + ri.activityInfo.name);
                    return true;
                }
            }
        } catch (Throwable e) {
            Diag.put("home.riserva", "non verificata: " + e);
        }
        return false;
    }

    private static void lock(Context c, String why) {
        if (uninstalling(c)) return;
        if (mgDisabled(c)) {
            Diag.put("home.avvioSicuro", "attivo (home MG disattivata)");
            BootLog.mark(c, "avvioSicuro", "già spenta");
            return;
        }
        try {
            c.getPackageManager().setComponentEnabledSetting(HomeDefault.MG,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            Diag.put("home.avvioSicuro", "attivato: home MG disattivata (" + why + ")");
            BootLog.mark(c, "avvioSicuro", null);
        } catch (Throwable e) {
            Diag.put("home.avvioSicuro", "non possibile: " + e);
        }
    }

    /** Riattiva la schermata principale MG (sempre sicuro da chiamare). */
    public static synchronized void release(Context c, String why) {
        Context app = c.getApplicationContext();
        if (!mgDisabled(app)) {
            Diag.putQuiet("home.avvioSicuro", "spento (" + why + ")");
            return;
        }
        HomeDefault.otherChoice(app);   // con la home MG accesa la scelta dell'utente non si vede più: si annota prima
        try {
            app.getPackageManager().setComponentEnabledSetting(HomeDefault.MG,
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
            Diag.put("home.avvioSicuro", "home MG riattivata (" + why + ")");
            HomeDefault.noteCause("home MG riattivata (" + why + ")");
        } catch (Throwable e) {
            Diag.put("home.avvioSicuro", "riattivazione non riuscita: " + e);
        }
        // 1.0.8 (punto 1): con due home attive Android dimentica quella predefinita e alla prossima Home chiede
        // "Sempre / Solo questa volta". Si riconferma SUBITO la nostra (se il launcher è attivo come home).
        if (HomeMode.active(app) && !uninstalling(app)) HomeDefault.ensure(app, "home MG riattivata (" + why + ")");
    }

    /** Altri launcher installati (non nostri, non MG, non di sistema Android): possono contendersi la home. */
    public static List<String> otherLaunchers(Context c) {
        List<String> out = new ArrayList<>();
        try {
            PackageManager pm = c.getPackageManager();
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            for (ResolveInfo ri : pm.queryIntentActivities(home, PackageManager.MATCH_DISABLED_COMPONENTS)) {
                String p = ri.activityInfo.packageName;
                if (p.equals(c.getPackageName()) || p.startsWith("com.saicmotor") || p.startsWith("com.android")
                        || p.equals("android") || out.contains(p)) continue;
                CharSequence label = ri.loadLabel(pm);
                out.add(label == null ? p : label + " (" + p + ")");
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** true se pkg è un'altra home (MG o un altro launcher). */
    public static boolean isOtherHome(Context c, String pkg) {
        if (pkg == null || pkg.equals(c.getPackageName()) || HomeDefault.isProvision(pkg)) return false;   // prima configurazione Android: non è la home MG
        if (HomeDefault.MG.getPackageName().equals(pkg)) return true;
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg);
            List<ResolveInfo> l = c.getPackageManager().queryIntentActivities(home, PackageManager.MATCH_DISABLED_COMPONENTS);
            return !l.isEmpty() && !pkg.startsWith("com.android");
        } catch (Throwable e) {
            return false;
        }
    }

    /** Il componente esiste su questa auto? (se no, niente da disattivare) */
    public static boolean mgExists(Context c) {
        try {
            c.getPackageManager().getActivityInfo(HomeDefault.MG, PackageManager.MATCH_DISABLED_COMPONENTS);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    public static ComponentName mg() {
        return HomeDefault.MG;
    }
}
