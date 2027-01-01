package io.github.igorcv88.spotenhance.features.mix;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Recognises local files, also inside encoded messages. */
final class LocalUris {
    private static final String PREFIX = "spotify:local:";
    private static final String[] ENCODED = encodings();

    private LocalUris() {}

    static boolean isLocal(String uri) {
        return uri != null && uri.startsWith(PREFIX);
    }

    /** Spotify ends a local URI with the length in seconds; returns 0 when it cannot be read. */
    static long durationMs(String uri) {
        if (!isLocal(uri)) return 0;
        try {
            return Math.max(0, Integer.parseInt(uri.substring(uri.lastIndexOf(':') + 1))) * 1000L;
        } catch (NumberFormatException unknown) {
            return 0;
        }
    }

    static String artist(String uri) {
        return part(uri, 2);
    }

    static String album(String uri) {
        return part(uri, 3);
    }

    static String title(String uri) {
        return part(uri, 4);
    }

    /** Parts are spotify:local:artist:album:title:seconds, each one form-encoded and possibly empty. */
    private static String part(String uri, int index) {
        if (!isLocal(uri)) return "";
        String[] parts = uri.split(":", -1);
        if (parts.length <= index) return "";
        try {
            return URLDecoder.decode(parts[index], "UTF-8");
        } catch (IllegalArgumentException | UnsupportedEncodingException unreadable) {
            return parts[index];
        }
    }

    /** True when the message names a local file, directly or inside a Base64 value. */
    static boolean mentionedIn(byte[] message) {
        String text = new String(message, StandardCharsets.ISO_8859_1);
        if (text.contains(PREFIX)) return true;
        String standard = text.replace('-', '+').replace('_', '/');
        for (String encoded : ENCODED) {
            if (standard.contains(encoded)) return true;
        }
        return false;
    }

    /** Base64 reads three bytes at a time, so the prefix has three spellings; edge characters mix with neighbours. */
    private static String[] encodings() {
        String[] result = new String[3];
        for (int shift = 0; shift < 3; shift++) {
            byte[] padded = (" ".repeat(shift) + PREFIX).getBytes(StandardCharsets.US_ASCII);
            String encoded = Base64.getEncoder().withoutPadding().encodeToString(padded);
            result[shift] = encoded.substring((shift * 8 + 5) / 6, padded.length * 8 / 6);
        }
        return result;
    }
}
