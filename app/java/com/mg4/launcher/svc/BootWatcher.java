// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Avvio all'accensione (LOCKED_BOOT_COMPLETED / BOOT_COMPLETED). Controlla la scadenza dell'officina e registra i
 * tempi. Se il servizio di accessibilità è attivo, la sostituzione della home MG la fa lui (prima e senza
 * controlli periodici); altrimenti, come riserva, si guarda l'app in primo piano ogni 400 ms.
 */
public final class BootWatcher extends BroadcastReceiver {
    public static final String MG_HOME = "com.saicmotor.hmi.launcher";
    private static final long PERIOD_MS = 400, MAX_MS = 55_000;   // il limite di un receiver in background è 60 s

    private static volatile boolean running;

    /** Da chiamare quando l'utente apre apposta la home MG. */
    public static void userOpenedOriginal(Context c) {
        StartGuard.userOpenedOriginal(c);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        boolean locked = Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action);
        if (!locked && !Intent.ACTION_BOOT_COMPLETED.equals(action)) return;
        Context c = context.getApplicationContext();
        if (Firmware.wrong(c)) return;   // versione per SWI68 installata su un altro firmware: non si tocca nulla
        String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        Diag.put("avvio.boot", "ricevuto alle " + time + " (" + (locked ? "locked" : "normale") + ")"
                + " · " + (SystemClock.elapsedRealtime() / 1000) + " s dall'accensione");
        StartGuard.markBoot();
        BlackBox.start(c);   // 1.2.3
        Salvavita.avvia(c);
        BootAccessibility.ensureEnabled(c);
        // 0.8.7-beta: prima dello sblocco le impostazioni non sono leggibili; il lavoro si fa con BOOT_COMPLETED
        if (!StartGuard.unlocked(c)) {
            Diag.put("avvio.homeRipresa", "in attesa dello sblocco");
            return;
        }
        HomeMode.checkExpiry(c);
        HomeMode.diag(c);
        // 1.0.6 (issue #43): ripresa della sorgente a ogni accensione, anche se la home non passa dal launcher
        if (!locked) MediaClient.powerOnFromSystem("accensione (avvio di Android)");
        if (!HomeMode.active(c)) {
            Diag.put("avvio.homeRipresa", "no (" + HomeMode.reason(c) + ")");
            return;
        }
        if (StartGuard.a11yConnected) return;   // ci pensa il servizio di accessibilità
        // 2.0.0 (punto 2b): senza servizio di accessibilità la verifica la fa il receiver (solo lettura)
        if (!locked) new Thread(() -> {
            // 2.0.0: se nel frattempo si collega il servizio di accessibilità la riga la scrive lui, dopo apply
            SystemClock.sleep(8_000);
            if (!StartGuard.a11yConnected) HomeLock.verificaAvvio(c, "avvio di Android");
        }, "mg4-verifica").start();
        if (running) return;
        running = true;
        StartGuard.openWindow(c, "accensione (riserva)");
        PendingResult pending = goAsync();
        HandlerThread thread = new HandlerThread("mg4-boot");
        thread.start();
        Handler h = new Handler(thread.getLooper());
        long start = SystemClock.elapsedRealtime();
        h.post(new Runnable() {
            @Override
            public void run() {
                if (!StartGuard.a11yConnected) StartGuard.onForeground(c, StartGuard.topPackage(c));
                if (StartGuard.a11yConnected || !StartGuard.windowOpen() || SystemClock.elapsedRealtime() - start >= MAX_MS) {
                    running = false;
                    thread.quitSafely();
                    try {
                        pending.finish();
                    } catch (Throwable ignored) {
                    }
                    return;
                }
                h.postDelayed(this, PERIOD_MS);
            }
        });
    }
}
