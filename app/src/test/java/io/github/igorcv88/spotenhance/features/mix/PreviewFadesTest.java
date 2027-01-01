package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

public final class PreviewFadesTest {
    private static final String A = "spotify:track:a";
    private static final String LOCAL = "spotify:local:::Song:165";
    private static final Map<String, String> OUT = Map.of("audio.fade_out_duration", "7619", "audio.fade_out_curves",
            "[{\"x\":0}]", "title", "Secret");
    private static final Map<String, String> IN = Map.of("audio.fade_in_duration", "7619", "audio.fade_overlap", "7619");

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final List<String> log = new ArrayList<>();
    private File file;
    private PreviewFades fades;

    @Before
    public void setUp() {
        file = new File(folder.getRoot(), "fades.properties");
        fades = new PreviewFades(new LocalRecipes(() -> file), log::add);
    }

    private static PlaybackLog.Track preview(String uri, Map<String, String> metadata) {
        return new PlaybackLog.Track(uri, "x", "automix/preview", metadata);
    }

    @Test
    public void keepsTheAudioValuesOfTheLastPreview() {
        fades.onPreview(List.of(preview(A, OUT), preview(LOCAL, IN)));
        fades.keep("item", A, LOCAL);
        PreviewFades restarted = new PreviewFades(new LocalRecipes(() -> file), log::add);
        assertEquals(Map.of("audio.fade_out_duration", "7619", "audio.fade_out_curves", "[{\"x\":0}]"),
                restarted.ending("item"));
        assertEquals(IN, restarted.beginning("item"));
    }

    @Test
    public void anIncompletePreviewRemovesOlderValues() {
        fades.onPreview(List.of(preview(A, OUT), preview(LOCAL, IN)));
        fades.keep("item", A, LOCAL);
        fades.keep("item", A, "spotify:local:::Other:10");
        assertTrue(fades.ending("item").isEmpty());
        assertTrue(fades.beginning("item").isEmpty());
    }

    @Test
    public void normalPlaybackIsNotAPreview() {
        fades.onPreview(List.of(new PlaybackLog.Track(A, "x", "context", OUT), new PlaybackLog.Track(LOCAL, "y", "context", IN)));
        fades.keep("item", A, LOCAL);
        assertTrue(fades.ending("item").isEmpty());
    }

    @Test
    public void readsBothTracksOfAStoredTransition() {
        ByteArrayOutputStream overlap = new ByteArrayOutputStream();
        WireFormat.writeText(overlap, 10, A);
        WireFormat.writeText(overlap, 11, LOCAL);
        ByteArrayOutputStream transition = new ByteArrayOutputStream();
        WireFormat.writeBytes(transition, 1, overlap.toByteArray());
        String recipe = Base64.getEncoder().encodeToString(transition.toByteArray());
        assertEquals(List.of(A, LOCAL), List.of(LocalTransition.tracksOf(recipe)));
        assertEquals(null, LocalTransition.tracksOf("?")[0]);
    }
}
