// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Calendar;
import java.util.Map;
import java.util.TreeMap;

/**
 * 2.0.5: STUDIO DEI DATI 4G, SOLO LETTURA. Serve a capire, auto per auto, quali dati della SIM si possono leggere. Chi usa
 * il launcher non vede niente: si scrive solo nei log.
 * <ul>
 *   <li>studio.dati4g.traffico: totale, usato e rimasto, chiesti al servizio dell'auto (com.saicvehicleservice, expand con
 *       stato 2, la stessa domanda delle Impostazioni originali) una volta al giorno al massimo. Al server MG parla il
 *       servizio, mai il launcher. L'unità di misura non è scritta nel firmware: numeri grezzi, accanto ai MB dello schermo;</li>
 *   <li>studio.dati4g: dati accesi (IDataUsageService.getDataEnabled). Segnale, tipo di rete e operatore: su questa
 *       variante non c'è una strada sicura (il servizio engmode manda anche l'IMSI e non si usa);</li>
 *   <li>studio.dati4g.schermo: rete predefinita e MB per interfaccia ({@link NetCounters});</li>
 *   <li>verifica.studioDati: solo letture, tentativi di oggi, valori nascosti nei log.</li>
 * </ul>
 * Le chiamate possibili sono solo quelle di {@link DataGate}. Il servizio dell'auto non si fa mai partire (collegamento
 * senza BIND_AUTO_CREATE) e prima si controlla che sia quello giusto dal descrittore.
 */
public final class StudioDati {
    static final String VEHICLE_PKG = "com.saicvehicleservice", VEHICLE_CLS = "com.saicvehicleservice.service.VehicleService";
    static final String CALLBACK_DESC = "com.saicvehicleservice.inteface.IExpandCallback";   // «inteface» è scritto così nell'originale
    static final String SYS_PKG = "com.saicmotor.service.systemsettings", SYS_CLS = "com.saicmotor.service.systemsettings.SettingsService",
            SYS_ACTION = "com.saicmotor.service.systemsettings.IDataUsageService";
    static final long WAIT_BOOT_MS = 3 * 60_000L, CHECK_MS = 60_000L, EVERY_MS = 5 * 60_000L, REPLY_MS = 30_000L, RETRY_BIND_MS = 15 * 60_000L;
    private static final long LOG_STEP = 50_000_000L;   // una riga nuova ogni 50 MB, non a ogni lettura

    private static StudioDati it;

    private final Context app;
    private final SharedPreferences sp;
    private final Handler bg, main = new Handler(Looper.getMainLooper());
    private NetCounters counters;
    private ServiceLink dataLink;
    private String lastState = "", screenKey = "", simIface = "";
    private long screenLogged = -1, nextBind;
    private Session session;
    private String verifyKey = "";

    /** Dalla home, che nasce solo a utente sbloccato. Prima dello sblocco non si apre niente. */
    public static synchronized void start(Context c) {
        if (it != null || !StartGuard.unlocked(c)) return;
        it = new StudioDati(c.getApplicationContext());
        it.begin();
    }

    StudioDati(Context c) {
        app = c;
        sp = c.getSharedPreferences("mg4studiodati", Context.MODE_PRIVATE);
        HandlerThread t = new HandlerThread("mg4-dati");
        t.setDaemon(true);
        t.start();
        bg = new Handler(t.getLooper());
    }

    private void begin() {
        Diag.put("studio.dati4g.operatore", "non previsto su questa variante");
        // ripartiti nello stesso giorno: il log di questo avvio dice com'è andata la richiesta di oggi
        if (sp.getInt("giorno", 0) == today()) say("già letto oggi in un altro avvio: " + sp.getString("esito", "nessuna risposta"));
        dataLink = new ServiceLink(app, "studio.dati4g", ServiceLink.byComponent(SYS_PKG, SYS_CLS, SYS_ACTION));
        dataLink.setAutoCreate(false);   // il servizio lo avvia il sistema: noi non lo facciamo partire
        dataLink.start();
        bg.postDelayed(periodic, 30_000);
        bg.postDelayed(traffic, WAIT_BOOT_MS);
        try {
            app.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context x, Intent i) {
                    bg.post(() -> screen(true));   // fine dell'avvio: ultimo conteggio, se c'è ancora tempo
                }
            }, new IntentFilter(Intent.ACTION_SHUTDOWN));
        } catch (Throwable ignored) {
        }
    }

    // ---- ogni 5 minuti: dati accesi (solo con la home davanti) e MB dello schermo --------------------------------------

    private final Runnable periodic = new Runnable() {
        @Override
        public void run() {
            try {
                screen(false);
                verify();
            } catch (Throwable e) {
                Diag.put("studio.dati4g.schermo", "errore " + e.getClass().getSimpleName());
            }
            main.post(() -> {
                if (com.mg4.launcher.MainActivity.launcherInFront()) bg.post(StudioDati.this::state);
            });
            bg.postDelayed(this, EVERY_MS);
        }
    };

    /** studio.dati4g: dati accesi. */
    void state() {
        String s;
        IBinder b = dataLink == null ? null : dataLink.binder();
        if (b == null) s = "dati accesi: non letto (servizio delle impostazioni non collegato)";
        else {
            try {
                if (!DataGate.DATA_DESC.equals(b.getInterfaceDescriptor())) s = "dati accesi: non letto (descrittore diverso)";
                else if (!DataGate.allowed(DataGate.DATA_DESC, DataGate.DATA_GET, 0)) s = "dati accesi: lettura non permessa";
                else {
                    int v = Rpc.callInt(b, DataGate.DATA_DESC, DataGate.DATA_GET);
                    s = "dati accesi: getDataEnabled = " + v + (v == 1 ? " (accesi?)" : v == 0 ? " (spenti?)" : " (significato non noto)")
                            + (internet() ? " · internet funziona" : " · internet non confermato");
                }
            } catch (Throwable e) {
                s = "dati accesi: non letto (" + e.getClass().getSimpleName() + ")";
            }
        }
        s += " · segnale e tipo di rete: non previsti su questa variante";
        if (s.equals(lastState)) return;
        lastState = s;
        Diag.put("studio.dati4g", s);
    }

    /** studio.dati4g.schermo: rete predefinita e MB in questo avvio per interfaccia. */
    void screen(boolean last) {
        if (counters == null) counters = NetCounters.load(sp.getString("contatori", null));
        String iface = "", kind = "nessuna";
        try {
            ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm == null ? null : cm.getActiveNetwork();
            if (n != null) {
                LinkProperties lp = cm.getLinkProperties(n);
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (lp != null && NetCounters.usable(lp.getInterfaceName())) iface = lp.getInterfaceName();   // solo il nome, mai indirizzi
                kind = nc == null ? "non si sa" : nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                        : nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "ethernet"
                        : nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "cellulare" : "altro tipo";
            }
        } catch (Throwable ignored) {
        }
        if (!iface.isEmpty() && !"Wi-Fi".equals(kind) && !iface.equals(simIface)) {
            simIface = iface;
            sp.edit().putString("interfacciaDati", iface).apply();
        }
        Map<String, Long> now = readCounters();
        if (counters.update(today(), BlackBox.bootId(), now)) {
            SharedPreferences.Editor e = sp.edit().putString("contatori", counters.save());
            if (last) e.commit();
            else e.apply();
        }
        StringBuilder sb = new StringBuilder("rete predefinita ").append(iface.isEmpty() ? "nessuna" : iface + " (" + kind + ")");
        StringBuilder names = new StringBuilder(iface + "|" + kind);
        long sum = 0;
        for (Map.Entry<String, Long> e : now.entrySet()) {
            if (e.getValue() <= 0) continue;
            sum += e.getValue();
            names.append('|').append(e.getKey());
            sb.append(" · ").append(e.getKey()).append(' ').append(NetCounters.mb(e.getValue())).append(" MB in questo avvio, ")
                    .append(NetCounters.mb(counters.day(today(), e.getKey()))).append(" oggi");
        }
        if (now.isEmpty()) sb.append(" · contatori non leggibili");
        if (!names.toString().equals(screenKey) || sum - screenLogged >= LOG_STEP || last) {
            screenKey = names.toString();
            screenLogged = sum;
            Diag.put("studio.dati4g.schermo", sb);
        } else Diag.putQuiet("studio.dati4g.schermo", sb);
    }

    /** Solo per le prove: cartella al posto di /sys/class/net. */
    static volatile File testNet;

    /** Byte ricevuti e mandati dall'avvio, per interfaccia. */
    static Map<String, Long> readCounters() {
        Map<String, Long> out = new TreeMap<>();
        File root = testNet != null ? testNet : new File("/sys/class/net");
        String[] names = root.list();
        if (names == null || names.length == 0) {
            // cartella non leggibile: solo i nomi dal sistema
            java.util.List<String> l = new java.util.ArrayList<>();
            try {
                for (java.net.NetworkInterface ni : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) l.add(ni.getName());
            } catch (Throwable ignored) {
            }
            names = l.toArray(new String[0]);
        }
        for (String n : names) {
            if (!NetCounters.usable(n)) continue;
            long rx = file(new File(root, n + "/statistics/rx_bytes")), tx = file(new File(root, n + "/statistics/tx_bytes"));
            if (rx < 0 || tx < 0) {
                rx = stats("getRxBytes", n);
                tx = stats("getTxBytes", n);
            }
            if (rx >= 0 && tx >= 0) out.put(n, rx + tx);
        }
        return out;
    }

    private static long file(File f) {
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            return Long.parseLong(r.readLine().trim());
        } catch (Throwable e) {
            return -1;
        }
    }

    private static long stats(String method, String iface) {
        try {
            return (Long) android.net.TrafficStats.class.getMethod(method, String.class).invoke(null, iface);
        } catch (Throwable e) {
            return -1;
        }
    }

    // ---- una volta al giorno: totale, usato, rimasto ------------------------------------------------------------------

    private final Runnable traffic = new Runnable() {
        @Override
        public void run() {
            try {
                tryTraffic();
            } catch (Throwable e) {
                say("errore " + e.getClass().getSimpleName());
            }
            bg.postDelayed(this, CHECK_MS);
        }
    };

    /** Perché adesso non si può chiedere (null = si può). Prima le cose che costano meno. */
    String block() {
        // con il launcher dietro un'altra app le letture sono ferme: vale la marcia degli avvisi, se no si aspetta la home
        int g = VehicleEvents.gear();
        if (SafetyPause.parked() != 1 || g != Integer.MIN_VALUE && g != 1) return "si aspetta l'auto in P";
        if (g == Integer.MIN_VALUE && !com.mg4.launcher.MainActivity.launcherInFront()) return "si aspetta la home davanti";
        if (SafetyPause.reverse()) return "retromarcia";
        if (EdgeGestures.inCall(app)) return "chiamata";
        if (RetroNet.cameraVisible()) return "telecamera davanti";
        return null;
    }

    void tryTraffic() {
        if (session != null) return;
        if (!StartGuard.unlocked(app) || SystemClock.elapsedRealtime() < WAIT_BOOT_MS) return;
        int today = today(), last = sp.getInt("giorno", 0);
        switch (DataDay.decide(today, last)) {
            case DataDay.ASK:
                break;
            case DataDay.RESET:
                sp.edit().putInt("giorno", today).putInt("richieste", 0).commit();
                say("orologio dell'auto cambiato: si riprova domani");
                return;
            default:
                return;
        }
        if (SystemClock.elapsedRealtime() < nextBind || block() != null) return;
        if (!internet()) {
            say("rete assente: si aspetta");
            return;
        }
        nextBind = SystemClock.elapsedRealtime() + RETRY_BIND_MS;
        session = new Session();
        session.open();
    }

    private boolean internet() {
        try {
            ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && (nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) || LogUploader.everOk());
        } catch (Throwable e) {
            return false;
        }
    }

    private static void say(String s) {
        Diag.put("studio.dati4g.traffico", s);
    }

    /** Un collegamento, al massimo una richiesta, 30 secondi, poi si scollega. Tutto sul filo «mg4-dati». */
    final class Session implements ServiceConnection {
        private boolean over, asked;
        private final Runnable timeout = () -> end(asked ? "nessuna risposta entro 30 s" : "servizio dell'auto non in funzione: non si fa partire");

        void open() {
            bg.postDelayed(timeout, REPLY_MS);
            boolean ok = false;
            try {
                // 0 = senza BIND_AUTO_CREATE: il servizio si arresta se parte prima dello sblocco, il launcher non lo avvia mai
                ok = app.bindService(new Intent("com.saic.vehicle.VehicleService").setComponent(new ComponentName(VEHICLE_PKG, VEHICLE_CLS)), this, 0);
            } catch (Throwable ignored) {
            }
            if (!ok) end("servizio dell'auto assente");
        }

        @Override
        public void onServiceConnected(ComponentName n, IBinder b) {
            bg.post(() -> ask(b));
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            bg.post(() -> end("servizio dell'auto chiuso durante la lettura"));
        }

        private void ask(IBinder b) {
            if (over || asked) return;
            try {
                if (b == null || !DataGate.VEHICLE_DESC.equals(b.getInterfaceDescriptor())) {
                    day();   // altra versione del servizio: domani si ricontrolla
                    end("descrittore diverso: nessuna chiamata");
                    return;
                }
                if (!DataGate.allowed(DataGate.VEHICLE_DESC, DataGate.VEHICLE_ACTIVATED, 0)) {
                    end("lettura non permessa");
                    return;
                }
                if (!Rpc.callBool(b, DataGate.VEHICLE_DESC, DataGate.VEHICLE_ACTIVATED)) {
                    day();
                    end("auto non attivata presso MG");
                    return;
                }
                if (block() != null) {   // nel frattempo l'auto è partita: nessuna richiesta, si riprova più tardi
                    end("rimandata: " + block());
                    return;
                }
                if (!DataGate.allowed(DataGate.VEHICLE_DESC, DataGate.VEHICLE_EXPAND, DataGate.EXPAND_TRAFFIC)) {
                    end("lettura non permessa");
                    return;
                }
                if (!sp.edit().putInt("giorno", today()).putInt("richieste", requests() + 1).remove("esito").commit()) {   // PRIMA di chiamare
                    end("giorno non salvato: nessuna richiesta");
                    return;
                }
                asked = true;
                verify();
                bg.removeCallbacks(timeout);
                bg.postDelayed(timeout, REPLY_MS);
                // la risposta arriva da callback; il testo che torna qui (sempre vuoto nel firmware) non si legge
                Rpc.call(b, DataGate.VEHICLE_DESC, DataGate.VEHICLE_EXPAND, p -> {
                    p.writeInt(DataGate.EXPAND_TRAFFIC);
                    p.writeStrongBinder(new Reply(this));
                });
            } catch (Throwable e) {
                end("errore " + e.getClass().getSimpleName());   // mai il messaggio
            }
        }

        /** Per oggi basta, senza aver chiesto niente al server. */
        private void day() {
            sp.edit().putInt("richieste", requests()).putInt("giorno", today()).commit();
        }

        void success(TrafficReply r) {
            if (over) return;
            if (r.problem != null) end(r.problem + (r.code == Integer.MIN_VALUE ? "" : " · code " + r.code));
            else end(numbers(r));
        }

        void end(String what) {
            if (over) return;   // risposta in ritardo: ignorata
            over = true;
            bg.removeCallbacks(timeout);
            try {
                app.unbindService(this);
            } catch (Throwable ignored) {
            }
            if (session == this) session = null;
            say(what);
            if (sp.getInt("giorno", 0) == today()) sp.edit().putString("esito", what).apply();   // solo parole e numeri nostri
            verify();
        }
    }

    /** Callback del servizio dell'auto: si legge il minimo e si passa al filo «mg4-dati». */
    final class Reply extends Binder {
        private final Session s;

        Reply(Session s) {
            this.s = s;
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                if (reply != null) reply.writeString(CALLBACK_DESC);
                return true;
            }
            if (code < 1 || code > 3) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(CALLBACK_DESC);
            if (code == 1) {
                TrafficReply r = TrafficReply.parse(data.readString());
                bg.post(() -> s.success(r));
            } else if (code == 2) {
                int c = data.readInt();   // il messaggio non si legge
                bg.post(() -> s.end(TrafficReply.failed(c) + " (codice " + c + ")"));
            } else {
                String kind = TrafficReply.error(data.readString());
                bg.post(() -> s.end(kind + " (senza codice)"));
            }
            if (reply != null) reply.writeNoException();
            return true;
        }
    }

    /** Numeri grezzi e differenza dall'ultima lettura riuscita, accanto ai MB dello schermo nello stesso periodo. */
    private String numbers(TrafficReply r) {
        StringBuilder sb = new StringBuilder("totale ").append(TrafficReply.show(r.total)).append(" · usato ").append(TrafficReply.show(r.used))
                .append(" · rimasto ").append(TrafficReply.show(r.left)).append(" · avviso ")
                .append(r.reminder > 0 ? "sì (" + r.reminder + " caratteri)" : "no").append(" · code ").append(r.code);
        screen(false);   // MB dello schermo aggiornati allo stesso momento
        String iface = simIface.isEmpty() ? sp.getString("interfacciaDati", "") : simIface;
        long tot = iface.isEmpty() ? -1 : counters.total(iface);
        int day = sp.getInt("usatoGiorno", 0), today = today();
        if (day > 0 && day < today) {
            String since = DataDay.days(day, today) == 1 ? "da ieri" : "dal " + day / 100 % 100 + "/" + day % 100 + " (mese/giorno)";
            long before = sp.getLong("usato", -1), screen = sp.getLong("schermo", -1);
            if (r.used >= 0 && before >= 0) sb.append(" · usato ").append(since).append(r.used >= before ? " +" + (r.used - before) : " ripartito da capo");
            sb.append(" · schermo ").append(since).append(' ')
                    .append(tot >= 0 && screen >= 0 && tot >= screen && iface.equals(sp.getString("schermoNome", ""))
                            ? NetCounters.mb(tot - screen) + " MB (" + iface + ")" : "non confrontabile");
        } else sb.append(" · prima lettura: confronto da domani");
        sb.append(" · unità non dichiarata dall'auto");
        sp.edit().putInt("usatoGiorno", today).putLong("usato", r.used).putLong("schermo", tot).putString("schermoNome", iface).apply();
        return sb.toString();
    }

    /** Richieste al server fatte oggi (salvate: contano anche quelle prima di un riavvio). */
    private int requests() {
        return sp.getInt("giorno", 0) == today() ? sp.getInt("richieste", 0) : 0;
    }

    private void verify() {
        int n = requests(), no = DataGate.refused();
        String s = (no > 0 ? "✗ richiesto un comando vietato (rifiutato)" : n > 1 ? "✗ troppi tentativi" : "✓ solo letture")
                + " · tentativi di oggi " + n + " su 1 al massimo";
        String line = s + " · valori nascosti " + LogGuard.count();
        // i valori nascosti crescono a ogni log preparato: da soli non fanno una riga nuova
        if (s.equals(verifyKey)) Diag.putQuiet("verifica.studioDati", line);
        else Diag.put("verifica.studioDati", line);
        verifyKey = s;
    }

    /** Solo per le prove: giorno finto (0 = vero). */
    static volatile int testDay;

    static int today() {
        if (testDay != 0) return testDay;
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH);
    }
}
