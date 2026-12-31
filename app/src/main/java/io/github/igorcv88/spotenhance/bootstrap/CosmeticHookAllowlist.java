package io.github.igorcv88.spotenhance.bootstrap;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Hard compile/runtime guardrail prohibiting non-aesthetic hooks.
 *
 * <p>Blocks authentication, entitlement, HTTP/network, DRM, integrity, audio/decoder,
 * Esperanto/Cosmos RPC, and any non-read-only access to player models.</p>
 */
public final class CosmeticHookAllowlist {
    private static final List<String> FORBIDDEN_TOKENS = Collections.unmodifiableList(Arrays.asList(
            "auth", "login", "oauth", "token", "credential", "account",
            "entitlement", "productstate", "subscription", "billing",
            "adsmode", "adbreak", "adfeedback",
            "drm", "widevine", "mediadrm", "cipher", "crypto",
            "okhttp", "retrofit", "http", "socket", "network", "spclient",
            "cosmos", "esperanto", "automix", "playlistmixing",
            "exoplayer", "audiotrack", "decoder", "rootchecker", "integrity"
    ));

    private static final Set<String> ALLOWED_UI_PREFIXES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "android.app.Application",
            "android.app.Activity",
            "android.app.Dialog",
            "android.view.View",
            "android.widget.ImageView",
            "com.spotify.music.SpotifyMainActivity",
            "com.spotify.music.MainActivity",
            "com.spotify.mainlayout.ui.view.",
            "com.spotify.nowplaying.musicinstallation.NowPlayingActivity",
            "com.spotify.nowplaying.scroll.view.",
            "com.spotify.nowplaying.uiusecases.",
            "com.spotify.nowplayingbar.",
            "com.spotify.nowplayingmini.",
            "com.spotify.encoreconsumermobile.elements.artwork.ArtworkView",
            "com.spotify.creativeworkplatform.encore.elements.ArtworkView"
    )));

    private static final Set<String> READ_ONLY_OBSERVE_CLASSES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "com.spotify.betamax.player.VideoSurfaceView",
            "com.spotify.player.model.AutoValue_PlayerState$Builder",
            "com.spotify.player.model.PlayerState",
            "com.spotify.player.model.ContextTrack"
    )));

    private CosmeticHookAllowlist() {}

    public static boolean isAllowedTarget(String role, String targetClassName, boolean readOnlyObserver) {
        if (role == null || role.isEmpty() || targetClassName == null || targetClassName.isEmpty()) {
            return false;
        }
        String lowRole = role.toLowerCase(Locale.ROOT);
        String lowClass = targetClassName.toLowerCase(Locale.ROOT);
        for (String token : FORBIDDEN_TOKENS) {
            if (lowRole.contains(token) || lowClass.contains(token)) {
                return false;
            }
        }
        if (READ_ONLY_OBSERVE_CLASSES.contains(targetClassName)) {
            return readOnlyObserver;
        }
        for (String prefix : ALLOWED_UI_PREFIXES) {
            if (targetClassName.equals(prefix) || (prefix.endsWith(".") && targetClassName.startsWith(prefix))) {
                return true;
            }
        }
        return false;
    }
}
