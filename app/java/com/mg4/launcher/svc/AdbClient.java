// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;

/**
 * 1.3.9 (punto 4): voce «Debug ADB» delle impostazioni. Il launcher non tocca mai le proprietà dell'auto e non cambia
 * sharedUserId: chiede tutto a MG4 ADB (com.mg4.adb, utente di sistema) con il servizio descritto in
 * ProgettiMG4/ADB/Occorrente/consegne/0.1.0/API.md: azione com.mg4.adb.CONTROLLO, permesso di firma
 * com.mg4.adb.permission.CONTROLLO, descrittore com.mg4.adb.IControllo, codici FIRST_CALL_TRANSACTION + 0…3
 * (stato, usb, wifi, spegniTutto). Le chiamate che cambiano qualcosa aspettano la rilettura (6-8 s): sempre da un
 * thread di lavoro. Il Bundle torna con lo stato riletto. Mai l'IP nei log.
 */
public final class AdbClient {
    public static final String PKG = "com.mg4.adb", ACTION = "com.mg4.adb.CONTROLLO", DESC = "com.mg4.adb.IControllo";
    static final int STATO = IBinder.FIRST_CALL_TRANSACTION, USB = IBinder.FIRST_CALL_TRANSACTION + 1, WIFI = IBinder.FIRST_CALL_TRANSACTION + 2;

    public interface Cb {
        /** Sul thread principale: Bundle riletto (null se la chiamata non è riuscita) e motivo dell'errore. */
        void done(Bundle b, String err);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile IBinder binder;
    private static volatile boolean bound, busy;
    private static ServiceConnection conn;
    private static final java.util.List<Runnable> waiting = new java.util.ArrayList<>();
    /** Per le prove: servizio finto (null = vero). */
    static volatile IBinder testBinder;

    private AdbClient() {}

    public static boolean installed(Context c) {
        if (testBinder != null) return true;
        try {
            c.getPackageManager().getPackageInfo(PKG, 0);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Apre MG4 Store; l'extra dice quale scheda (lo Store di oggi apre la pagina principale). */
    public static boolean openStore(Context c) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage("com.mg4.store");
            if (i == null || !Front.canTakeFront(c, "Store (MG4 ADB)", true)) return false;   // 1.4.0
            i.putExtra("com.mg4.store.extra.APP", "adb").putExtra("com.mg4.store.extra.PACKAGE", PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    public static boolean openApp(Context c) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(PKG);
            if (i == null || !Front.canTakeFront(c, "MG4 ADB", true)) return false;   // 1.4.0
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Collegamento al servizio (una volta, resta finché le impostazioni sono aperte). */
    private static synchronized void ensure(Context c, Runnable then) {
        IBinder b = testBinder != null ? testBinder : binder;
        if (b != null && b.isBinderAlive()) {
            then.run();
            return;
        }
        waiting.add(then);
        if (bound) return;
        conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName n, IBinder s) {
                java.util.List<Runnable> w;
                synchronized (AdbClient.class) {
                    binder = s;
                    w = new java.util.ArrayList<>(waiting);
                    waiting.clear();
                }
                for (Runnable r : w) r.run();
            }

            @Override
            public void onServiceDisconnected(ComponentName n) {
                binder = null;
            }
        };
        try {
            bound = c.getApplicationContext().bindService(new Intent(ACTION).setPackage(PKG), conn, Context.BIND_AUTO_CREATE);
        } catch (Throwable e) {
            bound = false;
        }
        if (!bound) {
            java.util.List<Runnable> w = new java.util.ArrayList<>(waiting);
            waiting.clear();
            conn = null;
            for (Runnable r : w) r.run();   // binder resta null: chi chiama vede l'errore
            return;
        }
        // nessuna risposta entro 4 s: si sblocca chi aspetta
        MAIN.postDelayed(() -> {
            java.util.List<Runnable> w;
            synchronized (AdbClient.class) {
                w = new java.util.ArrayList<>(waiting);
                waiting.clear();
            }
            for (Runnable r : w) r.run();
        }, 4000);
    }

    /** Scollegamento (chiusura delle impostazioni). */
    public static synchronized void release(Context c) {
        if (bound && conn != null) {
            try {
                c.getApplicationContext().unbindService(conn);
            } catch (Throwable ignored) {
            }
        }
        bound = false;
        conn = null;
        binder = null;
        waiting.clear();
    }

    public static void stato(Context c, Cb cb) {
        call(c, STATO, false, 0, cb);
    }

    public static void usb(Context c, boolean on, Cb cb) {
        call(c, USB, on, 0, cb);
    }

    /** porta 0 = quella scelta in MG4 ADB. */
    public static void wifi(Context c, boolean on, Cb cb) {
        call(c, WIFI, on, 0, cb);
    }

    public static boolean busy() {
        return busy;
    }

    static void call(Context c, int code, boolean on, int port, Cb cb) {
        if (code != STATO) busy = true;
        ensure(c, () -> new Thread(() -> {
            IBinder b = testBinder != null ? testBinder : binder;
            Bundle out = null;
            String err = null;
            if (b == null) err = bound ? "servizio di MG4 ADB non risponde" : "MG4 ADB non collegabile (manca o permesso negato)";
            else {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESC);
                    if (code == USB) d.writeInt(on ? 1 : 0);
                    if (code == WIFI) {
                        d.writeInt(on ? 1 : 0);
                        d.writeInt(port);
                    }
                    b.transact(code, d, r, 0);
                    r.readException();
                    out = r.readInt() != 0 ? Bundle.CREATOR.createFromParcel(r) : null;
                    if (out == null) err = "risposta vuota";
                } catch (SecurityException e) {
                    err = "permesso negato (firma diversa da MG4 ADB?)";
                } catch (Throwable e) {
                    err = e.getClass().getSimpleName();
                } finally {
                    d.recycle();
                    r.recycle();
                }
            }
            if (code != STATO) {
                busy = false;
                String what = code == USB ? "usb" : "wifi";
                String esito = out == null ? "errore" : out.getString("esito", "?");
                String motivo = out == null ? err : out.getString("motivo", "");
                // mai l'IP nel log
                Diag.put("adb.launcher", what + " " + (on ? "acceso" : "spento") + " · esito " + esito + (motivo == null || motivo.isEmpty() ? "" : " · " + motivo));
            }
            final Bundle fb = out;
            final String fe = err;
            MAIN.post(() -> cb.done(fb, fe));
        }, "mg4-adb").start());
    }

    /** Testo per lo schermo "ip:porta" (null se manca l'IP o il Wi-Fi è spento). */
    public static String address(Bundle b) {
        if (b == null || !b.getBoolean("wifi")) return null;
        String ip = b.getString("ip", "");
        return ip == null || ip.isEmpty() ? null : ip + ":" + b.getInt("porta");
    }

    /** Per le prove. */
    static synchronized void resetForTest() {
        bound = false;
        conn = null;
        binder = null;
        busy = false;
        waiting.clear();
    }
}
