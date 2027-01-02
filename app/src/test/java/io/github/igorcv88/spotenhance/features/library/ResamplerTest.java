package io.github.igorcv88.spotenhance.features.library;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public final class ResamplerTest {
    private static float[] sine(double hz, int rate, int frames) {
        float[] stereo = new float[2 * frames];
        for (int i = 0; i < frames; i++) {
            stereo[2 * i] = (float) (0.5 * Math.sin(2 * Math.PI * hz * i / rate));
            stereo[2 * i + 1] = -stereo[2 * i];
        }
        return stereo;
    }

    private static float[] convert(float[] input, int from, int to, int block) {
        Resampler resampler = new Resampler(from, to);
        List<float[]> parts = new ArrayList<>();
        for (int at = 0; at < input.length; at += 2 * block) {
            int count = Math.min(block, (input.length - at) / 2);
            parts.add(resampler.process(java.util.Arrays.copyOfRange(input, at, at + 2 * count), count));
        }
        parts.add(resampler.finish());
        float[] all = new float[parts.stream().mapToInt(part -> part.length).sum()];
        int at = 0;
        for (float[] part : parts) {
            System.arraycopy(part, 0, all, at, part.length);
            at += part.length;
        }
        return all;
    }

    @Test
    public void keepsToneLengthAndTime() {
        for (int from : new int[]{48_000, 96_000, 32_000, 22_050}) {
            float[] output = convert(sine(1000, from, from), from, 44_100, 1000);
            assertEquals(44_100, output.length / 2, 2);
            float[] expected = sine(1000, 44_100, 44_100);
            for (int i = 2000; i < 84_000; i++) assertEquals("rate " + from + " at " + i, expected[i], output[i], 1e-3);
        }
    }

    @Test
    public void blockSizeDoesNotChangeTheResult() {
        float[] input = sine(5000, 48_000, 9000);
        float[] whole = convert(input, 48_000, 44_100, 9000);
        for (int block : new int[]{1, 7, 1152}) {
            org.junit.Assert.assertArrayEquals(whole, convert(input, 48_000, 44_100, block), 0);
        }
    }

    @Test
    public void removesWhatTheNewRateCannotHold() {
        float[] output = convert(sine(23_000, 48_000, 48_000), 48_000, 44_100, 4096);
        for (int i = 2000; i < 84_000; i++) assertTrue(Math.abs(output[i]) < 1e-3);
    }
}
