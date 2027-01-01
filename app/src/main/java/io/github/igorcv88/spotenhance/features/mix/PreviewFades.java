package io.github.igorcv88.spotenhance.features.mix;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Keeps what the player made of a transition in the last preview: the final fade and effect values with their
 * places in both tracks. They are stored with the transition, so that normal playback can use them as they are.
 */
final class PreviewFades {
    private static final String AUDIO = "audio.";
    private static final String OUT = ".out";
    private static final String IN = ".in";
    private static final int MAX_PAIRS = 20;

    private final LocalRecipes store;
    private final Consumer<String> log;
    /** Last seen values by track URI, separately for the track that ends and the one that begins. */
    private final Map<String, Map<String, String>> endings = recent();
    private final Map<String, Map<String, String>> beginnings = recent();

    PreviewFades(LocalRecipes store, Consumer<String> log) {
        this.store = store;
        this.log = log;
    }

    /** @param tracks the current track of a preview and the next ones */
    synchronized void onPreview(List<PlaybackLog.Track> tracks) {
        for (PlaybackLog.Track track : tracks) {
            if (!track.isPreview() || track.metadata() == null) continue;
            Map<String, String> audio = new TreeMap<>();
            track.metadata().forEach((key, value) -> {
                if (String.valueOf(key).startsWith(AUDIO)) audio.put(String.valueOf(key), String.valueOf(value));
            });
            if (audio.containsKey("audio.fade_out_duration")) endings.put(track.uri(), audio);
            if (audio.containsKey("audio.fade_in_duration")) beginnings.put(track.uri(), audio);
        }
    }

    /** Stores the values of the last preview with a transition that was just kept. */
    synchronized void keep(String itemId, String firstUri, String secondUri) {
        Map<String, String> out = endings.get(firstUri);
        Map<String, String> in = beginnings.get(secondUri);
        try {
            // Values of an older version of this transition must not stay behind.
            store.remove(itemId + OUT);
            store.remove(itemId + IN);
            if (out == null || in == null) {
                log.accept("no preview values for " + itemId + ": ending=" + (out != null) + " beginning=" + (in != null));
                return;
            }
            store.put(itemId + OUT, encode(out));
            store.put(itemId + IN, encode(in));
            log.accept("preview values kept for " + itemId + ": ending=" + out.size() + " beginning=" + in.size());
        } catch (IOException failure) {
            log.accept("preview values not kept: " + failure);
        }
    }

    Map<String, String> ending(String itemId) {
        return decode(store.get(itemId + OUT));
    }

    Map<String, String> beginning(String itemId) {
        return decode(store.get(itemId + IN));
    }

    /** One line per value; neither names nor JSON values of the player contain tabs or line breaks. */
    private static String encode(Map<String, String> values) {
        StringBuilder text = new StringBuilder();
        values.forEach((key, value) -> text.append(key).append('\t').append(value).append('\n'));
        return text.toString();
    }

    private static Map<String, String> decode(String text) {
        Map<String, String> values = new TreeMap<>();
        if (text == null) return values;
        for (String line : text.split("\n")) {
            int split = line.indexOf('\t');
            if (split > 0) values.put(line.substring(0, split), line.substring(split + 1));
        }
        return values;
    }

    private static Map<String, Map<String, String>> recent() {
        return new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Map<String, String>> eldest) {
                return size() > MAX_PAIRS;
            }
        };
    }
}
