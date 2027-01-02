package io.github.igorcv88.spotenhance.features.chrome;

import android.annotation.TargetApi;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.ImageView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;
import io.github.igorcv88.spotenhance.glass.BackdropCoordinator;
import io.github.igorcv88.spotenhance.glass.FrameScheduler;
import io.github.igorcv88.spotenhance.glass.GlassRenderer;
import io.github.igorcv88.spotenhance.glass.GlassSurface;
import io.github.igorcv88.spotenhance.host.MediaSurfacePolicy;
import io.github.igorcv88.spotenhance.host.OriginalStateStore;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;

/**
 * Cosmetic controller for Spotify's floating/docked mini-player bar
 * ({@code now_playing_bar_layout} / {@code MainLayoutContentContainerView}).
 *
 * <p>Applies a rounded refractive {@link GlassSurface} directly as the container background (zero
 * orphan overlay views), keeps one lens per chain of nested containers, handles
 * {@code GONE}/{@code VISIBLE} open/close transitions cleanly, falls back to the native card background whenever an embedded {@code VideoSurfaceView} is
 * visible, and restores 100% original state on disable or failure.</p>
 */
@TargetApi(33)
public final class MiniPlayerChromeController {
    public static final String SURFACE_NAME = "miniplayer";
    /** As round as the cover in the corner allows. */
    private static final float CORNER_RADIUS_DP = 24f;
    private static final float MIN_COVER_DP = 32f;
    private static final Set<String> COVER_IDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "cover_art",
            "cover_art_image",
            "cover_image",
            "album_art",
            "artwork",
            "now_playing_bar_cover_art",
            "image"
    )));
    private static final ViewOutlineProvider CIRCLE_OUTLINE = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            int width = view.getWidth();
            int height = view.getHeight();
            int size = Math.max(1, Math.min(width, height));
            int left = (width - size) / 2;
            int top = (height - size) / 2;
            outline.setOval(left, top, left + size, top + size);
        }
    };

    private static final class BoundMini {
        final GlassSurface surface;
        final FrameScheduler scheduler = new FrameScheduler();
        final List<View> clippedCovers = new ArrayList<>(2);
        float cornerRadiusPx;
        boolean videoFallbackActive;

        BoundMini(GlassSurface surface) {
            this.surface = surface;
        }
    }

    private final OriginalStateStore stateStore;
    private final BackdropCoordinator coordinator;
    private final GlassRenderer renderer;
    private final FeatureHealth health;
    private final FloatingLayout floating = new FloatingLayout();
    private final Map<View, BoundMini> boundMiniBars = new WeakHashMap<>();

    public MiniPlayerChromeController(
            OriginalStateStore stateStore,
            BackdropCoordinator coordinator,
            GlassRenderer renderer,
            FeatureHealth health) {
        this.stateStore = stateStore;
        this.coordinator = coordinator;
        this.renderer = renderer;
        this.health = health == null ? new FeatureHealth() : health;
    }

    public synchronized void bindMiniPlayer(View miniBar, ConfigSnapshot config) {
        if (miniBar == null || config == null || !config.isSurfaceEnabled(SURFACE_NAME)) {
            return;
        }
        View outer = boundAncestor(miniBar);
        if (outer != null) {
            refresh(outer, config);
            return;
        }
        for (View bound : new ArrayList<>(boundMiniBars.keySet())) {
            if (isAncestor(miniBar, bound)) release(bound);
        }
        stateStore.captureIfAbsent(miniBar);
        BoundMini entry = boundMiniBars.get(miniBar);
        float density = miniBar.getResources() != null
                ? miniBar.getResources().getDisplayMetrics().density
                : 3.0f;
        if (entry == null) {
            GlassSurface surface = new GlassSurface(SURFACE_NAME, coordinator, renderer);
            surface.attachHostView(miniBar);
            entry = new BoundMini(surface);
            entry.cornerRadiusPx = CORNER_RADIUS_DP * density;
            boundMiniBars.put(miniBar, entry);
            BoundMini captured = entry;
            entry.scheduler.attach(miniBar, captured.surface::markBackdropDirty);
            health.recordAttach(SURFACE_NAME);
        }
        refresh(miniBar, config);
    }

    public synchronized void onVisibilityChanged(View miniBar, ConfigSnapshot config) {
        if (miniBar == null) return;
        BoundMini entry = boundMiniBars.get(miniBar);
        if (entry == null) return;

        if (miniBar.getVisibility() != View.VISIBLE) {
            entry.scheduler.onHostStopped();
            coordinator.unregisterGlassHost(miniBar);
            coordinator.markDirty();
        } else {
            entry.scheduler.onHostResumed();
            refresh(miniBar, config);
        }
    }

    public synchronized void refresh(View miniBar, ConfigSnapshot config) {
        if (miniBar == null) return;
        BoundMini entry = boundMiniBars.get(miniBar);
        if (entry == null) return;

        if (config == null || !config.isSurfaceEnabled(SURFACE_NAME)) {
            coordinator.unregisterGlassHost(miniBar);
            restoreCovers(entry);
            stateStore.applyNativeBackground(miniBar);
            return;
        }
        if (miniBar.getVisibility() != View.VISIBLE) {
            coordinator.unregisterGlassHost(miniBar);
            return;
        }

        MediaSurfacePolicy.Mode mediaMode =
                MediaSurfacePolicy.classifySubtree(miniBar, Collections.emptySet());
        if (mediaMode == MediaSurfacePolicy.Mode.ACTIVE_VIDEO_SURFACE) {
            entry.videoFallbackActive = true;
            coordinator.unregisterGlassHost(miniBar);
            restoreCovers(entry);
            stateStore.applyNativeBackground(miniBar);
            health.recordFallback(SURFACE_NAME, "active_video_surface");
            return;
        }

        entry.videoFallbackActive = false;
        float density = miniBar.getResources() != null
                ? miniBar.getResources().getDisplayMetrics().density
                : 3.0f;
        boolean radiusChanged = entry.surface.cornerRadiusPx() != entry.cornerRadiusPx;
        entry.surface.updateConfig(config, density, entry.cornerRadiusPx, true);
        entry.surface.markBackdropDirty();

        coordinator.registerGlassHost(SURFACE_NAME, miniBar);
        if (miniBar.getBackground() != entry.surface) {
            stateStore.clipDecorated(miniBar, new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, Math.max(1, view.getWidth()),
                            Math.max(1, view.getHeight()), entry.cornerRadiusPx);
                }
            });
        } else if (radiusChanged) {
            miniBar.invalidateOutline();
        }
        stateStore.decorate(miniBar, entry.surface);
        clipCover(miniBar, entry, density);
    }

    private void clipCover(View miniBar, BoundMini entry, float density) {
        List<View> targets = findCoverTargets(miniBar, density);
        for (View prev : new ArrayList<>(entry.clippedCovers)) {
            if (!targets.contains(prev)) {
                stateStore.restore(prev);
                entry.clippedCovers.remove(prev);
            }
        }
        for (View target : targets) {
            if (!entry.clippedCovers.contains(target)) {
                stateStore.clipDecorated(target, CIRCLE_OUTLINE);
                entry.clippedCovers.add(target);
            } else {
                target.invalidateOutline();
            }
        }
    }

    private void restoreCovers(BoundMini entry) {
        for (View target : entry.clippedCovers) {
            stateStore.restore(target);
        }
        entry.clippedCovers.clear();
    }

    private static List<View> findCoverTargets(View miniBar, float density) {
        if (!(miniBar instanceof ViewGroup group)) return Collections.emptyList();
        View cover = ViewTreeAdapter.findFirstByEntryNames(miniBar, COVER_IDS);
        if (!(cover instanceof ImageView) || !isSquareCover(cover, density)) {
            cover = findLeadingSquareImage(group, miniBar, density);
        }
        if (cover == null) return Collections.emptyList();
        List<View> targets = new ArrayList<>(2);
        targets.add(cover);
        // Clip a tight square wrapper around the cover too so its corners do not peek behind the circle.
        if (cover.getParent() instanceof View wrapper && wrapper != miniBar
                && Math.abs(wrapper.getWidth() - cover.getWidth()) <= 4f * density
                && Math.abs(wrapper.getHeight() - cover.getHeight()) <= 4f * density
                && (wrapper.getBackground() != null || wrapper.getClipToOutline())) {
            targets.add(wrapper);
        }
        return targets;
    }

    private static boolean isSquareCover(View view, float density) {
        if (view.getVisibility() != View.VISIBLE) return false;
        int w = view.getWidth();
        int h = view.getHeight();
        float minPx = MIN_COVER_DP * density;
        return w >= minPx && h >= minPx && Math.abs(w - h) <= Math.max(w, h) * 0.25f;
    }

    private static View findLeadingSquareImage(ViewGroup group, View miniBar, float density) {
        android.graphics.Rect barRect = ViewTreeAdapter.computeWindowRect(miniBar);
        if (barRect.width() <= 0) return null;
        boolean rtl = miniBar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        return findLeadingSquareImageRecursive(group, barRect, rtl, density);
    }

    private static View findLeadingSquareImageRecursive(
            ViewGroup group, android.graphics.Rect barRect, boolean rtl, float density) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child instanceof ImageView && isSquareCover(child, density)) {
                android.graphics.Rect r = ViewTreeAdapter.computeWindowRect(child);
                float relCenter = (r.exactCenterX() - barRect.left) / (float) barRect.width();
                if (rtl ? relCenter > 0.65f : relCenter < 0.35f) return child;
            }
            if (child instanceof ViewGroup nested) {
                View found = findLeadingSquareImageRecursive(nested, barRect, rtl, density);
                if (found != null) return found;
            }
        }
        return null;
    }

    public synchronized void scanAndBindHierarchy(View windowRoot, ConfigSnapshot config) {
        if (windowRoot == null || config == null || !config.isSurfaceEnabled(SURFACE_NAME)) {
            return;
        }
        // Ids only: the container class is shared with the navigation bar and banner slots.
        View mini = ViewTreeAdapter.findFirstByEntryNames(windowRoot, ViewTreeAdapter.MINI_PLAYER_IDS);
        if (mini == null) return;
        bindMiniPlayer(mini, config);
        View frame = frameOf(mini);
        if (frame != null) {
            floating.margins(frame, Math.round(NavbarChromeController.SIDE_DP
                    * frame.getResources().getDisplayMetrics().density),
                    frame.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params ? params.bottomMargin : 0);
        }
    }

    private static View frameOf(View mini) {
        for (ViewParent p = mini.getParent(); p instanceof View view; p = p.getParent()) {
            String name = ViewTreeAdapter.resourceEntryName(view);
            if (name != null && ViewTreeAdapter.MINI_PLAYER_FRAME_IDS.contains(name)) return view;
        }
        return null;
    }

    /**
     * Observes host background updates of the mini-player container. The hook only reports the
     * view; the caller routes it to the controller of the window that owns it.
     */
    public static List<XC_MethodHook.Unhook> installHooks(
            ClassLoader classLoader,
            ReflectionProfile profile,
            Consumer<View> onHostBackgroundChanged) throws ReflectiveOperationException {
        Method setBgColor = (Method) profile.resolveMethod("mini.backgroundSet", classLoader);
        List<XC_MethodHook.Unhook> unhooks = new ArrayList<>(1);
        unhooks.add(XposedBridge.hookMethod(setBgColor, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View container) || param.hasThrowable()) return;
                try {
                    onHostBackgroundChanged.accept(container);
                } catch (Throwable failure) {
                    ModuleLog.error("Mini-player update failed", failure);
                }
            }
        }));
        return unhooks;
    }

    /** Re-applies glass after the host repainted a container that is, or sits in, the mini bar. */
    public synchronized void onHostBackgroundChanged(View container, ConfigSnapshot config) {
        if (container == null || config == null || !config.isSurfaceEnabled(SURFACE_NAME)) return;
        BoundMini entry = boundMiniBars.get(container);
        if (entry == null) {
            if (!isMiniPlayerContainer(container)) return;
            bindMiniPlayer(container, config);
            entry = boundMiniBars.get(container);
        }
        if (entry == null) return;
        refresh(container, config);
    }

    private static boolean isMiniPlayerContainer(View view) {
        for (Object node = view; node instanceof View v; node = v.getParent()) {
            String name = ViewTreeAdapter.resourceEntryName(v);
            if (name != null && ViewTreeAdapter.MINI_PLAYER_IDS.contains(name)) return true;
        }
        return false;
    }

    /** The bound container around {@code view}: the host paints the card colour on the outer one. */
    private View boundAncestor(View view) {
        for (ViewParent p = view.getParent(); p instanceof View parent; p = p.getParent()) {
            if (boundMiniBars.containsKey(parent)) return parent;
        }
        return null;
    }

    private static boolean isAncestor(View ancestor, View view) {
        for (ViewParent p = view.getParent(); p != null; p = p.getParent()) {
            if (p == ancestor) return true;
        }
        return false;
    }

    private void release(View view) {
        BoundMini entry = boundMiniBars.remove(view);
        if (entry == null) return;
        entry.scheduler.detach();
        entry.surface.release();
        coordinator.unregisterGlassHost(view);
        restoreCovers(entry);
        stateStore.restore(view);
    }

    public synchronized void restoreAll() {
        for (View view : new ArrayList<>(boundMiniBars.keySet())) {
            View frame = frameOf(view);
            if (frame != null) floating.restore(frame);
            release(view);
        }
    }
}
