package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class MixPreviewProbeTest {
    private static final String LOCAL = PreviewTrackSwapTest.LOCAL;
    private static final String TRACK = "spotify:track:bbbbbbbbbbbbbbbbbbbbbb";

    private final List<String> log = new ArrayList<>();
    private long now;
    private final MixPreviewProbe probe = new MixPreviewProbe(log::add, () -> now);

    @Test
    public void theLastTrackPlayedOutsideAPreviewDecides() {
        String preview = PreviewTrackSwapTest.preview(TRACK, TRACK, true);
        probe.onPlayerState("spotify:playlist:x", TRACK, "playing", Map.of());
        assertNull(probe.onSignal("automix-preview", preview));
        probe.onPlayerState("spotify:playlist:x", LOCAL, "playing", Map.of());
        assertNotNull(probe.onSignal("automix-preview", preview));
        // The preview plays a catalog track itself; that must not end the swap.
        probe.onPlayerState("spotify:mixing:preview", TRACK, "playing", Map.of());
        assertNotNull(probe.onSignal("automix-preview", preview));
        probe.onPlayerState("spotify:playlist:x", TRACK, "playing", Map.of());
        assertNull(probe.onSignal("automix-preview", preview));
    }

    @Test
    public void unchangedPreviewsAreLoggedTooSoBothCanBeCompared() {
        probe.onPlayerState("spotify:playlist:x", TRACK, "playing", Map.of());
        assertNull(probe.onSignal("automix-preview", PreviewTrackSwapTest.preview(TRACK, TRACK, true)));
        log.clear();
        probe.onPlayerState("spotify:playlist:x", TRACK, "playing", Map.of("audio.fade_out_start_time", "0", "title", "Private title"));
        assertEquals(1, log.size());
        assertTrue(log.get(0).contains("audio.fade_out_start_time=0"));
        assertTrue("other keys are named without their value", log.get(0).contains("[title]"));
        assertFalse(log.get(0).contains("Private title"));
    }

    @Test
    public void aPairThatAlreadyHasALocalTrackIsNotSwapped() {
        probe.onPlayerState("spotify:playlist:x", "spotify:local:::Other:10", "playing", Map.of());
        assertNull(probe.onSignal("automix-preview", PreviewTrackSwapTest.preview(LOCAL, LOCAL, true)));
        assertTrue(log.get(log.size() - 1).contains("already has a local track"));
    }

    @Test
    public void neverTouchesOtherSignals() {
        probe.onPlayerState("spotify:playlist:x", LOCAL, "playing", Map.of());
        String preview = PreviewTrackSwapTest.preview(TRACK, TRACK, true);
        assertNull(probe.onSignal("set-transition", preview));
        assertNull(probe.onSignal("stop-automix-preview", null));
        assertNull(probe.onSignal(null, null));
    }

    @Test
    public void logsDistinctStatesOnlyInTheWindowAfterASwap() {
        probe.onPlayerState("spotify:playlist:x", LOCAL, "playing", Map.of());
        probe.onSignal("automix-preview", PreviewTrackSwapTest.preview(TRACK, TRACK, true));
        log.clear();
        Map<String, String> metadata = Map.of("audio.fade_in_start_time", "12000", "title", "Private title");
        probe.onPlayerState("spotify:mixing:preview", LOCAL, "playing", metadata);
        probe.onPlayerState("spotify:mixing:preview", LOCAL, "playing", metadata);
        assertEquals(1, log.size());
        assertTrue(log.get(0).contains("audio.fade_in_start_time=12000"));
        assertFalse(log.get(0).contains("Private title"));
        now = MixPreviewProbe.WATCH_MS + 1;
        probe.onPlayerState("spotify:mixing:preview", TRACK, "paused", Map.of());
        assertEquals(1, log.size());
    }
}
