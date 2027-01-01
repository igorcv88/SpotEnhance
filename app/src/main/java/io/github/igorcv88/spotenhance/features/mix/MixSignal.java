package io.github.igorcv88.spotenhance.features.mix;

import android.os.SystemClock;

import java.util.Map;
import java.util.Objects;

/** Tells the full player when a transition is heard: one of ours, or one Spotify has planned itself. */
public final class MixSignal {
    /** @param own whether we play it; our own mixes replace the queue while they play */
    private record Span(String track, long from, long until, boolean own) {
        boolean heard(long now) {
            return now >= from && now < until;
        }
    }

    private static volatile Span current;
    private static volatile Span following;

    private MixSignal() {}

    public static synchronized void announce(long leadMs, long durationMs) {
        long from = SystemClock.uptimeMillis() + leadMs;
        current = new Span(null, from, from + durationMs, true);
        following = null;
    }

    public static synchronized void end() {
        current = null;
        following = null;
    }

    /** Reads the transition Spotify has planned at the end of a track from the state of its player. */
    static synchronized void onTrack(String track, Map<?, ?> metadata, boolean mixed, boolean running, long positionMs) {
        long now = SystemClock.uptimeMillis();
        Span playing = current;
        if (playing != null && playing.own() && now < playing.until()) return;
        Span planned = null;
        long start = number(metadata, "audio.fade_out_start_time");
        long duration = number(metadata, "audio.fade_out_duration");
        if (mixed && running && start > 0 && duration > 0) {
            long from = now + start - positionMs;
            planned = new Span(track, from, from + duration, false);
        }
        // The next track becomes the current one while both are still heard.
        if (running && playing != null && playing.heard(now) && !Objects.equals(playing.track(), track)) {
            following = planned;
            return;
        }
        current = planned;
        following = null;
    }

    private static long number(Map<?, ?> metadata, String key) {
        Object value = metadata == null ? null : metadata.get(key);
        try {
            return value == null ? -1 : (long) Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException unreadable) {
            return -1;
        }
    }

    private static Span span() {
        Span span = current;
        return span != null && SystemClock.uptimeMillis() >= span.until() && following != null ? following : span;
    }

    /** True from the command of one of our own mixes until the tracks no longer overlap. */
    public static boolean isOwn() {
        Span span = span();
        return span != null && span.own() && SystemClock.uptimeMillis() < span.until();
    }

    public static boolean isHeard() {
        Span span = span();
        return span != null && span.heard(SystemClock.uptimeMillis());
    }

    public static long heardUntil() {
        Span active = span();
        return active != null && active.heard(SystemClock.uptimeMillis()) ? active.until() : 0;
    }

    /** Time at which the next transition starts, or 0. */
    public static long nextStart() {
        Span span = span();
        return span == null || span.from() <= SystemClock.uptimeMillis() ? 0 : span.from();
    }
}
