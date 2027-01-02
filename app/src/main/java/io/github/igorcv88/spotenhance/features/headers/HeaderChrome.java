package io.github.igorcv88.spotenhance.features.headers;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.igorcv88.spotenhance.host.DecorationSpec;

/**
 * Top chrome of Home, Search, playlist, album and artist pages, identified in the
 * {@code 9.1.94.1929} resources: {@code funkis_home}, {@code browse_content_state},
 * {@code header_layout} and {@code playlist_all_songs_page}. Screens the host draws with Compose
 * expose no views to decorate and stay native.
 */
public final class HeaderChrome {
    public static final String SURFACE = "header";

    public static final List<DecorationSpec> SPECS = Collections.unmodifiableList(Arrays.asList(
            bar(Arrays.asList("browse_app_bar", "app_bar", "app_bar_layout",
                    "library_app_bar", "your_library_app_bar", "home_app_bar"), false, 200f, false),
            bar(Arrays.asList("toolbar_wrapper", "library_toolbar", "your_library_toolbar",
                    "your_library_header", "library_header", "header_container", "sticky_header_container"),
                    false, 140f, false),
            bar(Arrays.asList("toolbar"), false, 120f, true),
            bar(Arrays.asList("search_field_root"), true, 120f, false),
            // The round plate behind the back button of playlist, album and artist pages.
            new DecorationSpec(SURFACE, Arrays.asList("back_button_bg"), 24f,
                    DecorationSpec.Region.TOP, false, 64f, false)));

    private HeaderChrome() {}

    private static DecorationSpec bar(List<String> names, boolean requiresBackground,
            float maxHeightDp, boolean onlyWhenCollapsed) {
        return new DecorationSpec(SURFACE, names, 0f, DecorationSpec.Region.TOP,
                requiresBackground, maxHeightDp, onlyWhenCollapsed);
    }
}
