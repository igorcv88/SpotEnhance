package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PlayingContextTest {
    private static PlaybackLog.Track track(String uid, String provider) {
        return new PlaybackLog.Track("spotify:track:" + uid, uid, provider, Map.of("title", uid, "position", "3"));
    }

    private static List<PlaybackLog.Track> tracks(String... uids) {
        List<PlaybackLog.Track> tracks = new ArrayList<>();
        for (String uid : uids) tracks.add(track(uid, "context"));
        return tracks;
    }

    @Test
    public void restoresThePlaylistOrder() {
        assertEquals(tracks("a", "b", "c", "d"),
                PlayingContext.order(track("c", "context"), tracks("d"), tracks("a", "b"), 4));
        // Repeating: what was played comes again after the end, so only the circle is known.
        assertEquals(tracks("b", "c", "a"),
                PlayingContext.order(track("b", "context"), tracks("c", "a", "b"), tracks("c", "a"), 3));
    }

    @Test
    public void anIncompleteOrForeignListIsNotUsed() {
        assertNull(PlayingContext.order(track("b", "context"), tracks("c"), tracks(), 3));
        assertNull(PlayingContext.order(track("b", "context"), tracks("c"), tracks("x", "y"), 3));
        assertNull(PlayingContext.order(track("a", "context"), List.of(track("q", "queue")), tracks(), 2));
    }

    /** Lists every text or message of an encoded request by its path. */
    private static void walk(byte[] message, String path, Set<String> messages, List<String> found) {
        WireFormat.rewrite(message, (field, value) -> {
            String here = path + "." + field;
            if (messages.contains(here)) walk(value, here, messages, found);
            else found.add(here + "=" + new String(value, StandardCharsets.UTF_8));
            return value;
        });
    }

    @Test
    public void playsTheSamePlaylistFromTheSamePlace() {
        PlayingContext.Start start = new PlayingContext.Start("b", "spotify:track:b", 5, true, "playlist", "1", "view");
        byte[] request = PlayingContext.play(start, "spotify:playlist:p", Map.of("mix", "true", "player.arch", "list"),
                tracks("a", "b"), Map.of(1, Map.of("new", "value")));
        List<String> found = new ArrayList<>();
        walk(request, "", Set.of(".1", ".1.1", ".1.1.1", ".1.1.1.1", ".1.1.1.1.3", ".1.1.2", ".1.2", ".1.2.3",
                ".1.2.7", ".1.3"), found);
        assertEquals(List.of(
                ".1.1.1.1.1=spotify:track:a", ".1.1.1.1.2=a", ".1.1.1.1.3.1=title", ".1.1.1.1.3.2=a",
                ".1.1.1.1.1=spotify:track:b", ".1.1.1.1.2=b", ".1.1.1.1.3.1=new", ".1.1.1.1.3.2=value",
                ".1.1.2.1=mix", ".1.1.2.2=true", ".1.1.3=spotify:internal:local-mix:p",
                ".1.2.3.3=b", ".1.2.3.4=spotify:track:b", ".1.2.4=\b\u0005",
                ".1.2.7.1=\b\0", ".1.2.7.2=\b\u0001", ".1.3.1=playlist", ".1.3.2=1", ".1.3.3=view"), found);
    }

    @Test
    public void ourAddressStaysTheSame() {
        assertEquals("spotify:internal:local-mix:p", PlayingContext.own("spotify:playlist:p"));
        assertEquals("spotify:internal:local-mix:p", PlayingContext.own("spotify:internal:local-mix:p"));
    }
}
