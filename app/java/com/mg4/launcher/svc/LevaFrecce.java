// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
// Idea della telecamera delle frecce: PR #61 di lukeet332 (grazie). Codice riscritto da zero nella 2.0.1.
package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * 2.0.1 (punto 5): posizione della leva delle frecce come EVENTO dell'auto, per la telecamera laterale nel riquadro
 * ({@link com.mg4.launcher.ui.IndicatorCam}). Fonte: gestore «lamp» del CarService (CarLampManager), proprietà
 * {@link #PROPRIETA_LEVA}. Valori come {@link TurnSignal}: 0 spenta, 1 sinistra, 2 destra, 3 emergenza.
 * <p>
 * Come lavora: tutto il dialogo con il CarService passa da un thread suo («mg4-leva»), mai dal thread dello schermo.
 * Ogni {@link #ascolta} apre un «giro» numerato; {@link #smetti} lo chiude e alza il numero, così una risposta del
 * CarService che arriva tardi (collegamento di un giro già chiuso) viene riconosciuta e scartata. Se il gestore non
 * c'è o qualcosa non va, una riga nel log e IndicatorCam continua con la lettura lenta della proprietà di sistema.
 */
public final class LevaFrecce {
    /** Proprietà della leva nel CarService della MG4 (CarLampManager). */
    public static final int PROPRIETA_LEVA = 0x21409326;

    /** Chi vuole sapere della leva: riceve il valore sul thread dello schermo. */
    public interface Ascolto {
        void leva(int stato);
    }

    private static final Handler SCHERMO = new Handler(Looper.getMainLooper());
    private static Handler lavoro;

    // stato, toccato solo dal thread «mg4-leva» (tranne giro e collegata, letti anche da fuori)
    private static volatile int giro;
    private static volatile boolean collegata;
    private static volatile Ascolto chi;
    private static Object auto, gestore, richiamo;
    private static Class<?> tipoRichiamo;

    private LevaFrecce() {}

    private static synchronized Handler lavoro() {
        if (lavoro == null) {
            HandlerThread t = new HandlerThread("mg4-leva");
            t.setDaemon(true);
            t.start();
            lavoro = new Handler(t.getLooper());
        }
        return lavoro;
    }

    /** Inizia ad ascoltare la leva (se stava già ascoltando cambia solo chi riceve). */
    public static void ascolta(Context c, Ascolto a) {
        Context app = c.getApplicationContext();
        chi = a;
        lavoro().post(() -> {
            if (auto != null) return;   // giro già aperto
            int mio = ++giro;
            apri(app, mio);
        });
    }

    /** Smette di ascoltare e lascia il CarService. */
    public static void smetti() {
        chi = null;
        lavoro().post(() -> {
            giro++;
            chiudi();
        });
    }

    /** true se gli eventi della leva arrivano davvero (registrazione riuscita). */
    public static boolean inAscolto() {
        return collegata;
    }

    // ---- thread «mg4-leva» ------------------------------------------------------------------------------------------

    private static void apri(Context app, int mio) {
        try {
            Class<?> tipoAuto = Class.forName("android.car.Car");
            ServiceConnection sc = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName n, IBinder b) {
                    lavoro().post(() -> {
                        if (mio == giro) registra();
                    });
                }

                @Override
                public void onServiceDisconnected(ComponentName n) {
                    lavoro().post(() -> {
                        if (mio != giro) return;
                        collegata = false;
                        gestore = richiamo = null;
                        Diag.put("indicatore.eventi", "CarService perso: si torna alla lettura lenta");
                    });
                }
            };
            Object a = metodo(tipoAuto, "createCar", Context.class, ServiceConnection.class).invoke(null, app, sc);
            if (a == null) throw new IllegalStateException("CarService assente");
            auto = a;
            metodo(tipoAuto, "connect").invoke(a);
        } catch (Throwable e) {
            auto = null;
            Diag.put("indicatore.eventi", "eventi della leva non disponibili (" + motivo(e) + "): lettura lenta");
        }
    }

    private static void registra() {
        if (auto == null || collegata) return;
        try {
            Object g = metodo(auto.getClass(), "getCarManager", String.class).invoke(auto, "lamp");
            if (g == null) throw new IllegalStateException("gestore lamp assente");
            Class<?> tipo = Class.forName("android.car.hardware.CarLampManager$CarLampEventCallback");
            Object r = Proxy.newProxyInstance(tipo.getClassLoader(), new Class<?>[]{tipo}, (self, m, args) -> {
                switch (m.getName()) {
                    case "onChangeEvent":
                        if (args != null && args.length > 0) leggiEvento(args[0]);
                        return null;
                    case "hashCode":
                        return System.identityHashCode(self);
                    case "equals":
                        return args != null && args.length == 1 && args[0] == self;
                    case "toString":
                        return "leva frecce MG4";
                    default:
                        return null;   // onErrorEvent e altri: niente da fare
                }
            });
            metodo(g.getClass(), "registerCallback", tipo).invoke(g, r);
            gestore = g;
            richiamo = r;
            tipoRichiamo = tipo;
            collegata = true;
            Diag.put("indicatore.eventi", "eventi della leva attivi (CarLampManager, proprietà 0x" + Integer.toHexString(PROPRIETA_LEVA) + ")");
        } catch (Throwable e) {
            Diag.put("indicatore.eventi", "registrazione non riuscita (" + motivo(e) + "): lettura lenta");
        }
    }

    /** Evento del CarService (CarPropertyValue): si tiene solo la leva, e solo un numero intero. */
    private static void leggiEvento(Object valore) {
        if (valore == null) return;
        try {
            Object id = metodo(valore.getClass(), "getPropertyId").invoke(valore);
            if (!(id instanceof Integer) || (Integer) id != PROPRIETA_LEVA) return;
            Object v = metodo(valore.getClass(), "getValue").invoke(valore);
            if (!(v instanceof Integer)) return;
            int stato = (Integer) v;
            int mio = giro;
            SCHERMO.post(() -> {
                Ascolto a = chi;
                if (a != null && mio == giro) a.leva(stato);
            });
        } catch (Throwable ignored) {
            // evento illeggibile: si aspetta il prossimo (la lettura lenta resta comunque)
        }
    }

    private static void chiudi() {
        collegata = false;
        if (gestore != null && richiamo != null && tipoRichiamo != null) {
            try {
                metodo(gestore.getClass(), "unregisterCallback", tipoRichiamo).invoke(gestore, richiamo);
            } catch (Throwable ignored) {
            }
        }
        if (auto != null) {
            try {
                metodo(auto.getClass(), "disconnect").invoke(auto);
            } catch (Throwable ignored) {
            }
        }
        auto = gestore = richiamo = null;
        tipoRichiamo = null;
    }

    private static Method metodo(Class<?> c, String nome, Class<?>... tipi) throws NoSuchMethodException {
        return c.getMethod(nome, tipi);
    }

    private static String motivo(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t instanceof java.lang.reflect.InvocationTargetException) t = t.getCause();
        String m = t.getMessage();
        if (m != null && m.length() > 60) m = m.substring(0, 60);
        return t.getClass().getSimpleName() + (m == null ? "" : ": " + m);
    }
}
