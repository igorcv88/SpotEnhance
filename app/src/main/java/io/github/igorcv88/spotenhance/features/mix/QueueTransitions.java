package io.github.igorcv88.spotenhance.features.mix;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Decides which queued tracks need a transition that is kept on the phone. Spotify plays a transition when
 * the first track of the pair carries it, and skips tracks that are marked as not mixable.
 */
final class QueueTransitions {
    private static final String MARK = "not-mixable";
    private static final String MIX = "mix";
    private static final String PLAYLIST = "spotify:playlist:";
    private static final int MAX_FAILURES = 5;

    private final Function<String, String> recipes;
    private final Consumer<String> log;
    private String lastRequest;
    private String lastNote;
    private String current;
    private int failures;

    /** @param recipes gives the kept transition of a playlist item, or null */
    QueueTransitions(Function<String, String> recipes, Consumer<String> log) {
        this.recipes = recipes;
        this.log = log;
    }

    /**
     * Returns the new metadata by position in the list, empty when the queue must stay as it is. The same
     * change is asked for only once, so a player that drops it is not asked forever.
     *
     * @param tracks the current track, which can no longer be changed, followed by the next ones
     */
    synchronized Map<Integer, Map<Object, Object>> plan(String contextUri, Map<?, ?> contextMetadata,
            List<PlaybackLog.Track> tracks) {
        if (failures >= MAX_FAILURES || contextUri == null || !contextUri.startsWith(PLAYLIST)
                || tracks.get(0).isPreview() || contextMetadata == null || !"true".equals(String.valueOf(contextMetadata.get(MIX)))) return Map.of();
        reportStart(tracks.get(0));
        Map<Integer, Map<Object, Object>> changes = new TreeMap<>();
        for (int i = 0; i + 1 < tracks.size(); i++) {
            PlaybackLog.Track first = tracks.get(i);
            PlaybackLog.Track second = tracks.get(i + 1);
            String wanted = keptFor(first, second);
            Object present = first.metadata() == null ? null : first.metadata().get(LocalMixGate.RECIPE);
            if (wanted == null) {
                // Ours from an earlier order of the queue; official transitions never name a local track.
                if (i > 0 && present != null && namesLocal(String.valueOf(present))) {
                    metadata(changes, i, first).remove(LocalMixGate.RECIPE);
                }
                continue;
            }
            if (i == 0) {
                if (!wanted.equals(present)) note("transition of the current track " + first.uid() + " came too late");
            } else {
                if (!wanted.equals(present)) metadata(changes, i, first).put(LocalMixGate.RECIPE, wanted);
                unmark(changes, i, first);
            }
            unmark(changes, i + 1, second);
        }
        if (changes.isEmpty()) return changes;
        StringBuilder request = new StringBuilder(contextUri).append(' ').append(tracks.get(0).uid());
        changes.forEach((index, metadata) -> request.append(' ').append(tracks.get(index).uid()).append('=')
                .append(metadata.get(LocalMixGate.RECIPE)));
        if (request.toString().equals(lastRequest)) return Map.of();
        lastRequest = request.toString();
        return changes;
    }

    /** Lets the next state try again, a limited number of times. */
    synchronized void failed() {
        failures++;
        lastRequest = null;
    }

    synchronized void succeeded() {
        failures = 0;
    }

    /** Shows whether a kept transition reached the player together with its track. */
    private void reportStart(PlaybackLog.Track track) {
        if (track.uid() == null || track.uid().equals(current)) return;
        current = track.uid();
        Map<?, ?> metadata = track.metadata() == null ? Map.of() : track.metadata();
        long fades = metadata.keySet().stream().filter(key -> String.valueOf(key).startsWith("audio.fade")).count();
        log.accept("playlist now plays " + track.uid() + " kept=" + (recipes.apply(track.uid()) != null)
                + " delivered=" + metadata.containsKey(LocalMixGate.RECIPE) + " fades=" + fades);
    }

    private String keptFor(PlaybackLog.Track first, PlaybackLog.Track second) {
        if (!LocalUris.isLocal(first.uri()) && !LocalUris.isLocal(second.uri())) return null;
        String recipe = recipes.apply(first.uid());
        if (recipe == null) return null;
        // With shuffle or a new order another track may follow.
        String content = decode(recipe);
        if (content.contains(first.uri()) && content.contains(second.uri())) return recipe;
        note("kept transition of " + first.uid() + " is for another pair");
        return null;
    }

    private static void unmark(Map<Integer, Map<Object, Object>> changes, int index, PlaybackLog.Track track) {
        if (!LocalUris.isLocal(track.uri()) || track.metadata() == null || !track.metadata().containsKey(MARK)) return;
        metadata(changes, index, track).keySet().removeIf(key -> String.valueOf(key).startsWith(MARK));
    }

    private static Map<Object, Object> metadata(Map<Integer, Map<Object, Object>> changes, int index,
            PlaybackLog.Track track) {
        return changes.computeIfAbsent(index, missing ->
                track.metadata() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(track.metadata()));
    }

    private static boolean namesLocal(String recipe) {
        return LocalUris.mentionedIn(decode(recipe).getBytes(StandardCharsets.ISO_8859_1));
    }

    private static String decode(String recipe) {
        try {
            byte[] message = Base64.getDecoder().decode(recipe.replace('-', '+').replace('_', '/'));
            return new String(message, StandardCharsets.ISO_8859_1);
        } catch (IllegalArgumentException unreadable) {
            return "";
        }
    }

    private void note(String line) {
        if (line.equals(lastNote)) return;
        lastNote = line;
        log.accept(line);
    }
}
