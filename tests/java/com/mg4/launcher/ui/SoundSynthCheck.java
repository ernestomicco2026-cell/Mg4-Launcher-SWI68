// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.ui;

/** Controllo dei suoni sintetizzati: durata, picco, energia, bordi e differenza blocco/sblocco. */
public final class SoundSynthCheck {
    private SoundSynthCheck() {}

    private static double peak(short[] pcm) {
        int m = 0;
        for (short s : pcm) m = Math.max(m, Math.abs((int) s));
        return m / 32767.0;
    }

    private static double rms(short[] pcm) {
        double sum = 0;
        for (short s : pcm) {
            double v = s / 32767.0;
            sum += v * v;
        }
        return Math.sqrt(sum / pcm.length);
    }

    private static void check(String name, short[] pcm, double minSec, double maxSec, double maxPeak) {
        double sec = pcm.length / (double) SoundSynth.RATE;
        double peak = peak(pcm), rms = rms(pcm);
        System.out.printf(java.util.Locale.US, "%s: %.3f s, picco %.3f, rms %.3f, %d byte%n",
                name, sec, peak, rms, pcm.length * 2);
        if (sec < minSec || sec > maxSec) throw new AssertionError(name + ": durata " + sec);
        if (peak > maxPeak + 1e-4 || peak < maxPeak * 0.90) throw new AssertionError(name + ": picco " + peak);
        if (rms < 0.005) throw new AssertionError(name + ": troppo piano, rms " + rms);
        if (Math.abs(pcm[0]) > 8 || Math.abs(pcm[pcm.length - 1]) > 8) throw new AssertionError(name + ": bordo non a zero");
        int clip = 0;
        for (short s : pcm) if (s == Short.MAX_VALUE || s == Short.MIN_VALUE) clip++;
        if (clip > 0) throw new AssertionError(name + ": campioni a fondo scala");
        int last = 0;
        for (short s : pcm) if (s != 0) last = 1;
        if (last != 1) throw new AssertionError(name + ": silenzioso");
    }

    private static void different(String aName, short[] a, String bName, short[] b) {
        int n = Math.min(a.length, b.length);
        double diff = 0;
        for (int i = 0; i < n; i++) {
            double d = (a[i] - b[i]) / 32767.0;
            diff += d * d;
        }
        diff = Math.sqrt(diff / n);
        if (diff < 0.01) throw new AssertionError(aName + " e " + bName + " sono troppo simili: " + diff);
    }

    public static void main(String[] args) {
        short[] click = SoundSynth.click();
        short[] ml = SoundSynth.modernLock(), mu = SoundSynth.modernUnlock();
        short[] cl = SoundSynth.christmasLock(), cu = SoundSynth.christmasUnlock();
        check("click", click, 0.03, 0.08, 0.38);
        check("modern-lock", ml, 0.30, 0.70, 0.52);
        check("modern-unlock", mu, 0.40, 0.90, 0.52);
        check("christmas-lock", cl, 0.45, 0.90, 0.52);
        check("christmas-unlock", cu, 0.55, 1.00, 0.52);
        if (ml.length >= mu.length) throw new AssertionError("modern-unlock deve essere più lungo di modern-lock");
        if (cl.length >= cu.length) throw new AssertionError("christmas-unlock deve essere più lungo di christmas-lock");
        different("modern-lock", ml, "modern-unlock", mu);
        different("christmas-lock", cl, "christmas-unlock", cu);
        different("modern-unlock", mu, "christmas-unlock", cu);
        if (SoundSynth.click() != click) throw new AssertionError("click non in cache");
        System.out.println("TUTTE OK");
    }
}
