package io.github.igorcv88.spotenhance.features.mix;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Answers one question: does Spotify's own player mix a local file when the Mix editor asks for it?
 *
 * <p>When the last track played outside a preview was a local one, puts it in place of the second track of an outgoing
 * editor preview. Nothing is stored and the saved transition is never touched.</p>
 */
final class MixPreviewProbe {
    static final long WATCH_MS = 30_000;
    private static final String PREVIEW_SIGNAL = "automix-preview";
    private static final String PREVIEW_CONTEXT = "spotify:mixing:preview";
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

    synchronized void onPlayerState(String contextUri, String uri, String playback, Map<?, ?> metadata) {
        if (!PREVIEW_CONTEXT.equals(contextUri)) {
            String local = LocalUris.isLocal(uri) ? uri : null;
            if (!Objects.equals(local, lastLocal)) {
                lastLocal = local;
                log.accept(local == null ? "catalog track played: previews stay original"
                        : "local track remembered: " + local);
            }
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
        if (argument != null && LocalUris.mentionedIn(argument.getBytes(StandardCharsets.ISO_8859_1))) {
            log.accept("preview sent unchanged (pair already has a local track)");
            return null;
        }
        if (lastLocal == null) {
            log.accept("preview sent unchanged (original second track)");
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
