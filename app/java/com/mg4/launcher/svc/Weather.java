// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * 1.3.0 (punto 4): meteo accanto alla temperatura esterna.
 * <p>
 * Fonti, nell'ordine:
 * <ol>
 *   <li>l'app meteo di serie del firmware (com.saicmotor.weathers, R69: app "weather_overseas_eh32"): quando aggiorna
 *   manda a tutti il broadcast "com.saicmotor.weather" con un JSON (temperatura, codice icona AccuWeather, descrizione,
 *   città). Il launcher ascolta e prende SOLO il codice dell'icona (la città non si legge né si scrive);</li>
 *   <li>altrimenti Open-Meteo (gratuito, senza chiave): posizione approssimativa arrotondata a 0,1° (circa 10 km),
 *   mai salvata dal meteo, mai nei log, mai mandata altrove. Ogni 30 minuti e all'accensione dello schermo, solo con
 *   internet. 1.3.1: la posizione si chiede al sistema con UNA richiesta singola (fornitore "rete", o GPS se la rete non
 *   c'è; al massimo 30 s, poi si smette di ascoltare); se non arriva si usa quella che il launcher tiene per il tema dal sole.
 *   Nel log solo la fonte ("posizione: sistema / giorno-notte / nessuna").</li>
 * </ol>
 * Senza dati recenti (più di 2 ore) l'icona sparisce e resta la temperatura come prima. Gelo (sotto 3 °C) e caldo
 * (sopra 32 °C) si decidono dalla temperatura esterna dell'auto, anche senza internet.
 * <p>
 * Log "meteo": fonte, esito, icona scelta. Mai la posizione, neanche arrotondata.
 */
public final class Weather {
    /** Icone (stesso ordine delle immagini di riferimento). */
    public static final int NONE = -1, CLEAR = 0, CLEAR_NIGHT = 1, PARTLY = 2, CLOUDY = 3, RAIN = 4, STORM = 5, SNOW = 6,
            FOG = 7, WIND = 8, FROST = 9, HOT = 10;
    public static final String[] NAMES = {"sereno", "sereno (notte)", "poco nuvoloso", "nuvoloso", "pioggia", "temporale",
            "neve", "nebbia", "vento forte", "gelo", "caldo"};
    static final long STALE_MS = 2 * 3600_000L, EVERY_MS = 30 * 60_000L;
    public static final float FROST_BELOW = 3f, HOT_ABOVE = 32f;
    static final String SAIC_ACTION = "com.saicmotor.weather";

    public interface Listener {
        void onWeather();
    }

    private static volatile int base = NONE;
    private static volatile boolean night;
    private static volatile long at;          // elapsedRealtime dell'ultimo dato buono (0 = nessuno)
    private static volatile String source = "", lastResult = "non ancora cercato";
    /** 1.3.1: da dove è venuta la posizione dell'ultima richiesta (mai la posizione stessa). */
    private static volatile String posSource = "—";
    static final long FIX_TIMEOUT_MS = 30_000;
    private static volatile Listener listener;
    private static Handler bg;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Context app;
    private static String lastLog = "";

    private Weather() {}

    // ---- scelta dell'icona (anche per le prove) -------------------------------------------------------------

    /** Icona da mostrare adesso: dato recente (o NONE), poi gelo/caldo dalla temperatura esterna dell'auto. */
    public static int icon(float outsideTemp) {
        return decide(fresh() ? base : NONE, outsideTemp);
    }

    static int decide(int b, float out) {
        boolean known = !Float.isNaN(out) && out > -60 && out < 70;
        if (known && out < FROST_BELOW && b != SNOW && b != STORM) return FROST;
        if (known && out > HOT_ABOVE && (b == NONE || b == CLEAR || b == CLEAR_NIGHT || b == PARTLY)) return HOT;
        return b;
    }

    static boolean fresh() {
        return at > 0 && SystemClock.elapsedRealtime() - at <= STALE_MS;
    }

    /** Codici WMO di Open-Meteo → icona. */
    static int fromWmo(int code, boolean day, double windKmh) {
        int i;
        if (code == 0 || code == 1) i = day ? CLEAR : CLEAR_NIGHT;
        else if (code == 2) i = PARTLY;
        else if (code == 3) i = CLOUDY;
        else if (code == 45 || code == 48) i = FOG;
        else if (code >= 51 && code <= 67 || code >= 80 && code <= 82) i = RAIN;
        else if (code >= 71 && code <= 77 || code == 85 || code == 86) i = SNOW;
        else if (code >= 95) i = STORM;
        else i = CLOUDY;
        // vento forte solo se il cielo non dice già altro di più importante
        if (windKmh >= 50 && (i == CLEAR || i == CLEAR_NIGHT || i == PARTLY || i == CLOUDY)) i = WIND;
        return i;
    }

    /** Codici icona AccuWeather (quelli dell'app meteo di serie) → icona. */
    static int fromAccu(int code) {
        if (code >= 1 && code <= 2) return CLEAR;
        if (code >= 3 && code <= 5) return PARTLY;
        if (code >= 6 && code <= 8) return CLOUDY;
        if (code == 11) return FOG;
        if (code >= 12 && code <= 14 || code == 18 || code == 39 || code == 40) return RAIN;
        if (code >= 15 && code <= 17 || code == 41 || code == 42) return STORM;
        if (code >= 19 && code <= 29 || code == 43 || code == 44) return SNOW;
        if (code == 30) return HOT;
        if (code == 31) return FROST;
        if (code == 32) return WIND;
        if (code == 33 || code == 34) return CLEAR_NIGHT;
        if (code >= 35 && code <= 38) return PARTLY;
        return NONE;
    }

    // ---- stato per home, tendina e controlli ----------------------------------------------------------------

    public static void setListener(Listener l) {
        listener = l;
    }

    public static String source() {
        return source;
    }

    public static String lastResult() {
        return lastResult;
    }

    /** 1.3.1: fonte della posizione dell'ultima richiesta: sistema / giorno-notte / nessuna. */
    public static String positionSource() {
        return posSource;
    }

    /** Minuti dall'ultimo dato buono, -1 se nessuno. */
    public static long ageMinutes() {
        return at == 0 ? -1 : (SystemClock.elapsedRealtime() - at) / 60_000L;
    }

    public static boolean available() {
        return fresh();
    }

    // ---- avvio e aggiornamento ------------------------------------------------------------------------------

    /** Una volta per processo (MainActivity), dopo lo sblocco. */
    public static synchronized void start(Context c) {
        if (bg != null) return;
        app = c.getApplicationContext();
        HandlerThread t = new HandlerThread("mg4-meteo");
        t.start();
        bg = new Handler(t.getLooper());
        IntentFilter f = new IntentFilter(SAIC_ACTION);
        f.addAction(Intent.ACTION_SCREEN_ON);
        try {
            app.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context x, Intent i) {
                    if (SAIC_ACTION.equals(i.getAction())) onSaic(i.getStringExtra("weather"));
                    else refreshSoon("schermo acceso", 15_000);
                }
            }, f, null, bg);
        } catch (Throwable e) {
            Diag.error("meteo", "ricevitore: " + e.getClass().getSimpleName());
        }
        refreshSoon("avvio", 20_000);
    }

    private static final Runnable PERIODIC = () -> fetch("ogni 30 minuti");

    private static void refreshSoon(String why, long delay) {
        Handler h = bg;
        if (h == null) return;
        // all'accensione si aggiorna solo se il dato ha più di 10 minuti
        if (at > 0 && SystemClock.elapsedRealtime() - at < 10 * 60_000L && !"avvio".equals(why)) return;
        h.removeCallbacks(PERIODIC);
        h.postDelayed(() -> fetch(why), delay);
    }

    /** Broadcast dell'app meteo di serie: si tiene solo il codice dell'icona. */
    private static void onSaic(String json) {
        try {
            if (json == null) return;
            org.json.JSONObject o = new org.json.JSONObject(json);
            int icon = fromAccu(Integer.parseInt(o.optString("type", "-1").trim()));
            if (icon == NONE) {
                result("app meteo di serie: codice icona sconosciuto");
                return;
            }
            set(icon, "app meteo di serie", "ok");
        } catch (Throwable e) {
            result("app meteo di serie: dato non leggibile (" + e.getClass().getSimpleName() + ")");
        }
    }

    private static void fetch(String why) {
        Handler h = bg;
        try {
            if (!new com.mg4.launcher.ui.Prefs(app).weather()) {
                result("spento nelle impostazioni");
                return;
            }
            // l'app di serie ha dato un dato da meno di 30 minuti: basta quello
            if ("app meteo di serie".equals(source) && at > 0 && SystemClock.elapsedRealtime() - at < EVERY_MS) return;
            if (!online(app)) {
                result("senza internet (" + why + ")");
                return;
            }
            double[] p = position(app);
            if (p == null) {
                result("posizione: nessuna (" + why + ")");
                return;
            }
            String url = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f"
                    + "&current=weather_code,is_day,wind_speed_10m&timezone=auto", p[0], p[1]);
            p[0] = 0;
            p[1] = 0;
            org.json.JSONObject cur = new org.json.JSONObject(get(url)).getJSONObject("current");
            int icon = fromWmo(cur.getInt("weather_code"), cur.optInt("is_day", 1) == 1, cur.optDouble("wind_speed_10m", 0));
            set(icon, "Open-Meteo", "ok · posizione: " + posSource + " (" + why + ")");
        } catch (Throwable e) {
            result("Open-Meteo non riuscito: " + e.getClass().getSimpleName() + " (" + why + ")");
        } finally {
            if (h != null) {
                h.removeCallbacks(PERIODIC);
                h.postDelayed(PERIODIC, EVERY_MS);
            }
        }
    }

    private static void set(int icon, String src, String res) {
        base = icon;
        at = SystemClock.elapsedRealtime();
        source = src;
        result(res);
        Listener l = listener;
        if (l != null) MAIN.post(l::onWeather);
    }

    private static void result(String r) {
        lastResult = r;
        String line = "fonte " + (source.isEmpty() ? "—" : source) + " · esito " + r + " · icona "
                + (fresh() && base >= 0 ? NAMES[base] : "nessuna");
        if (line.equals(lastLog)) return;   // nessuna riga ripetuta a ogni giro
        lastLog = line;
        Diag.put("meteo", line);
    }

    /** Solo per le prove: si riparte come in un processo nuovo. */
    static synchronized void resetForTest() {
        Handler h = bg;
        if (h != null) h.getLooper().quitSafely();
        bg = null;
        base = NONE;
        at = 0;
        source = "";
        lastLog = "";
    }

    /** Solo per le prove: dato finto senza rete. */
    static void setForTest(int icon, String src) {
        if (icon == NONE) {
            base = NONE;
            at = 0;
            source = "";
            return;
        }
        set(icon, src, "prova");
    }

    // ---- rete e posizione -----------------------------------------------------------------------------------

    private static boolean online(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.Network n = cm == null ? null : cm.getActiveNetwork();
            android.net.NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            return nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * 1.3.1: posizione arrotondata a 0,1° (circa 10 km), nell'ordine:
     * <ol>
     *   <li>sistema: ultima posizione già pronta se ha meno di 30 minuti, altrimenti UNA richiesta singola
     *   (fornitore "rete", o GPS se la rete non c'è), al massimo 30 s, poi si smette di ascoltare; se non arriva, l'ultima nota anche vecchia;</li>
     *   <li>giorno-notte: la posizione che il launcher tiene per il tema dal sole.</li>
     * </ol>
     * Il meteo non la salva da nessuna parte e non la scrive nei log: nel log va solo la fonte.
     */
    static double[] position(Context c) {
        android.location.Location l = systemFix(c);
        if (l != null && (l.getLatitude() != 0 || l.getLongitude() != 0)) {
            posSource = "sistema";
            return round(l.getLatitude(), l.getLongitude());
        }
        double[] d = DayNight.savedPosition(c);
        if (d != null) {
            posSource = "giorno-notte";
            return round(d[0], d[1]);
        }
        posSource = "nessuna";
        return null;
    }

    static double[] round(double lat, double lon) {
        return new double[]{Math.round(lat * 10) / 10.0, Math.round(lon * 10) / 10.0};
    }

    /** Fornitori di posizione del sistema (solo i nomi, per la diagnostica). */
    private static volatile String providers = "—";

    public static String providers() {
        return providers;
    }

    private static android.location.Location systemFix(Context c) {
        try {
            boolean coarse = c.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == android.content.pm.PackageManager.PERMISSION_GRANTED;
            boolean fine = c.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (!coarse && !fine) return null;
            android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            java.util.List<String> on = lm.getProviders(true);
            providers = on == null || on.isEmpty() ? "nessuno attivo" : android.text.TextUtils.join(", ", on);
            // ultima posizione già pronta, se recente
            android.location.Location best = null;
            for (String prov : lm.getProviders(false)) {
                try {
                    android.location.Location x = lm.getLastKnownLocation(prov);
                    if (x != null && (best == null || x.getTime() > best.getTime())) best = x;
                } catch (Throwable ignored) {
                }
            }
            if (best != null && System.currentTimeMillis() - best.getTime() < 30 * 60_000L) return best;
            // una sola richiesta: posizione approssimata dal fornitore "rete"; se la rete non c'è, GPS (decisione di
            // Ernesto, 1.3.1; serve il permesso preciso). Sempre richiesta singola, 30 s al massimo, arrotondata a 0,1°.
            String prov = on != null && on.contains(android.location.LocationManager.NETWORK_PROVIDER) ? android.location.LocationManager.NETWORK_PROVIDER
                    : on != null && fine && on.contains(android.location.LocationManager.GPS_PROVIDER) ? android.location.LocationManager.GPS_PROVIDER : null;
            if (prov == null) return best;
            final android.location.Location[] got = {null};
            final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            android.location.LocationListener ll = new android.location.LocationListener() {
                @Override
                public void onLocationChanged(android.location.Location loc) {
                    got[0] = loc;
                    done.countDown();
                }

                @Override
                public void onStatusChanged(String p, int st, android.os.Bundle b) {
                }

                @Override
                public void onProviderEnabled(String p) {
                }

                @Override
                public void onProviderDisabled(String p) {
                }
            };
            try {
                lm.requestSingleUpdate(prov, ll, Looper.getMainLooper());
                done.await(FIX_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            } finally {
                lm.removeUpdates(ll);   // in ogni caso si smette di ascoltare
            }
            return got[0] != null ? got[0] : best;
        } catch (Throwable e) {
            return null;
        }
    }

    private static String get(String u) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        h.setConnectTimeout(10_000);
        h.setReadTimeout(10_000);
        h.setRequestProperty("User-Agent", "MG4Launcher");
        try {
            int code = h.getResponseCode();
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) > 0 && o.size() < 64_000) o.write(b, 0, n);
                return o.toString("UTF-8");
            }
        } finally {
            h.disconnect();
        }
    }
}
