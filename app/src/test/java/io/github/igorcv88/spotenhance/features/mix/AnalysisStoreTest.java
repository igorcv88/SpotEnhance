package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public final class AnalysisStoreTest {
    private static final String URI = "spotify:local:::Song:165";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void returnsWhatWasSaved() throws IOException {
        AnalysisStore store = new AnalysisStore(() -> new File(folder.getRoot(), "sub"));
        assertNull(store.load(URI, 0));
        store.save(URI, 147, new TrackAnalysis(1000, new BeatGrid(147, 20, 0.2), "3A", 2, 20, new byte[]{1}, new byte[]{2},
                new byte[]{-3}, new double[]{20, 430}));
        TrackAnalysis known = store.load(URI, 0);
        assertEquals(new BeatGrid(147, 20, 0.2), known.grid());
        assertNotNull(store.load(URI, 147));
        assertNull("based on another tempo", store.load(URI, 98));
        assertEquals("3A", known.camelot());
        assertEquals(2, known.downbeat());
        assertArrayEquals(new byte[]{-3}, known.high());
        assertArrayEquals(new double[]{20, 430}, known.beatsMs(), 0);
        assertNull(store.load("spotify:local:::Other:165", 0));
        store.save(URI, 147, new TrackAnalysis(1000, null, null, 0, 20, new byte[0], new byte[0], new byte[0]));
        assertNotNull(store.load(URI, 0));
        assertNull(store.load(URI, 0).grid());
        assertNull(store.load(URI, 0).beatsMs());
    }

    @Test
    public void ignoresDamagedFiles() throws IOException {
        AnalysisStore store = new AnalysisStore(folder::getRoot);
        store.save(URI, 147, new TrackAnalysis(1000, null, null, 0, 20, new byte[9], new byte[9], new byte[9]));
        File file = folder.getRoot().listFiles()[0];
        Files.write(file.toPath(), java.util.Arrays.copyOf(Files.readAllBytes(file.toPath()), 50));
        assertNull(store.load(URI, 0));
    }
}
