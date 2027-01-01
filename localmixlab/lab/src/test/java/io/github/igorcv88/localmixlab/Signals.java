package io.github.igorcv88.localmixlab;

import java.util.Random;

/** Deterministic test audio. */
public final class Signals {
    private Signals() {}

    /** The click of tools/x0/generate_synthetic_fixtures.py: 10 ms, decaying, square. */
    public static void click(float[] out, long start, int rate, float gain) {
        int length = rate / 100;
        int halfPeriod = Math.max(1, rate / 1000);
        for (int i = 0; i < length && start + i < out.length; i++) {
            if (start + i < 0) continue;
            float value = (length - i) / (float) length * 24000 / 32768f;
            out[(int) start + i] += gain * (i / halfPeriod % 2 == 0 ? value : -value);
        }
    }

    public static float[] clicks(int rate, double seconds, double bpm, double firstMs) {
        float[] out = new float[(int) (rate * seconds)];
        double period = rate * 60 / bpm;
        for (long k = 0; ; k++) {
            long at = Math.round(firstMs * rate / 1000 + k * period);
            if (at >= out.length) return out;
            click(out, at, rate, 1);
        }
    }

    public static void addNoise(float[] out, float level, long seed) {
        Random random = new Random(seed);
        for (int i = 0; i < out.length; i++) out[i] += level * (random.nextFloat() * 2 - 1);
    }
}
