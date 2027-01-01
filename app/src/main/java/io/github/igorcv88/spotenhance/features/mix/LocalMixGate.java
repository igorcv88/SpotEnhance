package io.github.igorcv88.spotenhance.features.mix;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Lets the Mix editor open for pairs with a local track, and keeps their transitions out of the
 * official playlist. Catalog items are never changed.
 */
final class LocalMixGate {
    static final String SAVE_SIGNAL = "set-transition";
    private static final String MARK = "not-mixable";

    private final Consumer<String> log;
    private final Set<String> localItems = new HashSet<>();
    private final Set<String> logged = new HashSet<>();

    LocalMixGate(Consumer<String> log) {
        this.log = log;
    }

    /** Returns the metadata to use instead, or null to leave the item as it is. */
    synchronized Map<Object, Object> unlock(String itemId, String uri, Map<?, ?> metadata) {
        if (!LocalUris.isLocal(uri)) return null;
        if (itemId != null) localItems.add(itemId);
        if (metadata == null) return null;
        if (logged.add(uri)) log.accept("local item " + uri + " " + describe(metadata));
        if (!metadata.containsKey(MARK)) return null;
        Map<Object, Object> unlocked = new LinkedHashMap<>(metadata);
        unlocked.keySet().removeIf(key -> String.valueOf(key).startsWith(MARK));
        return unlocked;
    }

    /** Saving writes to the official playlist, which is not allowed for local tracks. */
    synchronized boolean blocksSave(String signal, String itemId, byte[] payload) {
        if (!SAVE_SIGNAL.equals(signal)) return false;
        boolean local = itemId != null && localItems.contains(itemId)
                || payload != null && LocalUris.mentionedIn(payload);
        log.accept(local ? "save blocked: pair has a local track" : "save passed on: no local track found");
        return local;
    }

    private static String describe(Map<?, ?> metadata) {
        Map<String, String> shown = new TreeMap<>();
        metadata.forEach((key, value) -> {
            String name = String.valueOf(key);
            shown.put(name, name.contains("mix") ? String.valueOf(value) : "(set)");
        });
        return shown.toString();
    }
}
