package io.github.igorcv88.spotenhance.features.mix;

import android.os.SystemClock;

/** Tells the full player when a transition of ours is heard; Spotify only announces its own. */
public final class MixSignal {
    private record Span(long from, long until) {}

    private static volatile Span current;

    private MixSignal() {}

    public static void announce(long leadMs, long durationMs) {
        long from = SystemClock.uptimeMillis() + leadMs;
        current = new Span(from, from + durationMs);
    }

    public static void end() {
        current = null;
    }

    /** True from the command until the tracks no longer overlap. */
    public static boolean isAnnounced() {
        Span span = current;
        return span != null && SystemClock.uptimeMillis() < span.until();
    }

    public static boolean isHeard() {
        Span span = current;
        long now = SystemClock.uptimeMillis();
        return span != null && now >= span.from() && now < span.until();
    }
}
