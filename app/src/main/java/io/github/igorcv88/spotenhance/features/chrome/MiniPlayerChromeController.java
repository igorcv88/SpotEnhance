package io.github.igorcv88.spotenhance.features.chrome;

import android.annotation.TargetApi;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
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

    private static final class BoundMini {
        final GlassSurface surface;
        final FrameScheduler scheduler = new FrameScheduler();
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
