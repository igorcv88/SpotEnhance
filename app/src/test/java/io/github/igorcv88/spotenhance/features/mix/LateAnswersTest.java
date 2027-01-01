package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public final class LateAnswersTest {
    private static final String A = "spotify:local:::a:1";
    private static final String B = "spotify:local:::b:2";
    private final List<String> delivered = new ArrayList<>();
    private final LateAnswers late = new LateAnswers(
            (reader, message) -> delivered.add(reader + "<" + message), Runnable::run, line -> {});

    @Test
    public void deliversTheMessageAgainOnceTheDataIsThere() {
        late.enter("page", "m1");
        late.missing(A);
        late.leave("page");
        assertEquals(List.of(), delivered);
        late.ready(A);
        late.ready(A);
        assertEquals(List.of("page<m1"), delivered);
    }

    /** Otherwise the reader would first store the new value and then the old one. */
    @Test
    public void neverDeliversWhileTheReaderIsStillReading() {
        late.enter("page", "m1");
        late.missing(A);
        late.ready(A);
        assertEquals(List.of(), delivered);
        late.leave("page");
        assertEquals(List.of("page<m1"), delivered);
    }

    @Test
    public void usesTheNewestMessageAndKeepsWaitingForOtherTracks() {
        late.enter("page", "m1");
        late.missing(A);
        late.missing(B);
        late.leave("page");
        late.enter("page", "m2");
        late.leave("page");
        late.ready(A);
        late.ready(B);
        assertEquals(List.of("page<m2", "page<m2"), delivered);
    }

    @Test
    public void ignoresReadersThatMissNothingAndDataReadElsewhere() {
        late.missing(A);
        late.enter("page", "m1");
        late.leave("page");
        late.ready(A);
        assertEquals(List.of(), delivered);
    }
}
