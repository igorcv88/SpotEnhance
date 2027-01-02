package io.github.igorcv88.spotenhance.features.mix;

import java.io.ByteArrayOutputStream;
import java.util.Base64;

/** The parts of a stored {@code Transition} that are needed to play it, and the command that plays it. */
record KeptTransition(byte[] encoded, String firstUri, String secondUri, String firstPlayable, String secondPlayable,
        long startA, long startB, long durationMs) {
    static final String PREVIEW_SIGNAL = "automix-preview";
    private static final String MODE = "auto";

    /** Returns null when the transition cannot be read. */
    static KeptTransition read(String recipe) {
        if (recipe == null) return null;
        try {
            byte[] transition = Base64.getDecoder().decode(recipe.replace('-', '+').replace('_', '/'));
            byte[][] found = new byte[1][];
            WireFormat.rewrite(transition, (field, value) -> {
                if (field == 1) found[0] = value;
                return value;
            });
            byte[] overlap = found[0];
            if (overlap == null) return null;
            String first = WireFormat.text(overlap, 10);
            String second = WireFormat.text(overlap, 11);
            long duration = WireFormat.varint(overlap, 5, 0);
            if (first == null || second == null || duration <= 0) return null;
            String firstPlayable = WireFormat.text(overlap, 12);
            String secondPlayable = WireFormat.text(overlap, 13);
            return new KeptTransition(transition, first, second, firstPlayable == null ? first : firstPlayable,
                    secondPlayable == null ? second : secondPlayable, WireFormat.varint(overlap, 3, 0),
                    WireFormat.varint(overlap, 4, 0), duration);
        } catch (IllegalArgumentException unreadable) {
            return null;
        }
    }

    /** Whether a stored recipe is for this pair, also when it says that nothing should be mixed. */
    static boolean belongsTo(String recipe, String first, String second) {
        if (recipe == null) return false;
        try {
            byte[][] overlap = new byte[1][];
            WireFormat.rewrite(Base64.getDecoder().decode(recipe.replace('-', '+').replace('_', '/')), (field, value) -> {
                if (field == 1) overlap[0] = value;
                return value;
            });
            // Without tracks it cannot be told; then the user's choice counts.
            String a = overlap[0] == null ? null : WireFormat.text(overlap[0], 10);
            String b = overlap[0] == null ? null : WireFormat.text(overlap[0], 11);
            return (a == null || a.equals(first)) && (b == null || b.equals(second));
        } catch (IllegalArgumentException unreadable) {
            return true;
        }
    }

    /** Where the second track is when both tracks no longer overlap. */
    long endB() {
        return startB + durationMs;
    }

    /**
     * Encodes a {@code SignalRequest} like the one of the editor.
     *
     * @param leadMs how long the first track plays before the transition; the editor always uses three seconds
     */
    byte[] playRequest(long leadMs) {
        ByteArrayOutputStream preview = new ByteArrayOutputStream();
        WireFormat.writeText(preview, 1, firstUri);
        WireFormat.writeText(preview, 2, secondUri);
        WireFormat.writeText(preview, 3, MODE);
        WireFormat.writeNumber(preview, 5, leadMs);
        WireFormat.writeNumber(preview, 6, 1);
        WireFormat.writeBytes(preview, 9, encoded);
        WireFormat.writeText(preview, 10, firstPlayable);
        WireFormat.writeText(preview, 11, secondPlayable);
        WireFormat.writeDouble(preview, 14, 1);
        WireFormat.writeDouble(preview, 15, 1);
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        WireFormat.writeText(request, 1, PREVIEW_SIGNAL);
        WireFormat.writeText(request, 2, Base64.getEncoder().encodeToString(preview.toByteArray()));
        return request.toByteArray();
    }
}
