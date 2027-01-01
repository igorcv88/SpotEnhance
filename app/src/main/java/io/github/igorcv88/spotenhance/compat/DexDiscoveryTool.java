package io.github.igorcv88.spotenhance.compat;

import java.util.Collection;

/**
 * Offline/on-demand discovery contract: never executes per-frame scans, and fails closed
 * whenever a target query returns zero or multiple ambiguous candidates.
 */
public final class DexDiscoveryTool {
    private DexDiscoveryTool() {}

    public static <T> T selectUnique(String role, Collection<T> candidates) {
        int count = candidates == null ? 0 : candidates.size();
        if (count != 1) {
            throw new IllegalStateException(
                    "Fail-closed discovery for role '" + role + "': expected 1 candidate, got " + count);
        }
        T single = candidates.iterator().next();
        if (single == null) {
            throw new IllegalStateException("Fail-closed discovery for role '" + role + "': null candidate");
        }
        return single;
    }
}
