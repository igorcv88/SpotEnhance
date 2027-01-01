package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Map;

@RunWith(RobolectricTestRunner.class)
public final class MixSignalTest {
    private static final Map<String, String> FADE =
            Map.of("audio.fade_out_start_time", "249123", "audio.fade_out_duration", "6531");

    @After
    public void tearDown() {
        MixSignal.end();
    }

    @Test
    public void followsTheTransitionSpotifyHasPlanned() {
        MixSignal.onTrack("a", FADE, true, true, 248_123);
        assertFalse(MixSignal.isHeard());
        SystemClock.sleep(1100);
        assertTrue(MixSignal.isHeard());
        // The next track takes over in the player while both are heard.
        MixSignal.onTrack("b", FADE, true, true, 500);
        assertTrue(MixSignal.isHeard());
        SystemClock.sleep(6500);
        assertFalse(MixSignal.isHeard());
        SystemClock.sleep(242_700);
        assertTrue("and the one after it", MixSignal.isHeard());
    }

    @Test
    public void staysQuietWhilePausedWithoutMixOrWithoutTimes() {
        MixSignal.onTrack("a", FADE, true, false, 250_000);
        assertFalse(MixSignal.isHeard());
        MixSignal.onTrack("a", FADE, false, true, 250_000);
        assertFalse(MixSignal.isHeard());
        MixSignal.onTrack("a", Map.of(), true, true, 250_000);
        assertFalse(MixSignal.isHeard());
        MixSignal.onTrack("a", FADE, true, true, 250_000);
        assertTrue(MixSignal.isHeard());
        MixSignal.onTrack("a", FADE, true, false, 250_500);
        assertFalse("paused", MixSignal.isHeard());
    }
}
