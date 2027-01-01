package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class QueueTransitionsTest {
    private static final String PLAYLIST = "spotify:playlist:p";
    private static final Map<String, String> MIX = Map.of("mix", "true");
    private static final String A = "spotify:track:a";
    private static final String B = "spotify:track:b";
    private static final String LOCAL = "spotify:local:::Song:165";
    private static final Map<String, String> MARKED = Map.of("not-mixable", "true", "not-mixable.reason", "entity-kind", "k", "v");

    private final Map<String, String> kept = new HashMap<>();
    private final List<String> log = new ArrayList<>();
    private final QueueTransitions transitions = new QueueTransitions(kept::get, log::add);

    private static String recipe(String first, String second) {
        return Base64.getEncoder().encodeToString((first + "|" + second).getBytes(StandardCharsets.UTF_8));
    }

    private static PlaybackLog.Track track(String uri, String uid, Map<?, ?> metadata) {
        return new PlaybackLog.Track(uri, uid, "context", metadata);
    }

    private static List<PlaybackLog.Track> queue() {
        return List.of(track(B, "b", Map.of()), track(A, "a", Map.of("x", "y")), track(LOCAL, "l", MARKED),
                track(B, "b2", Map.of()));
    }

    @Test
    public void givesTheFirstTrackItsTransitionAndUnmarksTheLocalOne() {
        kept.put("a", recipe(A, LOCAL));
        Map<Integer, Map<Object, Object>> changes = transitions.plan(PLAYLIST, MIX, queue());
        assertEquals(Map.of(1, Map.of("x", "y", LocalMixGate.RECIPE, kept.get("a")), 2, Map.of("k", "v")), changes);
    }

    @Test
    public void asksOnceUntilSomethingChangesOrFails() {
        kept.put("a", recipe(A, LOCAL));
        assertFalse(transitions.plan(PLAYLIST, MIX, queue()).isEmpty());
        assertTrue(transitions.plan(PLAYLIST, MIX, queue()).isEmpty());
        transitions.failed();
        assertFalse(transitions.plan(PLAYLIST, MIX, queue()).isEmpty());
        for (int i = 0; i < 5; i++) transitions.failed();
        assertTrue(transitions.plan(PLAYLIST, MIX, queue()).isEmpty());
    }

    @Test
    public void leavesOtherQueuesAlone() {
        assertTrue(transitions.plan(PLAYLIST, MIX, queue()).isEmpty());
        kept.put("a", recipe(A, LOCAL));
        assertTrue(transitions.plan(PLAYLIST, Map.of(), queue()).isEmpty());
        assertTrue(transitions.plan("spotify:album:x", MIX, queue()).isEmpty());
        assertTrue(transitions.plan(PLAYLIST, MIX, List.of(track(B, "b", Map.of()), track(A, "a", Map.of()),
                track(B, "b2", Map.of()))).isEmpty());
    }

    @Test
    public void anotherFollowerDoesNotGetTheTransition() {
        kept.put("a", recipe(A, "spotify:local:::Other:10"));
        assertTrue(transitions.plan(PLAYLIST, MIX, queue()).isEmpty());
        assertEquals(2, log.size());
    }

    @Test
    public void takesBackOursWhenTheOrderChangedButNotAnOfficialOne() {
        String ours = recipe(A, LOCAL);
        String official = recipe(A, B);
        Map<Integer, Map<Object, Object>> changes = transitions.plan(PLAYLIST, MIX, List.of(
                track(B, "b", Map.of()), track(A, "a", Map.of(LocalMixGate.RECIPE, ours)),
                track(A, "a2", Map.of(LocalMixGate.RECIPE, official)), track(B, "b2", Map.of())));
        assertEquals(Map.of(1, Map.of()), changes);
    }

    @Test
    public void theCurrentTrackIsReportedButOnlyTheNextOneChanges() {
        kept.put("a", recipe(A, LOCAL));
        Map<Integer, Map<Object, Object>> changes = transitions.plan(PLAYLIST, MIX,
                List.of(track(A, "a", Map.of()), track(LOCAL, "l", MARKED)));
        assertEquals(Map.of(1, Map.of("k", "v")), changes);
        assertEquals(2, log.size());
    }

    @Test
    public void previewsKeepTheirOwnQueue() {
        kept.put("a", recipe(A, LOCAL));
        List<PlaybackLog.Track> tracks = new ArrayList<>(queue());
        tracks.set(0, new PlaybackLog.Track(B, "b", "automix/preview", Map.of()));
        assertTrue(transitions.plan(PLAYLIST, MIX, tracks).isEmpty());
        assertTrue(log.isEmpty());
    }

    @Test
    public void reportsOnceWhetherTheTransitionArrived() {
        kept.put("a", recipe(A, LOCAL));
        List<PlaybackLog.Track> tracks = List.of(track(A, "a", Map.of(LocalMixGate.RECIPE, kept.get("a"))),
                track(LOCAL, "l", Map.of()));
        transitions.plan(PLAYLIST, MIX, tracks);
        transitions.plan(PLAYLIST, MIX, tracks);
        assertEquals(List.of("playlist now plays a kept=true delivered=true fades=0"), log);
    }
}
