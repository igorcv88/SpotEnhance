package io.github.igorcv88.spotenhance.features.mix;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Answers one question: does Spotify's own player mix a local file when the Mix editor asks for it?
 *
 * <p>Remembers the last local track played and puts it in place of the second track of an outgoing
 * editor preview. Nothing is stored and the saved transition is never touched.</p>
 */
final class MixPreviewProbe {
    static final long WATCH_MS = 30_000;
    private static final String PREVIEW_SIGNAL = "automix-preview";
    private static final int MAX_VALUE = 400;

    private final Consumer<String> log;
    private final LongSupplier clock;
    private String lastLocal;
    private boolean watching;
    private long watchStart;
    private String lastState;

    MixPreviewProbe(Consumer<String> log, LongSupplier clock) {
        this.log = log;
        this.clock = clock;
    }

    synchronized void onPlayerState(String uri, String playback, Map<?, ?> metadata) {
        if (PreviewTrackSwap.isLocal(uri) && !uri.equals(lastLocal)) {
            lastLocal = uri;
            log.accept("local track remembered: " + uri);
        }
        if (!watching) return;
        if (clock.getAsLong() - watchStart > WATCH_MS) {
            watching = false;
            return;
        }
        String state = playback + " " + uri + " " + mixMetadata(metadata);
        if (state.equals(lastState)) return;
        lastState = state;
        log.accept("state after preview: " + state);
    }

    /** Returns the argument to send instead, or null to send the signal unchanged. */
    synchronized String onSignal(String id, String argument) {
        if (!PREVIEW_SIGNAL.equals(id)) return null;
        watching = true;
        watchStart = clock.getAsLong();
        lastState = null;
        if (lastLocal == null) {
            log.accept("preview unchanged: play a local track first");
            return null;
        }
        String swapped = PreviewTrackSwap.swapSecondTrack(argument, lastLocal);
        if (swapped == null) {
            log.accept("preview unchanged: unexpected message format");
            return null;
        }
        log.accept("preview sent with local second track");
        return swapped;
    }

    /** Values of playback and mix keys only; other keys are named, so titles stay out of the log. */
    private static String mixMetadata(Map<?, ?> metadata) {
        Map<String, String> kept = new TreeMap<>();
        Set<String> others = new TreeSet<>();
        if (metadata != null) {
            for (Map.Entry<?, ?> entry : metadata.entrySet()) {
                String key = String.valueOf(entry.getKey());
                if (!key.startsWith("audio.") && !key.startsWith("automix") && !key.contains("error")
                        && !key.contains("duration")) {
                    others.add(key);
                    continue;
                }
                String value = String.valueOf(entry.getValue());
                kept.put(key, value.length() > MAX_VALUE ? value.substring(0, MAX_VALUE) + "..." : value);
            }
        }
        return kept + " " + others;
    }
}
