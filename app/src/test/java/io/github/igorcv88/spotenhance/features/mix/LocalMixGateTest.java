package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

public final class LocalMixGateTest {
    private static final String LOCAL = PreviewTrackSwapTest.LOCAL;
    private static final String TRACK = "spotify:track:bbbbbbbbbbbbbbbbbbbbbb";
    private static final Map<String, String> BLOCKED =
            Map.of("not-mixable", "true", "not-mixable.reason", "entity-kind", "item.speed", "1.0");

    private final List<String> log = new ArrayList<>();
    private final LocalMixGate gate = new LocalMixGate(log::add);

    @Test
    public void removesTheMarkFromLocalItemsOnly() {
        assertEquals(Map.of("item.speed", "1.0"), gate.unlock("row1", LOCAL, BLOCKED));
        assertNull(gate.unlock("row2", TRACK, BLOCKED));
        assertNull(gate.unlock("row3", null, BLOCKED));
        assertEquals("the host's map is not modified", 3, BLOCKED.size());
    }

    @Test
    public void leavesLocalItemsWithoutTheMarkAlone() {
        assertNull(gate.unlock("row1", LOCAL, Map.of("item.speed", "1.0")));
        assertNull(gate.unlock("row1", LOCAL, null));
    }

    @Test
    public void logsTheReasonOncePerItem() {
        gate.unlock("row1", LOCAL, BLOCKED);
        gate.unlock("row1", LOCAL, BLOCKED);
        assertEquals(1, log.size());
        assertTrue(log.get(0).contains("not-mixable.reason=entity-kind"));
    }

    @Test
    public void blocksSavingATransitionThatNamesALocalTrack() {
        byte[] raw = ("\n\u0010" + LOCAL).getBytes(StandardCharsets.UTF_8);
        assertTrue(gate.blocksSave("set-transition", "other", raw));
        for (String prefix : List.of("", "a", "ab")) {
            byte[] encoded = ("\nx" + Base64.getEncoder().encodeToString(
                    (prefix + LOCAL).getBytes(StandardCharsets.UTF_8))).getBytes(StandardCharsets.UTF_8);
            assertTrue(gate.blocksSave("set-transition", "other", encoded));
        }
    }

    @Test
    public void blocksEveryTransitionChangeOnALocalItem() {
        gate.unlock("row1", LOCAL, Map.of());
        assertTrue(gate.blocksSave("set-transition", "row1", null));
    }

    @Test
    public void letsCatalogTransitionsAndOtherSignalsThrough() {
        byte[] catalog = Base64.getEncoder().encode(TRACK.getBytes(StandardCharsets.UTF_8));
        gate.unlock("row1", LOCAL, BLOCKED);
        assertFalse(gate.blocksSave("set-transition", "row2", catalog));
        assertFalse(gate.blocksSave("set-transition", "row2", null));
        assertFalse(gate.blocksSave("set-transition", null, null));
        assertFalse(gate.blocksSave("other-signal", "row1", LOCAL.getBytes(StandardCharsets.UTF_8)));
    }
}
