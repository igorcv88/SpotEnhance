package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

public final class AutoTransitionsTest {
    private static final String A = "spotify:track:0Tz4SUJBcaw7F90HfZXmyy";
    private static final String B = "spotify:local:::Sentadinha+de+Mel+44k:165";

    private final List<String> events = new ArrayList<>();
    private byte[] answer;
    private long now;
    private final AutoTransitions transitions = new AutoTransitions(request -> {
        events.add("asked");
        return answer;
    }, Runnable::run, () -> now, line -> { }, () -> events.add("ready"));

    private static byte[] answer(String first, String second) {
        return answer(first, second, 150_000);
    }

    private static byte[] answer(String first, String second, long firstStart) {
        ByteArrayOutputStream pair = new ByteArrayOutputStream();
        for (long start : new long[]{firstStart, 90_000}) {
            ByteArrayOutputStream overlap = new ByteArrayOutputStream();
            WireFormat.writeNumber(overlap, 3, start);
            WireFormat.writeNumber(overlap, 5, 7_600);
            WireFormat.writeText(overlap, 10, first);
            WireFormat.writeText(overlap, 11, second);
            ByteArrayOutputStream transition = new ByteArrayOutputStream();
            WireFormat.writeBytes(transition, 1, overlap.toByteArray());
            WireFormat.writeBytes(pair, 1, transition.toByteArray());
        }
        ByteArrayOutputStream answer = new ByteArrayOutputStream();
        WireFormat.writeBytes(answer, 1, pair.toByteArray());
        return answer.toByteArray();
    }

    /** As logged on the phone when the editor asked for the same pair. */
    @Test
    public void asksLikeTheEditor() {
        assertEquals("ClEKJHNwb3RpZnk6dHJhY2s6MFR6NFNVSkJjYXc3RjkwSGZaWG15eRIpc3BvdGlmeTpsb2NhbDo6OlNlbnRhZGluaGErZGUrTWVsKzQ0azoxNjU=",
                java.util.Base64.getEncoder().encodeToString(AutoTransitions.request(A, B)));
    }

    @Test
    public void usesTheFirstTransitionAndAsksOncePerPair() {
        answer = answer(A, B);
        assertNull(transitions.get(A, B));
        assertEquals(150_000, transitions.get(A, B).startA());
        assertEquals(List.of("asked", "ready"), events);
    }

    @Test
    public void triesAgainLaterWithoutAnAnswer() {
        assertNull(transitions.get(A, B));
        answer = answer(A, B);
        assertNull(transitions.get(A, B));
        assertEquals(List.of("asked"), events);
        now = AutoTransitions.RETRY_MS;
        transitions.get(A, B);
        assertEquals(7_600, transitions.get(A, B).durationMs());
    }

    @Test
    public void neverMixesAtTheBeginningOfATrack() {
        answer = answer(A, B, 0);
        transitions.get(A, B);
        assertNull(transitions.get(A, B));
    }

    @Test
    public void ignoresAnAnswerAboutOtherTracks() {
        answer = answer(B, A);
        transitions.get(A, B);
        assertNull(transitions.get(A, B));
    }
}
