package io.github.igorcv88.localmixlab.mix;

import java.io.IOException;

import io.github.igorcv88.localmixlab.audio.PcmStream;

/** Reads a stream at a variable rate with four-point Hermite interpolation. */
final class VarispeedReader {
    private static final int BLOCK = 2048;

    private final PcmStream source;
    private final double step;
    private final float[] block = new float[BLOCK * 2];
    /** Four consecutive source frames; output lies between the second and the third. */
    private final float[] left = new float[4];
    private final float[] right = new float[4];
    private int available;
    private int next;
    private int trailing;
    private double fraction;
    private boolean primed;

    float outLeft;
    float outRight;

    VarispeedReader(PcmStream source, int outputRate) {
        this.source = source;
        this.step = (double) source.sampleRate() / outputRate;
    }

    /** Computes the next output frame; returns {@code false} once the source is exhausted. */
    boolean advance(double speed) throws IOException {
        if (!primed) {
            primed = true;
            for (int i = 0; i < 3; i++) shift();
        }
        while (fraction >= 1) {
            shift();
            fraction -= 1;
        }
        if (trailing >= 3) {
            outLeft = outRight = 0;
            return false;
        }
        float t = (float) fraction;
        outLeft = interpolate(left, t);
        outRight = interpolate(right, t);
        fraction += step * speed;
        return true;
    }

    private void shift() throws IOException {
        System.arraycopy(left, 1, left, 0, 3);
        System.arraycopy(right, 1, right, 0, 3);
        if (trailing == 0 && next == available) {
            next = 0;
            do {
                available = source.read(block, BLOCK);
            } while (available == 0);
        }
        if (available < 0 || trailing > 0) {
            trailing++;
            left[3] = right[3] = 0;
            return;
        }
        left[3] = block[2 * next];
        right[3] = block[2 * next + 1];
        next++;
    }

    private static float interpolate(float[] y, float t) {
        float a = 0.5f * (y[3] - y[0]) + 1.5f * (y[1] - y[2]);
        float b = y[0] - 2.5f * y[1] + 2 * y[2] - 0.5f * y[3];
        float c = 0.5f * (y[2] - y[0]);
        return ((a * t + b) * t + c) * t + y[1];
    }

    void close() {
        source.close();
    }
}
