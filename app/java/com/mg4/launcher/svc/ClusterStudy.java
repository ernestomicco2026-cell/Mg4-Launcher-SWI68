// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

/**
 * 1.4.1 (punto 7, regola di Ernesto: prima si studia, poi si sviluppa): STUDIO IN SOLA LETTURA della mappa e delle
 * indicazioni sul quadro strumenti. Nessun comando, niente disegnato sul quadro, nessuna scrittura: solo letture e log.
 * Le idee vengono da MG4Link (AGPL-3.0) e MG4Dash (GPLv3): il loro codice NON si copia, qui solo API di Android e servizi
 * dell'auto, codice nostro. Sulle auto c'è l'app SAIC com.saicmotor.hmi.clusterprojection (file
 * clusterinteraction_eh32_*_P.apk, «ClusterInteraction») che si collega ad AllGo (repository.allgo.RemoteUiRepository) per
 * portare CarPlay/Android Auto sul quadro.
 * <p>
 * Una volta per avvio del launcher, con il telefono collegato, si scrive studio.quadro: pacchetto, versione e file delle app
 * «cluster», servizi e ricevitori esportati con le loro azioni (dumpsys package), chi è collegato ai loro servizi
 * (dumpsys activity services: AllGo?), le sessioni media pubbliche (solo i nomi dei pacchetti, mai titoli) e se sullo
 * schermo del quadro c'è una finestra della proiezione (dumpsys window). NESSUN comando, nessuna scrittura, nessun dato
 * personale. Ogni lettura ha un tempo massimo; se qualcosa non va si scrive il motivo e basta.
 */
public final class ClusterStudy {
    private static volatile boolean doneStart, donePhone;
    static final String PKG = "com.saicmotor.hmi.clusterprojection";
    static final String ADAPTER = "com.saicmotor.adapterservice";

    private ClusterStudy() {}

    /** Una volta per avvio del launcher (fase «avvio»). */
    public static void atStart(Context c) {
        if (doneStart) return;
        doneStart = true;
        run(c, "avvio");
    }

    /** Telefono collegato (CarPlay o Android Auto): di nuovo, una volta per avvio (fase «telefono»). */
    public static void maybeRun(Context c) {
        if (donePhone) return;
        donePhone = true;
        run(c, "telefono collegato");
    }

    private static void run(Context c, String phase) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            String[] keys = {"studio.quadro.schermi", "studio.quadro.zona", "studio.quadro.permessi", "studio.quadro.pagina",
                    "studio.quadro.adapter", "studio.quadro.app", "studio.quadro.allgo"};
            for (int i = 0; i < keys.length; i++) {
                String v;
                try {
                    v = part(app, i);
                } catch (Throwable e) {
                    v = "non riuscito (" + e.getClass().getSimpleName() + ")";
                }
                if (v.length() > 1500) v = v.substring(0, 1500) + "…";
                Diag.put(keys[i], phase + " · " + v);
            }
            Diag.put("studio.quadro.fase", phase + " · fatto (righe studio.quadro.*; dalla 2.0.2 studio.quadro è il riassunto del punto 8)");
        }, "mg4-studio-quadro").start();
    }

    private static String part(Context c, int i) {
        switch (i) {
            case 0: return displays(c);
            case 1: return freeZone(c);
            case 2: return windowPermissions(c);
            case 3: return page();
            case 4: return adapter(c);
            case 5: return study(c);
            default: return allgo(c);
        }
    }

    // ---- 1) schermi ----------------------------------------------------------------------------------------------------
    static String displays(Context c) {
        android.hardware.display.DisplayManager dm = (android.hardware.display.DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) return "DisplayManager assente";
        StringBuilder sb = new StringBuilder();
        Integer cluster = null;
        for (android.view.Display d : dm.getDisplays()) {
            android.util.DisplayMetrics m = new android.util.DisplayMetrics();
            d.getRealMetrics(m);
            int type = -1;
            try {
                type = (Integer) android.view.Display.class.getMethod("getType").invoke(d);
            } catch (Throwable ignored) {
            }
            String tn = type == 1 ? "interno" : type == 2 ? "HDMI" : type == 3 ? "Wi-Fi" : type == 4 ? "overlay" : type == 5 ? "virtuale" : String.valueOf(type);
            sb.append(sb.length() == 0 ? "" : " | ").append("id ").append(d.getDisplayId()).append(" «").append(d.getName()).append("» ").append(tn)
                    .append(' ').append(m.widthPixels).append('×').append(m.heightPixels).append(" dpi ").append(m.densityDpi)
                    .append(" stato ").append(d.getState() == android.view.Display.STATE_ON ? "acceso" : d.getState() == android.view.Display.STATE_OFF ? "spento" : String.valueOf(d.getState()));
            if (cluster == null && d.getDisplayId() != 0 && type == 1) cluster = d.getDisplayId();
        }
        return sb + " · quadro: " + (cluster == null ? "nessuno schermo interno oltre lo 0" : "schermo " + cluster);
    }

    // ---- 2) zona libera (solo calcolata, nessuna finestra) -------------------------------------------------------------
    static String freeZone(Context c) {
        android.view.Display d = ClusterModule.display(c);
        if (d == null) return "nessuno schermo 1";
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        d.getRealMetrics(m);
        int w = m.widthPixels, h = m.heightPixels;
        int[] z = zone(w, h);
        return "quadro " + w + "×" + h + " · zona libera stimata a destra dei quadranti: quadrato " + z[2] + "×" + z[3] + " in [" + z[0] + "," + z[1]
                + "] (calcolata dalla misura, nessuna finestra aperta) · il modulo del launcher usa già 260×260 in alto a sinistra";
    }

    /** Quadrato alto quanto il quadro, a destra (stima dalla sola misura): {x, y, lato, lato}. */
    static int[] zone(int w, int h) {
        int side = Math.min(w, h);
        return new int[]{Math.max(0, w - side), 0, side, side};
    }

    // ---- 3) permessi per una finestra sul quadro (controllo, senza aprirla) -------------------------------------------
    static String windowPermissions(Context c) {
        boolean overlay;
        try {
            overlay = android.provider.Settings.canDrawOverlays(c);
        } catch (Throwable e) {
            overlay = false;
        }
        boolean internal = c.checkSelfPermission("android.permission.INTERNAL_SYSTEM_WINDOW") == PackageManager.PERMISSION_GRANTED;
        boolean saw = c.checkSelfPermission("android.permission.SYSTEM_ALERT_WINDOW") == PackageManager.PERMISSION_GRANTED;
        return "finestra sopra le app (TYPE_APPLICATION_OVERLAY): " + (overlay ? "sì" : "no") + " · SYSTEM_ALERT_WINDOW " + (saw ? "sì" : "no")
                + " · INTERNAL_SYSTEM_WINDOW " + (internal ? "sì" : "no") + " · nessuna finestra aperta";
    }

    // ---- 4) pagina del quadro ------------------------------------------------------------------------------------------
    static String page() {
        Object[] t = ClusterModule.tabNow();
        int v = (Integer) t[0];
        return v == Integer.MIN_VALUE ? "non leggibile (" + t[1] + ")" : v + " = " + ClusterModule.tabName(v) + " (" + t[1] + ")";
    }

    // ---- 5) servizio com.saicmotor.adapterservice ----------------------------------------------------------------------
    static String adapter(Context c) {
        StringBuilder sb = new StringBuilder();
        PackageInfo pi;
        try {
            pi = c.getPackageManager().getPackageInfo(ADAPTER, PackageManager.GET_SERVICES | PackageManager.GET_PERMISSIONS);
        } catch (Throwable e) {
            return "assente";
        }
        sb.append("presente ").append(pi.versionName);
        android.content.pm.ServiceInfo map = null, gen = null;
        if (pi.services != null) for (android.content.pm.ServiceInfo s : pi.services) {
            if (s.name.endsWith(".MapService")) map = s;
            if (s.name.endsWith(".GeneralService")) gen = s;
        }
        sb.append(" · MapService ").append(svc(map)).append(" · GeneralService ").append(svc(gen));
        if (pi.permissions != null) {
            StringBuilder p = new StringBuilder();
            for (android.content.pm.PermissionInfo x : pi.permissions) p.append(p.length() == 0 ? "" : ", ").append(x.name.replace(ADAPTER + ".", ""));
            if (p.length() > 0) sb.append(" · permessi dichiarati: ").append(p);
        }
        // binding SOLO ad auto ferma in P (scelta di Ernesto dell'11/12), senza crearlo (flag 0) e senza chiamare niente
        if (map == null) sb.append(" · collegamento: niente da provare");
        else if (SafetyPause.parked() != 1) sb.append(" · collegamento: non provato (auto non ferma in P)");
        else sb.append(" · collegamento: ").append(tryBind(c, new android.content.ComponentName(ADAPTER, map.name)));
        return sb.toString();
    }

    private static String svc(android.content.pm.ServiceInfo s) {
        if (s == null) return "assente";
        return (s.exported ? "esportato" : "non esportato") + (s.permission == null ? "" : " [permesso " + s.permission + "]");
    }

    /** bindService senza BIND_AUTO_CREATE: riesce solo se il servizio gira già; poi solo il nome dell'interfaccia e via. */
    static String tryBind(Context c, android.content.ComponentName cn) {
        final String[] res = {null};
        final Object lock = new Object();
        android.content.ServiceConnection conn = new android.content.ServiceConnection() {
            @Override
            public void onServiceConnected(android.content.ComponentName n, android.os.IBinder b) {
                String d;
                try {
                    d = b == null ? "?" : b.getInterfaceDescriptor();
                } catch (Throwable e) {
                    d = "descrittore non letto";
                }
                synchronized (lock) {
                    res[0] = "riuscito · interfaccia " + d;
                    lock.notifyAll();
                }
            }

            @Override
            public void onServiceDisconnected(android.content.ComponentName n) {
            }
        };
        boolean ok;
        try {
            ok = c.bindService(new android.content.Intent().setComponent(cn), conn, 0);
        } catch (SecurityException e) {
            return "rifiutato (" + e.getMessage() + ")";
        } catch (Throwable e) {
            return "non riuscito (" + e.getClass().getSimpleName() + ")";
        }
        if (!ok) return "bindService ha risposto no";
        synchronized (lock) {
            try {
                if (res[0] == null) lock.wait(2000);
            } catch (InterruptedException ignored) {
            }
        }
        try {
            c.unbindService(conn);
        } catch (Throwable ignored) {
        }
        return res[0] != null ? res[0] : "accettato ma servizio non avviato (senza BIND_AUTO_CREATE non si avvia)";
    }

    // ---- 7) AllGo: cosa si può leggere (solo nomi, mai contenuti) -------------------------------------------------------
    static String allgo(Context c) {
        StringBuilder sb = new StringBuilder();
        for (String p : new String[]{"com.allgo.carplay.service", "com.allgo.app.androidauto"}) {
            String dump = SysWindows.dump("package", new String[]{p}, 1500);
            java.util.Set<String> a = actions(dump);
            sb.append(sb.length() == 0 ? "" : " | ").append(p).append(": ").append(dump == null ? "non letto" : a.isEmpty() ? "nessuna azione pubblica" : "azioni " + a);
        }
        String media = SysWindows.dump("media_session", new String[0], 1500);
        sb.append(" · sessioni media: ").append(sessions(media));
        sb.append(" · notifiche: il launcher non è un ascoltatore di notifiche (non lette)");
        return sb.toString();
    }

    /** 6) app del quadro (clusterprojection / clusterinteraction). */
    static String study(Context c) {
        StringBuilder sb = new StringBuilder();
        PackageManager pm = c.getPackageManager();
        java.util.List<String> pkgs = new java.util.ArrayList<>();
        try {
            for (PackageInfo p : pm.getInstalledPackages(0)) {
                String src = p.applicationInfo == null ? "" : String.valueOf(p.applicationInfo.sourceDir);
                if (p.packageName.contains("cluster") || src.contains("cluster")) {
                    pkgs.add(p.packageName);
                    sb.append(sb.length() == 0 ? "" : " | ").append(p.packageName).append(' ').append(p.versionName)
                            .append(" (").append(src.substring(src.lastIndexOf('/') + 1)).append(')');
                }
            }
        } catch (Throwable e) {
            sb.append("elenco app non letto (").append(e.getClass().getSimpleName()).append(')');
        }
        if (pkgs.isEmpty()) return "nessuna app «cluster» installata · " + sb;
        for (String p : pkgs) sb.append(" · ").append(p).append(": ").append(exported(c, p));
        String act = SysWindows.dump("activity", new String[]{"services", PKG}, 1500);
        sb.append(" · collegati ai servizi: ").append(bindings(act));
        String media = SysWindows.dump("media_session", new String[0], 1500);
        sb.append(" · sessioni media: ").append(sessions(media));
        String win = SysWindows.dump("window", new String[]{"windows"}, 1500);
        sb.append(" · sul quadro: ").append(onCluster(win));
        String s = sb.toString();
        return s.length() > 1800 ? s.substring(0, 1800) + "…" : s;
    }

    /** Servizi, ricevitori e attività esportati con permesso, e le azioni dichiarate (da dumpsys package). */
    static String exported(Context c, String p) {
        StringBuilder sb = new StringBuilder();
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(p, PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS | PackageManager.GET_ACTIVITIES);
            if (pi.activities != null) for (android.content.pm.ActivityInfo a : pi.activities) if (a.exported)
                sb.append(sb.length() == 0 ? "" : ", ").append("attività ").append(shortName(a.name, p));
            if (pi.services != null) for (android.content.pm.ServiceInfo s : pi.services) if (s.exported)
                sb.append(sb.length() == 0 ? "" : ", ").append("servizio ").append(shortName(s.name, p))
                        .append(s.permission == null ? "" : " [" + shortName(s.permission, p) + "]");
            if (pi.receivers != null) for (android.content.pm.ActivityInfo r : pi.receivers) if (r.exported)
                sb.append(sb.length() == 0 ? "" : ", ").append("ricevitore ").append(shortName(r.name, p));
        } catch (Throwable e) {
            sb.append("non letto (").append(e.getClass().getSimpleName()).append(')');
        }
        String dump = SysWindows.dump("package", new String[]{p}, 1500);
        java.util.Set<String> actions = actions(dump);
        return (sb.length() == 0 ? "niente di esportato" : sb) + (actions.isEmpty() ? "" : " · azioni " + actions);
    }

    /** Azioni dei filtri (righe «Action: "…"») di un dumpsys package, al massimo 15. */
    static java.util.Set<String> actions(String dump) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        if (dump == null) return out;
        for (String l : dump.split("\n")) {
            int i = l.indexOf("Action: \"");
            if (i < 0) continue;
            int z = l.indexOf('"', i + 9);
            if (z > i) out.add(l.substring(i + 9, z));
            if (out.size() >= 15) break;
        }
        return out;
    }

    /** Pacchetti dei client collegati (righe «ConnectionRecord{… pkg/…}» o «client=… pkg») di dumpsys activity services. */
    static String bindings(String dump) {
        if (dump == null) return "non letto";
        java.util.Set<String> out = new java.util.TreeSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(com\\.[a-z0-9_.]+)/").matcher(dump);
        while (m.find() && out.size() < 10) {
            String p = m.group(1);
            if (!p.equals(PKG)) out.add(p);
        }
        boolean allgo = false;
        for (String p : out) if (p.startsWith("com.allgo")) allgo = true;
        return (out.isEmpty() ? "nessuno" : String.valueOf(out)) + " · AllGo collegata: " + (allgo ? "sì" : "no");
    }

    /** Pacchetti delle sessioni media (solo i nomi, mai titoli né metadati). */
    static String sessions(String dump) {
        if (dump == null) return "non lette";
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (String l : dump.split("\n")) {
            int i = l.indexOf("package=");
            if (i < 0) continue;
            String p = l.substring(i + 8).trim().split("[ ,]")[0];
            if (!p.isEmpty()) out.add(p);
            if (out.size() >= 10) break;
        }
        return out.isEmpty() ? "nessuna" : String.valueOf(out);
    }

    /** Finestre della proiezione sul quadro (display diverso da 0) in dumpsys window windows. */
    static String onCluster(String dump) {
        if (dump == null) return "non letto";
        StringBuilder sb = new StringBuilder();
        int display = 0;
        for (String l : dump.split("\n")) {
            String t = l.trim();
            int d = t.indexOf("mDisplayId=");
            if (d >= 0) {
                try {
                    display = Integer.parseInt(t.substring(d + 11).split("[ ]")[0]);
                } catch (Throwable ignored) {
                }
            }
            if (t.startsWith("Window #") && display != 0 && (t.contains("cluster") || t.contains("allgo") || t.contains("Projection"))) {
                int a = t.indexOf('{'), z = t.lastIndexOf('}');
                String name = a >= 0 && z > a ? t.substring(a + 1, z) : t;
                String[] parts = name.split(" ");
                sb.append(sb.length() == 0 ? "" : ", ").append(parts[parts.length - 1]).append(" (schermo ").append(display).append(')');
            }
        }
        return sb.length() == 0 ? "nessuna finestra di proiezione trovata" : sb.toString();
    }

    private static String shortName(String n, String p) {
        return n == null ? "?" : n.startsWith(p) ? n.substring(p.length()) : n;
    }
}
