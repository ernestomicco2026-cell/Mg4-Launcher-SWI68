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
    static final long WAIT_MS = 1500, AFTER_MS = 2500;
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

    /** App delle telecamere: originale e retrocamere di sistema, MG4 Vista, le app 360 note e quella scelta. */
    static boolean isCamera(Context c, String pkg) {
        return pkg != null && (OrigCamera.isAnyCamera(c, pkg) || BottomSwipe.isKnown360(pkg) || Cam360.ORIG_PKG.equals(pkg));
    }

    static void gear(int g) {
        Context c = app;
        Handler hh = h;
        if (c == null || hh == null) return;
        if (g == REVERSE && !reversing) {
            reversing = true;
            opened = false;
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
        if (c == null || !reversing || pkg == null || !responder.isEmpty()) return;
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
        final String why = "dopo " + ms + " ms in R nessuna telecamera davanti (davanti " + top + ")";
        if (!sent) {
            lastResult = "✗ nessuna app ha risposto alla R; apertura dell'originale non riuscita (" + err + ")";
            Diag.put("retro.reteSicurezza", why + " · apertura di " + Cam360.ORIG_CLS + " non riuscita (" + err + ") · " + receivers(c));
            return;
        }
        Handler hh = h;
        if (hh != null) hh.postDelayed(() -> {
            String now = top(c);
            boolean seen = isCamera(c, now);
            long at = SystemClock.uptimeMillis() - reverseAt;
            lastResult = "✗ nessuna app ha risposto alla R da sola: aperta la telecamera originale dalla rete di sicurezza"
                    + (seen ? "" : " (non ancora davanti)");
            Diag.put("retro.reteSicurezza", why + " · aperta la telecamera originale (" + Cam360.ORIG_CLS + ") · davanti dopo "
                    + at + " ms: " + (seen ? "sì (" + now + ")" : "NO (" + now + ")") + " · " + receivers(c));
        }, AFTER_MS);
    };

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
        reversing = opened = false;
        responder = lastResponderLogged = lastResult = "";
        reverses = nets = 0;
    }
}
