package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public final class KeyDetectorTest {
    private static final int RATE = 44100;
    private static final String[] MAJOR = {"8B", "3B", "10B", "5B", "12B", "7B", "2B", "9B", "4B", "11B", "6B", "1B"};
    private static final String[] MINOR = {"5A", "12A", "7A", "2A", "9A", "4A", "11A", "6A", "1A", "8A", "3A", "10A"};

    /** Tonic, subdominant, dominant and tonic triads, one second each, with overtones. */
    private static String detect(int root, boolean minor, double tuning) {
        KeyDetector detector = new KeyDetector(RATE);
        for (int degree : new int[]{0, 5, 7, 0}) {
            int third = minor && degree != 7 ? 3 : 4;
            int[] notes = {48 + root + degree, 48 + root + degree + third, 48 + root + degree + 7};
            for (int i = 0; i < RATE; i++) {
                double value = 0;
                for (int note : notes) {
                    double phase = 2 * Math.PI * tuning * Math.pow(2, (note - 69) / 12.0) * i / RATE;
                    for (int partial = 1; partial <= 4; partial++) value += Math.sin(phase * partial) / partial;
                }
                detector.add((float) (value * 0.1));
            }
        }
        return detector.camelot();
    }

    @Test
    public void namesAllKeys() {
        for (int root = 0; root < 12; root++) {
            assertEquals("major " + root, MAJOR[root], detect(root, false, 440));
            assertEquals("minor " + root, MINOR[root], detect(root, true, 440));
        }
    }

    @Test
    public void otherTuningsKeepTheKey() {
        assertEquals("8B", detect(0, false, 432));
        assertEquals("8A", detect(9, true, 446));
    }

    /** Drums sound at every pitch and used to move the key by a fifth. */
    @Test
    public void noiseBelowTheTonesDoesNotMoveTheKey() {
        KeyDetector detector = new KeyDetector(RATE);
        java.util.Random random = new java.util.Random(5);
        for (int degree : new int[]{0, 5, 7, 0, 5, 0}) {
            int[] notes = {49 + degree, 49 + degree + 3, 49 + degree + 7};
            for (int i = 0; i < RATE; i++) {
                double value = random.nextGaussian() * 0.6;
                for (int note : notes) value += Math.sin(2 * Math.PI * 440 * Math.pow(2, (note - 69) / 12.0) * i / RATE);
                detector.add((float) (value * 0.1));
            }
        }
        assertEquals("12A", detector.camelot());
    }

    @Test
    public void silenceAndShortClipsHaveNoKey() {
        KeyDetector silence = new KeyDetector(RATE);
        for (int i = 0; i < RATE * 3; i++) silence.add(0);
        assertNull(silence.camelot());
        assertNull(new KeyDetector(RATE).camelot());
    }
}
