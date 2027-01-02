package io.github.igorcv88.spotenhance.features.mix;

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
        if (argument == null || !LocalUris.isLocal(localUri)) return null;
        byte[] uri = localUri.getBytes(StandardCharsets.UTF_8);
        boolean[] replaced = new boolean[2];
        try {
            byte[] preview = WireFormat.rewrite(Base64.getDecoder().decode(argument), (field, value) ->
                    switch (field) {
                        case PREVIEW_TRACK_2 -> {
                            replaced[0] = true;
                            yield uri;
                        }
                        case PREVIEW_PLAYABLE_2 -> uri;
                        case PREVIEW_RECIPE -> WireFormat.rewrite(value, (part, content) ->
                                part == TRANSITION_OVERLAP ? swapOverlap(content, uri, replaced) : content);
                        default -> value;
                    });
            return replaced[0] && replaced[1] ? Base64.getEncoder().encodeToString(preview) : null;
        } catch (IllegalArgumentException unreadable) {
            return null;
        }
    }

    private static byte[] swapOverlap(byte[] overlap, byte[] uri, boolean[] replaced) {
        return WireFormat.rewrite(overlap, (field, value) -> switch (field) {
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
}
