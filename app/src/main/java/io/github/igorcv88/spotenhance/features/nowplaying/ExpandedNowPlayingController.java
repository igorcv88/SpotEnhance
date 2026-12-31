package io.github.igorcv88.spotenhance.features.nowplaying;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.bootstrap.PageLifecycle;
import io.github.igorcv88.spotenhance.host.DecorationSpec;
import io.github.igorcv88.spotenhance.host.SurfaceDecorator;
import io.github.igorcv88.spotenhance.host.MediaSurfacePolicy;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;
import io.github.igorcv88.spotenhance.motion.VisualTransitionController;

public final class ExpandedNowPlayingController implements PageLifecycle.Listener {
    public static final String TARGET = "com.spotify.nowplaying.musicinstallation.NowPlayingActivity";
    /** Chrome that floats over scrolling or gradient content: sticky header, controls, footer. */
    static final List<DecorationSpec> CHROME = Arrays.asList(
            new DecorationSpec("nowplaying", Arrays.asList("revised_template_sticky_header"),
                    0f, DecorationSpec.Region.TOP, false),
            new DecorationSpec("nowplaying", Arrays.asList("playback_controls_container"),
                    36f, DecorationSpec.Region.BOTTOM, false),
            new DecorationSpec("nowplaying", Arrays.asList("revised_template_overlay_footer"),
                    24f, DecorationSpec.Region.BOTTOM, false));
    private final Map<Activity, Session> sessions = new IdentityHashMap<>();
    private final ConfigSnapshot config;
    private final boolean immersion;

    public ExpandedNowPlayingController(ConfigSnapshot config, boolean immersion) {
        this.config = config;
        this.immersion = immersion;
    }

    @Override public void onActivityResumed(Activity activity) {
        if (!TARGET.equals(activity.getClass().getName()) || sessions.containsKey(activity)) return;
        Session session = new Session(activity.getWindow().getDecorView());
        sessions.put(activity, session);
        session.root.getViewTreeObserver().addOnPreDrawListener(session);
        session.root.getViewTreeObserver().addOnGlobalLayoutListener(session);
    }

    @Override public void onActivityPaused(Activity activity) {
        Session session = sessions.remove(activity);
        if (session != null) session.close();
    }

    @Override public void onActivityDestroyed(Activity activity) { onActivityPaused(activity); }

    private static ImageView image(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof ImageView cover) return cover;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageView found = image(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private final class Session implements ViewTreeObserver.OnPreDrawListener,
            ViewTreeObserver.OnGlobalLayoutListener {
        final View root;
        final NowPlayingImmersionController bars = new NowPlayingImmersionController();
        final ReadOnlyTrackObserver observer = new ReadOnlyTrackObserver();
        final VisualTransitionController transition = new VisualTransitionController();
        final SurfaceDecorator chrome;
        View background;
        View container;
        boolean dirty = true;
        boolean video;

        Session(View root) {
            this.root = root;
            this.chrome = new SurfaceDecorator(root, new FeatureHealth());
        }

        @Override public void onGlobalLayout() { dirty = true; }

        private void scan() {
            dirty = false;
            video = MediaSurfacePolicy.classifySubtree(root, null)
                    == MediaSurfacePolicy.Mode.ACTIVE_VIDEO_SURFACE;
            if (immersion) {
                if (video) bars.restore();
                else bars.enter(root);
                return;
            }
            if (video) chrome.release();
            else chrome.sync(CHROME, config);
            View peek = ViewTreeAdapter.findFirstByClassName(root,
                    "com.spotify.nowplaying.scroll.view.PeekScrollView");
            container = ViewTreeAdapter.findFirstByEntryNames(peek == null ? root : peek,
                    Collections.singleton("cover_art_container"));
            View target = video ? null : ViewTreeAdapter.findFirstByClassName(root,
                    "com.spotify.nowplaying.uiusecases.overlay.OverlayHidingGradientBackgroundView");
            if (target != background) {
                if (background != null) background.getOverlay().remove(transition.overlay());
                background = target;
                if (target != null) target.getOverlay().add(transition.overlay());
            }
            if (target != null) transition.overlay().setBounds(0, 0, target.getWidth(), target.getHeight());
        }

        @Override public boolean onPreDraw() {
            try {
                if (dirty) scan();
                if (!immersion) {
                    transition.apply(background == null ? null : observer.read(image(container)),
                            video, ValueAnimator.areAnimatorsEnabled(), config.transitionDurationMs);
                }
            } catch (Throwable failure) {
                android.util.Log.w("SpotEnhance", "Now Playing fallback " + failure.getClass().getSimpleName());
                close();
            }
            return true;
        }

        void close() {
            ViewTreeObserver tree = root.getViewTreeObserver();
            if (tree.isAlive()) {
                tree.removeOnPreDrawListener(this);
                tree.removeOnGlobalLayoutListener(this);
            }
            chrome.release();
            transition.apply(null, false, false, 0);
            if (background != null) background.getOverlay().remove(transition.overlay());
            bars.restore();
        }
    }
}
