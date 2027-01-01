package io.github.igorcv88.localmixlab.analysis;

import java.util.Arrays;

/** Peak overview that never holds more than {@link #MAX_BUCKETS} bytes, whatever the track length. */
public final class Waveform {
    public static final int MAX_BUCKETS = 2048;

    private final float[] peaks = new float[MAX_BUCKETS];
    private int framesPerBucket = 256;
    private int bucket;
    private int filled;

    void add(float sample) {
        if (filled == framesPerBucket) {
            filled = 0;
            if (++bucket == MAX_BUCKETS) halve();
        }
        peaks[bucket] = Math.max(peaks[bucket], Math.abs(sample));
        filled++;
    }

    /** Merges neighbours, so each bucket covers twice the time. */
    private void halve() {
        for (int i = 0; i < MAX_BUCKETS / 2; i++) {
            peaks[i] = Math.max(peaks[2 * i], peaks[2 * i + 1]);
        }
        Arrays.fill(peaks, MAX_BUCKETS / 2, MAX_BUCKETS, 0f);
        bucket = MAX_BUCKETS / 2;
        framesPerBucket *= 2;
    }

    int framesPerBucket() {
        return framesPerBucket;
    }

    /** One unsigned byte per bucket, 255 for full scale. */
    byte[] toBytes() {
        int count = filled == 0 ? bucket : bucket + 1;
        byte[] out = new byte[count];
        for (int i = 0; i < count; i++) {
            out[i] = (byte) Math.round(Math.min(1f, peaks[i]) * 255f);
        }
        return out;
    }
}
