// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 2.0.3 (Regola tema dal launcher, punto 4): oltre a UiModeManager, a ogni cambio di tema il launcher scrive
 * Settings.Global «mg4_tema» = «giorno» o «notte», così tutte le app MG4 cambiano insieme al launcher. Quando smette di
 * decidere (officina, home MG tornata predefinita, launcher disattivato o in disinstallazione) scrive «». Nel manifest
 * il meta-data mg4.tema_fonte = 1.
 */
public final class ThemeKey {
    private ThemeKey() {
    }

    private static volatile Boolean lastDay;
    private static volatile String lastWrite = "non ancora scritta";
    private static volatile boolean writeOk = true;

    /** Tema deciso dal launcher (DayNight), da scrivere nella chiave se il launcher decide. */
    public static void decided(Context c, boolean day, String why) {
        lastDay = day;
        sync(c, why);
    }

    /** Ricontrolla la chiave (cambio della home, officina, disinstallazione). */
    public static void sync(Context ctx, String why) {
        Context c = ctx.getApplicationContext();
        boolean deciding;
        try {
            deciding = HomeMode.active(c);
        } catch (Throwable e) {
            deciding = false;
        }
        String want = ThemeKeyRule.value(deciding, lastDay);
        String cur = read(c);
        String at = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        if (ThemeKeyRule.shouldWrite(cur, want)) {
            try {
                android.provider.Settings.Global.putString(c.getContentResolver(), ThemeKeyRule.KEY, want);
                writeOk = want.equals(read(c));
                lastWrite = "scritta «" + want + "» alle " + at + " (" + why + ")" + (writeOk ? "" : " · NON riletta uguale");
            } catch (Throwable e) {
                writeOk = false;
                lastWrite = "non scritta alle " + at + ": " + e.getClass().getSimpleName() + " (manca WRITE_SECURE_SETTINGS?)";
            }
            Diag.put("tema.chiave", lastWrite + (deciding ? "" : " · il launcher non decide il tema (" + HomeMode.reason(c) + "): le app seguono il sistema"));
        }
        verify(c, deciding, want);
    }

    /** Disinstallazione: il launcher smette di decidere. */
    public static void clear(Context c, String why) {
        try {
            android.provider.Settings.Global.putString(c.getContentResolver(), ThemeKeyRule.KEY, ThemeKeyRule.NONE);
            Diag.put("tema.chiave", "scritta «» (" + why + ")");
        } catch (Throwable e) {
            Diag.put("tema.chiave", "non svuotata: " + e.getClass().getSimpleName());
        }
    }

    static String read(Context c) {
        try {
            String v = android.provider.Settings.Global.getString(c.getContentResolver(), ThemeKeyRule.KEY);
            return v == null ? "" : v;
        } catch (Throwable e) {
            return "";
        }
    }

    private static void verify(Context c, boolean deciding, String want) {
        String cur = read(c);
        boolean same = cur.equals(want);
        Diag.put("verifica.tema", (same && writeOk ? "✓ " : "✗ ") + "chiave " + ThemeKeyRule.KEY + " = «" + cur + "»"
                + " · tema deciso " + (lastDay == null ? "non ancora" : lastDay ? "giorno" : "notte")
                + " · il launcher " + (deciding ? "decide il tema" : "non decide (" + HomeMode.reason(c) + ")")
                + " · uguale a quanto deve scrivere: " + (same ? "sì" : "no") + " · ultima scrittura " + lastWrite
                + " · meta-data mg4.tema_fonte = 1");
    }
}
