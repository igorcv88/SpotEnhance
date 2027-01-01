package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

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
    public void followsBeatsThatJumpBetweenTheParts() {
        int rate = 8000;
        float[] audio = new float[rate * 240];
        double period = 60.0 / 147;
        double at = 0.1;
        java.util.List<Double> expected = new java.util.ArrayList<>();
        for (int beat = 0; at < 239; beat++) {
            Signals.click(audio, Math.round(at * rate), rate, 1);
            expected.add(at * 1000);
            // Every part starts a little late, never by whole beats.
            at += beat % 64 == 63 ? period * 1.13 : period;
        }
        TrackAnalysis analysis = analyse(audio, rate);
        assertTrue(analysis.hasBeats());
        assertEquals(147, analysis.grid().bpm(), 0.2);
        int near = 0;
        for (double time : expected) {
            for (int i = 0; i < analysis.beatCount(); i++) {
                if (Math.abs(analysis.beatMs(i) - time) < 15) {
                    near++;
                    break;
                }
            }
        }
        assertTrue(near + " of " + expected.size(), near > expected.size() * 0.9);
    }

    /** The 3+3+2 bass of Brazilian funk repeats every one and a half beats, which used to give 97 instead of 145. */
    @Test
    public void syncopatedBassKeepsTheTempo() {
        int rate = 24000;
        float[] audio = new float[rate * 90];
        double step = rate * 60 / 145.0 / 4;
        for (int bar = 0; bar * 16 * step < audio.length; bar++) {
            for (int hit : new int[]{0, 6, 12}) Signals.click(audio, Math.round((bar * 16 + hit) * step), rate, 1);
            for (int hit : new int[]{4, 8}) Signals.click(audio, Math.round((bar * 16 + hit) * step), rate, 0.35f);
        }
        assertEquals(145, analyse(audio, rate).grid().bpm(), 0.3);
    }

    @Test
    public void aKnownTempoDecidesBetweenPulses() {
        float[] clicks = Signals.clicks(24000, 30, 150, 0);
        for (double known : new double[]{75, 150, 148}) {
            TrackAnalyzer analyzer = new TrackAnalyzer(24000, known);
            analyzer.add(clicks, clicks.length);
            assertEquals(known == 75 ? 75 : 150, analyzer.finish().grid().bpm(), 0.1);
        }
        TrackAnalyzer wrong = new TrackAnalyzer(24000, 111);
        wrong.add(clicks, clicks.length);
        assertEquals(150, wrong.finish().grid().bpm(), 0.1);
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
    public void theHardestBeatStartsTheBar() {
        int rate = 24000;
        float[] audio = new float[rate * 30];
        for (int k = 0; k * rate / 2 < audio.length; k++) Signals.click(audio, k * rate / 2L, rate, k % 4 == 2 ? 1.2f : 0.3f);
        TrackAnalysis analysis = analyse(audio, rate);
        assertEquals(2, analysis.downbeat());
        assertEquals(1, analysis.beatInBar(2));
        assertEquals(3, analysis.beatInBar(0));
        assertEquals(4, analysis.beatInBar(5));
        assertTrue(analysis.hasBeats());
    }

    @Test
    public void waveformCoversTheTrackInWholeMilliseconds() {
        TrackAnalysis analysis = analyse(new float[44100 * 165], 44100);
        assertEquals(20, analysis.bucketMs());
        assertEquals(8250, analysis.low().length);
        assertEquals(0, analyse(new float[0], 44100).low().length);
    }

    @Test
    public void waveformOfALongTrackStaysBounded() {
        float[] audio = new float[8000 * 60 * 25];
        audio[audio.length / 2] = -0.5f;
        TrackAnalysis analysis = analyse(audio, 8000);
        assertTrue(analysis.low().length <= BandWaveform.MAX_BUCKETS);
        assertEquals(analysis.durationMs(), analysis.low().length * (double) analysis.bucketMs(), analysis.bucketMs());
        int loud = (int) (analysis.durationMs() / 2 / analysis.bucketMs());
        assertTrue((analysis.high()[loud] & 0xFF) > 0);
        assertEquals(0, analysis.high()[loud - 2]);
    }

    @Test
    public void tonesLandInTheirBand() {
        assertEquals(0, loudestBand(60));
        assertEquals(1, loudestBand(800));
        assertEquals(2, loudestBand(9000));
    }

    private static int loudestBand(double hz) {
        float[] audio = new float[44100];
        for (int i = 0; i < audio.length; i++) audio[i] = (float) (0.8 * Math.sin(2 * Math.PI * hz * i / 44100));
        TrackAnalysis analysis = analyse(audio, 44100);
        int[] levels = {analysis.low()[25] & 0xFF, analysis.mid()[25] & 0xFF, analysis.high()[25] & 0xFF};
        int best = 0;
        for (int i = 1; i < 3; i++) if (levels[i] > levels[best]) best = i;
        return best;
    }
}
