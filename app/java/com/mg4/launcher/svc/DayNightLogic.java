// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 1.4.3 (punto 7): la regola del tema giorno/notte, SENZA Android (si prova con tests/). Prima stava dentro DayNight.
 * <ul>
 * <li>fasce del sole: sopra +6° giorno, sotto −2° notte, in mezzo decidono i fari (non leggibili: si aspetta il sole);</li>
 * <li>conferma 5 s; al massimo un cambio al minuto (1.4.3, prima 2 minuti), tranne la galleria e l'uscita dalla
 * galleria, e tranne il cambio fatto dall'auto, che si segue sempre;</li>
 * <li>galleria (1.4.3): buio sotto 10 lux per almeno 20 s (prima 30 lux per 10 s), solo col sole alto e con il sensore
 * già riconosciuto affidabile; uscita: luce sopra 100 lux per 5 s = giorno subito.</li>
 * </ul>
 */
public final class DayNightLogic {
    private DayNightLogic() {}

    /** Fasce del sole (gradi). */
    public static final double SUN_HIGH = 6, SUN_NIGHT = -2;
    /** Conferma; al massimo un cambio ogni MIN_GAP_MS (1.4.3: 60 s). */
    static final long CONFIRM_MS = 5_000, MIN_GAP_MS = 60_000;
    /** 1.4.3: galleria: buio sotto LUX_DARK per DARK_MS; uscita: luce sopra LUX_LIGHT per LIGHT_MS. */
    static final float LUX_DARK = 10, LUX_LIGHT = 100, LUX_DAY = 300;
    static final long DARK_MS = 20_000, LIGHT_MS = 5_000;

    /** 1.1.0: esito della regola del sole. */
    public static final class Decision {
        final boolean day, tunnel;
        final String reason;

        Decision(boolean day, boolean tunnel, String reason) {
            this.day = day;
            this.tunnel = tunnel;
            this.reason = reason;
        }
    }

    /** Stato del sensore di luce per la galleria: 1 buio da almeno 20 s, 0 luce da almeno 5 s, -1 non usabile / in mezzo. */
    static final int LUX_NONE = -1, LUX_BRIGHT = 0, LUX_TUNNEL = 1;

    /**
     * 1.1.0: la regola (pura, per i test). elevation: gradi del sole; lights: 1 accesi, 0 spenti, -1 non leggibili;
     * lux: LUX_TUNNEL / LUX_BRIGHT / LUX_NONE.
     */
    public static Decision decide(double elevation, int lights, int lux) {
        if (elevation > SUN_HIGH) {
            if (lux == LUX_TUNNEL) return new Decision(false, true, "galleria: sensore di luce sotto 10 lux da 20 s col sole alto");
            // con 5 s di luce misurata (uscita dalla galleria) il giorno torna subito, senza attese
            if (lux == LUX_BRIGHT) return new Decision(true, true, "sole alto, sensore di luce in luce da 5 s");
            return new Decision(true, false, lights == 1 ? "sole alto: giorno anche con i fari accesi" : "sole alto");
        }
        if (elevation < SUN_NIGHT) return new Decision(false, false, "sole sotto −2°");
        if (lights == 1) return new Decision(false, false, "sole tra −2° e 6°, fari accesi");
        if (lights == 0) return new Decision(true, false, "sole tra −2° e 6°, fari spenti");
        // 1.4.3 (punto 7d): fari non leggibili all'alba e al tramonto: come prima si aspetta il sole, ma il log lo dice
        return new Decision(true, false, String.format(java.util.Locale.US, "attendo il sole: elevazione %.1f° (fari non leggibili: notte sotto −2°)", elevation));
    }


    /**
     * 1.4.3 (punto 7): tempi del sensore di luce (prima dentro DayNight.onLux). Buio sotto 10 lux, luce sopra 100 lux;
     * in mezzo (o un valore che oscilla intorno alle soglie) si riparte da capo: niente lampeggi.
     */
    public static final class LuxTimer {
        long darkSince, brightSince;

        /** Nuova lettura (lux) adesso. */
        public void sample(float v, long now) {
            if (v < LUX_DARK) {
                brightSince = 0;
                if (darkSince == 0) darkSince = now;
            } else if (v >= LUX_LIGHT) {
                darkSince = 0;
                if (brightSince == 0) brightSince = now;
            } else {
                darkSince = 0;
                brightSince = 0;
            }
        }

        /** Stato per la regola: reliable = sensore già riconosciuto affidabile. */
        public int state(long now, double elevation, boolean reliable) {
            if (!reliable || elevation <= SUN_HIGH) return LUX_NONE;
            if (darkSince != 0 && now - darkSince >= DARK_MS) return LUX_TUNNEL;
            if (brightSince != 0 && now - brightSince >= LIGHT_MS) return LUX_BRIGHT;
            return LUX_NONE;
        }

        /** Da quanto dura il buio o la luce attuale (ms), 0 se nessuno dei due. */
        public long age(long now) {
            long s = darkSince != 0 ? darkSince : brightSince;
            return s == 0 ? 0 : now - s;
        }

        /** Il buio o la luce ha appena raggiunto la sua durata (per rivalutare subito). */
        public boolean ripe(long now) {
            return darkSince != 0 && now - darkSince >= DARK_MS || brightSince != 0 && now - brightSince >= LIGHT_MS;
        }

        public void reset() {
            darkSince = brightSince = 0;
        }
    }

    /**
     * 1.4.1 (punto 9): la regola, pura (per le prove). Prende ogni volta sole, verso del sole, fari, sensore di luce e la
     * decisione delle fasce; tiene la conferma di 5 s, il massimo di un cambio ogni 2 minuti, il passaggio unico all'alba
     * e al tramonto, il seguito dell'auto e la storia per il Controllo funzioni.
     */
    public static final class Brain {
        Boolean applied, pending;
        long appliedAt = Long.MIN_VALUE / 4, pendingSince;
        /** Seguito del cambio fatto dall'auto: fino al prossimo cambio di fari o di fascia. */
        boolean follow;
        int followLights, followBand;
        int lastLights = -2;
        long lightsChangedAt;
        /** Storia: ultimo cambio nostro (ora di sistema), ritorno indietro entro 2 minuti, fari seguiti in ritardo. */
        long lastOurAt;
        String reversal, late;
        int changes, lightsSeen;

        static final class Out {
            boolean changed;
            String why;
        }

        static int band(double el) {
            return el > SUN_HIGH ? 2 : el < SUN_NIGHT ? 0 : 1;
        }

        /** Il sistema è passato a day da solo: si segue (niente ribaltamento). */
        void carSays(boolean day, double el, int lights) {
            applied = day;
            pending = null;
            follow = true;
            followLights = lights;
            followBand = band(el);
        }

        Out step(long now, double el, boolean rising, int lights, int lux, boolean target, String clock) {
            Out o = new Out();
            if (lights != lastLights) {
                if (lastLights >= 0 && lights >= 0) {
                    lightsChangedAt = now;
                    lightsSeen++;
                }
                lastLights = lights;
            }
            Decision d = decide(el, lights, lux);
            if (pending == null && target != applied && applied != null) causeAt = now;   // 1.4.3: inizio della causa
            String why = d.reason;
            int b = band(el);
            if (follow) {
                if (lights != followLights || b != followBand) {
                    follow = false;
                    why += " · fine del seguito dell'auto (" + (lights != followLights ? "fari cambiati" : "fascia del sole cambiata") + ")";
                } else {
                    target = applied;
                    why = "seguo il cambio fatto dall'auto";
                }
            }
            if (applied == null) {
                applied = target;
                appliedAt = now;
                o.changed = true;
                o.why = why;
                return o;
            }
            long sinceLights = lightsChangedAt == 0 ? -1 : (now - lightsChangedAt) / 1000;
            String lt = sinceLights >= 0 && sinceLights < 600 ? " · fari cambiati " + sinceLights + " s fa" : "";
            if (target == applied) {
                pending = null;
                causeAt = 0;
                o.why = (applied ? "giorno" : "notte") + " · " + why + lt;
                return o;
            }
            // passaggio unico nella fascia dei fari: all'alba solo verso il giorno, al tramonto solo verso la notte
            // 1.4.3 (prove): una notte decisa dalla galleria non è il passaggio del tramonto: all'uscita si torna giorno
            if (!d.tunnel && b == 1 && !follow && !byTunnel) {
                if (rising && !target || !rising && target) {
                    pending = null;
                    o.why = (applied ? "giorno" : "notte") + " · " + (rising ? "alba" : "tramonto") + ": " + why
                            + " ma il passaggio di " + (rising ? "questa alba" : "questo tramonto") + " è già fatto (un solo passaggio)" + lt;
                    return o;
                }
            }
            boolean go;
            if (d.tunnel) go = true;
            else if (pending == null || pending != target) {
                pending = target;
                pendingSince = now;
                go = false;
            } else go = now - pendingSince >= CONFIRM_MS && now - appliedAt >= MIN_GAP_MS;
            if (!go) {
                o.why = (applied ? "giorno" : "notte") + " · in conferma " + (target ? "giorno" : "notte") + " · " + why
                        + (now - appliedAt < MIN_GAP_MS ? " · al massimo un cambio al minuto" : "") + lt;
                return o;
            }
            pending = null;
            if (lastOurAt != 0 && now - lastOurAt < MIN_GAP_MS && !d.tunnel) reversal = clock;
            if (!d.tunnel && lightsChangedAt != 0 && now - lightsChangedAt > 10_000 && now - lightsChangedAt < 600_000 && lights >= 0
                    && b == 1) late = clock + " (" + (now - lightsChangedAt) / 1000 + " s)";
            lastOurAt = now;
            // 1.4.3 (punto 7): tempo dalla causa (prima lettura che chiedeva il cambio, più il tempo del sensore di luce)
            long fromCause = causeAt > 0 && causeAt <= now ? now - causeAt : 0;
            lastDelayMs = d.tunnel ? Math.max(fromCause, luxAgeMs) : fromCause;   // galleria: dal buio/dalla luce misurati
            causeAt = 0;
            applied = target;
            appliedAt = now;
            byTunnel = d.tunnel && !target;
            changes++;
            o.changed = true;
            o.why = (d.tunnel ? "galleria: " : "") + why + lt;
            return o;
        }

        /** 1.4.3 (punto 7): durata del buio/della luce già passata prima della decisione (la mette chi chiama). */
        long luxAgeMs;
        /** 1.4.3: inizio della causa del cambio in attesa; durata dell'ultimo cambio dalla sua causa (-1 = nessuno). */
        long causeAt;
        volatile long lastDelayMs = -1;
        /** 1.4.3: il tema notte applicato adesso viene dalla galleria. */
        boolean byTunnel;

        String history() {
            return "cambi " + changes + (lastDelayMs >= 0 ? " · tempo dell'ultimo cambio: " + lastDelayMs / 1000 + " s dalla causa" : "")
                    + " · cambi dei fari " + lightsSeen + (reversal != null ? " · RITORNO INDIETRO entro 1 minuto alle " + reversal : "")
                    + (late != null ? " · fari seguiti in RITARDO alle " + late : "") + (follow ? " · segue il cambio fatto dall'auto" : "");
        }
    }

}
