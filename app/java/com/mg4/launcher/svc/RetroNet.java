package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import com.mg4.launcher.ui.Cam360;

/**
 * 1.3.8 (punto 6): rete di sicurezza della retromarcia. Regola di sempre: in retromarcia una telecamera deve SEMPRE
 * comparire. Se 1,5 s (1.3.8: 3 s) dopo l'inserimento della R davanti non c'è nessuna app delle telecamere (originale, MG4 Vista,
 * com.drivehub.kamera, com.mg4mod.view360, retrocamera originale), il launcher apre direttamente la schermata della
 * telecamera originale (AVMActivity), senza toccare i ricevitori di altre app. Mai sopra una telecamera già aperta, una
 * sola apertura per retromarcia. Log retro.reteSicurezza (motivo, app aperta, ms).
 * <p>
 * Il launcher NON riaccende ricevitori spenti da altre app: scrive chi risponde davvero alla R (retro.chiRisponde) e lo
 * stato dei ricevitori dell'originale; Android non registra quale app li ha spenti, quindi si elencano le app 360
 * sostitutive installate. Controllo verifica.retromarcia.
 * <p>
 * La marcia arriva dagli avvisi del servizio dell'auto (VehicleEvents), quindi funziona anche con il launcher in secondo
 * piano (la lettura ogni 2 s del launcher si ferma quando non è visibile).
 */
public final class RetroNet {
    // 1.3.9 (punto 8): 1,5 s invece di 3 (nei log con CarPlay davanti la telecamera è arrivata a 5,6 s)
    // 1.4.1 (punto 10a): primo controllo dopo l'apertura a 1 s (prima 2,5 s), poi ogni 500 ms
    static final long WAIT_MS = 1500, AFTER_MS = 1000, EXTRA_MS = 1500;
    private static volatile boolean extended;
    /** Per le prove: app 360 sostitutiva installata (null = si legge davvero). */
    static volatile java.util.function.Supplier<String> testSubstitute;

    /** Prima app 360 sostitutiva installata (MG4 Vista, app di altri), o null. */
    static String substitute(Context c) {
        java.util.function.Supplier<String> t = testSubstitute;
        if (t != null) return t.get();
        try {
            for (String[] k : Cam360.KNOWN) if (Cam360.installed(c, k[0])) return k[0];
        } catch (Throwable ignored) {
        }
        return null;
    }
    static final int REVERSE = 2;

    private static volatile Context app;
    private static volatile Handler h;
    private static volatile boolean reversing, opened;
    private static volatile long reverseAt;
    private static volatile String responder = "", lastResponderLogged = "", lastResult = "";
    /** 1.4.1: all'ultima retromarcia una telecamera è comparsa davanti (anche aperta dalla rete). */
    private static volatile boolean cameraSeen;
    private static volatile int reverses, nets;
    /** Per le prove: app davanti finta, apertura finta. */
    static volatile java.util.function.Supplier<String> testTop;
    static volatile java.util.function.Predicate<Intent> testStart;

    private RetroNet() {}

    public static synchronized void start(Context c) {
        if (h != null) return;
        app = c.getApplicationContext();
        HandlerThread t = new HandlerThread("mg4-retro-rete");
        t.start();
        h = new Handler(t.getLooper());
        VehicleEvents.add(new VehicleEvents.Listener() {
            @Override
            public void onGear(int gear, long at) {
                Handler hh = h;
                if (hh != null) hh.post(() -> gear(gear));
            }
        });
    }

    static String top(Context c) {
        java.util.function.Supplier<String> t = testTop;
        return t != null ? t.get() : StartGuard.topPackage(c);
    }

    /** App delle telecamere: 1.4.0 elenco unico (Cameras). */
    static boolean isCamera(Context c, String pkg) {
        return Cameras.isCamera(c, pkg);
    }

    /**
     * 1.4.1 (punto 10a): passo della correzione. Finché la leva è in R e davanti NON c'è una telecamera la rete continua a
     * correggere (prima si arrendeva dopo 3 tentativi: auto 3ee12c94, 11/12, quasi 8 s in R senza telecamera). Tetto di
     * sicurezza solo per una R «bloccata» (lettura della marcia ferma): 3 minuti.
     */
    static final long FIX_MS = 500, FIX_MAX_MS = 180_000;
    /** Per le prove: launcher tolto da davanti (finto). */
    static volatile java.util.function.BooleanSupplier testMoveBack;
    /** 1.4.1: launcher davanti sopra la telecamera in R (per controllo.retromarcia): volte e durata massima. */
    private static volatile int overTimes;
    private static volatile long overMaxMs, overSince;
    /** 1.4.1: una correzione alla volta (la rete dopo l'apertura e il launcher venuto davanti usano lo stesso giro). */
    private static volatile boolean fixing;

    static void gear(int g) {
        Front.noteGear(g);   // 1.4.0: la regola «mai sopra una telecamera» conosce l'uscita dalla R
        Context c = app;
        Handler hh = h;
        if (c == null || hh == null) return;
        if (g == REVERSE && !reversing) {
            // 1.4.1 (punto 10a): la telecamera delle frecce si chiude subito all'avviso della R (prima solo dalla lettura
            // ogni 2 s della home)
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                try {
                    com.mg4.launcher.ui.IndicatorCam.releaseActive("retromarcia (avviso della leva)");
                } catch (Throwable ignored) {
                }
            });
            reversing = true;
            opened = false;
            extended = false;
            responder = "";
            reverseAt = SystemClock.uptimeMillis();
            reverses++;
            hh.removeCallbacks(CHECK);
            hh.postDelayed(CHECK, WAIT_MS);
        } else if (g != REVERSE && reversing) {
            reversing = false;
            hh.removeCallbacks(CHECK);
            endOver();
        }
    }

    /** Dal servizio di accessibilità: app davanti cambiata (chi risponde alla R). */
    public static void onForeground(String pkg) {
        Context c = app;
        if (c == null || !reversing || pkg == null) return;
        if (!responder.isEmpty()) {
            // 1.4.0 (punto 1): il launcher è venuto davanti sopra la telecamera durante la R (da qualunque parte arrivi,
            // anche dal tasto Home): si registra per controllo.retroAvvio e si rimette davanti la telecamera
            if (pkg.equals(c.getPackageName())) overCamera(c, responder);
            // 1.4.1 (punto 10a): qualunque altra app non telecamera venuta davanti in R (CarPlay/AA, home MG…): la telecamera
            // si rimette davanti senza toccare quell'app. I pannelli della SystemUI (volume, avvisi) non contano
            else if (!isCamera(c, pkg) && !"com.android.systemui".equals(pkg) && !"android".equals(pkg)) otherOverCamera(c, responder, pkg);
            return;
        }
        if (isCamera(c, pkg)) {
            responder = pkg;
            long ms = SystemClock.uptimeMillis() - reverseAt;
            cameraSeen = true;
            lastResult = "✓ risponde " + pkg + " dopo " + ms + " ms";
            if (!pkg.equals(lastResponderLogged)) {
                lastResponderLogged = pkg;
                Diag.put("retro.chiRisponde", "alla R risponde " + pkg + " (dopo " + ms + " ms) · " + receivers(c));
            }
        }
    }

    static final Runnable CHECK = () -> {
        Context c = app;
        if (c == null || !reversing || opened) return;
        String top = top(c);
        if (isCamera(c, top)) {
            onForeground(top);
            return;
        }
        long ms = SystemClock.uptimeMillis() - reverseAt;
        // 1.4.0 (punto 1c): mai due telecamere una sopra l'altra. Con un'app 360 sostitutiva installata (MG4 Vista ha
        // risposto dopo 2,4 s il 09/12) si aspetta ancora 1,5 s prima di aprire l'originale (in tutto 3 s, come fino alla 1.3.8)
        if (!extended && substitute(c) != null) {
            extended = true;
            Handler hh = h;
            if (hh != null) {
                hh.postDelayed(RetroNet.CHECK, EXTRA_MS);
                return;
            }
        }
        if (!Cam360.hasOriginal(c)) {
            cameraSeen = false;
            lastResult = "✗ nessuna app ha risposto alla R e la telecamera originale non c'è";
            Diag.put("retro.reteSicurezza", "R da " + ms + " ms · davanti " + top + " · nessuna telecamera e niente telecamera originale da aprire · "
                    + receivers(c));
            return;
        }
        opened = true;
        nets++;
        Intent i = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(Cam360.ORIG_PKG, Cam360.ORIG_CLS))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        boolean ok;
        String err = "";
        try {
            java.util.function.Predicate<Intent> ts = testStart;
            if (ts != null) ok = ts.test(i);
            else {
                c.startActivity(i);
                ok = true;
            }
        } catch (Throwable e) {
            ok = false;
            err = e.getClass().getSimpleName();
        }
        final boolean sent = ok;
        final String why = "dopo " + ms + " ms in R nessuna telecamera davanti (davanti " + top + ")"
                + (extended ? " · atteso anche l'app 360 installata" : "");
        if (!sent) {
            cameraSeen = false;
            lastResult = "✗ nessuna app ha risposto alla R; apertura dell'originale non riuscita (" + err + ")";
            Diag.put("retro.reteSicurezza", why + " · apertura di " + Cam360.ORIG_CLS + " non riuscita (" + err + ") · " + receivers(c));
            return;
        }
        Handler hh = h;
        if (hh != null) hh.postDelayed(() -> afterOpen(c, why, i, 0), AFTER_MS);
    };

    /** 1.4.0/1.4.1: dopo l'apertura dell'originale dalla rete di sicurezza. */
    static void afterOpen(Context c, String why, Intent cam, int tries) {
        keep(c, "rete: " + why, cam, 0, SystemClock.uptimeMillis(), true);
    }

    /**
     * 1.4.1 (punto 10a): giro di correzione. Finché la leva è in R e davanti non c'è una telecamera: se davanti c'è il
     * launcher si toglie (moveTaskToBack), poi si riapre la telecamera, senza toccare l'altra app (CarPlay/AA, home MG…),
     * ogni 500 ms e senza tetto di tentativi. Una riga di log al primo tentativo e una alla fine (durata, tentativi).
     */
    static void keep(Context c, String why, Intent cam, int tries, long since, boolean fromNet) {
        String now = top(c);
        boolean seen = isCamera(c, now);
        long at = SystemClock.uptimeMillis() - reverseAt, spent = SystemClock.uptimeMillis() - since;
        boolean ours = c.getPackageName().equals(now);
        if (ours) startOver();
        else endOver();
        if (seen || !reversing || spent > FIX_MAX_MS) {
            fixing = false;
            endOver();
            if (fromNet) {
                cameraSeen = seen;
                lastResult = "✗ nessuna app ha risposto alla R da sola: aperta la telecamera originale dalla rete di sicurezza"
                        + (seen ? (tries > 0 ? " (rimessa davanti dopo " + tries + " correzioni)" : "") : " (non davanti)");
            }
            Diag.put("retro.reteSicurezza", why + " · davanti dopo " + at + " ms dalla R: " + (seen ? "telecamera ✓ (" + now + ")" : "NO (" + now + ")")
                    + " · correzioni " + tries + " in " + spent + " ms" + (seen ? "" : !reversing ? " (R finita)" : " (tetto di sicurezza di 3 minuti)")
                    + " · launcher sopra la telecamera in R: " + overTimes + " volte, al massimo " + overMaxMs + " ms · " + receivers(c));
            return;
        }
        fixing = true;
        int n = tries + 1;
        boolean back = false;
        if (ours) {
            java.util.function.BooleanSupplier tb = testMoveBack;
            try {
                back = tb != null ? tb.getAsBoolean() : com.mg4.launcher.MainActivity.moveBackIfFront();
            } catch (Throwable e) {
                back = false;
            }
        }
        boolean ok;
        try {
            java.util.function.Predicate<Intent> ts = testStart;
            if (ts != null) ok = ts.test(cam);
            else {
                c.startActivity(cam);
                ok = true;
            }
        } catch (Throwable e) {
            ok = false;
        }
        if (n == 1) Diag.put("retro.reteSicurezza", why + " · primo tentativo dopo " + at + " ms dalla R: davanti " + now + " · "
                + (ours ? "launcher " + (back ? "tolto da davanti" : "non tolto (Android non l'ha permesso)") + " · " : "altra app lasciata com'è · ")
                + "telecamera " + (ok ? "riaperta" : "NON riaperta") + " · si continua finché c'è la R");
        Handler hh = h;
        if (hh != null) hh.postDelayed(() -> keep(c, why, cam, n, since, fromNet), FIX_MS);
        else fixing = false;
    }

    private static synchronized void startOver() {
        if (overSince == 0) {
            overSince = SystemClock.uptimeMillis();
            overTimes++;
        }
    }

    private static synchronized void endOver() {
        if (overSince != 0) {
            overMaxMs = Math.max(overMaxMs, SystemClock.uptimeMillis() - overSince);
            overSince = 0;
        }
    }

    /** Intent della telecamera da rimettere davanti: quella che aveva risposto, altrimenti l'originale. */
    static Intent cameraIntent(Context c, String cam) {
        Intent i = null;
        if (cam != null && !cam.isEmpty() && !Cam360.ORIG_PKG.equals(cam)) i = c.getPackageManager().getLaunchIntentForPackage(cam);
        if (i == null) i = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(Cam360.ORIG_PKG, Cam360.ORIG_CLS));
        return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** 1.4.0: launcher sopra la telecamera in R → registra e rimette davanti la telecamera (1.4.1: finché c'è la R). */
    static void overCamera(Context c, String cam) {
        Front.noteOverCamera(c, cam);
        Handler hh = h;
        if (hh == null || fixing) return;   // una correzione alla volta
        fixing = true;
        final Intent camI = cameraIntent(c, cam);
        hh.postDelayed(() -> keep(c, "launcher venuto davanti sopra " + cam + " in R", camI, 0, SystemClock.uptimeMillis(), false), 300);
    }

    /** 1.4.1: un'altra app (non il launcher, non una telecamera) è venuta davanti in R: si rimette la telecamera. */
    static void otherOverCamera(Context c, String cam, String other) {
        Handler hh = h;
        if (hh == null || fixing) return;
        fixing = true;
        final Intent camI = cameraIntent(c, cam);
        hh.postDelayed(() -> keep(c, other + " venuta davanti sopra " + cam + " in R", camI, 0, SystemClock.uptimeMillis(), false), 300);
    }

    /**
     * 1.4.1 (punto 10a): MainActivity.onResume con la leva in R. Il launcher si è già tolto da davanti
     * (moveTaskToBack); qui si chiede la telecamera (quella che aveva risposto, altrimenti l'originale) e si fa il giro di
     * correzione finché c'è la R.
     */
    public static void launcherResumedInReverse(Context ctx, boolean movedBack) {
        Context c = ctx.getApplicationContext();
        Handler hh = h;
        Diag.put("retro.reteSicurezza", "launcher tornato davanti con la leva in R · " + (movedBack ? "tolto subito da davanti" : "non tolto (Android non l'ha permesso)")
                + " · chiedo la telecamera");
        if (hh == null || fixing) return;
        fixing = true;
        final Intent camI = cameraIntent(c, responder);
        hh.post(() -> keep(c, "launcher davanti in R (onResume)", camI, 0, SystemClock.uptimeMillis(), false));
    }

    /** Leva in R adesso (per MainActivity). */
    public static boolean reverseNow() {
        return Front.reverse();
    }

    /** Stato dei ricevitori dell'originale e app 360 sostitutive (chi li può aver spenti). */
    static String receivers(Context c) {
        String state;
        try {
            state = OrigCamera.read(c).text();
        } catch (Throwable e) {
            state = "non letta";
        }
        StringBuilder subs = new StringBuilder();
        for (String[] k : Cam360.KNOWN) if (Cam360.installed(c, k[0])) subs.append(subs.length() == 0 ? "" : ", ").append(k[0]);
        // 1.4.1 (punto 6): spenta con MG4 Camera Mod installata = scelta di quell'app, non un errore del launcher
        if (state.startsWith("SPENTA") && modOff(c)) return "— telecamera originale spenta da MG4 Camera Mod (" + MOD + ") · app 360 installate: " + subs;
        return "telecamera originale " + state + " · app 360 installate: " + (subs.length() == 0 ? "nessuna" : subs)
                + (state.startsWith("SPENTA") ? " (Android non dice chi l'ha spenta: il launcher non la riaccende)" : "");
    }

    static final String MOD = "com.mg4mod.view360";

    /** Telecamera originale spenta e MG4 Camera Mod installata. */
    static boolean modOff(Context c) {
        try {
            return Cam360.installed(c, MOD) && OrigCamera.read(c).text().startsWith("SPENTA");
        } catch (Throwable e) {
            return false;
        }
    }

    /** verifica.retromarcia: [ok, testo]. */
    public static Object[] check(Context c) {
        if (h == null) return new Object[]{false, "non attiva: servizio di accessibilità non ancora partito"};
        String rec = receivers(c);
        String over = "launcher sopra la telecamera in R: " + overTimes + " volte, durata massima " + overMaxMs + " ms";
        if (lastResult.isEmpty()) return new Object[]{overMaxMs <= 1000, "nessuna retromarcia vista da questo avvio · " + over
                + " · rete di sicurezza pronta (" + VehicleEvents.mode("condizioni") + ") · " + rec};
        // 1.4.1 (punto 6): con la telecamera originale spenta da MG4 Camera Mod, ✗ solo se nessuna telecamera è comparsa
        boolean ok = lastResult.startsWith("✓") || modOff(c) && cameraSeen;
        // 1.4.1 (punto 10a): launcher sopra la telecamera in R per più di 1 s = ✗
        ok = ok && overMaxMs <= 1000;
        return new Object[]{ok, lastResult.substring(2) + " · " + over + " · retromarce " + reverses + ", interventi della rete "
                + nets + " · " + rec};
    }

    /** Per le prove. */
    static synchronized void resetForTest(Context c, Handler hh) {
        app = c;
        h = hh;
        reversing = opened = extended = false;
        fixing = false;
        overTimes = 0;
        overMaxMs = overSince = 0;
        testSubstitute = null;
        responder = lastResponderLogged = lastResult = "";
        reverses = nets = 0;
        cameraSeen = false;
    }
}
