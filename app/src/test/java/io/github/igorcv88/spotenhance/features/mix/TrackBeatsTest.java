package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;

public final class TrackBeatsTest {
    @Test
    public void readsTempoAndBarsFromCatalogBeats() {
        double[] times = new double[64];
        int[] positions = new int[64];
        for (int i = 0; i < 64; i++) {
            times[i] = 300 + i * 500;
            positions[i] = (i + 2) % 4 + 1;
        }
        TrackBeats beats = TrackBeats.of(times, positions, Double.MAX_VALUE);
        assertEquals(120, beats.bpm(), 1e-9);
        assertEquals(16, beats.downbeatsMs().length);
        assertEquals(1300, beats.downbeatsMs()[0], 0);
        assertEquals(32_300, beats.endMs(), 0);
        assertEquals(23_300, beats.lastStart(8000), 0);
        assertEquals(-1, beats.lastStart(60_000), 0);
        assertNull(TrackBeats.of(new double[0], new int[0], 0));
        assertNull(TrackBeats.of(new double[] {0, 500}, new int[] {1, 2}, 0));
    }

    @Test
    public void readsBarsFromAnAnalysis() {
        byte[] level = new byte[1000];
        Arrays.fill(level, (byte) 100);
        TrackBeats beats = TrackBeats.of(new TrackAnalysis(20_000, new BeatGrid(120, 0, 1), null, 2, 20, level, level, level));
        assertEquals(1000, beats.downbeatsMs()[0], 0);
        assertEquals(20_000, beats.endMs(), 0);
        assertNull(TrackBeats.of(new TrackAnalysis(20_000, null, null, 0, 20, level, level, level)));
        assertNull(TrackBeats.of(null));
    }

    @Test
    public void aFadedEndingIsNotMusic() {
        byte[] level = new byte[1000];
        Arrays.fill(level, 0, 700, (byte) 100);
        Arrays.fill(level, 700, 1000, (byte) 5);
        assertEquals(14_000, TrackBeats.audibleEnd(level, level, 20), 0);
        assertEquals(Double.MAX_VALUE, TrackBeats.audibleEnd(new byte[0], new byte[0], 20), 0);
    }
}
