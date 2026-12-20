// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import com.mg4.launcher.L;
import com.mg4.launcher.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Aggiornamenti dal repository GitHub: legge l'ultima release, scarica l'APK allegato e lo installa
 * con PackageInstaller (il launcher è firmato con la chiave platform, quindi non serve conferma).
 */
public final class Updater {
    private static final String ACTION_RESULT = "com.mg4.launcher.INSTALL_RESULT";

    public static final class Release {
        public String tag = "";
        public String name = "";
        public String notes = "";
        public String apkUrl;       // URL API dell'allegato
        public String apkName = "";
        public long apkSize;
        /** 1.4.1 (punto 10b): sha256 dell'APK da latest.json (o dal «digest» dell'allegato), minuscolo; "" = assente. */
        public String sha256 = "";
        public boolean newer;
        boolean raw;                // file del repository (API contents) invece di allegato di release
        String repo = "", path = "";  // per il download di riserva da raw.githubusercontent.com
    }

    public interface Listener {
        /** Messaggio di stato da mostrare (sul thread principale). */
        void onUpdateStatus(String text, Release r, boolean busy);
    }

    private final Context ctx;
    private final HandlerThread thread = new HandlerThread("mg4-update");
    private final Handler bg;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    private volatile boolean busy;

    public Updater(Context c) {
        ctx = c.getApplicationContext();
        thread.start();
        bg = new Handler(thread.getLooper());
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public boolean isBusy() {
        return busy;
    }

    public String currentVersion() {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private void status(String s, Release r, boolean b) {
        busy = b;
        Diag.put("aggiornamenti", s);
        main.post(() -> {
            if (listener != null) listener.onUpdateStatus(s, r, b);
        });
    }

    /** Controlla l'ultima release del repository. */
    public void check(String repo, String token) {
        if (busy) return;
        status(L.s(R.string.upd_checking), null, true);
        bg.post(() -> {
            try {
                Release r = latest(repo, token);
                if (r.apkUrl == null) {
                    status(L.f(R.string.upd_no_apk, r.tag), r, false);
                } else if (r.newer) {
                    status(L.f(R.string.upd_available, r.tag), r, false);
                } else {
                    status(L.f(R.string.upd_latest, currentVersion(), r.tag), r, false);
                }
            } catch (HttpError e) {
                status(e.getMessage(), null, false);
            } catch (Exception e) {
                status(L.f(R.string.upd_no_connection, e.getClass().getSimpleName()), null, false);
                if (!Offline.failed("aggiornamenti", e)) Diag.error("aggiornamenti", e.toString());
            }
        });
    }

    public interface Found {
        void found(Release r);
    }

    /**
     * Controllo silenzioso in background (per il popup): non tocca lo stato mostrato nelle impostazioni e
     * chiama {@code cb} sul thread principale solo se c'è una versione più nuova con l'APK.
     */
    public void checkQuiet(String repo, String token, Found cb) {
        if (busy) return;
        if (!Offline.canTry()) {
            Diag.put("aggiornamenti.auto", "offline: rimandato");
            return;
        }
        bg.post(() -> {
            try {
                Release r = latest(repo, token);
                Offline.ok();
                Diag.put("aggiornamenti.auto", "ultima " + r.tag + (r.newer ? " (nuova)" : ""));
                if (r.newer && r.apkUrl != null) main.post(() -> cb.found(r));
            } catch (Exception e) {
                if (Offline.failed("aggiornamenti", e)) Diag.put("aggiornamenti.auto", "offline: rimandato");
                else Diag.put("aggiornamenti.auto", "non riuscito: " + e.getClass().getSimpleName() + " (" + Diag.netError(e) + ")");
            }
        });
    }

    /** Controllo silenzioso per le impostazioni: restituisce sempre l'ultima release trovata (anche se non è nuova). */
    public void checkSilent(String repo, String token, Found cb) {
        if (busy) return;
        if (!Offline.canTry()) {
            Diag.put("aggiornamenti.controllo", "offline: rimandato");
            return;
        }
        bg.post(() -> {
            try {
                Release r = latest(repo, token);
                Offline.ok();
                Diag.put("aggiornamenti.controllo", "ultima " + r.tag + (r.newer ? " (nuova)" : ""));
                main.post(() -> cb.found(r));
            } catch (Exception e) {
                if (Offline.failed("aggiornamenti", e)) Diag.put("aggiornamenti.controllo", "offline: rimandato");
                else Diag.put("aggiornamenti.controllo", "non riuscito: " + e.getClass().getSimpleName() + " (" + Diag.netError(e) + ")");
            }
        });
    }

    /**
     * Scarica l'APK della release e lo installa. L'APK resta in memoria e va direttamente nella sessione
     * di installazione: nessun file temporaneo da salvare (era il punto che non riusciva sull'auto).
     */
    public void install(Release r, String token) {
        if (busy || r == null || r.apkUrl == null) return;
        if (HomeMode.officina(ctx)) return;   // aggiornamenti sospesi durante la modalità officina
        // 1.3.2: in Wi-Fi subito; con i dati dell'auto si chiede (pulsante delle impostazioni: si chiede sempre)
        if (!NetGate.allowed(ctx, key(r), what(r), r.apkSize, false, true, () -> install(r, token))) {
            status(L.s(R.string.net_waiting), r, false);
            return;
        }
        status(L.f(R.string.upd_downloading, r.apkName), r, true);
        bg.post(() -> {
            byte[] apk;
            try {
                apk = downloadWithFallback(r, token);
            } catch (HttpError e) {
                status(e.getMessage(), r, false);
                Diag.error("aggiornamenti.download", e.getMessage());
                return;
            } catch (Exception e) {
                status(L.f(R.string.upd_download_failed, describe(e)), r, false);
                Diag.error("aggiornamenti.download", Diag.trace(e));
                return;
            } finally {
                NetGate.done(key(r));
            }
            if (!isApk(apk)) {
                status(L.f(R.string.upd_invalid_apk, apk.length), r, false);
                Diag.error("aggiornamenti.download", "file non valido, " + apk.length + " byte");
                return;
            }
            if (shaCheck(apk, r) != null) {   // 1.4.1 (punto 10b)
                status(L.f(R.string.upd_invalid_apk, apk.length), r, false);
                return;
            }
            String version = checkPackage(apk);
            if (version == null) {
                status(L.s(R.string.upd_wrong_package), r, false);
                return;
            }
            status(L.f(R.string.upd_installing, version), r, true);
            try {
                installApk(apk);
            } catch (Exception e) {
                status(L.f(R.string.upd_install_failed, describe(e)), r, false);
                Diag.error("aggiornamenti.installazione", Diag.trace(e));
            }
        });
    }

    private static boolean isApk(byte[] b) {
        return b != null && b.length >= 1024 && b[0] == 'P' && b[1] == 'K';
    }

    private static String describe(Exception e) {
        String m = e.getMessage();
        return e.getClass().getSimpleName() + (m == null || m.isEmpty() ? "" : " – " + m);
    }

    /** Prima l'API di GitHub, poi (per i file del repository) raw.githubusercontent.com. */
    private byte[] downloadWithFallback(Release r, String token) throws Exception {
        Exception first;
        try {
            byte[] b = download(r.apkUrl, r, token, r.raw ? "application/vnd.github.raw" : "application/octet-stream");
            if (!r.raw || isApk(b)) return b;
            first = new IOException("non è un APK (" + b.length + " byte)");
        } catch (Exception e) {
            first = e;
        }
        if (!r.raw || r.repo.isEmpty()) throw first;
        Diag.error("aggiornamenti.download", "API GitHub: " + describe(first) + " → provo raw.githubusercontent.com");
        return download("https://raw.githubusercontent.com/" + r.repo + "/main/" + r.path, r, "", "application/octet-stream");
    }

    /**
     * Controlla nome del pacchetto e versione dell'APK scaricato. Serve un file per leggerlo: se non si
     * riesce a scriverlo il controllo si salta (la sessione accetta comunque solo questo pacchetto).
     */
    private String checkPackage(byte[] apk) {
        File[] dirs = {ctx.getCacheDir(), ctx.getFilesDir(), ctx.getExternalCacheDir()};
        for (File dir : dirs) {
            if (dir == null) continue;
            File f = new File(dir, "update-check.apk");
            try {
                if (!dir.exists()) dir.mkdirs();
                try (OutputStream os = new FileOutputStream(f)) {
                    os.write(apk);
                }
                PackageInfo pi = ctx.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
                f.delete();
                if (pi == null) return null;
                if (!ctx.getPackageName().equals(pi.packageName)) return null;
                return pi.versionName;
            } catch (Exception e) {
                Diag.error("aggiornamenti.controllo", dir + ": " + describe(e));
                f.delete();
            }
        }
        return L.s(R.string.upd_new_version);
    }

    // ------------------------------------------------------------------------------------------

    private static final class HttpError extends IOException {
        private static final long serialVersionUID = 1L;

        HttpError(String m) {
            super(m);
        }
    }

    /**
     * Prima la cartella releases/ del repository (latest.json + APK, caricati con un normale push),
     * poi le Release di GitHub.
     */
    private Release latest(String repo, String token) throws Exception {
        Release fromRepo = null;
        HttpError err = null;
        try {
            fromRepo = latestFromRepo(repo, token);
        } catch (HttpError e) {
            err = e;
        }
        Release fromReleases = null;
        try {
            fromReleases = latestRelease(repo, token);
        } catch (HttpError e) {
            if (err == null || fromRepo != null) err = e;
        }
        if (fromRepo != null && (fromReleases == null || fromReleases.apkUrl == null
                || compare(fromRepo.tag, fromReleases.tag) >= 0)) return fromRepo;
        if (fromReleases != null) return fromReleases;
        throw err != null ? err : new HttpError(L.f(R.string.upd_not_found, repo));
    }

    private Release latestFromRepo(String repo, String token) throws Exception {
        String base = "https://api.github.com/repos/" + repo + "/contents/";
        HttpURLConnection c = open(base + "releases/latest.json", token, "application/vnd.github.raw");
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw httpError(code, token, repo);
        }
        JSONObject o = new JSONObject(readAll(c.getInputStream()));
        c.disconnect();
        Release r = new Release();
        r.tag = o.optString("version", "");
        r.name = "MG4 Launcher " + r.tag;
        r.notes = o.optString("notes", "");
        String apk = o.optString("apk", "");
        if (!apk.isEmpty()) {
            r.apkUrl = base + apk;
            r.apkName = apk.substring(apk.lastIndexOf('/') + 1);
            r.apkSize = o.optLong("size");
            r.sha256 = o.optString("sha256", "").trim().toLowerCase(java.util.Locale.ROOT);
            r.raw = true;
            r.repo = repo;
            r.path = apk;
        }
        r.newer = compare(r.tag, currentVersion()) > 0;
        return r;
    }

    private static HttpError httpError(int code, String token, String repo) {
        if (code == 404) return new HttpError(L.f(R.string.upd_not_found, repo));
        if (code == 401) return new HttpError(L.s(R.string.upd_token_invalid));
        if (code == 403) return new HttpError(L.s(R.string.upd_refused));
        return new HttpError(L.f(R.string.upd_unexpected, code));
    }

    private Release latestRelease(String repo, String token) throws Exception {
        HttpURLConnection c = open("https://api.github.com/repos/" + repo + "/releases/latest", token, "application/vnd.github+json");
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw httpError(code, token, repo);
        }
        JSONObject o = new JSONObject(readAll(c.getInputStream()));
        c.disconnect();

        Release r = new Release();
        r.tag = o.optString("tag_name", "");
        r.name = o.optString("name", r.tag);
        r.notes = o.optString("body", "");
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.optString("name").toLowerCase().endsWith(".apk")) {
                    r.apkUrl = a.optString("url");
                    r.apkName = a.optString("name");
                    r.apkSize = a.optLong("size");
                    String dg = a.optString("digest", "");
                    if (dg.startsWith("sha256:")) r.sha256 = dg.substring(7).trim().toLowerCase(java.util.Locale.ROOT);
                    break;
                }
            }
        }
        r.newer = compare(r.tag, currentVersion()) > 0;
        return r;
    }

    private byte[] download(String url, Release r, String token, String accept) throws Exception {
        // 1.3.2: lo scaricamento interrotto riprende da dove era (file parziale nella cache, richiesta Range); se il
        // server risponde 200 invece di 206 si riparte da zero
        File part = new File(ctx.getCacheDir(), "update-" + r.tag.replaceAll("[^0-9A-Za-z._-]", "_") + ".part");
        long have = part.isFile() ? part.length() : 0;
        if (r.apkSize > 0 && have > r.apkSize) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            have = 0;
        }
        if (r.apkSize > 0 && have == r.apkSize) return finish(part, have, 0);
        // l'allegato risponde con un redirect verso lo storage di GitHub: lo si segue senza il token
        HttpURLConnection c = open(url, token, accept);
        if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
        c.setInstanceFollowRedirects(false);
        int code = c.getResponseCode();
        for (int hops = 0; code / 100 == 3 && hops < 5; hops++) {
            String loc = c.getHeaderField("Location");
            c.disconnect();
            boolean api = loc != null && loc.startsWith("https://api.github.com/");
            c = open(loc, api ? token : "", api ? accept : "application/octet-stream");
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            c.setInstanceFollowRedirects(false);
            code = c.getResponseCode();
        }
        if (code == 416 && have > 0) {
            c.disconnect();
            return finish(part, have, 0);
        }
        if (code != 200 && code != 206) {
            c.disconnect();
            throw new HttpError(L.f(R.string.upd_download_failed, L.f(R.string.upd_unexpected, code)));
        }
        boolean append = code == 206;
        long start = append ? have : 0;
        long total = r.apkSize > 0 ? r.apkSize : c.getContentLengthLong() > 0 ? start + c.getContentLengthLong() : 0;
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part, append)) {
            byte[] buf = new byte[64 * 1024];
            long done = start, lastShown = start;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (total > 0 && done - lastShown > total / 20) {
                    lastShown = done;
                    status(L.f(R.string.upd_download_pct, (int) Math.min(100, done * 100 / total)), r, true);
                }
            }
        } finally {
            c.disconnect();
        }
        return finish(part, part.length(), append ? have : 0);
    }

    /** File parziale completo: lo si legge e lo si toglie dalla cache. */
    private static byte[] finish(File part, long len, long resumedFrom) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream((int) Math.max(512 * 1024, len));
        try (InputStream in = new java.io.FileInputStream(part)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        }
        //noinspection ResultOfMethodCallIgnored
        part.delete();
        Diag.put("aggiornamenti.scaricati", bo.size() + " byte" + (resumedFrom > 0 ? " (ripreso da " + resumedFrom + ")" : ""));
        return bo.toByteArray();
    }

    /** 1.3.2: chiave e testo per la domanda Wi-Fi/dati. */
    private static String key(Release r) {
        return "launcher " + r.tag;
    }

    private static String what(Release r) {
        return "MG4 Launcher " + r.tag;
    }

    private void installApk(byte[] apk) throws Exception {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(ctx.getPackageName());
        p.setSize(apk.length);
        // memoria interna esplicita: il firmware MG blocca le app non di sistema sull'archivio interno "automatico"
        p.setInstallLocation(PackageInfo.INSTALL_LOCATION_INTERNAL_ONLY);
        // come "adb install -r -f": INSTALL_REPLACE_EXISTING (0x2) + INSTALL_INTERNAL (0x10)
        try {
            java.lang.reflect.Field f = PackageInstaller.SessionParams.class.getField("installFlags");
            f.setInt(p, f.getInt(p) | 0x2 | 0x10);
        } catch (Throwable t) {
            Diag.error("aggiornamenti.flag", t.toString());
        }
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (OutputStream os = s.openWrite("base.apk", 0, apk.length)) {
                os.write(apk);
                s.fsync(os);
            }
            try {
                ctx.registerReceiver(result, new IntentFilter(ACTION_RESULT));
            } catch (Exception ignored) {
            }
            PendingIntent cb = PendingIntent.getBroadcast(ctx, id,
                    new Intent(ACTION_RESULT).setPackage(ctx.getPackageName()), PendingIntent.FLAG_UPDATE_CURRENT);
            // 1.3.4: dock di sistema rimesso com'era prima di installare (anche una versione più vecchia, che non
            // conosce l'opzione, trova il sistema pulito); la versione nuova lo rinasconde all'avvio se l'opzione è accesa
            DockHide.restore(ctx, "prima dell'aggiornamento del launcher");
            s.commit(cb.getIntentSender());
        } catch (Exception e) {
            try {
                pi.abandonSession(id);
            } catch (Exception ignored) {
            }
            throw e;
        }
    }

    private final BroadcastReceiver result = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                // senza il permesso di sistema Android chiede conferma: si mostra la schermata standard
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                // 1.4.0 (punto 1): la conferma arriva da sola: mai sopra una telecamera, si riprova una volta dopo
                if (confirm != null) {
                    Intent ci = confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    Runnable show = () -> {
                        try {
                            ctx.startActivity(ci);
                        } catch (Throwable e) {
                            Diag.error("aggiornamento.conferma", e.getClass().getSimpleName());
                        }
                    };
                    if (Front.canTakeFront(ctx, "conferma dell'aggiornamento", false, show)) show.run();
                }
                status(L.s(R.string.upd_confirm), null, true);
                return;
            }
            try {
                ctx.unregisterReceiver(this);
            } catch (Exception ignored) {
            }
            if (st == PackageInstaller.STATUS_SUCCESS) {
                status(L.s(R.string.upd_installed), null, false);
            } else {
                String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Diag.error("aggiornamenti.installazione", "stato " + st + ": " + msg);
                new Thread(() -> DockHide.sync(ctx, "aggiornamento non riuscito"), "mg4-dock").start();   // 1.3.4
                status(L.f(R.string.upd_install_failed, msg == null ? L.f(R.string.upd_error_code, st) : msg), null, false);
            }
        }
    };

    private static HttpURLConnection open(String url, String token, String accept) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("User-Agent", "MG4Launcher");
        if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", "token " + token);
        return c;
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }

    // =========================================================================================
    // 1.0.2 (punto 10): controllo automatico, aggiornamento forzato ("minima") e avvisi da remoto.
    // Solo indirizzi HTTPS del proprio repository su raw.githubusercontent.com, nessun altro.
    // =========================================================================================

    public static final String OWN_RAW = "https://raw.githubusercontent.com/" + com.mg4.launcher.ui.Prefs.DEFAULT_REPO + "/main/";
    private static final int MAX_FORCED_TRIES = 3;

    /** Risultato del controllo da remoto. */
    public static final class Remote {
        public Release release;               // null se latest.json non si legge
        public String minima = "";
        /** La versione installata è più vecchia di "minima" (e c'è un APK più nuovo da installare). */
        public boolean belowMinima;
        public JSONArray notices;             // null se avvisi.json manca o non si legge
        public String error = "";
    }

    public interface RemoteCb {
        void done(Remote r);
    }

    private String lastRemote = "mai";

    /** Controllo da remoto in background (latest.json e avvisi.json); cb sul thread principale, solo se qualcosa si è letto. */
    public void checkRemote(RemoteCb cb) {
        if (!Offline.canTry()) {
            remoteDiag(null, "offline: rimandato");
            return;
        }
        bg.post(() -> {
            Remote out = new Remote();
            try {
                JSONObject o = new JSONObject(get(OWN_RAW + "releases/latest.json"));
                Release r = new Release();
                r.tag = o.optString("version", "");
                r.name = "MG4 Launcher " + r.tag;
                r.notes = o.optString("notes", "");
                String apk = o.optString("apk", "");
                // solo un percorso dentro il proprio repository
                if (!apk.isEmpty() && !apk.contains("://") && !apk.contains("..") && apk.toLowerCase().endsWith(".apk")) {
                    r.apkUrl = OWN_RAW + (apk.startsWith("/") ? apk.substring(1) : apk);
                    r.apkName = apk.substring(apk.lastIndexOf('/') + 1);
                    r.apkSize = o.optLong("size");
                    r.sha256 = o.optString("sha256", "").trim().toLowerCase(java.util.Locale.ROOT);
                }
                r.newer = compare(r.tag, currentVersion()) > 0;
                out.release = r;
                lastOkAt = System.currentTimeMillis();   // 1.4.0 (punto 6): per controllo.aggiornamento
                lastOkVersion = r.tag;
                out.minima = o.optString("minima", "").trim();
                out.belowMinima = !out.minima.isEmpty() && compare(currentVersion(), out.minima) < 0 && r.newer && r.apkUrl != null;
                Offline.ok();
            } catch (Exception e) {
                out.error = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
                if (Offline.failed("aggiornamenti", e)) out.error = "offline";
            }
            try {
                JSONObject a = new JSONObject(get(OWN_RAW + "releases/avvisi.json"));
                out.notices = a.optJSONArray("avvisi");
                lastNoticesOkAt = System.currentTimeMillis();
                lastNoticesN = out.notices == null ? 0 : out.notices.length();
            } catch (Exception e) {
                out.notices = null;   // file assente o non leggibile: nessun avviso, nessun errore mostrato
                Diag.put("avvisi.lettura", "avvisi.json non letto (" + e.getClass().getSimpleName() + ")");
            }
            // 1.4.0 (punto 2c): regolazioni del riquadro mappe (pochi byte, stessa regola di latest.json); cache se manca
            try {
                TileConfig.store(ctx, get(OWN_RAW + "releases/riquadro.json"));
            } catch (Exception e) {
                Diag.put("riquadro.json", "non letto (" + e.getClass().getSimpleName() + "): restano i valori salvati o quelli di serie");
            }
            lastRemote = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date());
            remoteDiag(out, out.release == null ? "non riuscito: " + out.error
                    : out.release.newer ? "versione nuova " + out.release.tag : "aggiornato");
            main.post(() -> cb.done(out));
        });
    }

    private String lastResult = "—";

    /** aggiornamento.stato: ultimo controllo, versione trovata, "minima", esito, tentativi. */
    public void remoteDiag(Remote r, String result) {
        if (result != null) lastResult = result;
        String found = r == null || r.release == null ? "—" : r.release.tag;
        String minima = r == null || r.minima.isEmpty() ? "—" : r.minima;
        int tries = r == null || r.release == null ? 0 : forcedTries(r.release.tag);
        Diag.put("aggiornamento.stato", "installata " + currentVersion() + " · ultimo controllo " + lastRemote + " · trovata " + found
                + " · minima " + minima + " · esito " + lastResult + " · tentativi forzati " + tries + "/" + MAX_FORCED_TRIES);
    }

    private android.content.SharedPreferences sp() {
        return ctx.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
    }

    public int forcedTries(String version) {
        return sp().getInt("aggForzatoTentativi:" + version, 0);
    }

    /** Si può ancora tentare l'installazione forzata di questa versione (al massimo 3 volte)? */
    public boolean canForce(String version) {
        return forcedTries(version) < MAX_FORCED_TRIES;
    }

    /**
     * Installa una release letta da remoto (raw del proprio repository). Prima di installare controlla che sia un APK,
     * che la dimensione corrisponda a "size" e che sia firmato con la stessa chiave del launcher installato.
     * forced = true: aggiornamento forzato (conta i tentativi, al massimo 3 per versione).
     */
    public void installRemote(Release r, boolean forced) {
        installRemote(r, forced, () -> installRemote(r, forced));
    }

    /**
     * 1.3.2: retry = cosa rifare quando si può scaricare (dopo "Scarica ora" o all'arrivo del Wi-Fi). Per
     * l'aggiornamento forzato è il controllo "auto ferma" di MainActivity, non l'installazione diretta.
     */
    public void installRemote(Release r, boolean forced, Runnable retry) {
        if (busy || r == null || r.apkUrl == null || !r.apkUrl.startsWith(OWN_RAW)) return;
        if (HomeMode.officina(ctx)) return;
        if (forced && !canForce(r.tag)) {
            remoteDiag(null, "aggiornamento forzato fermo: già " + MAX_FORCED_TRIES + " tentativi falliti per " + r.tag);
            return;
        }
        String kind = forced ? "forzato" : "dalla home";
        // 1.3.2: con i dati dell'auto si chiede prima (anche per l'aggiornamento obbligatorio, con l'avviso più forte)
        if (!NetGate.allowed(ctx, key(r), what(r), r.apkSize, forced, !forced, retry)) {
            status(L.s(R.string.net_waiting), r, false);
            remoteDiag(null, "aggiornamento " + kind + ": " + Diag.value("aggiornamenti.rete"));
            return;
        }
        status(L.f(R.string.upd_downloading, r.apkName), r, true);
        bg.post(() -> {
            byte[] apk;
            try {
                apk = download(r.apkUrl, r, "", "application/octet-stream");
            } catch (Exception e) {
                status(L.f(R.string.upd_download_failed, describe(e)), r, false);
                remoteDiag(null, "aggiornamento " + kind + ": download non riuscito (" + describe(e) + ", riprende da dove era)");
                return;
            } finally {
                NetGate.done(key(r));
            }
            if (!isApk(apk)) {
                status(L.f(R.string.upd_invalid_apk, apk.length), r, false);
                remoteDiag(null, "aggiornamento " + kind + ": file non valido (" + apk.length + " byte)");
                return;
            }
            if (r.apkSize > 0 && apk.length != r.apkSize) {
                status(L.f(R.string.upd_invalid_apk, apk.length), r, false);
                remoteDiag(null, "aggiornamento " + kind + ": dimensione " + apk.length + " diversa da size " + r.apkSize + ": non installato");
                return;
            }
            String sha = shaCheck(apk, r);   // 1.4.1 (punto 10b): la firma è la chiave di prova pubblica, non protegge
            if (sha != null) {
                status(L.f(R.string.upd_invalid_apk, apk.length), r, false);
                remoteDiag(null, "aggiornamento " + kind + ": " + sha + ": non installato");
                return;
            }
            String sig = sameSigner(apk);
            if (sig != null) {
                status(L.s(R.string.upd_wrong_package), r, false);
                remoteDiag(null, "aggiornamento " + kind + ": " + sig + ": non installato");
                return;
            }
            String version = checkPackage(apk);
            if (version == null) {
                status(L.s(R.string.upd_wrong_package), r, false);
                remoteDiag(null, "aggiornamento " + kind + ": pacchetto diverso: non installato");
                return;
            }
            // il tentativo forzato si conta solo con un APK valido in mano (senza rete non si consuma)
            if (forced) sp().edit().putInt("aggForzatoTentativi:" + r.tag, forcedTries(r.tag) + 1).apply();
            status(L.f(R.string.upd_installing, version), r, true);
            remoteDiag(null, "aggiornamento " + kind + ": installazione di " + version + " avviata");
            try {
                installApk(apk);
            } catch (Exception e) {
                status(L.f(R.string.upd_install_failed, describe(e)), r, false);
                remoteDiag(null, "aggiornamento " + kind + ": installazione non riuscita (" + describe(e) + ")");
            }
        });
    }

    /**
     * 1.4.1 (punto 10b): l'APK scaricato deve avere lo sha256 scritto in latest.json (o nel «digest» dell'allegato). Se
     * manca o è diverso l'APK si rifiuta. null = va bene, altrimenti il motivo. Riga aggiornamento.sha256.
     */
    static String shaCheck(byte[] apk, Release r) {
        String want = r == null ? "" : r.sha256;
        String got = sha256(apk);
        String res;
        if (want == null || !want.matches("[0-9a-f]{64}")) res = "sha256 mancante in latest.json";
        else if (!want.equals(got)) res = "sha256 diverso (atteso " + want.substring(0, 12) + "…, scaricato " + got.substring(0, Math.min(12, got.length())) + "…)";
        else res = null;
        Diag.put("aggiornamento.sha256", (r == null ? "?" : r.tag) + " · " + (res == null ? "corrisponde (" + got.substring(0, 12) + "…)" : res + ": APK rifiutato"));
        return res;
    }

    static String sha256(byte[] b) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(b);
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format(java.util.Locale.ROOT, "%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** null se l'APK è firmato con la stessa chiave del launcher installato, altrimenti il motivo. */
    @SuppressWarnings("deprecation")
    private String sameSigner(byte[] apk) {
        File f = new File(ctx.getCacheDir(), "update-sig.apk");
        try {
            try (OutputStream os = new FileOutputStream(f)) {
                os.write(apk);
            }
            PackageManager pm = ctx.getPackageManager();
            PackageInfo a = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNATURES);
            PackageInfo me = pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNATURES);
            if (a == null || a.signatures == null || a.signatures.length == 0) return "firma dell'APK non leggibile";
            if (!ctx.getPackageName().equals(a.packageName)) return "pacchetto diverso (" + a.packageName + ")";
            java.util.Set<String> x = new java.util.HashSet<>(), y = new java.util.HashSet<>();
            for (android.content.pm.Signature s : a.signatures) x.add(s.toCharsString());
            for (android.content.pm.Signature s : me.signatures) y.add(s.toCharsString());
            return x.equals(y) ? null : "firma diversa da quella del launcher installato";
        } catch (Exception e) {
            return "controllo della firma non riuscito (" + e.getClass().getSimpleName() + ")";
        } finally {
            f.delete();
        }
    }

    /** 1.4.0 (punto 6): esito dell'ULTIMO controllo da remoto riuscito (ora, versione / numero di avvisi). */
    public static volatile long lastOkAt, lastNoticesOkAt;
    public static volatile String lastOkVersion = "";
    public static volatile int lastNoticesN;

    /** 1.0.3 (Controllo funzioni): legge latest.json e avvisi.json senza toccare lo stato degli aggiornamenti. */
    public static String[] probeRemote() {
        String[] out = new String[2];
        try {
            out[0] = new JSONObject(get(OWN_RAW + "releases/latest.json")).optString("version", "?");
        } catch (Exception e) {
            out[0] = null;
        }
        try {
            JSONArray a = new JSONObject(get(OWN_RAW + "releases/avvisi.json")).optJSONArray("avvisi");
            out[1] = String.valueOf(a == null ? 0 : a.length());
        } catch (Exception e) {
            out[1] = null;
        }
        return out;
    }

    /** 1.0.4: GET di un file piccolo di testo (animazioni.json). */
    public static String getText(String url) throws IOException {
        return get(url);
    }

    /** GET di un file piccolo (JSON) dal proprio repository. */
    private static String get(String url) throws IOException {
        if (!url.startsWith(OWN_RAW)) throw new IOException("indirizzo non ammesso");
        HttpURLConnection c = open(url, "", "application/json");
        c.setInstanceFollowRedirects(false);
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new HttpError("HTTP " + code);
        }
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) {
                bo.write(b, 0, n);
                if (bo.size() > 256 * 1024) throw new IOException("file troppo grande");
            }
            return bo.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    /** Confronta versioni tipo "v0.3.0" e "0.2.0" numero per numero. */
    static int compare(String a, String b) {
        int[] x = nums(a), y = nums(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0, q = i < y.length ? y[i] : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    private static int[] nums(String v) {
        String[] parts = v.replaceAll("[^0-9.]", "").split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                out[i] = 0;
            }
        }
        return out;
    }

    /** true se il launcher ha il permesso di installare senza conferma (firmato con la chiave platform). */
    public boolean canInstallSilently() {
        return ctx.checkSelfPermission("android.permission.INSTALL_PACKAGES") == PackageManager.PERMISSION_GRANTED;
    }
}
