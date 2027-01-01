package io.github.igorcv88.spotenhance.features.mix;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Lets the Mix editor open for pairs with a local track, and keeps their transitions on the phone instead
 * of in the official playlist. A catalog item only changes when such a transition starts from it.
 */
final class LocalMixGate {
    static final String SAVE_SIGNAL = "set-transition";
    static final String RECIPE = "automix.auto_transition_recipe";
    private static final String MARK = "not-mixable";
    private static final int SAVED_RECIPE = 1;

    enum Save { PASS_ON, KEPT, FAILED }

    private final Consumer<String> log;
    private final LocalRecipes recipes;
    private final Set<String> localItems = new HashSet<>();
    private final Set<String> logged = new HashSet<>();

    LocalMixGate(Consumer<String> log, LocalRecipes recipes) {
        this.log = log;
        this.recipes = recipes;
    }

    /** Returns the metadata to use instead, or null to leave the item as it is. */
    synchronized Map<Object, Object> unlock(String itemId, String uri, Map<?, ?> metadata) {
        boolean local = LocalUris.isLocal(uri);
        if (local && itemId != null) localItems.add(itemId);
        if (metadata == null) return null;
        if (local && logged.add(uri)) log.accept("local item " + uri + " " + describe(metadata));
        String recipe = recipes.get(itemId);
        boolean marked = local && metadata.containsKey(MARK);
        if (!marked && recipe == null) return null;
        Map<Object, Object> changed = new LinkedHashMap<>(metadata);
        if (marked) changed.keySet().removeIf(key -> String.valueOf(key).startsWith(MARK));
        if (recipe != null) changed.put(RECIPE, recipe);
        return changed;
    }

    /**
     * Saving writes to the official playlist, which is not allowed for local tracks.
     *
     * @param payload the message with the transition, or null when it is being removed
     */
    synchronized Save save(String signal, String itemId, byte[] payload) {
        if (!SAVE_SIGNAL.equals(signal)) return Save.PASS_ON;
        boolean local = itemId != null && localItems.contains(itemId)
                || payload != null && LocalUris.mentionedIn(payload)
                || payload == null && recipes.get(itemId) != null;
        try {
            String recipe = local && payload != null ? WireFormat.text(payload, SAVED_RECIPE) : null;
            if (recipe != null && !recipe.isEmpty()) {
                if (itemId == null) throw new IOException("no item id");
                recipes.put(itemId, recipe);
                log.accept("transition kept on the phone for item " + itemId);
            } else {
                // Also when a catalog pair replaces an older pair with a local track.
                recipes.remove(itemId);
                log.accept(local ? "no transition kept for item " + itemId : "save passed on: no local track found");
            }
        } catch (IOException | IllegalArgumentException failure) {
            log.accept("transition not kept: " + failure);
            return local ? Save.FAILED : Save.PASS_ON;
        }
        return local ? Save.KEPT : Save.PASS_ON;
    }

    /** True when the transition of this item is ours, so it will never show up in the official playlist. */
    synchronized boolean keeps(String itemId) {
        return recipes.get(itemId) != null;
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
