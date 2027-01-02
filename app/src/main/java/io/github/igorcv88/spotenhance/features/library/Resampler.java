package io.github.igorcv88.spotenhance.features.library;

/** Changes the sample rate of interleaved stereo audio with a windowed sinc filter, block by block. */
final class Resampler {
    private static final int TAPS = 128;
    private static final double KAISER_BETA = 9;
    /** Leaves room for the slope of the filter below half of the lower rate. */
    private static final double CUTOFF = 0.9525;

    private final int up;
    private final int down;
    private final int taps;
    private final float[][] phases;
    private float[] history;
    private int frames;
    /** Position of the next output frame, in 1/up input frames from the first frame in the history. */
    private long position;

    Resampler(int from, int to) {
        if (from <= 0 || to <= 0) throw new IllegalArgumentException("Bad sample rate");
        int divisor = divisor(from, to);
        up = to / divisor;
        down = from / divisor;
        taps = from <= to ? TAPS : (int) Math.ceil((double) TAPS * from / to / 2) * 2;
        phases = new float[up][taps];
        double cutoff = CUTOFF * Math.min(1, (double) to / from);
        for (int phase = 0; phase < up; phase++) {
            double sum = 0;
            double[] weights = new double[taps];
            for (int i = 0; i < taps; i++) {
                double at = i - (taps / 2 - 1) - (double) phase / up;
                weights[i] = cutoff * sinc(cutoff * at) * window(at / (taps / 2.0));
                sum += weights[i];
            }
            for (int i = 0; i < taps; i++) phases[phase][i] = (float) (weights[i] / sum);
        }
        // Silence before the first frame, so that the output is not delayed.
        frames = taps / 2 - 1;
        history = new float[2 * frames];
    }

    /** Takes the next frames and returns all output they complete. */
    float[] process(float[] stereo, int count) {
        float[] input = new float[2 * (frames + count)];
        System.arraycopy(history, 0, input, 0, 2 * frames);
        System.arraycopy(stereo, 0, input, 2 * frames, 2 * count);
        frames += count;
        long available = frames - taps < 0 ? 0 : ((long) (frames - taps + 1) * up - 1 - position) / down + 1;
        float[] output = new float[(int) Math.max(0, available) * 2];
        for (int i = 0; i < output.length; i += 2) {
            int first = (int) (position / up);
            float[] weights = phases[(int) (position % up)];
            float left = 0;
            float right = 0;
            for (int k = 0, at = 2 * first; k < taps; k++, at += 2) {
                left += weights[k] * input[at];
                right += weights[k] * input[at + 1];
            }
            output[i] = left;
            output[i + 1] = right;
            position += down;
        }
        int used = (int) Math.min(frames, position / up);
        position -= (long) used * up;
        frames -= used;
        history = java.util.Arrays.copyOfRange(input, 2 * used, 2 * (used + frames));
        return output;
    }

    /** Returns what is left after the last frame. */
    float[] finish() {
        return process(new float[taps], taps / 2);
    }

    private static int divisor(int a, int b) {
        return b == 0 ? a : divisor(b, a % b);
    }

    private static double sinc(double x) {
        return x == 0 ? 1 : Math.sin(Math.PI * x) / (Math.PI * x);
    }

    private static double window(double x) {
        return Math.abs(x) >= 1 ? 0 : bessel(KAISER_BETA * Math.sqrt(1 - x * x)) / bessel(KAISER_BETA);
    }

    private static double bessel(double x) {
        double sum = 1;
        double term = 1;
        for (int k = 1; k < 40; k++) {
            term *= x / 2 / k * (x / 2 / k);
            sum += term;
        }
        return sum;
    }
}
