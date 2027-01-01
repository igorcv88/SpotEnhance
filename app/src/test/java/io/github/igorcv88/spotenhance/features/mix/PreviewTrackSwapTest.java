package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class PreviewTrackSwapTest {
    static final String LOCAL = "spotify:local:Some+Artist:Album:Title:215";
    private static final String A = "spotify:track:aaaaaaaaaaaaaaaaaaaaaa";
    private static final String B = "spotify:track:bbbbbbbbbbbbbbbbbbbbbb";

    /** Field numbers come from the recovered preview.proto and transition.proto. */
    static String preview(String second, String secondPlayable, boolean withHash) {
        byte[] overlap = join(text(1, "row-a"), text(2, "row-b"), varint(3, 180_000), varint(4, 12_000),
                fixed32(6), text(10, A), text(11, second), text(12, A), text(13, secondPlayable),
                text(14, "hash-a"), withHash ? text(15, "hash-b") : new byte[0], fixed64(18));
        byte[] recipe = join(bytes(1, overlap), bytes(2, text(1, "preset")), varint(3, 1));
        return Base64.getEncoder().encodeToString(join(text(1, A), text(2, second), text(3, "auto"),
                varint(5, 3000), varint(6, 1), bytes(9, recipe), text(10, A), text(11, secondPlayable),
                fixed64(14), fixed64(15)));
    }

    @Test
    public void replacesOnlyTheSecondTrackEverywhereAndDropsItsBeatsHash() {
        assertArrayEquals(Base64.getDecoder().decode(preview(LOCAL, LOCAL, false)),
                Base64.getDecoder().decode(PreviewTrackSwap.swapSecondTrack(preview(B, B, true), LOCAL)));
    }

    @Test
    public void leavesUnreadableAndIncompletePreviewsAlone() {
        String valid = preview(B, B, true);
        byte[] cut = Base64.getDecoder().decode(valid);
        cut = java.util.Arrays.copyOf(cut, cut.length - 3);
        assertNull(PreviewTrackSwap.swapSecondTrack(Base64.getEncoder().encodeToString(cut), LOCAL));
        assertNull(PreviewTrackSwap.swapSecondTrack("not base64!", LOCAL));
        assertNull(PreviewTrackSwap.swapSecondTrack(null, LOCAL));
        assertNull(PreviewTrackSwap.swapSecondTrack(valid, null));
        assertNull(PreviewTrackSwap.swapSecondTrack(valid, A));
        // No recipe: nothing would tell the player how to mix the replacement.
        String noRecipe = Base64.getEncoder().encodeToString(join(text(1, A), text(2, B)));
        assertNull(PreviewTrackSwap.swapSecondTrack(noRecipe, LOCAL));
    }

    private static byte[] text(int field, String value) {
        return bytes(field, value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] bytes(int field, byte[] value) {
        return join(raw(field << 3 | 2), raw(value.length), value);
    }

    private static byte[] varint(int field, long value) {
        return join(raw(field << 3), raw(value));
    }

    private static byte[] fixed32(int field) {
        return join(raw(field << 3 | 5), new byte[]{0, 0, (byte) 0x80, 0x3f});
    }

    private static byte[] fixed64(int field) {
        return join(raw(field << 3 | 1), new byte[]{0, 0, 0, 0, 0, 0, (byte) 0xf0, 0x3f});
    }

    private static byte[] raw(long value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while ((value & ~0x7fL) != 0) {
            out.write((int) (value & 0x7f | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
        return out.toByteArray();
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.write(part, 0, part.length);
        return out.toByteArray();
    }
}
