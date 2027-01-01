package io.github.igorcv88.localmixlab.analysis;

/**
 * Result of analysing one file.
 *
 * @param grid detected beats, or {@code null} when the track has no steady pulse
 * @param peaks waveform overview, one unsigned byte per {@code bucketMs}
 */
public record TrackAnalysis(double durationMs, BeatGrid grid, byte[] peaks, double bucketMs) {}
