package io.github.igorcv88.localmixlab;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

import io.github.igorcv88.localmixlab.TrackLoader.Status;
import io.github.igorcv88.localmixlab.analysis.AnalysisCache;
import io.github.igorcv88.localmixlab.analysis.BeatGrid;
import io.github.igorcv88.localmixlab.audio.PcmStream;

public final class TrackLoaderTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final FakeFiles files = new FakeFiles();
    private TrackLoader loader;
    private AnalysisCache cache;

    private static final class FakeFiles implements TrackLoader.Files {
        byte[] content = {1, 2, 3};
        Exception failure;
        boolean granted = true;
        boolean breaksMidway;
        int decodes;
        int open;

        private void fail() throws IOException {
            if (failure instanceof IOException io) throw io;
            if (failure instanceof RuntimeException r) throw r;
        }

        @Override public InputStream bytes(String uri) throws IOException {
            fail();
            return new ByteArrayInputStream(content);
        }

        @Override public PcmStream audio(String uri, double startMs) {
            decodes++;
            open++;
            float[] clicks = Signals.clicks(24000, 8, 120, 0);
            return new PcmStream() {
                int next;
                @Override public int sampleRate() { return 24000; }
                @Override public int read(float[] stereo, int frames) throws IOException {
                    if (breaksMidway && next > 20000) throw new IOException("truncated");
                    int n = Math.min(frames, clicks.length - next);
                    if (n <= 0) return -1;
                    for (int i = 0; i < n; i++) stereo[2 * i] = stereo[2 * i + 1] = clicks[next + i];
                    next += n;
                    return n;
                }
                @Override public void close() { open--; }
            };
        }

        @Override public boolean isGranted(String uri) { return granted; }
    }

    @Before
    public void setUp() {
        cache = new AnalysisCache(folder.getRoot());
        loader = new TrackLoader(files, cache);
    }

    @Test
    public void sameContentIsAnalysedOnceAndChangedContentAgain() {
        TrackLoader.Outcome first = loader.load("content://x/1", "one", () -> false);
        assertEquals(Status.READY, first.status());
        assertEquals(120, first.loaded().grid().bpm(), 0.05);
        loader.load("content://elsewhere/2", "renamed", () -> false);
        assertEquals(1, files.decodes);
        files.content = new byte[]{9};
        loader.load("content://x/1", "one", () -> false);
        assertEquals(2, files.decodes);
        assertEquals(0, files.open);
    }

    @Test
    public void manualGridWinsAndSurvivesReloading() throws Exception {
        String hash = loader.load("u", "n", () -> false).loaded().track().hash();
        cache.saveCorrection(hash, new BeatGrid(60, 20, 1));
        assertEquals(60, loader.load("u", "n", () -> false).loaded().grid().bpm(), 0);
    }

    @Test
    public void missingRevokedAndBrokenFilesAreToldApart() {
        files.failure = new FileNotFoundException();
        assertEquals(Status.MISSING, loader.load("u", "n", () -> false).status());
        files.failure = new SecurityException();
        assertEquals("the grant is intact, so the file is gone",
                Status.MISSING, loader.load("u", "n", () -> false).status());
        files.granted = false;
        assertEquals(Status.REVOKED, loader.load("u", "n", () -> false).status());
        files.failure = null;
        files.breaksMidway = true;
        assertEquals(Status.UNREADABLE, loader.load("u", "n", () -> false).status());
        assertEquals("the decoder is closed after a failure", 0, files.open);
        files.breaksMidway = false;
        assertEquals("a failed analysis is not cached",
                Status.READY, loader.load("u", "n", () -> false).status());
    }

    @Test
    public void cancellingStopsTheAnalysisAndCachesNothing() {
        int[] calls = {0};
        TrackLoader.Outcome outcome = loader.load("u", "n", () -> ++calls[0] > 3);
        assertEquals(Status.CANCELLED, outcome.status());
        assertNull(outcome.loaded());
        assertEquals(0, files.open);
        loader.load("u", "n", () -> false);
        assertEquals(2, files.decodes);
    }

    @Test
    public void heatAndPowerSavingLowerTheLoad() {
        assertEquals(LoadPolicy.NORMAL, LoadPolicy.of(1, false));
        assertEquals(LoadPolicy.REDUCED, LoadPolicy.of(0, true));
        assertEquals(LoadPolicy.REDUCED, LoadPolicy.of(2, false));
        assertEquals(LoadPolicy.STOP, LoadPolicy.of(3, false));
        assertEquals(LoadPolicy.STOP, LoadPolicy.of(6, true));
    }
}
