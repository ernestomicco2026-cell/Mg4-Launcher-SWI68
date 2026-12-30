// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Loghi delle stazioni radio. Si cerca, in quest'ordine:
 * <ol>
 *   <li>cartella dell'utente {@code MG4Launcher/loghi/NOME.png} (memoria interna o chiavetta USB): ha la priorità;</li>
 *   <li>pacchetti dei paesi scaricati (LogoPacks, con i nomi alternativi RDS/DAB): funzionano senza internet;</li>
 *   <li>loghi già salvati nella memoria dell'app (trasmessi dalla stazione DAB o scaricati in passato);</li>
 *   <li>solo con la rete: ricerca per nome su radio-browser.info, poi salvato in modo permanente.</li>
 * </ol>
 * NOME è il nome della stazione normalizzato: minuscole, solo lettere e cifre (es. "RTL 102.5" → rtl1025.png).
 * Senza rete i tentativi si fermano (pausa crescente fino a 30 minuti) e i loghi non trovati si ricordano per 3 giorni.
 */
public final class StationLogos {
    private static final long RETRY_MS = 3L * 24 * 3600 * 1000;   // nuovo tentativo dopo 3 giorni se non trovato
    private static final long USER_SCAN_MS = 60_000;               // la cartella dell'utente si rilegge ogni minuto
    private static final long OFFLINE_MIN_MS = 2 * 60_000L, OFFLINE_MAX_MS = 30 * 60_000L;
    private static final String API = "https://de1.api.radio-browser.info/json/stations/search";
    public static final String USER_FOLDER = "MG4Launcher/loghi";

    private final Context ctx;
    private final File dir;
    private final Map<String, Bitmap> mem = new HashMap<>();
    private final Map<String, Long> missUntil = new HashMap<>();
    /** 2.0.2 (aggiunta J): da dove arriva il logo di ogni stazione mostrata (per verifica.loghi). */
    private final Map<String, String> source = new java.util.LinkedHashMap<>();   // chiavi senza logo: non si ricontrolla il disco per 30 s
    private final Set<String> pending = new HashSet<>();
    private final Set<String> savedThisSession = new HashSet<>();
    private final HandlerThread thread = new HandlerThread("mg4-logos");
    private final Handler bg;
    private volatile Runnable onUpdate;

    private final LogoPacks packs;
    /** Nomi delle stazioni viste, con e senza logo (per la diagnostica: i nomi RDS da aggiungere agli alias). */
    private final Set<String> seenWith = new java.util.TreeSet<>(), seenWithout = new java.util.TreeSet<>();
    private final Set<String> freqOnly = new java.util.TreeSet<>();   // 2.0.2: stazioni con la sola frequenza
    private volatile Map<String, File> user = new HashMap<>();
    private long userScanAt;
    private long offlineUntil, offlineStep = OFFLINE_MIN_MS;

    public StationLogos(Context c) {
        ctx = c.getApplicationContext();
        dir = new File(ctx.getFilesDir(), "loghi");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        thread.start();
        bg = new Handler(thread.getLooper());
        packs = LogoPacks.get(ctx);
        packs.setOnForceRefresh(this::clearCache);   // 2.0.2 (aggiunta J)
        // 2.0.2 (aggiunta J): una volta sola, la cache scritta con la regola vecchia (risultati online con un nome diverso)
        android.content.SharedPreferences lsp = ctx.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
        if (!lsp.getBoolean("loghiCache202", false)) {
            lsp.edit().putBoolean("loghiCache202", true).apply();
            bg.post(() -> clearCache("una volta sola con la 2.0.2 (regola nuova dei loghi)"));
        }
        packs.addListener(() -> {
            synchronized (this) {
                mem.clear();
                missUntil.clear();
            }
            Runnable r = onUpdate;
            if (r != null) r.run();
        });
        bg.post(this::grantStorage);
        bg.post(this::scanUser);
    }

    public void setOnUpdate(Runnable r) {
        onUpdate = r;
    }

    public static String key(int band, long sid, int khz, String name) {
        if (band == MediaClient.BAND_DAB && sid > 0) return "dab_" + Long.toHexString(sid);
        String n = norm(name);
        return n.isEmpty() ? "fm_" + khz : "fm_" + n;
    }

    /** Nome normalizzato per i file dei loghi: minuscole, solo lettere e cifre. */
    public static String norm(String s) {
        if (s == null) return "";
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String clean(String s) {
        return LogoMatch.cleanName(s);   // 2.0.3: anche senza «#» davanti ai nomi DAB
    }

    // ---- cartella dell'utente --------------------------------------------------------------

    /**
     * Lettura della memoria e delle chiavette (cartella MG4Launcher/loghi): il permesso si concede da solo grazie alla
     * firma platform (GRANT_RUNTIME_PERMISSIONS). Se non riesce resta la cartella dell'app, che non lo richiede.
     */
    private void grantStorage() {
        String perm = android.Manifest.permission.READ_EXTERNAL_STORAGE;
        if (ctx.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Diag.put("loghi.permessoMemoria", "concesso");
            return;
        }
        try {
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            pm.getClass().getMethod("grantRuntimePermission", String.class, String.class, android.os.UserHandle.class)
                    .invoke(pm, ctx.getPackageName(), perm, android.os.Process.myUserHandle());
            Diag.put("loghi.permessoMemoria", "concesso ora");
        } catch (Throwable e) {
            Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            Diag.put("loghi.permessoMemoria", "non concesso (" + c.getClass().getSimpleName() + "): solo la cartella dell'app");
        }
    }

    /** Cartelle MG4Launcher/loghi: memoria interna, chiavette USB e cartella dell'app (questa senza permessi). */
    private List<File> userDirs() {
        List<File> out = new ArrayList<>();
        out.add(new File(Environment.getExternalStorageDirectory(), USER_FOLDER));
        File[] vols = new File("/storage").listFiles();
        if (vols != null) for (File v : vols) {
            if (v.getName().equals("emulated") || v.getName().equals("self")) continue;
            out.add(new File(v, USER_FOLDER));
        }
        File[] app = ctx.getExternalFilesDirs(null);
        if (app != null) for (File a : app) if (a != null) out.add(new File(a, "loghi"));
        return out;
    }

    private void scanUser() {
        userScanAt = SystemClock.uptimeMillis();
        Map<String, File> found = new HashMap<>();
        StringBuilder where = new StringBuilder();
        for (File d : userDirs()) {
            File[] files = d.listFiles();
            if (files == null) continue;
            int n = 0;
            for (File f : files) {
                String name = f.getName();
                String low = name.toLowerCase(Locale.ROOT);
                if (!(low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".webp"))) continue;
                String k = norm(name.substring(0, name.lastIndexOf('.')));
                if (!k.isEmpty() && !found.containsKey(k)) {
                    found.put(k, f);
                    n++;
                }
            }
            if (n > 0) where.append(where.length() == 0 ? "" : ", ").append(d.getPath()).append(" (").append(n).append(')');
        }
        boolean changed = !found.keySet().equals(user.keySet());
        user = found;
        Diag.put("loghi.utente", found.isEmpty() ? "nessuno (cartella " + USER_FOLDER + ")" : found.size() + " in " + where);
        if (changed) {
            synchronized (this) {
                mem.clear();
                missUntil.clear();
            }
            Runnable r = onUpdate;
            if (r != null) r.run();
        }
    }

    private Bitmap packLogo(String n) {
        File f = packs.find(n);
        return f == null ? null : decode(f);
    }

    private void noteSource(String name, String from) {
        if (name == null || name.isEmpty() || from == null) return;
        String before = source.put(name, from);
        if (from.equals(before)) return;
        while (source.size() > 12) source.remove(source.keySet().iterator().next());
        verify();
    }

    /**
     * 2.0.2 (aggiunta J, issue SWI68 #81): «Aggiorna» dei loghi a mano svuota anche la cache: loghi in memoria, abbinamenti
     * stazione → logo salvati, loghi presi online e «non trovato». I pacchetti si riscaricano come prima.
     */
    public void clearCache() {
        clearCache("con «Aggiorna»", true);
    }

    /** 2.0.2 (aggiunta J): why = da dove arriva lo svuotamento (per il log loghi.cache). */
    public void clearCache(String why) {
        clearCache(why, false);
    }

    /**
     * 2.0.3 (punto 2, issue SWI68 #81): con shared si svuota anche la cartella comune MG4/loghi/_stazioni (loghi
     * trasmessi in DAB), condivisa con MG4 Radio: MG4 Radio li riscarica da sola.
     */
    private volatile Runnable onSharedClear;

    /** 2.0.3 (punto 3): chi tiene i loghi presi da MG4 Radio li svuota insieme a «Aggiorna». */
    public void setOnSharedClear(Runnable r) {
        onSharedClear = r;
    }

    public void clearCache(String why, boolean shared) {
        synchronized (this) {
            mem.clear();
            missUntil.clear();
            source.clear();
            savedThisSession.clear();
        }
        bg.post(() -> {
            int png = 0, none = 0;
            File[] fs = dir.listFiles();
            if (fs != null) for (File f : fs) {
                String nm = f.getName();
                if (nm.endsWith(".png") && f.delete()) png++;
                else if (nm.endsWith(".none") && f.delete()) none++;
            }
            int common = 0;
            if (shared) {
                try {
                    File[] cs = SharedMg4.stationLogos().listFiles();
                    if (cs != null) {
                        int[] n = {0};
                        SharedMg4.locked(() -> {
                            for (File f : cs) if (f.getName().endsWith(".png") && f.delete()) n[0]++;
                            return null;
                        });
                        common = n[0];
                    }
                } catch (Exception e) {
                    Diag.put("loghi.cartellaComune", "non svuotata: " + e.getClass().getSimpleName());
                }
            }
            Diag.put("loghi.cache", "svuotata " + why + ": " + png + " loghi salvati (online o trasmessi) e " + none + " «non trovato»"
                    + (shared ? " · cartella comune MG4/loghi/_stazioni: " + common + " loghi DAB tolti (MG4 Radio li riscarica)" : ""));
            Runnable sc = onSharedClear;
            if (shared && sc != null) sc.run();
            Runnable r = onUpdate;
            if (r != null) r.run();
        });
    }

    private void seen(String name, String key, boolean has) {
        String nm0 = clean(name);
        if (nm0.length() < 2) return;
        if (nm0.matches("[0-9.,\\s]+( FM| MHz)?") || LogoMatch.onlyFrequency(nm0)) {
            // 2.0.2: solo frequenza, senza nome RDS: non identificabile, si conta per verifica.loghi
            if (freqOnly.add(nm0)) verify();
            return;
        }
        // 1.3.3: nel log anche banda e paese, per completare i pacchetti (solo nomi delle stazioni)
        String cc = L_country(packs);
        String nm = nm0 + " (" + (key != null && key.startsWith("dab_") ? "DAB" : "FM") + (cc.isEmpty() ? "" : ", " + cc) + ")";
        boolean changed = has ? seenWith.add(nm) | seenWithout.remove(nm) : !seenWith.contains(nm) && seenWithout.add(nm);
        if (!changed) return;
        Diag.put("loghi.stazioni", seenWith.size() + " con logo, " + seenWithout.size() + " senza");
        StringBuilder sb = new StringBuilder();
        for (String s : seenWithout) {
            if (sb.length() > 600) {
                sb.append("…");
                break;
            }
            sb.append(sb.length() == 0 ? "" : " | ").append(s);
        }
        Diag.put("loghi.senzaLogo", sb.length() == 0 ? "nessuna" : sb.toString());
        verify();
    }

    /**
     * 2.0.2 (punto 1e): verifica.loghi. Paese in uso, pacchetti installati, stazioni con e senza logo, le prime senza
     * logo; a parte quelle che passano solo la frequenza (senza nome RDS non sono identificabili: limite della radio).
     */
    private void verify() {
        int freq = freqOnly.size();
        StringBuilder first = new StringBuilder();
        int shown = 0;
        for (String s : seenWithout) {
            String nm = s.replaceAll(" \\((FM|DAB)(, [A-Z]{2})?\\)$", "");
            if (shown++ < 5) first.append(first.length() == 0 ? "" : ", ").append(nm);
        }
        int named = seenWithout.size();
        String pk;
        try {
            pk = packs.installedShort();
        } catch (Throwable e) {
            pk = "?";
        }
        String cc = L_country(packs);
        Diag.put("verifica.loghi", (named == 0 ? "✓ " : "· ") + "paese " + (cc.isEmpty() ? "nessuno" : cc) + " · pacchetti " + pk
                + " · con logo " + seenWith.size() + " · senza logo " + named + (first.length() == 0 ? "" : " (" + first + (named > 5 ? ", …" : "") + ")")
                + " · solo frequenza, non identificabili " + freq + sourcesText());
    }

    private String sourcesText() {
        if (source.isEmpty()) return "";
        StringBuilder b = new StringBuilder(" · da dove: ");
        int i = 0;
        for (java.util.Map.Entry<String, String> e : source.entrySet()) {
            if (i++ > 0) b.append("; ");
            b.append(e.getKey()).append(" = ").append(e.getValue());
        }
        return b.toString();
    }

    private static Bitmap decode(File f) {
        try {
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            return b == null ? null : scale(b);
        } catch (Throwable e) {
            return null;
        }
    }

    // ---- ricerca ---------------------------------------------------------------------------

    /** Logo della stazione (cartella utente, pacchetto integrato, memoria); se manca avvia il download quando c'è rete. */
    public synchronized Bitmap get(String key, String name) {
        long now = SystemClock.uptimeMillis();
        if (now - userScanAt > USER_SCAN_MS) {
            userScanAt = now;
            bg.post(this::scanUser);
        }
        if (mem.containsKey(key)) return mem.get(key);
        Long miss = missUntil.get(key);
        if (miss != null && now < miss) return null;
        String n = norm(clean(name));
        String k = key.startsWith("fm_") ? key.substring(3) : n;
        Bitmap b = null;
        String from = null;
        File uf = user.get(k);
        if (uf == null && !n.isEmpty()) uf = user.get(n);
        if (uf != null) {
            b = decode(uf);
            from = "cartella dell'utente";
        }
        // 2.0.2 (aggiunta J): pacchetti con la regola usata (esatto, alias, inizio parola sicuro)
        if (b == null) {
            LogoPacks.Match m = packs.match(clean(name), n.isEmpty() ? k : n);
            if (m.file == null && !n.isEmpty() && !n.equals(k) && key.startsWith("fm_")) m = packs.match(k, k);
            b = m.file == null ? null : decode(m.file);
            from = b != null ? m.rule : null;
        }
        // 1.3.3 (blocco 1): logo trasmesso dalla stazione e salvato nella cartella comune (MG4/loghi/_stazioni)
        if (b == null && packs.isShared()) {
            b = sharedStationLogo(n.isEmpty() ? k : n, key);
            if (b != null) from = "cartella comune MG4 (" + (n.isEmpty() ? key : n) + ")";
        }
        if (b == null) {
            File f = new File(dir, key + ".png");
            if (f.exists()) {
                b = BitmapFactory.decodeFile(f.getPath());
                if (b != null) from = "cache (salvato prima: trasmesso dalla stazione o preso online)";
            }
        }
        seen(name, key, b != null);
        if (b != null) {
            mem.put(key, b);
            noteSource(clean(name), from);
            return b;
        }
        missUntil.put(key, now + 30_000);
        File none = new File(dir, key + ".none");
        boolean recentMiss = none.exists() && System.currentTimeMillis() - none.lastModified() < RETRY_MS;
        String nm = clean(name);
        if (!recentMiss && nm.length() >= 2 && !nm.matches("[0-9.,\\s]+( FM| MHz)?") && now >= offlineUntil && Offline.canTry() && online() && pending.add(key)) {
            bg.post(() -> lookup(key, nm));
        }
        return null;
    }

    /** Logo ricevuto dalla stazione DAB: salvato in modo permanente (se l'utente non ne ha messo uno suo). */
    public synchronized void put(String key, Bitmap b) {
        put(key, null, b);
    }

    /**
     * 1.3.3: come put, e se il pacchetto del paese non ha un logo per questa stazione lo si salva anche nella cartella
     * comune MG4/loghi/_stazioni/&lt;nome&gt;.png, per MG4 Radio. Il logo del pacchetto vince sempre.
     */
    public synchronized void put(String key, String name, Bitmap b) {
        if (b == null || b.getWidth() < 8) return;
        if (!mem.containsKey(key)) mem.put(key, b);
        missUntil.remove(key);
        if (!savedThisSession.add(key)) return;   // salvato su disco una volta per avvio
        Bitmap copy = b;
        String n = norm(clean(name));
        bg.post(() -> {
            save(key, copy);
            if (packs.isShared()) saveShared(n.isEmpty() ? key : n, copy);
        });
    }

    /** Logo della stazione in MG4/loghi/_stazioni (per nome normalizzato o, senza nome, per chiave DAB). */
    private Bitmap sharedStationLogo(String n, String key) {
        File d = SharedMg4.stationLogos();
        File f = new File(d, n + ".png");
        if (!f.isFile()) f = new File(d, key + ".png");
        return f.isFile() ? decode(f) : null;
    }

    private void saveShared(String n, Bitmap b) {
        if (n.isEmpty() || packLogo(n) != null) return;   // il pacchetto ha già il logo: vince quello
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, bo);
            File f = new File(SharedMg4.stationLogos(), n + ".png");
            SharedMg4.locked(() -> {
                SharedMg4.writeAtomic(f, bo.toByteArray());
                return null;
            });
            Diag.put("radio.condivisa.logoStazione", "salvato " + n + ".png (" + b.getWidth() + "×" + b.getHeight() + ")");
        } catch (Exception e) {
            Diag.put("radio.condivisa.logoStazione", "non salvato: " + e.getClass().getSimpleName());
        }
    }

    private void save(String key, Bitmap b) {
        try (FileOutputStream o = new FileOutputStream(new File(dir, key + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            //noinspection ResultOfMethodCallIgnored
            new File(dir, key + ".none").delete();
        } catch (Exception e) {
            Diag.error("loghi.salva", e.toString());
        }
    }

    private boolean online() {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            @SuppressWarnings("deprecation")
            NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable e) {
            return true;
        }
    }

    private void lookup(String key, String name) {
        Bitmap found = null;
        try {
            // stazioni dei paesi dei loghi (scelti dall'elenco, scritti a mano o automatico), le più ascoltate per prime.
            // 0.9.6: si provano tutti i paesi scelti, non solo il primo (es. "AU, NZ")
            JSONArray arr = new JSONArray();
            for (String country : L_countries(packs)) {
                String url = API + "?name=" + URLEncoder.encode(name, "UTF-8")
                        + (country.isEmpty() ? "" : "&countrycode=" + country)
                        + "&hidebroken=true&order=clickcount&reverse=true&limit=8";
                arr = new JSONArray(new String(fetch(url, 200_000), "UTF-8"));
                if (arr.length() > 0) break;
            }
            for (int i = 0; i < arr.length() && found == null; i++) {
                JSONObject o = arr.getJSONObject(i);
                String fav = o.optString("favicon", "");
                if (!fav.startsWith("http")) continue;
                // 2.0.2 (aggiunta J, issue SWI68 #81): la ricerca online dà anche stazioni che contengono il nome
                // («90s90s» → un'altra): vale solo una stazione con lo stesso nome
                if (!LogoMatch.sameStation(norm(name), norm(o.optString("name", "")))) continue;
                try {
                    byte[] img = fetch(fav, 1_500_000);
                    Bitmap b = BitmapFactory.decodeByteArray(img, 0, img.length);
                    if (b != null && b.getWidth() >= 32 && b.getHeight() >= 32) found = scale(b);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            // senza rete (o server irraggiungibile): pausa crescente prima di riprovare qualunque logo
            synchronized (this) {
                pending.remove(key);
                offlineUntil = SystemClock.uptimeMillis() + offlineStep;
                // 1.0.0: la pausa e la riga della diagnostica sono quelle comuni (rete.offline)
                if (!Offline.failed("loghi stazioni", e))
                    Diag.put("loghi.rete", "non raggiungibile (" + e.getClass().getSimpleName() + "): pausa " + offlineStep / 60_000 + " min");
                offlineStep = Math.min(OFFLINE_MAX_MS, offlineStep * 2);
            }
            return;
        }
        Offline.ok();
        synchronized (this) {
            offlineStep = OFFLINE_MIN_MS;
            pending.remove(key);
            if (found != null) {
                mem.put(key, found);
                missUntil.remove(key);
                save(key, found);
                noteSource(name, "online (stazione con lo stesso nome)");
            } else {
                try {
                    //noinspection ResultOfMethodCallIgnored
                    new File(dir, key + ".none").createNewFile();
                    //noinspection ResultOfMethodCallIgnored
                    new File(dir, key + ".none").setLastModified(System.currentTimeMillis());
                } catch (Exception ignored) {
                }
            }
        }
        Diag.put("loghi.scaricati." + key, found != null ? "trovato e salvato" : "non trovato (riprovo tra 3 giorni)");
        Runnable r = onUpdate;
        if (found != null && r != null) r.run();
    }

    private static List<String> L_countries(LogoPacks packs) {
        List<String> out = new java.util.ArrayList<>();
        try {
            for (String cc : packs.chosen()) if (cc != null && cc.length() == 2 && !out.contains(cc)) out.add(cc);
        } catch (Throwable ignored) {
        }
        if (out.isEmpty()) out.add("");
        return out;
    }

    private static String L_country(LogoPacks packs) {
        try {
            List<String> ch = packs.chosen();
            return ch.isEmpty() ? "" : ch.get(0);
        } catch (Throwable e) {
            return "";
        }
    }

    private static Bitmap scale(Bitmap b) {
        int max = 192;
        if (b.getWidth() <= max && b.getHeight() <= max) return b;
        float k = max / (float) Math.max(b.getWidth(), b.getHeight());
        return Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
    }

    private static byte[] fetch(String url, int maxBytes) throws Exception {
        for (int hop = 0; hop < 4; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "MG4Launcher/1.0");
            int code = c.getResponseCode();
            if (code / 100 == 3) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) break;
                url = new URL(new URL(url), loc).toString();
                continue;
            }
            if (code != 200) {
                c.disconnect();
                throw new java.io.IOException("HTTP " + code);
            }
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > maxBytes) throw new IllegalStateException("troppo grande");
                    bo.write(buf, 0, n);
                }
                return bo.toByteArray();
            } finally {
                c.disconnect();
            }
        }
        throw new java.io.IOException("troppi redirect");
    }
}
