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
 */
public record DecorationSpec(
        String surface,
        List<String> entryNames,
        float cornerRadiusDp,
        Region region,
        boolean requiresNativeBackground) {

    public enum Region { TOP, BOTTOM }
}
