package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class LiveTransitionsTest {
    private static final String A = "spotify:track:a";
    private static final String B = "spotify:track:b";
    private static final String LOCAL = "spotify:local:::Song:165";
    private static final long START_A = 100_000;
    private static final long START_B = 40_000;
    private static final long DURATION = 8_000;

    private final Map<String, String> kept = new HashMap<>(Map.of("a", recipe(A, LOCAL)));
    private final List<String> calls = new ArrayList<>();
    private long clock;
    private Runnable waiting;
    private long delay;

    private final LiveTransitions transitions = new LiveTransitions(kept::get, new LiveTransitions.Player() {
        @Override
        public void mix(KeptTransition transition, long leadMs) {
            calls.add("mix " + transition.secondUri() + " " + leadMs);
        }

        @Override
        public void goOn(LiveTransitions.Now before, long positionMs) {
            calls.add("goOn " + before.contextUri() + " " + before.next().uid() + " " + positionMs);
        }
    }, (action, delayMs) -> {
        waiting = action;
        delay = delayMs;
    }, () -> clock, line -> { });

    private static String recipe(String first, String second) {
        ByteArrayOutputStream overlap = new ByteArrayOutputStream();
        WireFormat.writeNumber(overlap, 3, START_A);
        WireFormat.writeNumber(overlap, 4, START_B);
        WireFormat.writeNumber(overlap, 5, DURATION);
        WireFormat.writeText(overlap, 10, first);
        WireFormat.writeText(overlap, 11, second);
        ByteArrayOutputStream transition = new ByteArrayOutputStream();
        WireFormat.writeBytes(transition, 1, overlap.toByteArray());
        return Base64.getEncoder().encodeToString(transition.toByteArray());
    }

    private static PlaybackLog.Track track(String uri, String uid, String provider) {
        return new PlaybackLog.Track(uri, uid, provider, Map.of());
    }

    private static LiveTransitions.Now playlist(String nextUri, long position, boolean running) {
        return new LiveTransitions.Now("spotify:playlist:p", Map.of("mix", "true"), track(A, "a", "context"),
                track(nextUri, "n", "context"), running, false, true, () -> position);
    }

    private static LiveTransitions.Now mix(String uri, long position, boolean running) {
        return new LiveTransitions.Now("spotify:playlist:p", Map.of("mix", "true"), track(uri, "x", "automix/preview"),
                null, running, false, false, () -> position);
    }

    private void startMix() {
        transitions.onState(playlist(LOCAL, START_A - LiveTransitions.LEAD_MS, true));
        waiting.run();
        waiting = null;
    }

    @Test
    public void pairsWithoutAKeptTransitionUseTheAutomaticOne() {
        List<String> asked = new ArrayList<>();
        Runnable[] timer = {null};
        LiveTransitions live = new LiveTransitions(kept::get, (first, second) -> {
            asked.add(first + " " + second);
            return asked.size() == 1 ? null : KeptTransition.read(recipe(first, second));
        }, new LiveTransitions.Player() {
            @Override public void mix(KeptTransition transition, long leadMs) { calls.add("mix " + transition.secondUri()); }
            @Override public void goOn(LiveTransitions.Now before, long positionMs) { }
        }, (action, delayMs) -> timer[0] = action, () -> clock, line -> { });
        String other = "spotify:local:::Other:200";
        live.onState(playlist(other, START_A - LiveTransitions.LEAD_MS, true));
        assertNull("still being computed", timer[0]);
        live.refresh();
        timer[0].run();
        assertEquals(List.of("mix " + other), calls);

        // The user's own choice for a pair counts, also when it is not to mix at all.
        asked.clear();
        ByteArrayOutputStream overlap = new ByteArrayOutputStream();
        WireFormat.writeText(overlap, 10, A);
        WireFormat.writeText(overlap, 11, LOCAL);
        ByteArrayOutputStream none = new ByteArrayOutputStream();
        WireFormat.writeBytes(none, 1, overlap.toByteArray());
        kept.put("a", Base64.getEncoder().encodeToString(none.toByteArray()));
        transitions.onState(playlist(LOCAL, 10_000, true));
        assertNull(waiting);
        assertEquals(List.of(), asked);
    }

    @Test
    public void mixesShortlyBeforeTheTransitionAndGoesOnAfterIt() {
        transitions.onState(playlist(LOCAL, 10_000, true));
        assertEquals(START_A - LiveTransitions.LEAD_MS - 10_000, delay);
        transitions.onState(playlist(LOCAL, START_A - LiveTransitions.LEAD_MS, true));
        assertEquals(0, delay);
        waiting.run();
        assertEquals(List.of("mix " + LOCAL + " " + (LiveTransitions.LEAD_MS - LiveTransitions.LATENCY_MS)), calls);

        waiting = null;
        transitions.onState(mix(A, START_A, true));
        assertNull(waiting);
        transitions.onState(mix(LOCAL, START_B + 1000, true));
        assertEquals(DURATION + LiveTransitions.SETTLE_MS - 1000, delay);
        long after = START_B + DURATION + LiveTransitions.SETTLE_MS;
        transitions.onState(mix(LOCAL, after, true));
        waiting.run();
        assertEquals("goOn spotify:playlist:p n " + (after + LiveTransitions.LATENCY_MS), calls.get(1));
    }

    @Test
    public void waitsWhilePausedAndAfterSeekingBack() {
        transitions.onState(playlist(LOCAL, 10_000, true));
        Runnable old = waiting;
        transitions.onState(playlist(LOCAL, 10_000, false));
        assertNull(waiting);
        old.run();
        assertTrue(calls.isEmpty());
        // The timer of a place that is no longer right only sets itself again.
        transitions.onState(playlist(LOCAL, 50_000, true));
        waiting.run();
        assertTrue(calls.isEmpty());
        assertEquals(START_A - 50_000 - LiveTransitions.LATENCY_MS - LiveTransitions.LEAD_MS, delay);
    }

    @Test
    public void leavesOtherPairsPlaylistsAndLateStartsAlone() {
        transitions.onState(playlist(B, 0, true));
        assertNull(waiting);
        transitions.onState(playlist("spotify:local:::Other:10", 0, true));
        assertNull(waiting);
        transitions.onState(new LiveTransitions.Now("spotify:playlist:p", Map.of(), track(A, "a", "context"),
                track(LOCAL, "n", "context"), true, false, true, () -> 0));
        assertNull(waiting);
        transitions.onState(playlist(LOCAL, START_A + DURATION, true));
        waiting.run();
        assertTrue(calls.isEmpty());
    }

    @Test
    public void aJumpIntoTheTransitionPlaysItFromItsStart() {
        transitions.onState(playlist(LOCAL, START_A + 1332, true));
        waiting.run();
        assertEquals(List.of("mix " + LOCAL + " " + LiveTransitions.REWIND_MS), calls);
    }

    @Test
    public void goingBackInTheSameTrackMixesAgain() {
        startMix();
        transitions.failed();
        transitions.onState(playlist(LOCAL, 10_000, true));
        transitions.onState(playlist(LOCAL, START_A - LiveTransitions.LEAD_MS, true));
        waiting.run();
        assertEquals(2, calls.size());
    }

    @Test
    public void theUsersOwnPreviewIsNotInterrupted() {
        startMix();
        transitions.onEditorPreview();
        transitions.onState(mix(LOCAL, START_B + DURATION * 2, true));
        assertNull(waiting);
        assertEquals(1, calls.size());
    }

    @Test
    public void aRefusedMixIsNotTriedAgainForTheSameTrack() {
        startMix();
        transitions.failed();
        transitions.onState(playlist(LOCAL, START_A - LiveTransitions.LEAD_MS, true));
        assertNull(waiting);
        transitions.onState(new LiveTransitions.Now("spotify:playlist:p", Map.of("mix", "true"), track(B, "b", "context"),
                null, true, false, true, () -> 0));
        transitions.onState(playlist(LOCAL, 0, true));
        assertTrue(waiting != null);
    }

    @Test
    public void statesOfThePlaylistWhileTheMixStartsAreIgnored() {
        startMix();
        transitions.onState(playlist(LOCAL, START_A, true));
        transitions.onState(mix(LOCAL, START_B, true));
        assertTrue(waiting != null);
        clock = 60_000;
        transitions.onState(playlist(LOCAL, START_A, true));
        assertNull(waiting);
    }

    @Test
    public void encodesTheCommandOfTheEditorWithAnotherStart() {
        KeptTransition transition = KeptTransition.read(kept.get("a"));
        byte[] request = transition.playRequest(1234);
        assertEquals("automix-preview", WireFormat.text(request, 1));
        byte[] preview = Base64.getDecoder().decode(WireFormat.text(request, 2));
        assertEquals(List.of(A, LOCAL, "auto", A, LOCAL), List.of(WireFormat.text(preview, 1), WireFormat.text(preview, 2),
                WireFormat.text(preview, 3), WireFormat.text(preview, 10), WireFormat.text(preview, 11)));
        assertEquals(1234, WireFormat.varint(preview, 5, 0));
        assertEquals(1, WireFormat.varint(preview, 6, 0));
        WireFormat.rewrite(preview, (field, value) -> {
            if (field == 9) assertArrayEquals(Base64.getDecoder().decode(kept.get("a")), value);
            return value;
        });
        assertNull(KeptTransition.read("?"));
        assertNull(KeptTransition.read(""));
    }

    @Test
    public void encodesThePlaylistFromItsNextTrack() {
        byte[][] found = new byte[4][];
        WireFormat.rewrite(PlayerLink.playRequest(playlist(LOCAL, 0, true), 55), (field, prepare) ->
                WireFormat.rewrite(prepare, (part, value) -> {
                    found[part] = value;
                    return value;
                }));
        assertEquals("spotify:playlist:p", WireFormat.text(found[1], 3));
        List<String> start = new ArrayList<>();
        WireFormat.rewrite(found[2], (field, value) -> {
            if (field == 3) start.add(WireFormat.text(value, 3) + " " + WireFormat.text(value, 4));
            if (field == 4) start.add(String.valueOf(WireFormat.varint(value, 1, 0)));
            return value;
        });
        assertEquals(List.of("n " + LOCAL, "55"), start);
    }
}
