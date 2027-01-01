package io.github.igorcv88.localmixlab.analysis;

/**
 * A constant-tempo beat grid.
 *
 * @param bpm beats per minute
 * @param firstBeatMs time of the first beat, in {@code [0, period)}
 * @param confidence how much of the track's onset energy falls on the grid, 0 to 1
 */
public record BeatGrid(double bpm, double firstBeatMs, double confidence) {
    public static final double MIN_BPM = 40;
    public static final double MAX_BPM = 260;

    public BeatGrid {
        if (!(bpm >= MIN_BPM && bpm <= MAX_BPM)) {
            throw new IllegalArgumentException("BPM must be between 40 and 260");
        }
        if (!Double.isFinite(firstBeatMs)) throw new IllegalArgumentException("Beat offset must be a number");
        double period = 60_000.0 / bpm;
        firstBeatMs = firstBeatMs - Math.floor(firstBeatMs / period) * period;
        confidence = Math.max(0, Math.min(1, confidence));
    }

    public double periodMs() {
        return 60_000.0 / bpm;
    }

    public double beatMs(long index) {
        return firstBeatMs + index * periodMs();
    }

    /** Index of the last beat at or before {@code ms}; negative before the first beat. */
    public long beatIndexAtOrBefore(double ms) {
        return (long) Math.floor((ms - firstBeatMs) / periodMs() + 1e-9);
    }
}
