package io.github.igorcv88.spotenhance.features.mix;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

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
    private final PreviewFades fades;
    private final Set<String> localItems = new HashSet<>();
    private final Set<String> logged = new HashSet<>();

    LocalMixGate(Consumer<String> log, LocalRecipes recipes, PreviewFades fades) {
        this.log = log;
        this.recipes = recipes;
        this.fades = fades;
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
                // Before the transition, which is what makes the player ask for them.
                String[] pair = LocalTransition.tracksOf(recipe);
                fades.keep(itemId, pair[0], pair[1]);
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

    /**
     * The playlist does not let local items start a transition, which locks the save button. Their
     * transitions never reach the playlist, so its permission is not needed.
     *
     * @return the permissions to use instead, or null to leave them as they are
     */
    synchronized List<Object> permitSaving(String uri, List<?> permissions, Function<Object, String> name,
            Supplier<Object> permission) {
        if (!LocalUris.isLocal(uri) || permissions == null) return null;
        for (Object present : permissions) if (SAVE_SIGNAL.equals(name.apply(present))) return null;
        List<Object> extended = new ArrayList<>(permissions);
        extended.add(permission.get());
        return extended;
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
