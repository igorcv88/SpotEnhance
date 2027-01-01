package io.github.igorcv88.spotenhance.features.mix;

/**
 * Estimates the key of mono PCM and names it in Camelot notation.
 *
 * <p>Spectral peaks between 60 Hz and 2 kHz are collected by pitch class, in tenths of a semitone so
 * that recordings tuned away from 440 Hz still line up. The result is compared with the
 * Krumhansl-Kessler profile of all 24 keys.</p>
 */
final class KeyDetector {
    private static final double[] MAJOR =
            {6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88};
    private static final double[] MINOR =
            {6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17};
    private static final int SIZE = 8192;
    private static final int STEPS = 10;
    private static final double MIN_HZ = 60;
    private static final double MAX_HZ = 2000;
    private static final double MIN_MATCH = 0.4;

    private final int decimation;
    private final double rate;
    private final float[] ring = new float[SIZE];
    private final double[] window = new double[SIZE];
    private final double[] pitches = new double[12 * STEPS];
    private long samples;
    private double sum;
    private int summed;

    KeyDetector(int sampleRate) {
        decimation = Math.max(1, (int) Math.round(sampleRate / 11025.0));
        rate = sampleRate / (double) decimation;
        for (int i = 0; i < SIZE; i++) window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / SIZE);
    }

    void add(float sample) {
        sum += sample;
        if (++summed < decimation) return;
        ring[(int) (samples++ % SIZE)] = (float) (sum / decimation);
        sum = 0;
        summed = 0;
        if (samples >= SIZE && samples % (SIZE / 2) == 0) addSpectrum();
    }

    private void addSpectrum() {
        double[] re = new double[SIZE];
        double[] im = new double[SIZE];
        for (int i = 0; i < SIZE; i++) re[i] = ring[(int) ((samples + i) % SIZE)] * window[i];
        transform(re, im);
        int from = (int) (MIN_HZ * SIZE / rate);
        int to = Math.min(SIZE / 2 - 2, (int) (MAX_HZ * SIZE / rate));
        double[] size = new double[to + 2];
        double loudest = 0;
        for (int i = from - 1; i < size.length; i++) {
            size[i] = Math.hypot(re[i], im[i]);
            loudest = Math.max(loudest, size[i]);
        }
        if (loudest < 1e-2) return;
        for (int i = from; i <= to; i++) {
            if (size[i] < loudest * 0.02 || size[i] <= size[i - 1] || size[i] < size[i + 1]) continue;
            double curve = size[i - 1] - 2 * size[i] + size[i + 1];
            double bin = i + (curve == 0 ? 0 : 0.5 * (size[i - 1] - size[i + 1]) / curve);
            double pitch = 69 + 12 * Math.log(bin * rate / SIZE / 440) / Math.log(2);
            int step = Math.floorMod((int) Math.round(pitch * STEPS), pitches.length);
            // Relative to its own moment, so that loud sections do not decide alone.
            pitches[step] += Math.sqrt(size[i] / loudest);
        }
    }

    /** Camelot name such as {@code 8A}, or null when the music has no clear key. */
    String camelot() {
        double[] classes = classes();
        double best = MIN_MATCH;
        String name = null;
        for (int root = 0; root < 12; root++) {
            double major = correlation(classes, MAJOR, root);
            if (major > best) {
                best = major;
                name = number(root) + "B";
            }
            double minor = correlation(classes, MINOR, root);
            if (minor > best) {
                best = minor;
                name = number(root + 3) + "A";
            }
        }
        return name;
    }

    /** C major is 8 and every fifth up adds one; a minor key has the number of its relative major. */
    private static int number(int majorRoot) {
        return (majorRoot * 7 + 7) % 12 + 1;
    }

    /** Folds the fine histogram into semitones around the tuning that most of the energy agrees on. */
    private double[] classes() {
        double x = 0, y = 0;
        for (int i = 0; i < pitches.length; i++) {
            x += pitches[i] * Math.cos(2 * Math.PI * i / STEPS);
            y += pitches[i] * Math.sin(2 * Math.PI * i / STEPS);
        }
        int tuning = (int) Math.round(Math.atan2(y, x) / (2 * Math.PI) * STEPS);
        double[] classes = new double[12];
        for (int i = 0; i < pitches.length; i++) {
            classes[Math.floorMod(Math.floorDiv(i - tuning + STEPS / 2, STEPS), 12)] += pitches[i];
        }
        return classes;
    }

    private static double correlation(double[] classes, double[] profile, int root) {
        double meanX = 0, meanY = 0;
        for (int i = 0; i < 12; i++) {
            meanX += classes[i] / 12;
            meanY += profile[i] / 12;
        }
        double xy = 0, xx = 0, yy = 0;
        for (int i = 0; i < 12; i++) {
            double dx = classes[(root + i) % 12] - meanX;
            double dy = profile[i] - meanY;
            xy += dx * dy;
            xx += dx * dx;
            yy += dy * dy;
        }
        return xx == 0 ? 0 : xy / Math.sqrt(xx * yy);
    }

    /** In-place radix-2 FFT. */
    private static void transform(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double swap = re[i];
                re[i] = re[j];
                re[j] = swap;
            }
        }
        for (int length = 2; length <= n; length <<= 1) {
            double stepRe = Math.cos(-2 * Math.PI / length);
            double stepIm = Math.sin(-2 * Math.PI / length);
            for (int start = 0; start < n; start += length) {
                double wRe = 1, wIm = 0;
                for (int a = start, b = start + length / 2; b < start + length; a++, b++) {
                    double tRe = re[b] * wRe - im[b] * wIm;
                    double tIm = re[b] * wIm + im[b] * wRe;
                    re[b] = re[a] - tRe;
                    im[b] = im[a] - tIm;
                    re[a] += tRe;
                    im[a] += tIm;
                    double next = wRe * stepRe - wIm * stepIm;
                    wIm = wRe * stepIm + wIm * stepRe;
                    wRe = next;
                }
            }
        }
    }
}
