package io.github.igorcv88.localmixlab.analysis;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import io.github.igorcv88.localmixlab.Signals;

public final class TrackAnalyzerTest {

    private static TrackAnalysis analyse(float[] mono, int rate) {
        TrackAnalyzer analyzer = new TrackAnalyzer(rate);
        float[] block = new float[777];
        for (int i = 0; i < mono.length; i += block.length) {
            int n = Math.min(block.length, mono.length - i);
            System.arraycopy(mono, i, block, 0, n);
            analyzer.add(block, n);
        }
        return analyzer.finish();
    }

    private static void assertGrid(double bpm, double firstMs, BeatGrid grid) {
        assertNotNull("no grid found", grid);
        assertEquals(bpm, grid.bpm(), 0.05);
        assertEquals(firstMs, grid.firstBeatMs(), 3);
    }

    @Test
    public void x0FixturesGiveTheirTempoAndEveryBeat() {
        for (int bpm : new int[]{90, 120, 150}) {
            TrackAnalysis analysis = analyse(Signals.clicks(24000, 8, bpm, 0), 24000);
            assertGrid(bpm, 0, analysis.grid());
            assertEquals(8000, analysis.durationMs(), 0.1);
            for (int beat = 0; beat * 60_000.0 / bpm < 8000; beat++) {
                assertEquals(beat * 60_000.0 / bpm, analysis.grid().beatMs(beat), 3);
            }
            assertTrue(analysis.grid().confidence() > 0.9);
        }
    }

    @Test
    public void offsetsAndFractionalTemposAreFoundAtCommonRates() {
        for (int rate : new int[]{22050, 44100, 48000}) {
            assertGrid(127.3, 211, analyse(Signals.clicks(rate, 40, 127.3, 211), rate).grid());
            assertGrid(64, 500, analyse(Signals.clicks(rate, 40, 64, 500), rate).grid());
            assertGrid(195, 40, analyse(Signals.clicks(rate, 40, 195, 40), rate).grid());
        }
    }

    @Test
    public void gridStaysOnTheBeatAfterTenMinutes() {
        BeatGrid grid = analyse(Signals.clicks(8000, 600, 123.45, 90), 8000).grid();
        long last = (long) (599_000 / (60_000 / 123.45));
        assertEquals(90 + last * 60_000 / 123.45, grid.beatMs(last), 4);
    }

    @Test
    public void softerOffbeatsNoiseAndASilentIntroDoNotMoveTheGrid() {
        int rate = 44100;
        float[] audio = new float[rate * 60];
        double beat = rate * 60 / 124.0;
        for (int k = 0; 5 * rate + k * beat < audio.length; k++) {
            Signals.click(audio, Math.round(5 * rate + k * beat), rate, 1);
            Signals.click(audio, Math.round(5 * rate + (k + 0.5) * beat), rate, 0.06f);
        }
        Signals.addNoise(audio, 0.01f, 7);
        assertGrid(124, 5000 % (60_000 / 124.0), analyse(audio, rate).grid());
    }

    @Test
    public void silenceShortClipsAndNoiseHaveNoReliableGrid() {
        assertNull(analyse(new float[24000 * 10], 24000).grid());
        assertNull(analyse(Signals.clicks(24000, 3, 120, 0), 24000).grid());
        assertNull(analyse(new float[0], 24000).grid());
        float[] noise = new float[24000 * 30];
        Signals.addNoise(noise, 0.5f, 3);
        BeatGrid grid = analyse(noise, 24000).grid();
        assertTrue(grid == null || grid.confidence() < 0.3);
    }

    @Test
    public void waveformStaysBoundedAndKeepsPeaks() {
        float[] audio = new float[8000 * 60 * 25];
        audio[audio.length / 2] = -0.5f;
        TrackAnalysis analysis = analyse(audio, 8000);
        assertTrue(analysis.peaks().length <= Waveform.MAX_BUCKETS);
        assertEquals(analysis.durationMs(), analysis.peaks().length * analysis.bucketMs(), analysis.bucketMs());
        int loud = (int) (analysis.durationMs() / 2 / analysis.bucketMs());
        assertEquals(128, analysis.peaks()[loud] & 0xFF);
    }
}
