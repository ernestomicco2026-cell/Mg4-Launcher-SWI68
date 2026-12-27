// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;

import com.mg4.launcher.L;
import com.mg4.launcher.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.2.0 (punto 11): profili di guida, versione del launcher (spunto da MG4 Control, nessun codice copiato).
 * <ul>
 * <li>Fino a 5 profili. Ognuno ricorda tre parti, ciascuna col suo interruttore: Guida (modalità, recupero, One Pedal,
 * voci Custom), Assistenza (LKA, assistente ACC/TJA), Comfort (riscaldamento della batteria, temperatura lato guida).
 * Ogni voce può restare "non cambiare" (-1).</li>
 * <li>Si applicano all'accensione (profilo predefinito), quando si collega un telefono legato a un profilo (riconosciuto
 * dal Bluetooth: nei log solo "telefono N") e a mano dal gruppo Guida della home. Ordine: a mano, poi telefono, poi
 * predefinito: in un viaggio un profilo automatico non copre mai uno scelto più in alto.</li>
 * <li>Solo ad auto ferma (e in P per quelli automatici): velocità e marcia rilette prima di ogni voce. Se l'auto si
 * muove ci si ferma e il log dice cosa è rimasto da fare.</li>
 * <li>Con MG4 Control installata i profili automatici sono spenti di serie (issue #49): mai due app che applicano un
 * profilo all'avvio insieme. Si possono accendere a mano.</li>
 * </ul>
 * Log profilo.applica: profilo (numero, mai il nome), motivo, voce per voce prima → dopo, esito. Il controllo automatico
 * legge l'esito dell'ultima applicazione (lastOk).
 */
public final class DriveProfiles {
    public static final int MAX = 5;
    public static final String MG4_CONTROL = "com.mg4.control";
    private static final String K_LIST = "profiliGuida", K_DEFAULT = "profiloPredefinito", K_AUTO = "profiliAutomatici";
    /** Cartella dell'esportazione (memoria interna o chiavetta). */
    public static final String FOLDER = "MG4Launcher", FILE = "profili-guida.json";

    /** Motivi, in ordine di precedenza. */
    public static final int WHY_DEFAULT = 1, WHY_PHONE = 2, WHY_MANUAL = 3;

    public static final class Profile {
        public String name = "";
        public boolean drive = true, assist, comfort;
        public int mode = -1, regen = -1, opd = -1, pedal = -1, power = -1, steer = -1;
        public int lka = -1, acc = -1;
        public int beam = -1, signs = -1;   // 2.0.2 (punto 6)
        public int heat = -1, temp = -1;
        /** Telefono legato (impronta dell'indirizzo Bluetooth, mai l'indirizzo vero); "" nessuno. */
        public String phone = "";

        JSONObject toJson() throws org.json.JSONException {
            JSONObject o = new JSONObject();
            o.put("nome", name);
            o.put("guida", drive).put("assistenza", assist).put("comfort", comfort);
            o.put("modalita", mode).put("recupero", regen).put("onePedal", opd).put("pedale", pedal).put("potenza", power).put("sterzo", steer);
            o.put("abbaglianti", beam).put("cartelli", signs);
            o.put("lka", lka).put("acc", acc).put("riscaldamento", heat).put("temperatura", temp);
            o.put("telefono", phone);
            return o;
        }

        static Profile fromJson(JSONObject o) {
            Profile p = new Profile();
            p.name = o.optString("nome", "");
            p.drive = o.optBoolean("guida", true);
            p.assist = o.optBoolean("assistenza", false);
            p.comfort = o.optBoolean("comfort", false);
            p.mode = valid(VehicleClient.DRV_MODE, o.optInt("modalita", -1));
            p.regen = valid(VehicleClient.DRV_REGEN, o.optInt("recupero", -1));
            p.opd = bin(o.optInt("onePedal", -1));
            p.pedal = valid(VehicleClient.DRV_PEDAL, o.optInt("pedale", -1));
            p.power = valid(VehicleClient.DRV_POWER, o.optInt("potenza", -1));
            p.steer = valid(VehicleClient.DRV_STEER, o.optInt("sterzo", -1));
            p.lka = bin(o.optInt("lka", -1));
            p.beam = bin(o.optInt("abbaglianti", -1));
            p.signs = bin(o.optInt("cartelli", -1));
            int a = o.optInt("acc", -1);
            p.acc = a == 1 || a == 2 || a == 4 ? a : -1;
            p.heat = bin(o.optInt("riscaldamento", -1));
            int t = o.optInt("temperatura", -1);
            p.temp = t >= VehicleClient.TEMP_MIN && t <= VehicleClient.TEMP_MAX ? t : -1;
            String ph = o.optString("telefono", "");
            p.phone = ph.matches("[0-9a-f]{12}") ? ph : "";
            return p;
        }

        private static int valid(int kind, int v) {
            return VehicleClient.driveValid(kind, v) ? v : -1;
        }

        private static int bin(int v) {
            return v == 0 || v == 1 ? v : -1;
        }
    }

    private DriveProfiles() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
    }

    public static synchronized List<Profile> load(Context c) {
        List<Profile> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(K_LIST, "[]"));
            for (int i = 0; i < a.length() && out.size() < MAX; i++) out.add(Profile.fromJson(a.getJSONObject(i)));
        } catch (Exception e) {
            Diag.error("profilo.salvati", "non leggibili: " + e.getClass().getSimpleName());
        }
        return out;
    }

    public static synchronized void save(Context c, List<Profile> list) {
        try {
            JSONArray a = new JSONArray();
            for (int i = 0; i < list.size() && i < MAX; i++) a.put(list.get(i).toJson());
            sp(c).edit().putString(K_LIST, a.toString()).apply();
            int d = defaultIndex(c);
            if (d >= list.size()) setDefaultIndex(c, -1);
        } catch (Exception e) {
            Diag.error("profilo.salvati", "non salvati: " + e.getClass().getSimpleName());
        }
    }

    /** Profilo predefinito (all'accensione): indice, -1 nessuno. */
    public static int defaultIndex(Context c) {
        return sp(c).getInt(K_DEFAULT, -1);
    }

    public static void setDefaultIndex(Context c, int i) {
        sp(c).edit().putInt(K_DEFAULT, i).apply();
    }

    public static boolean controlInstalled(Context c) {
        try {
            c.getPackageManager().getPackageInfo(MG4_CONTROL, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Profili automatici (accensione e telefono): accesi di serie, spenti di serie se c'è MG4 Control. */
    public static boolean autoOn(Context c) {
        SharedPreferences s = sp(c);
        return s.contains(K_AUTO) ? s.getBoolean(K_AUTO, true) : !controlInstalled(c);
    }

    public static void setAutoOn(Context c, boolean on) {
        sp(c).edit().putBoolean(K_AUTO, on).apply();
    }

    // ---- telefono ----------------------------------------------------------------------------------

    /** Impronta di un indirizzo Bluetooth (SHA-256, 12 caratteri): l'indirizzo vero non si salva e non va nei log. */
    public static String phoneKey(String address) {
        if (address == null || address.isEmpty()) return "";
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(address.toUpperCase(java.util.Locale.US).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) sb.append(String.format(java.util.Locale.US, "%02x", d[i]));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static volatile String connectedAddr;
    private static volatile String connectedName;

    /** Telefono collegato adesso (indirizzo, nome solo per lo schermo), o null. */
    public static String[] connectedPhone() {
        String a = connectedAddr;
        if (a == null) {
            // all'avvio del launcher il telefono può essere già collegato: si guarda tra quelli associati
            try {
                android.bluetooth.BluetoothAdapter ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
                if (ad != null && ad.getBondedDevices() != null) for (android.bluetooth.BluetoothDevice d : ad.getBondedDevices()) {
                    Object on = d.getClass().getMethod("isConnected").invoke(d);
                    if (Boolean.TRUE.equals(on)) {
                        connectedAddr = d.getAddress();
                        connectedName = d.getName();
                        a = connectedAddr;
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return a == null ? null : new String[]{a, connectedName == null ? "" : connectedName};
    }

    // ---- avvio, accensione, telefono -----------------------------------------------------------------

    private static Context app;
    private static VehicleClient vehicle;
    private static BroadcastReceiver btReceiver;
    private static final java.util.concurrent.ExecutorService exec = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mg4-profili");
        t.setDaemon(true);
        return t;
    });
    /** Viaggio in corso (dall'accensione) e precedenza del profilo già applicato in questo viaggio (WHY_*). */
    private static volatile int trip, tripLevel;
    private static volatile boolean busy;
    /** Esito dell'ultima applicazione: 1 tutte le voci rilette giuste, 0 no, -1 nessuna ancora. */
    private static volatile int lastOk = -1;
    private static volatile String lastText = "";

    public static int lastOk() {
        return lastOk;
    }

    public static String lastText() {
        return lastText;
    }

    /** Dal MainActivity: telefono (Bluetooth) e accensione. Una volta sola. */
    public static synchronized void start(Context c, VehicleClient v) {
        vehicle = v;
        if (app != null) return;
        app = c.getApplicationContext();
        btReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent i) {
                try {
                    android.bluetooth.BluetoothDevice d = i.getParcelableExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE);
                    if (d == null) return;
                    if (android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(i.getAction())) {
                        if (d.getAddress().equals(connectedAddr)) {
                            connectedAddr = null;
                            connectedName = null;
                        }
                        return;
                    }
                    connectedAddr = d.getAddress();
                    connectedName = d.getName();
                    phoneConnected(phoneKey(d.getAddress()));
                } catch (Throwable e) {
                    Diag.error("profilo.telefono", e.getClass().getSimpleName());
                }
            }
        };
        IntentFilter f = new IntentFilter(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED);
        app.registerReceiver(btReceiver, f);
        MediaClient.setTripHook(DriveProfiles::tripStarted);
    }

    /** Nuovo viaggio (auto accesa davvero): profilo predefinito, se c'è e se i profili automatici sono accesi. */
    static void tripStarted(int tripNo, boolean fresh) {
        if (!fresh) {   // launcher riavviato a metà viaggio: il viaggio continua, niente predefinito
            trip = tripNo;
            return;
        }
        trip = tripNo;
        tripLevel = 0;
        Context c = app;
        if (c == null) return;
        int d = defaultIndex(c);
        if (d < 0) return;
        if (!autoOn(c)) {
            Diag.put("profilo.applica", "viaggio " + tripNo + " · predefinito " + (d + 1) + " non applicato: profili automatici spenti"
                    + (controlInstalled(c) ? " (MG4 Control installata)" : ""));
            return;
        }
        // il telefono di solito si collega dopo: se si lega a un profilo, quello passa davanti
        applyAuto(c, d, WHY_DEFAULT);
    }

    /**
     * 1.2.3 (firmware vecchi R40–R59): un profilo applicato da solo aspetta la fine della pausa di sicurezza di 60 s dopo
     * READY o un cambio di marcia. Sulle auto nuove la pausa è sempre 0.
     */
    private static void applyAuto(Context c, int idx, int why) {
        long left = SafetyPause.left();
        if (left > 0) {
            Diag.put("profilo.applica", "profilo " + (idx + 1) + " rimandato di " + (left / 1000 + 1) + " s: " + SafetyPause.why());
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> applyAuto(c, idx, why), left + 500);
            return;
        }
        apply(c, idx, why, null);
    }

    private static void phoneConnected(String key) {
        Context c = app;
        if (c == null || key.isEmpty()) return;
        List<Profile> list = load(c);
        for (int i = 0; i < list.size(); i++) {
            if (!key.equals(list.get(i).phone)) continue;
            if (!autoOn(c)) {
                Diag.put("profilo.applica", "telefono " + (i + 1) + " collegato · profilo " + (i + 1) + " non applicato: profili automatici spenti");
                return;
            }
            if (trip == 0) {
                Diag.put("profilo.applica", "telefono " + (i + 1) + " collegato · profilo " + (i + 1) + " non applicato: auto non accesa");
                return;
            }
            applyAuto(c, i, WHY_PHONE);
            return;
        }
    }

    public interface Done {
        void done(boolean ok, String text);
    }

    /** Applica un profilo con le regole sopra (thread a parte). done sul thread principale, se non null. */
    public static void apply(Context c, int idx, int why, Done done) {
        Context ac = c.getApplicationContext();
        exec.execute(() -> {
            String[] out = applySync(ac, idx, why);
            boolean ok = "1".equals(out[0]);
            if (done != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> done.done(ok, out[1]));
        });
    }

    private static String whyText(int why) {
        return why == WHY_MANUAL ? "scelto a mano" : why == WHY_PHONE ? "telefono collegato" : "predefinito all'accensione";
    }

    /** {"1"/"0", motivo per lo schermo: "" ok, "moving", "busy", "level", "none"}. */
    private static String[] applySync(Context c, int idx, int why) {
        VehicleClient v = vehicle;
        List<Profile> list = load(c);
        String head = "profilo " + (idx + 1) + " · " + whyText(why) + (trip > 0 ? " · viaggio " + trip : "");
        if ((v == null && testCar == null) || idx < 0 || idx >= list.size()) {
            Diag.put("profilo.applica", head + " · profilo non trovato");
            return new String[]{"0", "none"};
        }
        if (why < tripLevel) {
            Diag.put("profilo.applica", head + " · saltato: in questo viaggio c'è già un profilo " + whyText(tripLevel));
            return new String[]{"0", "level"};
        }
        if (busy) {
            Diag.put("profilo.applica", head + " · saltato: un altro profilo si sta applicando");
            return new String[]{"0", "busy"};
        }
        busy = true;
        try {
            // 1.4.4 (punto 1): un profilo nuovo prende il posto del precedente; le voci rimandate di quello non valgono più
            List<int[]> old = deferred;
            if (old != null) {   // 1.4.4 (revisione): anche se è lo stesso profilo (può essere cambiato): le ricrea «later»
                deferred = null;
                Diag.put("profilo.applica", "profilo " + (deferredIdx + 1) + " · " + old.size() + " voci rimandate lasciate: ora vale il profilo " + (idx + 1)
                        + (deferredIdx == idx ? " (applicato di nuovo)" : ""));
                for (int[] it : old)
                    if (it[0] == VehicleClient.PRF_ACC)
                        Diag.put("profilo.accTja", "profilo " + (deferredIdx + 1) + " · ACC/TJA rimandato lasciato: profilo " + (idx + 1) + " applicato adesso");
            }
            active = idx;
            Profile p = list.get(idx);
            List<int[]> items = new ArrayList<>();   // {voce, valore}
            if (p.drive) {
                if (p.mode >= 0) items.add(new int[]{VehicleClient.DRV_MODE, p.mode});
                if (p.regen >= 0) items.add(new int[]{VehicleClient.DRV_REGEN, p.regen});
                if (p.opd >= 0) items.add(new int[]{VehicleClient.PRF_OPD, p.opd});
                // le voci Custom valgono solo con la modalità Custom
                boolean custom = p.mode == 7 || (p.mode < 0 && v != null && v.last().driveMode == 7);
                if (custom) {
                    if (p.power >= 0) items.add(new int[]{VehicleClient.DRV_POWER, p.power});
                    if (p.steer >= 0) items.add(new int[]{VehicleClient.DRV_STEER, p.steer});
                    if (p.pedal >= 0) items.add(new int[]{VehicleClient.DRV_PEDAL, p.pedal});
                }
            }
            if (p.assist) {
                if (p.lka >= 0) items.add(new int[]{VehicleClient.PRF_LKA, p.lka});
                if (p.acc >= 0) items.add(new int[]{VehicleClient.PRF_ACC, p.acc});
                if (p.beam >= 0) items.add(new int[]{VehicleClient.PRF_BEAM, p.beam});
                if (p.signs >= 0) items.add(new int[]{VehicleClient.PRF_SIGNS, p.signs});
            }
            if (p.comfort) {
                if (p.heat >= 0) items.add(new int[]{VehicleClient.PRF_HEAT, p.heat});
                if (p.temp >= 0) items.add(new int[]{VehicleClient.PRF_TEMP, p.temp});
            }
            if (items.isEmpty()) {
                Diag.put("profilo.applica", head + " · nessuna voce da cambiare");
                tripLevel = Math.max(tripLevel, why);
                return new String[]{"1", ""};
            }
            StringBuilder sb = new StringBuilder(head);
            boolean allOk = true, changed = false;
            List<int[]> later = new ArrayList<>();
            for (int k = 0; k < items.size(); k++) {
                int[] it = items.get(k);
                // 1.4.0 (punto 3, decisione di Ernesto): anche in marcia, ma solo le voci che l'app originale permette in
                // marcia. Velocità (e marcia per i profili automatici) rilette subito prima di ogni voce; le altre voci
                // aspettano la prima sosta in P di questo viaggio e partono da sole
                float sp = speedOf(v);
                int gear = why == WHY_MANUAL ? VehicleClient.GEAR_P : gearOf(v);
                boolean stopped = !Float.isNaN(sp) && sp < 1f && gear == VehicleClient.GEAR_P;
                // 1.4.3 (punto 6): ACC/TJA anche in marcia, ma mai in R (si rimanda alla prima sosta in P)
                // marcia non leggibile in movimento: nel dubbio si rimanda anche lei
                // 1.4.4 (dalla SWI132 0.6.4): marcia di ACC/TJA letta davvero; senza auto «non leggibile» (nel dubbio no)
                // 1.4.4 (punto 1): ACC/TJA in marcia solo dal pulsante e dai profili scelti a mano; un profilo automatico
                // (accensione, telefono) lo rimanda alla prima sosta in P, se il profilo è ancora quello attivo. Mai in R
                boolean acc = it[0] == VehicleClient.PRF_ACC;
                int ga = acc && (v != null || testCar != null) ? gearOf(v) : Integer.MIN_VALUE;
                int accD = acc ? ProfileAccLogic.decide(why == WHY_MANUAL, sp, ga) : ProfileAccLogic.NOW;
                if (accD != ProfileAccLogic.NOW || !acc && !stopped && !inMotion(it[0])) {
                    later.add(it);
                    sb.append(" · ").append(itemName(it[0])).append(" alla prima sosta (")
                            .append(acc ? ProfileAccLogic.why(accD)
                                    : Float.isNaN(sp) ? "velocità non leggibile" : sp >= 1f ? String.format(java.util.Locale.US, "%.0f km/h", sp)
                                    : "marcia " + gear).append(')');
                    if (acc) Diag.put("profilo.accTja", "profilo " + (idx + 1) + " · " + whyText(why) + " · rimandato alla P (" + ProfileAccLogic.why(accD) + ")");
                    continue;
                }
                int[] r = setItem(v, it, idx);
                boolean ok = r[2] == VehicleClient.DRV_OK || r[2] == VehicleClient.DRV_SAME;
                if (r[2] == VehicleClient.DRV_OK) changed = true;
                if (!ok) allOk = false;
                sb.append(" · ").append(itemText(it, r)).append(stopped ? "" : " (in marcia)");
                if (acc) Diag.put("profilo.accTja", "profilo " + (idx + 1) + " · " + (why == WHY_MANUAL && !ProfileAccLogic.stoppedInP(sp, ga)
                        ? "applicato subito (scelto a mano)" : "applicato in P") + " · " + itemText(it, r));
            }
            if (!later.isEmpty()) {
                deferred = later;
                deferredIdx = idx;
                deferredTrip = trip;
                sb.append(" · ").append(later.size()).append(" voci alla prima sosta in P");
                watchStop();
            }
            sb.append(later.isEmpty() ? (allOk ? " · tutto riletto giusto" : " · qualche voce non è cambiata") : "");
            Diag.put("profilo.applica", sb.toString());
            tripLevel = Math.max(tripLevel, why);
            lastOk = allOk ? 1 : 0;
            lastText = sb.toString();
            // avviso in alto (solo se qualcosa è cambiato o resta da fare: decisione di Ernesto del 10/12)
            if (why != WHY_MANUAL && (changed || !later.isEmpty())) notice(c, idx, !later.isEmpty());
            if (!later.isEmpty()) return new String[]{allOk ? "1" : "0", "rest"};
            return new String[]{allOk ? "1" : "0", allOk ? "" : "refused"};
        } finally {
            busy = false;
        }
    }

    /**
     * 1.4.0 (punto 3): voci che l'app originale lascia cambiare in marcia (resoconto 1.4.0, tabella voce per voce):
     * modalità di guida e recupero (1.2.0), One Pedal e LKA (1.0.8), riscaldamento della batteria (1.2.2), temperatura del
     * clima. Solo da fermo: le voci Custom (potenza, sterzo, pedale). 1.4.3 (punto 6): anche ACC/TJA in marcia (mai in R).
     */
    /** 1.4.4: auto ferma in P per ACC/TJA (velocità letta sotto 1 km/h, marcia letta P). */
    static boolean accStopped(float speed, int gear) {
        return ProfileAccLogic.stoppedInP(speed, gear);
    }

    /** 1.4.4 (punto 1): profilo applicato per ultimo (quello attivo), -1 nessuno. */
    private static volatile int active = -1;

    static int active() {
        return active;
    }

    static boolean inMotion(int item) {
        switch (item) {
            case VehicleClient.PRF_ACC:
            case VehicleClient.DRV_MODE:
            case VehicleClient.DRV_REGEN:
            case VehicleClient.PRF_OPD:
            case VehicleClient.PRF_LKA:
            case VehicleClient.PRF_HEAT:
            case VehicleClient.PRF_TEMP:
            case VehicleClient.PRF_BEAM:    // 2.0.2: l'app originale li cambia anche in marcia
            case VehicleClient.PRF_SIGNS:
                return true;
            default:
                return false;
        }
    }

    /** Per le prove: auto finta (null = VehicleClient vero). */
    interface Car {
        float speed();

        int gear();

        int[] set(int[] item);
    }

    static volatile Car testCar;

    static float speedOf(VehicleClient v) {
        Car t = testCar;
        return t != null ? t.speed() : v.speedNow();
    }

    static int gearOf(VehicleClient v) {
        Car t = testCar;
        return t != null ? t.gear() : v.gearNow();
    }

    /** {prima, dopo, esito DRV_*}. */
    private static int[] setItem(VehicleClient v, int[] it, int idx) {
        Car t = testCar;
        if (t != null) return t.set(it);
        if (it[0] < VehicleClient.PRF_LKA) {
            int[] r = v.setDriveSync(it[0], it[1], "profilo " + (idx + 1));
            return new int[]{r[1] == VehicleClient.DRV_SAME ? r[0] : Integer.MIN_VALUE, r[0], r[1]};
        }
        return v.setProfileItemSync(it[0], it[1]);
    }

    private static String itemText(int[] it, int[] r) {
        return itemName(it[0]) + ' ' + (r[0] == Integer.MIN_VALUE ? "" : r[0] + " → ") + (r[1] == Integer.MIN_VALUE ? "?" : String.valueOf(r[1]))
                + (r[2] == VehicleClient.DRV_SAME ? " (già così)" : r[2] == VehicleClient.DRV_OK ? " ok" : " NON cambiato (voluto " + it[1] + ")");
    }

    // ---- 1.4.0 (punto 3): voci rimandate alla prima sosta in P di questo viaggio ------------------------------------
    private static volatile List<int[]> deferred;
    private static volatile int deferredIdx = -1, deferredTrip = -1;
    static final long STOP_POLL_MS = 3000;
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Per le prove: avviso mostrato (null = Toast vero). */
    static volatile java.util.function.Consumer<String> testNotice;

    private static void watchStop() {
        MAIN.removeCallbacks(STOP_CHECK);
        MAIN.postDelayed(STOP_CHECK, STOP_POLL_MS);
    }

    private static final Runnable STOP_CHECK = () -> exec.execute(DriveProfiles::stopCheck);

    /** Thread dei profili: alla prima sosta in P (ferma) applica le voci rimandate, una volta sola. */
    static void stopCheck() {
        List<int[]> list = deferred;
        VehicleClient v = vehicle;
        Context c = app;
        if (list == null || (v == null && testCar == null)) return;
        if (deferredTrip != trip) {   // viaggio finito: le voci rimandate non valgono più
            Diag.put("profilo.applica", "profilo " + (deferredIdx + 1) + " · voci rimandate lasciate: viaggio finito");
            deferred = null;
            return;
        }
        float sp = speedOf(v);
        int gear = gearOf(v);
        if (Float.isNaN(sp) || sp >= 1f || gear != VehicleClient.GEAR_P || busy) {
            watchStop();
            return;
        }
        if (deferredIdx != active) {   // 1.4.4 (punto 1): il profilo non è più quello attivo
            Diag.put("profilo.accTja", "profilo " + (deferredIdx + 1) + " · voci rimandate lasciate: ora vale il profilo " + (active + 1));
            deferred = null;
            return;
        }
        deferred = null;
        busy = true;
        try {
            StringBuilder sb = new StringBuilder("profilo " + (deferredIdx + 1) + " · prima sosta in P · viaggio " + trip);
            boolean allOk = true, changed = false;
            for (int[] it : list) {
                float s2 = speedOf(v);
                if (Float.isNaN(s2) || s2 >= 1f || gearOf(v) != VehicleClient.GEAR_P) {   // ripartita: si aspetta la sosta dopo
                    List<int[]> rest = new ArrayList<>(list.subList(list.indexOf(it), list.size()));
                    deferred = rest;
                    sb.append(" · ripartita: ").append(rest.size()).append(" voci alla sosta dopo");
                    Diag.put("profilo.applica", sb.toString());
                    watchStop();
                    return;
                }
                int[] r = setItem(v, it, deferredIdx);
                if (it[0] == VehicleClient.PRF_ACC) Diag.put("profilo.accTja", "profilo " + (deferredIdx + 1) + " · applicato in P · " + itemText(it, r));
                if (r[2] == VehicleClient.DRV_OK) changed = true;
                if (r[2] != VehicleClient.DRV_OK && r[2] != VehicleClient.DRV_SAME) allOk = false;
                sb.append(" · ").append(itemText(it, r));
            }
            sb.append(allOk ? " · tutto riletto giusto" : " · qualche voce non è cambiata");
            Diag.put("profilo.applica", sb.toString());
            lastOk = allOk ? 1 : 0;
            lastText = sb.toString();
            if (changed && c != null) notice(c, deferredIdx, false);
        } finally {
            busy = false;
        }
    }

    /** Piccolo avviso in alto: «Profilo N applicato» / «Profilo N: il resto alla prima sosta». Mai sopra una telecamera. */
    static void notice(Context c, int idx, boolean rest) {
        String txt;
        try {
            txt = String.format(L.s(rest ? R.string.prf_auto_rest : R.string.prf_auto_applied), idx + 1);
        } catch (Throwable e) {
            return;   // testi non ancora pronti: resta la riga di log
        }
        java.util.function.Consumer<String> t = testNotice;
        if (t != null) {
            t.accept(txt);
            return;
        }
        MAIN.post(() -> {
            if (Front.blockReason(c, false) != null) return;
            try {
                android.widget.Toast tt = android.widget.Toast.makeText(c, txt, android.widget.Toast.LENGTH_LONG);
                tt.setGravity(android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL, 0, 24);
                tt.show();
            } catch (Throwable ignored) {
            }
        });
    }

    private static String itemName(int item) {
        switch (item) {
            case VehicleClient.DRV_MODE: return "modalità";
            case VehicleClient.DRV_REGEN: return "recupero";
            case VehicleClient.DRV_POWER: return "potenza";
            case VehicleClient.DRV_STEER: return "sterzo";
            case VehicleClient.DRV_PEDAL: return "pedale";
            case VehicleClient.PRF_OPD: return "One Pedal";
            case VehicleClient.PRF_LKA: return "LKA";
            case VehicleClient.PRF_ACC: return "ACC/TJA";
            case VehicleClient.PRF_HEAT: return "riscaldamento batteria";
            case VehicleClient.PRF_BEAM: return "abbaglianti automatici";
            case VehicleClient.PRF_SIGNS: return "riconoscimento cartelli";
            default: return "temperatura";
        }
    }

    // ---- esporta / importa -------------------------------------------------------------------------

    /** Concede il permesso di scrittura della memoria (firma platform), come i loghi radio per la lettura. */
    private static void grantStorage(Context c) {
        for (String perm : new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE, android.Manifest.permission.READ_EXTERNAL_STORAGE}) {
            if (c.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED) continue;
            try {
                android.content.pm.PackageManager pm = c.getPackageManager();
                pm.getClass().getMethod("grantRuntimePermission", String.class, String.class, android.os.UserHandle.class)
                        .invoke(pm, c.getPackageName(), perm, android.os.Process.myUserHandle());
            } catch (Throwable ignored) {
            }
        }
    }

    /** Esporta in MG4Launcher/profili-guida.json della memoria interna. Ritorna il percorso, o null. Thread di lavoro. */
    public static String exportFile(Context c) {
        grantStorage(c);
        try {
            File dir = new File(android.os.Environment.getExternalStorageDirectory(), FOLDER);
            if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("cartella non creata");
            File f = new File(dir, FILE);
            JSONArray a = new JSONArray();
            for (Profile p : load(c)) {
                JSONObject o = p.toJson();
                o.put("telefono", "");   // il telefono legato resta solo su questa auto
                a.put(o);
            }
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
                out.write(new JSONObject().put("versione", 1).put("profili", a).toString(2).getBytes("UTF-8"));
            }
            Diag.put("profilo.file", "esportati " + a.length() + " profili in " + f.getAbsolutePath());
            return f.getAbsolutePath();
        } catch (Exception e) {
            Diag.put("profilo.file", "esportazione non riuscita: " + e.getClass().getSimpleName());
            return null;
        }
    }

    /** Importa dalla memoria interna o da una chiavetta (MG4Launcher/profili-guida.json). Numero di profili, -1 errore. */
    public static int importFile(Context c) {
        grantStorage(c);
        List<File> cand = new ArrayList<>();
        cand.add(new File(new File(android.os.Environment.getExternalStorageDirectory(), FOLDER), FILE));
        File[] vols = new File("/storage").listFiles();
        if (vols != null) for (File vol : vols) cand.add(new File(new File(vol, FOLDER), FILE));
        for (File f : cand) {
            if (!f.isFile() || f.length() > 64 * 1024) continue;
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                byte[] b = new byte[(int) f.length()];
                int n = 0;
                while (n < b.length) {
                    int r = in.read(b, n, b.length - n);
                    if (r < 0) break;
                    n += r;
                }
                JSONArray a = new JSONObject(new String(b, 0, n, "UTF-8")).getJSONArray("profili");
                List<Profile> list = new ArrayList<>();
                for (int i = 0; i < a.length() && list.size() < MAX; i++) list.add(Profile.fromJson(a.getJSONObject(i)));
                // i telefoni legati su questa auto restano, se il profilo nella stessa posizione c'era già
                List<Profile> old = load(c);
                for (int i = 0; i < list.size() && i < old.size(); i++) if (list.get(i).phone.isEmpty()) list.get(i).phone = old.get(i).phone;
                save(c, list);
                Diag.put("profilo.file", "importati " + list.size() + " profili da " + f.getAbsolutePath());
                return list.size();
            } catch (Exception e) {
                Diag.put("profilo.file", "importazione non riuscita da " + f.getAbsolutePath() + ": " + e.getClass().getSimpleName());
                return -1;
            }
        }
        Diag.put("profilo.file", "importazione: nessun file " + FOLDER + "/" + FILE + " trovato");
        return -1;
    }
}
