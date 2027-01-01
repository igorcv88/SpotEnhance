package io.github.igorcv88.spotenhance.features.mix;

import java.io.ByteArrayOutputStream;

/**
 * Completes an encoded {@code GetComputedTransitionsResponse} for pairs with a local track.
 *
 * <p>Spotify answers such pairs with its presets but a transition of zero length, because it has no
 * beats for the file. This gives it a plain starting length; nothing claims to be beatmatched.</p>
 */
final class LocalTransition {
    static final int DEFAULT_MS = 8000;
    private static final int BARS = 4;
    private static final int BEATS_PER_BAR = 4;
    private static final int OVERLAP_START_A = 3;
    private static final int OVERLAP_DURATION = 5;
    private static final int OVERLAP_BARS = 8;
    private static final int OVERLAP_TRACK_A = 10;
    private static final int OVERLAP_TRACK_B = 11;
    private static final int OVERLAP_BPM_A = 16;
    private static final int OVERLAP_BPM_B = 17;

    private LocalTransition() {}

    /** Returns the new answer, or null when it must stay as it is. */
    static byte[] complete(byte[] answer) {
        boolean[] changed = {false};
        try {
            byte[] result = WireFormat.rewrite(answer, (pair, transitions) -> pair != 1 ? transitions
                    : WireFormat.rewrite(transitions, (kind, transition) -> kind != 1 ? transition
                    : WireFormat.rewrite(transition, (part, overlap) -> part != 1 ? overlap
                    : completeOverlap(overlap, changed))));
            return changed[0] ? result : null;
        } catch (IllegalArgumentException unreadable) {
            return null;
        }
    }

    private static byte[] completeOverlap(byte[] overlap, boolean[] changed) {
        String first = WireFormat.text(overlap, OVERLAP_TRACK_A);
        boolean localFirst = LocalUris.isLocal(first);
        if (!localFirst && !LocalUris.isLocal(WireFormat.text(overlap, OVERLAP_TRACK_B))) return overlap;
        if (WireFormat.varint(overlap, OVERLAP_DURATION, 0) > 0) return overlap;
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

    private static void append(ByteArrayOutputStream out, int field, long value) {
        WireFormat.writeVarint(out, (long) field << 3);
        WireFormat.writeVarint(out, value);
    }
}
