// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/**
 * Suoni del launcher sintetizzati in PCM 16 bit, 44100 Hz, mono: nessun campione o file audio.
 * <ul>
 *   <li>click moderno: 48 ms, un colpo secco con coda filtrata;</li>
 *   <li>jingle moderni: tre o due note di legno/lamina, circa mezzo secondo;</li>
 *   <li>jingle di Natale: campanelle di slitta proceduali e il motivo di Jingle Bells (melodia di
 *   pubblico dominio, 1857), circa 0,6–0,7 s.</li>
 * </ul>
 * Tutto è generato una volta sola alla prima riproduzione e tenuto in memoria (circa 213 KiB in tutto).
 * L'approccio procedurale/AudioTrack si ispira a MG4Zorst, senza codice né campioni copiati.
 */
public final class SoundSynth {
    public static final int RATE = 44100;
    private static final double TAU = Math.PI * 2.0;

    private SoundSynth() {}

    /** Click moderno, circa 48 ms. */
    public static short[] click() {
        return Click.PCM;
    }

    /** Jingle moderno di blocco (discendente), circa 0,46 s. */
    public static short[] modernLock() {
        return ModernLock.PCM;
    }

    /** Jingle moderno di sblocco (ascendente), circa 0,60 s. */
    public static short[] modernUnlock() {
        return ModernUnlock.PCM;
    }

    /** Jingle di Natale per il blocco, circa 0,64 s. */
    public static short[] christmasLock() {
        return ChristmasLock.PCM;
    }

    /** Jingle di Natale per lo sblocco, circa 0,72 s. */
    public static short[] christmasUnlock() {
        return ChristmasUnlock.PCM;
    }

    private static final class Click {
        static final short[] PCM = clickWave();
    }

    private static final class ModernLock {
        static final short[] PCM = modernLockWave();
    }

    private static final class ModernUnlock {
        static final short[] PCM = modernUnlockWave();
    }

    private static final class ChristmasLock {
        static final short[] PCM = christmasLockWave();
    }

    private static final class ChristmasUnlock {
        static final short[] PCM = christmasUnlockWave();
    }

    private static int samples(double seconds) {
        return Math.max(1, (int) Math.round(RATE * seconds));
    }

    private static short[] finish(double[] x, double peak, double fadeInSec, double fadeOutSec) {
        double max = 0;
        for (double v : x) max = Math.max(max, Math.abs(v));
        double scale = max < 1e-12 ? 0 : peak / max;
        int fi = Math.max(1, (int) Math.round(fadeInSec * RATE));
        int fo = Math.max(1, (int) Math.round(fadeOutSec * RATE));
        short[] out = new short[x.length];
        for (int i = 0; i < x.length; i++) {
            double env = 1.0;
            if (i < fi) env = Math.min(env, i / (double) fi);
            int rem = x.length - 1 - i;
            if (rem < fo) env = Math.min(env, rem / (double) fo);
            double v = x[i] * scale * env;
            if (v > 1.0) v = 1.0;
            if (v < -1.0) v = -1.0;
            out[i] = (short) Math.round(v * 32767.0);
        }
        return out;
    }

    private static double rand(int[] seed) {
        int s = seed[0];
        s ^= s << 13;
        s ^= s >>> 17;
        s ^= s << 5;
        seed[0] = s;
        return (s & 0xffffffffL) / 4294967296.0;
    }

    private static short[] clickWave() {
        double dur = 0.048;
        double[] x = new double[samples(dur)];
        int[] seed = {0x1f2e3d4c};
        double lp = 0;
        for (int i = 0; i < x.length; i++) {
            double t = i / (double) RATE;
            double n = 2.0 * rand(seed) - 1.0;
            lp += 0.18 * (n - lp);
            double hp = n - lp;
            double phase = TAU * (1920.0 * t - 7200.0 * t * t);
            double tone = Math.sin(phase) * Math.exp(-t * 128.0);
            double h2 = Math.sin(2 * phase) * Math.exp(-t * 250.0);
            double h3 = Math.sin(3 * phase) * Math.exp(-t * 420.0);
            double air = hp * Math.exp(-t * 330.0);
            x[i] = 0.58 * tone + 0.16 * h2 + 0.07 * h3 + 0.32 * air;
        }
        return finish(x, 0.38, 0.0004, 0.008);
    }

    private static void mallet(double[] out, double startSec, double freq, double amp, double decay) {
        int s = (int) Math.round(startSec * RATE);
        int n = Math.min(out.length - s, samples(Math.min(0.6, decay * 6.0 + 0.04)));
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double attack = 1.0 - Math.exp(-t / 0.0012);
            double env = attack * Math.exp(-t / decay);
            double p = TAU * freq * t;
            double body = Math.sin(p) + 0.26 * Math.sin(2 * p) * Math.exp(-t * 24.0)
                    + 0.09 * Math.sin(3 * p) * Math.exp(-t * 42.0);
            out[s + i] += amp * env * body;
        }
    }

    private static short[] modernLockWave() {
        double[] x = new double[samples(0.46)];
        mallet(x, 0.0, 783.99, 0.65, 0.11);
        mallet(x, 0.105, 523.25, 0.68, 0.14);
        return finish(x, 0.52, 0.0015, 0.03);
    }

    private static short[] modernUnlockWave() {
        double[] x = new double[samples(0.60)];
        mallet(x, 0.0, 523.25, 0.64, 0.12);
        mallet(x, 0.09, 659.25, 0.67, 0.13);
        mallet(x, 0.18, 783.99, 0.70, 0.16);
        return finish(x, 0.52, 0.0015, 0.04);
    }

    private static void bell(double[] out, double startSec, double freq, double amp, double decay) {
        int s = (int) Math.round(startSec * RATE);
        int n = Math.min(out.length - s, samples(Math.min(0.7, decay * 5.5 + 0.04)));
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double attack = 1.0 - Math.exp(-t / 0.0015);
            double env = attack * Math.exp(-t / decay);
            double p = TAU * freq * t;
            double body = Math.sin(p) + 0.30 * Math.sin(2 * p) * Math.exp(-t * 18.0)
                    + 0.10 * Math.sin(3.01 * p) * Math.exp(-t * 30.0)
                    + 0.05 * Math.sin(4.16 * p) * Math.exp(-t * 45.0);
            out[s + i] += amp * env * body;
        }
    }

    /**
     * Una raffica di campanelle di slitta: grani metallici brevi e sovrapposti, con frequenze e
     * spazi casuali ma deterministici (stesso suono a ogni avvio).
     */
    private static void sleigh(double[] out, int seed, double startSec, double spanSec, double amp) {
        int[] rnd = {seed | 1};
        int base = (int) Math.round(startSec * RATE);
        int max = (int) Math.round(spanSec * RATE);
        int offset = 0;
        while (offset < max) {
            double a = amp * (0.55 + 0.45 * rand(rnd));
            double f1 = 2600.0 + 2600.0 * rand(rnd);
            double f2 = f1 * (1.28 + 0.35 * rand(rnd));
            double f3 = f1 * (1.85 + 0.40 * rand(rnd));
            double tau = 0.007 + 0.012 * rand(rnd);
            int n = Math.min(samples(0.05), out.length - (base + offset));
            for (int i = 0; i < n; i++) {
                double t = i / (double) RATE;
                double env = (1.0 - Math.exp(-t / 0.0008)) * Math.exp(-t / tau);
                double g = Math.sin(TAU * f1 * t) + 0.55 * Math.sin(TAU * f2 * t)
                        + 0.30 * Math.sin(TAU * f3 * t);
                out[base + offset + i] += a * env * g;
            }
            offset += (int) Math.round(RATE * (0.015 + 0.025 * rand(rnd)));
        }
    }

    private static short[] christmasLockWave() {
        double[] x = new double[samples(0.64)];
        bell(x, 0.0, 783.99, 0.42, 0.13);     // G5
        bell(x, 0.11, 659.25, 0.44, 0.14);    // E5
        bell(x, 0.22, 523.25, 0.48, 0.18);    // C5
        sleigh(x, 0x51a7, 0.0, 0.48, 0.050);
        return finish(x, 0.52, 0.002, 0.04);
    }

    private static short[] christmasUnlockWave() {
        double[] x = new double[samples(0.72)];
        // Motivo di Jingle Bells: E G C D E (melodia tradizionale, pubblico dominio).
        bell(x, 0.0, 659.25, 0.40, 0.11);     // E5
        bell(x, 0.095, 783.99, 0.42, 0.11);   // G5
        bell(x, 0.19, 523.25, 0.43, 0.11);    // C5
        bell(x, 0.285, 587.33, 0.44, 0.11);   // D5
        bell(x, 0.38, 659.25, 0.48, 0.17);    // E5
        sleigh(x, 0x2c0f, 0.0, 0.58, 0.048);
        return finish(x, 0.52, 0.002, 0.04);
    }
}
