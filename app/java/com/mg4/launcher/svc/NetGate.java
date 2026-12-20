// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 1.3.2 (punto 2, regola di Ernesto per tutte le app MG4): gli scaricamenti grossi (aggiornamento del launcher,
 * pacchetti dell'animazione di ricarica, pacchetti dei loghi) partono subito in Wi-Fi; con la connessione dati
 * dell'auto si chiede prima, con il peso vero del file.
 * <ul>
 *   <li>Wi-Fi = rete con TRANSPORT_WIFI (o Ethernet) e NOT_METERED; tutto il resto (dati, hotspot a consumo, rete non
 *   riconosciuta) conta come dati;</li>
 *   <li>"Aspetta il Wi-Fi": non si richiede a ogni controllo; si riparte da soli appena arriva il Wi-Fi; la domanda
 *   torna al massimo una volta al giorno; i pulsanti delle impostazioni chiedono sempre;</li>
 *   <li>aggiornamento obbligatorio ("minima"): stessa domanda, con l'avviso più forte;</li>
 *   <li>le cose piccole (latest.json, avvisi.json, indici, meteo, log) non passano di qui.</li>
 * </ul>
 * Log aggiornamenti.rete: rete, cosa, peso, scelta.
 */
public final class NetGate {
    public static final String WIFI = "wifi", DATA = "dati", NONE = "nessuna";
    static final long ASK_AGAIN_MS = 24 * 60 * 60_000L;
    private static final String PREF = "mg4launcher", K_WAIT = "retiAttesa.";

    /** Domanda all'utente (MainActivity, solo con il launcher davanti). */
    public interface Asker {
        void ask(String what, long bytes, boolean important, Runnable now, Runnable waitWifi);
    }

    private static volatile Asker asker;
    private static final Map<String, Runnable> PENDING = new LinkedHashMap<>();
    private static final java.util.Set<String> GRANTED = new java.util.HashSet<>();
    /**
     * Domande aperte adesso (una sola per cosa, anche se i controlli si ripetono), con l'ora in cui sono state fatte.
     * 1.3.3: una domanda sparita senza risposta (per esempio la home ricostruita dopo un cambio di tema) dopo 10 minuti
     * si può rifare; prima restava "aperta" fino al riavvio del launcher.
     */
    private static final java.util.Map<String, Long> ASKING = new java.util.HashMap<>();
    static final long ASK_OPEN_MS = 10 * 60_000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean watching;
    private static volatile String lastChoice = "—";
    /** Solo per le prove: rete finta al posto di quella vera. */
    static volatile String testKind;

    private NetGate() {}

    public static void setAsker(Asker a) {
        asker = a;
    }

    /** Rete attiva adesso: wifi, dati o nessuna. Se non si capisce: dati (si chiede). */
    public static String kind(Context c) {
        String t = testKind;
        if (t != null) return t;
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return DATA;
            Network n = cm.getActiveNetwork();
            if (n == null) return NONE;
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc == null) return DATA;
            boolean wifi = nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            return wifi && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ? WIFI : DATA;
        } catch (Throwable e) {
            return DATA;
        }
    }

    /** Peso leggibile: "12,3 MB", "850 kB", "peso non noto". */
    public static String size(long bytes) {
        if (bytes <= 0) return com.mg4.launcher.L.s(com.mg4.launcher.R.string.net_size_unknown);
        if (bytes < 1_000_000) return Math.max(1, bytes / 1000) + " kB";
        return String.format(Locale.ITALY, "%.1f MB", bytes / 1_000_000.0);
    }

    /**
     * Si può scaricare adesso? true in Wi-Fi o se l'utente ha già detto "Scarica ora" per questa cosa. Altrimenti
     * chiede (o, se ha già detto "Aspetta il Wi-Fi" da meno di un giorno, aspetta in silenzio) e richiama retry quando
     * si può: dopo "Scarica ora" o all'arrivo del Wi-Fi. byUser = pulsante premuto adesso: si chiede sempre.
     *
     * @param key  cosa, per ricordare la scelta (es. "launcher 1.3.2", "ricarica Black Pearl", "loghi IT")
     * @param what testo per la domanda e il log
     */
    public static boolean allowed(Context ctx, String key, String what, long bytes, boolean important, boolean byUser, Runnable retry) {
        Context c = ctx.getApplicationContext();
        String net = kind(c);
        String head = net + " · " + what + " · " + size(bytes);
        if (WIFI.equals(net)) {
            synchronized (PENDING) {
                PENDING.remove(key);
            }
            prefs(c).edit().remove(K_WAIT + key).apply();
            log(head + " · subito (Wi-Fi)");
            return true;
        }
        synchronized (GRANTED) {
            if (GRANTED.contains(key)) {
                log(head + " · scarica ora (scelto dall'utente)");
                return true;
            }
        }
        if (NONE.equals(net)) {
            log(head + " · nessuna rete: si riprova più tardi");
            waitWifi(c, key, retry);
            return false;
        }
        long asked = prefs(c).getLong(K_WAIT + key, 0);
        if (!byUser && asked > 0 && System.currentTimeMillis() - asked < ASK_AGAIN_MS) {
            log(head + " · aspetta il Wi-Fi (scelto dall'utente, si richiede tra " + hoursLeft(asked) + " h)");
            waitWifi(c, key, retry);
            return false;
        }
        Asker a = asker;
        if (a == null) {
            log(head + " · launcher non davanti: aspetto il Wi-Fi (si chiede alla prossima occasione)");
            waitWifi(c, key, retry);
            return false;
        }
        synchronized (ASKING) {
            Long open = ASKING.get(key);
            if (open != null && System.currentTimeMillis() - open < ASK_OPEN_MS) {
                waitWifi(c, key, retry);
                return false;   // la domanda è già sullo schermo
            }
            ASKING.put(key, System.currentTimeMillis());
        }
        log(head + " · chiesto all'utente" + (important ? " (aggiornamento importante)" : ""));
        MAIN.post(() -> a.ask(what, bytes, important, () -> {
            synchronized (ASKING) {
                ASKING.remove(key);
            }
            synchronized (GRANTED) {
                GRANTED.add(key);
            }
            prefs(c).edit().remove(K_WAIT + key).apply();
            lastChoice = "scarica ora (" + what + ")";
            log(head + " · scelta: scarica ora");
            if (retry != null) retry.run();
        }, () -> {
            synchronized (ASKING) {
                ASKING.remove(key);
            }
            prefs(c).edit().putLong(K_WAIT + key, System.currentTimeMillis()).apply();
            lastChoice = "aspetta il Wi-Fi (" + what + ")";
            log(head + " · scelta: aspetta il Wi-Fi");
            waitWifi(c, key, retry);
        }));
        return false;
    }

    /** "Scarica ora" valido solo una volta: si toglie a scaricamento finito (o fallito). */
    public static void done(String key) {
        synchronized (GRANTED) {
            GRANTED.remove(key);
        }
    }

    private static long hoursLeft(long asked) {
        return Math.max(1, (ASK_AGAIN_MS - (System.currentTimeMillis() - asked) + 3_599_999L) / 3_600_000L);
    }

    private static void waitWifi(Context c, String key, Runnable retry) {
        if (retry == null) return;
        synchronized (PENDING) {
            PENDING.put(key, retry);
        }
        watch(c);
    }

    /** All'arrivo del Wi-Fi si fanno partire le cose in attesa (una volta ciascuna). */
    private static synchronized void watch(Context c) {
        if (watching || testKind != null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkRequest req = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED).build();
            cm.registerNetworkCallback(req, new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network n) {
                    MAIN.postDelayed(() -> runPending(c, "arrivato il Wi-Fi"), 5_000);
                }
            });
            watching = true;
        } catch (Throwable e) {
            log("attesa del Wi-Fi non attiva: " + e.getClass().getSimpleName());
        }
    }

    /** Fa partire tutto quello che aspettava (anche dalle prove). */
    static void runPending(Context c, String why) {
        if (!WIFI.equals(kind(c))) return;
        Map<String, Runnable> todo;
        synchronized (PENDING) {
            if (PENDING.isEmpty()) return;
            todo = new LinkedHashMap<>(PENDING);
            PENDING.clear();
        }
        log(why + ": parto con " + android.text.TextUtils.join(", ", todo.keySet()));
        for (Runnable r : todo.values()) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    /** In attesa del Wi-Fi (per il Controllo funzioni). */
    public static String pending() {
        synchronized (PENDING) {
            return PENDING.isEmpty() ? "niente" : android.text.TextUtils.join(", ", PENDING.keySet());
        }
    }

    /** Testo del Controllo funzioni "Rete per gli aggiornamenti". null in caso di errore. */
    public static String checkText(Context c) {
        String net = kind(c);
        String what = WIFI.equals(net) ? "Wi-Fi: scaricamenti subito" : DATA.equals(net) ? "dati dell'auto: si chiede prima di scaricare"
                : "nessuna rete";
        return "rete " + net + " (" + what + ") · in attesa del Wi-Fi: " + pending() + " · ultima scelta: " + lastChoice;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static void log(String s) {
        Diag.put("aggiornamenti.rete", s);
    }

    /**
     * Scaricamento con ripresa: se c'è già una parte del file si chiede solo il resto (Range); se il server non lo
     * permette (risposta 200) si riparte da zero. size &gt; 0: il file completo ha questa dimensione.
     */
    public static void fetchResume(String url, File part, long size, String ua, int readTimeoutMs) throws Exception {
        long have = part.isFile() ? part.length() : 0;
        if (size > 0 && have > size) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            have = 0;
        }
        if (size > 0 && have == size) return;
        String u = url;
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
            con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(15_000);
            con.setReadTimeout(readTimeoutMs);
            con.setRequestProperty("User-Agent", ua);
            con.setRequestProperty("Cache-Control", "no-cache");
            if (have > 0) con.setRequestProperty("Range", "bytes=" + have + "-");
            int code = con.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = con.getHeaderField("Location");
                con.disconnect();
                if (loc == null) throw new java.io.IOException("redirect senza indirizzo");
                u = new URL(new URL(u), loc).toString();
                continue;
            }
            if (code == 416) {   // la parte è già completa (o sbagliata): lo decide il controllo dopo
                con.disconnect();
                return;
            }
            if (code != 200 && code != 206) {
                con.disconnect();
                throw new java.io.IOException("HTTP " + code);
            }
            boolean append = code == 206;
            try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(part, append)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } finally {
                con.disconnect();
            }
            return;
        }
        throw new java.io.IOException("troppi redirect");
    }

    /** Solo per le prove. */
    static void resetForTest() {
        synchronized (PENDING) {
            PENDING.clear();
        }
        synchronized (GRANTED) {
            GRANTED.clear();
        }
        synchronized (ASKING) {
            ASKING.clear();
        }
        asker = null;
        lastChoice = "—";
        testKind = null;
    }
}
