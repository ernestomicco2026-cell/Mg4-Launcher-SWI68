// SPDX-License-Identifier: GPL-3.0-or-later
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;

import java.util.HashMap;
import java.util.Map;

import static com.mg4.launcher.svc.VehicleClient.*;

/**
 * Auto simulata: le chiamate al servizio veicolo restano dentro il launcher.
 * Con MODE = AUTO si attiva da sola sull'emulatore e mai sull'auto.
 */
public final class SimCar {
    private SimCar() {}

    public enum Mode { AUTO, SIMULATA, REALE }

    /** Il flag: AUTO per l'uso normale. */
    static final Mode MODE = Mode.AUTO;

    private static final float SIM_VOLT = 390f;
    private static final int OFF = 0, ON = 1, HEAT_STEPS = 4, HEAT_MAX = 3, LOOP_MODES = 3;

    private static volatile boolean active;

    public static boolean on() { return active; }

    static boolean init(Context c) {
        String notCar = Firmware.notACar(c);
        active = MODE == Mode.SIMULATA
                || (MODE == Mode.AUTO && notCar != null && notCar.startsWith("emulatore")
                        // doppia sicurezza: se c'e' anche una sola app MG di serie e' un'auto, mai simulare
                        && Firmware.kind(c) == Firmware.OTHER);
        return active;
    }

    private interface Command {
        void run(Service s, Parcel args);
    }

    /** Un servizio simulato: valori letti (per codice di lettura) e comandi (per codice di comando). */
    private static final class Service extends Binder {
        private final String descriptor;
        private final Map<Integer, Number> values = new HashMap<>();
        private final Map<Integer, Command> commands = new HashMap<>();

        Service(String descriptor) { this.descriptor = descriptor; }

        Service value(int get, Number initial) {
            values.put(get, initial);
            return this;
        }

        private int now(int get) {
            Number n = values.get(get);
            return n == null ? 0 : n.intValue();
        }

        /** Il comando scrive il valore ricevuto. */
        Service setter(int set, int get) {
            commands.put(set, (s, a) -> values.put(get, a.readInt()));
            return this;
        }

        /** Il comando, senza argomenti utili, porta a un valore fisso. */
        Service fixed(int command, int get, int to) {
            commands.put(command, (s, a) -> values.put(get, to));
            return this;
        }

        Service toggle(int press, int get) {
            commands.put(press, (s, a) -> values.put(get, now(get) == ON ? OFF : ON));
            return this;
        }

        /** Ogni pressione passa al valore successivo: (attuale + passo) % quanti. */
        Service cycle(int press, int get, int step, int count) {
            commands.put(press, (s, a) -> values.put(get, (now(get) + step) % count));
            return this;
        }

        Service ignore(int command) {
            commands.put(command, (s, a) -> {});
            return this;
        }

        @Override
        protected synchronized boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            data.enforceInterface(descriptor);
            reply.writeNoException();
            Command c = commands.get(code);
            if (c != null) {
                c.run(this, data);
            } else {
                Number n = values.get(code);
                // la corrente segue la potenza finta: consumo accanto alla batteria coerente col grafico
                if (CHG.equals(descriptor) && code == CHG_CURRENT) n = powerKw() * 1000f / SIM_VOLT;
                if (moving && COND.equals(descriptor) && code == COND_SPEED) n = speedKmh();
                if (moving && COND.equals(descriptor) && code == COND_GEAR) n = GEAR_DRIVE;
                if (n instanceof Float) reply.writeFloat(n.floatValue());
                else reply.writeInt(n == null ? 0 : n.intValue());
            }
            return true;
        }
    }

    private static final Service CHARGING = new Service(CHG)
            .value(CHG_SOC, 67f).value(CHG_RANGE, 245).value(CHG_SOC_VALID, ON).value(CHG_RANGE_VALID, ON)
            .value(CHG_CURRENT, 12f).value(CHG_BATTERY_VOLT, SIM_VOLT)
            .value(CHG_GET_LOCK, 2).value(CHG_GET_RES_START_H, 22).value(CHG_GET_RES_STOP_H, 6)
            .value(CHG_LIMIT_SOC, 5 /* 80 % */).setter(CHG_SET_LIMIT_SOC, CHG_LIMIT_SOC)
            .value(CHG_GET_CURRENT_LIMIT, 4 /* Max */).setter(CHG_SET_CURRENT_LIMIT, CHG_GET_CURRENT_LIMIT)
            .setter(CHG_SET_CONTROL, CHG_GET_CONTROL)
            .setter(CHG_SET_LOCK, CHG_GET_LOCK)
            .setter(CHG_SET_RESERVE, CHG_GET_RESERVE)
            .setter(CHG_SET_RES_START_H, CHG_GET_RES_START_H).setter(CHG_SET_RES_START_M, CHG_GET_RES_START_M)
            .setter(CHG_SET_RES_STOP_H, CHG_GET_RES_STOP_H).setter(CHG_SET_RES_STOP_M, CHG_GET_RES_STOP_M)
            .setter(CHG_SET_DISCHARGE_CONTROL, CHG_GET_DISCHARGE_CONTROL)
            .setter(CHG_SET_BATTERY_HEAT, CHG_GET_BATTERY_HEAT);

    private static final Service CLIMATE = new Service(AC)
            .value(AC_GET_POWER, ON).fixed(AC_OPEN_POWER, AC_GET_POWER, ON).fixed(AC_CLOSE_POWER, AC_GET_POWER, OFF)
            .value(AC_GET_DRV_TEMP, 21).setter(AC_SET_DRV_TEMP, AC_GET_DRV_TEMP)
            .value(AC_GET_AIR_VOLUME, 3).setter(AC_SET_AIR_VOLUME, AC_GET_AIR_VOLUME)
            .value(AC_GET_MIN_AIR_VOLUME, 1).value(AC_GET_MAX_AIR_VOLUME, 11)
            .value(AC_GET_OUT_TEMP, 8f)
            .value(AC_GET_AC, ON).toggle(AC_SET_AC, AC_GET_AC)
            .toggle(AC_SET_AUTO, AC_GET_AUTO)
            .cycle(AC_LOOP_PRESS, AC_GET_LOOP, 1, LOOP_MODES)
            .setter(AC_SET_BLOWER_MODE, AC_GET_BLOWER_MODE)
            .fixed(AC_OPEN_FRONT_DEFROST, AC_GET_FRONT_DEFROST, ON).fixed(AC_CLOSE_FRONT_DEFROST, AC_GET_FRONT_DEFROST, OFF)
            .fixed(AC_OPEN_REAR_DEFROST, AC_GET_REAR_DEFROST, ON).fixed(AC_CLOSE_REAR_DEFROST, AC_GET_REAR_DEFROST, OFF)
            // sedili: 0 → 3 → 2 → 1 → 0
            .cycle(AC_SET_DRV_SEAT_HEAT, AC_GET_DRV_SEAT_HEAT, HEAT_MAX, HEAT_STEPS)
            .cycle(AC_SET_PSG_SEAT_HEAT, AC_GET_PSG_SEAT_HEAT, HEAT_MAX, HEAT_STEPS)
            .fixed(AC_CLOSE_DRV_SEAT_HEAT, AC_GET_DRV_SEAT_HEAT, OFF)
            .fixed(AC_CLOSE_PSG_SEAT_HEAT, AC_GET_PSG_SEAT_HEAT, OFF)
            // volante: 0 / 3
            .cycle(AC_SET_WHEEL_HEAT, AC_GET_WHEEL_HEAT, HEAT_MAX, 2 * HEAT_MAX);

    private static final Service SETTINGS = new Service(SET)
            .toggle(SET_SET_REAR_FOG, SET_GET_REAR_FOG).toggle(SET_SET_FRONT_FOG, SET_GET_FRONT_FOG)
            .value(SET_GET_DRIVE_MODE, 3 /* Normal */).setter(SET_SET_DRIVE_MODE, SET_GET_DRIVE_MODE)
            .value(SET_GET_REGEN, 1 /* Medio */).setter(SET_SET_REGEN, SET_GET_REGEN)
            .value(SET_GET_LKA, 4 /* LKA */).value(SET_GET_LAST_LKA, 4).setter(SET_SET_LKA, SET_GET_LKA)
            .setter(SET_SET_ACC_TJA, SET_GET_ACC_TJA)
            .setter(SET_SET_PEDAL, SET_GET_PEDAL)
            .setter(SET_SET_POWERTRAIN, SET_GET_POWERTRAIN)
            .setter(SET_SET_STEERING, SET_GET_STEERING)
            .setter(SET_SET_OPD, SET_GET_OPD)
            .setter(SET_SET_AUTO_BEAM, SET_GET_AUTO_BEAM).setter(SET_SET_SIGNS, SET_GET_SIGNS)
            .ignore(SET_SET_POWER_MODE);

    private static final Service CONDITION = new Service(COND)
            .value(COND_SPEED, 0f).value(COND_GEAR, GEAR_P).value(COND_IGNITION, 2 /* quadro acceso */)
            .value(COND_ENGINE_STATE, ON /* READY */).value(COND_BMS_AVAILABLE, ON);

    static IBinder service(String name) {
        switch (name) {
            case "vehiclecharging": return CHARGING;
            case "aircondition": return CLIMATE;
            case "vehiclesetting": return SETTINGS;
            case "vehiclecondition": return CONDITION;
            default: return null;
        }
    }

    // ---- sensori che sull'auto arrivano da CarProps ----

    private static final int WHEELS = 4;
    private static final float COLD_BAR = 2.5f, COLD_BAR_SPREAD = 0.05f, ATMOSPHERE_BAR = 1.013f, KELVIN = 273.15f;
    private static final float COLD_REF_C = 15f, MAX_WARMING_C = 15f, TEMP_STEP_C = 0.5f, DEFAULT_OUTSIDE_C = 8f;
    private static final int LIGHTS_ON_MINUTE = 17 * 60 + 30, LIGHTS_OFF_MINUTE = 7 * 60 + 30;

    private static final java.util.Random RANDOM = new java.util.Random();
    private static final float[] coldBar = new float[WHEELS], warming = new float[WHEELS];

    static {
        for (int i = 0; i < WHEELS; i++) {
            coldBar[i] = COLD_BAR + (RANDOM.nextFloat() * 2 - 1) * COLD_BAR_SPREAD;
            warming[i] = RANDOM.nextFloat() * MAX_WARMING_C / 2;
        }
    }

    /** Gomme: la temperatura varia poco alla volta e la pressione la segue (legge dei gas). */
    static synchronized void tyres(float outsideC, float[] bar, float[] tempC) {
        float outside = Float.isNaN(outsideC) ? DEFAULT_OUTSIDE_C : outsideC;
        for (int i = 0; i < WHEELS; i++) {
            float step = (RANDOM.nextFloat() * 2 - 1) * TEMP_STEP_C;
            warming[i] = Math.max(0, Math.min(MAX_WARMING_C, warming[i] + step));
            float t = outside + warming[i];
            tempC[i] = Math.round(t);
            bar[i] = (coldBar[i] + ATMOSPHERE_BAR) * (t + KELVIN) / (COLD_REF_C + KELVIN) - ATMOSPHERE_BAR;
        }
    }

    // ---- telefono Android Auto finto ----

    private static final long PHONE_DELAY_MS = 10_000;
    private static long firstAsked;

    /** true dopo PHONE_DELAY_MS dalla prima domanda: cosi' si vede il passaggio al collegamento. */
    public static synchronized boolean phoneConnected() {
        if (phoneForced != null) return phoneForced;
        long now = android.os.SystemClock.uptimeMillis();
        if (firstAsked == 0) firstAsked = now;
        return now - firstAsked >= PHONE_DELAY_MS;
    }

    // ---- comandi del pulsante SIM ----

    /** Scenario per il tema: altezza del sole, fari, sensore di luce. REALE = orologio. */
    public enum Scenario {
        REALE(Double.NaN, false, DayNightLogic.LUX_NONE),
        GIORNO(30, false, DayNightLogic.LUX_BRIGHT),
        NOTTE(-10, true, DayNightLogic.LUX_NONE);

        final double sun;
        final boolean lights;
        final int lux;

        Scenario(double sun, boolean lights, int lux) {
            this.sun = sun;
            this.lights = lights;
            this.lux = lux;
        }
    }

    private static volatile Scenario scenario = Scenario.REALE;
    private static Boolean phoneForced;

    static Scenario scenario() { return scenario; }

    public static void setScenario(Scenario s) {
        scenario = s;
        DayNight.redecideNow("simulatore: " + s);
    }

    public static synchronized void setPhone(boolean connected) {
        phoneForced = connected;
    }

    // ---- movimento finto: velocita' e potenza per i consumi ----

    private static final double MEAN_KMH = 60, SWING_KMH = 35, PERIOD_S = 90;
    private static final double MASS_KG = 1750, DRAG_AREA = 0.65, AIR = 1.2, ROLLING = 0.01, AUX_KW = 0.5, REGEN = 0.7;
    private static final int GEAR_DRIVE = 4;
    private static volatile boolean moving;

    public static boolean moving() { return moving; }

    public static void setMoving(boolean m) { moving = m; }

    private static double phase() {
        return 2 * Math.PI * android.os.SystemClock.uptimeMillis() / (PERIOD_S * 1000);
    }

    static float speedKmh() {
        return moving ? (float) (MEAN_KMH + SWING_KMH * Math.sin(phase())) : 0f;
    }

    /** kW: aerodinamica, rotolamento e accelerazione; in frenata si recupera una parte. */
    static float powerKw() {
        if (!moving) return (float) AUX_KW;
        double v = speedKmh() / 3.6;
        double a = SWING_KMH / 3.6 * 2 * Math.PI / PERIOD_S * Math.cos(phase());
        double kw = (MASS_KG * a + 0.5 * AIR * DRAG_AREA * v * v + MASS_KG * 9.81 * ROLLING) * v / 1000;
        return (float) ((kw < 0 ? kw * REGEN : kw) + AUX_KW);
    }

    static boolean lightsOn() {
        if (scenario != Scenario.REALE) return scenario.lights;
        java.util.Calendar c = java.util.Calendar.getInstance();
        int minute = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
        return minute >= LIGHTS_ON_MINUTE || minute < LIGHTS_OFF_MINUTE;
    }
}
