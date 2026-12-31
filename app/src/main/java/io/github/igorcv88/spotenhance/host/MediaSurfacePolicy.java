package io.github.igorcv88.spotenhance.host;

import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import java.util.Set;

/**
 * Classifies whether a UI region contains an active external media surface ({@link SurfaceView},
 * {@link TextureView}, or Spotify's {@code VideoSurfaceView}).
 *
 * <p>Hardware video planes composited outside the View RenderNode tree cannot be sampled via local
 * {@code RenderNode} recording without forbidden readback/SurfaceFlinger hooks. When an external
 * video surface is visible inside a target region, SpotEnhance preserves the native backdrop/card
 * instead of rendering an empty or fabricated region.</p>
 */
public final class MediaSurfacePolicy {

    public enum Mode {
        SAMPLEABLE_CONTENT,
        ACTIVE_VIDEO_SURFACE
    }

    private static final String SPOTIFY_VIDEO_VIEW = "com.spotify.betamax.player.VideoSurfaceView";

    private MediaSurfacePolicy() {}

    public static Mode classifySubtree(View root, Set<View> excludedHosts) {
        if (root == null || root.getVisibility() != View.VISIBLE) {
            return Mode.SAMPLEABLE_CONTENT;
        }
        if (excludedHosts != null && excludedHosts.contains(root)) {
            return Mode.SAMPLEABLE_CONTENT;
        }
        if (isActiveExternalMediaView(root)) {
            return Mode.ACTIVE_VIDEO_SURFACE;
        }
        if (root instanceof ViewGroup vg) {
            int count = vg.getChildCount();
            for (int i = 0; i < count; i++) {
                if (classifySubtree(vg.getChildAt(i), excludedHosts) == Mode.ACTIVE_VIDEO_SURFACE) {
                    return Mode.ACTIVE_VIDEO_SURFACE;
                }
            }
        }
        return Mode.SAMPLEABLE_CONTENT;
    }

    private static boolean isActiveExternalMediaView(View v) {
        if (v.getVisibility() != View.VISIBLE) {
            return false;
        }
        if (v.getWidth() <= 0 || v.getHeight() <= 0) {
            return false;
        }
        if (v instanceof SurfaceView || v instanceof TextureView) {
            return true;
        }
        String cls = v.getClass().getName();
        return SPOTIFY_VIDEO_VIEW.equals(cls);
    }
}
