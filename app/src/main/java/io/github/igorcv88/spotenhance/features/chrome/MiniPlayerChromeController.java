package io.github.igorcv88.spotenhance.features.chrome;

import android.annotation.TargetApi;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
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
 * orphan overlay views), handles {@code GONE}/{@code VISIBLE} open/close transitions cleanly,
 * falls back to the native card background whenever an embedded {@code VideoSurfaceView} is
 * visible, and restores 100% original state on disable or failure.</p>
 */
@TargetApi(33)
public final class MiniPlayerChromeController {
    public static final String SURFACE_NAME = "miniplayer";
    private static final float DEFAULT_CORNER_RADIUS_DP = 12f;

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
    private final Map<View, BoundMini> boundMiniBars = new WeakHashMap<>();
    private final List<XC_MethodHook.Unhook> unhooks = new ArrayList<>();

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
        stateStore.captureIfAbsent(miniBar);
        BoundMini entry = boundMiniBars.get(miniBar);
        float density = miniBar.getResources() != null
                ? miniBar.getResources().getDisplayMetrics().density
                : 3.0f;
        if (entry == null) {
            GlassSurface surface = new GlassSurface(SURFACE_NAME, coordinator, renderer);
            surface.attachHostView(miniBar);
            entry = new BoundMini(surface);
            entry.cornerRadiusPx = DEFAULT_CORNER_RADIUS_DP * density;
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
        final float radiusPx = entry.cornerRadiusPx > 0f ? entry.cornerRadiusPx : DEFAULT_CORNER_RADIUS_DP * density;
        entry.surface.updateConfig(config, density, radiusPx, true);

        coordinator.registerGlassHost(SURFACE_NAME, miniBar);
        miniBar.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, Math.max(1, view.getWidth()), Math.max(1, view.getHeight()), radiusPx);
            }
        });
        miniBar.setClipToOutline(true);
        miniBar.setBackground(entry.surface);
        miniBar.setBackgroundTintList(null);
    }

    public synchronized void scanAndBindHierarchy(View windowRoot, ConfigSnapshot config) {
        if (windowRoot == null || config == null || !config.isSurfaceEnabled(SURFACE_NAME)) {
            return;
        }
        View mini = ViewTreeAdapter.findFirstByEntryNames(windowRoot, ViewTreeAdapter.MINI_PLAYER_IDS);
        if (mini == null) {
            mini = ViewTreeAdapter.findFirstByClassName(
                    windowRoot, "com.spotify.mainlayout.ui.view.containers.MainLayoutContentContainerView");
        }
        if (mini != null) {
            bindMiniPlayer(mini, config);
        }
    }

    public synchronized void installHooks(
            ClassLoader classLoader,
            ReflectionProfile profile,
            ConfigSnapshot config) throws ReflectiveOperationException {
        Method setBgColor = (Method) profile.resolveMethod("mini.backgroundSet", classLoader);
        Method getCornerRadius = (Method) profile.resolveMethod("mini.cornerRadiusGet", classLoader);

        unhooks.add(XposedBridge.hookMethod(setBgColor, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View container) || param.args.length == 0) return;
                if (param.args[0] instanceof Long composeColor) {
                    stateStore.recordComposeColor(container, composeColor);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View container)) return;
                if (!config.isSurfaceEnabled(SURFACE_NAME)) return;
                BoundMini entry = boundMiniBars.get(container);
                if (entry == null) {
                    bindMiniPlayer(container, config);
                    entry = boundMiniBars.get(container);
                }
                if (entry != null) {
                    try {
                        Object rawDp = getCornerRadius.invoke(container);
                        if (rawDp instanceof Float dp && dp > 0f && container.getResources() != null) {
                            entry.cornerRadiusPx = dp * container.getResources().getDisplayMetrics().density;
                        }
                    } catch (Throwable ignored) {
                    }
                    refresh(container, config);
                }
            }
        }));
    }

    public synchronized void restoreAll() {
        for (XC_MethodHook.Unhook u : unhooks) {
            try {
                u.unhook();
            } catch (Throwable ignored) {
            }
        }
        unhooks.clear();

        List<Map.Entry<View, BoundMini>> snapshot = new ArrayList<>(boundMiniBars.entrySet());
        boundMiniBars.clear();
        for (Map.Entry<View, BoundMini> e : snapshot) {
            View v = e.getKey();
            BoundMini b = e.getValue();
            if (b != null) {
                b.scheduler.detach();
                b.surface.release();
            }
            if (v != null) {
                coordinator.unregisterGlassHost(v);
                stateStore.restore(v);
            }
        }
    }
}
