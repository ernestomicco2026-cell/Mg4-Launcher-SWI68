// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 2.0.3 (punto 3): collegamento con MG4 Radio, contratto versione 1 (docs/collegamento-launcher.md di MG4 Radio 0.1.9).
 * Quando c'è MG4 Radio con il meta-data mg4.radio_collegamento = 1, stazione, nome già pulito, testo RDS/DLS,
 * preferite e loghi arrivano da lei, e i comandi della radio (riquadro, barra, levetta, menu rapido) vanno a lei.
 * Senza MG4 Radio, o con il provider che non risponde entro 5 s, il launcher fa da solo come prima e riprova al prossimo
 * cambio di sorgente.
 *
 * Letture: un ContentObserver su /stato e /preferite (MG4 Radio avvisa a ogni cambio, al più ogni 250 ms) e, solo con la
 * radio in onda, una lettura ogni 30 s: MG4 Radio legge la radio in sottofondo solo nei 60 s dopo una lettura, quindi
 * senza questa le notifiche si fermerebbero. Nessun giro continuo.
 */
public final class Mg4RadioLink {
    public static final String PKG = "com.mg4.radio";
    public static final String META = "mg4.radio_collegamento";
    public static final String PERMISSION = "com.mg4.radio.permission.COLLEGAMENTO";
    public static final String AUTH = "com.mg4.radio.collegamento";
    public static final Uri STATO = Uri.parse("content://" + AUTH + "/stato");
    public static final Uri PREFERITE = Uri.parse("content://" + AUTH + "/preferite");
    public static final String ACTION_CMD = "com.mg4.radio.action.COMANDO";
    public static final String ACTION_ESITO = "com.mg4.radio.action.ESITO";
    public static final String RECEIVER = "com.mg4.radio.Comandi";
    public static final int VERSION = 1;
    static final long TIMEOUT_MS = 5000;
    static final long KEEPALIVE_MS = 30_000;

    /** Stato letto da /stato. */
    public static final class Now {
        public String band = "";        // FM, DAB o vuoto
        public int khz, sid, eid, index, channel, pty;
        public String name = "", text = "", logo = "", genre = "";
        public boolean playing, favorite, ready;
    }

    /** Una riga di /preferite. */
    public static final class Fav {
        public int position, khz, sid, eid, index, channel;
        public String name = "", band = "", logo = "";
    }

    private final Context ctx;
    private final Runnable onChange;
    private final HandlerThread thread = new HandlerThread("mg4-radio-link");
    private final Handler bg;
    private volatile ExecutorService io = Executors.newSingleThreadExecutor();
    private ContentObserver observer;
    private BroadcastReceiver esito;
    private volatile boolean active;       // contratto in uso
    private volatile String reason = "non ancora controllato";
    private volatile Now now;
    private volatile List<Fav> favs = new ArrayList<>();
    private final java.util.HashMap<String, Bitmap> logos = new java.util.HashMap<>();
    private volatile boolean keepAlive;
    private int commands, reads;
    private String lastCmd = "nessuno", lastEsito = "nessuno";

    public Mg4RadioLink(Context c, Runnable onChange) {
        this.ctx = c.getApplicationContext();
        this.onChange = onChange;
        thread.start();
        bg = new Handler(thread.getLooper());
    }

    /** MG4 Radio installata con il contratto 1 e permesso concesso (stessa firma di piattaforma). */
    public static String check(Context c) {
        try {
            ApplicationInfo ai = c.getPackageManager().getApplicationInfo(PKG, PackageManager.GET_META_DATA);
            Object v = ai.metaData == null ? null : ai.metaData.get(META);
            return RadioLinkRule.unavailable(true, v == null ? null : String.valueOf(v),
                    c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED);
        } catch (PackageManager.NameNotFoundException e) {
            return RadioLinkRule.unavailable(false, null, false);
        } catch (Throwable e) {
            return "errore nel controllo (" + e.getClass().getSimpleName() + ")";
        }
    }

    /** Avvio o nuovo tentativo (all'avvio e a ogni cambio di sorgente). */
    public void retry(String why) {
        bg.post(() -> connect(why));
    }

    private void connect(String why) {
        String no = check(ctx);
        if (no != null) {
            setFallback(no);
            return;
        }
        if (observer == null) {
            observer = new ContentObserver(bg) {
                @Override
                public void onChange(boolean selfChange, Uri uri) {
                    readAll("avviso di MG4 Radio");
                }
            };
            try {
                ctx.getContentResolver().registerContentObserver(STATO, false, observer);
                ctx.getContentResolver().registerContentObserver(PREFERITE, false, observer);
            } catch (Throwable e) {
                observer = null;
                setFallback("osservatore non registrato (" + e.getClass().getSimpleName() + ")");
                return;
            }
        }
        if (esito == null) {
            esito = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    noteEsito(i.getStringExtra("cmd"), i.getStringExtra("esito"), i.getStringExtra("motivo"), i.getStringExtra("id"));
                }
            };
            try {
                ctx.registerReceiver(esito, new IntentFilter(ACTION_ESITO), PERMISSION, bg);
            } catch (Throwable e) {
                esito = null;
            }
        }
        readAll("collegamento (" + why + ")");
    }

    private void setFallback(String why) {
        boolean was = active;
        active = false;
        reason = why;
        Diag.put("radio.fonte", "launcher (" + why + ")");
        verify();
        if (was && onChange != null) onChange.run();
    }

    /** Lettura di /stato e /preferite con un limite di 5 s: oltre, il launcher torna a fare da solo. */
    private void readAll(String why) {
        Future<Object[]> f = io.submit(() -> new Object[]{readNow(), readFavs()});
        try {
            Object[] r = f.get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
            Now n = (Now) r[0];
            if (n == null) {
                setFallback("/stato vuoto o non leggibile");
                return;
            }
            @SuppressWarnings("unchecked") List<Fav> l = (List<Fav>) r[1];
            boolean was = active;
            now = n;
            if (l != null) favs = l;
            active = true;
            reads++;
            reason = "";
            if (!was) Diag.put("radio.fonte", "MG4 Radio (contratto " + VERSION + ") · " + why);
            verify();
            if (onChange != null) onChange.run();
        } catch (java.util.concurrent.TimeoutException e) {
            f.cancel(true);
            // una lettura bloccata terrebbe fermo l'esecutore: se ne prende uno nuovo per il prossimo tentativo
            ExecutorService old = io;
            io = Executors.newSingleThreadExecutor();
            old.shutdownNow();
            setFallback("il provider non ha risposto in " + (TIMEOUT_MS / 1000) + " s, si riprova al prossimo cambio di sorgente");
        } catch (Throwable e) {
            Throwable c = e.getCause() != null ? e.getCause() : e;
            setFallback("lettura non riuscita (" + c.getClass().getSimpleName() + ")");
        }
    }

    private Now readNow() {
        try (Cursor c = ctx.getContentResolver().query(STATO, null, null, null, null)) {
            if (c == null || !c.moveToFirst()) return null;
            Now n = new Now();
            n.band = str(c, "banda");
            n.khz = num(c, "frequenza");
            n.sid = num(c, "sid");
            n.eid = num(c, "eid");
            n.index = num(c, "indice");
            n.channel = num(c, "canale");
            n.name = str(c, "nome");
            n.text = str(c, "testo");
            n.playing = num(c, "in_riproduzione") == 1;
            n.favorite = num(c, "preferita") == 1;
            n.logo = str(c, "logo");
            n.genre = str(c, "genere");
            n.pty = num(c, "pty");
            n.ready = num(c, "pronta") == 1;
            return n;
        }
    }

    private List<Fav> readFavs() {
        List<Fav> out = new ArrayList<>();
        try (Cursor c = ctx.getContentResolver().query(PREFERITE, null, null, null, null)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                Fav f = new Fav();
                f.position = num(c, "posizione");
                f.name = str(c, "nome");
                f.band = str(c, "banda");
                f.khz = num(c, "frequenza");
                f.sid = num(c, "sid");
                f.eid = num(c, "eid");
                f.index = num(c, "indice");
                f.channel = num(c, "canale");
                f.logo = str(c, "logo");
                out.add(f);
            }
        }
        return out;
    }

    private static String str(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        if (i < 0 || c.isNull(i)) return "";
        String s = c.getString(i);
        return s == null ? "" : s;
    }

    private static int num(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        return i < 0 || c.isNull(i) ? 0 : c.getInt(i);
    }

    /** Logo dall'uri del provider (cache per uri). Solo dopo lo sblocco ne arrivano: prima resta null. */
    public Bitmap logo(String uri) {
        if (uri == null || uri.isEmpty() || !uri.startsWith("content://" + AUTH + "/logo/")) return null;
        synchronized (logos) {
            if (logos.containsKey(uri)) return logos.get(uri);
        }
        Bitmap b = null;
        try (java.io.InputStream in = ctx.getContentResolver().openInputStream(Uri.parse(uri))) {
            if (in != null) b = BitmapFactory.decodeStream(in);
        } catch (Throwable ignored) {
        }
        synchronized (logos) {
            if (logos.size() > 64) logos.clear();
            if (b != null) logos.put(uri, b);
        }
        return b;
    }

    /** Svuota la cache dei loghi presi da MG4 Radio (con «Aggiorna» dei loghi). */
    public void clearLogos() {
        synchronized (logos) {
            logos.clear();
        }
    }

    public boolean active() {
        return active && now != null;
    }

    public Now now() {
        return now;
    }

    public List<Fav> favorites() {
        return favs;
    }

    /** Con la radio in onda una lettura ogni 30 s (MG4 Radio legge in sottofondo solo nei 60 s dopo una lettura). */
    public void setRadioOn(boolean on) {
        if (on == keepAlive) return;
        keepAlive = on;
        if (on) bg.postDelayed(keep, KEEPALIVE_MS);
        else bg.removeCallbacks(keep);
    }

    private final Runnable keep = new Runnable() {
        @Override
        public void run() {
            if (!keepAlive) return;
            if (active) readAll("lettura periodica (30 s)");
            bg.postDelayed(this, KEEPALIVE_MS);
        }
    };

    /** Comando a MG4 Radio (broadcast esplicito, con il permesso). false se il contratto non è attivo. */
    public boolean command(String cmd, String band, int khz, long sid, String why) {
        return command(cmd, band, khz, sid, why, null);
    }

    private Runnable refuseFallback;
    private String refuseId = "";

    /**
     * Come sopra; onRefuse = cosa fare se MG4 Radio risponde «rifiutato» o «non_pronta» (per «sintonizza»: una stazione
     * dell'elenco della radio che MG4 Radio non ha nei suoi elenchi). Allora il launcher sintonizza da solo come prima.
     */
    public boolean command(String cmd, String band, int khz, long sid, String why, Runnable onRefuse) {
        if (!active()) return false;
        synchronized (this) {
            refuseFallback = onRefuse;
            refuseId = onRefuse == null ? "" : cmd + "#" + (commands + 1);
        }
        if (onRefuse != null) why = why + " [" + refuseId + "]";
        try {
            Intent i = new Intent(ACTION_CMD).setClassName(PKG, RECEIVER).putExtra("cmd", cmd)
                    .putExtra("rispondi_a", ctx.getPackageName()).putExtra("id", why);
            if ("sintonizza".equals(cmd)) {
                i.putExtra("banda", band);
                if ("DAB".equals(band)) i.putExtra("sid", sid);
                else i.putExtra("frequenza", khz);
            }
            ctx.sendBroadcast(i, PERMISSION);
            synchronized (this) {
                commands++;
                lastCmd = cmd + " (" + why + ")";
            }
            Diag.put("radio.comandoMg4Radio", "inviato «" + cmd + "» · " + why);
            verify();
            return true;
        } catch (Throwable e) {
            Diag.put("radio.comandoMg4Radio", "non inviato «" + cmd + "»: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private void noteEsito(String cmd, String esito, String motivo, String id) {
        Runnable fb = null;
        synchronized (this) {
            lastEsito = cmd + " → " + esito + (motivo == null || motivo.isEmpty() ? "" : " (" + motivo + ")");
            if (refuseFallback != null && id != null && id.endsWith("[" + refuseId + "]")) {
                if (!"riuscito".equals(esito)) fb = refuseFallback;
                refuseFallback = null;
            }
        }
        Diag.put("radio.comandoMg4Radio", "esito " + lastEsito + (fb != null ? " · lo fa il launcher come prima" : ""));
        verify();
        if (fb != null) fb.run();
    }

    private void verify() {
        Now n = now;
        String line;
        if (active && n != null) {
            line = "✓ fonte MG4 Radio (contratto " + VERSION + ") · letture " + reads + " · in onda " + (n.band.isEmpty() ? "nessuna stazione" : n.band)
                    + " · nome " + (n.name.isEmpty() ? "solo frequenza" : "sì") + " · logo " + (n.logo.isEmpty() ? "no" : "sì")
                    + " · preferite " + favs.size() + " · pronta " + (n.ready ? "sì" : "no")
                    + " · comandi " + commands + " (ultimo " + lastCmd + ", esito " + lastEsito + ")";
        } else {
            line = "· fonte launcher (" + reason + ")";
        }
        Diag.put("verifica.collegamentoRadio", line);
    }

    public void stop() {
        try {
            if (observer != null) ctx.getContentResolver().unregisterContentObserver(observer);
        } catch (Throwable ignored) {
        }
        try {
            if (esito != null) ctx.unregisterReceiver(esito);
        } catch (Throwable ignored) {
        }
        observer = null;
        esito = null;
        keepAlive = false;
        bg.removeCallbacksAndMessages(null);
        thread.quitSafely();
        io.shutdownNow();
    }
}
