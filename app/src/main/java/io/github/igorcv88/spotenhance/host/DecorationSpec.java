package io.github.igorcv88.spotenhance.host;

import java.util.List;

/**
 * One family of host chrome to render as glass.
 *
 * @param surface kill-switch and health key
 * @param entryNames host resource entry names that identify the chrome
 * @param cornerRadiusDp lens corner radius
 * @param region which shared backdrop the lens samples; top and bottom chrome never share one
 * @param requiresNativeBackground only replace chrome the host already paints
 * @param maxHeightDp views taller than this are content headers, not bars; {@code 0} for no limit
 * @param onlyWhenCollapsed inside a collapsing app bar, wait until the artwork header is gone
 */
public record DecorationSpec(
        String surface,
        List<String> entryNames,
        float cornerRadiusDp,
        Region region,
        boolean requiresNativeBackground,
        float maxHeightDp,
        boolean onlyWhenCollapsed) {

    public enum Region { TOP, BOTTOM }

    public DecorationSpec(String surface, List<String> entryNames, float cornerRadiusDp,
            Region region, boolean requiresNativeBackground) {
        this(surface, entryNames, cornerRadiusDp, region, requiresNativeBackground, 0f, false);
    }
}
