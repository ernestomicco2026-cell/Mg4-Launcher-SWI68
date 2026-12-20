// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import com.mg4.launcher.L;
import com.mg4.launcher.R;

import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 1.0.4 (punto F): pacchetti dell'animazione di ricarica. Le clip NON sono nell'APK: si scarica solo lo zip del colore
 * scelto nelle impostazioni, da releases/animazioni.json di questo repository (pacchetti nella cartella animazioni/ del repository).
 * <ul>
 *   <li>in background, con ripresa se il download si interrompe (Range), controllo sha256 e dimensione;</li>
 *   <li>se si cambia colore si scarica il nuovo e si cancella il vecchio;</li>
 *   <li>1.0.5: se il pacchetto su GitHub cambia (sha256 in animazioni.json) si riscarica, al massimo un controllo ogni 12 ore;</li>
 *   <li>se animazioni.json o il pacchetto non ci sono: niente animazione, nessun errore a schermo.</li>
 * </ul>
 * Le 8 clip si estraggono in files/animazione/&lt;colore&gt;/ (carica-&lt;colore&gt;-&lt;giorno|notte&gt;-&lt;fase&gt;.mp4).
 * 1.4.4 (punto 8B): un pacchetto per colore E cerchio (regole in {@link ChargePackLogic}); Aero 17" come prima.
 */
public final class ChargePack {
    public static final String[] PHASES = {"aggancio", "loop", "finita", "sgancio"};
    private static final String JSON_URL = Updater.OWN_RAW + "releases/animazioni.json";
    private static final long CHECK_EVERY_MS = 12 * 60 * 60_000L;

    private static volatile String state = "non controllato";
    private static volatile boolean busy;
    private static volatile boolean failed;
    /** 1.4.5 (dalla SWI133 0.3.4): true mentre l'animazione mostra i fotogrammi: il pacchetto in uso non si sostituisce. */
    public static volatile boolean inUse;
    /** 1.4.5 (dalla SWI133 0.3.4): l'ultimo download ha scartato lo zip (sha256 o dimensione diversi): si riprova al prossimo controllo. */
    private static volatile boolean retrySoon;

    private ChargePack() {}

    /** "Arctic White" → "arctic-white" (nomi dei file e degli zip). */
    public static String slug(String color) {
        return color.trim().toLowerCase(Locale.ROOT).replace(' ', '-');
    }

    public static File root(Context c) {
        return new File(c.getFilesDir(), "animazione");
    }

    /** Cartella del pacchetto Aero 17" del colore (come prima della 1.4.4). */
    public static File dir(Context c, String color) {
        return dir(c, color, ChargePackLogic.AERO);
    }

    /** 1.4.4: cartella del pacchetto di quel colore e cerchio. */
    public static File dir(Context c, String color, String wheel) {
        return new File(root(c), ChargePackLogic.packKey(slug(color), wheel));
    }

    /** Clip di una fase (pacchetto di quel colore e cerchio), null se manca. */
    public static File clip(Context c, String color, String wheel, boolean day, String phase) {
        File f = new File(dir(c, color, wheel), ChargePackLogic.clipName(slug(color), wheel, day, phase));
        return f.isFile() && f.length() > 0 ? f : null;
    }

    /** Clip Aero 17" (come prima della 1.4.4). */
    public static File clip(Context c, String color, boolean day, String phase) {
        return clip(c, color, ChargePackLogic.AERO, day, phase);
    }

    /** True se ci sono tutte le 8 clip del pacchetto di quel colore e cerchio. */
    public static boolean complete(Context c, String color, String wheel) {
        for (String ph : PHASES) {
            if (clip(c, color, wheel, true, ph) == null || clip(c, color, wheel, false, ph) == null) return false;
        }
        return true;
    }

    public static boolean complete(Context c, String color) {
        return complete(c, color, ChargePackLogic.AERO);
    }

    /**
     * 1.4.4: pacchetto da usare adesso per colore e cerchio scelti: il cerchio se completo, altrimenti Aero 17" se già
     * scaricato, altrimenti null (niente animazione). Una riga animazione.pacchetto quando cambia.
     */
    public static String use(Context c, String color, String wheel) {
        String w = ChargePackLogic.norm(wheel);
        boolean wc = complete(c, color, w);
        String used = ChargePackLogic.choose(w, wc, !wc && !ChargePackLogic.AERO.equals(w) && complete(c, color, ChargePackLogic.AERO));
        String log = ChargePackLogic.logText(slug(color), w, used, busy);
        if (!log.equals(lastUseLog)) {
            lastUseLog = log;
            Diag.put("animazione.pacchetto", log);
        }
        return used;
    }

    private static volatile String lastUseLog = "";

    public static String state() {
        return state;
    }

    public static boolean failed() {
        return failed;
    }

    public static boolean busy() {
        return busy;
    }

    /** Pacchetto Aero 17" (come prima della 1.4.4). */
    public static void ensure(Context ctx, String color, boolean force) {
        ensure(ctx, color, ChargePackLogic.AERO, force);
    }

    /**
     * Controlla il pacchetto del colore e del cerchio scelti e, se serve, lo scarica (thread a parte). force = true salta
     * l'attesa tra un controllo e l'altro (cambio di colore o di cerchio).
     */
    public static synchronized void ensure(Context ctx, String color, String wheelIn, boolean force) {
        Context c = ctx.getApplicationContext();
        SharedPreferences sp = c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
        if (busy) return;
        busy = true;
        final String wheel = ChargePackLogic.norm(wheelIn);
        final String key = ChargePackLogic.packKey(slug(color), wheel);
        final String name = color + (ChargePackLogic.AERO.equals(wheel) ? "" : " " + wheel);
        // tutto (cartelle, controllo, download) fuori dal thread principale
        new Thread(() -> {
            try {
                boolean have = complete(c, color, wheel);
                removeOthers(c, color, wheel, have);
                long last = sp.getLong("animControllo." + key, 0);
                boolean due = force || last <= 0 || System.currentTimeMillis() - last >= CHECK_EVERY_MS;
                if (have && due && inUse) {
                    // 1.4.5 (dalla SWI133 0.3.4): l'animazione sta usando clip e fotogrammi: niente controllo né sostituzione adesso,
                    // si riprova al prossimo avvio (animControllo non si aggiorna)
                    state = "pacchetto " + name + " presente (controllo aggiornamento rimandato: animazione in corso)";
                    failed = false;
                    generation++;
                    return;
                }
                if (have && (!due || !changed(c, color, wheel))) {
                    state = "pacchetto " + name + " presente";
                    failed = false;
                    if (due) sp.edit().putLong("animControllo." + key, System.currentTimeMillis()).apply();
                    buildFrames(c, color, wheel);
                    generation++;
                    return;
                }
                if (!due) return;
                sp.edit().putLong("animControllo." + key, System.currentTimeMillis()).apply();
                retrySoon = false;
                download(c, color, wheel, force);
                // 1.4.5 (dalla SWI133 0.3.4): zip scartato (per esempio un .part rimasto da un download vecchio): si riprova al prossimo
                // controllo invece di aspettare 12 ore
                if (retrySoon) sp.edit().remove("animControllo." + key).apply();
                if (complete(c, color, wheel)) {
                    // 1.4.5 (dalla SWI133 0.6.4, revisione): il ripiego Aero 17" si toglie solo se l'animazione non lo sta usando; altrimenti
                    // al prossimo controllo (removeOthers all'inizio con il pacchetto del cerchio presente)
                    if (!inUse) removeOthers(c, color, wheel, true);   // il ripiego Aero 17" non serve più
                    buildFrames(c, color, wheel);
                }
                generation++;
            } finally {
                busy = false;
            }
        }, "mg4-animazione").start();
    }

    /** Fotogrammi di tutte le clip del pacchetto (una volta sola: poi ChargeFrames li trova già pronti). */
    private static void buildFrames(Context c, String color, String wheel) {
        java.util.List<File> all = new java.util.ArrayList<>();
        for (String ph : PHASES) {
            all.add(clip(c, color, wheel, true, ph));
            all.add(clip(c, color, wheel, false, ph));
        }
        ChargeFrames.build(all.toArray(new File[0]));
    }

    /** Fotogrammi delle clip di una cartella di prova (chiavetta). */
    public static String buildFramesIn(File dir, String slug) {
        java.util.List<File> all = new java.util.ArrayList<>();
        for (String ph : PHASES) {
            all.add(clipIn(dir, slug, true, ph));
            all.add(clipIn(dir, slug, false, ph));
        }
        return ChargeFrames.build(all.toArray(new File[0]));
    }

    /** Cresce quando il pacchetto cambia (scaricato, cancellato): chi tiene in memoria complete() lo ricalcola. */
    public static volatile int generation;

    /**
     * Si tiene solo il pacchetto in uso: le cartelle e gli zip parziali degli altri colori e cerchi si cancellano.
     * 1.4.4: l'Aero 17" dello stesso colore resta finché il pacchetto del cerchio scelto non è completo (ripiego).
     */
    private static void removeOthers(Context c, String color, String wheel, boolean wantedComplete) {
        File[] list = root(c).listFiles();
        if (list == null) return;
        java.util.Set<String> keep = ChargePackLogic.keep(slug(color), wheel, wantedComplete);
        for (File f : list) {
            if (keep.contains(f.getName())) continue;
            deleteTree(f);
        }
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** Impronta (sha256) del pacchetto scaricato, salvata accanto alle clip. */
    private static File shaFile(Context c, String color, String wheel) {
        return new File(dir(c, color, wheel), "sha256");
    }

    private static String readSha(Context c, String color, String wheel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(shaFile(c, color, wheel).toPath()), "UTF-8").trim();
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeSha(Context c, String color, String wheel, String sha) {
        try (OutputStream out = new FileOutputStream(shaFile(c, color, wheel))) {
            out.write(sha.getBytes("UTF-8"));
        } catch (Exception ignored) {
        }
    }

    /** Per le prove: testo di animazioni.json (null = da GitHub). */
    static volatile String testJson;

    /** Voce di animazioni.json per colore e cerchio ("colori" per Aero 17", "cerchi"/cerchio per gli altri). */
    static JSONObject entry(String color, String wheel) throws Exception {
        String txt = testJson != null ? testJson : Updater.getText(JSON_URL);
        JSONObject o = new JSONObject(txt);
        String[] path = ChargePackLogic.jsonPath(wheel, color);
        for (int i = 0; i < path.length - 1 && o != null; i++) o = o.optJSONObject(path[i]);
        return o == null ? null : o.optJSONObject(path[path.length - 1]);
    }

    /**
     * 1.0.5: il pacchetto su GitHub è cambiato (sha256 diverso da quello scaricato)? Se animazioni.json non si legge,
     * si tiene quello che c'è. Pacchetti scaricati con la 1.0.4 (senza impronta): si prende quella attuale, senza
     * riscaricare.
     */
    private static boolean changed(Context c, String color, String wheel) {
        String want;
        try {
            JSONObject e = entry(color, wheel);
            want = e == null ? "" : e.optString("sha256", "").toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return false;
        }
        if (want.isEmpty()) return false;
        String got = readSha(c, color, wheel);
        if (got == null) {
            writeSha(c, color, wheel, want);
            return false;
        }
        if (got.equals(want)) return false;
        Diag.put("ricarica.pacchetto", "pacchetto " + color + " " + wheel + " cambiato su GitHub: si riscarica");
        return true;
    }

    /** Per le prove: download finto (url, file) al posto della rete; null = vero. */
    static volatile java.util.function.BiConsumer<String, File> testFetch;

    private static void download(Context c, String color, String wheel, boolean byUser) {
        String name = color + (ChargePackLogic.AERO.equals(wheel) ? "" : " " + wheel);
        String pk = ChargePackLogic.packKey(slug(color), wheel);
        JSONObject entry;
        try {
            entry = entry(color, wheel);
        } catch (Exception e) {
            state = "pacchetto " + name + " assente (animazioni.json non disponibile)";
            Diag.put("ricarica.pacchetto", state);
            return;
        }
        if (entry == null) {
            state = "pacchetto " + name + " assente (non c'è in animazioni.json" + (ChargePackLogic.AERO.equals(wheel) ? "" : ", voce «cerchi»") + ")";
            Diag.put("ricarica.pacchetto", state);
            return;
        }
        String url = entry.optString("url", ""), sha = entry.optString("sha256", "").toLowerCase(Locale.ROOT);
        long size = entry.optLong("size", -1);
        // 1.3.2: in Wi-Fi subito; con i dati dell'auto si chiede prima (col peso del pacchetto); la parte già
        // scaricata resta e si riprende da lì
        String key = "ricarica " + name;
        File partNow = new File(root(c), pk + ".zip.part");
        long left = size > 0 && partNow.isFile() ? Math.max(0, size - partNow.length()) : size;
        if (testFetch == null && !NetGate.allowed(c, key, L.f(R.string.net_what_charge, name), left, false, byUser,
                () -> ensure(c, color, wheel, true))) {
            state = "pacchetto " + name + " in attesa: " + Diag.value("aggiornamenti.rete");
            Diag.put("ricarica.pacchetto", state);
            return;
        }
        File root = root(c);
        //noinspection ResultOfMethodCallIgnored
        root.mkdirs();
        File part = new File(root, pk + ".zip.part");
        state = "pacchetto " + name + " in download";
        Diag.put("ricarica.pacchetto", state);
        try {
            if (testFetch != null) testFetch.accept(url, part);
            else fetch(url, part, size);
            String got = sha256(part);
            if (!got.equals(sha) || size > 0 && part.length() != size) {
                //noinspection ResultOfMethodCallIgnored
                part.delete();   // la prossima volta si riscarica da zero
                retrySoon = true;
                throw new java.io.IOException("sha256 o dimensione diversi: file scartato");
            }
            File tmp = new File(root, pk + ".tmp");
            deleteTree(tmp);
            extract(part, tmp, slug(color), wheel);
            File dst = dir(c, color, wheel);
            deleteTree(dst);
            if (!tmp.renameTo(dst)) throw new java.io.IOException("cartella non rinominata");
            writeSha(c, color, wheel, got);
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            failed = !complete(c, color, wheel);
            state = failed ? "pacchetto " + name + " incompleto" : "pacchetto " + name + " presente (scaricato ora)";
        } catch (Exception e) {
            // 1.4.5 (dalla SWI133 0.3.4): se c'era già un pacchetto completo (aggiornamento non riuscito) l'animazione continua con quello
            boolean old = complete(c, color, wheel);
            failed = !old;
            state = "pacchetto " + name + " · errore di download: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " " + e.getMessage()) + " (riprende la prossima volta"
                    + (old ? "; resta il pacchetto precedente)" : ")");
        }
        if (testFetch == null) NetGate.done(key);
        Diag.put("ricarica.pacchetto", state);
    }

    /** Download con ripresa: se c'è già una parte del file si chiede solo il resto (Range). */
    private static void fetch(String url, File part, long size) throws Exception {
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
            con.setReadTimeout(30_000);
            con.setRequestProperty("User-Agent", "MG4Launcher");
            if (have > 0) con.setRequestProperty("Range", "bytes=" + have + "-");
            int code = con.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = con.getHeaderField("Location");
                con.disconnect();
                if (loc == null) throw new java.io.IOException("redirect senza indirizzo");
                u = new URL(new URL(u), loc).toString();
                continue;
            }
            if (code == 416) {   // il file parziale è già completo (o sbagliato): lo decide lo sha256, altrimenti si riparte da zero
                con.disconnect();
                return;
            }
            boolean append = code == 206;
            if (code != 200 && code != 206) {
                con.disconnect();
                throw new java.io.IOException("HTTP " + code);
            }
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

    static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    /** 1.4.4: estrae solo le clip di quel colore e cerchio (prefisso carica-&lt;colore&gt;-, suffisso -&lt;cerchio&gt;.mp4). */
    static int extract(File zip, File to, String colorSlug, String wheel) throws Exception {
        //noinspection ResultOfMethodCallIgnored
        to.mkdirs();
        int n = 0;
        try (ZipInputStream zin = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry e;
            byte[] buf = new byte[64 * 1024];
            while ((e = zin.getNextEntry()) != null) {
                String name = new File(e.getName()).getName();
                if (e.isDirectory() || !ChargePackLogic.accept(name, colorSlug, wheel)) continue;
                try (OutputStream out = new FileOutputStream(new File(to, name))) {
                    int r;
                    while ((r = zin.read(buf)) > 0) out.write(buf, 0, r);
                }
                n++;
            }
        }
        return n;
    }

    /** Estrae solo le clip .mp4 con il prefisso atteso, senza cartelle (niente percorsi strani dentro lo zip). */
    static int extract(File zip, File to, String prefix) throws Exception {
        //noinspection ResultOfMethodCallIgnored
        to.mkdirs();
        int n = 0;
        try (ZipInputStream zin = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry e;
            byte[] buf = new byte[64 * 1024];
            while ((e = zin.getNextEntry()) != null) {
                String name = new File(e.getName()).getName();
                if (e.isDirectory() || !name.startsWith(prefix) || !name.endsWith(".mp4")) continue;
                try (OutputStream out = new FileOutputStream(new File(to, name))) {
                    int r;
                    while ((r = zin.read(buf)) > 0) out.write(buf, 0, r);
                }
                n++;
            }
        }
        return n;
    }

    // ---- prova da chiavetta USB ---------------------------------------------------------------

    /**
     * Prova dalla modalità tecnica: cerca sulla chiavetta USB uno zip animazione-&lt;colore&gt;.zip (nella cartella
     * principale), lo estrae in files/animazione/prova/ e restituisce {cartella, colore}. Null se non c'è.
     */
    public static Object[] loadFromUsb(Context c) {
        java.util.List<File> roots = new java.util.ArrayList<>();
        File[] st = new File("/storage").listFiles();
        if (st != null) for (File f : st) roots.add(f);
        File[] mr = new File("/mnt/media_rw").listFiles();
        if (mr != null) for (File f : mr) roots.add(f);
        for (File r : roots) {
            File[] zips = r.listFiles((d, n) -> n.startsWith("animazione-") && n.endsWith(".zip"));
            if (zips == null || zips.length == 0) continue;
            File zip = zips[0];
            String sl = zip.getName().substring("animazione-".length(), zip.getName().length() - 4);
            File to = new File(root(c), "prova");
            deleteTree(to);
            try {
                int n = extract(zip, to, "carica-" + sl + "-");
                Diag.put("ricarica.prova", "zip " + zip.getName() + " dalla chiavetta (" + r.getName() + ") · " + n + " clip");
                if (n > 0) return new Object[]{to, sl};
            } catch (Exception e) {
                Diag.put("ricarica.prova", "zip " + zip.getName() + " non letto: " + e.getClass().getSimpleName());
            }
        }
        return null;
    }

    /** Clip di una fase nella cartella di prova (slug del colore già pronto). */
    public static File clipIn(File dir, String slug, boolean day, String phase) {
        File f = new File(dir, "carica-" + slug + "-" + (day ? "giorno" : "notte") + "-" + phase + ".mp4");
        return f.isFile() && f.length() > 0 ? f : null;
    }
}
