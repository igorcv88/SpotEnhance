package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public final class LocalTransitionTest {
    private static final String LOCAL = "spotify:local:::Song:165";
    private static final String TRACK = "spotify:track:bbbbbbbbbbbbbbbbbbbbbb";

    @Test
    public void givesALocalSecondTrackFourBarsBeforeTheEndOfTheFirst() {
        byte[] overlap = overlapOf(LocalTransition.complete(answer(TRACK, LOCAL, 238505, 0, 16, 120f), uri -> null));
        assertEquals(8000, WireFormat.varint(overlap, 5, 0));
        assertEquals(230505, WireFormat.varint(overlap, 3, 0));
        assertEquals(4, WireFormat.varint(overlap, 8, 0));
        assertEquals("beats of the local file are unknown", 0, WireFormat.varint(overlap, 9, 0));
        assertEquals(LOCAL, WireFormat.text(overlap, 11));
    }

    @Test
    public void startsNearTheEndOfALocalFirstTrack() {
        byte[] overlap = overlapOf(LocalTransition.complete(answer(LOCAL, TRACK, 0, 0, 17, 120f), uri -> null));
        assertEquals(157000, WireFormat.varint(overlap, 3, 0));
        assertEquals(8000, WireFormat.varint(overlap, 5, 0));
    }

    @Test
    public void withoutAnyTempoOnlyTheLengthIsSet() {
        byte[] overlap = overlapOf(LocalTransition.complete(answer(TRACK, LOCAL, 3000, 0, 16, 0f), uri -> null));
        assertEquals(LocalTransition.DEFAULT_MS, WireFormat.varint(overlap, 5, 0));
        assertEquals(0, WireFormat.varint(overlap, 8, 0));
        assertEquals("never before the start", 0, WireFormat.varint(overlap, 3, -1));
    }

    @Test
    public void leavesCatalogPairsAndCompleteTransitionsAlone() {
        assertNull(LocalTransition.complete(answer(TRACK, TRACK, 1000, 0, 16, 120f), uri -> null));
        assertNull(LocalTransition.complete(answer(TRACK, LOCAL, 1000, 7680, 16, 120f), uri -> null));
        assertNull(LocalTransition.complete(new byte[] {10, 100, 1}, uri -> null));
        assertNull(LocalTransition.complete(new byte[0], uri -> null));
    }

    private static TrackBeats beats(double bpm, double first, double end) {
        double[] downbeats = new double[64];
        for (int i = 0; i < downbeats.length; i++) downbeats[i] = first + i * 240_000 / bpm;
        return new TrackBeats(bpm, downbeats, end);
    }

    @Test
    public void alignsBarOnBarWhenBothBeatsAreKnown() {
        byte[] overlap = overlapOf(LocalTransition.complete(answer(TRACK, LOCAL, 238505, 0, 16, 125f),
                uri -> uri.equals(LOCAL) ? beats(122, 200, 120_000) : beats(125, 100, 100_000)));
        assertEquals(1, WireFormat.varint(overlap, 9, 0));
        assertEquals(4, WireFormat.varint(overlap, 8, 0));
        assertEquals(7680, WireFormat.varint(overlap, 5, 0));
        assertEquals("on a bar, over before the music ends", 100 + 48 * 1920, WireFormat.varint(overlap, 3, 0));
        assertEquals(200, WireFormat.varint(overlap, 4, 0));
        assertEquals(1f, WireFormat.float32(overlap, 6), 0);
        assertEquals(1.0246f, WireFormat.float32(overlap, 7), 0.0001f);
        assertEquals(122f, WireFormat.float32(overlap, 17), 0);
    }

    @Test
    public void tracksWithDistantTemposStayUnaligned() {
        byte[] overlap = overlapOf(LocalTransition.complete(answer(TRACK, LOCAL, 238505, 0, 16, 125f),
                uri -> uri.equals(LOCAL) ? beats(100, 0, 120_000) : beats(125, 0, 100_000)));
        assertEquals(0, WireFormat.varint(overlap, 9, 0));
        assertEquals(7680, WireFormat.varint(overlap, 5, 0));
    }

    @Test
    public void keepsEverythingElseInTheAnswer() {
        byte[] original = answer(TRACK, LOCAL, 238505, 0, 16, 120f);
        byte[] set = child(LocalTransition.complete(original, uri -> null), 1);
        assertArrayEquals(child(child(child(original, 1), 1), 3), child(child(set, 1), 3));
    }

    @Test
    public void readsTheLengthFromALocalUri() {
        assertEquals(165000, LocalUris.durationMs(LOCAL));
        assertEquals(0, LocalUris.durationMs("spotify:local:::Song:x"));
        assertEquals(0, LocalUris.durationMs(TRACK));
        assertEquals(0, LocalUris.durationMs(null));
    }

    private static byte[] overlapOf(byte[] answer) {
        return child(child(child(answer, 1), 1), 1);
    }

    private static byte[] child(byte[] message, int field) {
        byte[][] found = new byte[1][];
        WireFormat.rewrite(message, (number, value) -> {
            if (number == field) found[0] = value;
            return value;
        });
        return found[0];
    }

    private static byte[] answer(String a, String b, int startA, int duration, int tempoField, float tempo) {
        ByteArrayOutputStream overlap = new ByteArrayOutputStream();
        number(overlap, 3, startA);
        if (duration > 0) number(overlap, 5, duration);
        bytes(overlap, 10, a.getBytes(StandardCharsets.UTF_8));
        bytes(overlap, 11, b.getBytes(StandardCharsets.UTF_8));
        WireFormat.writeVarint(overlap, (long) tempoField << 3 | 5);
        overlap.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(tempo).array());
        ByteArrayOutputStream transition = new ByteArrayOutputStream();
        bytes(transition, 1, overlap.toByteArray());
        bytes(transition, 3, new byte[] {8, 1});
        ByteArrayOutputStream set = new ByteArrayOutputStream();
        bytes(set, 1, transition.toByteArray());
        number(set, 2, 0);
        ByteArrayOutputStream answer = new ByteArrayOutputStream();
        bytes(answer, 1, set.toByteArray());
        return answer.toByteArray();
    }

    private static void number(ByteArrayOutputStream out, int field, int value) {
        WireFormat.writeVarint(out, (long) field << 3);
        WireFormat.writeVarint(out, value);
    }

    private static void bytes(ByteArrayOutputStream out, int field, byte[] value) {
        WireFormat.writeVarint(out, (long) field << 3 | 2);
        WireFormat.writeVarint(out, value.length);
        out.writeBytes(value);
    }
}
