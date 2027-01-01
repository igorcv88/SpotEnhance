package io.github.igorcv88.spotenhance.features.mix;

import java.util.Arrays;

/**
 * What aligning two tracks needs to know about one of them.
 *
 * @param downbeatsMs times at which bars start, ascending
 * @param endMs where the music stops being audible; transitions should be over by then
 */
record TrackBeats(double bpm, double[] downbeatsMs, double endMs) {
    private static final int MIN_BARS = 8;
    private static final int WINDOW_MS = 1000;
    private static final double AUDIBLE = 0.25;

    /** Returns null when the analysis found no beats. */
    static TrackBeats of(TrackAnalysis analysis) {
        if (analysis == null || !analysis.hasBeats()) return null;
        BeatGrid grid = analysis.grid();
        int beats = (int) Math.max(0, grid.beatIndexAtOrBefore(analysis.durationMs()) + 1);
        double[] downbeats = new double[beats];
        int count = 0;
        for (int i = 0; i < beats; i++) if (analysis.beatInBar(i) == 1) downbeats[count++] = grid.beatMs(i);
        return create(grid.bpm(), Arrays.copyOf(downbeats, count), Math.min(analysis.durationMs(),
                audibleEnd(analysis.low(), analysis.mid(), analysis.bucketMs())));
    }

    /** From catalog beats: start times and positions in the bar. Returns null when they are too few. */
    static TrackBeats of(double[] timesMs, int[] positions, double audibleEndMs) {
        if (timesMs.length < 2) return null;
        double[] downbeats = new double[timesMs.length];
        int count = 0;
        for (int i = 0; i < timesMs.length; i++) if (positions[i] == 1) downbeats[count++] = timesMs[i];
        double period = (timesMs[timesMs.length - 1] - timesMs[0]) / (timesMs.length - 1);
        return period <= 0 ? null : create(60_000 / period, Arrays.copyOf(downbeats, count),
                Math.min(timesMs[timesMs.length - 1] + period, audibleEndMs));
    }

    private static TrackBeats create(double bpm, double[] downbeats, double endMs) {
        return downbeats.length < MIN_BARS ? null : new TrackBeats(bpm, downbeats, endMs);
    }

    /** End of the last second that is at least a quarter as loud as the typical one. */
    static double audibleEnd(byte[] low, byte[] mid, int bucketMs) {
        int size = Math.max(1, WINDOW_MS / bucketMs);
        int windows = Math.min(low.length, mid.length) / size;
        if (windows == 0) return Double.MAX_VALUE;
        double[] levels = new double[windows];
        for (int i = 0; i < windows * size; i++) levels[i / size] += (low[i] & 0xFF) + (mid[i] & 0xFF);
        double[] sorted = levels.clone();
        Arrays.sort(sorted);
        int last = windows - 1;
        while (last > 0 && levels[last] < sorted[windows / 2] * AUDIBLE) last--;
        return (last + 1) * (double) size * bucketMs;
    }

    /** Last bar start from which {@code lengthMs} still fits before the music ends, or -1. */
    double lastStart(double lengthMs) {
        double found = -1;
        // Beat times are rounded, so allow a few milliseconds.
        for (double downbeat : downbeatsMs) if (downbeat + lengthMs <= endMs + 20) found = downbeat;
        return found;
    }
}
