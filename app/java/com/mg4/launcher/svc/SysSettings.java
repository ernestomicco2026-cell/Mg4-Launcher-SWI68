package com.mg4.launcher.svc;

import android.content.Context;
import android.os.IBinder;

/**
 * 1.0.8 (punto 6): luminosità dello schermo come la tendina di sistema SAIC (SystemUI R69, ScreenController):
 * servizio com.saicmotor.service.systemsettings.SettingsService, interfaccia IGeneralService (azione
 * com.saicmotor.service.systemsettings.IGeneralService): setBrightness 1 (0-255), setBrightnessAutoMode 2,
 * getBrightness 3, getBrightnessAutoState 4. Solo dal thread di lavoro (chiamate binder). Il collegamento si apre la
 * prima volta che serve e resta aperto (servizio già avviato dal sistema: non lo facciamo partire noi).
 * Dipende dal firmware SWI68 (SAIC 1.0): sulle varianti va ricontrollato nel loro firmware.
 */
public final class SysSettings {
    private static final String PKG = "com.saicmotor.service.systemsettings";
    private static final String CLS = "com.saicmotor.service.systemsettings.SettingsService";
    static final String GEN = "com.saicmotor.sdk.systemsettings.IGeneralService";
    private static final String ACTION = "com.saicmotor.service.systemsettings.IGeneralService";
    private static final int SET_BRIGHTNESS = 1, SET_AUTO = 2, GET_BRIGHTNESS = 3, GET_AUTO = 4;

    private static ServiceLink link;
    /**
     * 1.1.0 (punto 7): hotspot, come la tendina di sistema SAIC (HotspotController → HotspotManager): stesso servizio,
     * azione com.saicmotor.service.systemsettings.IHotspotService, interfaccia IHotspotService: setTetheringEnabled 4
     * (boolean), getTetheringEnabled 5. Dipende dal firmware SWI68 (R69).
     */
    static final String HOT = "com.saicmotor.sdk.systemsettings.IHotspotService";
    private static final String HOT_ACTION = "com.saicmotor.service.systemsettings.IHotspotService";
    private static final int HOT_SET = 4, HOT_GET = 5;
    private static ServiceLink hotLink;

    private SysSettings() {}

    /** Avvia il collegamento (dal thread principale o di lavoro, una volta sola). */
    public static synchronized void start(Context c) {
        if (link != null) return;
        link = new ServiceLink(c, "impostazioni.sistema", ServiceLink.byComponent(PKG, CLS, ACTION));
        link.setAutoCreate(false);
        link.start();
        hotLink = new ServiceLink(c, "impostazioni.hotspot", ServiceLink.byComponent(PKG, CLS, HOT_ACTION));
        hotLink.setAutoCreate(false);
        hotLink.start();
    }

    /** 1.1.0: hotspot del sistema SAIC: 1 acceso, 0 spento, -1 non leggibile. */
    public static int hotspot() {
        try {
            ServiceLink l = hotLink;
            IBinder b = l == null ? null : l.binder();
            return b == null ? -1 : Rpc.callBool(b, HOT, HOT_GET) ? 1 : 0;
        } catch (Exception e) {
            return -1;
        }
    }

    public static void setHotspot(boolean on) throws Exception {
        ServiceLink l = hotLink;
        IBinder b = l == null ? null : l.binder();
        if (b == null) throw new IllegalStateException("servizio hotspot non collegato");
        Rpc.call(b, HOT, HOT_SET, p -> p.writeInt(on ? 1 : 0));
    }

    private static IBinder binder() {
        ServiceLink l = link;
        return l == null ? null : l.binder();
    }

    /** Luminosità 0-255, -1 se non leggibile. */
    public static int brightness() {
        try {
            IBinder b = binder();
            return b == null ? -1 : Rpc.callInt(b, GEN, GET_BRIGHTNESS);
        } catch (Exception e) {
            return -1;
        }
    }

    public static void setBrightness(int v) throws Exception {
        IBinder b = binder();
        if (b == null) throw new IllegalStateException("servizio impostazioni non collegato");
        int x = Math.max(0, Math.min(255, v));
        Rpc.call(b, GEN, SET_BRIGHTNESS, p -> p.writeInt(x));
    }

    /** Luminosità automatica: 1 accesa, 0 spenta, -1 non leggibile. */
    public static int autoBrightness() {
        try {
            IBinder b = binder();
            return b == null ? -1 : Rpc.callBool(b, GEN, GET_AUTO) ? 1 : 0;
        } catch (Exception e) {
            return -1;
        }
    }

    public static void setAutoBrightness(boolean on) throws Exception {
        IBinder b = binder();
        if (b == null) throw new IllegalStateException("servizio impostazioni non collegato");
        Rpc.call(b, GEN, SET_AUTO, p -> p.writeInt(on ? 1 : 0));
    }
}
