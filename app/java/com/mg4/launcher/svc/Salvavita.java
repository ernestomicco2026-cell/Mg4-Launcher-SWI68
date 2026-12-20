// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Salvavita dell'avvio sicuro: se il launcher non riesce a restare aperto (regola in {@link ViteBrevi}) la home MG si
 * riaccende e l'avvio sicuro resta sospeso, finché il launcher non torna a funzionare o l'utente non riaccende
 * l'opzione. Memoria «device protected»: si legge e si scrive anche prima dello sblocco di Android.
 */
public final class Salvavita {
    private static final String FILE = "mg4salvavita", SOSPESO = "scattato", VITE = "viteBrevi", ACCENSIONE = "accensione";
    private static boolean attivo;

    private Salvavita() {}

    private static SharedPreferences memoria(Context c) {
        Context a = c.getApplicationContext();
        return (a.isDeviceProtectedStorage() ? a : a.createDeviceProtectedStorageContext()).getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static int accensione(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    /** Da chiamare appena parte il processo, da qualunque ingresso. */
    public static synchronized void avvia(Context c) {
        if (attivo) return;
        attivo = true;
        final Context app = c.getApplicationContext();
        final Thread.UncaughtExceptionHandler android = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((filo, errore) -> {
            annota(app);
            if (android != null) android.uncaughtException(filo, errore);
        });
        // due minuti senza chiudersi: le vite brevi di prima non contano più (la sospensione invece resta)
        new Handler(Looper.getMainLooper()).postDelayed(() -> scrivi(app, 0), ViteBrevi.STABILE_MS);
    }

    private static void scrivi(Context c, int vite) {
        try {
            SharedPreferences m = memoria(c);
            // 2.0.0 (revisione): si scrive anche se cambia solo l'accensione, altrimenti in una nuova accensione il
            // conteggio resterebbe fermo a 1 (accensione salvata vecchia a ogni errore)
            int acc = accensione(c);
            if (m.getInt(VITE, 0) != vite || m.getInt(ACCENSIONE, -1) != acc) m.edit().putInt(VITE, vite).putInt(ACCENSIONE, acc).commit();
        } catch (Throwable e) {
            Diag.put("avvio.salvavita", "memoria non disponibile: " + e);
        }
    }

    private static void annota(Context c) {
        try {
            SharedPreferences m = memoria(c);
            long vissuto = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime();
            int vite = ViteBrevi.dopoErrore(m.getInt(VITE, 0), m.getInt(ACCENSIONE, 0), accensione(c), vissuto);
            scrivi(c, vite);
            if (!ViteBrevi.troppe(vite)) return;
            m.edit().putBoolean(SOSPESO, true).commit();
            HomeLock.release(c, "salvavita: il launcher si è chiuso " + vite + " volte di fila");
        } catch (Throwable e) {
            android.util.Log.w("MG4Launcher", "salvavita", e);
        }
    }

    /** Avvio sicuro sospeso? Se la memoria non si legge, no. */
    public static boolean sospeso(Context c) {
        try {
            return memoria(c).getBoolean(SOSPESO, false);
        } catch (Throwable e) {
            return false;
        }
    }

    /** Il launcher funziona, o l'utente ha riacceso l'opzione: si riparte puliti. */
    public static void riparti(Context c) {
        try {
            memoria(c).edit().clear().apply();
        } catch (Throwable e) {
            Diag.put("avvio.salvavita", "azzeramento non riuscito: " + e);
        }
    }
}
