package io.github.igorcv88.spotenhance.features.mix;

import java.util.Arrays;

/** Loudness of three frequency bands per whole number of milliseconds, never more than {@link #MAX_BUCKETS}. */
final class BandWaveform {
    static final int MAX_BUCKETS = 20_000;
    private static final int FIRST_BUCKET_MS = 20;
    private static final double LOW_HZ = 200;
    private static final double HIGH_HZ = 2500;

    private final int sampleRate;
    private final double lowPass;
    private final double highPass;
    private final float[][] bands = new float[3][1024];
    private int bucketMs = FIRST_BUCKET_MS;
    private int bucket;
    private long frames;
    private long bucketEnd;
    private double low;
    private double belowHigh;

    BandWaveform(int sampleRate) {
        this.sampleRate = sampleRate;
        this.lowPass = 1 - Math.exp(-2 * Math.PI * LOW_HZ / sampleRate);
        this.highPass = 1 - Math.exp(-2 * Math.PI * Math.min(HIGH_HZ, sampleRate / 4.0) / sampleRate);
        this.bucketEnd = end(0);
    }

    /** A bucket is rarely a whole number of samples; computing each end avoids drift. */
    private long end(long index) {
        return (index + 1) * bucketMs * sampleRate / 1000;
    }

    void add(float sample) {
        if (frames == bucketEnd) {
            if (++bucket == MAX_BUCKETS) halve();
            bucketEnd = end(bucket);
            if (bucket == bands[0].length) {
                for (int i = 0; i < bands.length; i++) {
                    bands[i] = Arrays.copyOf(bands[i], Math.min(MAX_BUCKETS, bucket * 2));
                }
            }
        }
        low += lowPass * (sample - low);
        belowHigh += highPass * (sample - belowHigh);
        keep(bands[0], low);
        keep(bands[1], belowHigh - low);
        keep(bands[2], sample - belowHigh);
        frames++;
    }

    private void keep(float[] band, double value) {
        band[bucket] += (float) (value * value);
    }

    /** Merges neighbours, so each bucket covers twice the time. */
    private void halve() {
        for (float[] band : bands) {
            for (int i = 0; i < MAX_BUCKETS / 2; i++) band[i] = band[2 * i] + band[2 * i + 1];
            Arrays.fill(band, MAX_BUCKETS / 2, MAX_BUCKETS, 0f);
        }
        bucket = MAX_BUCKETS / 2;
        bucketMs *= 2;
    }

    int bucketMs() {
        return bucketMs;
    }

    byte[] low() {
        return toBytes(bands[0]);
    }

    byte[] mid() {
        return toBytes(bands[1]);
    }

    byte[] high() {
        return toBytes(bands[2]);
    }

    private byte[] toBytes(float[] band) {
        byte[] out = new byte[frames == 0 ? 0 : bucket + 1];
        for (int i = 0; i < out.length; i++) {
            long samples = Math.min(frames, end(i)) - (i == 0 ? 0 : end(i - 1));
            // A full-scale tone gives 1.
            double level = samples <= 0 ? 0 : Math.sqrt(2 * band[i] / samples);
            out[i] = (byte) Math.round(Math.min(1, level) * 255);
        }
        return out;
    }
}
