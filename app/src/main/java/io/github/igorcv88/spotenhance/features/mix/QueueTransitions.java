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
 * Decides which tracks of the playing playlist need a transition that is kept on the phone. Spotify plays a transition when
 * the first track of the pair carries it, and skips tracks that are marked as not mixable.
 */
final class QueueTransitions {
    private static final String MARK = "not-mixable";
    private static final String MIX = "mix";
    private static final String PLAYLIST = "spotify:playlist:";
    private static final int MAX_FAILURES = 5;

    private final Function<String, String> recipes;
    private final PreviewFades fades;
    private final Consumer<String> log;
    private String lastRequest;
    private String lastNote;
    private String current;
    private int failures;

    /** @param recipes gives the kept transition of a playlist item, or null */
    QueueTransitions(Function<String, String> recipes, PreviewFades fades, Consumer<String> log) {
        this.recipes = recipes;
        this.fades = fades;
        this.log = log;
    }

    /**
     * Returns the new metadata by position in the list, empty when the playlist must stay as it is. The same
     * change is asked for again only after it had arrived, so a player that drops it is not asked forever.
     *
     * @param tracks the whole playlist in its order; the first track follows the last one when it repeats
     */
    synchronized Map<Integer, Map<Object, Object>> plan(String contextUri, List<PlaybackLog.Track> tracks) {
        if (failures >= MAX_FAILURES) return Map.of();
        Map<Integer, Map<Object, Object>> changes = new TreeMap<>();
        int count = tracks.size();
        for (int i = 0; i < count && count > 1; i++) {
            int follower = (i + 1) % count;
            PlaybackLog.Track first = tracks.get(i);
            PlaybackLog.Track second = tracks.get(follower);
            String wanted = keptFor(first, second);
            Object present = first.metadata() == null ? null : first.metadata().get(LocalMixGate.RECIPE);
            if (wanted == null) {
                // Ours from an earlier order; official transitions never name a local track.
                if (present != null && namesLocal(String.valueOf(present))) {
                    metadata(changes, i, first).remove(LocalMixGate.RECIPE);
                }
                continue;
            }
            if (!wanted.equals(present)) {
                Map<String, String> ending = fades.ending(first.uid());
                metadata(changes, i, first).put(LocalMixGate.RECIPE, wanted);
                metadata(changes, i, first).putAll(ending);
                if (!ending.isEmpty()) metadata(changes, follower, second).putAll(fades.beginning(first.uid()));
            }
            unmark(changes, i, first);
            unmark(changes, follower, second);
        }
        if (changes.isEmpty()) {
            lastRequest = null;
            return changes;
        }
        StringBuilder request = new StringBuilder().append(contextUri);
        changes.forEach((index, metadata) -> request.append(' ').append(tracks.get(index).uid()).append('=')
                .append(metadata.get(LocalMixGate.RECIPE)));
        if (request.toString().equals(lastRequest)) return Map.of();
        lastRequest = request.toString();
        return changes;
    }

    /** True for a playlist with Mix switched on, outside the previews of the editor. */
    static boolean applies(String contextUri, Map<?, ?> contextMetadata, PlaybackLog.Track current) {
        return contextUri != null
                && (contextUri.startsWith(PLAYLIST) || contextUri.startsWith(PlayingContext.OWN)) && !current.isPreview()
                && contextMetadata != null && "true".equals(String.valueOf(contextMetadata.get(MIX)));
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
    synchronized void reportStart(PlaybackLog.Track track) {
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

    synchronized void note(String line) {
        if (line.equals(lastNote)) return;
        lastNote = line;
        log.accept(line);
    }
}
