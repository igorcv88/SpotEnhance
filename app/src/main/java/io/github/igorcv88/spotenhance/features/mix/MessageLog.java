package io.github.igorcv88.spotenhance.features.mix;

import java.util.Base64;
import java.util.function.Consumer;

/** Writes an encoded message to the log in parts, because Android cuts long lines. */
final class MessageLog {
    static final int MAX_BYTES = 120_000;
    private static final int PART = 2000;

    private MessageLog() {}

    static void write(Consumer<String> log, String name, byte[] message) {
        if (message.length == 0) {
            log.accept(name + " empty");
            return;
        }
        if (message.length > MAX_BYTES) {
            log.accept(name + " too long: " + message.length + " bytes");
            return;
        }
        String text = Base64.getEncoder().encodeToString(message);
        int parts = (text.length() + PART - 1) / PART;
        for (int i = 0; i < parts; i++) {
            log.accept(name + " " + (i + 1) + "/" + parts + " "
                    + text.substring(i * PART, Math.min(text.length(), (i + 1) * PART)));
        }
    }
}
