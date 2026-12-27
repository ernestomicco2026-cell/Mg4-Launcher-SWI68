// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.apps;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import com.mg4.launcher.R;
import com.mg4.launcher.svc.Diag;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Elenco delle app: quelle dell'auto (componenti SAIC noti, con icone disegnate) e quelle
 * installate dall'utente (lette dal sistema, aggiornate a ogni installazione/disinstallazione).
 */
public final class AppCatalog {

    public static final class App {
        public final String label;
        public final ComponentName component;   // null = usa launchIntent
        public final Intent launchIntent;
        public final int iconRes;               // 0 = icona ridisegnata dall'originale
        public final boolean highlight;
        public final String packageName;

        App(String label, ComponentName cn, Intent li, int iconRes, boolean highlight, String pkg) {
            this.label = label;
            this.component = cn;
            this.launchIntent = li;
            this.iconRes = iconRes;
            this.highlight = highlight;
            this.packageName = pkg;
        }

        public Intent intent() {
            Intent i;
            Intent mg4 = component != null ? climaOverride(component.getPackageName()) : null;
            if (mg4 != null) {
                i = mg4;
            } else if (component != null) {
                i = new Intent(Intent.ACTION_MAIN).setComponent(component);
            } else {
                i = new Intent(launchIntent);
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            return i;
        }
    }

    /** App dell'auto, nell'ordine del launcher MG (componenti dal file app_pool_list dell'originale). */
    private static final String[][] CAR_APPS = {
            {"@app_vehicle", "com.saicmotor.hmi.vehiclesettings", "com.saicmotor.hmi.vehiclesettings.vehicleconfig.ui.VehicleSettingsActivity", "car"},
            {"@climate", "com.saicmotor.hmi.hvac", "com.saicmotor.hmi.hvac.HvacActivity", "fan"},
            {"@app_energy", "com.saicmotor.hmi.vehiclesettings", "com.saicmotor.hmi.vehiclesettings.chargemanagement.ui.ChargeManagementActivity", "bolt"},
            {"@app_consumption", "com.saicmotor.hmi.vehiclesettings", "com.saicmotor.hmi.vehiclesettings.energyconsumption.ui.EnergyConsumptionActivity", "chart"},
            {"@app_phone", "com.saicmotor.hmi.btcall", "com.saicmotor.hmi.btcall.BtCallActivity", "phone"},
            {"@src_radio", "com.saicmotor.hmi.radio", "com.saicmotor.hmi.radio.app.RadioHomeActivity", "radio"},
            {"@app_music", "com.saicmotor.hmi.music", "com.saicmotor.hmi.music.ui.activity.MusicActivity", "music"},
            {"@app_usb_video", "com.saicmotor.hmi.video", "com.saicmotor.hmi.video.ui.activity.UsbVideoActivity", "video"},
            {"@app_camera", "com.saicmotor.hmi.aroundview", "com.saicmotor.hmi.aroundview.AVMActivity", "cam360"},
            {"@app_settings", "com.saicmotor.hmi.systemsettings", "com.saicmotor.hmi.systemsettings.SettingsActivity", "gear"},
            {"@app_navigator", "@nav", "", "nav"},
            {"EV Route", "com.saicmotor.evrouting", "com.saicmotor.evrouting.view.MainActivity", "route"},
            {"Spotify", "com.saicmotor.mediacenter", "com.saicmotor.mediacenter.spotify.MainActivity", "wave"},
            {"Amazon Music", "com.saicmotor.onlinemedia.amazon.v2", "", "wave"},
            {"@app_weather", "com.saicmotor.weathers", "com.saicmotor.weathers.activity.MainActivity", "cloud"},
            {"@app_manual", "com.saicmotor.hmi.pdfreader", "com.saicmotor.hmi.pdfreader.QRcodeActivity", "book"},
            {"MG Touchpoint", "com.saic.saicmaintenance", "com.saic.saicmaintenance.module.maintaince.MaintaiceEp21Activity", "info"},
            {"@app_account", "com.saic.avnlogin", "com.saic.avnlogin.mvp.login.LoginActivity", "user"},
            {"@app_sos", "com.saicmotor.rescuecall", "com.saicmotor.rescuecall.module.ICallCenterAct", "sos"},
            // scorciatoie di Android (solo se l'attività esiste davvero sull'auto)
            {"@app_android_settings", "@android_settings", "", "android_settings"},
            {"@app_android_files", "@android_files", "", "folder"},
    };

    /** Gestori file possibili, nell'ordine in cui si cercano. */
    private static final String[] FILE_PACKAGES = {"com.android.documentsui", "com.mediatek.filemanager", "com.android.fileexplorer"};

    /** Navigatori possibili (dall'originale: Telenav, iGo, SAIC). */
    private static final String[] NAV_PACKAGES = {"com.telenav.app.arp", "com.nng.igo.primong", "com.saicmotor.navigation"};

    /** Pacchetti di sistema da non mostrare tra le app installate. */
    private static final String[] HIDDEN_PREFIX = {"com.saicmotor.", "com.saic.", "com.allgo.", "com.android.", "android",
            "com.yfve.", "com.mediatek.", "com.mtk.", "com.google.android.car", "com.telenav.", "com.nng."};

    private final Context ctx;
    private final PackageManager pm;

    public AppCatalog(Context c) {
        ctx = c.getApplicationContext();
        pm = ctx.getPackageManager();
        spm = pm;
    }

    public static int iconFor(Context c, String name) {
        return c.getResources().getIdentifier("ic_" + name, "drawable", c.getPackageName());
    }

    /** Etichetta: "@chiave" = testo tradotto (res/values-xx/strings.xml), altrimenti nome fisso (EV Route, Spotify...). */
    private String label(String l) {
        if (!l.startsWith("@")) return l;
        int id = ctx.getResources().getIdentifier(l.substring(1), "string", ctx.getPackageName());
        return id == 0 ? l.substring(1) : com.mg4.launcher.L.s(id);
    }

    /** Lingua cambiata: le etichette si rileggono alla prossima chiamata di carApps(). */
    public void refreshLabels() {
    }

    public List<App> carApps(String navPackageHint) {
        List<App> out = new ArrayList<>();
        for (String[] row : CAR_APPS) {
            String[] a = {label(row[0]), row[1], row[2], row[3]};
            int icon = iconFor(ctx, a[3]);
            if ("@nav".equals(a[1])) {
                Intent nav = navIntent(navPackageHint);
                if (nav != null) {
                    String pkg = nav.getComponent() != null ? nav.getComponent().getPackageName() : String.valueOf(nav.getPackage());
                    out.add(new App(a[0], null, nav, icon, false, pkg));
                }
                continue;
            }
            if ("@android_settings".equals(a[1]) || "@android_files".equals(a[1])) {
                Intent si = "@android_settings".equals(a[1]) ? androidSettingsIntent() : androidFilesIntent();
                if (si != null) out.add(new App(a[0], null, si, icon, false, targetPackage(si)));
                continue;
            }
            // 1.0.3: il ComponentName si crea solo con pacchetto e classe validi (prima: crash "class name is null")
            if (empty(a[1])) continue;
            ComponentName cn = empty(a[2]) ? null : new ComponentName(a[1], a[2]);
            if (cn != null && exists(cn)) {
                out.add(new App(a[0], cn, null, icon, false, a[1]));
            } else {
                Intent li = pm.getLaunchIntentForPackage(a[1]);
                if (li != null && !"bolt".equals(a[3]) && !"chart".equals(a[3])) {
                    out.add(new App(a[0], null, li, icon, false, a[1]));
                }
            }
        }
        return out;
    }

    private String sysDiag;

    /** Impostazioni di Android (com.android.settings), se l'attività esiste. */
    private Intent androidSettingsIntent() {
        Intent i = new Intent(android.provider.Settings.ACTION_SETTINGS).setPackage("com.android.settings");
        if (pm.resolveActivity(i, 0) == null) i = new Intent(android.provider.Settings.ACTION_SETTINGS);
        boolean ok = pm.resolveActivity(i, 0) != null;
        sysDiag = "impostazioni " + (ok ? "ok" : "assente");
        return ok ? i : null;
    }

    /** Gestore file dell'auto: DocumentsUI, MediaTek, File Explorer, oppure chi apre documenti. */
    private Intent androidFilesIntent() {
        Intent found = null;
        for (String p : FILE_PACKAGES) {
            Intent li = pm.getLaunchIntentForPackage(p);
            if (li != null) {
                found = li;
                break;
            }
            if ("com.android.documentsui".equals(p)) {
                ComponentName fa = new ComponentName(p, "com.android.documentsui.files.FilesActivity");
                if (exists(fa)) {
                    found = new Intent(Intent.ACTION_MAIN).setComponent(fa);
                    break;
                }
            }
        }
        if (found == null) {
            Intent od = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            Intent gc = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            if (pm.resolveActivity(od, 0) != null) found = od;
            else if (pm.resolveActivity(gc, 0) != null) found = gc;
        }
        String head = sysDiag == null ? "impostazioni ?" : sysDiag;
        Diag.put("app.sistema", head + ", file " + (found != null ? targetPackage(found) : "assente"));
        return found;
    }

    private String targetPackage(Intent i) {
        if (i.getComponent() != null) return i.getComponent().getPackageName();
        if (i.getPackage() != null) return i.getPackage();
        android.content.pm.ResolveInfo ri = pm.resolveActivity(i, 0);
        return ri != null && ri.activityInfo != null ? ri.activityInfo.packageName : "?";
    }

    /** Navigatori di terze parti installati sull'auto (Waze, Google Maps, OsmAnd, ...). */
    public List<App> otherNavApps(String mgNavPackage) {
        Set<String> pkgs = new java.util.LinkedHashSet<>();
        Collections.addAll(pkgs, "com.waze", "com.google.android.apps.maps", "com.google.android.apps.maps.auto",
                "net.osmand", "net.osmand.plus", "com.sygic.aura", "com.here.app.maps", "com.tomtom.gplay.navapp",
                "com.mapfactor.navigator", "cz.seznam.mapy");
        try {
            Intent geo = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=roma"));
            for (ResolveInfo ri : pm.queryIntentActivities(geo, 0)) pkgs.add(ri.activityInfo.packageName);
        } catch (Exception ignored) {
        }
        List<App> out = new ArrayList<>();
        for (String p : pkgs) {
            if (p.equals(mgNavPackage) || p.startsWith("com.saicmotor") || p.startsWith("com.telenav")
                    || p.startsWith("com.nng") || p.startsWith("com.tomtom.navigation")) continue;
            Intent li = pm.getLaunchIntentForPackage(p);
            if (li == null) continue;
            String label = p;
            try {
                label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0)));
            } catch (Exception ignored) {
            }
            out.add(new App(label, null, li, 0, false, p));
        }
        return out;
    }

    /**
     * 1.0.4 (issue #27): app installate che gestiscono la navigazione: i navigatori noti (anche ABRP), più tutte quelle che
     * aprono "geo:" o "google.navigation:". Esclusa la navigazione MG (è la scelta predefinita).
     */
    public List<App> navCandidateApps(String mgNavPackage) {
        Set<String> seen = new java.util.HashSet<>();
        List<App> out = new ArrayList<>();
        for (App a : otherNavApps(mgNavPackage)) if (seen.add(a.packageName)) out.add(a);
        Set<String> extra = new java.util.LinkedHashSet<>();
        Collections.addAll(extra, "com.iternio.abrpapp", "com.google.android.apps.maps");
        for (String uri : new String[]{"google.navigation:q=roma", "geo:0,0?q=roma"}) {
            try {
                for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri)), 0)) {
                    extra.add(ri.activityInfo.packageName);
                }
            } catch (Exception ignored) {
            }
        }
        for (String p : extra) {
            if (seen.contains(p) || p.equals(mgNavPackage) || p.startsWith("com.saicmotor") || p.equals(ctx.getPackageName())) continue;
            Intent li = pm.getLaunchIntentForPackage(p);
            if (li == null) continue;
            String label = p;
            try {
                label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0)));
            } catch (Exception ignored) {
            }
            seen.add(p);
            out.add(new App(label, null, li, 0, false, p));
        }
        return out;
    }

    /** 1.3.9 (punto 7): app di proiezione CarPlay/Android Auto conosciute (MG4CPlay di shihab e simili). */
    public static final String[] PROJECTION_PACKAGES = {"com.shihab.diplay.hudtest"};
    static final String[] PROJECTION_WORDS = {"carplay", "androidauto", "android auto", "mg4link", "cplay", "autokit", "carlink", "zlink"};

    /** true se il pacchetto o il nome fanno pensare a un'app di proiezione (CarPlay/Android Auto). */
    public static boolean isProjection(String pkg, String label) {
        for (String p : PROJECTION_PACKAGES) if (p.equals(pkg)) return true;
        String a = (pkg + " " + label).toLowerCase(Locale.ROOT);
        for (String w : PROJECTION_WORDS) if (a.contains(w)) return true;
        return false;
    }

    /** 1.3.9 (punto 7): app di proiezione avviabili e installate, in ordine alfabetico. */
    public List<App> projectionApps() {
        List<App> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (App a : userApps()) {
            if (a.packageName == null || !seen.add(a.packageName)) continue;
            if (isProjection(a.packageName, a.label)) out.add(a);
        }
        Collections.sort(out, (x, y) -> x.label.compareToIgnoreCase(y.label));
        return out;
    }

    public Intent navIntent(String hint) {
        List<String> candidates = new ArrayList<>();
        if (hint != null && !hint.isEmpty()) candidates.add(hint);
        Collections.addAll(candidates, NAV_PACKAGES);
        for (String p : candidates) {
            Intent i = pm.getLaunchIntentForPackage(p);
            if (i != null) return i;
        }
        return null;
    }

    private boolean exists(ComponentName cn) {
        try {
            ActivityInfo ai = pm.getActivityInfo(cn, 0);
            return ai != null && ai.enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** App installate dall'utente (DiPlay, Task Manager, ...), in ordine alfabetico. */
    public List<App> userApps() {
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(q, 0);
        List<App> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : list) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(ctx.getPackageName()) || hidden(pkg)) continue;
            String key = pkg + "/" + ri.activityInfo.name;
            if (!seen.add(key)) continue;
            String label = String.valueOf(ri.loadLabel(pm));
            boolean mine = pkg.toLowerCase(Locale.ROOT).contains("diplay") || label.toLowerCase(Locale.ROOT).contains("diplay")
                    || label.toLowerCase(Locale.ROOT).contains("task manager") || pkg.toLowerCase(Locale.ROOT).contains("taskmanager");
            out.add(new App(label, new ComponentName(pkg, ri.activityInfo.name), null, 0, mine, pkg));
        }
        App link = mg4Link();
        if (link != null && seen.add(link.packageName + "/" + link.component.getClassName())) out.add(link);
        final Collator col = Collator.getInstance(Locale.ITALY);
        Collections.sort(out, (x, y) -> {
            return col.compare(x.label, y.label);
        });
        Diag.put("app.installate", out.size());
        return out;
    }

    private String mg4LinkLog = "";

    /**
     * 1.1.0 (issue #54): MG4Link sostituisce l'app Android Auto dell'auto e ne tiene il pacchetto (com.allgo.app.androidauto):
     * per questo era esclusa, come tutte le app com.allgo. (app dell'auto). La si mostra solo se è davvero MG4Link (ha il
     * servizio del riquadro mappe, che l'Android Auto di serie non ha) e se ha una schermata da aprire: prima quella
     * LAUNCHER, altrimenti un'attività esportata delle impostazioni. L'Android Auto di serie resta nascosta.
     */
    private App mg4Link() {
        String pkg = "com.allgo.app.androidauto";
        String why;
        App app = null;
        if (com.mg4.launcher.svc.SimCar.on()) {   // auto simulata: voce finta, apre il launcher stesso
            return new App("MG4Link", new ComponentName(ctx, com.mg4.launcher.MainActivity.class), null, 0, false, pkg);
        }
        if (!com.mg4.launcher.ui.AaTile.available(ctx)) {
            why = "non mostrata (Android Auto di serie o MG4Link assente)";
        } else {
            ComponentName cn = null;
            try {
                Intent li = pm.getLaunchIntentForPackage(pkg);
                if (li != null) cn = li.getComponent();
                if (cn == null) {
                    PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES);
                    if (pi.activities != null) for (ActivityInfo ai : pi.activities) {
                        String n = ai.name.toLowerCase(Locale.ROOT);
                        if (ai.exported && ai.enabled && (n.contains("setting") || n.contains("impostazion") || n.contains("config"))) {
                            cn = new ComponentName(pkg, ai.name);
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            if (cn == null) {
                why = "MG4Link senza una schermata da aprire: non mostrata";
            } else {
                String label;
                try {
                    label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
                } catch (Exception e) {
                    label = "MG4Link";
                }
                app = new App(label, cn, null, 0, false, pkg);
                why = "mostrata · " + cn.getShortClassName();
            }
        }
        if (!why.equals(mg4LinkLog)) {   // una riga solo quando cambia
            mg4LinkLog = why;
            Diag.put("app.mg4link", why);
        }
        return app;
    }

    private static boolean hidden(String pkg) {
        for (String p : HIDDEN_PREFIX) {
            if (pkg.startsWith(p)) return true;
        }
        return false;
    }

    public Drawable originalIcon(App a) {
        try {
            if (a.component != null) return pm.getActivityIcon(a.component);
            return pm.getApplicationIcon(a.packageName);
        } catch (Exception e) {
            return ctx.getDrawable(R.drawable.ic_app);
        }
    }

    public App findByPackageHint(String... needles) {
        for (App a : userApps()) {
            String p = a.packageName.toLowerCase(Locale.ROOT), l = a.label.toLowerCase(Locale.ROOT);
            for (String n : needles) {
                if (p.contains(n) || l.contains(n)) return a;
            }
        }
        return null;
    }

    public boolean launch(App a) {
        if (!com.mg4.launcher.svc.Front.canTakeFront(ctx, "app aperta dall'utente (" + a.packageName + ")", true)) return false;   // 1.4.0
        // 2.0.1 (punto 3a): Energia e Consumi dall'elenco app → MG4 Energia se sostituisce l'originale
        String tab = a.component != null ? com.mg4.launcher.svc.EnergyApp.tabForComponent(a.component.getPackageName(), a.component.getClassName()) : null;
        if (tab != null && com.mg4.launcher.svc.EnergyApp.open(ctx, tab, "elenco app")) return true;
        try {
            ctx.startActivity(a.intent());
            return true;
        } catch (Exception e) {
            Diag.error("avvio " + a.label, e.toString());
            return false;
        }
    }

    private final java.util.Set<String> missingLogged = new java.util.HashSet<>();

    /**
     * Intent per aprire un'app originale: l'attività esatta se esiste, altrimenti l'attività principale del pacchetto
     * (su alcuni firmware SWI68 HvacActivity e ChargeManagementActivity non ci sono). Null se manca anche quella:
     * scritto una sola volta nella diagnostica.
     */
    private static volatile android.content.pm.PackageManager spm;

    /**
     * MG4 Clima installato: il clima si apre direttamente lì (prima si apriva l'app originale e si vedeva per un
     * istante prima di essere sostituita). MG4 Clima rimanda all'originale se la sostituzione è spenta.
     */
    static Intent climaOverride(String pkg) {
        if (!"com.saicmotor.hmi.hvac".equals(pkg) || spm == null) return null;
        Intent i = new Intent("com.mg4.clima.APRI").setPackage("com.mg4.clima").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            return spm.resolveActivity(i, 0) != null ? i : null;
        } catch (Exception e) {
            return null;
        }
    }

    static boolean empty(String s) {
        return s == null || s.trim().isEmpty();
    }

    public Intent resolveLaunch(String pkg, String cls) {
        spm = pm;
        // 1.0.3: senza pacchetto non c'è niente da aprire (pulsante disattivato, niente crash)
        if (empty(pkg)) return null;
        Intent mg4 = climaOverride(pkg);
        if (mg4 != null) return mg4;
        // 1.0.0: cls vuoto = attività principale del pacchetto (tasto 360 su un'app scelta dall'utente).
        // 1.0.3: il ComponentName si crea solo se pacchetto e classe ci sono (crash "class name is null" sulla SWI133)
        boolean hasCls = !empty(cls);
        try {
            Intent exact = hasCls ? new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(pkg, cls)) : null;
            if (exact != null && pm.resolveActivity(exact, 0) != null) return exact;
        } catch (Exception ignored) {
        }
        Intent li = null;
        try {
            li = pm.getLaunchIntentForPackage(pkg);
        } catch (Exception ignored) {
        }
        String key = pkg + "/" + cls;
        if ((hasCls || li == null) && missingLogged.add(key)) {
            Diag.put("app.mancante." + pkg.substring(pkg.lastIndexOf('.') + 1),
                    (hasCls ? cls.substring(cls.lastIndexOf('.') + 1) + " assente · " : "") + (li != null ? "si apre l'app principale" : "app non presente: pulsante disattivato"));
        }
        return li;
    }

    public boolean canLaunch(String pkg, String cls) {
        try {
            return resolveLaunch(pkg, cls) != null;
        } catch (Exception e) {
            Diag.error("app.verifica " + pkg, e.toString());
            return false;
        }
    }

    public boolean launchComponent(String pkg, String cls) {
        try {
            Intent i = resolveLaunch(pkg, cls);
            if (i == null) return false;
            if (!com.mg4.launcher.svc.Front.canTakeFront(ctx, "app aperta dall'utente (" + pkg + ")", true)) return false;   // 1.4.0
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            Diag.error("avvio " + pkg, e.toString());
            return false;
        }
    }
}
