package io.github.igorcv88.spotenhance.features.mix;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Replaces the second track of an encoded {@code spotify.automix.proto.Preview}.
 *
 * <p>Works on the wire format, so the editor's own objects are never touched and every field this
 * class does not know is copied byte for byte.</p>
 */
final class PreviewTrackSwap {
    private static final int PREVIEW_TRACK_2 = 2;
    private static final int PREVIEW_RECIPE = 9;
    private static final int PREVIEW_PLAYABLE_2 = 11;
    private static final int TRANSITION_OVERLAP = 1;
    private static final int OVERLAP_TRACK_B = 11;
    private static final int OVERLAP_PLAYABLE_B = 13;
    private static final int OVERLAP_BEATS_HASH_B = 15;

    private PreviewTrackSwap() {}

    /** Returns the new argument, or null when it must be sent unchanged. */
    static String swapSecondTrack(String argument, String localUri) {
        if (argument == null || !isLocal(localUri)) return null;
        byte[] uri = localUri.getBytes(StandardCharsets.UTF_8);
        boolean[] replaced = new boolean[2];
        try {
            byte[] preview = rewrite(Base64.getDecoder().decode(argument), (field, value) ->
                    switch (field) {
                        case PREVIEW_TRACK_2 -> {
                            replaced[0] = true;
                            yield uri;
                        }
                        case PREVIEW_PLAYABLE_2 -> uri;
                        case PREVIEW_RECIPE -> rewrite(value, (part, content) ->
                                part == TRANSITION_OVERLAP ? swapOverlap(content, uri, replaced) : content);
                        default -> value;
                    });
            return replaced[0] && replaced[1] ? Base64.getEncoder().encodeToString(preview) : null;
        } catch (IllegalArgumentException unreadable) {
            return null;
        }
    }

    static boolean isLocal(String uri) {
        return uri != null && uri.startsWith("spotify:local:");
    }

    private static byte[] swapOverlap(byte[] overlap, byte[] uri, boolean[] replaced) {
        return rewrite(overlap, (field, value) -> switch (field) {
            case OVERLAP_TRACK_B -> {
                replaced[1] = true;
                yield uri;
            }
            case OVERLAP_PLAYABLE_B -> uri;
            // Describes the beats of the track that was removed.
            case OVERLAP_BEATS_HASH_B -> null;
            default -> value;
        });
    }

    private interface Edit {
        /** Returns the new content of a length-delimited field, or null to drop the field. */
        byte[] apply(int field, byte[] value);
    }

    private static byte[] rewrite(byte[] message, Edit edit) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(message.length + 64);
        int[] position = {0};
        while (position[0] < message.length) {
            int start = position[0];
            long tag = readVarint(message, position);
            if ((tag & 7) == 2) {
                long length = readVarint(message, position);
                if (length < 0 || length > message.length - position[0]) throw new IllegalArgumentException("truncated");
                byte[] value = new byte[(int) length];
                System.arraycopy(message, position[0], value, 0, value.length);
                position[0] += value.length;
                byte[] edited = edit.apply((int) (tag >>> 3), value);
                if (edited == null) continue;
                writeVarint(out, tag);
                writeVarint(out, edited.length);
                out.write(edited, 0, edited.length);
            } else {
                switch ((int) (tag & 7)) {
                    case 0 -> readVarint(message, position);
                    case 1 -> position[0] += 8;
                    case 5 -> position[0] += 4;
                    default -> throw new IllegalArgumentException("wire type");
                }
                if (position[0] > message.length) throw new IllegalArgumentException("truncated");
                out.write(message, start, position[0] - start);
            }
        }
        return out.toByteArray();
    }

    private static long readVarint(byte[] source, int[] position) {
        long value = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            if (position[0] >= source.length) throw new IllegalArgumentException("truncated");
            byte next = source[position[0]++];
            value |= (next & 0x7fL) << shift;
            if (next >= 0) return value;
        }
        throw new IllegalArgumentException("varint");
    }

    private static void writeVarint(ByteArrayOutputStream out, long value) {
        while ((value & ~0x7fL) != 0) {
            out.write((int) (value & 0x7f | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
    }
}
