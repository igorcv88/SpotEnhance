package io.github.igorcv88.spotenhance.features.library;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class TrackMatchTest {
    private static byte[] message(Object... fieldsAndValues) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < fieldsAndValues.length; i += 2) {
            Object content = fieldsAndValues[i + 1];
            byte[] value = content instanceof byte[] raw ? raw : ((String) content).getBytes(StandardCharsets.UTF_8);
            out.write((Integer) fieldsAndValues[i] << 3 | 2);
            out.write(value.length);
            out.writeBytes(value);
        }
        return out.toByteArray();
    }

    @Test
    public void readsTracksAndSkipsOtherResults() {
        byte[] track = message(3, message(1, "spotify:album:x", 2, "Album"), 4, message(1, "u", 2, "One"),
                4, message(1, "u", 2, "Two"));
        byte[] answer = message(1, message(1, "spotify:artist:a", 2, "Artist", 4, ""),
                1, message(1, "spotify:track:t", 2, "Song", 3, "https://i.scdn.co/image/x", 5, track), 2, "other");
        assertEquals(List.of(new TrackMatch("spotify:track:t", "Song", "One, Two", "Album", "https://i.scdn.co/image/x")),
                TrackMatch.read(answer));
        assertEquals(List.of(), TrackMatch.read(new byte[0]));
    }

    @Test
    public void searchesWithoutTheRemarksOfFileNames() {
        assertEquals("Resenha 011", TrackMatch.query("Resenha 011 (feat. DLIMA7, MC Mari) 44k"));
        assertEquals("A song", TrackMatch.query("A_song [Official Video]"));
        assertEquals("(44k)", TrackMatch.query("(44k)"));
    }

    private static String url(String image) {
        return new TrackMatch("", "", "", "", image).imageUrl();
    }

    @Test
    public void loadsOnlySpotifysOwnCoversAndTheLargeOne() {
        String rest = "0123456789abcdef01234567";
        String large = "https://i.scdn.co/image/ab67616d0000b273" + rest;
        assertEquals(large, url("spotify:image:ab67616d00001e02" + rest));
        assertEquals(large, url("https://i.scdn.co/image/ab67616d00001e02" + rest));
        assertEquals("https://image-cdn-ak.spotifycdn.com/image/x", url("https://image-cdn-ak.spotifycdn.com/image/x"));
        assertNull(url("https://example.com/image.jpg"));
        assertNull(url("http://i.scdn.co/image/x"));
        assertNull(url("https://example.com/.scdn.co/x"));
        assertNull(url(""));
    }

    @Test
    public void copiesGetOfficialNamesButNeverThoseOfTheOriginal() {
        TrackMatch match = new TrackMatch("u", "Song", "Ana", "Album", "");
        byte[] cover = {1};
        M4aTags named = LibraryCopier.official(new M4aTags("file 44k", null, null, null), match, cover);
        assertEquals("Song", named.title());
        assertEquals("Ana", named.artist());
        assertEquals("Album", named.album());
        assertEquals(cover, named.cover());
        assertEquals("Song 44k", LibraryCopier.official(new M4aTags("song 44k", "Ana", null, cover), match, null).title());
    }
}
