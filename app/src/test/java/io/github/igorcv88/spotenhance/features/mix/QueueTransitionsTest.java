package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class QueueTransitionsTest {
    private static final String A = "spotify:track:a";
    private static final String B = "spotify:track:b";
    private static final String LOCAL = "spotify:local:::Song:165";
    private static final Map<String, String> MARKED = Map.of("not-mixable", "true", "not-mixable.reason", "entity-kind", "k", "v");

    private final Map<String, String> kept = new HashMap<>();
    private final List<String> log = new ArrayList<>();
    private File fadesFile;
    private final PreviewFades fades = new PreviewFades(new LocalRecipes(() -> fadesFile), line -> { });
    private final QueueTransitions transitions = new QueueTransitions(kept::get, fades, log::add);

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static String recipe(String first, String second) {
        return Base64.getEncoder().encodeToString((first + "|" + second).getBytes(StandardCharsets.UTF_8));
    }

    private static PlaybackLog.Track track(String uri, String uid, Map<?, ?> metadata) {
        return new PlaybackLog.Track(uri, uid, "context", metadata);
    }

    private static List<PlaybackLog.Track> playlist() {
        return List.of(track(B, "b", Map.of()), track(A, "a", Map.of("x", "y")), track(LOCAL, "l", MARKED));
    }

    @Test
    public void givesTheFirstTrackItsTransitionAndUnmarksTheLocalOne() {
        kept.put("a", recipe(A, LOCAL));
        assertEquals(Map.of(1, Map.of("x", "y", LocalMixGate.RECIPE, kept.get("a")), 2, Map.of("k", "v")),
                transitions.plan("b", playlist()));
    }

    @Test
    public void theFirstTrackFollowsTheLastOne() {
        kept.put("l", recipe(LOCAL, B));
        assertEquals(Map.of(2, Map.of("k", "v", LocalMixGate.RECIPE, kept.get("l"))),
                transitions.plan("b", playlist()));
    }

    @Test
    public void asksAgainOnlyAfterItArrivedOrFailed() {
        kept.put("a", recipe(A, LOCAL));
        assertFalse(transitions.plan("p", playlist()).isEmpty());
        assertTrue(transitions.plan("p", playlist()).isEmpty());
        List<PlaybackLog.Track> delivered = List.of(track(B, "b", Map.of()),
                track(A, "a", Map.of(LocalMixGate.RECIPE, kept.get("a"))), track(LOCAL, "l", Map.of()));
        assertTrue(transitions.plan("p", delivered).isEmpty());
        assertFalse(transitions.plan("p", playlist()).isEmpty());
        transitions.failed();
        assertFalse(transitions.plan("p", playlist()).isEmpty());
        for (int i = 0; i < 5; i++) transitions.failed();
        assertTrue(transitions.plan("p", playlist()).isEmpty());
    }

    @Test
    public void leavesOtherPairsAlone() {
        assertTrue(transitions.plan("b", playlist()).isEmpty());
        kept.put("a", recipe(A, "spotify:local:::Other:10"));
        assertTrue(transitions.plan("b", playlist()).isEmpty());
        assertEquals(1, log.size());
        assertTrue(transitions.plan("a", List.of(track(A, "a", Map.of()))).isEmpty());
    }

    @Test
    public void takesBackOursWhenTheOrderChangedButNotAnOfficialOne() {
        List<PlaybackLog.Track> tracks = List.of(track(B, "b", Map.of()),
                track(A, "a", Map.of(LocalMixGate.RECIPE, recipe(A, LOCAL))),
                track(A, "a2", Map.of(LocalMixGate.RECIPE, recipe(A, B))));
        assertEquals(Map.of(1, Map.of()), transitions.plan("b", tracks));
    }

    @Test
    public void onlyAppliesToMixPlaylistsOutsidePreviews() {
        PlaybackLog.Track current = track(A, "a", Map.of());
        Map<String, String> mix = Map.of("mix", "true");
        assertTrue(QueueTransitions.applies("spotify:playlist:p", mix, current));
        assertFalse(QueueTransitions.applies("spotify:playlist:p", Map.of(), current));
        assertFalse(QueueTransitions.applies("spotify:album:p", mix, current));
        assertFalse(QueueTransitions.applies("spotify:playlist:p", mix,
                new PlaybackLog.Track(A, "a", "automix/preview", Map.of())));
    }

    @Test
    public void reportsOnceWhetherTheTransitionArrived() {
        kept.put("a", recipe(A, LOCAL));
        PlaybackLog.Track current = track(A, "a", Map.of(LocalMixGate.RECIPE, kept.get("a")));
        transitions.reportStart(current);
        transitions.reportStart(current);
        assertEquals(List.of("playlist now plays a kept=true delivered=true fades=0"), log);
    }

    @Test
    public void bringsTheValuesOfThePreviewAlong() {
        fadesFile = new File(folder.getRoot(), "fades.properties");
        Map<String, String> out = Map.of("audio.fade_out_duration", "1");
        Map<String, String> in = Map.of("audio.fade_in_duration", "2");
        fades.onPreview(List.of(new PlaybackLog.Track(A, "a", "automix/preview", out),
                new PlaybackLog.Track(LOCAL, "l", "automix/preview", in)));
        fades.keep("a", A, LOCAL);
        kept.put("a", recipe(A, LOCAL));
        assertEquals(Map.of(
                1, Map.of("x", "y", LocalMixGate.RECIPE, kept.get("a"), "audio.fade_out_duration", "1"),
                2, Map.of("k", "v", "audio.fade_in_duration", "2")), transitions.plan("p", playlist()));
    }
}
