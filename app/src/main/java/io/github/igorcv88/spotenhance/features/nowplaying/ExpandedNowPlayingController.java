package io.github.igorcv88.spotenhance.features.nowplaying;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.bootstrap.PageLifecycle;
import io.github.igorcv88.spotenhance.features.mix.MixSignal;
import io.github.igorcv88.spotenhance.host.MediaSurfacePolicy;
import io.github.igorcv88.spotenhance.host.OriginalStateStore;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;

/**
 * Full player with the cover from edge to edge over a soft blur of its colours. The host's own covers stay in
 * place for swiping and accessibility, but are not drawn. While Spotify mixes two tracks, its own animation is
 * replaced by a slow blend of the covers.
 */
public final class ExpandedNowPlayingController implements PageLifecycle.Listener {
    public static final String TARGET = "com.spotify.nowplaying.musicinstallation.NowPlayingActivity";
    /** Rows of controls that share one capsule of glass. */
    private static final List<Set<String>> ROWS = List.of(Collections.singleton("playback_controls_container"),
            Collections.singleton("revised_template_overlay_footer"));
    /** The buttons at its ends get a round plate each. */
    private static final Set<String> HEADER = Collections.singleton("player_overlay_header");
    private static final float MAX_BUTTON_DP = 72f;
    private static final Set<String> TITLE = new LinkedHashSet<>(Arrays.asList("track_info", "track_info_view"));
    private static final Set<String> PAGE = Collections.singleton("overlay_controls_layout");
    private static final Set<String> CAROUSEL = Collections.singleton("track_carousel");
    /** Spotify shows this view exactly while it mixes. */
    private static final Set<String> MIXING = Collections.singleton("mixing_gradient_view");
    private static final Set<String> MIX_ANIMATION = Collections.singleton("mixing_transition_view");
    static final int MIX_BLEND_MS = 5000;
    private static final int LATE_BLEND_MS = 1400;
    /** The carousel can turn its page a little after the mix. */
    private static final long SETTLE_MS = 1500;
    /** Covers are briefly missing while the host loads or rebuilds the carousel. */
    static final long HOLD_MS = 800;

    private final Map<Activity, Session> sessions = new IdentityHashMap<>();
    private final ConfigSnapshot config;
    private final boolean immersion;

    public ExpandedNowPlayingController(ConfigSnapshot config, boolean immersion) {
        this.config = config;
        this.immersion = immersion;
    }

    @Override
    public void onActivityResumed(Activity activity) {
        if (!TARGET.equals(activity.getClass().getName()) || sessions.containsKey(activity)) return;
        Session session = new Session(activity.getWindow().getDecorView());
        sessions.put(activity, session);
        session.root.getViewTreeObserver().addOnPreDrawListener(session);
        session.root.getViewTreeObserver().addOnGlobalLayoutListener(session);
    }

    @Override
    public void onActivityPaused(Activity activity) {
        Session session = sessions.remove(activity);
        if (session != null) session.close();
    }

    @Override
    public void onActivityDestroyed(Activity activity) {
        onActivityPaused(activity);
    }

    private final class Session implements ViewTreeObserver.OnPreDrawListener,
            ViewTreeObserver.OnGlobalLayoutListener {
        final View root;
        final NowPlayingImmersionController bars = new NowPlayingImmersionController();
        final Map<View, GlassPlate> plates = new LinkedHashMap<>();
        final OriginalStateStore store = new OriginalStateStore();
        final PlayerBackdrop backdrop;
        final ArtworkReader reader;
        /** Host views we do not draw; their own alpha is never touched. */
        final Set<View> hidden = Collections.newSetFromMap(new WeakHashMap<>());
        View page;
        View carousel;
        View mixing;
        View mixAnimation;
        View title;
        String noted;
        boolean dirty = true;
        boolean video;
        boolean mixed;
        long mixEndedAt = -SETTLE_MS;
        /** The cover the mix started from; the carousel may keep showing it after we left it. */
        PlayerArtwork leaving;
        /** The next cover before the mix; our own mixes replace the queue while they play. */
        PlayerArtwork upcoming;
        long missingSince = -1;

        Session(View root) {
            this.root = root;
            this.backdrop = new PlayerBackdrop(root.getResources().getDisplayMetrics().density);
            this.reader = new ArtworkReader(root::invalidate);
        }

        @Override
        public void onGlobalLayout() {
            dirty = true;
        }

        private void scan() {
            dirty = false;
            page = ViewTreeAdapter.findFirstByEntryNames(root, PAGE);
            carousel = page == null ? null : ViewTreeAdapter.findFirstByEntryNames(page, CAROUSEL);
            mixing = page == null ? null : ViewTreeAdapter.findFirstByEntryNames(page, MIXING);
            mixAnimation = page == null ? null : ViewTreeAdapter.findFirstByEntryNames(page, MIX_ANIMATION);
            video = MediaSurfacePolicy.classifySubtree(immersion || carousel == null ? root : carousel, null)
                    == MediaSurfacePolicy.Mode.ACTIVE_VIDEO_SURFACE;
            if (immersion) {
                if (video) bars.restore();
                else bars.enter(root);
                return;
            }
            title = page == null ? null : ViewTreeAdapter.findFirstByEntryNames(page, TITLE);
            findPlates();
        }

        private void findPlates() {
            Map<View, GlassPlate> found = new LinkedHashMap<>();
            if (page != null && config.isSurfaceEnabled("nowplaying")) {
                for (Set<String> row : ROWS) plate(ViewTreeAdapter.findFirstByEntryNames(page, row), false, found);
                if (ViewTreeAdapter.findFirstByEntryNames(page, HEADER) instanceof ViewGroup header) {
                    float max = MAX_BUTTON_DP * root.getResources().getDisplayMetrics().density;
                    for (int i = 0; i < header.getChildCount(); i++) {
                        View child = header.getChildAt(i);
                        if (child.getVisibility() == View.VISIBLE && child.getWidth() > 0 && child.getWidth() <= max) {
                            plate(child, true, found);
                        }
                    }
                }
            }
            for (View gone : plates.keySet()) if (!found.containsKey(gone)) store.restore(gone);
            plates.clear();
            plates.putAll(found);
        }

        private void plate(View view, boolean round, Map<View, GlassPlate> found) {
            if (view == null) return;
            GlassPlate known = plates.get(view);
            found.put(view, known != null ? known : new GlassPlate(view, round));
        }

        /** One line whenever the player changes its look, so that a log explains what was on screen. */
        private void note(String what) {
            if (what.equals(noted)) return;
            noted = what;
            ModuleLog.info("Player: " + what);
        }

        @Override
        public boolean onPreDraw() {
            try {
                if (dirty) scan();
                if (!immersion) update();
            } catch (Throwable failure) {
                ModuleLog.error("Full player stays native", failure);
                close();
            }
            return true;
        }

        private void update() {
            if (page == null || carousel == null || video) {
                showNative(video ? "video" : "page not found");
                return;
            }
            PlayerCovers covers = PlayerCovers.find(carousel, root.getWidth());
            PlayerArtwork current = reader.read(covers.current());
            PlayerArtwork next = reader.read(covers.next());
            boolean animate = ValueAnimator.areAnimatorsEnabled();
            if (MixSignal.isAnnounced()) {
                if (upcoming != null) next = upcoming;
            } else {
                upcoming = next;
            }
            followMix(mixing != null && mixing.getVisibility() == View.VISIBLE || MixSignal.isHeard(), next, animate);
            if (current != null && !current.looksLike(backdrop.target()) && !isLeaving(current)) {
                int duration = !animate ? 0 : mixed ? LATE_BLEND_MS : config.transitionDurationMs;
                backdrop.show(current, duration, mixed);
            } else if (current != null && current.original() && backdrop.target() != null
                    && !backdrop.target().original() && current.looksLike(backdrop.target())) {
                backdrop.sharpen(current);
            }
            if (backdrop.target() == null || isMissing(ArtworkReader.bitmapOf(covers.current()) == null && !mixed)) {
                showNative(covers.current() == null ? "no cover among " + covers.all().size()
                        : "cover not readable: " + describe(covers.current()));
                return;
            }
            if (title != null) {
                float top = ViewTreeAdapter.computeWindowRect(title).top - ViewTreeAdapter.computeWindowRect(page).top;
                backdrop.labelAt(top > 0 ? top - 24 * root.getResources().getDisplayMetrics().density : 0);
            }
            note(mixed ? "mixing" : "artwork");
            store.decorate(page, backdrop);
            plates.forEach(store::decorate);
            covers.all().forEach(this::hide);
            hide(mixing);
            hide(mixAnimation);
        }

        private boolean isMissing(boolean now) {
            if (!now) {
                missingSince = -1;
                return false;
            }
            long time = SystemClock.uptimeMillis();
            if (missingSince < 0) {
                missingSince = time;
                root.postInvalidateDelayed(HOLD_MS);
            }
            return time - missingSince >= HOLD_MS;
        }

        private void followMix(boolean now, PlayerArtwork next, boolean animate) {
            if (now && !mixed) leaving = backdrop.target();
            if (!now && mixed) mixEndedAt = SystemClock.uptimeMillis();
            mixed = now;
            backdrop.mixing(now, animate);
            if (now && next != null && backdrop.target() == leaving && !next.looksLike(leaving)) {
                backdrop.show(next, animate ? MIX_BLEND_MS : 0, true);
            }
        }

        private boolean isLeaving(PlayerArtwork current) {
            if (leaving == null) return false;
            if (!mixed && SystemClock.uptimeMillis() - mixEndedAt >= SETTLE_MS) {
                leaving = null;
                return false;
            }
            return current.looksLike(leaving);
        }

        private void hide(View view) {
            if (view == null) return;
            if (view.getTransitionAlpha() != 0) view.setTransitionAlpha(0);
            hidden.add(view);
        }

        private String describe(ImageView cover) {
            return cover.getDrawable() == null ? "empty" : cover.getDrawable().getClass().getName();
        }

        private void showNative(String reason) {
            note("native, " + reason);
            for (View view : hidden) view.setTransitionAlpha(1);
            hidden.clear();
            store.restoreAll();
        }

        void close() {
            ViewTreeObserver tree = root.getViewTreeObserver();
            if (tree.isAlive()) {
                tree.removeOnPreDrawListener(this);
                tree.removeOnGlobalLayoutListener(this);
            }
            backdrop.stop();
            showNative("closed");
            bars.restore();
        }
    }
}
