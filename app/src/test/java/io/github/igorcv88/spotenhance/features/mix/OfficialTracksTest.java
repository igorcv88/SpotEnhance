package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import io.github.igorcv88.spotenhance.features.library.TrackMatch;

public final class OfficialTracksTest {
    private static final String COPY = "spotify:local:Ana%2C+Bia:Festa:Resenha+%28+Especial+%29:255";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final List<String> searched = new ArrayList<>();
    private final List<String> ready = new ArrayList<>();
    private List<TrackMatch> answer = List.of();
    private boolean offline;
    private long now;
    private LocalRecipes links;

    @Before
    public void setUp() {
        links = new LocalRecipes(() -> new File(folder.getRoot(), "links"));
    }

    private OfficialTracks<String> tracks(boolean copies) {
        return new OfficialTracks<>(links, uri -> copies, query -> {
            searched.add(query);
            if (offline) throw new IOException("offline");
            return answer;
        }, track -> "data of " + track, Runnable::run, () -> now, line -> {}, ready::add);
    }

    private static TrackMatch match(String uri, String name, String artists, String album) {
        return new TrackMatch(uri, name, artists, album, "");
    }

    @Test
    public void findsTheChosenTrackByItsExactNames() {
        answer = List.of(match("other", "Resenha", "Ana, Bia", "Festa"), match("cover", "Resenha ( Especial )", "Caio", "Festa"),
                match("single", "Resenha ( Especial )", "Ana, Bia", "Single"),
                match("chosen", "Resenha ( Especial )", "Ana, Bia", "Festa"));
        OfficialTracks<String> tracks = tracks(true);
        tracks.start(COPY);
        assertEquals("data of chosen", tracks.get(COPY, 0));
        assertEquals(List.of(COPY), ready);
        // The next start of Spotify needs no search.
        searched.clear();
        OfficialTracks<String> later = tracks(true);
        later.start(COPY);
        assertEquals("data of chosen", later.get(COPY, 0));
        assertEquals(List.of(), searched);
    }

    @Test
    public void leavesOtherLocalFilesAlone() {
        answer = List.of(match("x", "Resenha ( Especial )", "Ana, Bia", "Festa"));
        OfficialTracks<String> tracks = tracks(false);
        tracks.start(COPY);
        assertNull(tracks.get(COPY, 0));
        String unnamed = "spotify:local:::Sentadinha+de+Mel+44k:165";
        OfficialTracks<String> copies = tracks(true);
        copies.start(unnamed);
        assertNull(copies.get(unnamed, 0));
        assertEquals(List.of(), searched);
        assertFalse(copies.isPending(unnamed));
    }

    @Test
    public void similarNamesAreNotEnough() {
        answer = List.of(match("live", "Resenha ( Ao Vivo )", "Ana, Bia", "Festa"));
        OfficialTracks<String> tracks = tracks(true);
        tracks.start(COPY);
        assertNull(tracks.get(COPY, 0));
    }

    @Test
    public void triesAgainLaterAfterAFailure() {
        offline = true;
        OfficialTracks<String> tracks = tracks(true);
        tracks.start(COPY);
        assertNull(tracks.get(COPY, 0));
        offline = false;
        answer = List.of(match("chosen", "Resenha ( Especial )", "Ana, Bia", "Festa"));
        tracks.start(COPY);
        assertNull(tracks.get(COPY, 0));
        now = OfficialTracks.RETRY_MS;
        tracks.start(COPY);
        assertEquals("data of chosen", tracks.get(COPY, 0));
        assertTrue(ready.size() == 2);
    }
}
