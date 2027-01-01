package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class LocalUrisTest {
    @Test
    public void readsTitleAndArtistFromTheUri() {
        String uri = "spotify:local:Jo%C3%A3o+Silva:Album:Cora%C3%A7%C3%A3o%3A+ao+vivo:165";
        assertEquals("Cora\u00e7\u00e3o: ao vivo", LocalUris.title(uri));
        assertEquals("Jo\u00e3o Silva", LocalUris.artist(uri));
    }

    @Test
    public void missingPartsAreEmpty() {
        assertEquals("Sentadinha de Mel 44k", LocalUris.title("spotify:local:::Sentadinha+de+Mel+44k:165"));
        assertEquals("", LocalUris.artist("spotify:local:::Sentadinha+de+Mel+44k:165"));
        assertEquals("", LocalUris.title("spotify:local:"));
        assertEquals("", LocalUris.title("spotify:track:abc"));
        assertEquals("", LocalUris.title(null));
    }

    @Test
    public void badEscapesAreShownAsTheyAre() {
        assertEquals("100%", LocalUris.title("spotify:local:::100%:10"));
    }
}
