// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;

/**
 * 1.3.8: avvisi del servizio dell'auto, come li riceve la SystemUI (addXxxListener, codice 1, in tutte le revisioni
 * SWI68 R46–R69). Solo ascolto: nessun comando all'auto. Si leggono soltanto i primi campi del Parcel, che sono uguali in
 * tutte le revisioni (verificato nei firmware decompilati):
 * <ul>
 *   <li>clima (IAirConditionListener.onChangeEvent): markedSignalId, hvacPowerStatus. Segnale 4001 = accensione.</li>
 *   <li>ricarica (IVehicleChargingListener.onChangeEvent): markedSignalId. Segnale 3113 = ricarica wireless; il valore
 *   si rilegge con getWirelessChargeStat (62).</li>
 *   <li>condizioni (IVehicleConditionListener.onChangeEvent): a ogni avviso si rilegge la marcia (getGear 5), al massimo
 *   una volta ogni 250 ms. Serve alla rete di sicurezza della retromarcia anche con il launcher in secondo piano.</li>
 * </ul>
 * Ripiego: se l'iscrizione non riesce si legge la marcia ogni 1 s e la ricarica wireless ogni 10 s (come la 1.3.7), una
 * riga auto.avvisi spiega perché. Nessun tentativo a raffica: una nuova iscrizione al massimo ogni 30 s.
 */
public final class VehicleEvents {
    static final String AC = "com.saicmotor.sdk.vehiclesettings.IAirConditionService";
    static final String AC_L = "com.saicmotor.sdk.vehiclesettings.IAirConditionListener";
    static final String CHG = "com.saicmotor.sdk.vehiclesettings.IVehicleChargingService";
    static final String CHG_L = "com.saicmotor.sdk.vehiclesettings.IVehicleChargingListener";
    static final String COND = "com.saicmotor.sdk.vehiclesettings.IVehicleConditionService";
    static final String COND_L = "com.saicmotor.sdk.vehiclesettings.IVehicleConditionListener";
    static final int ADD_LISTENER = 1, ON_CHANGE = 1;
    public static final int SIGNAL_HVAC_POWER = 4001, SIGNAL_WIRELESS = 3113;
    static final int COND_GEAR = 5, CHG_WIRELESS = 62;
    static final long RETRY_MS = 30_000, GEAR_POLL_MS = 1000, WIRELESS_POLL_MS = 10_000, GEAR_MIN_MS = 250;

    /** Chi vuole gli avvisi (tutti sul thread "mg4-auto-avvisi"). */
    public interface Listener {
        default void onHvacPower(int power, long at) {}

        default void onGear(int gear, long at) {}

        default void onWireless(int value, long at) {}
    }

    private static final java.util.List<Listener> LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static volatile Handler h;
    private static volatile boolean acOk, chgOk, condOk;
    private static volatile long lastTry;
    private static volatile int gear = Integer.MIN_VALUE, wireless = Integer.MIN_VALUE, hvac = Integer.MIN_VALUE;
    private static volatile long lastGearRead;
    private static volatile boolean gearReadQueued;
    /** Per le prove: fonte finta delle sottoservizi (null = VehicleClient vero). */
    static volatile java.util.function.Function<String, IBinder> testSub;

    private VehicleEvents() {}

    public static void add(Listener l) {
        if (!LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void remove(Listener l) {
        LISTENERS.remove(l);
    }

    public static int gear() {
        return gear;
    }

    public static int wireless() {
        return wireless;
    }

    public static int hvacPower() {
        return hvac;
    }

    /** "avvisi", "lettura periodica" o "non collegato", per i controlli. */
    public static String mode(String what) {
        boolean ok = "clima".equals(what) ? acOk : "ricarica".equals(what) ? chgOk : condOk;
        return ok ? "avvisi del servizio" : h == null ? "non avviato" : "lettura periodica (avvisi non disponibili)";
    }

    /** Dal servizio di accessibilità, una volta per processo. */
    public static synchronized void start() {
        if (h != null) return;
        HandlerThread t = new HandlerThread("mg4-auto-avvisi");
        t.start();
        h = new Handler(t.getLooper());
        h.postDelayed(VehicleEvents::subscribe, 5000);
        h.postDelayed(GEAR_POLL, 6000);
        h.postDelayed(WIRELESS_POLL, 20_000);
    }

    static IBinder sub(String name) {
        java.util.function.Function<String, IBinder> f = testSub;
        if (f != null) return f.apply(name);
        VehicleClient v = SelfCheck.vehicle();
        return v == null ? null : v.subService(name);
    }

    /** Iscrizione ai tre servizi; quelli già iscritti e vivi si saltano. */
    static void subscribe() {
        Handler hh = h;
        if (hh == null) return;
        long now = SystemClock.uptimeMillis();
        if (lastTry != 0 && now - lastTry < RETRY_MS) return;
        lastTry = now;
        StringBuilder sb = new StringBuilder();
        if (!acOk) acOk = add("aircondition", AC, new Stub(AC_L, VehicleEvents::onAc), sb, "clima");
        if (!chgOk) chgOk = add("vehiclecharging", CHG, new Stub(CHG_L, VehicleEvents::onChg), sb, "ricarica");
        if (!condOk) condOk = add("vehiclecondition", COND, new Stub(COND_L, VehicleEvents::onCond), sb, "condizioni");
        if (sb.length() > 0) Diag.put("auto.avvisi", sb.toString());
        if (!(acOk && chgOk && condOk)) hh.postDelayed(VehicleEvents::subscribe, RETRY_MS + 100);
    }

    private static boolean add(String name, String desc, Stub stub, StringBuilder log, String label) {
        IBinder b = sub(name);
        if (log.length() > 0) log.append(" · ");
        if (b == null) {
            log.append(label).append(": servizio non collegato, lettura periodica");
            return false;
        }
        try {
            Rpc.call(b, desc, ADD_LISTENER, p -> p.writeStrongBinder(stub));
            b.linkToDeath(() -> {
                // servizio dell'auto ripartito: iscrizione di nuovo (al massimo una volta ogni 30 s)
                if ("clima".equals(label)) acOk = false;
                else if ("ricarica".equals(label)) chgOk = false;
                else condOk = false;
                Handler hh = h;
                if (hh != null) hh.postDelayed(VehicleEvents::subscribe, 2000);
            }, 0);
            log.append(label).append(": avvisi attivi");
            return true;
        } catch (Throwable e) {
            log.append(label).append(": iscrizione non riuscita (").append(e.getClass().getSimpleName()).append("), lettura periodica");
            return false;
        }
    }

    /** Ascoltatore Binder: legge solo i primi campi, il resto del Parcel si ignora. */
    static final class Stub extends Binder {
        interface Body {
            void read(Parcel p);
        }

        private final String desc;
        private final Body body;

        Stub(String desc, Body body) {
            this.desc = desc;
            this.body = body;
            attachInterface(null, desc);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) {
                if (reply != null) reply.writeString(desc);
                return true;
            }
            if (code != ON_CHANGE) return true;   // onErrorEvent e altri: ignorati
            try {
                data.enforceInterface(desc);
                if (data.readInt() == 0) return true;   // bean nullo
                body.read(data);
            } catch (Throwable ignored) {
            }
            return true;
        }
    }

    static void onAc(Parcel p) {
        int signal = p.readInt(), power = p.readInt();
        if (signal != SIGNAL_HVAC_POWER) return;
        long at = System.currentTimeMillis();
        hvac = power;
        Handler hh = h;
        if (hh != null) hh.post(() -> {
            for (Listener l : LISTENERS) l.onHvacPower(power, at);
        });
    }

    static void onChg(Parcel p) {
        int signal = p.readInt();
        if (signal != SIGNAL_WIRELESS) return;
        long at = System.currentTimeMillis();
        Handler hh = h;
        if (hh != null) hh.post(() -> readWireless(at));
    }

    static void onCond(Parcel p) {
        p.readInt();   // markedSignalId: la marcia si rilegge comunque (un avviso può contenere più cambi)
        Handler hh = h;
        if (hh == null || gearReadQueued) return;
        gearReadQueued = true;
        long wait = Math.max(0, GEAR_MIN_MS - (SystemClock.uptimeMillis() - lastGearRead));
        hh.postDelayed(() -> {
            gearReadQueued = false;
            readGear();
        }, wait);
    }

    static void readGear() {
        IBinder b = sub("vehiclecondition");
        if (b == null) return;
        lastGearRead = SystemClock.uptimeMillis();
        try {
            int g = Rpc.callInt(b, COND, COND_GEAR);
            setGear(g);
        } catch (Throwable ignored) {
        }
    }

    /** 2.0.2 (aggiunta H): ultima lettura vera della marcia (servizio o home), uptime ms; -1 = mai. */
    private static volatile long gearSeenAt = -1;

    public static long gearReadAt() {
        return gearSeenAt;
    }

    /** 2.0.2 (aggiunta H): rilegge la marcia adesso (chiamante su un thread qualsiasi); restituisce il valore letto. */
    public static int readGearNow() {
        IBinder b = sub("vehiclecondition");
        if (b == null) return Integer.MIN_VALUE;
        try {
            int g = Rpc.callInt(b, COND, COND_GEAR);
            lastGearRead = SystemClock.uptimeMillis();
            setGear(g);
            return g;
        } catch (Throwable e) {
            return Integer.MIN_VALUE;
        }
    }

    /** Anche dal VehicleClient (launcher visibile): stessa marcia, nessun doppio avviso. */
    public static void setGear(int g) {
        gearSeenAt = SystemClock.uptimeMillis();
        if (g == gear) return;
        gear = g;
        long at = System.currentTimeMillis();
        for (Listener l : LISTENERS) l.onGear(g, at);
    }

    static void readWireless(long at) {
        IBinder b = sub("vehiclecharging");
        if (b == null) return;
        try {
            int w = Rpc.callInt(b, CHG, CHG_WIRELESS);
            if (w == wireless) return;
            wireless = w;
            for (Listener l : LISTENERS) l.onWireless(w, at);
        } catch (Throwable ignored) {
        }
    }

    /** Ripiego: marcia ogni 1 s solo se gli avvisi delle condizioni non ci sono. */
    private static final Runnable GEAR_POLL = new Runnable() {
        @Override
        public void run() {
            Handler hh = h;
            if (hh == null) return;
            if (!condOk) readGear();
            hh.postDelayed(this, GEAR_POLL_MS);
        }
    };

    /** Ripiego: ricarica wireless ogni 10 s se gli avvisi non ci sono (e una volta all'inizio per il primo valore). */
    private static final Runnable WIRELESS_POLL = new Runnable() {
        private boolean first = true;

        @Override
        public void run() {
            Handler hh = h;
            if (hh == null) return;
            if (first || !chgOk) readWireless(System.currentTimeMillis());
            first = false;
            hh.postDelayed(this, WIRELESS_POLL_MS);
        }
    };

    /** Per le prove. */
    static synchronized void resetForTest(Handler hh) {
        h = hh;
        acOk = chgOk = condOk = false;
        lastTry = 0;
        gear = wireless = hvac = Integer.MIN_VALUE;
        gearReadQueued = false;
        LISTENERS.clear();
    }
}
