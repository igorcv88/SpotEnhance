package io.github.igorcv88.spotenhance.features.mix;

/**
 * Result of analysing one local file.
 *
 * @param grid detected beats, or {@code null} when the track has no steady pulse
 * @param camelot key such as {@code 8A}, or {@code null} when unclear
 * @param downbeat index, 0 to 3, of the first beat that starts a bar
 * @param low loudness below 200 Hz, one unsigned byte per {@code bucketMs}; the other bands match it
 * @param beatsMs every beat when they do not fit one grid, such as in a medley; otherwise {@code null}
 */
record TrackAnalysis(double durationMs, BeatGrid grid, String camelot, int downbeat, int bucketMs, byte[] low, byte[] mid,
        byte[] high, double[] beatsMs) {
    static final int BEATS_PER_BAR = 4;
    /** Dense, loud music scores about 0.15 on a correct grid; noise gives no grid at all. */
    static final double MIN_CONFIDENCE = 0.05;

    TrackAnalysis(double durationMs, BeatGrid grid, String camelot, int downbeat, int bucketMs, byte[] low, byte[] mid,
            byte[] high) {
        this(durationMs, grid, camelot, downbeat, bucketMs, low, mid, high, null);
    }

    int beatCount() {
        return beatsMs != null ? beatsMs.length : (int) Math.max(0, grid.beatIndexAtOrBefore(durationMs) + 1);
    }

    double beatMs(int beat) {
        return beatsMs != null ? beatsMs[beat] : grid.beatMs(beat);
    }

    boolean hasBeats() {
        return grid != null && grid.confidence() >= MIN_CONFIDENCE;
    }

    /** Position of a beat in its bar, 1 to 4. */
    int beatInBar(int beat) {
        return Math.floorMod(beat - downbeat, BEATS_PER_BAR) + 1;
    }
}
