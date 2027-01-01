package io.github.igorcv88.spotenhance.features.mix;

import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.function.Function;

/**
 * Completes an encoded {@code GetComputedTransitionsResponse} for pairs with a local track.
 *
 * <p>Spotify answers such pairs with its presets but a transition of zero length, because it has no
 * beats for the file. With the beats of both tracks and similar tempos the transition is aligned bar on
 * bar and marked as beatmatched, which also lets the editor snap to beats. Otherwise it only gets a
 * plain starting length.</p>
 */
final class LocalTransition {
    static final int DEFAULT_MS = 8000;
    /** Beyond this, changing the speed of a track is plainly audible. */
    static final double MAX_SPEED_CHANGE = 0.08;
    private static final int BARS = 4;
    private static final int BEATS_PER_BAR = 4;
    private static final int OVERLAP_START_A = 3;
    private static final int OVERLAP_START_B = 4;
    private static final int OVERLAP_DURATION = 5;
    private static final int OVERLAP_SPEED_A = 6;
    private static final int OVERLAP_SPEED_B = 7;
    private static final int OVERLAP_BARS = 8;
    private static final int OVERLAP_BEATMATCHED = 9;
    private static final int OVERLAP_TRACK_A = 10;
    private static final int OVERLAP_TRACK_B = 11;
    private static final int OVERLAP_BPM_A = 16;
    private static final int OVERLAP_BPM_B = 17;

    private LocalTransition() {}

    /** Returns the addresses of both tracks of a stored {@code Transition}, null where they cannot be read. */
    static String[] tracksOf(String recipe) {
        String[] pair = new String[2];
        try {
            byte[] transition = Base64.getDecoder().decode(recipe.replace('-', '+').replace('_', '/'));
            WireFormat.rewrite(transition, (field, overlap) -> {
                if (field == 1) {
                    pair[0] = WireFormat.text(overlap, OVERLAP_TRACK_A);
                    pair[1] = WireFormat.text(overlap, OVERLAP_TRACK_B);
                }
                return overlap;
            });
        } catch (IllegalArgumentException unreadable) {
            return new String[2];
        }
        return pair;
    }

    /**
     * Returns the new answer, or null when it must stay as it is.
     *
     * @param beats gives what is known about a track, or null
     */
    static byte[] complete(byte[] answer, Function<String, TrackBeats> beats) {
        boolean[] changed = {false};
        try {
            byte[] result = WireFormat.rewrite(answer, (pair, transitions) -> pair != 1 ? transitions
                    : WireFormat.rewrite(transitions, (kind, transition) -> kind != 1 ? transition
                    : WireFormat.rewrite(transition, (part, overlap) -> part != 1 ? overlap
                    : completeOverlap(overlap, beats, changed))));
            return changed[0] ? result : null;
        } catch (IllegalArgumentException unreadable) {
            return null;
        }
    }

    private static byte[] completeOverlap(byte[] overlap, Function<String, TrackBeats> beats, boolean[] changed) {
        String first = WireFormat.text(overlap, OVERLAP_TRACK_A);
        String second = WireFormat.text(overlap, OVERLAP_TRACK_B);
        boolean localFirst = LocalUris.isLocal(first);
        if (!localFirst && !LocalUris.isLocal(second)) return overlap;
        if (WireFormat.varint(overlap, OVERLAP_DURATION, 0) > 0) return overlap;
        byte[] aligned = align(overlap, beats.apply(first), beats.apply(second));
        if (aligned != null) {
            changed[0] = true;
            return aligned;
        }
        float tempo = WireFormat.float32(overlap, OVERLAP_BPM_A);
        if (!(tempo > 0)) tempo = WireFormat.float32(overlap, OVERLAP_BPM_B);
        boolean knownTempo = tempo > 0;
        long length = knownTempo ? Math.round(BARS * BEATS_PER_BAR * 60_000d / tempo) : DEFAULT_MS;
        long end = WireFormat.varint(overlap, OVERLAP_START_A, 0);
        if (localFirst && end == 0) end = LocalUris.durationMs(first);
        changed[0] = true;
        // A repeated scalar field replaces the earlier value, so appending is enough.
        ByteArrayOutputStream out = new ByteArrayOutputStream(overlap.length + 16);
        out.write(overlap, 0, overlap.length);
        append(out, OVERLAP_START_A, Math.max(0, end - length));
        append(out, OVERLAP_DURATION, length);
        if (knownTempo) append(out, OVERLAP_BARS, BARS);
        return out.toByteArray();
    }

    /** Returns null when the two tracks cannot be aligned. */
    private static byte[] align(byte[] overlap, TrackBeats a, TrackBeats b) {
        if (a == null || b == null) return null;
        double speed = a.bpm() / b.bpm();
        if (Math.abs(speed - 1) > MAX_SPEED_CHANGE) return null;
        double length = BARS * BEATS_PER_BAR * 60_000d / a.bpm();
        double start = a.lastStart(length);
        if (start < 0) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream(overlap.length + 48);
        out.write(overlap, 0, overlap.length);
        append(out, OVERLAP_START_A, Math.round(start));
        append(out, OVERLAP_START_B, Math.round(b.downbeatsMs()[0]));
        append(out, OVERLAP_DURATION, Math.round(length));
        WireFormat.writeFloat32(out, OVERLAP_SPEED_A, 1);
        WireFormat.writeFloat32(out, OVERLAP_SPEED_B, (float) speed);
        append(out, OVERLAP_BARS, BARS);
        append(out, OVERLAP_BEATMATCHED, 1);
        WireFormat.writeFloat32(out, OVERLAP_BPM_A, (float) a.bpm());
        WireFormat.writeFloat32(out, OVERLAP_BPM_B, (float) b.bpm());
        return out.toByteArray();
    }

    private static void append(ByteArrayOutputStream out, int field, long value) {
        WireFormat.writeVarint(out, (long) field << 3);
        WireFormat.writeVarint(out, value);
    }
}
