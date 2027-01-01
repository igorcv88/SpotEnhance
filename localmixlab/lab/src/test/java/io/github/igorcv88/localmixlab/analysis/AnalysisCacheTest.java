package io.github.igorcv88.localmixlab.analysis;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;

public final class AnalysisCacheTest {
    private static final String HASH = "a".repeat(64);
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private File directory;
    private AnalysisCache cache;

    @Before
    public void setUp() {
        directory = new File(folder.getRoot(), "analysis");
        cache = new AnalysisCache(directory);
    }

    @Test
    public void hashDependsOnContentOnlyAndCanBeCancelled() throws Exception {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                AnalysisCache.hash(new ByteArrayInputStream("abc".getBytes()), () -> false));
        assertNull(AnalysisCache.hash(new ByteArrayInputStream("abc".getBytes()), () -> true));
    }

    @Test
    public void analysesAndCorrectionsRoundTripSeparately() throws Exception {
        BeatGrid grid = new BeatGrid(121.5, 33, 0.7);
        cache.save(HASH, new TrackAnalysis(1234.5, grid, new byte[]{0, 127, -1}, 10));
        assertEquals(grid, cache.load(HASH).grid());
        assertEquals(1234.5, cache.load(HASH).durationMs(), 0);
        assertArrayEquals(new byte[]{0, 127, -1}, cache.load(HASH).peaks());

        BeatGrid manual = new BeatGrid(60.75, 10, 1);
        cache.saveCorrection(HASH, manual);
        assertEquals(manual, cache.loadCorrection(HASH));
        assertEquals(grid, cache.load(HASH).grid());
        cache.saveCorrection(HASH, null);
        assertNull(cache.loadCorrection(HASH));
    }

    @Test
    public void gridlessTracksAreCachedAndDamagedFilesIgnored() throws Exception {
        cache.save(HASH, new TrackAnalysis(1, null, new byte[0], 10));
        assertNull(cache.load(HASH).grid());
        File file = new File(directory, HASH + ".analysis.json");
        Files.write(file.toPath(), "{\"version\":1,".getBytes());
        assertNull(cache.load(HASH));
        Files.write(file.toPath(), "{\"version\":0}".getBytes());
        assertNull(cache.load(HASH));
    }

    @Test
    public void onlyHashesBecomeFileNamesAndOnlySaneGridsAreAccepted() {
        assertThrows(IllegalArgumentException.class, () -> cache.load("../x"));
        assertThrows(IllegalArgumentException.class, () -> new BeatGrid(0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new BeatGrid(Double.NaN, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new BeatGrid(120, Double.NaN, 1));
        assertEquals(400, new BeatGrid(120, -100, 1).firstBeatMs(), 1e-9);
    }
}
