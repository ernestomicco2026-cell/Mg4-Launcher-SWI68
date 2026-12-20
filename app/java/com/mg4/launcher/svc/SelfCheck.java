// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.mg4.launcher.R;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.0.3 (punto 8): Controllo funzioni, come l'AutoTest di MG4 Clima e il controllo di MG4 Voice.
 * <p>
 * Tutto in SOLA LETTURA: si guardano i servizi collegati e i valori già letti, non si manda nessun comando all'auto
 * (niente clima, radio, play, chiamate). Ogni prova dà ✓ (funziona), ✗ (non funziona) o — (non presente su questa auto,
 * oppure saltata). Nel log: controllo.&lt;nome&gt; = ✓/✗/— dettaglio, più controllo.riepilogo.
 * <p>
 * Dopo ogni aggiornamento il controllo parte da solo, in silenzio, 60 s dopo l'avvio: solo log, senza la prova dei
 * tasti al volante (che chiede di premere un tasto).
 */
public final class SelfCheck {
    public static final int OK = 1, FAIL = 0, ABSENT = -1, SKIPPED = -2, WAITING = -3;
    /**
     * 1.0.7: prove che dipendono da rete o servizi dell'auto. Subito dopo l'accensione non sono ancora pronti: invece di
     * ✗ la riga mostra "in attesa" e si riprova ogni 3 s fino a 120 s dall'avvio del launcher (o dal risveglio dello
     * schermo). Solo dopo, ✗.
     */
    private static final java.util.Set<String> WAIT_KEYS = new java.util.HashSet<>(java.util.Arrays.asList(
            "veicolo", "clima", "radio", "media", "bms", "carplayAA", "tempEsterna", "tempInterna", "fari", "ready",
            "riscaldamentoBatteria", "stazioni", "aggiornamento", "avvisi"));
    private static final long READY_WAIT_MS = 120_000, RETRY_MS = 3000;
    /** 1.1.0: prove che, se dopo l'attesa non si leggono, diventano "non disponibile" e non ✗. */
    private static final java.util.Set<String> SOFT_KEYS = new java.util.HashSet<>(java.util.Arrays.asList("tempInterna", "fari"));

    public static final class Item {
        public final String key;
        public final int label;
        public int status = SKIPPED;
        /** Dettaglio in italiano per il log. */
        public String detail = "";
        /** Dettaglio senza parole (numeri, °C, porte) mostrato a schermo accanto alla frase tradotta. */
        public String shown = "";
        /** 1.0.8: frase a schermo al posto di quella dello stato (0 = quella dello stato), es. "Non provato". */
        public int phrase;

        Item(String key, int label) {
            this.key = key;
            this.label = label;
        }

        public String mark() {
            return status == OK ? "✓" : status == FAIL ? "✗" : status == WAITING ? "…" : "—";
        }
    }

    public interface Progress {
        /** Una riga è cambiata (sul thread principale). */
        void onItem(Item it);

        /** Prova dei tasti: secondi che restano (sul thread principale); 0 = finita. */
        void onKeysCountdown(int seconds);

        /** 1.0.4: prova dei fari: secondi che restano (sul thread principale); 0 = finita. */
        default void onLightsCountdown(int seconds) {
        }

        void onDone(List<Item> items, int ok, int fail, int absent);
    }

    private static VehicleClient vehicle;
    private static MediaClient media;
    private static LogUploader logs;
    private static volatile boolean running;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private SelfCheck() {}

    /** Chiamato da MainActivity: i client già collegati (il controllo non ne apre di nuovi). */
    public static void bind(VehicleClient v, MediaClient m, LogUploader l) {
        vehicle = v;
        media = m;
        logs = l;
    }

    public static VehicleClient vehicle() {
        return vehicle;
    }

    /** 1.4.4 (revisione, suoni): chiamata in corso su CarPlay/Android Auto (stato di Allgo), false se non si sa. */
    public static boolean remoteCall() {
        try {
            MediaClient m = media;
            return m != null && m.remoteCallActive();
        } catch (Throwable e) {
            return false;
        }
    }

    static MediaClient media() {
        return media;
    }

    public static boolean running() {
        return running;
    }

    /** Elenco delle prove, nell'ordine in cui compaiono a schermo. */
    public static List<Item> items() {
        List<Item> l = new ArrayList<>();
        l.add(new Item("veicolo", R.string.chk_vehicle));
        l.add(new Item("clima", R.string.chk_climate));
        l.add(new Item("radio", R.string.chk_radio));
        l.add(new Item("media", R.string.chk_media));
        l.add(new Item("bms", R.string.chk_bms));
        l.add(new Item("carplayAA", R.string.chk_projection));
        l.add(new Item("tempEsterna", R.string.chk_out_temp));
        l.add(new Item("tempInterna", R.string.chk_in_temp));
        l.add(new Item("tema", R.string.chk_theme));
        l.add(new Item("temaSistema", R.string.chk_theme_system));
        l.add(new Item("fari", R.string.chk_lights));
        l.add(new Item("usb", R.string.chk_usb));
        l.add(new Item("bluetooth", R.string.chk_bt));
        l.add(new Item("stazioni", R.string.chk_stations));
        l.add(new Item("homeRadio", R.string.chk_home_radio));
        l.add(new Item("radioTocco", R.string.chk_radio_tap));   // 1.3.7 (controllo dalla SWI69 0.6.7)   // 1.3.5 (come SWI69 0.6.5): il tasto Home non cambia la stazione
        l.add(new Item("tastiVolante", R.string.chk_keys));
        l.add(new Item("tastoClima", R.string.chk_sys_button));
        l.add(new Item("sediliVolante", R.string.chk_comfort));
        l.add(new Item("aggiornamento", R.string.chk_update));
        l.add(new Item("log", R.string.chk_logs));
        l.add(new Item("avvisi", R.string.chk_notices));
        l.add(new Item("animazione", R.string.chk_charge_anim));
        l.add(new Item("ready", R.string.chk_ready));
        l.add(new Item("spegnimento", R.string.chk_power));
        l.add(new Item("riscaldamentoBatteria", R.string.chk_batt_heat));
        l.add(new Item("ripresaAudio", R.string.chk_resume));
        // 1.2.0 (punto 15): un controllo per ogni novità della versione
        l.add(new Item("appRapide", R.string.chk_quick_apps));
        l.add(new Item("gestoBordo", R.string.chk_swipe));
        l.add(new Item("guida", R.string.chk_drive));
        l.add(new Item("profili", R.string.chk_profiles));
        l.add(new Item("quadro", R.string.chk_cluster));
        l.add(new Item("tastiStella", R.string.chk_star_keys));
        l.add(new Item("telecameraIndicatori", R.string.chk_ind_cam));
        l.add(new Item("avvioSblocco", R.string.chk_unlock_boot));
        l.add(new Item("scatolaNera", R.string.chk_black_box));
        l.add(new Item("permessi", R.string.chk_permissions));
        // 1.3.0: un controllo per ogni novità ("non disponibile su questa auto" non è un errore)
        l.add(new Item("meteo", R.string.chk_weather));
        l.add(new Item("tendina", R.string.chk_top_panel));
        l.add(new Item("tendinaSistema", R.string.chk_top_panel_sys));
        l.add(new Item("dockSistema", R.string.chk_hide_dock));   // 1.3.4
        l.add(new Item("riquadroMappe", R.string.chk_map_tile));   // 1.3.4
        l.add(new Item("temaFeste", R.string.chk_holiday));   // 1.4.1 (punto 8)
        l.add(new Item("reteAggiornamenti", R.string.chk_net_updates));
        l.add(new Item("radioApp", R.string.chk_radio_app));
        l.add(new Item("cartellaComune", R.string.chk_shared_folder));
        l.add(new Item("climaMenu", R.string.chk_clima_menu));
        // 1.3.7: studi in sola lettura (finestrini, schermata clima all'accensione, SystemUI)
        l.add(new Item("studioFinestrini", R.string.chk_study_windows));
        l.add(new Item("studioClima", R.string.chk_study_clima));
        l.add(new Item("systemui", R.string.chk_systemui));
        // 1.3.8: gesti di serie, icona della ricarica wireless, tendina del clima, retromarcia
        l.add(new Item("gesti", R.string.chk_gestures138));
        l.add(new Item("ricaricaWireless", R.string.chk_wireless));
        l.add(new Item("tendinaClima", R.string.chk_hvac_close));
        l.add(new Item("retromarcia", R.string.chk_reverse));
        l.add(new Item("retroAvvio", R.string.chk_reverse_start));   // 1.4.0 (punto 1e)
        l.add(new Item("camSicurezza", R.string.chk_camguard));   // 1.4.2 (punto 1g)
        // 1.4.4: un controllo per ogni punto nuovo
        l.add(new Item("profiliAcc", R.string.chk_profiles_acc));
        l.add(new Item("retroCorrezioni", R.string.chk_reverse_fixes));
        l.add(new Item("tasto360", R.string.chk_cam360_button));
        l.add(new Item("riquadroAa", R.string.chk_aa_mg4link));
        l.add(new Item("storeIncluso", R.string.chk_store_inc));
        l.add(new Item("suoni", R.string.chk_sounds));
        l.add(new Item("immagineAuto", R.string.chk_car_image));
        l.add(new Item("icona", R.string.chk_icon));
        return l;
    }

    /**
     * Avvia il controllo su un thread a parte. interactive = true: con la prova dei tasti al volante (10 s).
     * Progress può essere null (controllo silenzioso dopo un aggiornamento).
     */
    public static void run(Context ctx, boolean interactive, Progress p) {
        run(ctx, interactive, p, null);
    }

    /** why: da dove parte il controllo, per il log (null = dalle impostazioni / dopo l'aggiornamento). */
    public static void run(Context ctx, boolean interactive, Progress p, String why) {
        if (running) return;
        running = true;
        Context c = ctx.getApplicationContext();
        List<Item> items = items();
        new Thread(() -> {
            try {
                Diag.put("controllo.avvio", (why != null ? why : interactive ? "dalle impostazioni" : "automatico dopo l'aggiornamento") + " · "
                        + new java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.US).format(new java.util.Date()));
                // 120 s dall'avvio del launcher o dall'ultima accensione (risveglio dello schermo), il più recente
                long deadline = Math.max(android.os.Process.getStartElapsedRealtime(), BootLog.powerOnAt()) + READY_WAIT_MS;
                for (Item it : items) {
                    long t0 = android.os.SystemClock.elapsedRealtime();
                    boolean waited = false;
                    while (true) {
                        try {
                            check(c, it, interactive, p);
                        } catch (InterruptedException e) {
                            throw e;
                        } catch (Throwable e) {
                            it.status = FAIL;
                            it.detail = "errore " + e.getClass().getSimpleName();
                        }
                        boolean canWait = it.status == FAIL && WAIT_KEYS.contains(it.key)
                                && android.os.SystemClock.elapsedRealtime() + RETRY_MS < deadline;
                        if (!canWait) break;
                        waited = true;
                        String last = it.detail;
                        set(it, WAITING, "in attesa (" + last + ")", "");
                        if (p != null) main.post(() -> p.onItem(it));
                        Thread.sleep(RETRY_MS);
                    }
                    long sec = (android.os.SystemClock.elapsedRealtime() - t0) / 1000;
                    if (waited) it.detail += it.status == FAIL ? " · ancora così dopo " + sec + " s di attesa (120 s dall'avvio)"
                            : " · pronto dopo " + sec + " s di attesa";
                    // 1.1.0: temperatura interna e fari che dopo l'attesa non si leggono: l'auto non li espone (o non qui).
                    // "Non disponibile", non un errore: non contano nel riepilogo.
                    if (it.status == FAIL && SOFT_KEYS.contains(it.key)) {
                        it.status = ABSENT;
                        it.detail = "non disponibile su questa auto · " + it.detail;
                    }
                    Diag.put("controllo." + it.key, it.mark() + " " + it.detail);
                    if (p != null) main.post(() -> p.onItem(it));
                }
                int ok = 0, fail = 0, absent = 0;
                for (Item it : items) {
                    if (it.status == OK) ok++;
                    else if (it.status == FAIL) fail++;
                    else absent++;
                }
                Diag.put("controllo.riepilogo", ok + " ok · " + fail + " errori · " + absent + " assenti");
                int o = ok, f = fail, a = absent;
                if (p != null) main.post(() -> p.onDone(items, o, f, a));
            } catch (InterruptedException e) {
                Diag.put("controllo.riepilogo", "interrotto");
            } finally {
                running = false;
            }
        }, "mg4-controllo").start();
    }

    /** Solo per le prove: un controllo, senza attese. */
    static void runOneForTest(Context c, Item it) throws InterruptedException {
        check(c, it, false, null);
    }

    /** 1.3.4: aperture della prova automatica della tendina (richiesta di Ernesto: 20 di fila). */
    static final int OPEN_TEST_N = 20;

    private static void set(Item it, int status, String detail, String shown) {
        it.status = status;
        it.detail = detail;
        it.shown = shown == null ? "" : shown;
    }

    private static void check(Context c, Item it, boolean interactive, Progress p) throws InterruptedException {
        VehicleClient v = vehicle;
        MediaClient m = media;
        VehicleClient.State s = v == null ? null : v.last();
        switch (it.key) {
            case "veicolo": {
                CarProps cp = VehicleClient.carProps();
                boolean hub = s != null && s.connected;
                boolean props = cp != null && cp.ready();
                set(it, hub ? OK : FAIL, "servizio veicolo " + (hub ? "collegato" : "non collegato") + " · CarService "
                        + (props ? "pronto" : "non pronto"), "");
                break;
            }
            case "clima": {
                boolean read = s != null && (s.hvacPower >= 0 || s.acTemp > 0 || s.fanLevel >= 0);
                boolean app = installed(c, "com.saicmotor.hmi.hvac");
                if (read) set(it, OK, "stato letto (acceso " + s.hvacPower + ", temperatura " + s.acTemp + ", ventola " + s.fanLevel + ")",
                        s.acTemp > 0 ? s.acTemp + "°" : "");
                else set(it, FAIL, "stato del clima non letto" + (app ? "" : " · app Clima assente"), "");
                break;
            }
            case "radio": {
                if (!installed(c, "com.saicmotor.service.radio")) {
                    set(it, ABSENT, "servizio radio non installato", "");
                    break;
                }
                boolean ok = m != null && m.radioLinked();
                // 1.3.0: sui firmware vecchi il launcher NON avvia il servizio radio (si collega quando parte, per
                // esempio aprendo la Radio): non collegato è voluto, non un errore
                if (!ok && m != null && m.oldRadio()) {
                    set(it, ABSENT, "servizio radio non avviato (firmware vecchio: il launcher non lo avvia da solo) · "
                            + Diag.value("radio.attesa") + " · " + Diag.value("radio.codici") + " · " + RadioRepair.checkText(), "");
                    break;
                }
                set(it, ok ? OK : FAIL, "servizio radio " + (ok ? "collegato" : "non collegato") + " · " + Diag.value("radio.codici")
                        + (m != null && m.oldRadio() ? " · " + RadioRepair.checkText() : ""), "");
                break;
            }
            case "media": {
                boolean ok = m != null && m.mediaLinked();
                set(it, ok ? OK : FAIL, "servizio media (stato + lettore) " + (ok ? "collegato" : "non collegato"), "");
                break;
            }
            case "bms": {
                boolean ok = s != null && s.bmsAvailable && s.soc >= 0;
                set(it, ok ? OK : FAIL, ok ? "carica letta " + Math.round(s.soc) + "%" : "carica della batteria non letta",
                        ok ? Math.round(s.soc) + "%" : "");
                break;
            }
            case "carplayAA": {
                Boolean l = m == null ? Boolean.FALSE : m.projectionLinked();
                if (l == null) set(it, ABSENT, "Allgo (CarPlay/Android Auto) non installato", "");
                else set(it, l ? OK : FAIL, "servizio Allgo " + (l ? "collegato" : "non collegato")
                        + (m != null && m.last().deviceType != 0 ? " · telefono collegato" : " · nessun telefono"), "");
                break;
            }
            case "tempEsterna": {
                boolean ok = s != null && s.outsideTemp > -60 && s.outsideTemp < 70;
                set(it, ok ? OK : FAIL, ok ? "letta " + s.outsideTemp + " °C" : "non letta", ok ? Math.round(s.outsideTemp) + "°C" : "");
                break;
            }
            case "tempInterna": {
                CarProps cp = VehicleClient.carProps();
                if (cp != null && cp.ready() && !cp.has(CarProps.HVAC_TEMPERATURE_CURRENT)) {
                    set(it, ABSENT, "proprietà assente (l'opzione si nasconde da sola)", "");
                    // l'opzione "Automatico" si nasconde, come fa anche la lettura normale
                    c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).edit().putBoolean("tempInternaAssente", true).apply();
                    break;
                }
                boolean ok = s != null && !Float.isNaN(s.insideTemp) && !s.insideSource.isEmpty();
                // 1.1.0: nel firmware R69 l'app clima e il servizio veicolo non hanno la temperatura dell'abitacolo (l'unica
                // fonte, HVAC_TEMPERATURE_CURRENT, su quasi tutte le SWI68 vale 0 o copia l'esterna): senza un valore valido
                // è "non disponibile su questa auto", non un errore (182 log su 315 lo segnavano ✗)
                if (ok) set(it, OK, "letta " + s.insideTemp + " °C da " + s.insideSource, Math.round(s.insideTemp) + "°C");
                else set(it, FAIL, "nessun valore valido · " + Diag.value("clima.tempInterna"), "");
                break;
            }
            case "tema": {
                DayNight dn = DayNight.get(c);
                Boolean day = dn.applied();
                double sun = dn.sunElevation();
                String mode = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).getString("theme", "auto");
                String base = "fonte " + dn.source() + " · applicato " + (day == null ? "—" : day ? "giorno" : "notte")
                        + (Double.isNaN(sun) ? "" : " · sole a " + Math.round(sun) + "°") + (dn.uiStuck() ? " · uiMode bloccato: ignorato" : "");
                if (!"auto".equals(mode)) {
                    set(it, OK, "scelta manuale " + mode + " · " + base, "");
                } else if (day == null || Double.isNaN(sun)) {
                    set(it, FAIL, "tema non ancora deciso · " + base, "");
                } else {
                    // 1.4.1 (punto 9f): ✓ se in questo viaggio nessun ritorno indietro entro 2 minuti e ogni cambio dei fari
                    // seguito entro 10 s; ✗ con l'ora se no. Poi la coerenza con le fasce del sole (tranne galleria e auto)
                    String hist = dn.historyCheck();
                    boolean follow = hist.contains("segue il cambio fatto dall'auto");
                    boolean wrong = !follow && (!day && sun > DayNight.SUN_HIGH && !dn.tunnelNow() || day && sun < DayNight.SUN_NIGHT);
                    boolean ok = !wrong && dn.historyOk();
                    set(it, ok ? OK : FAIL, (wrong ? "non coerente col sole · " : "coerente col sole · ") + hist + " · " + base + " · " + dn.reason(), "");
                }
                break;
            }
            case "temaSistema": {
                // 1.0.4 (punto A): il tema scritto dal launcher nel sistema, riletto da UiModeManager
                Boolean[] r = DayNight.get(c).systemCheck();
                if (r[0] == null) set(it, FAIL, "tema non ancora deciso · " + DayNight.get(c).systemTxt(), "");
                else if (r[1] == null) set(it, FAIL, "UiModeManager non leggibile o su automatico · " + DayNight.get(c).systemTxt(), "");
                else set(it, r[0].equals(r[1]) && DayNight.get(c).systemApplied() ? OK : FAIL, "voluto " + (r[0] ? "giorno" : "notte") + " · sistema " + (r[1] ? "giorno" : "notte")
                        + (DayNight.get(c).systemApplied() ? "" : " · configurazione diversa")
                        + " · " + DayNight.get(c).systemTxt() + " · " + DayNight.get(c).lastDelayTxt(), r[1] ? "☀" : "☾");   // 1.4.3 (punto 7)
                break;
            }
            case "fari": {
                // 1.0.4 (punto B): con la prova interattiva si chiede di accendere le luci di posizione entro 10 s
                // 1.1.0: il servizio delle luci può non essere ancora pronto: si rilegge per 10 s prima di dire qualcosa;
                // se ancora non si legge è FAIL (l'attesa comune riprova fino a 120 s), poi "non disponibile" (sotto)
                for (int sec = 0; sec < 10 && VehicleClient.lights() < 0; sec++) {
                    if (v != null) v.refreshLightsNow();
                    if (VehicleClient.lights() >= 0) break;
                    Thread.sleep(1000);
                }
                if (VehicleClient.lights() < 0) {
                    set(it, FAIL, "fari non leggibili · " + VehicleClient.lightsDescription(), "");
                    break;
                }
                if (!interactive) {
                    set(it, OK, "leggibili · " + VehicleClient.lightsDescription(), "");
                    break;
                }
                boolean seenOn = VehicleClient.lights() == 1;
                for (int sec = 10; sec > 0 && !seenOn; sec--) {
                    int left = sec;
                    if (p != null) main.post(() -> p.onLightsCountdown(left));
                    Thread.sleep(1000);
                    if (v != null) v.refreshLightsNow();
                    seenOn = VehicleClient.lights() == 1;
                }
                if (p != null) main.post(() -> p.onLightsCountdown(0));
                // 1.0.8 (punto 15): fari non accesi nei 10 s = prova non fatta, non un errore (non conta nel riepilogo)
                if (!seenOn) it.phrase = R.string.chk_lights_not_tested;
                set(it, seenOn ? OK : SKIPPED, (seenOn ? "accensione vista" : "non provato (fari non accesi in 10 s)") + " · "
                        + VehicleClient.lightsDescription(), "");
                break;
            }
            case "riscaldamentoBatteria": {
                // 1.0.6 (issue #37): SOLA LETTURA, nessun comando
                int bh = v == null ? Integer.MIN_VALUE : v.batteryHeat();
                if (!VehicleClient.heatValid(bh)) set(it, ABSENT, bh != Integer.MIN_VALUE ? "getDrivingBatteryHeat " + bh + " (non disponibile)" : "getDrivingBatteryHeat non leggibile (disponibile: no)", "");
                else set(it, OK, "disponibile: sì · getDrivingBatteryHeat " + bh + (!VehicleClient.heatValid(bh) ? " (valore sconosciuto)"
                        : VehicleClient.heatOn(bh) ? " (acceso)" : " (spento)") + " · lettura 0 acceso / 1 spento · nessun comando inviato", String.valueOf(bh));
                break;
            }
            case "appRapide": {
                // 1.2.0 (punto 7): app rapide scelte e apribili
                com.mg4.launcher.ui.Prefs pr = new com.mg4.launcher.ui.Prefs(c);
                int n = pr.quickCount();
                java.util.List<String> qa = pr.quickApps();
                if (n == 0) { set(it, ABSENT, "nessuna app rapida scelta (0)", ""); break; }
                int ok = 0, gone = 0, broken = 0;
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(n, qa.size()); i++) {
                    boolean inst = installed(c, qa.get(i));
                    boolean open = inst && c.getPackageManager().getLaunchIntentForPackage(qa.get(i)) != null;
                    if (open) ok++;
                    else if (!inst) gone++;
                    else broken++;
                    sb.append(i == 0 ? "" : ", ").append(qa.get(i)).append(open ? "" : inst ? " (non apribile)" : " (non più installata)");
                }
                // 1.3.0: un'app scelta e poi disinstallata non è un guasto del launcher; ✗ solo se un'app installata non si apre
                // 1.4.0 (punto 6): un'app installata che non si apre (es. app.mg4dash) non è un errore del launcher: «—»; nelle
                // impostazioni compare come «non apribile» con la proposta di toglierla
                if (broken > 0) set(it, ABSENT, "numero " + n + " · apribili " + ok + " · " + broken + " non apribili (da togliere nelle impostazioni) · " + sb, ok + "/" + n);
                else if (ok == 0) set(it, ABSENT, "le app rapide scelte non sono più installate · " + sb, "");
                else set(it, OK, "numero " + n + " · apribili " + ok + (gone > 0 ? " · " + gone + " non più installate" : "") + " · " + sb, ok + "/" + n);
                break;
            }
            case "gestoBordo": {
                // 1.2.0 (punto 9): striscia del bordo basso come finestra del launcher
                com.mg4.launcher.ui.Prefs pr = new com.mg4.launcher.ui.Prefs(c);
                // 1.2.2: acceso di serie per chi non l'aveva mai scelto (anche chi aggiorna); la scelta fatta a mano resta
                if (!BottomSwipe.onForAllDone(c)) { set(it, FAIL, "regola di serie non applicata", ""); break; }
                if (!pr.swipeBack()) { set(it, ABSENT, "spento a mano (Impostazioni → Gesti)", ""); break; }
                if (EdgeGestures.mg4SwipeActive(c)) { set(it, ABSENT, "MG4 Swipe attiva: il gesto del launcher resta spento", ""); break; }
                if (BottomSwipe.addFailed()) { set(it, FAIL, "striscia non creata (" + BottomSwipe.TYPE_NAME + ")", ""); break; }
                String over = BottomSwipe.lastShownOver();
                set(it, BottomSwipe.added() ? OK : ABSENT, BottomSwipe.added() ? "striscia creata (" + BottomSwipe.TYPE_NAME + ")"
                        + (over.isEmpty() ? " · non ancora mostrata sopra un'altra app" : " · ultima volta attiva sopra " + over)
                        : "striscia non ancora mostrata (launcher sempre davanti)", "");
                break;
            }
            case "guida": {
                // 1.2.0 (punto 10): sola lettura di modalità, recupero e voci Custom
                if (s == null || !s.connected) { set(it, ABSENT, "servizio dell'auto non collegato", ""); break; }
                if (s.driveMode < 0 && s.regen < 0) { set(it, ABSENT, "modalità e recupero non riportati dall'auto", ""); break; }
                set(it, OK, "modalità " + s.driveMode + " · recupero " + s.regen + (s.regenLocked ? " (bloccato)" : "") + " · frenata rigenerativa "
                        + s.regenSwitch + " · potenza " + s.powertrain + " · sterzo " + s.steering + " · pedale " + s.pedal, "");
                break;
            }
            case "profili": {
                // 1.2.0 (punto 11): esito dell'ultima applicazione (rilettura di ogni voce)
                int n = DriveProfiles.load(c).size();
                if (n == 0) { set(it, ABSENT, "nessun profilo salvato", ""); break; }
                int lo = DriveProfiles.lastOk();
                String head = "profili " + n + " · predefinito " + (DriveProfiles.defaultIndex(c) + 1) + " · automatici "
                        + (DriveProfiles.autoOn(c) ? "accesi" : "spenti") + (DriveProfiles.controlInstalled(c) ? " (MG4 Control installata)" : "");
                if (lo < 0) set(it, OK, head + " · nessuna applicazione ancora", "");
                else set(it, lo == 1 ? OK : FAIL, head + " · ultima: " + DriveProfiles.lastText(), "");
                break;
            }
            case "quadro": {
                // 1.2.0 (punto 13): secondo schermo e app del quadro presenti
                String miss = ClusterModule.missing(c);
                if (miss != null) { set(it, ABSENT, "non disponibile su questa auto: " + miss, ""); break; }
                com.mg4.launcher.ui.Prefs pr = new com.mg4.launcher.ui.Prefs(c);
                set(it, OK, "secondo schermo e app del quadro presenti · modulo " + (pr.clusterModule() ? "acceso" : "spento")
                        + (ClusterModule.shown() ? " · finestra aperta" : "") + " · ultima pagina letta " + ClusterModule.tabName(ClusterModule.lastTab()), "");
                break;
            }
            case "tastiStella": {
                // 1.2.1: tasti ★ del volante esclusi (decisione di Ernesto): nessun ricevitore del launcher per i tasti
                // del volante di SystemUI e nessuna impostazione dei tasti ★
                java.util.List<android.content.pm.ResolveInfo> rs = c.getPackageManager().queryBroadcastReceivers(
                        new android.content.Intent("com.saic.keyevent.hardkey.report").setPackage(c.getPackageName()), 0);
                boolean prefs = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).getAll().keySet().toString().contains("tastiStella");
                set(it, rs.isEmpty() && !prefs ? OK : FAIL, rs.isEmpty() && !prefs ? "nessun servizio dei tasti ★ attivo (esclusi per ora)"
                        : "trovato qualcosa dei tasti ★: ricevitori " + rs.size() + (prefs ? ", impostazioni salvate" : ""), "");
                break;
            }
            case "avvioSblocco": {
                // 1.2.3: nessun crash del launcher prima dello sblocco (dalla 1.2.0 ce n'erano 3 a ogni avvio di Android)
                // 1.3.0: contano solo i crash DOPO l'installazione della versione attuale. Dopo l'aggiornamento alla 1.2.3
                // il buffer aveva ancora i 3 crash della 1.2.2 di inizio avvio (righe BottomSwipe.java:104/:78): ✗ falso.
                // Righe con l'orologio non impostato (inizio di questo avvio): contano solo se la versione era già
                // installata prima di questo avvio di Android.
                long inst = installTime(c);
                boolean before = inst > 0 && inst < CrashLog.bootWall();
                int n = 0, old = 0;
                boolean inLauncher = false;
                for (CrashLog.Line ln : CrashLog.since(CrashLog.bootWall() - 60_000)) {
                    boolean mine = ln.unsetClock() ? before : inst <= 0 || ln.at >= inst;
                    if (ln.text.contains("FATAL EXCEPTION")) inLauncher = false;
                    else if (ln.text.contains("Process: " + c.getPackageName() + ",")) inLauncher = true;
                    else if (inLauncher && ln.text.contains("credential encrypted storage")) {
                        if (mine) n++;
                        else old++;
                        inLauncher = false;
                    }
                }
                String oldTxt = old > 0 ? " · " + old + " crash della versione di prima (non contano)" : "";
                set(it, n == 0 ? OK : FAIL, (n == 0 ? "nessun crash prima dello sblocco con questa versione"
                        : n + " crash prima dello sblocco con questa versione (preferenze lette troppo presto)") + oldTxt, String.valueOf(n));
                break;
            }
            case "permessi": {
                // 1.2.3: stessa regola della diagnostica: app assente o permesso facoltativo non sono errori
                String miss = DeepCheck.missingRequired(c);
                // 1.4.1 (punto 6): installato come app normale (firma diversa da quella del sistema di questa auto): si dice
                // in chiaro invece di elencare tutti i permessi di sistema che mancano
                Boolean sys = miss.isEmpty() ? Boolean.TRUE : DeepCheck.systemSigned(c);
                int n = miss.isEmpty() ? 0 : miss.split(", ").length;
                set(it, miss.isEmpty() ? OK : FAIL, miss.isEmpty() ? "concessi tutti quelli che servono (i facoltativi e quelli di app assenti non contano)"
                        : Boolean.FALSE.equals(sys) ? "installato come app normale (firma diversa da quella del sistema di questa auto):"
                        + " le funzioni che chiedono permessi di sistema non vanno (" + n + " permessi mancanti). Va installato con la firma"
                        + " di sistema della propria auto" : "mancano: " + miss, "");
                break;
            }
            case "scatolaNera": {
                String err = BlackBox.writeError();
                String prev = "avvio precedente: " + BlackBox.prevEnd() + (BlackBox.prevWhen().isEmpty() ? "" : " (" + BlackBox.prevWhen() + ")");
                if (err != null) {
                    set(it, FAIL, "non riesce a scrivere: " + err + " · " + prev, "");
                    break;
                }
                // 1.3.7: si dice anche se le cause salvate da Android (DropBox, last_kmsg, pstore) si possono leggere
                set(it, OK, "scrive · " + (BlackBox.size() / 1024) + " kB su 128 · " + prev
                        + (BlackBox.END_CRASH.equals(BlackBox.prevEnd()) ? " ⚠" : "") + " · cause di Android: " + CausaAndroid.check(c),
                        String.valueOf(BlackBox.size()));
                break;
            }
            case "meteo": {
                // 1.3.0 (punto 4): fonte del meteo disponibile ✓ / —
                if (!new com.mg4.launcher.ui.Prefs(c).weather()) { set(it, ABSENT, "spento nelle impostazioni", ""); break; }
                // 1.3.1: con la fonte della posizione (mai la posizione) e i fornitori del sistema
                String pos = " · posizione: " + Weather.positionSource() + " · fornitori: " + Weather.providers();
                if (Weather.available()) set(it, OK, "fonte " + Weather.source() + " · aggiornato " + Weather.ageMinutes()
                        + " min fa · " + Weather.lastResult() + pos, "");
                else set(it, ABSENT, "nessun dato recente: " + Weather.lastResult() + pos + " (resta la temperatura; gelo/caldo dall'auto)", "");
                break;
            }
            case "tendina": {
                // 1.3.0 (punto 3): riquadri della tendina disponibili su questa auto
                set(it, com.mg4.launcher.ui.TopPanel.checkOk(c) ? OK : ABSENT, com.mg4.launcher.ui.TopPanel.checkText(c), "");
                break;
            }
            case "radioApp": {
                // 1.3.3 (blocco 3): cosa apre il tasto Radio (MG4 Radio se attiva, altrimenti l'originale)
                Object[] r = RadioApp.check(c);
                int k = (Integer) r[0];
                set(it, k < 0 ? ABSENT : OK, (String) r[1], "");
                break;
            }
            case "cartellaComune": {
                // 1.3.3 (blocco 1): cartella comune MG4 (loghi; preferiti/DAB solo SWI69/132): lettura e scrittura
                String[] r = SharedMg4.permissionCheck(c);
                set(it, "ok".equals(r[0]) ? OK : FAIL, r[1], "");
                break;
            }
            case "reteAggiornamenti": {
                // 1.3.2 (punto 2): in Wi-Fi gli scaricamenti grossi partono subito, con i dati dell'auto si chiede
                String net = NetGate.kind(c);
                set(it, NetGate.NONE.equals(net) ? ABSENT : OK, NetGate.checkText(c), "");
                break;
            }
            case "tendinaSistema": {
                // 1.3.2 (issue #57): all'apertura della tendina nessuna finestra della SystemUI (dock, barra di stato,
                // pannelli SAIC) deve comparire; esito dell'ultima apertura in questo avvio
                // 1.3.4: dalle impostazioni (interattivo) e con l'auto ferma in P, prova automatica di 20 aperture di fila
                if (interactive && v != null && v.gearNow() == VehicleClient.GEAR_P && Math.abs(v.speedNow()) < 1f) {
                    Object[] r = SystemPanels.openTest(OPEN_TEST_N);
                    int okN = (Integer) r[0], doneN = (Integer) r[1];
                    if (doneN == 0) set(it, SKIPPED, "prova non fatta: " + (r[2].toString().isEmpty() ? "la tendina non si è aperta" : r[2]), "");
                    else set(it, okN == doneN && doneN == OPEN_TEST_N ? OK : FAIL, SystemPanels.lastOpen(), okN + "/" + doneN);
                    break;
                }
                String last = SystemPanels.lastOpen();
                if (!new com.mg4.launcher.ui.Prefs(c).topSwipe()) set(it, SKIPPED, "tendina dall'alto spenta", "");
                else if (last == null) set(it, SKIPPED, "non provato: apri la tendina una volta e rifai il controllo", "");
                else set(it, SystemPanels.lastOpenOk() ? OK : FAIL, last, "");
                break;
            }
            case "temaFeste": {
                // 1.4.1 (punto 8): data, scelta, attivo come previsto
                Object[] r = com.mg4.launcher.ui.Festive.check(c);
                set(it, (Boolean) r[0] ? OK : FAIL, (String) r[1], "");
                break;
            }
            case "riquadroMappe": {
                // 1.3.4 (issue #59): app o proiezione nel riquadro mappe con la stessa scala nei due versi e niente tagliato
                String mis = com.mg4.launcher.ui.NavWindow.lastMeasure();
                // 1.4.3 (punto 5): AA/CarPlay nel riquadro nascosto in questa versione; per i navigatori come prima
                String hid = com.mg4.launcher.Features.PROJECTION_TILE ? "" : "Android Auto/CarPlay: — nascosto in questa versione · ";
                if (mis == null) set(it, SKIPPED, hid + "non provato: nessuna app nel riquadro mappe da quando il launcher è partito · "
                        + Diag.value("riquadro.misura"), "");
                else {
                    // 1.3.8 (punto 5): ✗ anche se la superficie video non coincide con lo schermo virtuale
                    // 1.4.1 (punto 1): ✓ con parte utile misurata, bande 0 e taglio 0 (riquadro B); ✗ con i numeri
                    String sup = com.mg4.launcher.ui.NavWindow.lastSurface();
                    String fit = com.mg4.launcher.ui.NavWindow.lastFit();
                    set(it, com.mg4.launcher.ui.NavWindow.lastMeasureOk() ? OK : FAIL, hid + (fit.isEmpty() ? "" : fit + " · ") + mis
                            + (sup == null ? "" : " · " + sup), "");
                }
                break;
            }
            case "dockSistema": {
                // 1.3.4: opzione «Nascondi sempre il dock di sistema» e valore di policy_control d'accordo con lei
                boolean on = new com.mg4.launcher.ui.Prefs(c).hideDock();
                String now;
                try {
                    now = DockHide.read(c);
                } catch (Throwable e) {
                    now = "?";
                }
                // 1.4.1 (punto 4): solo le parti del launcher (prima ✗ con il valore di altre app, SWI133 9c9c392c)
                boolean good = on ? DockHide.ourPartsIn(now) : !DockHide.applied(c);
                set(it, good ? OK : FAIL, DockHide.checkText(c), "");
                break;
            }
            case "climaMenu": {
                // 1.3.0 (punto 5): comandi del menu Clima che l'auto ha davvero
                String txt = com.mg4.launcher.ui.HomeView.climaMenuCheck(s);
                set(it, txt.startsWith("—") ? ABSENT : OK, txt, "");
                break;
            }
            case "telecameraIndicatori": {
                // 1.2.2 (PR #56 di lukeet332): anteprima laterale dell'app 360 nel riquadro auto, spenta di serie
                com.mg4.launcher.ui.Prefs pr = new com.mg4.launcher.ui.Prefs(c);
                if (!com.mg4.launcher.ui.IndicatorCam.bridgeInstalled(c)) { set(it, ABSENT, "nessuna app 360 con l'anteprima (com.drivehub.kamera, MG4 Vista com.mg4.cam360): la voce non compare", ""); break; }
                if (!pr.indCam()) { set(it, ABSENT, "spenta (di serie) · Impostazioni → Home", ""); break; }
                if (!pr.carPanel()) { set(it, ABSENT, "riquadro auto nascosto", ""); break; }
                String br = Diag.value("indicatore.bridge");
                String cam = Diag.value("indicatore.camera");
                // 1.3.0: un'app 360 senza il servizio di anteprima (o una versione che non ce l'ha) non è un guasto:
                // la funzione non è disponibile. ✗ solo se il collegamento c'è e non riesce o cade.
                if (br.contains("non disponibile")) {
                    set(it, ABSENT, "non disponibile (l'app 360 installata non ha l'anteprima) · ponte: " + br, "");
                    break;
                }
                boolean bad = br.contains("non riuscito") || br.contains("caduto");
                set(it, bad ? FAIL : OK, "ponte: " + br + " · riquadro: " + cam + " · " + Diag.value("barra.anteprima"), "");   // 1.3.4
                break;
            }
            case "ripresaAudio": {
                // 1.2.0 (issue #55, SWI69 #7/#8): ripresa solo ad auto accesa e al massimo una volta per viaggio
                int n = MediaClient.tripResumes();
                String last = MediaClient.tripLast();
                if (n > 1) set(it, FAIL, "ripresa scattata " + n + " volte nello stesso viaggio · " + last, "");
                else if (last.isEmpty()) set(it, ABSENT, "nessun viaggio seguito da quando il launcher è partito", "");
                else set(it, OK, "riprese in questo viaggio: " + n + " · " + last + " · " + VehicleClient.powerText(), "");
                break;
            }
            case "spegnimento": {
                // 1.0.6: SOLA LETTURA, non spegne niente: metodo del servizio veicolo presente sì/no
                // (getPowerModeSwitch vale 0 sulle auto e non decide più niente: si scrive solo nel log)
                int mode = v == null ? Integer.MIN_VALUE : v.powerModeSwitch();
                if (mode == Integer.MIN_VALUE) set(it, FAIL, "metodo setPowerModeSwitch presente: no (servizio non risponde)", "");
                else set(it, OK, "metodo setPowerModeSwitch presente: sì · getPowerModeSwitch " + mode
                        + " · marcia " + (s == null ? "?" : s.gearRaw) + " (si spegne solo in P e ferma)", "");
                break;
            }
            case "ready": {
                // 1.0.5: READY vero (getEngineState = SENSOR_EPTRDY), sola lettura
                int r = s == null ? Integer.MIN_VALUE : s.ready;
                if (r == Integer.MIN_VALUE) set(it, FAIL, "fonte getEngineState (SENSOR_EPTRDY) · leggibile no", "");
                else set(it, OK, "fonte getEngineState (SENSOR_EPTRDY) · valore " + r
                        + (r == 1 ? " (READY)" : r == 0 ? " (non in READY)" : " (sconosciuto)") + " · leggibile sì"
                        + " · accensione " + s.ignition + " · marcia " + s.gearRaw, String.valueOf(r));
                break;
            }
            case "animazione": {
                String wheel = com.mg4.launcher.ui.CarView.WHEEL_KEYS[new com.mg4.launcher.ui.Prefs(c).wheelIndex()];
                String color = com.mg4.launcher.ui.Prefs.CAR_COLORS[Math.max(0, Math.min(7,
                        c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).getInt("carColor", 5)))];
                boolean on = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE).getBoolean("animazioneRicarica", true);
                if (com.mg4.launcher.ui.ChargeAnimView.errors > 0) set(it, FAIL, "errori di riproduzione: " + com.mg4.launcher.ui.ChargeAnimView.errors
                        + " · " + ChargePack.state(), "");
                // 1.4.4 (punto 8E): il pacchetto deve corrispondere anche al cerchio scelto
                else if (ChargePack.complete(c, color, wheel)) set(it, OK, "pacchetto " + color + " " + wheel + " presente, uguale al cerchio scelto"
                        + (on ? "" : " (animazione spenta)"), "");
                else if (ChargePack.complete(c, color, ChargePackLogic.AERO)) set(it, ChargePack.failed() ? FAIL : ABSENT, "pacchetto del cerchio "
                        + wheel + " non ancora presente: in uso il ripiego aero17 · " + ChargePack.state(), "");
                else if (ChargePack.failed()) set(it, FAIL, ChargePack.state(), "");
                else set(it, ABSENT, "non ancora disponibile · " + ChargePack.state(), "");
                break;
            }
            case "usb": {
                List<String> ports = m == null ? null : m.usbPortsSeen();
                if (ports == null) {
                    set(it, FAIL, "servizio media non risponde", "");
                    break;
                }
                StringBuilder names = new StringBuilder();
                for (String port : ports) names.append(names.length() == 0 ? "" : " · ")
                        .append("usb3".equals(port) ? "USB 1" : "usb1".equals(port) ? "USB 2" : port);
                String note = " (SWI68: un solo lettore per le due porte, USB 2 non è una sorgente separata)";
                if (ports.isEmpty()) set(it, ABSENT, "nessuna chiavetta inserita" + note, "");
                else set(it, OK, "viste " + names + note, names.toString());
                break;
            }
            case "bluetooth": {
                if (m == null || !m.btLinked()) {
                    set(it, FAIL, "servizio Bluetooth musica non collegato", "");
                    break;
                }
                int st = m.btState();
                if (st != 2) set(it, ABSENT, "nessun telefono collegato in Bluetooth (stato " + st + ")", "");
                else set(it, OK, "telefono collegato · titoli da " + (MediaClient.btMetaSource.isEmpty() ? "— (aprire la sorgente Bluetooth)"
                        : MediaClient.btMetaSource) + " · " + Diag.value("media.bt.attesa"), "");
                break;
            }
            case "studioFinestrini": {
                // 1.3.7 (punto 8A): solo letture delle posizioni dei finestrini, una volta per accensione in P
                String w = Diag.value("studio.finestrini");
                if (!Studio.active(c)) set(it, ABSENT, "spento: 14 giorni passati", "");
                else if ("—".equals(w)) set(it, SKIPPED, "non ancora letto: accendi l'auto in P e rifai il controllo", "");
                else set(it, w.contains("errore") || w.contains("non collegato") ? FAIL : OK, w, "");
                break;
            }
            case "studioClima": {
                // 1.3.7 (punto 8B): schermata clima nei primi 60 s dall'accensione (solo osservazione)
                String w = Diag.value("studio.climaAvvio");
                if (!Studio.active(c)) set(it, ABSENT, "spento: 14 giorni passati", "");
                else if (!Studio.familyA(c)) set(it, ABSENT, "non disponibile: SystemUI senza pannello clima «hvac page»", "");
                else if ("—".equals(w)) set(it, SKIPPED, "non ancora osservato: serve un'accensione con il launcher già partito", "");
                else set(it, OK, w, "");
                break;
            }
            case "gesti": {
                // 1.3.8 (punto 3): accesi una volta a tutti, poi la scelta dell'utente; mai sopra telecamere e retromarcia
                com.mg4.launcher.ui.Prefs gp = new com.mg4.launcher.ui.Prefs(c);
                String st = BottomSwipe.gesturesState(c);
                set(it, gp.gesturesOnceDone() ? OK : FAIL, (gp.gesturesOnceDone() ? "accesi una volta (1.3.8) · " : "accensione di serie NON fatta · ")
                        + st + " · bordo basso adesso: " + Diag.value("home.gesto"), "");
                break;
            }
            case "ricaricaWireless": {
                Object[] r = WirelessCharge.check(c);
                set(it, (Boolean) r[0] ? OK : ABSENT, (String) r[1], "");
                break;
            }
            case "tendinaClima": {
                Object[] r = HvacAutoClose.check(c);
                set(it, (Boolean) r[0] ? OK : ABSENT, (String) r[1], "");
                break;
            }
            case "retromarcia": {
                Object[] r = RetroNet.check(c);
                set(it, (Boolean) r[0] ? OK : FAIL, (String) r[1], "");
                break;
            }
            case "camSicurezza": {
                // 1.4.2 (punto 1g): ✓ se la telecamera è pronta o è stata riparata; ✗ se resta un problema
                Object[] r = CameraGuard.selfCheck(c);
                set(it, (Boolean) r[0] ? OK : FAIL, (String) r[1], "");
                break;
            }
            case "retroAvvio": {
                // 1.4.0 (punto 1e): ✓ se nell'ultima settimana il launcher non è mai venuto davanti sopra una telecamera
                Object[] r = Front.checkOverCamera(c);
                set(it, (Boolean) r[0] ? OK : FAIL, (String) r[1], "");
                break;
            }
            case "profiliAcc": {
                // 1.4.4 (punto 1): ACC/TJA dai profili: automatici in marcia rimandati alla P, scelti a mano subito, mai in R
                String last = Diag.value("profilo.accTja");
                boolean rule = !DriveProfiles.accStopped(Float.NaN, VehicleClient.GEAR_P) && DriveProfiles.accStopped(0f, VehicleClient.GEAR_P)
                        && !DriveProfiles.accStopped(0f, VehicleClient.GEAR_R) && !DriveProfiles.accStopped(20f, VehicleClient.GEAR_P);
                if (!rule) set(it, FAIL, "regola «ferma in P» non rispettata", "");
                else if (last == null || last.isEmpty()) set(it, SKIPPED, "regola ✓ · nessun profilo con ACC/TJA applicato da questo avvio", "");
                else set(it, OK, "regola ✓ · ultimo: " + last, "");
                break;
            }
            case "retroCorrezioni": {
                // 1.4.4 (punto 2): correzioni portate dalle varianti (marce 1–4, R→D→R, ricontrollo, accensione vera)
                Object[] r = fixesCheck();
                set(it, (Boolean) r[0] ? OK : FAIL, (String) r[1], "");
                break;
            }
            case "tasto360": {
                // 1.4.4 (punto 3): il tasto 360 apre solo la scelta «Telecamera», senza ripiego
                String last = Diag.value("barra.tasto360");
                if (last == null || last.isEmpty()) set(it, SKIPPED, "non provato: premi il tasto 360 e rifai il controllo · ripiego sull'originale tolto", "");
                else if (last.contains("nessun ripiego")) set(it, FAIL, "l'app scelta non si è aperta (scegli Originale in Impostazioni › Auto › Telecamera) · " + last, "");
                else set(it, OK, "ultimo: " + last + " · nessun ripiego sull'originale", "");
                break;
            }
            case "riquadroAa": {
                // 1.4.4 (punto 4): Android Auto nel riquadro mappe solo tramite MG4 Link
                boolean inst = com.mg4.launcher.ui.AaTile.available(c);
                boolean on = new com.mg4.launcher.ui.Prefs(c).aaMg4Link();
                String last = Diag.value("riquadro.aa");
                String tail = last == null || last.isEmpty() ? "" : " · ultimo: " + last;
                if (!inst) set(it, ABSENT, "MG4 Link (com.allgo.app.androidauto, servizio del riquadro) non installata: scheda della musica" + tail, "");
                else if (!on) set(it, OK, "MG4 Link installata · voce spenta: scheda della musica" + tail, "");
                else if (com.mg4.launcher.ui.AaTile.gaveUpNow()) set(it, FAIL, "MG4 Link non ha risposto dopo il nuovo tentativo: scheda della musica fino al prossimo collegamento" + tail, "");
                else set(it, OK, "MG4 Link installata · voce accesa · con Android Auto collegato si usa il riquadro" + tail, "");
                break;
            }
            case "storeIncluso": {
                // 1.4.4 (punto 5): MG4 Store dentro l'APK (ultima versione al momento della compilazione)
                Object[] b = StoreSetup.bundled(c);
                if (b == null) set(it, FAIL, "nessuno Store dentro il launcher", "");
                else set(it, OK, "MG4 Store " + b[1] + " incluso (" + b[2] + " byte)", String.valueOf(b[1]));
                break;
            }
            case "suoni": {
                // 1.4.4 (punto 7, PR #73): click e jingle; il blocco si LEGGE soltanto (0x11403800), nessun comando all'auto
                com.mg4.launcher.ui.Prefs pr = new com.mg4.launcher.ui.Prefs(c);
                String lock = Diag.value("auto.blocco");
                set(it, OK, "click dei comandi " + (com.mg4.launcher.ui.Prefs.CLICK_OFF.equals(pr.clickStyle()) ? "spenti" : "moderni")
                        + " · blocco e sblocco " + pr.jingleStyle() + " · stato blocco " + DoorLock.state()
                        + " · porte " + (DoorLock.availability() > 0 ? "lette (0x11403800)" : DoorLock.availability() < 0 ? "non disponibili: voce nascosta" : "non ancora lette")
                        + (lock == null || lock.isEmpty() ? "" : " · " + lock) + " · in chiamata e in marcia silenzio", "");
                break;
            }
            case "immagineAuto": {
                // 1.4.4 (punto 8): immagine car_<colore>_<cerchio> caricata e cerchio scritto per le altre app
                com.mg4.launcher.ui.Prefs pr = new com.mg4.launcher.ui.Prefs(c);
                String want = com.mg4.launcher.ui.CarView.imageName(pr.carColorIndex(), pr.wheelIndex());
                String got = com.mg4.launcher.ui.CarView.loadedImage();
                String wheel = com.mg4.launcher.ui.CarView.WHEEL_KEYS[pr.wheelIndex()];
                String sys = CarColorShare.wheelInSystem(c);
                boolean ok = want.equals(got) && wheel.equals(sys);
                set(it, ok ? OK : got.isEmpty() ? SKIPPED : FAIL, "scelta " + want + " · caricata " + (got.isEmpty() ? "nessuna (home non ancora disegnata)" : got)
                        + " · mg4_car_wheel " + (sys == null ? "non leggibile" : sys), "");
                break;
            }
            case "icona": {
                // 1.4.4 (punto 9): le due icone (scura = android:icon, chiara = meta-data mg4.icona_giorno) e quella del tema in uso
                Object[] r = iconCheck(c);
                set(it, (Boolean) r[0] ? OK : FAIL, (String) r[1], "");
                break;
            }
            case "systemui": {
                // 1.3.7 (punto 9): verifica.systemui
                Object[] r = Studio.check(c);
                set(it, (Boolean) r[0] ? OK : ABSENT, (String) r[1], "");
                break;
            }
            case "radioTocco": {
                // 1.3.7: l'ultimo tocco sull'elenco stazioni ha fatto partire proprio quella stazione (riletta dopo 2 s)
                String tap = MediaClient.lastTap();
                if (tap == null) set(it, SKIPPED, "non provato: tocca una stazione dell'elenco e rifai il controllo", "");
                else set(it, MediaClient.lastTapOk() ? OK : FAIL, tap, "");
                break;
            }
            case "homeRadio": {
                // 1.3.5 (come SWI69 0.6.5): ritorni nella home con la radio in onda (stazione letta dopo il ritorno e 3 s
                // dopo, nessuna chiamata in più). ✓ con almeno 10 ritorni e nessun cambio; ✗ se è cambiata; altrimenti non provato.
                if (m == null) {
                    set(it, ABSENT, "media non avviato", "");
                    break;
                }
                Object[] r = m.homeReturnStats();
                int n = (Integer) r[0], ch = (Integer) r[1];
                if (ch > 0) set(it, FAIL, ch + " cambi di stazione su " + n + " ritorni nella home (ultimo: " + r[2] + ")", "");
                else if (n >= 10) set(it, OK, n + " ritorni nella home con la radio in onda, stazione sempre la stessa", "");
                else set(it, SKIPPED, "non provato: " + n + " ritorni su 10 con la radio in onda", "");
                break;
            }
            case "stazioni": {
                if (m != null && !m.radioLinked() && m.oldRadio()) {
                    set(it, ABSENT, "servizio radio non avviato (firmware vecchio): elenco non letto", "");
                    break;
                }
                if (m == null || !m.radioLinked()) {
                    set(it, FAIL, "servizio radio non ancora collegato", "");   // si aspetta (WAIT_KEYS) fino a 120 s
                    break;
                }
                // 1.0.4 (punto C2): l'elenco può arrivare dopo l'avvio del controllo: si aspetta fino a 30 s
                MediaClient.State ms = m.last();
                long until = android.os.SystemClock.uptimeMillis() + 30_000;
                while ((ms.stations == null || ms.stations.isEmpty()) && (ms.favorites == null || ms.favorites.isEmpty())
                        && android.os.SystemClock.uptimeMillis() < until) {
                    Thread.sleep(1000);
                    ms = m.last();
                }
                int n = ms.stations == null ? 0 : ms.stations.size();
                int f = ms.favorites == null ? 0 : ms.favorites.size();
                // 1.3.3 (blocco 2): con quale tabella dei codici sono state lette stazione ed elenco (solo letture)
                String elenco = Diag.value("radio.elenco") + " · stazione in onda " + (ms.radioFreq == null || ms.radioFreq.isEmpty() ? "non letta" : "letta")
                        + " · tabella " + Diag.value("radio.codici");
                if (n > 0 || f > 0) set(it, OK, n + " stazioni · " + f + " preferiti · " + elenco, String.valueOf(Math.max(n, f)));
                // 1.0.7: elenco vuoto = nessuna stazione salvata (o radio non ancora partita del tutto): mai ✗
                else set(it, SKIPPED, "nessuna stazione salvata (o elenco non ancora arrivato: aprire la Radio e fare una ricerca) · " + elenco, "0");
                break;
            }
            case "tastiVolante": {
                if (!interactive) {
                    set(it, SKIPPED, "saltata (controllo automatico: serve premere un tasto)", "");
                    break;
                }
                final int[] seen = {-1};
                Object lock = new Object();
                WheelKeys.setProbe((code, down, lp) -> {
                    if (WheelKeys.direction(code) != 0) synchronized (lock) {
                        seen[0] = code;
                        lock.notifyAll();
                    }
                });
                try {
                    for (int sec = 10; sec > 0 && seen[0] < 0; sec--) {
                        int left = sec;
                        if (p != null) main.post(() -> p.onKeysCountdown(left));
                        synchronized (lock) {
                            if (seen[0] < 0) lock.wait(1000);
                        }
                    }
                } finally {
                    WheelKeys.setProbe(null);
                    if (p != null) main.post(() -> p.onKeysCountdown(0));
                }
                if (seen[0] > 0) set(it, OK, "visto KEY_CODE " + seen[0] + " (" + WheelKeys.name(seen[0]) + ")", WheelKeys.name(seen[0]));
                // 1.3.0: nessun tasto premuto in 10 s = prova non fatta (come i fari), non un errore
                else set(it, SKIPPED, "non provato: nessun tasto avanti/indietro premuto in 10 s · " + Diag.value("media.tastiVolante"), "");
                break;
            }
            case "tastoClima": {
                boolean app = installed(c, "com.saicmotor.hmi.hvac") || installed(c, "com.mg4.clima");
                boolean panel = SysHvacPanel.supported(c);
                if (app || panel) set(it, OK, "apre " + (app ? "l'app Clima (o MG4 Clima)" : "il pannello clima di sistema"), "");
                else set(it, ABSENT, "né app Clima né pannello di sistema", "");
                break;
            }
            case "sediliVolante": {
                if (s == null) {
                    set(it, FAIL, "servizio veicolo non collegato", "");
                    break;
                }
                String cfg = "sedile sinistro " + (s.seatLeft >= 0 ? "sì" : "no") + " · sedile destro " + (s.seatRight >= 0 ? "sì" : "no")
                        + " · volante " + (s.wheelHeat >= 0 ? "sì" : "no");
                boolean any = s.seatLeft >= 0 || s.seatRight >= 0 || s.wheelHeat >= 0;
                set(it, any ? OK : ABSENT, cfg, "");
                break;
            }
            case "aggiornamento":
            case "avvisi": {
                String[] r = remote();
                // 1.3.0: senza internet non è un guasto del launcher → "—"; ✗ solo con internet e file non letto
                boolean net = online(c);
                // 1.4.0 (punto 6, SWI133 c7983a3c): vale l'esito dell'ULTIMO tentativo. Se la prova di adesso non riesce ma
                // il controllo da remoto è riuscito nell'ultima ora (all'avvio la rete spesso non è ancora pronta), ✓
                long hour = 3600_000L, nowMs = System.currentTimeMillis();
                java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US);
                if ("aggiornamento".equals(it.key)) {
                    if (r[0] != null) set(it, OK, "latest.json letto: versione " + r[0], r[0]);
                    else if (Updater.lastOkAt > 0 && nowMs - Updater.lastOkAt < hour)
                        set(it, OK, "latest.json letto alle " + hm.format(new java.util.Date(Updater.lastOkAt)) + " (ultimo tentativo riuscito): versione "
                                + Updater.lastOkVersion + " · la prova di adesso non è riuscita", Updater.lastOkVersion);
                    else set(it, net ? FAIL : ABSENT, net ? "latest.json non letto con internet presente" : "senza internet: latest.json non letto", "");
                } else {
                    if (r[1] != null) set(it, OK, "avvisi.json letto: " + r[1] + " avvisi", r[1]);
                    else if (Updater.lastNoticesOkAt > 0 && nowMs - Updater.lastNoticesOkAt < hour)
                        set(it, OK, "avvisi.json letto alle " + hm.format(new java.util.Date(Updater.lastNoticesOkAt)) + " (ultimo tentativo riuscito): "
                                + Updater.lastNoticesN + " avvisi · la prova di adesso non è riuscita", String.valueOf(Updater.lastNoticesN));
                    else set(it, net ? FAIL : ABSENT, net ? "avvisi.json non letto con internet presente" : "senza internet: avvisi.json non letto", "");
                }
                break;
            }
            case "log": {
                if (!LogUploader.configured()) {
                    set(it, FAIL, "invio non configurato in questa versione (manca la chiave o l'indirizzo del ponte)", "");
                    break;
                }
                boolean on = logs == null || logs.enabled();
                String st = LogUploader.status();
                // 1.1.0: senza internet (DNS "Unable to resolve host", nessuna rete) non è un errore del launcher
                boolean noNet = st != null && (st.startsWith("offline") || st.contains("resolve host") || st.contains("UnknownHost"));
                // 1.2.0 (punto 6): conta l'esito dell'ultimo invio VERO (risposta del ponte), non lo stato del momento:
                // prima un errore vecchio o un tentativo in coda segnava ✗ anche dopo un invio riuscito
                int last = LogUploader.lastSendOk();
                String detail = "ultimo invio: " + (last < 0 ? "nessuno ancora" : (last == 1 ? "riuscito (" : "NON riuscito (") + LogUploader.lastSendText() + ")")
                        + " · stato: " + (st == null || st.isEmpty() ? "—" : st);
                // 1.4.1 (punto 6): un errore 5xx è del ponte (server), di passaggio: i log restano in coda e il prossimo
                // invio li manda; ✗ solo per un errore del launcher (es. chiave rifiutata)
                boolean server = last == 0 && serverError(LogUploader.lastSendText()) || last != 1 && st != null && serverError(st);
                if (!on) set(it, ABSENT, "invio spento dall'utente", "");
                else if (last == 1) set(it, OK, detail, "");
                else if (server) set(it, ABSENT, "errore di passaggio del ponte (server): i log restano in coda e partono al prossimo invio"
                        + (LogUploader.everOk() ? " · un invio di questo avvio è già riuscito" : "") + " · " + detail, "");
                else if (noNet || st != null && st.startsWith("connessione lenta")) set(it, ABSENT, "senza internet o connessione lenta: i log restano in coda · " + detail, "");
                else if (last == 0) set(it, FAIL, detail, "");
                else set(it, OK, detail, "");
                break;
            }
            default:
                set(it, SKIPPED, "", "");
        }
    }

    /** 1.4.1: errore 5xx del ponte (es. «ponte 502», «errore 503»). */
    static boolean serverError(String t) {
        return t != null && t.matches("(?s).*\\b5\\d\\d\\b.*");
    }

    private static String[] remoteCache;
    private static long remoteAt;

    /** latest.json e avvisi.json letti una volta per controllo (sola lettura). */
    private static synchronized String[] remote() {
        long now = android.os.SystemClock.uptimeMillis();
        boolean failed = remoteCache != null && (remoteCache[0] == null || remoteCache[1] == null);
        if (remoteCache == null || failed || now - remoteAt > 30_000) {
            remoteCache = Updater.probeRemote();
            remoteAt = now;
        }
        return remoteCache;
    }

    /** Momento dell'installazione o dell'ultimo aggiornamento del launcher (0 se non leggibile). */
    static long installTime(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Rete con internet verificato dal sistema. */
    static boolean online(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.Network n = cm == null ? null : cm.getActiveNetwork();
            android.net.NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            return nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Throwable e) {
            return true;   // nel dubbio non si nasconde un errore vero
        }
    }

    private static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ---- controllo automatico dopo un aggiornamento --------------------------------------------

    private static final String K_DONE_FOR = "controlloFattoPer";

    /** Se questa versione non è ancora stata controllata, il controllo silenzioso parte 60 s dopo. */
    public static void scheduleAfterUpdate(Context ctx, String version) {
        Context c = ctx.getApplicationContext();
        android.content.SharedPreferences sp = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
        if (version.equals(sp.getString(K_DONE_FOR, ""))) return;
        main.postDelayed(() -> {
            if (version.equals(sp.getString(K_DONE_FOR, "")) || running) return;
            sp.edit().putString(K_DONE_FOR, version).apply();
            run(c, false, null);
        }, 60_000);
    }

    /** 1.4.4 (punto 2): prova delle regole portate dalle varianti, con le stesse classi dell'app (nessun comando all'auto). */
    static Object[] fixesCheck() {
        StringBuilder sb = new StringBuilder();
        boolean ok = true;
        boolean gears = !RetroLogic.validGear(0) && !RetroLogic.validGear(5) && !RetroLogic.validGear(-1) && RetroLogic.validGear(RetroLogic.REVERSE);
        ok &= gears;
        sb.append("marce valide solo 1–4 ").append(gears ? "✓" : "✗");
        RetroLogic L = new RetroLogic();
        L.gear(RetroLogic.REVERSE, 0);
        L.top("cam", true, false, false, 100);
        L.gear(4, 1000);
        RetroLogic.Ended first = L.ended();
        L.gear(RetroLogic.REVERSE, 1100);
        boolean fast = L.newReverseSince(first) && L.endedNow(first) == first && first.seen.contains("cam") && L.reverse();
        ok &= fast;
        sb.append(" · R→D→R veloce ").append(fast ? "✓" : "✗");
        RetroLogic M = new RetroLogic();
        M.gear(RetroLogic.REVERSE, 0);
        M.top("cam", true, false, false, 100);
        M.gear(4, 1000);
        M.launcherResumedOutsideReverse(false);
        M.gear(RetroLogic.REVERSE, 5000);
        boolean clean = M.responder.isEmpty();
        ok &= clean;
        sb.append(" · stato pulito a fine R ").append(clean ? "✓" : "✗");
        boolean re = RetroLogic.recheckAction(false, 500, 0) == RetroLogic.RECHECK_AGAIN
                && RetroLogic.recheckAction(false, 500, RetroLogic.RECHECK_MAX) == RetroLogic.RECHECK_LEAVE;
        ok &= re;
        sb.append(" · ricontrollo ").append(re ? "✓" : "✗");
        int cyc;
        synchronized (CameraGuard.IGN) {
            cyc = CameraGuard.IGN.cycle();
        }
        sb.append(" · accensioni dell'auto da questo avvio ").append(cyc);
        for (String k : new String[]{"retro.marciaScartata", "retro.rVeloce", "retro.ricontrollo"}) {
            String v = Diag.value(k);
            if (v != null && !v.isEmpty()) sb.append(" · ").append(k).append(": ").append(v);
        }
        return new Object[]{ok, sb.toString()};
    }

    /** 1.4.4 (punto 9, dalla SWI133 0.6.3): {ok, «scura ✓ · chiara ✓ · tema in uso giorno|notte · mostrata chiara|scura»}. */
    static Object[] iconCheck(Context c) {
        boolean dark = false, light = false, meta = false;
        try {
            dark = c.getDrawable(R.drawable.ic_launcher) != null;
        } catch (Throwable ignored) {
        }
        try {
            light = c.getDrawable(R.drawable.ic_launcher_giorno) != null;
        } catch (Throwable ignored) {
        }
        try {
            android.content.pm.ApplicationInfo ai = c.getPackageManager().getApplicationInfo(c.getPackageName(),
                    android.content.pm.PackageManager.GET_META_DATA);
            meta = ai.metaData != null && ai.metaData.getInt("mg4.icona_giorno") == R.drawable.ic_launcher_giorno;
        } catch (Throwable ignored) {
        }
        boolean day;
        try {
            day = com.mg4.launcher.ui.Theme.wouldBeDay(c, new com.mg4.launcher.ui.Prefs(c));
        } catch (Throwable e) {
            day = false;
        }
        boolean shownLight = com.mg4.launcher.ui.Theme.appIcon(day) == R.drawable.ic_launcher_giorno;
        String d = "scura " + (dark ? "✓" : "✗") + " · chiara " + (light && meta ? "✓" : light ? "✗ (meta-data mg4.icona_giorno mancante)" : "✗")
                + " · tema in uso " + (day ? "giorno" : "notte") + " · mostrata " + (shownLight ? "chiara" : "scura");
        return new Object[]{dark && light && meta, d};
    }
}
