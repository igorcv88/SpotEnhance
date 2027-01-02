package io.github.igorcv88.spotenhance.features.mix;

import java.util.Arrays;

/**
 * Streaming analysis of mono PCM. Memory is fixed by {@link #MAX_ENVELOPE} and
 * {@link BandWaveform#MAX_BUCKETS}: samples are never kept.
 *
 * <p>Method: energy rises (full band plus low band) sampled at 400 Hz form an onset envelope. Its
 * autocorrelation gives the beat period, and a weighted line fitted through the onsets nearest to
 * the predicted beats refines period and offset, starting from the 16 clearest beats. The grid is
 * constant. When the music has a clear pulse but jumps between its parts, such as in a medley, the beats
 * are followed one by one instead.</p>
 */
final class TrackAnalyzer {
    static final int ENVELOPE_RATE = 400;
    /** Beats are read from the first 20 minutes; the waveform covers the whole track. */
    static final int MAX_ENVELOPE = 20 * 60 * ENVELOPE_RATE;
    private static final int MIN_ENVELOPE = 4 * ENVELOPE_RATE;
    private static final double MIN_TEMPO = 60;
    private static final double MAX_TEMPO = 200;
    private static final double RELEASE = Math.exp(-1000.0 / ENVELOPE_RATE / 30.0);
    private static final double FLOOR = 1e-6;
    private static final int SEED_BEATS = 16;
    /** Noise has a best period too, but hardly repeats with it. */
    private static final double CLEAR_PULSE = 0.15;
    /** How strongly followed beats keep their distance. */
    private static final double TIGHTNESS = 1600;

    private final int sampleRate;
    private final double expectedBpm;
    private final double lowPass;
    private final BandWaveform waveform;
    private final KeyDetector key;
    private float[] onsets = new float[ENVELOPE_RATE * 60];
    private float[] basses = new float[ENVELOPE_RATE * 60];
    private int hops;
    private long frames;
    private long nextHop;
    private long closedHops;
    private int inHop;
    private double low;
    private double fullEnergy;
    private double lowEnergy;
    private double fullEnvelope = FLOOR;
    private double lowEnvelope = FLOOR;
    private double pulse;
    private double[] followed;

    TrackAnalyzer(int sampleRate) {
        this(sampleRate, 0);
    }

    /** @param expectedBpm tempo known from elsewhere, or 0; beats are then only looked for close to it */
    TrackAnalyzer(int sampleRate, double expectedBpm) {
        this.expectedBpm = expectedBpm;
        if (sampleRate < 4000) throw new IllegalArgumentException("Unsupported sample rate " + sampleRate);
        this.sampleRate = sampleRate;
        this.lowPass = 1 - Math.exp(-2 * Math.PI * 150 / sampleRate);
        this.waveform = new BandWaveform(sampleRate);
        this.key = new KeyDetector(sampleRate);
        this.nextHop = hopEnd(1);
    }

    /** Hops are not a whole number of samples at 44.1 kHz; computing each end avoids drift. */
    private long hopEnd(long hop) {
        return hop * sampleRate / ENVELOPE_RATE;
    }

    void add(float[] mono, int count) {
        for (int i = 0; i < count; i++) {
            float sample = mono[i];
            waveform.add(sample);
            key.add(sample);
            low += lowPass * (sample - low);
            fullEnergy += sample * sample;
            lowEnergy += low * low;
            inHop++;
            if (++frames == nextHop) closeHop();
        }
    }

    private void closeHop() {
        double full = fullEnergy / inHop;
        double bass = lowEnergy / inHop;
        fullEnergy = lowEnergy = 0;
        inHop = 0;
        if (hops < MAX_ENVELOPE) {
            if (hops == onsets.length) {
                onsets = Arrays.copyOf(onsets, Math.min(MAX_ENVELOPE, onsets.length * 2));
                basses = Arrays.copyOf(basses, onsets.length);
            }
            double nextFull = Math.max(FLOOR, Math.max(full, fullEnvelope * RELEASE));
            double nextBass = Math.max(FLOOR, Math.max(bass, lowEnvelope * RELEASE));
            basses[hops] = (float) bass;
            onsets[hops++] = (float) (Math.max(0, Math.log(nextFull / fullEnvelope))
                    + Math.max(0, Math.log(nextBass / lowEnvelope)));
            fullEnvelope = nextFull;
            lowEnvelope = nextBass;
        }
        nextHop = hopEnd(++closedHops + 1);
    }

    TrackAnalysis finish() {
        BeatGrid grid = findGrid();
        return new TrackAnalysis(frames * 1000.0 / sampleRate, grid, key.camelot(), grid == null ? 0 : findDownbeat(grid),
                waveform.bucketMs(), waveform.low(), waveform.mid(), waveform.high(), followed);
    }

    /** Which of the first four beats starts a bar: the one whose every fourth beat has the most bass. */
    private int findDownbeat(BeatGrid grid) {
        double[] strength = new double[TrackAnalysis.BEATS_PER_BAR];
        double first = grid.firstBeatMs() * ENVELOPE_RATE / 1000;
        double period = grid.periodMs() * ENVELOPE_RATE / 1000;
        for (int beat = 0; followed != null ? beat < followed.length : first + beat * period < hops; beat++) {
            int start = (int) Math.round(followed != null ? followed[beat] * ENVELOPE_RATE / 1000 : first + beat * period);
            for (int i = 0; i < period / 2; i++) strength[beat % strength.length] += at(basses, start + i);
        }
        int best = 0;
        for (int i = 1; i < strength.length; i++) if (strength[i] > strength[best] * 1.1) best = i;
        return best;
    }

    private BeatGrid findGrid() {
        if (hops < MIN_ENVELOPE) return null;
        float[] smooth = smooth();
        double period = findPeriod(smooth);
        if (period == 0) return null;
        BeatGrid grid = fit(smooth, period);
        if (pulse < CLEAR_PULSE) return grid;
        BeatGrid loose = follow(smooth, refine(smooth, period));
        // Following always fits a little better; a steady grid is more exact when it covers the whole track.
        if (grid != null && loose.confidence() < grid.confidence() * 1.5 + TrackAnalysis.MIN_CONFIDENCE) {
            followed = null;
            return grid;
        }
        return loose;
    }

    /** Triangular ±2 hop (5 ms) smoothing, so periods between two hops still line up. */
    private float[] smooth() {
        float[] out = new float[hops];
        for (int i = 0; i < hops; i++) {
            out[i] = (3 * at(onsets, i) + 2 * (at(onsets, i - 1) + at(onsets, i + 1))
                    + at(onsets, i - 2) + at(onsets, i + 2)) / 9f;
        }
        return out;
    }

    private float at(float[] values, int index) {
        return index < 0 || index >= hops ? 0f : values[index];
    }

    /**
     * The beat is the pulse that the music also repeats with after two beats and after a bar. Without the
     * longer repeats, a syncopated rhythm such as 3+3+2 makes two thirds of the tempo look as good.
     */
    private double findPeriod(float[] x) {
        double mean = 0;
        for (float v : x) mean += v;
        mean /= x.length;
        int min = (int) Math.floor(60.0 * ENVELOPE_RATE / MAX_TEMPO) - 2;
        int max = (int) Math.ceil(60.0 * ENVELOPE_RATE / MIN_TEMPO) + 2;
        double zero = correlate(x, mean, 0);
        if (zero <= 0) return 0;
        double[] r = new double[max + 1];
        for (int lag = min; lag <= max; lag++) r[lag] = correlate(x, mean, lag) / zero;

        double[] longer = new double[4 * max + 9];
        for (int lag = 2 * min; lag < longer.length; lag++) {
            longer[lag] = lag <= max ? r[lag] : correlate(x, mean, lag) / zero;
        }

        int expected = expected(r, min, max);
        if (expected > 0) {
            pulse = r[expected];
            return expected + vertex(r[expected - 1], r[expected], r[expected + 1]);
        }
        int best = min + 1;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int lag = min + 1; lag < max; lag++) {
            double octaves = Math.log(60.0 * ENVELOPE_RATE / lag / 120) / Math.log(2);
            double support = r[lag] + strongest(longer, 2 * lag, 2) + strongest(longer, 4 * lag, 4);
            double score = support * Math.exp(-0.5 * octaves * octaves);
            if (score > bestScore) {
                bestScore = score;
                best = lag;
            }
        }
        if (r[best] < 0.05) return 0;
        // Every multiple of the beat correlates too; take the half while it is as strong.
        while (best / 2 > min) {
            int half = best / 2;
            for (int lag = half - 2; lag <= half + 2; lag++) {
                if (lag > min && r[lag] > r[half]) half = lag;
            }
            if (r[half] < 0.8 * r[best]) break;
            best = half;
        }
        pulse = r[best];
        return best + vertex(r[best - 1], r[best], r[best + 1]);
    }

    /** Strongest pulse near the expected tempo, or 0. Parts of a medley differ a little from its mean. */
    private int expected(double[] r, int min, int max) {
        if (!(expectedBpm > 0)) return 0;
        double lag = 60.0 * ENVELOPE_RATE / expectedBpm;
        int best = 0;
        for (int i = Math.max(min + 1, (int) (lag * 0.96)); i <= Math.min(max - 1, Math.ceil(lag * 1.04)); i++) {
            if (r[i] >= 0.05 && (best == 0 || r[i] > r[best])) best = i;
        }
        return best;
    }

    private static double strongest(double[] values, int centre, int reach) {
        double best = 0;
        for (int i = centre - reach; i <= centre + reach; i++) best = Math.max(best, values[i]);
        return best;
    }

    /** Reads the period from up to 16 beats at once, which hides the rounding to hops. */
    private static double refine(float[] x, double period) {
        double mean = 0;
        for (float v : x) mean += v;
        mean /= x.length;
        for (int beats = 4; beats <= 16; beats *= 2) {
            int centre = (int) Math.round(period * beats);
            if (centre > x.length / 2) break;
            int reach = Math.max(2, beats);
            double[] r = new double[2 * reach + 3];
            int best = 1;
            for (int i = 0; i < r.length; i++) r[i] = correlate(x, mean, centre - reach - 1 + i);
            for (int i = 1; i < r.length - 1; i++) if (r[i] > r[best]) best = i;
            period = (centre - reach - 1 + best + vertex(r[best - 1], r[best], r[best + 1])) / beats;
        }
        return period;
    }

    /** Finds the chain of beats with the strongest onsets whose distances stay close to {@code period}. */
    private BeatGrid follow(float[] x, double period) {
        int min = (int) (period * 0.8);
        int max = (int) Math.ceil(period * 1.25);
        double[] penalty = new double[max + 1];
        for (int lag = min; lag <= max; lag++) {
            double stretch = Math.log(lag / period);
            penalty[lag] = TIGHTNESS * stretch * stretch;
        }
        double mean = 0, square = 0;
        for (float v : x) {
            mean += v / x.length;
            square += (double) v * v / x.length;
        }
        double scale = 1 / Math.sqrt(Math.max(1e-12, square - mean * mean));
        double[] score = new double[x.length];
        int[] previous = new int[x.length];
        for (int i = 0; i < x.length; i++) {
            double best = 0;
            previous[i] = -1;
            for (int lag = min; i >= max && lag <= max; lag++) {
                double candidate = score[i - lag] - penalty[lag];
                if (previous[i] < 0 || candidate > best) {
                    best = candidate;
                    previous[i] = i - lag;
                }
            }
            score[i] = best + x[i] * scale;
        }
        int end = x.length - 1;
        for (int i = x.length - 1; i > x.length - 1 - max && i >= 0; i--) if (score[i] > score[end]) end = i;
        int count = 0;
        for (int i = end; i >= 0; i = previous[i]) count++;
        double[] beats = new double[count];
        for (int i = end; i >= 0; i = previous[i]) {
            beats[--count] = Math.max(0, i + vertex(at(x, i - 1), x[i], at(x, i + 1)));
        }
        double confidence = confidence(beats, period);
        for (int i = 0; i < beats.length; i++) beats[i] *= 1000.0 / ENVELOPE_RATE;
        followed = beats;
        return new BeatGrid(60.0 * ENVELOPE_RATE / period, beats[0], confidence);
    }

    private double confidence(double[] beats, double period) {
        double on = 0, total = 0;
        for (int i = 0, next = 0; i < hops; i++) {
            while (next < beats.length - 1 && Math.abs(beats[next + 1] - i) <= Math.abs(beats[next] - i)) next++;
            total += onsets[i];
            if (Math.abs(beats[next] - i) <= 4) on += onsets[i];
        }
        double chance = Math.min(0.9, 9 / period);
        return total == 0 ? 0 : (on / total - chance) / (1 - chance);
    }

    private static double correlate(float[] x, double mean, int lag) {
        double sum = 0;
        for (int i = lag; i < x.length; i++) sum += (x[i] - mean) * (x[i - lag] - mean);
        return sum / (x.length - lag);
    }

    /** Offset of a parabola's peak from its middle sample. */
    private static double vertex(double left, double middle, double right) {
        double curve = left - 2 * middle + right;
        return curve >= 0 ? 0 : Math.max(-0.5, Math.min(0.5, 0.5 * (left - right) / curve));
    }

    private BeatGrid fit(float[] x, double period) {
        double anchor = seed(x, period);
        int reach = SEED_BEATS;
        int all = (int) Math.ceil(hops / period) + 1;
        while (true) {
            double w = 0, wk = 0, wt = 0, wkk = 0, wkt = 0;
            int window = (int) Math.max(3, Math.round(period * 0.08));
            for (int k = -reach; k <= reach; k++) {
                int peak = peakNear(x, anchor + k * period, window);
                if (peak < 0) continue;
                double weight = x[peak];
                double time = peak + vertex(at(x, peak - 1), x[peak], at(x, peak + 1));
                w += weight;
                wk += weight * k;
                wt += weight * time;
                wkk += weight * k * k;
                wkt += weight * k * time;
            }
            double spread = w * wkk - wk * wk;
            if (spread <= 0) return null;
            double slope = (w * wkt - wk * wt) / spread;
            // A fit that leaves the detected tempo followed noise instead of beats.
            if (Math.abs(slope / period - 1) > 0.02) return null;
            anchor = (wt - slope * wk) / w;
            period = slope;
            if (reach >= all) break;
            reach = Math.min(all, reach * 2);
        }
        double bpm = 60.0 * ENVELOPE_RATE / period;
        if (bpm < BeatGrid.MIN_BPM || bpm > BeatGrid.MAX_BPM) return null;
        double first = anchor - Math.floor(anchor / period) * period;
        // A beat at the very start can land a fraction before zero; do not skip to the next one.
        if (period - first < 2) first = 0;
        return new BeatGrid(bpm, first * 1000 / ENVELOPE_RATE, confidence(first, period));
    }

    /** Start of the 16-beat stretch with the strongest onsets on a grid of {@code period}. */
    private double seed(float[] x, double period) {
        int span = (int) Math.ceil(period * (SEED_BEATS - 1));
        double best = -1;
        int start = 0;
        for (int i = 0; i == 0 || i + span < x.length; i++) {
            double sum = 0;
            for (int k = 0; k < SEED_BEATS; k++) sum += at(x, (int) Math.round(i + k * period));
            if (sum > best) {
                best = sum;
                start = i;
            }
        }
        return start;
    }

    private int peakNear(float[] x, double centre, int window) {
        int from = Math.max(0, (int) Math.round(centre) - window);
        int to = Math.min(x.length - 1, (int) Math.round(centre) + window);
        int best = -1;
        for (int i = from; i <= to; i++) {
            if (x[i] > 0 && (best < 0 || x[i] > x[best])) best = i;
        }
        return best;
    }

    /** Onset energy within 10 ms of a beat, above what an unrelated grid would collect. */
    private double confidence(double first, double period) {
        double on = 0, total = 0;
        for (int i = 0; i < hops; i++) {
            double phase = (i - first) / period;
            double distance = Math.abs(phase - Math.rint(phase)) * period;
            total += onsets[i];
            if (distance <= 4) on += onsets[i];
        }
        double chance = Math.min(0.9, 9 / period);
        return total == 0 ? 0 : (on / total - chance) / (1 - chance);
    }
}
