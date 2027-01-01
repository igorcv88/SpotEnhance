package io.github.igorcv88.spotenhance.host;

import android.annotation.TargetApi;
import android.app.Activity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.bootstrap.HookRegistry;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.bootstrap.PageLifecycle;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;
import io.github.igorcv88.spotenhance.features.chrome.MiniPlayerChromeController;
import io.github.igorcv88.spotenhance.features.chrome.NavbarChromeController;
import io.github.igorcv88.spotenhance.features.chrome.OverlayChrome;
import io.github.igorcv88.spotenhance.features.chrome.DrawerChrome;
import io.github.igorcv88.spotenhance.features.headers.HeaderChrome;
import io.github.igorcv88.spotenhance.features.sheets.SheetChrome;
import io.github.igorcv88.spotenhance.glass.BackdropCoordinator;
import io.github.igorcv88.spotenhance.glass.GlassRenderer;
import io.github.igorcv88.spotenhance.glass.WindowGlassState;
import io.github.igorcv88.spotenhance.telemetry.FrameMetrics;

/**
 * Owns per-Activity window glass coordinators and chrome controllers for
 * {@code SpotifyMainActivity}, releasing GPU {@code RenderNode} display lists on stop/destroy.
 */
@TargetApi(33)
public final class VisualHost implements PageLifecycle.Listener {
    public static final String MAIN_ACTIVITY_CLASS = "com.spotify.music.SpotifyMainActivity";

    private static final class WindowSession {
        final OriginalStateStore stateStore = new OriginalStateStore();
        final BackdropCoordinator coordinator;
        final GlassRenderer renderer;
        final NavbarChromeController navbar;
        final MiniPlayerChromeController miniPlayer;
        final SurfaceDecorator decorator;
        final ViewTreeObserver.OnScrollChangedListener scrollWatcher;
        final View decorView;
        final DrawerChrome drawer;
        final OverlayChrome overlay;
        final ViewTreeObserver.OnPreDrawListener frameWatcher;
        final ViewTreeObserver.OnGlobalLayoutListener layoutWatcher;

        WindowSession(
                View decorView,
                FeatureHealth health,
                FrameMetrics frameMetrics,
                ConfigSnapshot config) {
            this.decorView = decorView;
            WindowGlassState glassState = new WindowGlassState();
            this.coordinator = new BackdropCoordinator(decorView, health, frameMetrics, glassState);
            this.decorator = new SurfaceDecorator(decorView, health, frameMetrics, glassState);
            this.renderer = new GlassRenderer(health, frameMetrics);
            this.navbar = new NavbarChromeController(stateStore, coordinator, renderer, health);
            this.miniPlayer = new MiniPlayerChromeController(stateStore, coordinator, renderer, health);
            this.layoutWatcher = () -> {
                try {
                    bind(config);
                } catch (Throwable failure) {
                    ModuleLog.error("Chrome layout pass failed", failure);
                }
            };
            // Collapsing app bars move by offset, which scrolls without a layout pass.
            this.scrollWatcher = () -> {
                try {
                    decorator.sync(HeaderChrome.SPECS, config);
                } catch (Throwable failure) {
                    ModuleLog.error("Header scroll pass failed", failure);
                }
            };
            this.drawer = new DrawerChrome(decorView);
            this.overlay = new OverlayChrome(decorView);
            this.frameWatcher = () -> {
                try {
                    drawer.frame();
                } catch (Throwable failure) {
                    ModuleLog.error("Side menu glass failed", failure);
                }
                return true;
            };
            ViewTreeObserver vto = decorView.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.addOnPreDrawListener(frameWatcher);
                vto.addOnGlobalLayoutListener(layoutWatcher);
                vto.addOnScrollChangedListener(scrollWatcher);
            }
        }

        void bind(ConfigSnapshot config) {
            navbar.scanAndBindHierarchy(decorView, config);
            miniPlayer.scanAndBindHierarchy(decorView, config);
            navbar.onImeStateChanged(ViewTreeAdapter.extractImeBottomInset(decorView) > 0, config);
            decorator.sync(HeaderChrome.SPECS, config);
            if (config.isSurfaceEnabled(SheetChrome.SHEETS)) {
                drawer.scan();
                overlay.scan();
            }
        }

        void destroy() {
            ViewTreeObserver vto = decorView.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.removeOnPreDrawListener(frameWatcher);
                vto.removeOnGlobalLayoutListener(layoutWatcher);
                vto.removeOnScrollChangedListener(scrollWatcher);
            }
            drawer.release();
            overlay.release();
            decorator.release();
            navbar.restoreAll();
            miniPlayer.restoreAll();
            coordinator.release();
            stateStore.restoreAll();
        }
    }

    private final FeatureHealth health;
    private final FrameMetrics frameMetrics;
    private final ConfigSnapshot config;
    private final Map<Activity, WindowSession> sessions = new WeakHashMap<>();

    public VisualHost(FeatureHealth health, FrameMetrics frameMetrics, ConfigSnapshot config) {
        this.health = health == null ? new FeatureHealth() : health;
        this.frameMetrics = frameMetrics;
        this.config = config == null ? ConfigSnapshot.bootstrapDefault() : config;
    }

    public void registerChromeSurfaces(
            ClassLoader classLoader,
            ReflectionProfile profile,
            HookRegistry registry) {
        List<XC_MethodHook.Unhook> gradientHooks = new ArrayList<>(1);
        registry.registerSurface(
                NavbarChromeController.SURFACE_NAME,
                "com.spotify.mainlayout.ui.view.gradient.MainLayoutGradientView",
                false,
                config,
                profile,
                () -> gradientHooks.addAll(NavbarChromeController.installHooks(
                        classLoader, profile, this::onHostGradientChanged)),
                () -> gradientHooks.forEach(XC_MethodHook.Unhook::unhook));

        List<XC_MethodHook.Unhook> miniHooks = new ArrayList<>(1);
        registry.registerSurface(
                MiniPlayerChromeController.SURFACE_NAME,
                "com.spotify.mainlayout.ui.view.containers.MainLayoutContentContainerView",
                false,
                config,
                profile,
                () -> miniHooks.addAll(MiniPlayerChromeController.installHooks(
                        classLoader, profile, this::onHostMiniBackgroundChanged)),
                () -> miniHooks.forEach(XC_MethodHook.Unhook::unhook));
    }

    public synchronized void onHostMiniBackgroundChanged(View container) {
        WindowSession session = sessionOf(container);
        if (session != null) {
            session.miniPlayer.onHostBackgroundChanged(container, config);
        }
    }

    private synchronized void onHostGradientChanged(View gradient) {
        WindowSession session = sessionOf(gradient);
        if (session != null) {
            session.navbar.bindGradientScrim(gradient, config);
        }
    }

    private WindowSession sessionOf(View view) {
        if (view == null) return null;
        View root = view.getRootView();
        for (WindowSession session : sessions.values()) {
            if (session.decorView == root) return session;
        }
        return null;
    }

    @Override
    public synchronized void onActivityResumed(Activity activity) {
        if (activity == null || !MAIN_ACTIVITY_CLASS.equals(activity.getClass().getName())) {
            return;
        }
        Window window = activity.getWindow();
        View decor = window == null ? null : window.getDecorView();
        if (decor == null) return;
        WindowSession session = sessions.get(activity);
        if (session == null) {
            session = new WindowSession(decor, health, frameMetrics, config);
            sessions.put(activity, session);
        }
        session.bind(config);
    }

    @Override
    public synchronized void onActivityStopped(Activity activity) {
        WindowSession session = activity == null ? null : sessions.remove(activity);
        if (session != null) {
            session.destroy();
        }
    }

    @Override
    public synchronized void onActivityDestroyed(Activity activity) {
        WindowSession session = activity == null ? null : sessions.remove(activity);
        if (session != null) {
            session.destroy();
        }
    }
}
