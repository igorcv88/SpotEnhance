package io.github.igorcv88.localmixlab.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.igorcv88.localmixlab.Signals;
import io.github.igorcv88.localmixlab.analysis.BeatGrid;
import io.github.igorcv88.localmixlab.audio.PcmStream;

public final class MixTest {
    private static final MixPlan.Track A = new MixPlan.Track("content://t/a", "a", "a".repeat(64));
    private static final MixPlan.Track B = new MixPlan.Track("content://t/b", "b", "b".repeat(64));
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private int open;

    /** Plays {@code mono} on the left channel for A and on the right for B. */
    private PcmStream stream(float[] mono, int rate, boolean leftSide, double startMs) {
        open++;
        return new PcmStream() {
            private int next = (int) Math.round(startMs * rate / 1000);
            @Override public int sampleRate() { return rate; }
            @Override public int read(float[] stereo, int frames) {
                int n = Math.min(Math.min(frames, 500), mono.length - next);
                if (n <= 0) return -1;
                for (int i = 0; i < n; i++) {
                    stereo[2 * i] = leftSide ? mono[next + i] : 0;
                    stereo[2 * i + 1] = leftSide ? 0 : mono[next + i];
                }
                next += n;
                return n;
            }
            @Override public void close() { open--; }
        };
    }

    private short[] render(MixPlan plan, double start, float[] a, int rateA, float[] b, int rateB)
            throws Exception {
        List<short[]> blocks = new ArrayList<>();
        int total = 0;
        try (MixRenderer renderer = new MixRenderer(plan, start, (track, ms) -> track.equals(A)
                ? stream(a, rateA, true, ms) : stream(b, rateB, false, ms))) {
            short[] block = new short[2048];
            for (int n; (n = renderer.render(block, 1024)) > 0; total += n) {
                blocks.add(Arrays.copyOf(block, 2 * n));
            }
        }
        short[] all = new short[2 * total];
        int at = 0;
        for (short[] block : blocks) {
            System.arraycopy(block, 0, all, at, block.length);
            at += block.length;
        }
        return all;
    }

    /** Milliseconds at which clicks start on one channel. */
    private static List<Double> onsets(short[] pcm, int channel, double from, double to) {
        List<Double> found = new ArrayList<>();
        int quiet = 100000;
        for (int i = (int) (from * 48); i < to * 48 && 2 * i < pcm.length; i++) {
            if (Math.abs(pcm[2 * i + channel]) > 400) {
                if (quiet > 2000) found.add(i / 48.0);
                quiet = 0;
            } else {
                quiet++;
            }
        }
        return found;
    }

    private static MixPlan plan(double start, double fade, double cue, double speed) {
        return new MixPlan(A, B, start, fade, cue, speed, MixPlan.Curve.EQUAL_POWER, 0);
    }

    @Test
    public void matchedBeatsCoincideThroughoutTheOverlap() throws Exception {
        TransitionPlanner.Side a = new TransitionPlanner.Side(A, 30_000, new BeatGrid(120, 100, 1));
        TransitionPlanner.Side b = new TransitionPlanner.Side(B, 40_000, new BeatGrid(126, 230, 1));
        MixPlan plan = TransitionPlanner.propose(a, b, 16);
        short[] out = render(plan, 0, Signals.clicks(44100, 30, 120, 100), 44100,
                Signals.clicks(48000, 40, 126, 230), 48000);

        List<Double> beatsA = onsets(out, 0, plan.fadeStartMs() + 1200, plan.fadeEndMs() - 1200);
        List<Double> beatsB = onsets(out, 1, plan.fadeStartMs() + 1200, plan.fadeEndMs() - 1200);
        assertEquals(12, beatsA.size(), 1);
        assertEquals(beatsA.size(), beatsB.size());
        for (int i = 0; i < beatsA.size(); i++) assertEquals(beatsA.get(i), beatsB.get(i), 1.0);

        List<Double> later = onsets(out, 1, plan.fadeEndMs() + MixTimeline.RAMP_MS + 500, 1e9);
        assertEquals("B returns to its own tempo", 60_000 / 126.0, later.get(1) - later.get(0), 0.1);
        assertEquals("streams closed", 0, open);
    }

    @Test
    public void tracksPlayAloneOutsideTheOverlapAndTheMixEndsWithB() throws Exception {
        float[] tone = new float[48000 * 10];
        Arrays.fill(tone, 0.5f);
        short[] out = render(plan(6000, 2000, 1000, 1), 0, tone, 48000, tone, 48000);
        short full = (short) Math.round(0.5 * Math.sqrt(0.5) * 32767);
        assertEquals(full, out[2 * 48 * 5000], 1);
        assertEquals(0, out[2 * 48 * 5000 + 1]);
        assertEquals(0, out[2 * 48 * 9000]);
        assertEquals(full, out[2 * 48 * 9000 + 1], 1);
        double mid = 0.5 * 0.5 * 32767;
        assertEquals(mid, out[2 * 48 * 7000], 2);
        assertEquals(mid, out[2 * 48 * 7000 + 1], 2);
        assertEquals("6 s of A, then 9 s of B", 15_000, out.length / 96.0, 1);
    }

    @Test
    public void resumingAnywhereContinuesTheSameAudio() throws Exception {
        float[] a = Signals.clicks(44100, 20, 120, 0);
        float[] b = Signals.clicks(44100, 30, 125, 0);
        MixPlan plan = plan(10_000, 8000, 480, 0.96);
        List<Double> whole = onsets(render(plan, 0, a, 44100, b, 44100), 1, 0, 1e9);
        for (double start : new double[]{9000, 12_345, 21_000, 30_000}) {
            List<Double> resumed = onsets(render(plan, start, a, 44100, b, 44100), 1, 5, 1e9);
            int offset = whole.size() - resumed.size();
            for (int i = 1; i < resumed.size(); i++) {
                assertEquals("from " + start, whole.get(offset + i), resumed.get(i) + start, 0.5);
            }
        }
    }

    @Test
    public void fullScaleTracksNeverClip() throws Exception {
        float[] loud = new float[48000 * 6];
        Arrays.fill(loud, 1f);
        MixPlan plan = plan(2000, 2000, 0, 1);
        try (MixRenderer renderer = new MixRenderer(plan, 0,
                (track, ms) -> stream(loud, 48000, true, ms))) {
            short[] block = new short[2048];
            int peak = 0;
            for (int n; (n = renderer.render(block, 1024)) > 0; ) {
                for (int i = 0; i < 2 * n; i++) peak = Math.max(peak, Math.abs(block[i]));
            }
            assertEquals(32767, peak, 2);
        }
    }

    @Test
    public void plannerMatchesTempoOnlyWhenCloseAndEditsStayInsideTheTracks() {
        assertEquals(1.05, TransitionPlanner.matchSpeed(new BeatGrid(126, 0, 1), new BeatGrid(120, 0, 1)), 1e-9);
        assertEquals(1, TransitionPlanner.matchSpeed(new BeatGrid(85, 0, 1), new BeatGrid(170, 0, 1)), 1e-9);
        assertEquals(1, TransitionPlanner.matchSpeed(new BeatGrid(120, 0, 1), new BeatGrid(95, 0, 1)), 0);
        assertEquals(1, TransitionPlanner.matchSpeed(null, new BeatGrid(95, 0, 1)), 0);

        TransitionPlanner.Side a = new TransitionPlanner.Side(A, 30_000, new BeatGrid(120, 100, 1));
        TransitionPlanner.Side b = new TransitionPlanner.Side(B, 20_000, new BeatGrid(120, 200, 1));
        MixPlan plan = TransitionPlanner.propose(a, b, 16);
        assertEquals(8000, plan.fadeMs(), 1e-6);
        assertEquals(21_600, plan.fadeStartMs(), 1e-6);
        assertSame("A would end first", plan, TransitionPlanner.moveStart(plan, a, 1));
        assertEquals(21_100, TransitionPlanner.moveStart(plan, a, -1).fadeStartMs(), 1e-6);
        assertSame(plan, TransitionPlanner.moveCue(plan, b, -1));
        assertEquals(700, TransitionPlanner.moveCue(plan, b, 1).cueMs(), 1e-6);
        assertEquals(13_600, TransitionPlanner.resize(plan, a, b, 32).fadeStartMs(), 1e-6);
        assertSame("longer than B", plan, TransitionPlanner.resize(plan, a, b, 64));
    }

    @Test
    public void veryShortAndGridlessTracksStillGetAValidPlan() {
        MixPlan plan = TransitionPlanner.propose(new TransitionPlanner.Side(A, 900, null),
                new TransitionPlanner.Side(B, 100, null), 16);
        assertEquals(MixPlan.MIN_FADE_MS, plan.fadeMs(), 0);
        assertTrue(plan.fadeStartMs() >= 0);
    }

    @Test
    public void plansSurviveOnDiskNewestFirstAndDamagedOnesAreSkipped() throws Exception {
        File directory = new File(folder.getRoot(), "plans");
        PlanStore store = new PlanStore(directory);
        assertTrue(store.list().isEmpty());
        MixPlan plan = plan(6000, 2000, 1000, 0.97).withPosition(4321).withCurve(MixPlan.Curve.LINEAR);
        store.save(plan);
        assertEquals(plan, new PlanStore(directory).find(A.hash(), B.hash()));
        store.save(plan.withPosition(5000));
        assertEquals("one file per pair", List.of(plan.withPosition(5000)), store.list());

        MixPlan reverse = new MixPlan(B, A, 0, 500, 0, 1, MixPlan.Curve.LINEAR, 0);
        store.save(reverse);
        for (File file : directory.listFiles()) {
            if (file.getName().startsWith("a")) assertTrue(file.setLastModified(1000));
        }
        assertEquals(reverse, store.list().get(0));
        Files.write(new File(directory, "x.plan.json").toPath(), "{}".getBytes());
        assertEquals(2, store.list().size());
        assertNull(store.find(A.hash(), A.hash()));
    }
}
