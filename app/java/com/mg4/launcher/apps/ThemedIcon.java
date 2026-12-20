// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.apps;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 2.0.1 (regola «Icone col tema», issue #77): icona di un'app MG4 mostrata dal launcher.
 * <ul>
 *   <li>tema chiaro: l'icona chiara dal meta-data {@code mg4.icona_giorno} dell'app;</li>
 *   <li>tema scuro, o app senza meta-data (versione vecchia): android:icon, che è la scura;</li>
 *   <li>app di altri autori (AllGo, SAIC, app scelte dall'utente): icona originale, sempre.</li>
 * </ul>
 * App MG4 = pacchetti com.mg4.* e it.mg4.*: nel catalogo dello Store tutte le app con autore ernestomicco2026-cell
 * hanno uno di questi due prefissi (controllato sul catalogo del 20/12/2026).
 * Si legge ogni volta che si ridisegna: al cambio di tema la home si ricostruisce e le icone cambiano subito.
 */
public final class ThemedIcon {
    public static final String META = "mg4.icona_giorno";

    /** Esito della lettura, per la riga verifica.icone. */
    public static final class Pick {
        public final Drawable icon;
        public final boolean mg4, hasMeta, day;

        Pick(Drawable icon, boolean mg4, boolean hasMeta, boolean day) {
            this.icon = icon;
            this.mg4 = mg4;
            this.hasMeta = hasMeta;
            this.day = day;
        }

        /** true se è la variante giusta per il tema (o l'unica che c'è). */
        public boolean right() {
            return !mg4 || !day || hasMeta;
        }
    }

    // pacchetto → "chiara"/"scura"/"senza meta-data": cosa è stato mostrato con il tema in uso (per verifica.icone)
    private static final Map<String, String> SHOWN = new LinkedHashMap<>();
    private static boolean shownDay;

    private ThemedIcon() {}

    public static boolean isMg4(String pkg) {
        return pkg != null && (pkg.startsWith("com.mg4.") || pkg.startsWith("it.mg4."));
    }

    /** Icona da mostrare per pkg (cn = attività, se nota) con il tema in uso. Null se l'app non c'è. */
    public static Pick pick(Context c, String pkg, ComponentName cn, boolean day) {
        PackageManager pm = c.getPackageManager();
        boolean mg4 = isMg4(pkg);
        boolean hasMeta = false, failed = false;
        Drawable d = null;
        if (mg4) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA);
                int res = ai.metaData != null ? ai.metaData.getInt(META, 0) : 0;
                hasMeta = res != 0;
                if (hasMeta && day) {
                    try {
                        d = pm.getResourcesForApplication(ai).getDrawable(res, null);
                    } catch (Throwable e) {
                        failed = true;   // meta-data c'è ma l'icona chiara non si legge: si mostra la scura (variante sbagliata)
                    }
                }
            } catch (Throwable e) {
                hasMeta = false;
                d = null;
            }
        }
        if (d == null) {
            try {
                d = cn != null ? pm.getActivityIcon(cn) : pm.getApplicationIcon(pkg);
            } catch (Throwable e) {
                return null;
            }
        }
        if (mg4) note(pkg, day, !day ? "scura" : failed ? "sbagliata" : hasMeta ? "chiara" : "senza meta-data");
        return new Pick(d, mg4, hasMeta && !failed, day);
    }

    private static synchronized void note(String pkg, boolean day, String what) {
        if (shownDay != day) {
            SHOWN.clear();
            shownDay = day;
        }
        SHOWN.put(pkg, what);
    }

    /** Testo per verifica.icone: quante icone MG4 con la variante giusta, quali senza meta-data, quali sbagliate. */
    public static synchronized String summary() {
        int ok = 0, nNone = 0, nBad = 0;
        StringBuilder none = new StringBuilder(), bad = new StringBuilder();
        for (Map.Entry<String, String> e : SHOWN.entrySet()) {
            if ("senza meta-data".equals(e.getValue())) {
                none.append(nNone++ == 0 ? "" : ", ").append(e.getKey());
            } else if ("sbagliata".equals(e.getValue())) {
                bad.append(nBad++ == 0 ? "" : ", ").append(e.getKey());
            } else ok++;
        }
        return "tema " + (shownDay ? "chiaro" : "scuro") + " · app MG4 con la variante giusta " + ok
                + " · senza meta-data " + (nNone == 0 ? "0" : nNone + " (" + none + ")")
                + (nBad == 0 ? "" : " · variante sbagliata " + nBad + " (" + bad + ")");
    }

    /** Qualche icona MG4 con il meta-data mostrata nella variante sbagliata? */
    public static synchronized boolean anyWrong() {
        return SHOWN.containsValue("sbagliata");
    }

    public static synchronized boolean anyShown() {
        return !SHOWN.isEmpty();
    }
}
