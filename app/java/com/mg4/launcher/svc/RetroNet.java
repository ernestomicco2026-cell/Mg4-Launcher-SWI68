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
    static final long WAIT_MS = 1500, AFTER_MS = 2500, EXTRA_MS = 1500;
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

    /** 1.4.0 (punto 1c): tentativi di correzione dopo l'apertura dell'originale, a 1 s di distanza. */
    static final int FIX_TRIES = 3;
    static final long FIX_MS = 1000;
    /** Per le prove: launcher tolto da davanti (finto). */
    static volatile java.util.function.BooleanSupplier testMoveBack;

    static void gear(int g) {
        Front.noteGear(g);   // 1.4.0: la regola «mai sopra una telecamera» conosce l'uscita dalla R
        Context c = app;
        Handler hh = h;
        if (c == null || hh == null) return;
        if (g == REVERSE && !reversing) {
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
            return;
        }
        if (isCamera(c, pkg)) {
            responder = pkg;
            long ms = SystemClock.uptimeMillis() - reverseAt;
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
            lastResult = "✗ nessuna app ha risposto alla R; apertura dell'originale non riuscita (" + err + ")";
            Diag.put("retro.reteSicurezza", why + " · apertura di " + Cam360.ORIG_CLS + " non riuscita (" + err + ") · " + receivers(c));
            return;
        }
        Handler hh = h;
        if (hh != null) hh.postDelayed(() -> afterOpen(c, why, i, 0), AFTER_MS);
    };

    /**
     * 1.4.0 (punto 1c): dopo l'apertura dell'originale. Se la telecamera NON è davanti e davanti c'è il launcher (09/12,
     * auto di Ernesto: il controllo dell'avvio l'aveva messo sopra), il launcher si toglie da davanti e la telecamera si
     * riapre; al massimo 3 tentativi a 1 s, poi solo log. Mai due telecamere una sopra l'altra: se davanti c'è già una
     * telecamera qualsiasi non si apre niente.
     */
    static void afterOpen(Context c, String why, Intent cam, int tries) {
        String now = top(c);
        boolean seen = isCamera(c, now);
        long at = SystemClock.uptimeMillis() - reverseAt;
        if (seen || !reversing || tries >= FIX_TRIES || !c.getPackageName().equals(now)) {
            lastResult = "✗ nessuna app ha risposto alla R da sola: aperta la telecamera originale dalla rete di sicurezza"
                    + (seen ? (tries > 0 ? " (rimessa davanti al tentativo " + tries + ")" : "") : " (non davanti)");
            Diag.put("retro.reteSicurezza", why + " · aperta la telecamera originale (" + Cam360.ORIG_CLS + ") · davanti dopo "
                    + at + " ms: " + (seen ? "sì (" + now + ")" : "NO (" + now + ")")
                    + (tries > 0 ? " · tentativi di correzione " + tries + (seen ? "" : !reversing ? " (R finita)" : tries >= FIX_TRIES ? " (finiti: solo log)" : " (davanti un'altra app: non si tocca)") : "")
                    + " · " + receivers(c));
            return;
        }
        int n = tries + 1;
        boolean back;
        java.util.function.BooleanSupplier tb = testMoveBack;
        try {
            back = tb != null ? tb.getAsBoolean() : com.mg4.launcher.MainActivity.moveBackIfFront();
        } catch (Throwable e) {
            back = false;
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
        Diag.put("retro.reteSicurezza", "tentativo " + n + " di " + FIX_TRIES + " dopo " + at + " ms: davanti il launcher sopra la telecamera · launcher "
                + (back ? "tolto da davanti" : "non tolto (Android non l'ha permesso)") + " · telecamera originale " + (ok ? "riaperta" : "NON riaperta"));
        Handler hh = h;
        if (hh != null) hh.postDelayed(() -> afterOpen(c, why, cam, n), FIX_MS);
    }

    private static volatile long overAt;

    /** 1.4.0: launcher sopra la telecamera in R → registra e rimette davanti la telecamera (3 tentativi a 1 s). */
    static void overCamera(Context c, String cam) {
        Front.noteOverCamera(c, cam);
        Handler hh = h;
        long now = SystemClock.uptimeMillis();
        if (hh == null || (overAt > 0 && now - overAt < FIX_TRIES * FIX_MS + 500)) return;   // una correzione alla volta
        overAt = now;
        Intent i;
        if (Cam360.ORIG_PKG.equals(cam)) {
            i = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(Cam360.ORIG_PKG, Cam360.ORIG_CLS));
        } else {
            i = c.getPackageManager().getLaunchIntentForPackage(cam);
            if (i == null) i = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(Cam360.ORIG_PKG, Cam360.ORIG_CLS));
        }
        final Intent camI = i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        hh.postDelayed(() -> fixOver(c, cam, camI, 0), 300);
    }

    static void fixOver(Context c, String cam, Intent i, int tries) {
        String now = top(c);
        long at = SystemClock.uptimeMillis() - reverseAt;
        if (isCamera(c, now) || !reversing || tries >= FIX_TRIES || !c.getPackageName().equals(now)) {
            Diag.put("retro.reteSicurezza", "launcher venuto davanti sopra " + cam + " in R · dopo " + tries + " tentativi davanti: "
                    + (now == null ? "nessuna app" : now) + (isCamera(c, now) ? " ✓" : !reversing ? " (R finita)" : " ✗ (solo log)"));
            return;
        }
        boolean back;
        java.util.function.BooleanSupplier tb = testMoveBack;
        try {
            back = tb != null ? tb.getAsBoolean() : com.mg4.launcher.MainActivity.moveBackIfFront();
        } catch (Throwable e) {
            back = false;
        }
        boolean ok;
        try {
            java.util.function.Predicate<Intent> ts = testStart;
            if (ts != null) ok = ts.test(i);
            else {
                c.startActivity(i);
                ok = true;
            }
        } catch (Throwable e) {
            ok = false;
        }
        Diag.put("retro.reteSicurezza", "launcher sopra " + cam + " in R (dopo " + at + " ms) · tentativo " + (tries + 1) + " di " + FIX_TRIES
                + " · launcher " + (back ? "tolto da davanti" : "non tolto") + " · telecamera " + (ok ? "rimessa davanti" : "NON riaperta"));
        Handler hh = h;
        if (hh != null) hh.postDelayed(() -> fixOver(c, cam, i, tries + 1), FIX_MS);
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
        return "telecamera originale " + state + " · app 360 installate: " + (subs.length() == 0 ? "nessuna" : subs)
                + (state.startsWith("SPENTA") ? " (Android non dice chi l'ha spenta: il launcher non la riaccende)" : "");
    }

    /** verifica.retromarcia: [ok, testo]. */
    public static Object[] check(Context c) {
        if (h == null) return new Object[]{false, "non attiva: servizio di accessibilità non ancora partito"};
        String rec = receivers(c);
        if (lastResult.isEmpty()) return new Object[]{true, "nessuna retromarcia vista da questo avvio · rete di sicurezza pronta ("
                + VehicleEvents.mode("condizioni") + ") · " + rec};
        return new Object[]{lastResult.startsWith("✓"), lastResult.substring(2) + " · retromarce " + reverses + ", interventi della rete "
                + nets + " · " + rec};
    }

    /** Per le prove. */
    static synchronized void resetForTest(Context c, Handler hh) {
        app = c;
        h = hh;
        reversing = opened = extended = false;
        overAt = 0;
        testSubstitute = null;
        responder = lastResponderLogged = lastResult = "";
        reverses = nets = 0;
    }
}
