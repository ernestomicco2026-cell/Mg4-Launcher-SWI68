// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;

import java.util.HashMap;
import java.util.Map;

/**
 * Servizio veicolo SAIC (com.saicmotor.service.vehicle): un "hub" che restituisce i binder di
 * ricarica/energia e climatizzatore. Codici di transazione presi da vehiclesettingservice_eh32_eu_P.
 */
public final class VehicleClient {
    private static final String PKG = "com.saicmotor.service.vehicle";
    private static final String ACTION = "com.saicmotor.service.vehicle.VehicleService";

    private static final String HUB = "com.saicmotor.sdk.vehiclesettings.IHubService";
    private static final int HUB_GET_SERVICE = 1;

    private static final String CHG = "com.saicmotor.sdk.vehiclesettings.IVehicleChargingService";
    private static final int CHG_SOC = 3;              // float getCurrentElectricQuantity
    private static final int CHG_RANGE = 4;            // int   getCurrentEnduranceMileage
    private static final int CHG_PREDICT_TIME = 5;     // int   getPredictChargingTime
    private static final int CHG_CURRENT = 7;          // float getActualChargingCurrent
    private static final int CHG_STATUS = 9;           // int   getChargingStatus
    private static final int CHG_LIMIT_SOC = 13;       // int   getChargingCloseSoc
    private static final int CHG_SOC_VALID = 29;       // bool  getCurrentElectricQuantityV
    private static final int CHG_RANGE_VALID = 30;     // bool  getCurrentEnduranceMileageV
    private static final int CHG_DISCHARGE_STATUS = 48;// int   getDischrgControlStatus
    private static final int CHG_BATTERY_VOLT = 64;    // float getPowerBatteryVol
    // comandi di ricarica, come la pagina Gestione ricarica originale (vehiclesettings_eh32_eu_P):
    private static final int CHG_GET_CURRENT_LIMIT = 11, CHG_SET_CURRENT_LIMIT = 12;   // 1..4 = 6 A, 8 A, 16 A, Max (0 = non disponibile)
    private static final int CHG_SET_LIMIT_SOC = 14;                                    // 1..7 = 40..100 %
    private static final int CHG_GET_CONTROL = 17, CHG_SET_CONTROL = 18;                // 1 avvia, 2 ferma, 3 in preparazione
    // 1.0.0 (punto 6): blocco/sblocco della presa di ricarica, verificato nell'app originale (vehiclesettings
    // eh32_eu_P): ChargeManagementViewModel.chargingLockButtonClick → setChargingLockSwitch(1 blocca / 2 sblocca).
    private static final int CHG_GET_LOCK = 15, CHG_SET_LOCK = 16;                      // 1 bloccata, 2 sbloccata, 0 non letta
    private static final int CHG_PREDICT_DISCHARGE_TIME = 41;                           // minuti di scarica rimasti (V2L)
    private static final int CHG_DISCHARGE_LIMIT = 43;                                  // limite di scarica: (codice + 1) × 10 %
    private static final int CHG_GET_DISCHARGE_CONTROL = 46, CHG_SET_DISCHARGE_CONTROL = 47;   // 1 avvia, 2 ferma, 3 in preparazione
    private static final int CHG_DIST_UNIT = 82;                                         // unità del quadro: 0 km, 1 miglia
    // 1.0.2: ricarica programmata, verificata nell'app Energia originale (vehiclesettings eh32_eu_P,
    // ChargePointManagementViewModel): stato 1 = programmata attiva, 3 = attiva + "continua a caricare", 2/0 = spenta;
    // la si accende con 1 e la si spegne con 2; orari in ore (0..23) e minuti (0..59), di serie 22:00-06:00.
    private static final int CHG_GET_RESERVE = 19, CHG_SET_RESERVE = 20;
    private static final int CHG_GET_RES_START_H = 21, CHG_SET_RES_START_H = 22, CHG_GET_RES_START_M = 23, CHG_SET_RES_START_M = 24;
    private static final int CHG_GET_RES_STOP_H = 25, CHG_SET_RES_STOP_H = 26, CHG_GET_RES_STOP_M = 27, CHG_SET_RES_STOP_M = 28;
    public static final int RESERVE_ON = 1, RESERVE_OFF = 2, RESERVE_ON_CONTINUE = 3;
    public static final int CTRL_START = 1, CTRL_STOP = 2, CTRL_PREPARING = 3;
    /** Correnti di ricarica AC ammesse dall'auto (codici 1..4). */
    public static final String[] CURRENT_LABELS = {"6 A", "8 A", "16 A", "Max"};

    private static final String AC = "com.saicmotor.sdk.vehiclesettings.IAirConditionService";
    private static final int AC_OPEN_POWER = 5;
    private static final int AC_CLOSE_POWER = 6;
    private static final int AC_SET_AIR_VOLUME = 15;
    // EN: MG4 Clima SaicBackend: direction 14/58, rear heating 50/51/93.
    // IT: MG4 Clima SaicBackend: direzione 14/58, lunotto 50/51/93.
    private static final int AC_SET_BLOWER_MODE = 14, AC_GET_BLOWER_MODE = 58;
    private static final int AC_OPEN_REAR_DEFROST = 50, AC_CLOSE_REAR_DEFROST = 51, AC_GET_REAR_DEFROST = 93;
    private static final int AC_SET_DRV_TEMP = 41;
    private static final int AC_GET_POWER = 53;
    private static final int AC_GET_AIR_VOLUME = 59;
    private static final int AC_GET_MAX_AIR_VOLUME = 60;
    private static final int AC_GET_MIN_AIR_VOLUME = 61;
    private static final int AC_GET_DRV_TEMP = 81;
    private static final int AC_GET_OUT_TEMP = 88;    // float, -10000 = non disponibile
    // pulsanti come l'app Clima originale: il valore 1 = "premuto" (commuta)
    private static final int AC_SET_AUTO = 7, AC_SET_AC = 8, AC_GET_AUTO = 54, AC_GET_AC = 55;
    // riscaldamento: come l'app Clima, il valore 1 = "premuto"; sedili 0..3 (4 = non disponibile), volante 0 / 3
    private static final int AC_SET_DRV_SEAT_HEAT = 33, AC_SET_PSG_SEAT_HEAT = 37, AC_SET_WHEEL_HEAT = 52;
    private static final int AC_GET_DRV_SEAT_HEAT = 77, AC_GET_PSG_SEAT_HEAT = 79, AC_GET_WHEEL_HEAT = 94;
    private static final int AC_OPEN_FRONT_DEFROST = 48, AC_CLOSE_FRONT_DEFROST = 49, AC_GET_FRONT_DEFROST = 92;
    // ricircolo, come l'app Clima originale: 0 = ricircolo interno, 1 = aria esterna, 2 = automatico, -1 = non supportato
    private static final int AC_LOOP_PRESS = 9, AC_LOOP_INNER = 10, AC_LOOP_OUTSIDE = 11, AC_GET_LOOP = 56;

    // fendinebbia, come la barra di stato originale (SystemUI): set(1) = premuto, get 1 = acceso
    private static final String SET = "com.saicmotor.sdk.vehiclesettings.IVehicleSettingService";
    private static final int SET_GET_REAR_FOG = 178, SET_SET_REAR_FOG = 179, SET_GET_FRONT_FOG = 187, SET_SET_FRONT_FOG = 188;
    private static final String COND = "com.saicmotor.sdk.vehiclesettings.IVehicleConditionService";
    private static final int COND_FRONT_FOG_CONFIG = 45;   // 0 = fendinebbia anteriori presenti
    private static final int COND_BMS_AVAILABLE = 56;      // 1 = batteria (BMS) pronta a ricevere comandi
    // 1.0.2: velocità e marcia dal servizio veicolo (vehiclesettingservice eh32_eu_P: getCarSpeed / getCarGear)
    private static final int COND_SPEED = 3, COND_GEAR = 5;
    /**
     * getVehicleIgnition (IGNITION_STATE): 0 spenta, 1 accessori, 2 quadro acceso (chiave ON), 3 avviamento.
     * 2 NON vuol dire READY (1.0.5): si legge solo per il log.
     */
    private static final int COND_IGNITION = 4;
    /** 1.0.5: getEngineState = SENSOR_EPTRDY (0x2140157c): 1 READY, 0 non in READY, altro = sconosciuto. */
    private static final int COND_ENGINE_STATE = 8;
    /** Marcia letta da getCarGear: 1 P, 2 R, 3 N, 4 D (valori visti nei log). */
    public static final int GEAR_P = 1;
    // assistenza alla guida, come l'app Impostazioni veicolo originale (sicurezza / guida)
    // assistente di guida (ACC/TJA) e pedale del freno, stesse proprietà dell'auto su tutti i firmware (0.9.5)
    private static final int SET_GET_ACC_TJA = 81, SET_SET_ACC_TJA = 82, SET_GET_PEDAL = 135, SET_SET_PEDAL = 136;
    /**
     * 1.2.0 (punto 10): modalità di guida, recupero e voci Custom, come la pagina Guida dell'app Impostazioni veicolo R69
     * (DrivingSettingsViewModel): stessi metodi di IVehicleSettingService. Modalità 2 Eco, 3 Normal, 4 Sport, 6 Snow,
     * 7 Custom; recupero 0 Basso, 1 Medio, 2 Alto, 3 Adattivo (si cambia solo con getRegenerativeLevelDisable = 0);
     * Custom: potenza e sterzo 1/2/3, pedale del freno 0 Normal / 1 Comfort / 2 Sport.
     */
    private static final int SET_GET_DRIVE_MODE = 129, SET_SET_DRIVE_MODE = 130, SET_GET_POWERTRAIN = 131, SET_SET_POWERTRAIN = 132,
            SET_GET_STEERING = 133, SET_SET_STEERING = 134, SET_GET_REGEN_SWITCH = 137, SET_GET_REGEN = 160, SET_SET_REGEN = 161,
            SET_GET_REGEN_DISABLE = 162;
    private static final int SET_GET_LKA = 83, SET_SET_LKA = 84, SET_GET_LAST_LKA = 147, SET_GET_LKA_FAILURE = 91;
    /**
     * 2.0.2 (punto 6): abbaglianti automatici e riconoscimento dei cartelli, dal firmware R69 (studio della 2.0.1, completato
     * leggendo vehiclesettings/vehiclesettingservice): getAutoMainBeamControl 53 / setAutoMainBeamControl 54 (CarLampManager
     * 557880107: 1 acceso, 0 spento, 3 non disponibile); getSpeedAsstSlifWarning 77 / setSpeedAsstSlifWarning 78
     * (CarAdvancedAssistedDrivingManager 557883756, voce «Riconoscimento dei segnali di velocità» dell'app originale:
     * 1 acceso, 0 spento). L'app originale li cambia anche in marcia (nessun controllo della velocità): così anche qui.
     */
    private static final int SET_GET_AUTO_BEAM = 53, SET_SET_AUTO_BEAM = 54, SET_GET_SIGNS = 77, SET_SET_SIGNS = 78;
    // LKA: 0 non disponibile, 1 spento, 2 LDW, 3 LDP, 4 LKA, 5 ELK, 6-7 riservati
    private static final int SET_GET_OPD = 163, SET_SET_OPD = 164, SET_GET_OPD_INHIBIT = 165;   // One Pedal Drive: 1 acceso
    /**
     * 1.0.5: spegnimento della vettura, come il pulsante "Spegni" dell'app Impostazioni veicolo originale
     * (VehiclePowerViewModel.defPowerOffClick → setPowerModeSwitch(2)). getPowerModeSwitch = 1: spegnimento possibile
     * (l'originale abilita il pulsante solo così). Proprietà 0x2140d70f del servizio veicolo.
     */
    private static final int SET_GET_POWER_MODE = 172, SET_SET_POWER_MODE = 173, POWER_OFF = 2;
    private static final int COND_LDWS_CONFIG = 31;        // 1 = assistenza corsia assente (-1 = presente, come l'originale)
    private static final int COND_ONE_PEDAL_CONFIG = 41;   // 0 = One Pedal presente (-1 = assente, come l'originale)
    // sedili: spegnimento diretto (il tocco "premuto" fa il giro 0 → 3 → 2 → 1 → 0)
    private static final int AC_CLOSE_DRV_SEAT_HEAT = 35, AC_CLOSE_PSG_SEAT_HEAT = 39;

    /** Livelli ventola come nell'originale (AcCardView): 1..11, 0 = spenta, 15 = automatico. */
    public static final int FAN_OFF = 0, FAN_AUTO = 15;
    /** Per quanto tempo il valore impostato dall'utente prevale sulle letture (che arrivano in ritardo). */
    private static final long HOLD_MS = 4000;

    public static final int TEMP_MIN = 17;   // "LO"
    public static final int TEMP_MAX = 33;   // "HI"

    /** Istantanea dello stato del veicolo letta dai servizi. */
    public static final class State {
        public boolean connected;
        public float soc = -1;            // %
        public int rangeKm = -1;
        public int chargingStatus = -1;   // codici SAIC, vedi ChargeText
        /** 1.0.4: presa di ricarica BMS_CHRG_PLUG_CNCTNIO (0 cavo inserito, 1 no, -1 non letta). */
        public int plugProp = -1;
        /** Accensione (getVehicleIgnition): 0 spenta, 1 accessori, 2 quadro acceso, 3 avviamento; -1 non letta. NON è il READY. */
        public int ignition = -1;
        /** 1.0.5: READY vero (getEngineState / SENSOR_EPTRDY): 1 READY, 0 no, altro sconosciuto; MIN_VALUE = non leggibile. */
        public int ready = Integer.MIN_VALUE;
        public float speedKmh = Float.NaN;
        public int predictMinutes = -1;
        public float chargeKw = 0;
        /** 1.0.7: tensione della batteria di trazione (getPowerBatteryVol), -1 = non letta. */
        public float batteryVolts = -1;
        public int chargeLimit = -1;      // % (convertito dal codice SAIC)
        public int chargeLimitCode = -1;  // 1..7
        public int currentLimit = -1;     // 1..4 (6 A, 8 A, 16 A, Max), 0 = non disponibile
        public int chargeControl = -1;    // 1 in carica, 2 fermo, 3 in preparazione
        public int dischargeControl = -1; // idem per il V2L
        public int dischargeLimit = -1;   // % sotto cui il V2L si ferma
        /** Riscaldamento intelligente batteria (getDrivingBatteryHeat): 1.1.0 letto 0 acceso, 1 spento, altro non disponibile (vedi heatOn); MIN_VALUE non leggibile. */
        public int batteryHeat = Integer.MIN_VALUE;
        public int dischargeMinutes = -1;
        public boolean bmsAvailable;
        public int distUnit = -1;         // 0 km, 1 miglia (dal quadro)
        public int dischargeStatus = -1;
        public int chargeLock = -1;       // 1.0.0 (punto 6): 1 bloccata, 2 sbloccata, 0/-1 non letta
        public int loopMode = -1;         // ricircolo: 0 interno, 1 esterno, 2 auto, -1 non supportato
        public int acTemp = -1;           // °C, 17 = LO, 33 = HI
        public int hvacPower = -1;
        public int acOn = -1, autoOn = -1, defrostOn = -1;   // 1 acceso, 0 spento, -1 sconosciuto
        /** EN: Confirmed readings; -1 unavailable. IT: Letture confermate; -1 non disponibile. */
        public int blowerMode = -1, rearDefrostOn = -1;
        public int seatLeft = -1, seatRight = -1;          // 0..3, -1 non disponibile
        public int wheelHeat = -1;                         // 1 acceso, 0 spento, -1 non disponibile
        public float[] tireBar = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};   // AS, AD, PS, PD
        public float insideTemp = Float.NaN;
        public int rearFog = -1, frontFog = -1;           // 1 acceso, 0 spento, -1 non disponibile
        public boolean hasFrontFog;
        public int lka = -1;              // 1 acceso, 0 spento, -1 non disponibile
        public int lkaMode = -1;          // valore grezzo dell'auto (vedi SET_GET_LKA)
        /** Assistente di guida (valori dell'auto): 1 ACC, 2 TJA, 4 spento; -1 non disponibile. */
        public int accTja = -1;
        /** Risposta del pedale del freno (voce della modalità Custom): 1 Comfort, 0 Normal, 2 Sport; -1 non disponibile. */
        public int pedal = -1;
        /** 1.2.0: modalità di guida 2 Eco, 3 Normal, 4 Sport, 6 Snow, 7 Custom; -1 non disponibile. */
        public int driveMode = -1;
        /** 1.2.0: recupero 0 Basso, 1 Medio, 2 Alto, 3 Adattivo; -1 non disponibile. */
        public int regen = -1;
        /** 1.2.0: recupero bloccato dall'auto (getRegenerativeLevelDisable diverso da 0, es. risparmio energetico). */
        public boolean regenLocked;
        /** 1.2.0: frenata rigenerativa (getRegenerativeBrakeSwitch) 1 accesa, 0 spenta, -1 non letta. */
        public int regenSwitch = -1;
        /** 1.2.0: voci Custom potenza e sterzo 1/2/3; -1 non disponibile. */
        public int powertrain = -1, steering = -1;
        public int opd = -1;              // One Pedal Drive: 1 acceso, 0 spento, -1 non disponibile
        public int autoBeam = -1;         // 2.0.2: abbaglianti automatici 1 acceso, 0 spento, -1 non disponibile
        public int signs = -1;            // 2.0.2: riconoscimento cartelli 1 acceso, 0 spento, -1 non disponibile
        public int opdInhibit;            // motivo del blocco OPD (1 in carica, 2 sistema, 3 condizioni), 0 nessuno
        public int fanLevel = -1;         // 0 spenta, 1..max, 15 auto
        public int fanMin = 1, fanMax = 11;
        public float outsideTemp = -10000f;   // °C
        // ---- 1.0.2 ----
        /** Fonte della temperatura interna ("" = nessuna valida: si mostra "--"). */
        public String insideSource = "";
        /** Fari: 1 anabbaglianti/posizione accesi, 0 spenti, -1 non leggibile. */
        public int lights = -1;
        /**
         * 1.3.5 (issue SWI69 #10, come la SWI69 0.6.5): figura dell'auto con «Luci e gomme» accesa. Anabbaglianti 0/1,
         * posizione (3 = accese), leva dei fari (2 = accesi) come già letti per {@link #lights}; abbaglianti 0/1
         * (MAIN_BEAM_LGHT), leva delle frecce 0/1/2/3, temperatura gomme in °C (AS, AD, PS, PD); -1 / NaN = non letti.
         */
        public int lowBeam = -1, sideLight = -1, lightSwitch = -1;
        public int highBeam = -1, lever = -1;
        /** 2.0.5 (punto 2): la leva è stata letta in P e da ferma (in marcia vale l'avviso) e quando (elapsedRealtime). */
        public boolean leverParked;
        public long leverAt;
        public float[] tireTemp = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
        public int tireTempState = 2;   // 2.0.2 (aggiunta I): 0 letti adesso, 1 ultimo valido (≤10 min), 2 non disponibili
        /** Velocità dal servizio veicolo (grezza, NaN se non letta) e marcia (valore grezzo, MIN_VALUE se non letta). */
        public float speedRaw = Float.NaN;
        public int gearRaw = Integer.MIN_VALUE;
        /** Limite di ricarica: l'auto risponde con un valore valido (comando supportato). */
        public boolean limitSupported;
        /** Ricarica programmata: stato (1 attiva, 3 attiva + continua, 2/0 spenta, -1 non letta) e orari. */
        public int reserve = -1, reserveStartH = -1, reserveStartM = -1, reserveStopH = -1, reserveStopM = -1;
        public boolean reserveSupported;
    }

    public interface Listener {
        void onVehicleState(State s);
    }

    private final ServiceLink hub;
    private final Map<String, IBinder> subs = new HashMap<>();
    private final HandlerThread thread = new HandlerThread("mg4-vehicle");
    private Handler bg;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    private volatile State last = new State();
    private volatile int pendingTemp = -1, pendingFan = -1;
    private volatile int heldTemp = -1, heldFan = -1;
    private volatile long tempHoldUntil, fanHoldUntil;
    private int fanMin = 1, fanMax = 11;
    private boolean fanRangeRead;
    private boolean running;

    private final Context ctx;

    public VehicleClient(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        hub = new ServiceLink(ctx, "veicolo", ServiceLink.byAction(PKG, ACTION));
        hub.setOnConnected(() -> {
            synchronized (subs) {
                subs.clear();
            }
            if (bg != null) bg.post(this::poll);
        });
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public State last() {
        return last;
    }

    public void start() {
        if (running) return;
        running = true;
        if (bg == null) {
            thread.start();
            bg = new Handler(thread.getLooper());
        }
        hub.start();
        bg.post(loop);
        // 2.0.2 (aggiunta D, SWI132 R25): la home nasce prima di start() e mette l'ascoltatore del consumo quando il thread
        // non c'è ancora: senza questa riga il giro del consumo partiva solo ricostruendo la home (barra «Entrambe» assente)
        if (powerListener != null || powerWanted) restartPower();
    }

    public void stop() {
        pause();
        hub.stop();
    }

    /** 2.0.3: le letture sono in corso (la home è a schermo). Da ferme i valori sono vecchi: il grafico non li usa. */
    public boolean reading() {
        return running;
    }

    /** Sospende le letture (launcher non visibile) senza scollegarsi dai servizi. */
    public void pause() {
        running = false;
        powerShown = Float.NaN;   // 2.0.3: niente valore vecchio per il grafico dei consumi
        if (bg != null) {
            bg.removeCallbacks(loop);
            bg.removeCallbacks(powerLoop);
        }
    }

    // ---- 1.0.7: consumo istantaneo (potenza della batteria) ------------------------------------------------------
    /** kW smussati: positivo = consumo, negativo = recupero; NaN = non leggibile. Sul thread principale. */
    public interface PowerListener {
        void onPower(float kw);
    }

    private volatile PowerListener powerListener;
    private float powerSmooth = Float.NaN;
    // 2.0.3 (punto 5B, PR #86 di rocchellid): lettura della potenza anche per il grafico dei consumi
    private volatile float powerShown = Float.NaN;
    private volatile boolean powerWanted;

    /** Lo stesso valore (smussato) mostrato accanto alla batteria; NaN se non letto. Serve al grafico dei consumi. */
    public float powerNow() {
        return powerShown;
    }

    /**
     * 2.0.3: legge la potenza anche senza il consumo accanto alla batteria. Solo con il grafico dei consumi acceso:
     * con il grafico spento il launcher legge come prima (dropPower).
     */
    public void keepPower() {
        if (powerWanted) return;
        powerWanted = true;
        restartPower();
    }

    /** 2.0.3: il grafico è spento o l'auto è spenta: la lettura continua si ferma (resta solo quella della barra, se c'è). */
    public void dropPower() {
        if (!powerWanted) return;
        powerWanted = false;
        powerShown = Float.NaN;
        restartPower();
    }

    public boolean powerKept() {
        return powerWanted;
    }
    private static volatile boolean powerLogged;
    private static final long POWER_MS = 500;   // al massimo 2 volte al secondo

    /**
     * Potenza istantanea = corrente × tensione della batteria di trazione (IVehicleChargingService 7
     * getActualChargingCurrent, 64 getPowerBatteryVol): nei log, a ricarica ferma, la corrente è positiva in consumo e
     * negativa in recupero. Solo letture. null = ferma. Solo mentre il launcher è visibile (pause() la ferma).
     */
    public void setPowerListener(PowerListener l) {
        powerListener = l;
        restartPower();
    }

    /**
     * Riparte da zero il giro della potenza. Tutto sul thread di sfondo: lì il giro non può essere a metà, quindi non
     * restano mai due giri insieme (che leggerebbero 4 volte al secondo).
     */
    private void restartPower() {
        Handler h = bg;
        if (h == null) return;
        h.post(() -> {
            h.removeCallbacks(powerLoop);
            powerSmooth = Float.NaN;
            if (powerListener != null || powerWanted) h.post(powerLoop);
        });
    }

    /** Toglie l'ascoltatore solo se è ancora quello dato (una home ricostruita ha già messo il suo). */
    public void clearPowerListener(PowerListener l) {
        if (powerListener == l) setPowerListener(null);
    }

    private final Runnable powerLoop = new Runnable() {
        @Override
        public void run() {
            PowerListener l = powerListener;
            if ((l == null && !powerWanted) || !running) return;
            float kw = Float.NaN;
            try {
                IBinder c = last.connected ? sub("vehiclecharging") : null;
                if (c != null) {
                    float a = Rpc.callFloat(c, CHG, CHG_CURRENT), v = Rpc.callFloat(c, CHG, CHG_BATTERY_VOLT);
                    // -1 / -1 = non leggibile; tensione fuori scala = dato non valido
                    if (v > 100 && v < 1000 && Math.abs(a) < 1000 && !(a == -1f && v == -1f)) kw = a * v / 1000f;
                    if (!powerLogged) {
                        powerLogged = true;
                        Diag.put("consumo.fonte", "IVehicleChargingService 7 getActualChargingCurrent × 64 getPowerBatteryVol · "
                                + (Float.isNaN(kw) ? "non leggibile (" + a + " A / " + v + " V)" : String.format(java.util.Locale.US, "primo valore %.1f kW", kw)));
                    }
                }
            } catch (Exception ignored) {
            }
            // smussatura esponenziale: la barra non balla a ogni lettura
            if (Float.isNaN(kw)) powerSmooth = Float.NaN;
            else powerSmooth = Float.isNaN(powerSmooth) ? kw : powerSmooth + 0.3f * (kw - powerSmooth);
            powerShown = powerSmooth;
            final float out = powerSmooth;
            main.post(() -> {
                PowerListener cur = powerListener;
                if (cur != null) cur.onPower(out);
            });
            if (bg != null) bg.postDelayed(this, POWER_MS);
        }
    };

    /** true se la potenza della batteria si legge (per mostrare l'opzione nelle impostazioni). */
    public static boolean powerReadable(State s) {
        return s != null && s.connected && s.batteryVolts > 100 && s.batteryVolts < 1000;
    }

    public void resume() {
        if (bg == null || running) return;
        running = true;
        bg.post(loop);
        if (powerListener != null || powerWanted) restartPower();
    }

    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            poll();
            bg.postDelayed(this, 2000);
        }
    };

    /** 1.0.7 (diagnostica completa): servizio del hub per le sole letture; null se non raggiungibile. */
    public IBinder subService(String name) {
        try {
            return sub(name);
        } catch (Throwable e) {
            return null;
        }
    }

    private IBinder sub(String name) throws RemoteException {
        synchronized (subs) {
            IBinder b = subs.get(name);
            if (b != null && b.isBinderAlive()) return b;
        }
        IBinder h = hub.binder();
        if (h == null) return null;
        IBinder b = Rpc.callBinder(h, HUB, HUB_GET_SERVICE, p -> p.writeString(name));
        synchronized (subs) {
            subs.put(name, b);
        }
        return b;
    }

    /**
     * Limite di ricarica: il servizio restituisce un codice, non una percentuale.
     * 1 = 40%, 2 = 50% … 5 = 80% (modalità salute batteria) … 7 = 100% (come l'app MG iSmart).
     */
    static int limitPercent(int code) {
        if (code >= 1 && code <= 7) return (code + 3) * 10;
        return -1;
    }

    private void poll() {
        State s = new State();
        s.connected = hub.isConnected();
        if (s.connected) {
            try {
                IBinder c = sub("vehiclecharging");
                if (c != null) {
                    s.soc = Rpc.callFloat(c, CHG, CHG_SOC);
                    s.rangeKm = Rpc.callInt(c, CHG, CHG_RANGE);
                    s.chargingStatus = Rpc.callInt(c, CHG, CHG_STATUS);
                    s.predictMinutes = Rpc.callInt(c, CHG, CHG_PREDICT_TIME);
                    int limitCode = Rpc.callInt(c, CHG, CHG_LIMIT_SOC);
                    s.chargeLimit = limitPercent(limitCode);
                    s.chargeLimitCode = limitCode >= 1 && limitCode <= 7 ? limitCode : -1;
                    s.dischargeStatus = Rpc.callInt(c, CHG, CHG_DISCHARGE_STATUS);
                    float amps = Rpc.callFloat(c, CHG, CHG_CURRENT);
                    float volts = Rpc.callFloat(c, CHG, CHG_BATTERY_VOLT);
                    s.batteryVolts = volts;
                    s.chargeKw = Math.abs(amps * volts) / 1000f;
                    long now = android.os.SystemClock.uptimeMillis();
                    try {
                        int cur = Rpc.callInt(c, CHG, CHG_GET_CURRENT_LIMIT);
                        s.currentLimit = held(CHG, CHG_GET_CURRENT_LIMIT, cur >= 0 && cur <= 4 ? cur : -1, now);
                        int lim = held(CHG, CHG_LIMIT_SOC, s.chargeLimitCode, now);
                        if (lim != s.chargeLimitCode && lim >= 1) {
                            s.chargeLimitCode = lim;
                            s.chargeLimit = limitPercent(lim);
                        }
                        s.chargeControl = held(CHG, CHG_GET_CONTROL, Rpc.callInt(c, CHG, CHG_GET_CONTROL), now);
                        s.dischargeControl = held(CHG, CHG_GET_DISCHARGE_CONTROL, Rpc.callInt(c, CHG, CHG_GET_DISCHARGE_CONTROL), now);
                        int dl = Rpc.callInt(c, CHG, CHG_DISCHARGE_LIMIT);
                        s.dischargeLimit = dl >= 0 && dl <= 7 ? (dl + 1) * 10 : -1;
                        if (isDischarging(s.chargingStatus)) s.dischargeMinutes = Rpc.callInt(c, CHG, CHG_PREDICT_DISCHARGE_TIME);
                        if (distUnit < 0) distUnit = Rpc.callInt(c, CHG, CHG_DIST_UNIT);
                        s.distUnit = distUnit;
                        s.chargeLock = Rpc.callInt(c, CHG, CHG_GET_LOCK);
                        readReserve(c, s, now);
                        try {
                            s.batteryHeat = Rpc.callInt(c, CHG, CHG_GET_BATTERY_HEAT);   // sola lettura
                        } catch (Exception e) {
                            s.batteryHeat = Integer.MIN_VALUE;
                        }
                        Diag.put("ricarica.comandi", "corrente " + cur + " · avvia/ferma " + s.chargeControl + " · V2L " + s.dischargeControl
                                + " · limite V2L " + dl + " · unità quadro " + distUnit + " · blocco presa " + s.chargeLock);
                    } catch (Exception e) {
                        Diag.error("ricarica.comandi", e.toString());
                    }
                    Diag.put("veicolo.soc", s.soc + " (valido " + Rpc.callBool(c, CHG, CHG_SOC_VALID) + ")");
                    Diag.put("veicolo.autonomia", s.rangeKm + " (valido " + Rpc.callBool(c, CHG, CHG_RANGE_VALID) + ")");
                    Diag.put("veicolo.statoRicarica", s.chargingStatus);
                    Diag.put("veicolo.minutiRicarica", s.predictMinutes);
                    Diag.putQuiet("veicolo.correnteA/tensioneV", amps + " / " + volts);
                    Diag.put("veicolo.limiteRicarica", "codice " + limitCode + " = " + s.chargeLimit + "%");
                    s.limitSupported = limitCode >= 1 && limitCode <= 7;
                    if (s.limitSupported) limitEverSupported = true;
                    s.limitSupported |= limitEverSupported;
                    Diag.put("veicolo.statoScarica(V2L)", s.dischargeStatus);
                }
            } catch (Exception e) {
                Diag.error("ricarica", e.toString());
                synchronized (subs) {
                    subs.remove("vehiclecharging");
                }
            }
            try {
                IBinder a = sub("aircondition");
                if (a != null) {
                    int pending = pendingTemp;
                    if (pending > 0) {
                        pendingTemp = -1;
                        Rpc.call(a, AC, AC_SET_DRV_TEMP, p -> p.writeInt(pending));
                    }
                    int fan = pendingFan;
                    if (fan >= 0) {
                        pendingFan = -1;
                        Rpc.call(a, AC, AC_SET_AIR_VOLUME, p -> p.writeInt(fan));
                    }
                    if (!fanRangeRead) {
                        int mn = Rpc.callInt(a, AC, AC_GET_MIN_AIR_VOLUME);
                        int mx = Rpc.callInt(a, AC, AC_GET_MAX_AIR_VOLUME);
                        if (mn >= 1 && mx > mn && mx < FAN_AUTO) {
                            fanMin = mn;
                            fanMax = mx;
                        }
                        fanRangeRead = true;
                        Diag.put("clima.ventolaMinMax", mn + " / " + mx);
                    }
                    long now = android.os.SystemClock.uptimeMillis();
                    int readTemp = Rpc.callInt(a, AC, AC_GET_DRV_TEMP);
                    // subito dopo un comando l'auto restituisce ancora il valore vecchio: tieni quello richiesto
                    s.acTemp = (now < tempHoldUntil && heldTemp > 0) ? heldTemp : readTemp;
                    int readFan = Rpc.callInt(a, AC, AC_GET_AIR_VOLUME);
                    s.fanLevel = (now < fanHoldUntil && heldFan >= 0) ? heldFan : readFan;
                    s.fanMin = fanMin;
                    s.fanMax = fanMax;
                    s.hvacPower = Rpc.callInt(a, AC, AC_GET_POWER);
                    Studio.hvacPower(s.hvacPower);   // 1.3.7: studio della SystemUI (nessuna lettura in più)
                    HvacAutoClose.polled(s.hvacPower);   // 1.3.8: ripiego se l'avviso 4001 non arriva
                    s.outsideTemp = Rpc.callFloat(a, AC, AC_GET_OUT_TEMP);
                    // 0.9.3: valore non valido (flag del firmware, come il SystemUI originale) o -40 di "nessun dato": non si mostra
                    float rawOut = s.outsideTemp;
                    int outV = outValid;
                    boolean outBad = outV == 1 || rawOut <= -39.5f;
                    if (outBad) s.outsideTemp = -10000f;
                    else lastOutside = rawOut;
                    Diag.put("clima.tempEsterna", rawOut + (outV == Integer.MIN_VALUE ? "" : " · validità " + (outV == 0 ? "ok" : outV == 1 ? "NON valida" : String.valueOf(outV)))
                            + (outBad ? " → nascosta" : ""));
                    Diag.put("clima.tempGuidatore", readTemp + (s.acTemp != readTemp ? " (richiesta " + s.acTemp + ")" : ""));
                    Diag.put("clima.ventola", readFan + (s.fanLevel != readFan ? " (richiesta " + s.fanLevel + ")" : ""));
                    Diag.put("clima.accensione", s.hvacPower);
                    s.acOn = held(AC, AC_GET_AC, Rpc.callInt(a, AC, AC_GET_AC), now);
                    s.autoOn = held(AC, AC_GET_AUTO, Rpc.callInt(a, AC, AC_GET_AUTO), now);
                    s.defrostOn = held(AC, AC_GET_FRONT_DEFROST, Rpc.callInt(a, AC, AC_GET_FRONT_DEFROST), now);
                    // EN: Optional reads must not interrupt other controls. IT: Letture opzionali isolate.
                    try {
                        int mode = Rpc.callInt(a, AC, AC_GET_BLOWER_MODE);
                        s.blowerMode = mode >= 0 && mode <= 6 ? mode : -1;
                        held(AC, AC_GET_BLOWER_MODE, s.blowerMode, now);
                    } catch (Exception e) {
                        Diag.error("clima.direzione", e.toString());
                    }
                    try {
                        int rear = Rpc.callInt(a, AC, AC_GET_REAR_DEFROST);
                        s.rearDefrostOn = rear == 0 || rear == 1 ? rear : -1;
                        held(AC, AC_GET_REAR_DEFROST, s.rearDefrostOn, now);
                    } catch (Exception e) {
                        Diag.error("clima.lunotto", e.toString());
                    }
                    Diag.put("clima.direzione/lunotto", s.blowerMode + " / " + s.rearDefrostOn);
                    try {
                        int loop = Rpc.callInt(a, AC, AC_GET_LOOP);
                        s.loopMode = held(AC, AC_GET_LOOP, loop >= 0 && loop <= 2 ? loop : -1, now);
                        Diag.put("clima.ricircolo", loop + " (0 interno, 1 esterno, 2 auto, -1 non supportato)");
                    } catch (Exception e) {
                        s.loopMode = -1;
                        Diag.error("clima.ricircolo", e.toString());
                    }
                    Diag.put("clima.ac/auto/sbrinamento", s.acOn + " / " + s.autoOn + " / " + s.defrostOn);
                    int ls = Rpc.callInt(a, AC, AC_GET_DRV_SEAT_HEAT), rs = Rpc.callInt(a, AC, AC_GET_PSG_SEAT_HEAT);
                    int wh = Rpc.callInt(a, AC, AC_GET_WHEEL_HEAT);
                    s.seatLeft = held(AC, AC_GET_DRV_SEAT_HEAT, ls >= 0 && ls <= 3 ? ls : -1, now);
                    s.seatRight = held(AC, AC_GET_PSG_SEAT_HEAT, rs >= 0 && rs <= 3 ? rs : -1, now);
                    s.wheelHeat = held(AC, AC_GET_WHEEL_HEAT, wh == 3 ? 1 : wh == 0 ? 0 : -1, now);
                    Diag.put("clima.sedili sx/dx · volante", ls + " / " + rs + " · " + wh);
                    // previsione dopo un tocco a confronto con il valore dell'auto (si vede nei log)
                    int pl = predicted(AC, AC_GET_DRV_SEAT_HEAT, Integer.MIN_VALUE), pr = predicted(AC, AC_GET_PSG_SEAT_HEAT, Integer.MIN_VALUE);
                    if (pl != Integer.MIN_VALUE) Diag.put("clima.sedileSx", "tocco, previsto " + pl + ", letto dall'auto " + ls);
                    if (pr != Integer.MIN_VALUE) Diag.put("clima.sedileDx", "tocco, previsto " + pr + ", letto dall'auto " + rs);
                }
            } catch (Exception e) {
                Diag.error("clima", e.toString());
                synchronized (subs) {
                    subs.remove("aircondition");
                }
            }
        }
        if (s.connected) {
            try {
                if (frontFogConfig == Integer.MIN_VALUE) {
                    IBinder cnd = sub("vehiclecondition");
                    if (cnd != null) {
                        frontFogConfig = Rpc.callInt(cnd, COND, COND_FRONT_FOG_CONFIG);
                        Diag.put("luci.fendinebbiaAnterioriConfig", frontFogConfig);
                    }
                }
                IBinder cnd2 = sub("vehiclecondition");
                if (cnd2 != null) {
                    int bms = Rpc.callInt(cnd2, COND, COND_BMS_AVAILABLE);
                    s.bmsAvailable = bms == 1;
                    Diag.put("ricarica.bmsDisponibile", bms);
                    try {
                        s.speedRaw = Rpc.callFloat(cnd2, COND, COND_SPEED);
                        s.speedKmh = s.speedRaw;
                        s.gearRaw = Rpc.callInt(cnd2, COND, COND_GEAR);
                        try {
                            s.ignition = Rpc.callInt(cnd2, COND, COND_IGNITION);
                        } catch (Exception ignored) {
                        }
                        try {
                            s.ready = Rpc.callInt(cnd2, COND, COND_ENGINE_STATE);
                        } catch (Exception ignored) {
                        }
                        lastSpeedRaw = s.speedRaw;
                        lastGearRaw = s.gearRaw;
                        // 1.2.3: scatola nera (solo i cambi) e pausa di sicurezza sui firmware vecchi
                        SafetyPause.vehicle(s.gearRaw, s.speedRaw, s.ready, s.ignition);
                        CameraGuard.ignition(s.ignition, s.ready);   // 1.4.4: accensioni vere dell'auto
                        VehicleEvents.setGear(s.gearRaw);   // 1.3.8: stessa marcia per la rete di sicurezza della retromarcia
                        long t = android.os.SystemClock.elapsedRealtime();
                        lastMotionAt = t;
                        if (Float.isNaN(s.speedRaw) || Math.abs(s.speedRaw) >= 0.5f) stoppedSince = -1;
                        else if (stoppedSince < 0) stoppedSince = t;
                        Diag.putQuiet("auto.velocità/marcia", s.speedRaw + " / " + s.gearRaw);
                    } catch (Exception e) {
                        Diag.putQuiet("auto.velocità/marcia", "non leggibili: " + e.getClass().getSimpleName());
                    }
                }
                IBinder st = sub("vehiclesetting");
                if (st != null) {
                    long now = android.os.SystemClock.uptimeMillis();
                    s.rearFog = held(SET, SET_GET_REAR_FOG, Rpc.callInt(st, SET, SET_GET_REAR_FOG), now);
                    s.hasFrontFog = frontFogConfig == 0;
                    if (s.hasFrontFog) s.frontFog = held(SET, SET_GET_FRONT_FOG, Rpc.callInt(st, SET, SET_GET_FRONT_FOG), now);
                    Diag.put("luci.fendinebbia ant/post", s.frontFog + " / " + s.rearFog);
                    readAssist(st, s, now);
                }
            } catch (Exception e) {
                Diag.error("luci", e.toString());
                synchronized (subs) {
                    subs.remove("vehiclesetting");
                    subs.remove("vehiclecondition");
                }
            }
        }
        readCarProps(s);
        last = s;
        main.post(() -> {
            if (listener != null) listener.onVehicleState(s);
        });
    }

    /** Imposta la temperatura lato guida (17..33). Il valore richiesto resta visibile per qualche secondo. */
    public void setDriverTemp(int celsius) {
        int t = Math.max(TEMP_MIN, Math.min(TEMP_MAX, celsius));
        heldTemp = t;
        tempHoldUntil = android.os.SystemClock.uptimeMillis() + HOLD_MS;
        pendingTemp = t;
        sendSoon();
    }

    /** Livello ventola: 0 = spenta, fanMin..fanMax, 15 = automatico. */
    public void setFanLevel(int level) {
        int l = level == FAN_AUTO || level == FAN_OFF ? level : Math.max(fanMin, Math.min(fanMax, level));
        heldFan = l;
        fanHoldUntil = android.os.SystemClock.uptimeMillis() + HOLD_MS;
        // OFF: l'auto non accetta la ventola a 0 (la rimette a 1 dopo un attimo). Come l'app originale, la ventola resta
        // da 1 in su e "OFF" vuol dire spegnere il clima.
        if (l == FAN_OFF) {
            Diag.put("clima.ventolaOff", "ventola OFF → spengo il clima");
            setHvacPower(false);
            return;
        }
        pendingFan = l;
        sendSoon();
    }

    /** Invia il comando subito, senza riscrivere la UI con una lettura immediata. */
    private void sendSoon() {
        if (bg == null) return;
        bg.post(() -> {
            try {
                IBinder a = sub("aircondition");
                if (a == null) return;
                int t = pendingTemp;
                if (t > 0) {
                    pendingTemp = -1;
                    Rpc.call(a, AC, AC_SET_DRV_TEMP, p -> p.writeInt(t));
                }
                int f = pendingFan;
                if (f >= 0) {
                    pendingFan = -1;
                    Rpc.call(a, AC, AC_SET_AIR_VOLUME, p -> p.writeInt(f));
                }
            } catch (Exception e) {
                Diag.error("clima.comando", e.toString());
                synchronized (subs) {
                    subs.remove("aircondition");
                }
            }
        });
    }

    // ---- TPMS e validità della temperatura esterna dal CarService (0.9.5: la temperatura interna non c'è) ----------------------------------------------

    private CarProps props;
    private static volatile CarProps shared;

    /** Lettore del CarService condiviso (null finché il servizio veicolo non l'ha creato). */
    public static CarProps carProps() {
        return shared;
    }
    private long propsAt;
    private final float[] tireCache = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    private volatile int outValid = Integer.MIN_VALUE;
    private volatile float lastOutside = Float.NaN;

    private void readCarProps(State s) {
        if (props == null) {
            props = new CarProps(ctx);
            props.connect();
            shared = props;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (props.ready() && now - propsAt > 5000) {
            propsAt = now;
            int[] ids = {CarProps.TIRE_FL, CarProps.TIRE_FR, CarProps.TIRE_RL, CarProps.TIRE_RR};
            StringBuilder raw = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                int v = props.getInt(ids[i]);
                tireCache[i] = CarProps.toBar(v);
                raw.append(i == 0 ? "" : " / ").append(v == Integer.MIN_VALUE ? "?" : String.valueOf(v));
            }
            Diag.put("pneumatici (grezzo AS/AD/PS/PD)", raw);
            // 0.9.3: temperatura esterna, validità (0 valida, 1 non valida)
            outValid = props.getIntQuiet(CarProps.HVAC_TEMPERATURE_OUTCARV);
            readInside(s.outsideTemp);
            readLights();
            // 1.0.4 (punto F): segnale "cavo inserito", separato dallo stato di carica
            String[] why = new String[1];
            Integer plug = props.readLight(CarProps.BMS_CHRG_PLUG_CNCTNIO, false, why);
            plugCache = plug == null ? -1 : plug;
            Diag.putQuiet("ricarica.presa", plug == null ? "non letta (" + why[0] + ")" : (plug == 0 ? "cavo inserito" : "cavo non inserito") + " (" + plug + ")");
        }
        s.plugProp = plugCache;
        System.arraycopy(tireCache, 0, s.tireBar, 0, 4);
        s.insideTemp = insideCache;
        s.insideSource = insideSrc;
        s.lights = lightsState;
        s.lowBeam = lowBeamNow;
        s.sideLight = sideLightNow;
        s.lightSwitch = lightSwitchNow;
        readFigure(s);   // 1.3.5
        DoorLock.vehicle(props, props.ready());
    }

    // ---- 1.3.5 (issue SWI69 #10, come la SWI69 0.6.5): luci e gomme sulla figura dell'auto ----------------------------

    /** Impostazioni → Home «Luci e gomme sulla figura dell'auto» (spenta di serie): la imposta la home. */
    public static volatile boolean figureWanted;
    /** 2.0.4 (punto 5): temperatura gomme attivata (suo interruttore); senza, nessuna lettura delle gomme. */
    public static volatile boolean tyreWanted;
    /** Abbaglianti (YFVehicleProperty.MAIN_BEAM_LGHT, CarLampManager SWI68: 0 spenti, 1 accesi). */
    static final int MAIN_BEAM_LGHT = 555782943;
    /** Leva delle frecce nel CarService (YFVehicleProperty.DIRCN_IND_LAMP, CarLampManager SWI68: 0, 1 sx, 2 dx, 3). */
    static final int DIRCN_IND_LAMP = 557880102;
    private long figureTempAt;
    private int figureHigh = -1;
    private final float[] figureTemp = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    private final TyreTempHold tyreHold = new TyreTempHold();   // 2.0.2 (aggiunta I)
    private final TyreTempSchedule tyreSched = new TyreTempSchedule();   // 2.0.4 (punto 5): anche in marcia
    private String tyreLogState = "", tyreVerify = "";
    private boolean tyreFresh;
    private String figureTempRaw = "", figureLast = "";

    /**
     * Valori per la figura. Con l'opzione spenta non si legge niente. In P e ferma: abbaglianti e leva a ogni giro.
     * In marcia abbaglianti e leva come prima (la leva solo dalla telecamera delle frecce se è già accesa).
     * 2.0.4 (punto 5): temperatura gomme in P ogni 5 s e in marcia ogni 10 s (le stesse proprietà che il modulo nel
     * quadro legge già anche in marcia); in R o con una telecamera davanti nessuna lettura nuova (TyreTempSchedule).
     */
    private void readFigure(State s) {
        if (!figureWanted) {
            figureHigh = -1;
            java.util.Arrays.fill(figureTemp, Float.NaN);
            tyreHold.clear();
            figureLast = "";
            return;
        }
        boolean stopped = SafetyPause.parked() == 1;
        String leverSrc = "telecamera frecce";
        s.leverParked = stopped;
        s.leverAt = android.os.SystemClock.elapsedRealtime();   // prima della lettura: un avviso arrivato durante è più recente
        if (stopped && props != null && props.ready()) {
            int hb = props.getBoolQuiet(MAIN_BEAM_LGHT);
            figureHigh = hb == Integer.MIN_VALUE ? -1 : hb;   // non leggibile = non si mostra
            // leva: proprietà AVM (auto con la 360°), altrimenti il CarService (come la SWI69)
            if (TurnSignal.avmPresent()) {
                s.lever = TurnSignal.read();
                leverSrc = "AVM";
            } else {
                int n = props.getIntQuiet(DIRCN_IND_LAMP);
                s.lever = n == Integer.MIN_VALUE ? -1 : n >= 1 && n <= 3 ? n : 0;
                leverSrc = n == Integer.MIN_VALUE ? "non leggibile" : "CarService";
            }
        } else {
            figureHigh = -1;
            s.lever = com.mg4.launcher.ui.IndicatorCam.lastLever();
        }
        // 2.0.4 (punto 5, issue #80): temperature delle gomme anche in marcia (ogni 10 s; in P ogni 5 s), solo lettura,
        // su questo filo delle letture (mai quello della schermata). In R o con una telecamera davanti niente di nuovo.
        long now = android.os.SystemClock.uptimeMillis();
        boolean rOrCam = Front.reverse() || RetroNet.cameraVisible();
        if (props != null && props.ready() && tyreSched.due(now, tyreWanted, stopped, rOrCam)) {
            long t0 = android.os.SystemClock.uptimeMillis();
            StringBuilder raw = new StringBuilder();
            boolean allZero = true;
            int[] v = new int[4];
            for (int i = 0; i < 4; i++) {
                v[i] = props.getIntQuiet(ClusterModule.TIRE_TEMP[i]);
                if (v[i] != 0 && v[i] != Integer.MIN_VALUE) allZero = false;
                raw.append(i == 0 ? "" : " / ").append(v[i] == Integer.MIN_VALUE ? "?" : String.valueOf(v[i]));
            }
            // valore in °C (come nel modulo nel quadro); fuori da -30..110 o tutti 0 = non mostrata
            float[] read = new float[4];
            for (int i = 0; i < 4; i++) read[i] = allZero || v[i] == Integer.MIN_VALUE || v[i] < -30 || v[i] > 110 ? Float.NaN : v[i];
            long took = android.os.SystemClock.uptimeMillis() - t0;
            boolean ok = !Float.isNaN(read[0]) || !Float.isNaN(read[1]) || !Float.isNaN(read[2]) || !Float.isNaN(read[3]);
            if (took <= TyreTempSchedule.SLOW_MS) tyreHold.read(read, now);   // non valida o lenta: resta l'ultima valida
            tyreFresh = ok && took <= TyreTempSchedule.SLOW_MS;
            figureTempRaw = raw.toString();
            if (tyreSched.done(now, stopped, ok, took)) Diag.put("gomme.temp", "5 letture fallite di fila: pausa di 1 minuto");
            String ver = tyreSched.verify();
            if (!ver.equals(tyreVerify)) {
                tyreVerify = ver;
                Diag.put("verifica.gomme", ver);
            }
        } else if (now - figureTempAt > TyreTempSchedule.MOVING_MS) {
            tyreFresh = false;
        }
        if (tyreFresh) figureTempAt = now;
        s.highBeam = figureHigh;
        long tnow = android.os.SystemClock.uptimeMillis();
        tyreHold.shown(figureTemp, tnow);
        System.arraycopy(figureTemp, 0, s.tireTemp, 0, 4);
        s.tireTempState = tyreHold.state(tyreFresh, tnow);
        String ts = TyreTempSchedule.state(stopped, tyreFresh, tyreHold.newestAge(tnow));
        String key = ts.replaceAll(" da [0-9]+ s", "");   // i secondi non contano come cambio di stato
        if (!key.equals(tyreLogState)) {   // una riga solo quando cambia lo stato
            tyreLogState = key;
            Diag.put("gomme.temp", ts);
        }
        String desc = (stopped ? "in P" : "in marcia") + " · anabbaglianti " + s.lowBeam + " · posizione " + s.sideLight
                + " · abbaglianti " + s.highBeam + " · leva " + s.lever + " (" + leverSrc + ")"
                + " · gomme °C grezzo " + (figureTempRaw.isEmpty() ? "—" : figureTempRaw);
        Diag.putQuiet("home.figura", desc);
        // riga nel log solo quando cambia qualcosa (non a ogni giro)
        if (!desc.equals(figureLast)) {
            figureLast = desc;
            Diag.put("home.figura", desc);
        }
    }

    // ---- 1.0.2 (issue #8): temperatura interna --------------------------------------------------
    // L'app clima originale (hvac_eh32_eu_P) non legge mai la temperatura dell'abitacolo e il servizio veicolo, lato
    // clima, espone solo la temperatura esterna (getOutCarTemp). Resta la proprietà standard HVAC_TEMPERATURE_CURRENT
    // (su molte auto vale sempre 0). HVAC_AMBIENT_TEMPERATURE è la temperatura esterna: non si usa MAI come interna.
    // Un valore vale solo se è nell'intervallo, non è 0 e almeno una volta si è staccato dall'esterna (una proprietà
    // che copia l'esterna non passa); altrimenti si mostra "--".
    private volatile float insideCache = Float.NaN;
    private volatile String insideSrc = "";
    private boolean insideDiffSeen;

    private void readInside(float outside) {
        boolean outOk = outside > -60 && outside < 70;
        java.util.Map<Integer, Float> cur = props.floatsAllAreas(CarProps.HVAC_TEMPERATURE_CURRENT);
        java.util.Map<Integer, Float> amb = props.floatsAllAreas(CarProps.HVAC_AMBIENT_TEMPERATURE);
        float best = Float.NaN;
        int bestArea = 0;
        StringBuilder read = new StringBuilder();
        for (java.util.Map.Entry<Integer, Float> e : cur.entrySet()) {
            float v = e.getValue() == null ? Float.NaN : e.getValue();
            read.append(read.length() == 0 ? "" : ", ").append(v).append(" (area ").append(e.getKey()).append(')');
            if (Float.isNaN(best) && valid(v) && v > -30 && v < 60) {
                best = v;
                bestArea = e.getKey();
            }
        }
        if (!Float.isNaN(best) && outOk && Math.abs(best - outside) >= 1f) insideDiffSeen = true;
        String why;
        boolean ok;
        if (cur.isEmpty()) {
            ok = false;
            why = "proprietà assente";
        } else if (Float.isNaN(best)) {
            ok = false;
            why = "nessun valore valido (0 o fuori scala)";
        } else if (outOk && !insideDiffSeen) {
            ok = false;
            why = "uguale all'esterna finora: non attendibile";
        } else {
            ok = true;
            why = "ok";
        }
        // 1.0.3: proprietà assente su questa auto (elenco già letto) → l'opzione si nasconde da sola
        if (props.ready()) {
            boolean missing = !props.has(CarProps.HVAC_TEMPERATURE_CURRENT);
            android.content.SharedPreferences sp = ctx.getSharedPreferences("mg4launcher", Context.MODE_PRIVATE);
            if (sp.getBoolean("tempInternaAssente", false) != missing) sp.edit().putBoolean("tempInternaAssente", missing).apply();
        }
        insideCache = ok ? best : Float.NaN;
        insideSrc = ok ? "HVAC_TEMPERATURE_CURRENT area " + bestArea : "";
        StringBuilder a = new StringBuilder();
        for (Float v : amb.values()) a.append(a.length() == 0 ? "" : ", ").append(v);
        Diag.put("clima.tempInterna", "letto " + (read.length() == 0 ? "—" : read) + " · fonte "
                + (ok ? insideSrc : "nessuna (si mostra --)") + " · valida " + (ok ? "sì" : "no: " + why)
                + " · esterna " + (outOk ? String.valueOf(outside) : "—")
                + (outOk && !Float.isNaN(best) ? " (differenza " + String.format(java.util.Locale.US, "%.1f", best - outside) + ")" : "")
                + " · ambient " + (a.length() == 0 ? "—" : a) + " (è l'esterna: mai usata come interna)");
    }

    // ---- 1.0.2: fari (auto disegnata e tema giorno/notte) ----------------------------------------
    private static volatile int lightsState = -1;
    /** 1.3.5: valori grezzi già letti in readLights (per la figura): -1 non letti. */
    private static volatile int lowBeamNow = -1, sideLightNow = -1, lightSwitchNow = -1;
    private static volatile String lightsDesc = "non letti";

    /** Fari accesi (anabbaglianti o posizione): 1 sì, 0 no, -1 non leggibili. */
    public static int lights() {
        return lightsState;
    }

    public static String lightsDescription() {
        return lightsDesc;
    }

    /**
     * 1.0.4 (punto B): sulla SWI68 HEADLIGHTS_STATE e HEADLIGHTS_SWITCH non ci sono mai (log "non leggibili"). Si leggono
     * le luci SAIC: fari accesi se anabbaglianti == 1 OPPURE luci di posizione == 3 OPPURE leva su "accesi" (2, valore
     * da confermare in auto), come sulla SWI69. Le proprietà standard restano come riserva.
     */
    /** 1.0.4: rilettura immediata dei fari (prova del Controllo funzioni, fuori dal thread principale). */
    public void refreshLightsNow() {
        try {
            readLights();
        } catch (Throwable ignored) {
        }
    }

    private void readLights() {
        String[] w1 = new String[1], w2 = new String[1], w3 = new String[1];
        Integer beam = props.readLight(CarProps.DIPD_BEAM_LGHT, true, w1);
        Integer side = props.readLight(CarProps.VEH_SIDE_LGHT, false, w2);
        Integer lever = props.readLight(CarProps.LIGHT_SWITCH_POS_STS, false, w3);
        int v;
        String src;
        if (beam != null || side != null || lever != null) {
            boolean on = beam != null && beam == 1 || side != null && side == 3 || lever != null && lever == 2;
            v = on ? 1 : 0;
            src = "luci SAIC (" + (beam != null ? w1[0] : side != null ? w2[0] : w3[0]) + ")";
        } else {
            int st = props.getIntSafe(CarProps.HEADLIGHTS_STATE);
            int sw = props.getIntSafe(CarProps.HEADLIGHTS_SWITCH);
            if (st == 1) v = 1;
            else if (st == 0 || st == 2) v = 0;
            else if (sw == 1) v = 1;
            else if (sw == 0 || sw == 2) v = 0;
            else v = -1;
            src = "HEADLIGHTS stato " + (st == Integer.MIN_VALUE ? "?" : String.valueOf(st)) + " leva " + (sw == Integer.MIN_VALUE ? "?" : String.valueOf(sw))
                    + " (luci SAIC: " + w1[0] + ")";
        }
        int before = lightsState;
        lightsState = v;
        lowBeamNow = beam == null ? -1 : beam;
        sideLightNow = side == null ? -1 : side;
        lightSwitchNow = lever == null ? -1 : lever;
        // 1.0.6 (issue #43): fari prima non leggibili (CarService non pronto) e ora sì: il tema si ridecide subito
        if (before < 0 && v >= 0) DayNight.redecideNow("fari leggibili (" + (v == 1 ? "accesi" : "spenti") + ")");
        else if (before >= 0 && v >= 0 && before != v) DayNight.lightsChanged(v);   // 1.4.1 (punto 9a): il tema segue in ~5 s
        lightsDesc = "fonte " + src + " · anabbaglianti " + (beam == null ? "?" : beam) + " · posizione " + (side == null ? "?" : side)
                + " · leva " + (lever == null ? "?" : lever) + " → " + (v == 1 ? "accesi" : v == 0 ? "spenti" : "non leggibili");
        Diag.put("luci.fari", lightsDesc);
    }

    // ---- 1.0.2: velocità per l'aggiornamento forzato (solo ad auto ferma) -------------------------
    private static volatile float lastSpeedRaw = Float.NaN;
    private static volatile int lastGearRaw = Integer.MIN_VALUE;
    private static volatile long lastMotionAt, stoppedSince = -1;
    /** Ferma da almeno 2 minuti di fila (non un semaforo): solo così si forza un aggiornamento. */
    private static final long STOPPED_FOR_MS = 2 * 60_000L;

    /**
     * Auto ferma da almeno 2 minuti secondo letture recenti della velocità (servizio veicolo e, se c'è, CarService)?
     * null se la velocità del servizio veicolo non si legge: in quel caso l'aggiornamento non si forza mai.
     */
    public static Boolean surelyStopped() {
        float a = lastSpeedRaw;
        long now = android.os.SystemClock.elapsedRealtime();
        boolean fresh = now - lastMotionAt < 15_000;
        if (!fresh || Float.isNaN(a)) return null;
        float b = speedKmh();
        if (!Float.isNaN(b) && b >= 1f) return false;
        long since = stoppedSince;
        return since >= 0 && now - since >= STOPPED_FOR_MS;
    }

    public static String motionDescription() {
        return "velocità " + (Float.isNaN(lastSpeedRaw) ? "?" : String.valueOf(lastSpeedRaw)) + " · CarService "
                + (Float.isNaN(speedKmh()) ? "?" : String.format(java.util.Locale.US, "%.1f km/h", speedKmh()))
                + " · marcia " + (lastGearRaw == Integer.MIN_VALUE ? "?" : String.valueOf(lastGearRaw))
                + " · ferma da " + (stoppedSince < 0 ? "—" : ((android.os.SystemClock.elapsedRealtime() - stoppedSince) / 1000) + " s");
    }

    // ---- 1.0.2: limite e ricarica programmata ------------------------------------------------------
    private boolean limitEverSupported, reserveEverSupported;
    private int reserveOkReads;

    private void readReserve(IBinder c, State s, long now) {
        try {
            int ctl = Rpc.callInt(c, CHG, CHG_GET_RESERVE);
            int sh = Rpc.callInt(c, CHG, CHG_GET_RES_START_H), sm = Rpc.callInt(c, CHG, CHG_GET_RES_START_M);
            int eh = Rpc.callInt(c, CHG, CHG_GET_RES_STOP_H), em = Rpc.callInt(c, CHG, CHG_GET_RES_STOP_M);
            s.reserve = held(CHG, CHG_GET_RESERVE, ctl >= 0 && ctl <= 3 ? ctl : -1, now);
            s.reserveStartH = held(CHG, CHG_GET_RES_START_H, sh >= 0 && sh <= 23 ? sh : -1, now);
            s.reserveStartM = held(CHG, CHG_GET_RES_START_M, sm >= 0 && sm <= 59 ? sm : -1, now);
            s.reserveStopH = held(CHG, CHG_GET_RES_STOP_H, eh >= 0 && eh <= 23 ? eh : -1, now);
            s.reserveStopM = held(CHG, CHG_GET_RES_STOP_M, em >= 0 && em <= 59 ? em : -1, now);
            // supportata: stato e orari letti con valori validi (sulle auto senza la funzione arrivano -1 o valori fuori scala)
            boolean ranges = s.reserve >= 0 && s.reserveStartH >= 0 && s.reserveStartM >= 0 && s.reserveStopH >= 0 && s.reserveStopM >= 0;
            boolean real = s.reserve >= 1 || s.reserveStartH + s.reserveStartM + s.reserveStopH + s.reserveStopM > 0;
            reserveOkReads = ranges && real ? reserveOkReads + 1 : 0;
            if (reserveOkReads >= 2) reserveEverSupported = true;
            s.reserveSupported = reserveEverSupported;
            Diag.put("ricarica.programmata", "stato " + ctl + " · inizio " + sh + ":" + sm + " · fine " + eh + ":" + em
                    + " · supportata " + (s.reserveSupported ? "sì" : "no"));
        } catch (Exception e) {
            Diag.put("ricarica.programmata", "non leggibile: " + e.getClass().getSimpleName());
        }
    }

    /** Ricarica programmata accesa/spenta, come l'interruttore dell'app Energia (1 accende, 2 spegne). */
    public void setReserve(boolean on) {
        chargeCommand(CHG_GET_RESERVE, on ? RESERVE_ON : RESERVE_OFF, CHG_SET_RESERVE, on ? RESERVE_ON : RESERVE_OFF,
                "ricarica.programmata → " + (on ? "attiva" : "spenta"));
    }

    /** Orario di inizio (start = true) o di fine della ricarica programmata. */
    public void setReserveTime(boolean start, int hour, int minute) {
        if (bg == null || hour < 0 || hour > 23 || minute < 0 || minute > 59) return;
        int gh = start ? CHG_GET_RES_START_H : CHG_GET_RES_STOP_H, gm = start ? CHG_GET_RES_START_M : CHG_GET_RES_STOP_M;
        int shc = start ? CHG_SET_RES_START_H : CHG_SET_RES_STOP_H, smc = start ? CHG_SET_RES_START_M : CHG_SET_RES_STOP_M;
        hold(CHG, gh, hour);
        hold(CHG, gm, minute);
        bg.post(() -> {
            try {
                IBinder c = sub("vehiclecharging");
                if (c == null) throw new RemoteException("servizio ricarica non collegato");
                Rpc.call(c, CHG, shc, p -> p.writeInt(hour));
                Rpc.call(c, CHG, smc, p -> p.writeInt(minute));
                Diag.put("ricarica.ultimoComando", "ricarica.programmata " + (start ? "inizio" : "fine") + " → "
                        + String.format(java.util.Locale.US, "%02d:%02d", hour, minute) + " · inviato");
            } catch (Exception e) {
                Diag.error("ricarica.programmata", e.toString());
            }
            poll();
        });
    }

    /** Temperatura interna leggibile? true / false, null finché non si sa (CarService non ancora pronto). */
    public static Boolean insideAvailable() {
        CarProps p = shared;
        if (p == null) return null;
        Boolean a = p.available(CarProps.HVAC_TEMPERATURE_CURRENT), b = p.available(CarProps.HVAC_AMBIENT_TEMPERATURE);
        if (Boolean.TRUE.equals(a) || Boolean.TRUE.equals(b)) return true;
        if (Boolean.FALSE.equals(a) && Boolean.FALSE.equals(b)) return false;
        return null;
    }

    private static boolean valid(float t) {
        return !Float.isNaN(t) && t > -40 && t < 80 && t != 0f;
    }

    // ---- pulsanti a commutazione (A/C, AUTO, sbrinamento, fendinebbia) ------------------------

    private int frontFogConfig = Integer.MIN_VALUE;
    private int ldwsConfig = Integer.MIN_VALUE, onePedalConfig = Integer.MIN_VALUE;

    /** LKA e OPD: configurazione letta una volta, stato a ogni giro. Senza configurazione valida il pulsante non c'è. */
    private void readAssist(IBinder st, State s, long now) throws Exception {
        if (ldwsConfig == Integer.MIN_VALUE || onePedalConfig == Integer.MIN_VALUE) {
            IBinder cnd = sub("vehiclecondition");
            if (cnd == null) return;
            int l = Rpc.callInt(cnd, COND, COND_LDWS_CONFIG), o = Rpc.callInt(cnd, COND, COND_ONE_PEDAL_CONFIG);
            ldwsConfig = l == -1 ? 4 : l;
            onePedalConfig = o == -1 ? 1 : o;
            Diag.put("assistenza.config", "LDWS " + l + ", One Pedal " + o);
        }
        if (ldwsConfig != 1) {
            int mode = Rpc.callInt(st, SET, SET_GET_LKA);
            s.lkaMode = mode;
            int on = mode == 1 ? 0 : mode >= 2 && mode <= 5 ? 1 : -1;
            s.lka = held(SET, SET_GET_LKA, on, now);
        }
        if (onePedalConfig == 0) {
            int v = Rpc.callInt(st, SET, SET_GET_OPD);
            s.opd = held(SET, SET_GET_OPD, v == 1 ? 1 : v == 0 ? 0 : -1, now);
            s.opdInhibit = Rpc.callInt(st, SET, SET_GET_OPD_INHIBIT);
        }
        try {
            int at = Rpc.callInt(st, SET, SET_GET_ACC_TJA);
            s.accTja = held(SET, SET_GET_ACC_TJA, at == 1 || at == 2 || at == 4 ? at : -1, now);
            int bp = Rpc.callInt(st, SET, SET_GET_PEDAL);
            s.pedal = held(SET, SET_GET_PEDAL, bp >= 0 && bp <= 2 ? bp : -1, now);
            // 1.2.0 (punto 10): modalità, recupero e voci Custom (valori fuori scala = non disponibile)
            int dm = Rpc.callInt(st, SET, SET_GET_DRIVE_MODE);
            s.driveMode = held(SET, SET_GET_DRIVE_MODE, driveValid(DRV_MODE, dm) ? dm : -1, now);
            int rg = Rpc.callInt(st, SET, SET_GET_REGEN);
            s.regen = held(SET, SET_GET_REGEN, driveValid(DRV_REGEN, rg) ? rg : -1, now);
            int rd = Rpc.callInt(st, SET, SET_GET_REGEN_DISABLE);
            s.regenLocked = rd != 0;
            int rs = Rpc.callInt(st, SET, SET_GET_REGEN_SWITCH);
            s.regenSwitch = rs == 0 || rs == 1 ? rs : -1;
            int pw = Rpc.callInt(st, SET, SET_GET_POWERTRAIN), sg = Rpc.callInt(st, SET, SET_GET_STEERING);
            s.powertrain = held(SET, SET_GET_POWERTRAIN, driveValid(DRV_POWER, pw) ? pw : -1, now);
            s.steering = held(SET, SET_GET_STEERING, driveValid(DRV_STEER, sg) ? sg : -1, now);
            Diag.put("assistenza.guida", "ACC/TJA " + at + ", pedale " + bp);
            Diag.put("guida.stato", "modalità " + dm + " · recupero " + rg + " (bloccato " + rd + ", frenata rigenerativa " + rs
                    + ") · potenza " + pw + " · sterzo " + sg + " · pedale " + bp);
        } catch (Exception e) {
            Diag.put("assistenza.guida", "non leggibile: " + e);
        }
        // 2.0.2 (punto 6): abbaglianti automatici e cartelli (3 o valori fuori scala = non disponibile: tasto nascosto)
        String ab = readSwitch(st, SET_GET_AUTO_BEAM), sg = readSwitch(st, SET_GET_SIGNS);
        s.autoBeam = held(SET, SET_GET_AUTO_BEAM, switchValue(ab), now);
        s.signs = held(SET, SET_GET_SIGNS, switchValue(sg), now);
        Diag.putQuiet("assistenza.luciCartelli", "abbaglianti automatici " + ab + " · cartelli " + sg);
        Diag.put("assistenza.stato", "LKA " + s.lka + " (modo " + s.lkaMode + "), OPD " + s.opd + " (blocco " + s.opdInhibit + ")");
    }

    /** Valore grezzo di un interruttore 0/1 come testo (o «errore …»): una lettura che non va non blocca l'altra. */
    private static String readSwitch(IBinder st, int code) {
        try {
            return String.valueOf(Rpc.callInt(st, SET, code));
        } catch (Exception e) {
            return "errore " + e.getClass().getSimpleName();
        }
    }

    /** 1 o 0; qualsiasi altro valore (3 = non disponibile, errore) = -1, tasto nascosto. */
    private static int switchValue(String raw) {
        return "1".equals(raw) ? 1 : "0".equals(raw) ? 0 : -1;
    }

    private volatile boolean beamBusy, signsBusy;

    /** 2.0.2 (punto 6): abbaglianti automatici acceso/spento, come l'interruttore dell'app originale. */
    public void toggleAutoBeam() {
        if (beamBusy) return;
        beamBusy = true;
        toggleSimple("abbaglianti automatici", SET_GET_AUTO_BEAM, SET_SET_AUTO_BEAM, last.autoBeam, () -> beamBusy = false);
    }

    /** 2.0.2 (punto 6): riconoscimento dei cartelli acceso/spento, come l'interruttore dell'app originale. */
    public void toggleSigns() {
        if (signsBusy) return;
        signsBusy = true;
        toggleSimple("riconoscimento cartelli", SET_GET_SIGNS, SET_SET_SIGNS, last.signs, () -> signsBusy = false);
    }

    /**
     * Interruttore 0/1 del servizio vehiclesetting con le regole dei comandi di assistenza: valore riletto subito prima
     * (mai con «non disponibile»), un tocco = un comando, rilettura dopo 1 s; se non è cambiato il tasto torna com'era.
     * Riga assistenza.comando con prima, comando, dopo, velocità ed esito. Nessuna finestra «Invio».
     */
    private void toggleSimple(String name, int getCode, int setCode, int shown, Runnable done) {
        int cur = predicted(SET, getCode, shown);
        if (bg == null || (cur != 0 && cur != 1)) {
            done.run();
            return;
        }
        hold(SET, getCode, 1 - cur);
        bg.post(() -> {
            try {
                IBinder st = sub("vehiclesetting");
                if (st == null) throw new RemoteException("servizio vehiclesetting assente");
                int before = Rpc.callInt(st, SET, getCode);
                if (before != 0 && before != 1) {
                    unhold(SET, getCode);
                    done.run();
                    Diag.put("assistenza.comando", name + " · prima " + before + " (non disponibile) · nessun comando · " + speedTxt());
                    poll();
                    return;
                }
                final int v = before == 0 ? 1 : 0;
                hold(SET, getCode, v);   // stato previsto dal valore riletto, non da quello mostrato
                Rpc.call(st, SET, setCode, p -> p.writeInt(v));
                final String head = name + " · prima " + (before == 1 ? "acceso" : "spento") + " · comando " + setCode + " = " + v + " · " + speedTxt();
                bg.postDelayed(() -> {
                    String after;
                    try {
                        int a = Rpc.callInt(st, SET, getCode);
                        boolean ok = a == v;
                        if (!ok) unhold(SET, getCode);
                        after = "dopo " + (a == 1 ? "acceso" : a == 0 ? "spento" : "non disponibile (" + a + ")")
                                + (ok ? " · ok" : " · NON cambiato: tasto rimesso com'era");
                    } catch (Exception e) {
                        unhold(SET, getCode);
                        after = "rilettura non riuscita: " + e.getClass().getSimpleName();
                    }
                    Diag.put("assistenza.comando", head + " · " + after);
                    done.run();
                    poll();
                }, ASSIST_REREAD_MS);
            } catch (Exception e) {
                unhold(SET, getCode);
                done.run();
                Diag.put("assistenza.comando", name + " · errore " + e.getClass().getSimpleName() + " · " + speedTxt());
                poll();
            }
        });
    }

    // LKA acceso/spento: per riaccenderlo si usa l'ultima modalità che l'auto ricorda (LDW, LDP o ELK), come l'originale.
    // 1.0.8 (punto 8): LKA e One Pedal si cambiano anche in marcia, come nell'app originale (UNICA eccezione alla regola
    // "niente comandi in marcia"). Un tocco = un comando: finché non arriva la rilettura i tocchi si ignorano.
    // Valore riletto subito prima del comando (mai con -1/non disponibile) e di nuovo dopo 1 s: se non è cambiato il
    // pulsante torna com'era. Log assistenza.comando: quale, prima, comando, dopo, velocità, esito.
    private static final long ASSIST_REREAD_MS = 1000;
    private volatile boolean lkaBusy, opdBusy;

    private static int lkaOn(int mode) {
        return mode == 1 ? 0 : mode >= 2 && mode <= 5 ? 1 : -1;
    }

    private static String speedTxt() {
        float v = speedKmh();
        return Float.isNaN(v) ? "velocità non letta" : String.format(java.util.Locale.US, "%.0f km/h", Math.abs(v));
    }

    private void unhold(String service, int getCode) {
        holds.remove(service, getCode);
    }

    public void toggleLka() {
        if (bg == null || lkaBusy) return;
        int cur = predicted(SET, SET_GET_LKA, last.lka);
        if (cur < 0) return;
        lkaBusy = true;
        hold(SET, SET_GET_LKA, cur == 0 ? 1 : 0);
        bg.post(() -> {
            try {
                IBinder st = sub("vehiclesetting");
                if (st == null) throw new RemoteException("servizio vehiclesetting assente");
                int modeBefore = Rpc.callInt(st, SET, SET_GET_LKA);
                int before = lkaOn(modeBefore);
                if (before < 0) {
                    unhold(SET, SET_GET_LKA);
                    lkaBusy = false;
                    Diag.put("assistenza.comando", "LKA · prima " + modeBefore + " (non disponibile) · nessun comando · " + speedTxt());
                    poll();
                    return;
                }
                boolean turnOn = before == 0;
                int value = 1;
                if (turnOn) {
                    int lastMode = Rpc.callInt(st, SET, SET_GET_LAST_LKA);
                    value = lastMode == 2 || lastMode == 3 || lastMode == 5 ? lastMode : 2;
                }
                final int v = value;
                Rpc.call(st, SET, SET_SET_LKA, p -> p.writeInt(v));
                final String head = "LKA · prima " + (before == 1 ? "acceso" : "spento") + " (modo " + modeBefore + ") · comando setLka " + v
                        + " · " + speedTxt();
                bg.postDelayed(() -> {
                    String after;
                    try {
                        int modeAfter = Rpc.callInt(st, SET, SET_GET_LKA);
                        boolean ok = lkaOn(modeAfter) == (turnOn ? 1 : 0);
                        if (!ok) unhold(SET, SET_GET_LKA);
                        after = "dopo " + (lkaOn(modeAfter) == 1 ? "acceso" : lkaOn(modeAfter) == 0 ? "spento" : "non disponibile")
                                + " (modo " + modeAfter + ") · guasto " + Rpc.callInt(st, SET, SET_GET_LKA_FAILURE)
                                + (ok ? " · ok" : " · NON cambiato: pulsante rimesso com'era");
                    } catch (Exception e) {
                        unhold(SET, SET_GET_LKA);
                        after = "rilettura non riuscita: " + e.getClass().getSimpleName();
                    }
                    Diag.put("assistenza.comando", head + " · " + after);
                    lkaBusy = false;
                    poll();
                }, ASSIST_REREAD_MS);
            } catch (Exception e) {
                unhold(SET, SET_GET_LKA);
                lkaBusy = false;
                Diag.error("assistenza.lka", e.toString());
                poll();
            }
        });
    }

    // ---- assistente di guida e pedale (0.9.5 / 0.3.8 / 0.2.5) -------------------------------------

    /** Velocità in km/h dal CarService (NaN se non leggibile). */
    public static float speedKmh() {
        CarProps p = shared;
        if (p == null) return Float.NaN;
        float v = p.getFloat(CarProps.PERF_VEHICLE_SPEED);   // m/s; NaN se l'auto non concede CAR_SPEED (letta una volta sola)
        return Float.isNaN(v) ? Float.NaN : Math.abs(v) * 3.6f;
    }

    /** Si cambiano solo ad auto ferma (sopra 3 km/h no): sono impostazioni della guida. */
    public static boolean stopped() {
        float v = speedKmh();
        return Float.isNaN(v) || v < 3f;
    }

    /** 1.4.3 (punto 6): esiti del cambio ACC/TJA. */
    public static final int ACC_OK = 0, ACC_REVERSE = 1, ACC_UNAVAILABLE = 2, ACC_BUSY = 3;
    public static final int GEAR_R = 2;
    private volatile boolean accBusy;
    /** Per le prove: marcia finta (null = vera). */
    static volatile java.util.function.IntSupplier testGear;

    static String accText(int v) {
        return v == 1 ? "ACC" : v == 2 ? "TJA" : v == 4 ? "spento" : "non disponibile (" + v + ")";
    }

    /** 1.4.3: la leva è in R (avviso della marcia o lettura); nel dubbio no. */
    boolean inReverse() {
        java.util.function.IntSupplier t = testGear;
        if (t != null) return t.getAsInt() == GEAR_R;
        return Front.reverse() || last.gearRaw == GEAR_R;
    }

    /**
     * Assistente di guida: Spento → ACC → TJA → Spento, come le impostazioni dell'auto.
     * 1.4.3 (punto 6, issue #70, decisione di Ernesto): anche in marcia, come LKA, One Pedal, modalità e recupero. Si
     * cambia solo la modalità (niente velocità né distanza del cruise). Mai in R: la marcia si ricontrolla subito prima
     * del comando. Valore riletto dopo: se l'auto non lo accetta il pulsante mostra il valore vero e si scrive una riga.
     */
    public int cycleAccTja() {
        if (inReverse()) {
            Diag.put("assistenza.accTja", "rifiutato: leva in R · " + speedTxt());
            return ACC_REVERSE;
        }
        if (bg == null || accBusy) return ACC_BUSY;
        int cur = predicted(SET, SET_GET_ACC_TJA, last.accTja);
        if (cur < 0) return ACC_UNAVAILABLE;
        int guess = cur == 4 ? 1 : cur == 1 ? 2 : 4;
        accBusy = true;
        hold(SET, SET_GET_ACC_TJA, guess);
        boolean posted = bg.post(() -> {
            try {
                IBinder b = sub("vehiclesetting");
                if (b == null) throw new RemoteException("servizio vehiclesetting assente");
                int before = Rpc.callInt(b, SET, SET_GET_ACC_TJA);
                if (before != 1 && before != 2 && before != 4) {
                    unhold(SET, SET_GET_ACC_TJA);
                    Diag.put("assistenza.accTja", accText(before) + " · nessun comando · " + speedTxt());
                    accBusy = false;
                    poll();
                    return;
                }
                // condizioni ricontrollate subito prima del comando, con la marcia letta adesso: nel dubbio no
                String no = accBlocked();
                if (no != null) {
                    unhold(SET, SET_GET_ACC_TJA);
                    Diag.put("assistenza.accTja", "rifiutato: " + no + " · " + speedTxt());
                    accBusy = false;
                    poll();
                    return;
                }
                int next = before == 4 ? 1 : before == 1 ? 2 : 4;
                hold(SET, SET_GET_ACC_TJA, next);
                String where = stopped() ? "da fermo" : "in marcia " + speedTxt();
                Rpc.call(b, SET, SET_SET_ACC_TJA, p -> p.writeInt(next));
                bg.postDelayed(() -> {
                    String after;
                    try {
                        int a = Rpc.callInt(b, SET, SET_GET_ACC_TJA);
                        boolean ok = a == next;
                        if (!ok) unhold(SET, SET_GET_ACC_TJA);   // il pulsante mostra il valore vero
                        after = accText(a) + (ok ? "" : " (NON accettato dall'auto: pulsante rimesso al valore vero)");
                    } catch (Exception e) {
                        unhold(SET, SET_GET_ACC_TJA);
                        after = "rilettura non riuscita: " + e.getClass().getSimpleName();
                    }
                    Diag.put("assistenza.accTja", accText(before) + " → " + after + " · " + where);
                    accBusy = false;
                    poll();
                }, ASSIST_REREAD_MS);
            } catch (Exception e) {
                unhold(SET, SET_GET_ACC_TJA);
                accBusy = false;
                Diag.error("assistenza.accTja", e.toString());
                poll();
            }
        });
        if (!posted) {   // thread di lavoro chiuso: il pulsante non resta bloccato
            accBusy = false;
            unhold(SET, SET_GET_ACC_TJA);
            return ACC_BUSY;
        }
        return ACC_OK;
    }

    /**
     * 1.4.3 (punto 6): motivo per cui ACC/TJA non si cambia adesso (null = si può). Marcia letta dal servizio adesso:
     * in R mai; marcia non leggibile solo da fermi (nel dubbio no).
     */
    String accBlocked() {
        java.util.function.IntSupplier t = testGear;
        int g = t != null ? t.getAsInt() : gearNow();
        if (g == GEAR_R || Front.reverse()) return "leva in R";
        float v = speedKmh();
        boolean still = !Float.isNaN(v) && v < 3f;   // velocità non letta: non si sa se è ferma (nel dubbio no)
        // 1.4.4 (dalla SWI133 0.6.3): marcia valida solo 1 P, 2 R, 3 N, 4 D; un codice fuori da questi conta come non leggibile
        if (!RetroLogic.validGear(g) && !still) return "marcia non leggibile e auto non ferma";
        return null;
    }

    // ---- 1.2.0 (punto 10): modalità di guida, recupero, voci Custom -------------------------------

    public static final int DRV_MODE = 0, DRV_REGEN = 1, DRV_POWER = 2, DRV_STEER = 3, DRV_PEDAL = 4;
    private static final int[] DRV_GET = {SET_GET_DRIVE_MODE, SET_GET_REGEN, SET_GET_POWERTRAIN, SET_GET_STEERING, SET_GET_PEDAL};
    private static final int[] DRV_SET = {SET_SET_DRIVE_MODE, SET_SET_REGEN, SET_SET_POWERTRAIN, SET_SET_STEERING, SET_SET_PEDAL};
    private static final String[] DRV_LOG = {"guida.modalita", "guida.recupero", "guida.custom", "guida.custom", "guida.custom"};
    private static final String[] DRV_NAME = {"modalità", "recupero", "potenza (Custom)", "sterzo (Custom)", "pedale del freno (Custom)"};
    private static final String[] DRV_METHOD = {"setDriveMode", "setRegenerativeLevel", "setElectricPowertrainLevel", "setSteeringLevel",
            "setBrakePedalLevel"};
    /** Valori validi per ogni voce, nell'ordine in cui si mostrano. */
    public static final int[][] DRV_VALUES = {{2, 3, 4, 6, 7}, {0, 1, 2, 3}, {1, 2, 3}, {1, 2, 3}, {1, 0, 2}};
    /** Esiti di setDrive. */
    public static final int DRV_OK = 0, DRV_REFUSED = 1, DRV_NOT_STOPPED = 2, DRV_LOCKED = 3, DRV_UNAVAILABLE = 4, DRV_SAME = 5,
            DRV_NOT_CUSTOM = 6;
    private static final long DRIVE_REREAD_MS = 1000;
    private final java.util.concurrent.ExecutorService driveExec = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mg4-guida");
        t.setDaemon(true);
        return t;
    });

    public static boolean driveValid(int kind, int v) {
        for (int x : DRV_VALUES[kind]) if (x == v) return true;
        return false;
    }

    /** Esito di un comando di guida (sul thread principale): valore riletto e DRV_*. */
    public interface DriveDone {
        void done(int value, int result);
    }

    /**
     * 1.2.0 (punto 10): un comando di guida dal pulsante (esito sul thread principale). Vedi setDriveSync.
     */
    public void setDrive(int kind, int value, String why, DriveDone done) {
        hold(SET, DRV_GET[kind], value);
        driveExec.execute(() -> {
            int[] r = setDriveSync(kind, value, why);
            if (r[1] != DRV_OK) unhold(SET, DRV_GET[kind]);
            pollSoon();
            if (done != null) main.post(() -> done.done(r[0], r[1]));
        });
    }

    /**
     * 1.2.0 (punto 10): comando di guida con le regole del launcher, da un thread di lavoro (aspetta la rilettura):
     * <ul>
     * <li>valore attuale riletto subito prima: se non è valido non si manda niente; se è già quello, niente comando;</li>
     * <li>modalità e recupero anche in marcia, come l'app originale e il tasto ★ di serie (decisione di Ernesto del
     * 04/12); le voci Custom solo ad auto ferma e solo con la modalità Custom;</li>
     * <li>recupero solo se l'auto non lo blocca (getRegenerativeLevelDisable = 0, come l'app originale);</li>
     * <li>rilettura dopo 1 s: se non è cambiato, l'esito è "non accettato".</li>
     * </ul>
     * Ritorna {valore riletto, DRV_*}. Log guida.modalita / guida.recupero / guida.custom: prima, comando, dopo.
     */
    public int[] setDriveSync(int kind, int value, String why) {
        String head = DRV_NAME[kind] + " · " + why;
        int before = Integer.MIN_VALUE, after = Integer.MIN_VALUE, res;
        String note;
        try {
            IBinder st = sub("vehiclesetting");
            if (st == null) throw new RemoteException("servizio vehiclesetting assente");
            before = Rpc.callInt(st, SET, DRV_GET[kind]);
            float sp = Float.NaN;
            if (kind >= DRV_POWER) {   // voci Custom: velocità riletta dal servizio dell'auto, come il riscaldamento
                IBinder cnd = sub("vehiclecondition");
                if (cnd != null) sp = Math.abs(Rpc.callFloat(cnd, COND, COND_SPEED));
            }
            if (!driveValid(kind, before) || !driveValid(kind, value)) {
                res = DRV_UNAVAILABLE;
                note = "valore non valido: nessun comando";
            } else if (before == value) {
                res = DRV_SAME;
                after = before;
                note = "già così: nessun comando";
            } else if (kind == DRV_REGEN && Rpc.callInt(st, SET, SET_GET_REGEN_DISABLE) != 0) {
                res = DRV_LOCKED;
                note = "recupero bloccato dall'auto: nessun comando";
            } else if (kind >= DRV_POWER && Rpc.callInt(st, SET, SET_GET_DRIVE_MODE) != 7) {
                res = DRV_NOT_CUSTOM;
                note = "modalità non Custom: nessun comando";
            } else if (kind >= DRV_POWER && (Float.isNaN(sp) || sp >= 3f)) {
                res = DRV_NOT_STOPPED;
                note = "auto non ferma: nessun comando";
            } else {
                Rpc.call(st, SET, DRV_SET[kind], p -> p.writeInt(value));
                try {
                    Thread.sleep(DRIVE_REREAD_MS);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
                after = Rpc.callInt(st, SET, DRV_GET[kind]);
                res = after == value ? DRV_OK : DRV_REFUSED;
                note = "comando " + DRV_METHOD[kind] + "(" + value + ") · " + (kind >= DRV_POWER
                        ? String.format(java.util.Locale.US, "%.0f km/h", sp) : speedTxt()) + " · "
                        + (res == DRV_OK ? "ok" : "NON accettato dall'auto");
            }
        } catch (Exception e) {
            res = DRV_UNAVAILABLE;
            note = "errore " + e.getClass().getSimpleName();
        }
        Diag.put(DRV_LOG[kind], head + " · prima " + (before == Integer.MIN_VALUE ? "non letto" : before) + " · voluto " + value
                + " · " + note + " · dopo " + (after == Integer.MIN_VALUE ? "—" : after));
        return new int[]{after == Integer.MIN_VALUE ? before : after, res};
    }

    // ---- 1.2.0 (punto 11): comandi sincroni per i profili di guida ----------------------------------

    /** Voci dei profili oltre a DRV_*: assistenza e comfort. */
    public static final int PRF_LKA = 10, PRF_OPD = 11, PRF_ACC = 12, PRF_HEAT = 13, PRF_TEMP = 14;
    /** 2.0.2 (punto 6): abbaglianti automatici e riconoscimento cartelli (1 acceso, 0 spento). */
    public static final int PRF_BEAM = 15, PRF_SIGNS = 16;

    /** Nuova lettura sul thread del servizio (poll non va chiamato da altri thread). */
    private void pollSoon() {
        Handler h = bg;
        if (h != null) h.post(this::poll);
    }

    /** Velocità letta dal servizio dell'auto (km/h, NaN se non leggibile). Da un thread di lavoro. */
    public float speedNow() {
        try {
            IBinder cnd = sub("vehiclecondition");
            return cnd == null ? Float.NaN : Math.abs(Rpc.callFloat(cnd, COND, COND_SPEED));
        } catch (Exception e) {
            return Float.NaN;
        }
    }

    /** Marcia letta dal servizio dell'auto (1 P, 2 R, 3 N, 4 D; MIN_VALUE non leggibile). Da un thread di lavoro. */
    public int gearNow() {
        try {
            IBinder cnd = sub("vehiclecondition");
            return cnd == null ? Integer.MIN_VALUE : Rpc.callInt(cnd, COND, COND_GEAR);
        } catch (Exception e) {
            return Integer.MIN_VALUE;
        }
    }

    /**
     * Un comando di assistenza o comfort per i profili, da un thread di lavoro: valore riletto prima (se non valido o già
     * quello, niente comando), comando, rilettura dopo 1 s (2 s per batteria e temperatura). Ritorna {prima, dopo, esito
     * DRV_*}. Valori: LKA/OPD 1 acceso, 0 spento; ACC 1 ACC, 2 TJA, 4 spento; riscaldamento 1 acceso, 0 spento;
     * temperatura 17..33. Il controllo di velocità e marcia lo fa chi chiama (DriveProfiles), subito prima.
     */
    public int[] setProfileItemSync(int item, int want) {
        int before = Integer.MIN_VALUE, after = Integer.MIN_VALUE, res = DRV_UNAVAILABLE;
        try {
            switch (item) {
                case PRF_LKA: {
                    IBinder st = sub("vehiclesetting");
                    if (st == null) break;
                    int mode = Rpc.callInt(st, SET, SET_GET_LKA);
                    before = lkaOn(mode);
                    if (before < 0 || (want != 0 && want != 1)) break;
                    if (before == want) { after = before; res = DRV_SAME; break; }
                    int v = 1;
                    if (want == 1) {
                        int lastMode = Rpc.callInt(st, SET, SET_GET_LAST_LKA);
                        v = lastMode == 2 || lastMode == 3 || lastMode == 5 ? lastMode : 2;
                    }
                    final int fv = v;
                    Rpc.call(st, SET, SET_SET_LKA, p -> p.writeInt(fv));
                    Thread.sleep(ASSIST_REREAD_MS);
                    after = lkaOn(Rpc.callInt(st, SET, SET_GET_LKA));
                    break;
                }
                case PRF_OPD: {
                    IBinder st = sub("vehiclesetting");
                    if (st == null || onePedalConfig != 0) break;
                    before = Rpc.callInt(st, SET, SET_GET_OPD);
                    if ((before != 0 && before != 1) || (want != 0 && want != 1)) break;
                    if (before == want) { after = before; res = DRV_SAME; break; }
                    Rpc.call(st, SET, SET_SET_OPD, p -> p.writeInt(want));
                    Thread.sleep(ASSIST_REREAD_MS);
                    after = Rpc.callInt(st, SET, SET_GET_OPD);
                    break;
                }
                case PRF_BEAM:
                case PRF_SIGNS: {
                    // 2.0.2 (punto 6): interruttori 0/1; 3 o altri valori = non disponibile, nessun comando
                    IBinder st = sub("vehiclesetting");
                    if (st == null) break;
                    int g = item == PRF_BEAM ? SET_GET_AUTO_BEAM : SET_GET_SIGNS, sc = item == PRF_BEAM ? SET_SET_AUTO_BEAM : SET_SET_SIGNS;
                    before = Rpc.callInt(st, SET, g);
                    if ((before != 0 && before != 1) || (want != 0 && want != 1)) break;
                    if (before == want) { after = before; res = DRV_SAME; break; }
                    Rpc.call(st, SET, sc, p -> p.writeInt(want));
                    Thread.sleep(ASSIST_REREAD_MS);
                    after = Rpc.callInt(st, SET, g);
                    break;
                }
                case PRF_ACC: {
                    IBinder st = sub("vehiclesetting");
                    if (st == null) break;
                    if (accBlocked() != null) break;   // 1.4.3: mai in R, ricontrollato subito prima del comando
                    before = Rpc.callInt(st, SET, SET_GET_ACC_TJA);
                    if ((before != 1 && before != 2 && before != 4) || (want != 1 && want != 2 && want != 4)) break;
                    if (before == want) { after = before; res = DRV_SAME; break; }
                    Rpc.call(st, SET, SET_SET_ACC_TJA, p -> p.writeInt(want));
                    Thread.sleep(ASSIST_REREAD_MS);
                    after = Rpc.callInt(st, SET, SET_GET_ACC_TJA);
                    break;
                }
                case PRF_HEAT: {
                    IBinder c = sub("vehiclecharging");
                    if (c == null) break;
                    int raw = Rpc.callInt(c, CHG, CHG_GET_BATTERY_HEAT);
                    if (!heatValid(raw) || (want != 0 && want != 1)) break;
                    before = heatOn(raw) ? 1 : 0;
                    if (before == want) { after = before; res = DRV_SAME; break; }
                    Rpc.call(c, CHG, CHG_SET_BATTERY_HEAT, p -> p.writeInt(want == 1 ? 1 : 2));
                    Thread.sleep(2000);
                    int a = Rpc.callInt(c, CHG, CHG_GET_BATTERY_HEAT);
                    after = heatValid(a) ? (heatOn(a) ? 1 : 0) : Integer.MIN_VALUE;
                    break;
                }
                case PRF_TEMP: {
                    IBinder a = sub("aircondition");
                    if (a == null) break;
                    before = Rpc.callInt(a, AC, AC_GET_DRV_TEMP);
                    if (before < TEMP_MIN || before > TEMP_MAX || want < TEMP_MIN || want > TEMP_MAX) break;
                    if (before == want) { after = before; res = DRV_SAME; break; }
                    Rpc.call(a, AC, AC_SET_DRV_TEMP, p -> p.writeInt(want));
                    Thread.sleep(2000);
                    after = Rpc.callInt(a, AC, AC_GET_DRV_TEMP);
                    break;
                }
                default:
                    break;
            }
            if (res == DRV_UNAVAILABLE && after != Integer.MIN_VALUE) res = after == want ? DRV_OK : DRV_REFUSED;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            res = DRV_UNAVAILABLE;
        }
        pollSoon();
        return new int[]{before, after, res};
    }

    /** One Pedal Drive acceso/spento. Se l'auto lo blocca (in carica, condizioni…) lo stato letto resta com'era. */
    public void toggleOpd() {
        if (bg == null || opdBusy) return;
        int cur = predicted(SET, SET_GET_OPD, last.opd);
        if (cur < 0) return;
        opdBusy = true;
        hold(SET, SET_GET_OPD, cur == 1 ? 0 : 1);
        bg.post(() -> {
            try {
                IBinder st = sub("vehiclesetting");
                if (st == null) throw new RemoteException("servizio vehiclesetting assente");
                int before = Rpc.callInt(st, SET, SET_GET_OPD);
                if (before != 0 && before != 1) {
                    unhold(SET, SET_GET_OPD);
                    opdBusy = false;
                    Diag.put("assistenza.comando", "OPD · prima " + before + " (non disponibile) · nessun comando · " + speedTxt());
                    poll();
                    return;
                }
                int next = before == 1 ? 0 : 1;
                Rpc.call(st, SET, SET_SET_OPD, p -> p.writeInt(next));
                final String head = "OPD · prima " + (before == 1 ? "acceso" : "spento") + " · comando setOpd " + next + " · " + speedTxt();
                bg.postDelayed(() -> {
                    String after;
                    try {
                        int a = Rpc.callInt(st, SET, SET_GET_OPD);
                        boolean ok = a == next;
                        if (!ok) unhold(SET, SET_GET_OPD);
                        after = "dopo " + (a == 1 ? "acceso" : a == 0 ? "spento" : String.valueOf(a)) + " · blocco "
                                + Rpc.callInt(st, SET, SET_GET_OPD_INHIBIT) + (ok ? " · ok" : " · NON cambiato: pulsante rimesso com'era");
                    } catch (Exception e) {
                        unhold(SET, SET_GET_OPD);
                        after = "rilettura non riuscita: " + e.getClass().getSimpleName();
                    }
                    Diag.put("assistenza.comando", head + " · " + after);
                    opdBusy = false;
                    poll();
                }, ASSIST_REREAD_MS);
            } catch (Exception e) {
                unhold(SET, SET_GET_OPD);
                opdBusy = false;
                Diag.error("assistenza.opd", e.toString());
                poll();
            }
        });
    }

    // ---- 1.0.5: spegnimento della vettura -------------------------------------------------------

    /**
     * Riscaldamento intelligente della batteria = IVehicleChargingService getDrivingBatteryHeat (codice 37, proprietà
     * 0x2140f429 del BMS). Sola lettura, da un thread di lavoro; MIN_VALUE = non leggibile.
     * <p>
     * 1.1.0 (issue #51): il valore LETTO vale 0 = ACCESO, 1 = SPENTO, altri valori = non disponibile. Il comando
     * (setDrivingBatteryHeat, codice 38) invece vale 1 = accendi, 2 = spegni. Dal firmware R69:
     * VehicleConstant.DrivingBatteryHeatItem (GET_ON 0, GET_OFF 1, SET_ON 1, SET_OFF 2), la finestra di SystemUI
     * (BatteryHeatController: col freddo propone di accenderlo solo se il valore è 1) e la pagina Consumi di Impostazioni
     * veicolo (acceso se il valore è 0). Fino alla 1.0.9 il launcher mostrava 1 come "acceso": per questo nella issue #51
     * risultava acceso senza che nessuno l'avesse acceso, e "spegnerlo" non cambiava niente (era già spento). Stessa
     * regola di MG4 Energia, la cui prova dei comandi riesce su SWI68, SWI69 e SWI133.
     */
    public int batteryHeat() {
        try {
            IBinder c = sub("vehiclecharging");
            if (c == null) return Integer.MIN_VALUE;
            return Rpc.callInt(c, CHG, CHG_GET_BATTERY_HEAT);
        } catch (Exception e) {
            return Integer.MIN_VALUE;
        }
    }

    private static final int CHG_GET_BATTERY_HEAT = 37, CHG_SET_BATTERY_HEAT = 38;

    /** 1.1.0: valore letto valido: 0 acceso, 1 spento; ogni altro valore (anche 2, valore iniziale del servizio) = non disponibile. */
    public static boolean heatValid(int v) {
        return v == 0 || v == 1;
    }

    /** 1.1.0: acceso solo con il valore letto 0 (vedi batteryHeat()). */
    public static boolean heatOn(int v) {
        return v == 0;
    }

    /** Esito: comando inviato ma il valore riletto non è cambiato (l'auto non l'ha accettato). */
    public static final int HEAT_REFUSED = 2;
    /** Esito: altro (servizio assente, valore non valido, già così, errore). */
    public static final int HEAT_OTHER = 3;

    /** Esito del comando del riscaldamento: valore riletto (0 acceso, 1/2 spento, MIN_VALUE non letto), se è cambiato e perché no. */
    public interface HeatDone {
        void done(int value, boolean changed, int why);
    }

    private volatile boolean heatBusy;

    /**
     * 1.0.8 (punto 9, issue #37): "Riscaldamento intelligente della batteria", come l'app originale (Gestione ricarica e
     * finestra di SystemUI): setDrivingBatteryHeat (codice 38) 1 accende, 2 spegne. 1.1.0 (issue #51): il valore letto è
     * 0 acceso / 1 spento. 1.2.2 (decisione di Ernesto, issue #37): si cambia ANCHE IN MARCIA, come nell'app originale.
     * Stato riletto qui subito prima del comando (la velocità si legge solo per il log). Rilettura dopo 2 s: se non è
     * cambiato l'interruttore torna com'era e il messaggio lo dice. done sul thread principale. Il launcher non lo
     * accende mai da solo: solo quando lo chiede l'utente. Log ricarica.riscaldamento.
     */
    public void setBatteryHeat(boolean on, HeatDone done) {
        Handler main = new Handler(Looper.getMainLooper());
        if (bg == null || heatBusy) {
            main.post(() -> done.done(last.batteryHeat, false, HEAT_OTHER));
            return;
        }
        heatBusy = true;
        bg.post(() -> {
            int before = Integer.MIN_VALUE;
            float speed = Float.NaN;
            String res;
            int why = HEAT_OTHER;
            try {
                IBinder c = sub("vehiclecharging");
                if (c == null) throw new RemoteException("servizio veicolo assente");
                before = Rpc.callInt(c, CHG, CHG_GET_BATTERY_HEAT);
                try {   // 1.2.2: velocità solo per il log (il comando vale anche in marcia)
                    IBinder cnd = sub("vehiclecondition");
                    if (cnd != null) speed = Rpc.callFloat(cnd, COND, COND_SPEED);
                } catch (Exception ignored) {
                }
                if (!heatValid(before)) res = "valore non valido: nessun comando";
                else if (heatOn(before) == on) res = "già così: nessun comando";
                else {
                    final int cmd = on ? 1 : 2;
                    Rpc.call(c, CHG, CHG_SET_BATTERY_HEAT, p -> p.writeInt(cmd));
                    final int b = before;
                    final float sp = speed;
                    bg.postDelayed(() -> {
                        int after = Integer.MIN_VALUE;
                        try {
                            after = Rpc.callInt(c, CHG, CHG_GET_BATTERY_HEAT);
                        } catch (Exception ignored) {
                        }
                        boolean ok = heatValid(after) && heatOn(after) == on;
                        Diag.put("ricarica.riscaldamento", "prima " + b + " (" + (heatOn(b) ? "acceso" : "spento") + ") · metodo "
                                + "IVehicleChargingService.setDrivingBatteryHeat (codice 38) valore " + cmd + " (" + (on ? "accendi" : "spegni")
                                + ") · dopo " + (after == Integer.MIN_VALUE ? "non letto" : after + " (" + (!heatValid(after) ? "non disponibile" : heatOn(after) ? "acceso" : "spento") + ")")
                                + " · velocità " + (Float.isNaN(sp) ? "non letta" : String.format(java.util.Locale.US, "%.0f", Math.abs(sp)) + " km/h") + " · "
                                + (ok ? "ok" : "NON accettato dall'auto: interruttore rimesso"));
                        last.batteryHeat = after == Integer.MIN_VALUE ? b : after;
                        final int a = last.batteryHeat;
                        heatBusy = false;
                        main.post(() -> done.done(a, ok, ok ? HEAT_OTHER : HEAT_REFUSED));
                    }, 2000);
                    return;
                }
            } catch (Exception e) {
                res = "errore " + e.getClass().getSimpleName();
            }
            Diag.put("ricarica.riscaldamento", "prima " + (before == Integer.MIN_VALUE ? "non letto" : before + " ("
                    + (!heatValid(before) ? "non disponibile" : heatOn(before) ? "acceso" : "spento") + ")")
                    + " · richiesto " + (on ? "acceso" : "spento") + " · " + res);
            final int v = before;
            final int w = why;
            heatBusy = false;
            main.post(() -> done.done(v, false, w));
        });
    }

    /** getPowerModeSwitch (sola lettura, da un thread di lavoro): 1 = spegnimento possibile; MIN_VALUE = non leggibile. */
    public int powerModeSwitch() {
        try {
            IBinder st = sub("vehiclesetting");
            if (st == null) return Integer.MIN_VALUE;
            return Rpc.callInt(st, SET, SET_GET_POWER_MODE);
        } catch (Exception e) {
            return Integer.MIN_VALUE;
        }
    }

    /** Esito dello spegnimento: "inviato", "non in P", "non disponibile", "errore". */
    /**
     * 2.0.5 (punto 4): l'auto ha lo spegnimento? Il servizio delle impostazioni dell'auto c'è e risponde alla lettura della
     * modalità (sola lettura). Da un thread di lavoro.
     */
    public boolean hasPowerOff() {
        try {
            IBinder st = sub("vehiclesetting");
            if (st == null) return false;
            Rpc.callInt(st, SET, SET_GET_POWER_MODE);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * 2.0.5 (punto 4): con il launcher dietro un'altra app le letture periodiche sono ferme e {@link #last()} può avere una
     * marcia vecchia. Qui si rileggono solo marcia e velocità, senza avvisare nessuno; se non si leggono resta tutto com'è.
     */
    public void refreshGear() {
        Handler h = bg;
        if (h == null) return;
        h.post(() -> {
            try {
                IBinder cnd = sub("vehiclecondition");
                if (cnd == null) return;
                int gear = Rpc.callInt(cnd, COND, COND_GEAR);
                float speed = Rpc.callFloat(cnd, COND, COND_SPEED);
                State s = last();
                s.gearRaw = gear;
                s.speedKmh = speed;
            } catch (Throwable ignored) {
            }
        });
    }

    public interface PowerOffDone {
        void done(String result);
    }

    /**
     * Spegne la vettura. Solo in P e ferma: marcia e velocità si RILEGGONO qui, subito prima del comando (oltre al
     * controllo fatto prima della conferma). Log auto.spegnimento = richiesto · marcia · metodo · esito.
     */
    public void powerOff(PowerOffDone done) {
        Handler main = new Handler(Looper.getMainLooper());
        if (bg == null) {
            Diag.put("auto.spegnimento", "richiesto · servizio non collegato · non inviato");
            main.post(() -> done.done("errore"));
            return;
        }
        bg.post(() -> {
            String res;
            int gear = Integer.MIN_VALUE, mode = Integer.MIN_VALUE, ign0 = Integer.MIN_VALUE;
            float speed = Float.NaN;
            try {
                IBinder cnd = sub("vehiclecondition");
                IBinder st = sub("vehiclesetting");
                if (cnd == null || st == null) throw new RemoteException("servizio veicolo assente");
                // 1.0.6 (issue #41): il firmware NON blocca lo spegnimento in marcia: il controllo è solo nostro.
                // Marcia e velocità si rileggono qui; se una delle due non si legge non si invia niente.
                gear = Rpc.callInt(cnd, COND, COND_GEAR);
                speed = Rpc.callFloat(cnd, COND, COND_SPEED);
                try {
                    mode = Rpc.callInt(st, SET, SET_GET_POWER_MODE);   // solo per il log (sulle auto vale 0)
                } catch (Exception ignored) {
                }
                try {
                    ign0 = Rpc.callInt(cnd, COND, COND_IGNITION);
                } catch (Exception ignored) {
                }
                if (gear != GEAR_P || Float.isNaN(speed) || Math.abs(speed) >= 1f) res = "non in P";
                else {
                    Rpc.call(st, SET, SET_SET_POWER_MODE, p -> p.writeInt(POWER_OFF));
                    res = "inviato";
                }
            } catch (Exception e) {
                res = "errore";
                Diag.error("auto.spegnimento", e.toString());
            }
            Diag.put("auto.spegnimento", "richiesto · marcia " + (gear == Integer.MIN_VALUE ? "?" : gear) + " · velocità " + speed
                    + " · metodo IVehicleSettingService.setPowerModeSwitch(2) · getPowerModeSwitch " + mode
                    + " · accensione " + ign0 + " · esito " + res);
            if ("inviato".equals(res)) {
                final int before = ign0;
                bg.postDelayed(() -> checkPowerOff(before), 5000);
            }
            String r = res;
            main.post(() -> done.done(r));
        });
    }

    /** 1.2.0 (issue #55): ultimo stato letto da carOnNow(), per i log (accensione / ready). */
    private static volatile int powerIgn = Integer.MIN_VALUE, powerRdy = Integer.MIN_VALUE;

    /**
     * 1.2.0 (issue #55): auto davvero accesa? Letto adesso dal servizio dell'auto (da un thread di lavoro):
     * 1 = accesa (getVehicleIgnition 2 quadro acceso o 3 avviamento, oppure getEngineState 1 READY), 0 = spenta
     * (accensione 0 o 1 e non READY), -1 = non si sa (servizio non pronto). Di notte l'infotainment si sveglia da solo
     * (ricarica, aggiornamenti) con accensione 0 e ready 0: nei log del 02/12 alle 02:40 era così.
     */
    public int carOnNow() {
        int ign = Integer.MIN_VALUE, rdy = Integer.MIN_VALUE;
        try {
            IBinder cnd = sub("vehiclecondition");
            if (cnd != null) {
                try {
                    ign = Rpc.callInt(cnd, COND, COND_IGNITION);
                } catch (Exception ignored) {
                }
                try {
                    rdy = Rpc.callInt(cnd, COND, COND_ENGINE_STATE);
                } catch (Exception ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        powerIgn = ign;
        powerRdy = rdy;
        if (rdy == 1 || ign == 2 || ign == 3) return 1;
        if ((ign == 0 || ign == 1) && rdy != 1) return 0;
        return -1;
    }

    /** 1.2.0: "accensione 2 · ready 1" dell'ultima lettura di carOnNow() (per i log). */
    public static String powerText() {
        int i = powerIgn, r = powerRdy;
        return "accensione " + (i == Integer.MIN_VALUE ? "non letta" : String.valueOf(i)) + " · ready " + (r == Integer.MIN_VALUE ? "non letto" : String.valueOf(r));
    }

    /** 1.0.6: 5 s dopo il comando si rileggono accensione e READY: "esito confermato" o "nessun effetto". */
    private void checkPowerOff(int ignBefore) {
        int ign = Integer.MIN_VALUE, rdy = Integer.MIN_VALUE;
        try {
            IBinder cnd = sub("vehiclecondition");
            if (cnd != null) {
                ign = Rpc.callInt(cnd, COND, COND_IGNITION);
                rdy = Rpc.callInt(cnd, COND, COND_ENGINE_STATE);
            }
        } catch (Exception ignored) {
        }
        boolean off = ign != Integer.MIN_VALUE && ign < 2 && (ignBefore == Integer.MIN_VALUE || ign < ignBefore);
        Diag.put("auto.spegnimento", "dopo 5 s · accensione " + ignBefore + " → " + ign + " · ready " + rdy
                + " · " + (off ? "esito confermato" : "nessun effetto"));
    }

    // ---- sedili a livello (gruppo Comfort: spento → 1 → 2 → 3 → spento) ------------------------

    private volatile int seatTargetLeft = -1, seatTargetRight = -1;

    /**
     * Porta il sedile al livello successivo nell'ordine spento → 1 → 2 → 3 → spento. L'auto conosce solo "premuto"
     * (giro 0 → 3 → 2 → 1 → 0) e "spegni": per salire servono tre pressioni, distanziate e controllate una a una.
     */
    public void stepSeat(boolean driver) {
        if (bg == null) return;
        int getCode = driver ? AC_GET_DRV_SEAT_HEAT : AC_GET_PSG_SEAT_HEAT;
        int cur = predicted(AC, getCode, driver ? last.seatLeft : last.seatRight);
        if (cur < 0) return;
        int target = (cur + 1) % 4;
        hold(AC, getCode, target);
        if (driver) seatTargetLeft = target; else seatTargetRight = target;
        String what = driver ? "clima.sedileSx" : "clima.sedileDx";
        bg.post(() -> {
            if ((driver ? seatTargetLeft : seatTargetRight) != target) return;   // superato da un tocco più recente
            try {
                IBinder a = sub("aircondition");
                if (a == null) return;
                int now = Rpc.callInt(a, AC, getCode), presses = 0;
                if (target == 0) {
                    Rpc.call(a, AC, driver ? AC_CLOSE_DRV_SEAT_HEAT : AC_CLOSE_PSG_SEAT_HEAT, Rpc.NONE);
                } else {
                    while (now != target && presses < 4 && (driver ? seatTargetLeft : seatTargetRight) == target) {
                        Rpc.call(a, AC, driver ? AC_SET_DRV_SEAT_HEAT : AC_SET_PSG_SEAT_HEAT, p -> p.writeInt(1));
                        presses++;
                        Thread.sleep(450);
                        now = Rpc.callInt(a, AC, getCode);
                    }
                }
                Diag.put("comando.ultimo", what + " · livello " + target + " · pressioni " + presses + " · letto " + now);
            } catch (Exception e) {
                Diag.error(what, e.toString());
            }
            poll();
        });
    }
    private int distUnit = -1;

    /** Stati di ricarica (servizio SAIC): in carica / bilanciamento / rapida / wireless. */
    public static boolean isCharging(int st) {
        return st == 1 || st == 3 || st == 10 || st == 16 || st == 11;
    }

    /** V2L: in scarica (13). */
    public static boolean isDischarging(int st) {
        return st == 13;
    }

    /**
     * Modalità del pulsante avvia/ferma, come le due schede della Gestione ricarica originale:
     * 2 = presa V2L collegata (11 collegato, 13 in scarica, 14 sospeso, 15 finito), 1 = cavo di ricarica collegato
     * (stati 1-4, 6-10: gli stessi che abilitano il pulsante originale), 0 = niente di collegato.
     */
    private volatile int plugCache = -1;

    /**
     * Cavo di ricarica inserito, anche prima che la colonnina cominci: presa BMS_CHRG_PLUG_CNCTNIO = 0, oppure uno stato
     * di ricarica con il cavo attaccato (1-5, 7-10, 12; 11 solo con potenza). Escluso il V2L (13, 14, 15).
     * 1.0.5: se la presa dice "staccato" (1) ma lo stato di ricarica dice cavo attaccato, vale lo stato di ricarica.
     * È la stessa decisione per l'animazione e per l'indicazione "in carica" della home.
     */
    public static boolean cablePlugged(State s) {
        int st = s.chargingStatus;
        if (st == 13 || st == 14 || st == 15) return false;
        boolean byStatus = st == 11 ? s.chargeKw > 0.3f : st >= 1 && st <= 5 || st >= 7 && st <= 10 || st == 12;
        boolean byPlug = s.plugProp == 0;
        if (s.plugProp >= 0 && byPlug != byStatus) logContrast(s.plugProp, st);
        else lastContrast = null;
        return byPlug || byStatus;
    }

    private static volatile String lastContrast;

    /** Log "ricarica.presa" quando presa e stato di ricarica non sono d'accordo (una volta per cambio). */
    private static void logContrast(int plug, int st) {
        String k = "contrasto: presa " + plug + " · stato " + st;
        if (k.equals(lastContrast)) return;
        lastContrast = k;
        Diag.put("ricarica.presa", k);
    }

    /** 1.0.4: carica finita (2) o ferma al limite (7/8 con la batteria al limite scelto). */
    public static boolean chargeDone(State s) {
        int st = s.chargingStatus;
        if (st == 2) return true;
        return (st == 7 || st == 8) && s.chargeLimit > 0 && s.soc >= s.chargeLimit - 1;
    }

    public static int plugMode(State s) {
        int st = s.chargingStatus;
        if (st == 13 || st == 14 || st == 15) return 2;
        if (st == 11) return s.chargeKw > 0.3f ? 1 : 2;
        if (st == 1 || st == 2 || st == 3 || st == 4 || (st >= 6 && st <= 10)) return 1;
        return 0;
    }
    /** 2.0.2 (allineamento, punto 1): letture «tenute» con chiave servizio + codice (vedi HoldStore). */
    private final HoldStore holds = new HoldStore(HOLD_MS);

    /** Dopo un tocco mostra subito il nuovo stato per qualche secondo, finché l'auto non lo conferma. */
    private int held(String service, int getCode, int read, long now) {
        return holds.held(service, getCode, read, now);
    }

    /** Ultimo valore previsto ancora valido per un comando, oppure fallback se non ce n'è. */
    private int predicted(String service, int getCode, int fallback) {
        return holds.predicted(service, getCode, fallback, android.os.SystemClock.uptimeMillis());
    }

    private void hold(String service, int getCode, int value) {
        holds.hold(service, getCode, value, android.os.SystemClock.uptimeMillis());
    }

    private void press(String service, String desc, int setCode, int getCode, int current, String what) {
        if (bg == null) return;
        if (current == 0 || current == 1) hold(desc, getCode, 1 - current);
        bg.post(() -> {
            try {
                IBinder b = sub(service);
                if (b != null) Rpc.call(b, desc, setCode, p -> p.writeInt(1));
                Diag.put("comando.ultimo", what + " · inviato (prima " + current + ")" + (b == null ? " · servizio assente" : ""));
            } catch (Exception e) {
                Diag.error(what, e.toString());
                synchronized (subs) {
                    subs.remove(service);
                }
            }
            poll();
        });
    }

    public void toggleAc() {
        press("aircondition", AC, AC_SET_AC, AC_GET_AC, last.acOn, "clima.ac");
    }

    public void toggleAuto() {
        press("aircondition", AC, AC_SET_AUTO, AC_GET_AUTO, last.autoOn, "clima.auto");
    }

    /**
     * Sedile: ogni tocco invia "premuto" e l'auto passa al livello successivo con il suo ciclo, come il launcher
     * originale: spento → 3 (massimo) → 2 → 1 → spento.
     */
    public void pressSeatLeft() {
        pressLevel(AC_SET_DRV_SEAT_HEAT, AC_GET_DRV_SEAT_HEAT, last.seatLeft, "clima.sedileSx");
    }

    public void pressSeatRight() {
        pressLevel(AC_SET_PSG_SEAT_HEAT, AC_GET_PSG_SEAT_HEAT, last.seatRight, "clima.sedileDx");
    }

    /** Volante: acceso ↔ spento (l'auto usa 3 per acceso; qui 0 = spento, > 0 = acceso). */
    public void toggleWheelHeat() {
        int cur = predicted(AC, AC_GET_WHEEL_HEAT, last.wheelHeat);
        if (cur >= 0) hold(AC, AC_GET_WHEEL_HEAT, cur > 0 ? 0 : 1);
        sendPress(AC_SET_WHEEL_HEAT, "clima.volante");
    }

    /**
     * Con tocchi rapidi il livello successivo parte dall'ultimo previsto ancora valido, non dall'ultimo letto
     * dall'auto: ogni tocco avanza di un passo (0 → 3 → 2 → 1 → 0) e il tempo di attesa riparte.
     */
    private void pressLevel(int setCode, int getCode, int current, String what) {
        int cur = predicted(AC, getCode, current);
        if (cur >= 0) {
            int next = cur == 0 ? 3 : cur - 1;
            hold(AC, getCode, next);
            Diag.put(what, "tocco, previsto " + next + ", letto dall'auto " + current);
        }
        sendPress(setCode, what);   // un "premuto" per tocco, in ordine sulla stessa coda
    }

    private void sendPress(int setCode, String what) {
        if (bg == null) return;
        bg.post(() -> {
            try {
                IBinder a = sub("aircondition");
                if (a != null) Rpc.call(a, AC, setCode, p -> p.writeInt(1));
                Diag.put("comando.ultimo", what + " · inviato" + (a == null ? " · servizio assente" : ""));
            } catch (Exception e) {
                Diag.error(what, e.toString());
            }
            poll();
        });
    }

    public void toggleRearFog() {
        press("vehiclesetting", SET, SET_SET_REAR_FOG, SET_GET_REAR_FOG, last.rearFog, "luci.retronebbia");
    }

    public void toggleFrontFog() {
        press("vehiclesetting", SET, SET_SET_FRONT_FOG, SET_GET_FRONT_FOG, last.frontFog, "luci.fendinebbia");
    }

    public void toggleFrontDefrost() {
        if (bg == null || !last.connected || (last.defrostOn != 0 && last.defrostOn != 1)) return;
        boolean on = predicted(AC, AC_GET_FRONT_DEFROST, last.defrostOn) == 1;
        hold(AC, AC_GET_FRONT_DEFROST, on ? 0 : 1);
        bg.post(() -> {
            try {
                IBinder a = sub("aircondition");
                if (a != null) Rpc.call(a, AC, on ? AC_CLOSE_FRONT_DEFROST : AC_OPEN_FRONT_DEFROST, Rpc.NONE);
            } catch (Exception e) {
                Diag.error("clima.sbrinamento", e.toString());
            }
            poll();
        });
    }

    /**
     * 1.3.0 (punto 5): direzione dell'aria scelta direttamente (uno dei sette modi SAIC, 0..6), con rilettura. Usata dal
     * tasto "Direzione dell'aria" del menu Clima (viso → viso+piedi → piedi → parabrezza+piedi) e dallo sbrinamento rapido.
     */
    public void setAirMode(int mode) {
        if (bg == null || !last.connected || mode < 0 || mode > 6) return;
        bg.post(() -> {
            try {
                IBinder a = sub("aircondition");
                if (a == null) return;
                Rpc.call(a, AC, AC_SET_BLOWER_MODE, p -> p.writeInt(mode));
                hold(AC, AC_GET_BLOWER_MODE, mode);
                Diag.put("comando.ultimo", "clima.direzione → " + mode);
            } catch (Exception e) {
                holds.remove(AC, AC_GET_BLOWER_MODE);
                Diag.error("clima.direzione", e.toString());
            }
            poll();
        });
    }

    private static volatile boolean windscreenRefused;

    /** 2.0.2 (aggiunta C): l'auto ha rifiutato «solo parabrezza» (4): il giro del tasto torna a quattro modalità. */
    public static boolean windscreenRefused() {
        return windscreenRefused;
    }

    /**
     * 2.0.2 (aggiunta C): direzione dell'aria dal tasto del menu Clima con le regole dei comandi: stato riletto prima (se è già
     * quella, niente comando), comando, rilettura dopo 1 s, riga verifica.direzioneAria. Ventola e temperatura non cambiano.
     */
    public void setAirModeChecked(int mode) {
        if (bg == null || !last.connected || mode < 0 || mode > 6) return;
        hold(AC, AC_GET_BLOWER_MODE, mode);
        bg.post(() -> {
            try {
                IBinder a = sub("aircondition");
                if (a == null) throw new RemoteException("servizio aircondition assente");
                int before = Rpc.callInt(a, AC, AC_GET_BLOWER_MODE);
                if (before == mode) {
                    Diag.put("verifica.direzioneAria", "✓ già " + mode + " · nessun comando · giro: " + com.mg4.launcher.ui.AirCycle.list(!windscreenRefused));
                    poll();
                    return;
                }
                Rpc.call(a, AC, AC_SET_BLOWER_MODE, p -> p.writeInt(mode));
                Diag.put("comando.ultimo", "clima.direzione → " + mode);
                bg.postDelayed(() -> {
                    String res;
                    try {
                        int after = Rpc.callInt(a, AC, AC_GET_BLOWER_MODE);
                        boolean ok = after == mode;
                        if (!ok) holds.remove(AC, AC_GET_BLOWER_MODE);
                        if (!ok && mode == com.mg4.launcher.ui.AirCycle.WINDSCREEN) windscreenRefused = true;
                        res = (ok ? "✓ " : "✗ ") + "prima " + before + " · scelta " + mode + " · dopo " + after
                                + (ok ? "" : mode == com.mg4.launcher.ui.AirCycle.WINDSCREEN ? " · l'auto non accetta «solo parabrezza»: tolto dal giro" : " · non accettata");
                    } catch (Exception e) {
                        holds.remove(AC, AC_GET_BLOWER_MODE);
                        res = "✗ rilettura non riuscita: " + e.getClass().getSimpleName();
                    }
                    Diag.put("verifica.direzioneAria", res + " · giro: " + com.mg4.launcher.ui.AirCycle.list(!windscreenRefused));
                    poll();
                }, ASSIST_REREAD_MS);
            } catch (Exception e) {
                holds.remove(AC, AC_GET_BLOWER_MODE);
                Diag.put("verifica.direzioneAria", "✗ errore " + e.getClass().getSimpleName());
                poll();
            }
        });
    }

    /** EN: Rear window electric heating, separate from front demist. IT: Lunotto elettrico, separato dal parabrezza. */
    public void toggleRearDefrost() {
        if (bg == null || !last.connected || last.rearDefrostOn < 0) return;
        bg.post(() -> {
            int current = predicted(AC, AC_GET_REAR_DEFROST, last.rearDefrostOn);
            try {
                IBinder a = sub("aircondition");
                if (a == null) return;
                Rpc.call(a, AC, current == 1 ? AC_CLOSE_REAR_DEFROST : AC_OPEN_REAR_DEFROST, Rpc.NONE);
                hold(AC, AC_GET_REAR_DEFROST, current == 1 ? 0 : 1);
                Diag.put("comando.ultimo", "clima.lunotto → " + (current == 1 ? 0 : 1));
            } catch (Exception e) {
                holds.remove(AC, AC_GET_REAR_DEFROST);
                Diag.error("clima.lunotto", e.toString());
            }
            poll();
        });
    }

    // ---- ricircolo ---------------------------------------------------------------------------

    /** Ricircolo: da interno passa ad aria esterna, altrimenti (esterna o auto) a ricircolo interno. */
    public void toggleRecirc() {
        if (bg == null) return;
        int cur = predicted(AC, AC_GET_LOOP, last.loopMode);
        if (cur < 0) return;
        // 0.9.5: come il tasto dell'app originale, un comando che fa il giro Interno → Esterno → Auto
        int next = cur == 0 ? 1 : cur == 1 ? 2 : 0;
        hold(AC, AC_GET_LOOP, next);
        bg.post(() -> {
            try {
                IBinder a = sub("aircondition");
                if (a != null) Rpc.call(a, AC, AC_LOOP_PRESS, p -> p.writeInt(1));
                Diag.put("clima.ricircoloComando", "cambia (era " + cur + ", previsto " + next + ", clima " + (last.hvacPower == 1 ? "acceso" : "spento") + ")");
            } catch (Exception e) {
                Diag.error("clima.ricircolo", e.toString());
            }
            poll();
        });
    }

    // ---- ricarica ----------------------------------------------------------------------------

    /** Limite di ricarica: codice 1..7 (40..100 %), come il cursore della Gestione ricarica. */
    public void setChargeLimitCode(int code) {
        if (code < 1 || code > 7) return;
        chargeCommand(CHG_LIMIT_SOC, code, CHG_SET_LIMIT_SOC, code, "ricarica.limite → " + limitPercent(code) + "%");
    }

    /** Corrente di ricarica AC: codice 1..4 (6 A, 8 A, 16 A, Max). */
    public void setCurrentLimit(int code) {
        if (code < 1 || code > 4) return;
        chargeCommand(CHG_GET_CURRENT_LIMIT, code, CHG_SET_CURRENT_LIMIT, code, "ricarica.corrente → " + CURRENT_LABELS[code - 1]);
    }

    /** Avvia o ferma la ricarica (cavo collegato). */
    public void setCharging(boolean start) {
        chargeCommand(CHG_GET_CONTROL, CTRL_PREPARING, CHG_SET_CONTROL, start ? CTRL_START : CTRL_STOP,
                "ricarica." + (start ? "avvia" : "ferma"));
    }

    /** Avvia o ferma la scarica V2L. */
    public void setDischarging(boolean start) {
        chargeCommand(CHG_GET_DISCHARGE_CONTROL, CTRL_PREPARING, CHG_SET_DISCHARGE_CONTROL, start ? CTRL_START : CTRL_STOP,
                "v2l." + (start ? "avvia" : "ferma"));
    }

    private void chargeCommand(int getCode, int shown, int setCode, int value, String what) {
        if (bg == null) return;
        hold(CHG, getCode, shown);
        bg.post(() -> {
            try {
                IBinder c = sub("vehiclecharging");
                if (c == null) throw new RemoteException("servizio ricarica non collegato");
                Rpc.call(c, CHG, setCode, p -> p.writeInt(value));
                Diag.put("ricarica.ultimoComando", what + " · inviato");
            } catch (Exception e) {
                Diag.error(what, e.toString());
            }
            poll();
        });
    }

    /**
     * 1.0.0 (punto 6): sblocca la presa di ricarica. Stesso comando del pulsante dell'app originale
     * (setChargingLockSwitch(2)); l'app originale lo abilita solo quando ha già letto un valore valido
     * dall'auto (stato ≠ 0): facciamo lo stesso, il resto lo decide il veicolo.
     */
    public void unlockChargingSocket() {
        if (bg == null) return;
        hold(CHG, CHG_GET_LOCK, 2);
        bg.post(() -> {
            try {
                IBinder c = sub("vehiclecharging");
                if (c == null) throw new RemoteException("servizio ricarica non collegato");
                Rpc.call(c, CHG, CHG_SET_LOCK, p -> p.writeInt(2));
                Diag.put("ricarica.sbloccaPresa", "inviato alle " + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date()));
            } catch (Exception e) {
                Diag.error("ricarica.sbloccaPresa", e.toString());
            }
            poll();
        });
    }

    public void setHvacPower(boolean on) {
        if (bg == null) return;
        bg.post(() -> {
            try {
                IBinder a = sub("aircondition");
                if (a != null) Rpc.call(a, AC, on ? AC_OPEN_POWER : AC_CLOSE_POWER, Rpc.NONE);
            } catch (Exception e) {
                Diag.error("clima.accensione", e.toString());
            }
            poll();
        });
    }
}
