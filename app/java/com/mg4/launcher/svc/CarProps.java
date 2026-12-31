// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.IBinder;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Proprietà del veicolo lette dal CarService di Android Automotive (android.car), via reflection perché
 * android.car non fa parte dell'SDK pubblico. Serve per pressione pneumatici (TPMS) e temperatura interna,
 * che il servizio veicolo SAIC non espone. ID delle proprietà dal firmware SWI68 (YFVehicleProperty).
 */
public final class CarProps {
    // pressione pneumatici (INT32, area globale): AS, AD, PS, PD
    public static final int TIRE_FL = 557847891, TIRE_FR = 557847892, TIRE_RL = 557847893, TIRE_RR = 557847894;
    // temperatura abitacolo (FLOAT, area sedile/zona): corrente e "ambient" del clima
    public static final int HVAC_TEMPERATURE_CURRENT = 358614274, HVAC_AMBIENT_TEMPERATURE = 358622506;
    /** Validità della temperatura esterna (0 = valida, 1 = non valida), come la usa il SystemUI originale. */
    public static final int HVAC_TEMPERATURE_OUTCARV = 356525352;

    private final Context ctx;
    private Object car, propertyManager;
    private volatile boolean connected;
    private final Map<Integer, Integer> areas = new HashMap<>();
    /** Tutte le aree di ogni proprietà (per la sonda della temperatura interna). */
    private final Map<Integer, int[]> allAreas = new HashMap<>();
    private boolean areasRead;
    private String lastError = "";
    /** Proprietà che l'auto rifiuta (IllegalArgumentException): non si rileggono più. */
    private final java.util.Set<Integer> unsupported = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    /** Proprietà negate per un permesso che l'auto non concede (SecurityException): non si rileggono più. */
    private final java.util.Set<Integer> denied = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Velocità del veicolo (FLOAT, m/s) e permesso che la protegge. */
    public static final int PERF_VEHICLE_SPEED = 291504647;
    public static final String PERM_CAR_SPEED = "android.car.permission.CAR_SPEED";

    public CarProps(Context c) {
        ctx = c.getApplicationContext();
    }

    /**
     * Permesso del CarService (es. CAR_SPEED): sull'auto è un permesso "a richiesta", che il launcher si concede da solo
     * grazie alla firma platform (GRANT_RUNTIME_PERMISSIONS). Restituisce true se alla fine è concesso.
     */
    public boolean ensurePermission(String perm) {
        String name = perm.substring(perm.lastIndexOf('.') + 1);
        if (ctx.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Diag.put("auto.permesso." + name, "concesso");
            return true;
        }
        String why;
        try {
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            pm.getClass().getMethod("grantRuntimePermission", String.class, String.class, android.os.UserHandle.class)
                    .invoke(pm, ctx.getPackageName(), perm, android.os.Process.myUserHandle());
            why = "";
        } catch (Throwable e) {
            Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            why = c.getClass().getSimpleName() + (c.getMessage() == null ? "" : ": " + c.getMessage());
        }
        boolean ok = ctx.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        Diag.put("auto.permesso." + name, ok ? "concesso ora" : "non concesso dall'auto" + (why.isEmpty() ? "" : " (" + why + ")"));
        return ok;
    }

    /** Si collega al CarService (va chiamato da un thread in background). */
    public synchronized void connect() {
        if (car != null) return;
        // velocità (assistente di guida e pedale solo ad auto ferma): senza permesso non si prova nemmeno a leggerla
        // 1.0.4: luci esterne (fari) per l'auto disegnata e il tema
        ensurePermission("android.car.permission.CAR_EXTERIOR_LIGHTS");
        if (!ensurePermission(PERM_CAR_SPEED)) {
            denied.add(PERF_VEHICLE_SPEED);
            Diag.put("auto.velocità", "non letta: l'auto non concede il permesso CAR_SPEED (scritto una sola volta)");
        }
        try {
            Class<?> carCls = Class.forName("android.car.Car");
            ServiceConnection conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName n, IBinder b) {
                    connected = true;
                }

                @Override
                public void onServiceDisconnected(ComponentName n) {
                    connected = false;
                    propertyManager = null;
                    lockEventListener = null;
                    lockListenerTried = false;
                }
            };
            car = carCls.getMethod("createCar", Context.class, ServiceConnection.class).invoke(null, ctx, conn);
            carCls.getMethod("connect").invoke(car);
            Diag.put("auto.carservice", "collegamento…");
        } catch (Throwable e) {
            error("collegamento", e);
        }
    }

    public boolean ready() {
        return connected;
    }

    /** 1.2.0 (punto 13): un altro manager del CarService (es. "vendor_instrument_cluster"), o null. */
    public Object carManager(String name) {
        try {
            return car != null && connected ? car.getClass().getMethod("getCarManager", String.class).invoke(car, name) : null;
        } catch (Throwable e) {
            return null;
        }
    }

    private Object pm() throws Exception {
        if (propertyManager == null && car != null && connected) {
            propertyManager = car.getClass().getMethod("getCarManager", String.class).invoke(car, "property");
            Diag.put("auto.carservice", propertyManager != null ? "collegato" : "nessun property manager");
        }
        return propertyManager;
    }

    /** Area da usare per una proprietà (0 per le globali, la prima area configurata per le altre). */
    private synchronized int area(int prop) {
        if (!areasRead) {
            areasRead = true;
            try {
                Object p = pm();
                if (p != null) {
                    List<?> cfgs = (List<?>) p.getClass().getMethod("getPropertyList").invoke(p);
                    for (Object cfg : cfgs) {
                        int id = (Integer) cfg.getClass().getMethod("getPropertyId").invoke(cfg);
                        int[] ids = (int[]) cfg.getClass().getMethod("getAreaIds").invoke(cfg);
                        areas.put(id, ids != null && ids.length > 0 ? ids[0] : 0);
                        allAreas.put(id, ids != null && ids.length > 0 ? ids : new int[]{0});
                    }
                    Diag.put("auto.proprietà", cfgs.size() + " disponibili; TPMS " + (areas.containsKey(TIRE_FL) ? "sì" : "no")
                            // 1.0.3: "ambient" è la temperatura esterna, non conta come interna
                            + ", temp. interna " + (areas.containsKey(HVAC_TEMPERATURE_CURRENT) ? "sì"
                            : areas.containsKey(HVAC_AMBIENT_TEMPERATURE) ? "no (solo ambient = esterna)" : "no"));
                }
            } catch (Throwable e) {
                areasRead = false;
                error("elenco proprietà", e);
            }
        }
        Integer a = areas.get(prop);
        return a == null ? 0 : a;
    }

    /** Intero o Integer.MIN_VALUE se non leggibile. */
    public int getInt(int prop) {
        // 1.4.1 (punto 10e): una proprietà negata dall'auto (es. CAR_ENGINE_DETAILED per le gomme) non si rilegge e non
        // riempie il log a ogni giro: una riga per proprietà e per accensione
        if (denied.contains(prop)) return Integer.MIN_VALUE;
        try {
            Object p = pm();
            if (p == null) return Integer.MIN_VALUE;
            Method m = p.getClass().getMethod("getIntProperty", int.class, int.class);
            return (Integer) m.invoke(p, prop, area(prop));
        } catch (Throwable e) {
            Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            if (c instanceof SecurityException) {
                denied.add(prop);
                Diag.put("auto.permessoNegato." + Integer.toHexString(prop), "non letta più in questa sessione (" + c.getMessage() + ")");
                return Integer.MIN_VALUE;
            }
            error("lettura " + prop, e);
            return Integer.MIN_VALUE;
        }
    }

    /** Come getInt, ma senza scrivere errori nella diagnostica (proprietà che potrebbero non esistere). */
    public int getIntQuiet(int prop) {
        try {
            Object p = pm();
            if (p == null) return Integer.MIN_VALUE;
            area(prop);
            if (!areas.containsKey(prop)) return Integer.MIN_VALUE;
            Method m = p.getClass().getMethod("getIntProperty", int.class, int.class);
            return (Integer) m.invoke(p, prop, area(prop));
        } catch (Throwable e) {
            return Integer.MIN_VALUE;
        }
    }

    /** Decimale o NaN se non leggibile. Dopo il primo rifiuto dell'auto la proprietà non si rilegge più. */
    public float getFloat(int prop) {
        if (unsupported.contains(prop) || denied.contains(prop)) return Float.NaN;
        try {
            Object p = pm();
            if (p == null) return Float.NaN;
            Method m = p.getClass().getMethod("getFloatProperty", int.class, int.class);
            return (Float) m.invoke(p, prop, area(prop));
        } catch (Throwable e) {
            Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            if (c instanceof SecurityException) {
                // permesso negato dall'auto (es. CAR_SPEED): una sola riga nel log, poi la proprietà non si rilegge più
                denied.add(prop);
                Diag.put("auto.permessoNegato." + Integer.toHexString(prop), "non letta più in questa sessione (" + c.getMessage() + ")");
                return Float.NaN;
            }
            if (c instanceof IllegalArgumentException) {
                unsupported.add(prop);
                Diag.put("auto.proprietàNonSupportata." + Integer.toHexString(prop), "non disponibile su questa auto (" + c.getClass().getSimpleName() + ")");
                return Float.NaN;
            }
            error("lettura " + prop, e);
            return Float.NaN;
        }
    }

    // ---- sonda della temperatura interna (0.9.3) ------------------------------------------------
    // L'auto non espone la temperatura dell'abitacolo con le proprietà standard: HVAC_TEMPERATURE_CURRENT vale sempre 0 e
    // HVAC_AMBIENT_TEMPERATURE è la temperatura esterna. L'app iSmart però la mostra, quindi passa da qualche parte.
    // La sonda legge tutte le proprietà decimali (tipo FLOAT) dell'auto, in tutte le aree, e scrive nei log quelle con
    // valori da temperatura e quanto variano: una che cambia col clima acceso e non segue l'esterna è quella giusta.

    private static final int TYPE_MASK = 0x00FF0000, TYPE_FLOAT = 0x00600000;
    /** Già note (impostazioni del clima, esterna): non servono alla ricerca. */
    private static final int[] PROBE_SKIP = {358622475, 358622476, 358614275, 358622481, 291505923};
    private final Map<String, float[]> probe = new java.util.TreeMap<>();

    /** Una lettura della sonda; restituisce il riassunto per la diagnostica ("" se il CarService non è pronto). */
    public synchronized String probeInsideTemp(float outside) {
        area(0);
        if (!areasRead) return "";
        StringBuilder all = new StringBuilder();
        int n = 0;
        try {
            Object p = pm();
            if (p == null) return "";
            Method m = p.getClass().getMethod("getFloatProperty", int.class, int.class);
            for (Map.Entry<Integer, int[]> e : allAreas.entrySet()) {
                int id = e.getKey();
                if ((id & TYPE_MASK) != TYPE_FLOAT || unsupported.contains(id)) continue;
                boolean skip = false;
                for (int k : PROBE_SKIP) if (k == id) skip = true;
                if (skip) continue;
                for (int a : e.getValue()) {
                    float v;
                    try {
                        v = (Float) m.invoke(p, id, a);
                    } catch (Throwable t) {
                        continue;
                    }
                    if (Float.isNaN(v) || v <= -30f || v >= 70f || v == 0f) continue;
                    String key = "0x" + Integer.toHexString(id) + "/" + a;
                    float[] r = probe.get(key);
                    if (r == null) probe.put(key, new float[]{v, v, v});
                    else {
                        r[0] = Math.min(r[0], v);
                        r[1] = Math.max(r[1], v);
                        r[2] = v;
                    }
                    n++;
                }
            }
        } catch (Throwable e) {
            return "errore " + e;
        }
        // candidati: valori da abitacolo che non sono l'esterna
        for (Map.Entry<String, float[]> e : probe.entrySet()) {
            float[] r = e.getValue();
            boolean outsideLike = !Float.isNaN(outside) && Math.abs(r[2] - outside) < 0.6f;
            all.append(all.length() == 0 ? "" : " | ").append(e.getKey()).append('=').append(r[2])
                    .append(" (").append(r[0]).append('…').append(r[1]).append(')').append(outsideLike ? " =est" : "");
        }
        return n + " letture · " + (all.length() == 0 ? "nessun valore da temperatura" : all);
    }

    // ---- 1.0.2: proprietà standard di Android Automotive per luci e giorno/notte --------------------
    /** NIGHT_MODE (BOOLEAN): il sistema dice che è notte. */
    public static final int NIGHT_MODE = 287310855;
    /**
     * 1.0.4 (punto B): luci SAIC (proprietà globali, area 0), le stesse che legge il servizio impostazioni SAIC per il
     * tema e che MG4 Control usa (solo l'informazione, nessun codice copiato).
     * VEH_SIDE_LGHT (INT32): luci di posizione, 3 = accese (segue i fari automatici).
     * DIPD_BEAM_LGHT (BOOLEAN): anabbaglianti accesi.
     * LIGHT_SWITCH_POS_STS (INT32): posizione della leva (sulla SWI68 probabilmente non esposta).
     */
    public static final int VEH_SIDE_LGHT = 557880099, DIPD_BEAM_LGHT = 555782944, LIGHT_SWITCH_POS_STS = 557880119;
    /** 1.0.4: presa di ricarica, BMS_CHRG_PLUG_CNCTNIO (globale, INT32): 0 = cavo inserito, 1 = non inserito. */
    public static final int BMS_CHRG_PLUG_CNCTNIO = 557904904;
    private Object lampManager;
    private boolean lampTried;
    private String lampWhy = "";

    /** Gestore "lamp" del CarService SAIC (CarLampManager), come lo usa il launcher originale. Null se non c'è. */
    private synchronized Object lamp() {
        if (lampManager == null && !lampTried && car != null && connected) {
            lampTried = true;
            try {
                lampManager = car.getClass().getMethod("getCarManager", String.class).invoke(car, "lamp");
                lampWhy = lampManager == null ? "nessun gestore lamp" : "";
            } catch (Throwable e) {
                Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
                lampWhy = c.getClass().getSimpleName();
            }
        }
        return lampManager;
    }

    /**
     * Legge una luce: prima dal gestore "lamp", poi dal gestore delle proprietà (getProperty(Class, id, 0)).
     * Restituisce Integer (booleani come 1/0) o null se non si legge; in why[0] la fonte o il motivo.
     */
    public Integer readLight(int prop, boolean bool, String[] why) {
        Class<?> cls = bool ? Boolean.class : Integer.class;
        String err = "";
        Object[] mgrs = new Object[2];
        mgrs[0] = lamp();
        try {
            mgrs[1] = pm();
        } catch (Throwable ignored) {
        }
        String[] names = {"lamp", "property"};
        for (int i = 0; i < 2; i++) {
            Object m = mgrs[i];
            if (m == null) continue;
            try {
                Object v = m.getClass().getMethod("getProperty", Class.class, int.class, int.class).invoke(m, cls, prop, 0);
                if (v != null) v = v.getClass().getMethod("getValue").invoke(v);
                if (v instanceof Boolean) {
                    why[0] = names[i];
                    return (Boolean) v ? 1 : 0;
                }
                if (v instanceof Integer) {
                    why[0] = names[i];
                    return (Integer) v;
                }
            } catch (Throwable e) {
                Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
                err = names[i] + ": " + c.getClass().getSimpleName();
            }
        }
        why[0] = err.isEmpty() ? (lampWhy.isEmpty() ? "non letta" : lampWhy) : err;
        return null;
    }

    /** HEADLIGHTS_STATE (INT32): 0 spenti, 1 accesi, 2 luci diurne. */
    public static final int HEADLIGHTS_STATE = 289410560;
    /** HEADLIGHTS_SWITCH (INT32): posizione della leva, 0 spenti, 1 accesi, 2 diurne, 3 automatico. */
    public static final int HEADLIGHTS_SWITCH = 289410576;
    /** DISPLAY_BRIGHTNESS (INT32). */
    public static final int DISPLAY_BRIGHTNESS = 289409539;

    /** 1.4.4: blocco centralizzato, proprietà YFVehicleProperty.VEHICLE_LOCK (area globale 0x01000000). */
    public static final int VEHICLE_LOCK = 289421312;
    public static final int AREA_VEHICLE_LOCK = 0x01000000;

    private volatile Object lockEventListener;
    private volatile boolean lockListenerTried;

    /**
     * Ascolta i cambi della proprietà 0x11403800 (eventi CarPropertyManager, stessa API usata da
     * CarLampManager). Restituisce true se la sottoscrizione è attiva; false se l'auto non espone
     * la proprietà o l'ascolto non è possibile (allora si usa la lettura nel ciclo veicolo).
     */
    public synchronized boolean listenVehicleLock(final java.util.function.IntConsumer sink) {
        if (lockEventListener != null) return true;
        if (lockListenerTried || !connected) return false;
        if (!has(VEHICLE_LOCK)) {
            lockListenerTried = true;
            return false;
        }
        try {
            Object p = pm();
            if (p == null) return false;
            Class<?> iface = Class.forName("android.car.hardware.property.CarPropertyManager$CarPropertyEventListener");
            java.lang.reflect.InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("equals".equals(method.getName())) return args != null && args.length > 0 && proxy == args[0];
                    return "DoorLockListener";
                }
                if ("onChangeEvent".equals(method.getName()) && args != null && args.length > 0 && args[0] != null) {
                    Object value = args[0];
                    try {
                        Class<?> vc = value.getClass();
                        int id = (Integer) vc.getMethod("getPropertyId").invoke(value);
                        int areaId = (Integer) vc.getMethod("getAreaId").invoke(value);
                        Object raw = vc.getMethod("getValue").invoke(value);
                        if (id == VEHICLE_LOCK && areaId == AREA_VEHICLE_LOCK && raw instanceof Integer) {
                            sink.accept((Integer) raw);
                        }
                    } catch (Throwable ignored) {
                    }
                }
                return null;
            };
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, h);
            java.lang.reflect.Method register = p.getClass().getMethod("registerListener", iface, int.class, float.class);
            Object ok = register.invoke(p, proxy, VEHICLE_LOCK, 0f);
            lockListenerTried = true;
            if (Boolean.TRUE.equals(ok)) {
                lockEventListener = proxy;
                return true;
            }
        } catch (Throwable e) {
            lockListenerTried = true;
            Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            Diag.put("auto.blocco", "ascolto non disponibile (" + c.getClass().getSimpleName() + ")");
        }
        return false;
    }

    /**
     * 2.0.3 (studio fine viaggio): valore di una proprietà di qualunque tipo (anche «mista»), come testo; null se non
     * leggibile. Area: quella dell'elenco dell'auto, o la prima. Solo lettura.
     */
    public String rawDesc(int prop) {
        try {
            Object p = pm();
            if (p == null) return null;
            area(prop);
            if (!areas.containsKey(prop)) return null;
            Method m = p.getClass().getMethod("getProperty", Class.class, int.class, int.class);
            Object v = m.invoke(p, Object.class, prop, area(prop));
            if (v == null) return null;
            Object val = v.getClass().getMethod("getValue").invoke(v);
            if (val == null) return "null";
            if (val instanceof Object[]) return java.util.Arrays.deepToString((Object[]) val);
            if (val instanceof int[]) return java.util.Arrays.toString((int[]) val);
            if (val instanceof long[]) return java.util.Arrays.toString((long[]) val);
            if (val instanceof float[]) return java.util.Arrays.toString((float[]) val);
            if (val instanceof byte[]) return java.util.Arrays.toString((byte[]) val);
            return String.valueOf(val);
        } catch (Throwable e) {
            Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            return "errore " + c.getClass().getSimpleName();
        }
    }

    /** Intero su un'area esatta, senza rumore nei log (Integer.MIN_VALUE se non leggibile). */
    public int getIntAreaQuiet(int prop, int area) {
        if (unsupported.contains(prop) || denied.contains(prop)) return Integer.MIN_VALUE;
        try {
            Object p = pm();
            if (p == null) return Integer.MIN_VALUE;
            Method m = p.getClass().getMethod("getIntProperty", int.class, int.class);
            return (Integer) m.invoke(p, prop, area);
        } catch (Throwable e) {
            Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            if (c instanceof SecurityException) denied.add(prop);
            else if (c instanceof IllegalArgumentException) unsupported.add(prop);
            return Integer.MIN_VALUE;
        }
    }

    /** 1.4.5 (dalla SWI133 0.6.4): true se l'elenco delle proprietà è stato letto e non è vuoto (un «manca» allora è vero). */
    public synchronized boolean listKnown() {
        return areasRead && !areas.isEmpty();
    }

    /** True se la proprietà è nell'elenco dell'auto (letto una volta). */
    public synchronized boolean has(int prop) {
        try {
            area(prop);
        } catch (Throwable ignored) {
        }
        return areasRead && areas.containsKey(prop);
    }

    /** Booleano come 1/0, Integer.MIN_VALUE se non c'è o non si legge (nessun errore nella diagnostica). */
    public int getBoolQuiet(int prop) {
        if (unsupported.contains(prop) || denied.contains(prop)) return Integer.MIN_VALUE;
        try {
            Object p = pm();
            if (p == null || !has(prop)) return Integer.MIN_VALUE;
            Method m = p.getClass().getMethod("getBooleanProperty", int.class, int.class);
            return ((Boolean) m.invoke(p, prop, area(prop))) ? 1 : 0;
        } catch (Throwable e) {
            Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            if (c instanceof SecurityException) denied.add(prop);
            else if (c instanceof IllegalArgumentException) unsupported.add(prop);
            return Integer.MIN_VALUE;
        }
    }

    /** Intero senza errori nella diagnostica; ricorda i rifiuti dell'auto. */
    public int getIntSafe(int prop) {
        if (unsupported.contains(prop) || denied.contains(prop)) return Integer.MIN_VALUE;
        try {
            Object p = pm();
            if (p == null || !has(prop)) return Integer.MIN_VALUE;
            Method m = p.getClass().getMethod("getIntProperty", int.class, int.class);
            return (Integer) m.invoke(p, prop, area(prop));
        } catch (Throwable e) {
            Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            if (c instanceof SecurityException) denied.add(prop);
            else if (c instanceof IllegalArgumentException) unsupported.add(prop);
            return Integer.MIN_VALUE;
        }
    }

    /** Valore decimale per ogni area della proprietà (area → valore), vuoto se non c'è. Nessun errore nel log. */
    public synchronized Map<Integer, Float> floatsAllAreas(int prop) {
        Map<Integer, Float> out = new java.util.LinkedHashMap<>();
        if (unsupported.contains(prop) || denied.contains(prop)) return out;
        try {
            Object p = pm();
            if (p == null || !has(prop)) return out;
            Method m = p.getClass().getMethod("getFloatProperty", int.class, int.class);
            int[] as = allAreas.get(prop);
            if (as == null) as = new int[]{0};
            for (int a : as) {
                try {
                    out.put(a, (Float) m.invoke(p, prop, a));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** False se la proprietà non è nell'elenco dell'auto o è stata rifiutata; null se non si sa ancora. */
    public Boolean available(int prop) {
        if (unsupported.contains(prop)) return false;
        if (!connected) return null;
        area(prop);
        if (!areasRead) return null;
        return areas.containsKey(prop);
    }

    /**
     * 1.0.7 (diagnostica completa): elenco delle proprietà del CarService con tipo, aree, accesso e valore (sola
     * lettura). Valori solo per booleani e interi; per i decimali solo per le proprietà standard di Android (non quelle
     * SAIC, che potrebbero contenere la posizione). Testi, vettori e byte mai letti.
     */
    public synchronized String dumpAll() {
        StringBuilder sb = new StringBuilder();
        try {
            Object p = pm();
            if (p == null) return "CarService non pronto\n";
            List<?> cfgs = (List<?>) p.getClass().getMethod("getPropertyList").invoke(p);
            sb.append(cfgs.size()).append(" proprietà\n");
            Method gi = p.getClass().getMethod("getIntProperty", int.class, int.class);
            Method gb = p.getClass().getMethod("getBooleanProperty", int.class, int.class);
            Method gf = p.getClass().getMethod("getFloatProperty", int.class, int.class);
            java.util.List<int[]> list = new java.util.ArrayList<>();
            for (Object cfg : cfgs) {
                int id = (Integer) cfg.getClass().getMethod("getPropertyId").invoke(cfg);
                int[] ids = (int[]) cfg.getClass().getMethod("getAreaIds").invoke(cfg);
                int access = -1;
                try {
                    access = (Integer) cfg.getClass().getMethod("getAccess").invoke(cfg);
                } catch (Throwable ignored) {
                }
                list.add(new int[]{id, ids == null ? 0 : ids.length, ids != null && ids.length > 0 ? ids[0] : 0, access});
            }
            java.util.Collections.sort(list, (a, b) -> Integer.compare(a[0], b[0]));
            for (int[] e : list) {
                int id = e[0], type = id & 0x00ff0000;
                boolean vendor = (id & 0x20000000) != 0;
                String tn = type == 0x00100000 ? "testo" : type == 0x00200000 ? "bool" : type == 0x00400000 ? "int"
                        : type == 0x00410000 ? "int[]" : type == 0x00500000 ? "long" : type == 0x00600000 ? "float"
                        : type == 0x00610000 ? "float[]" : type == 0x00700000 ? "byte[]" : type == 0x00e00000 ? "misto" : "?";
                String v;
                try {
                    if (type == 0x00200000) v = String.valueOf(gb.invoke(p, id, e[2]));
                    else if (type == 0x00400000) {
                        int iv = (Integer) gi.invoke(p, id, e[2]);
                        // un intero SAIC molto grande potrebbe essere una coordinata (es. latitudine × 10^6): non si scrive
                        v = vendor && Math.abs((long) iv) > 1_000_000L ? "(numero grande, non scritto)" : String.valueOf(iv);
                    }
                    else if (type == 0x00600000 && !vendor) v = String.valueOf(gf.invoke(p, id, e[2]));
                    else v = "(non letta)";
                } catch (Throwable t) {
                    Throwable c = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
                    v = "errore " + c.getClass().getSimpleName();
                }
                sb.append(String.format(java.util.Locale.US, "0x%08x %-7s aree %d accesso %d %s = %s%n", id, tn, e[1], e[3],
                        vendor ? "SAIC" : "std", v));
            }
        } catch (Throwable e) {
            sb.append("elenco non leggibile: ").append(e).append('\n');
        }
        return sb.toString();
    }

    private void error(String what, Throwable e) {
        Throwable c = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
        String msg = what + ": " + c;
        if (!msg.equals(lastError)) {
            lastError = msg;
            Diag.error("auto.carservice", msg);
        }
    }

    /**
     * Pressione in bar dal valore grezzo: i sensori danno kPa (es. 250) oppure decimi/centesimi di bar.
     * Restituisce NaN per valori fuori scala.
     */
    public static float toBar(int raw) {
        if (raw == Integer.MIN_VALUE || raw <= 0) return Float.NaN;
        if (raw >= 100 && raw <= 500) return raw / 100f;        // kPa
        if (raw >= 10 && raw < 100) return raw / 10f;           // decimi di bar
        if (raw > 500 && raw <= 5000) return raw / 1000f;       // millibar
        return Float.NaN;
    }
}
