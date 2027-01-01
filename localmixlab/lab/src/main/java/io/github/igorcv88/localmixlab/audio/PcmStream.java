package io.github.igorcv88.localmixlab.audio;

import java.io.Closeable;
import java.io.IOException;

/** Sequential decoded audio as interleaved stereo floats in {@code [-1, 1]}. */
public interface PcmStream extends Closeable {
    int sampleRate();

    /** Reads up to {@code frames} stereo frames; returns how many, or {@code -1} at the end. */
    int read(float[] stereo, int frames) throws IOException;

    @Override
    void close();
}
