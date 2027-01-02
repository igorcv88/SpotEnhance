package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class LocalAnalysesTest {
    private static final String URI = "spotify:local:::Sentadinha+de+Mel+44k:165";
    private static final TrackAnalysis RESULT =
            new TrackAnalysis(1000, null, null, 0, 20, new byte[50], new byte[50], new byte[50]);
    private final List<String> analysed = new ArrayList<>();

    @Test
    public void analysesEachTrackOnce() {
        LocalAnalyses analyses = new LocalAnalyses((uri, tempo) -> {
            analysed.add(uri);
            return RESULT;
        }, new AnalysisStore(() -> null), Runnable::run, line -> {});
        assertNull(analyses.get(URI, 0));
        analyses.start(URI);
        analyses.start(URI);
        assertSame(RESULT, analyses.get(URI, 0));
        assertEquals(List.of(URI), analysed);
    }

    @Test
    public void tellsWhenTheWorkIsOver() {
        List<Runnable> queue = new ArrayList<>();
        List<String> ready = new ArrayList<>();
        LocalAnalyses analyses = new LocalAnalyses((uri, tempo) -> RESULT, new AnalysisStore(() -> null), queue::add,
                line -> {}, uri -> 0, ready::add);
        analyses.start(URI);
        assertEquals(true, analyses.isPending(URI));
        assertEquals(List.of(), ready);
        queue.get(0).run();
        assertEquals(false, analyses.isPending(URI));
        assertEquals(List.of(URI), ready);
    }

    @Test
    public void findsTheTrackInsideARequest() {
        LocalAnalyses analyses = new LocalAnalyses((uri, tempo) -> {
            analysed.add(uri);
            return RESULT;
        }, new AnalysisStore(() -> null), Runnable::run, line -> {});
        analyses.startMentioned(("\n$spotify:track:abc\u0012)" + URI + "\u001a\u0001x")
                .getBytes(StandardCharsets.ISO_8859_1));
        assertEquals(List.of(URI), analysed);
    }

    @Test
    public void failuresAndUnfinishedWorkGiveNothing() {
        LocalAnalyses failing = new LocalAnalyses((uri, tempo) -> {
            throw new IOException("unreadable");
        }, new AnalysisStore(() -> null), Runnable::run, analysed::add);
        failing.start(URI);
        assertNull(failing.get(URI, 0));
        assertEquals(1, analysed.size());
        LocalAnalyses idle = new LocalAnalyses((uri, tempo) -> RESULT, new AnalysisStore(() -> null), task -> {}, line -> {});
        idle.start(URI);
        assertNull(idle.get(URI, 1));
    }
}
