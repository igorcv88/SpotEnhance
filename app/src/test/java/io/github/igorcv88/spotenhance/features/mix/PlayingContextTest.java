package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

    @Test
    public void encodesTheWholeListWithTheNewMetadata() {
        byte[] request = PlayingContext.update("session", "spotify:playlist:p", "context://p", Map.of("mix", "true"),
                tracks("a", "b"), Map.of(1, Map.of("new", "value")));
        List<String> found = new ArrayList<>();
        WireFormat.rewrite(request, (field, context) -> {
            if (field == 1) found.add(new String(context));
            if (field == 2) {
                found.add(WireFormat.text(context, 3) + " " + WireFormat.text(context, 4));
                WireFormat.rewrite(context, (part, page) -> {
                    if (part == 2) found.add(WireFormat.text(page, 1) + "=" + WireFormat.text(page, 2));
                    if (part == 1) {
                        WireFormat.rewrite(page, (number, track) -> {
                            found.add(WireFormat.text(track, 1) + " " + WireFormat.text(track, 2));
                            WireFormat.rewrite(track, (kind, entry) -> {
                                if (kind == 3) found.add(WireFormat.text(entry, 1) + "=" + WireFormat.text(entry, 2));
                                return entry;
                            });
                            return track;
                        });
                    }
                    return page;
                });
            }
            return context;
        });
        assertEquals(List.of("session", "spotify:playlist:p context://p", "spotify:track:a a", "title=a",
                "spotify:track:b b", "new=value", "mix=true"), found);
    }
}
