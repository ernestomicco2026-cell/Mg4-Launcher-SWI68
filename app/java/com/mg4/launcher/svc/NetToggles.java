// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;

/**
 * 1.1.0 (punto 7, issue SWI68 #50): Wi-Fi, Bluetooth, hotspot e dati mobili per la tendina dall'alto, con le API di
 * Android che il launcher (firma platform) può usare:
 * <ul>
 * <li>Wi-Fi: WifiManager.setWifiEnabled (CHANGE_WIFI_STATE);</li>
 * <li>Bluetooth: BluetoothAdapter.enable/disable (BLUETOOTH_ADMIN);</li>
 * <li>hotspot: come la tendina di sistema SAIC, con il servizio impostazioni (IHotspotService, vedi SysSettings): la
 * tendina SAIC non usa le API di Android per l'hotspot, e quelle di sistema chiederebbero classi nascoste;</li>
 * <li>dati mobili: TelephonyManager.setDataEnabled (MODIFY_PHONE_STATE), solo se Android vede una SIM pronta. Sulla
 * SWI68 la rete dati è della T-Box (la tendina SAIC la cambia con il suo servizio): di solito qui non c'è e resta
 * nascosta.</li>
 * </ul>
 * Ogni comando si rilegge dopo (fino a 6 s: Wi-Fi e hotspot ci mettono qualche secondo). Una voce che non cambia resta
 * nascosta fino al prossimo avvio del launcher. Solo dai thread di lavoro (le letture sono veloci, i comandi aspettano).
 * Log tendina.rete: voce, prima, comando, dopo.
 */
public final class NetToggles {
    public static final int WIFI = 0, BT = 1, HOTSPOT = 2, DATA = 3;
    private static final String[] NAMES = {"Wi-Fi", "Bluetooth", "hotspot", "dati mobili"};
    /** Voci che non hanno risposto a un comando: nascoste fino al prossimo avvio. */
    private static final boolean[] dead = new boolean[4];

    private NetToggles() {}

    public static String name(int kind) {
        return NAMES[kind];
    }

    public static boolean dead(int kind) {
        return dead[kind];
    }

    /** Stato: 1 acceso, 0 spento, -1 non leggibile / non disponibile su questa auto. */
    public static int state(Context ctx, int kind) {
        Context c = ctx.getApplicationContext();
        try {
            switch (kind) {
                case WIFI: {
                    android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getSystemService(Context.WIFI_SERVICE);
                    if (wm == null) return -1;
                    int s = wm.getWifiState();
                    return s == android.net.wifi.WifiManager.WIFI_STATE_ENABLED || s == android.net.wifi.WifiManager.WIFI_STATE_ENABLING ? 1
                            : s == android.net.wifi.WifiManager.WIFI_STATE_DISABLED || s == android.net.wifi.WifiManager.WIFI_STATE_DISABLING ? 0 : -1;
                }
                case BT: {
                    android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
                    if (a == null) return -1;
                    int s = a.getState();
                    return s == android.bluetooth.BluetoothAdapter.STATE_ON || s == android.bluetooth.BluetoothAdapter.STATE_TURNING_ON ? 1
                            : s == android.bluetooth.BluetoothAdapter.STATE_OFF || s == android.bluetooth.BluetoothAdapter.STATE_TURNING_OFF ? 0 : -1;
                }
                case HOTSPOT:
                    return SysSettings.hotspot();
                case DATA: {
                    android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
                    if (tm == null || tm.getPhoneType() == android.telephony.TelephonyManager.PHONE_TYPE_NONE
                            || tm.getSimState() != android.telephony.TelephonyManager.SIM_STATE_READY) return -1;
                    return tm.isDataEnabled() ? 1 : 0;
                }
                default:
                    return -1;
            }
        } catch (Throwable e) {
            return -1;
        }
    }

    /**
     * Comando con rilettura: true se lo stato riletto è quello voluto. Se no, la voce resta nascosta fino al prossimo
     * avvio. Da un thread di lavoro (aspetta fino a 6 s).
     */
    public static boolean set(Context ctx, int kind, boolean on) {
        Context c = ctx.getApplicationContext();
        int before = state(c, kind);
        String cmd = kind == WIFI ? "WifiManager.setWifiEnabled(" + on + ")" : kind == BT ? "BluetoothAdapter." + (on ? "enable()" : "disable()")
                : kind == HOTSPOT ? "IHotspotService.setTetheringEnabled(" + on + ") (servizio impostazioni SAIC)"
                : "TelephonyManager.setDataEnabled(" + on + ")";
        String err = null;
        try {
            switch (kind) {
                case WIFI: {
                    android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getSystemService(Context.WIFI_SERVICE);
                    if (wm == null || !wm.setWifiEnabled(on)) err = "rifiutato";
                    break;
                }
                case BT: {
                    android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
                    if (a == null || !(on ? a.enable() : a.disable())) err = "rifiutato";
                    break;
                }
                case HOTSPOT:
                    SysSettings.setHotspot(on);
                    break;
                case DATA: {
                    android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
                    tm.setDataEnabled(on);
                    break;
                }
                default:
                    return false;
            }
        } catch (Throwable e) {
            err = e.getClass().getSimpleName();
        }
        int after = before;
        if (err == null) {
            for (int i = 0; i < 12; i++) {   // fino a 6 s
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
                after = state(c, kind);
                if (after == (on ? 1 : 0)) break;
            }
        }
        boolean ok = err == null && after == (on ? 1 : 0);
        // 1.4.1 (punto 2, SWI68 #66): un comando rifiutato NON nasconde più la voce (prima restava nascosta fino al
        // prossimo avvio: il riquadro Wi-Fi spariva). Chi chiama decide il ripiego (impostazioni di sistema)
        Diag.put("tendina.rete", NAMES[kind] + " · prima " + txt(before) + " · comando " + cmd + (err != null ? " (" + err + ")" : "")
                + " · dopo " + txt(after) + " · " + (ok ? "ok" : "NON cambiato: la voce resta"));
        return ok;
    }

    private static String txt(int s) {
        return s == 1 ? "acceso" : s == 0 ? "spento" : "non leggibile";
    }

}
