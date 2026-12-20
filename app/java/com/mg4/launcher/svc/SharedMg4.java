// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 1.3.3 (blocco 1): cartella comune MG4 nella memoria dell'infotainment, condivisa con MG4 Radio (decisione di Ernesto
 * del 06/12). I dati restano anche se una delle due app viene tolta e nessuno scarica due volte.
 * <pre>
 *   MG4/loghi/&lt;CC&gt;/            pacchetto del paese (un file per stazione + alias.txt), come prima
 *   MG4/loghi/indice.json      versione e SHA-256 dei pacchetti presenti
 *   MG4/loghi/_stazioni/       loghi trasmessi dalle stazioni DAB, solo se il pacchetto non ne ha uno
 *   MG4/radio/preferiti.json   solo SWI69/SWI132 (qui non si usa: su SWI68 i preferiti sono del servizio radio)
 *   MG4/radio/dab-elenco.json  solo SWI69/SWI132
 *   MG4/.lock                  blocco contro due scritture insieme (launcher e MG4 Radio)
 * </pre>
 * Regole: si scrive in un file temporaneo nella stessa cartella e si rinomina a fine scrittura (mai un file a metà); i
 * file JSON tengono l'ultima copia buona (.bak) e uno rotto si ignora; prima di scrivere si rilegge e si applica solo la
 * propria modifica (unione, non sovrascrittura).
 * <p>
 * Permesso (strada scelta, "A"): memoria condivisa di Android 9 con WRITE_EXTERNAL_STORAGE, che il launcher si concede
 * da solo con la firma platform (GRANT_RUNTIME_PERMISSIONS), come già fa per i profili. Se lettura o scrittura non
 * riescono, il launcher tiene i loghi nella sua memoria privata come prima e lo scrive nel log
 * (radio.condivisa.permesso).
 */
public final class SharedMg4 {
    public static final int FORMAT = 1;
    /** Solo per le prove: cartella al posto di /storage/emulated/0/MG4. */
    static volatile File testRoot;
    private static volatile Boolean usable;
    private static volatile long checkedAt;
    private static volatile String lastCheck = "non ancora controllata";

    private SharedMg4() {}

    public static File root() {
        File t = testRoot;
        return t != null ? t : new File(Environment.getExternalStorageDirectory(), "MG4");
    }

    public static File logos() {
        return new File(root(), "loghi");
    }

    public static File stationLogos() {
        return new File(logos(), "_stazioni");
    }

    public static File radio() {
        return new File(root(), "radio");
    }

    // ---- permesso -----------------------------------------------------------------------------

    /** Concede al launcher lettura e scrittura della memoria condivisa (firma platform). true se concesse. */
    public static boolean grantStorage(Context c) {
        if (testRoot != null) return true;
        boolean all = true;
        for (String perm : new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE}) {
            if (c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) continue;
            try {
                PackageManager pm = c.getPackageManager();
                pm.getClass().getMethod("grantRuntimePermission", String.class, String.class, android.os.UserHandle.class)
                        .invoke(pm, c.getPackageName(), perm, android.os.Process.myUserHandle());
            } catch (Throwable ignored) {
            }
            if (c.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) all = false;
        }
        return all;
    }

    /**
     * Prova vera della cartella comune: permesso, cartella, scrittura di un file temporaneo, rinomina, rilettura,
     * cancellazione, blocco. Riga radio.condivisa.permesso. Thread di lavoro. {"ok"|"no", testo}.
     */
    public static String[] permissionCheck(Context c) {
        boolean granted = grantStorage(c);
        File r = root();
        String res;
        boolean ok = false;
        try {
            if (!r.isDirectory() && !r.mkdirs()) throw new IOException("cartella " + r.getPath() + " non creata");
            byte[] probe = ("prova " + System.currentTimeMillis()).getBytes("UTF-8");
            File f = new File(r, ".prova-" + android.os.Process.myPid());
            locked(() -> {
                writeAtomic(f, probe);
                return null;
            });
            byte[] back = read(f, 1024);
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            if (!java.util.Arrays.equals(probe, back)) throw new IOException("file riletto diverso");
            ok = true;
            res = "✓ lettura e scrittura in " + r.getPath() + " (permesso di scrittura: " + (granted ? "concesso" : "non concesso") + ")";
        } catch (Throwable e) {
            res = "✗ cartella comune non usabile: " + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " " + e.getMessage())
                    + " (permesso di scrittura: " + (granted ? "concesso" : "non concesso") + ") · loghi nella memoria del launcher";
        }
        usable = ok;
        checkedAt = System.currentTimeMillis();
        lastCheck = res;
        Diag.put("radio.condivisa.permesso", res);
        return new String[]{ok ? "ok" : "no", res};
    }

    /** La cartella comune si può usare? Controllo una volta (ripetuto dopo 10 minuti se non andava). */
    public static boolean usable(Context c) {
        Boolean u = usable;
        if (u == null || !u && System.currentTimeMillis() - checkedAt > 10 * 60_000L) permissionCheck(c);
        return Boolean.TRUE.equals(usable);
    }

    public static String lastCheck() {
        return lastCheck;
    }

    // ---- blocco e scrittura sicura -----------------------------------------------------------

    public interface Io<T> {
        T run() throws Exception;
    }

    /**
     * Esegue job con il blocco MG4/.lock (anche fra app diverse: blocco del sistema sul file, che si libera da solo se
     * l'app si ferma). Aspetta al massimo 10 s.
     */
    public static synchronized <T> T locked(Io<T> job) throws Exception {
        File r = root();
        if (!r.isDirectory() && !r.mkdirs()) throw new IOException("cartella non creata");
        try (RandomAccessFile raf = new RandomAccessFile(new File(r, ".lock"), "rw"); FileChannel ch = raf.getChannel()) {
            FileLock lock = null;
            long until = System.currentTimeMillis() + 10_000;
            while (lock == null) {
                try {
                    lock = ch.tryLock();
                } catch (java.nio.channels.OverlappingFileLockException e) {
                    lock = null;
                }
                if (lock != null) break;
                if (System.currentTimeMillis() > until) throw new IOException("cartella comune occupata da un'altra app");
                Thread.sleep(100);
            }
            try {
                return job.run();
            } finally {
                lock.release();
            }
        }
    }

    /** Scrive in un file temporaneo nella stessa cartella e lo rinomina: chi legge non vede mai un file a metà. */
    public static void writeAtomic(File f, byte[] data) throws IOException {
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("cartella non creata: " + dir.getName());
        File tmp = new File(dir, "." + f.getName() + ".tmp-" + android.os.Process.myPid());
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(data);
            o.getFD().sync();
        }
        if (!tmp.renameTo(f)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("rinomina non riuscita: " + f.getName());
        }
    }

    /** JSON con l'ultima copia buona: la versione attuale diventa .bak e poi si scrive la nuova. */
    public static void writeJson(File f, JSONObject o) throws Exception {
        byte[] data = o.toString(1).getBytes("UTF-8");
        if (f.isFile() && readJsonFile(f) != null) writeAtomic(new File(f.getParentFile(), f.getName() + ".bak"), read(f, 4_000_000));
        writeAtomic(f, data);
    }

    /** JSON letto; se il file è rotto o manca si usa l'ultima copia buona (.bak); null se non c'è niente di buono. */
    public static JSONObject readJson(File f) {
        JSONObject o = readJsonFile(f);
        if (o != null) return o;
        return readJsonFile(new File(f.getParentFile(), f.getName() + ".bak"));
    }

    private static JSONObject readJsonFile(File f) {
        try {
            if (!f.isFile()) return null;
            return new JSONObject(new String(read(f, 4_000_000), "UTF-8"));
        } catch (Throwable e) {
            return null;
        }
    }

    static byte[] read(File f, int max) throws IOException {
        if (f.length() > max) throw new IOException("file troppo grande: " + f.getName());
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream((int) Math.max(16, f.length()));
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }

    // ---- indice dei loghi --------------------------------------------------------------------

    /** MG4/loghi/indice.json: {"formato":1,"pacchetti":{"IT":{"versione":3,"sha256":"…","fonte":"internet","app":…,"data":…}}}. */
    public static File indexFile() {
        return new File(logos(), "indice.json");
    }

    /** Voce del pacchetto nell'indice (null se manca). */
    public static JSONObject indexEntry(String cc) {
        JSONObject idx = readJson(indexFile());
        JSONObject p = idx == null ? null : idx.optJSONObject("pacchetti");
        return p == null ? null : p.optJSONObject(cc);
    }

    /** Aggiorna (entry) o toglie (null) un pacchetto nell'indice: rilettura, modifica, scrittura. Da chiamare dentro locked. */
    public static void putIndex(String cc, JSONObject entry) throws Exception {
        JSONObject idx = readJson(indexFile());
        if (idx == null) idx = new JSONObject();
        JSONObject p = idx.optJSONObject("pacchetti");
        if (p == null) p = new JSONObject();
        if (entry == null) p.remove(cc);
        else {
            entry.put("app", "com.mg4.launcher");
            entry.put("data", new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()));
            p.put(cc, entry);
        }
        idx.put("formato", FORMAT);
        idx.put("pacchetti", p);
        writeJson(indexFile(), idx);
    }

    // ---- elenchi di stazioni (preferiti e DAB delle SWI69/SWI132) --------------------------------

    public interface Key {
        String of(JSONObject station);
    }

    /** Stazioni del file ({"formato":1,"stazioni":[…]}); vuoto se il file manca o è rotto (e non c'è copia buona). */
    public static JSONArray readStations(File f) {
        JSONObject o = readJson(f);
        JSONArray a = o == null ? null : o.optJSONArray("stazioni");
        return a == null ? new JSONArray() : a;
    }

    /**
     * Unione, non sovrascrittura: si rilegge il file, si aggiungono/aggiornano le stazioni di add e si tolgono quelle
     * con chiave in remove (una stazione tolta da una delle due app sparisce per tutte e due). Con il blocco.
     * @return elenco risultante
     */
    public static JSONArray updateStations(File f, List<JSONObject> add, Collection<String> remove, Key key) throws Exception {
        return locked(() -> {
            Map<String, JSONObject> m = new LinkedHashMap<>();
            JSONArray cur = readStations(f);
            for (int i = 0; i < cur.length(); i++) {
                JSONObject s = cur.optJSONObject(i);
                if (s != null) m.put(key.of(s), s);
            }
            if (remove != null) for (String k : remove) m.remove(k);
            if (add != null) for (JSONObject s : add) m.put(key.of(s), s);
            JSONArray out = new JSONArray();
            for (JSONObject s : m.values()) out.put(s);
            writeJson(f, new JSONObject().put("formato", FORMAT).put("stazioni", out));
            return out;
        });
    }

    // ---- copia di cartelle -------------------------------------------------------------------

    /** Copia i file di src (solo un livello) in una cartella temporanea dentro dstParent e la rinomina in name. */
    public static int copyDir(File src, File dstParent, String name) throws IOException {
        File tmp = new File(dstParent, "." + name + ".tmp-" + android.os.Process.myPid());
        deleteTree(tmp);
        if (!tmp.mkdirs()) throw new IOException("cartella temporanea non creata");
        int n = 0;
        File[] fs = src.listFiles();
        if (fs != null) for (File f : fs) {
            if (!f.isFile()) continue;
            try (InputStream in = new FileInputStream(f); FileOutputStream o = new FileOutputStream(new File(tmp, f.getName()))) {
                byte[] buf = new byte[16384];
                int r;
                while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
            }
            n++;
        }
        File dst = new File(dstParent, name);
        deleteTree(dst);
        if (!tmp.renameTo(dst)) {
            deleteTree(tmp);
            throw new IOException("rinomina non riuscita: " + name);
        }
        return n;
    }

    public static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** Solo per le prove. */
    static void resetForTest() {
        usable = null;
        checkedAt = 0;
        lastCheck = "non ancora controllata";
    }
}
