package io.github.igorcv88.spotenhance.features.chrome;

import android.annotation.TargetApi;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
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
import io.github.igorcv88.spotenhance.host.OriginalStateStore;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;

/**
 * Cosmetic controller for Spotify's bottom navigation bar and {@code MainLayoutGradientView}.
 *
 * <p>Separates the opaque decorative dark gradient from the refractive {@link GlassSurface},
 * preserves 100% of navigation tabs (including {@code Create} and {@code Premium}), clicks, focus,
 * and TalkBack content descriptions, suspends capture while the IME keyboard is open, and restores
 * exact native drawables on disable.</p>
 */
@TargetApi(33)
public final class NavbarChromeController {
    public static final String SURFACE_NAME = "navbar";

    private static final class BoundNav {
        final GlassSurface surface;
        final FrameScheduler scheduler = new FrameScheduler();
        boolean imeSuspended;

        BoundNav(GlassSurface surface) {
            this.surface = surface;
        }
    }

    private final OriginalStateStore stateStore;
    private final BackdropCoordinator coordinator;
    private final GlassRenderer renderer;
    private final FeatureHealth health;
    private final Map<View, BoundNav> boundNavBars = new WeakHashMap<>();
    private final Map<View, GradientDrawable> boundGradients = new WeakHashMap<>();
    private final List<XC_MethodHook.Unhook> unhooks = new ArrayList<>();

    public NavbarChromeController(
            OriginalStateStore stateStore,
            BackdropCoordinator coordinator,
            GlassRenderer renderer,
            FeatureHealth health) {
        this.stateStore = stateStore;
        this.coordinator = coordinator;
        this.renderer = renderer;
        this.health = health == null ? new FeatureHealth() : health;
    }

    public synchronized void bindNavigationBar(View navBar, ConfigSnapshot config) {
        if (navBar == null || config == null || !config.isSurfaceEnabled(SURFACE_NAME)) {
            return;
        }
        stateStore.captureIfAbsent(navBar);
        BoundNav entry = boundNavBars.get(navBar);
        if (entry == null) {
            GlassSurface surface = new GlassSurface(SURFACE_NAME, coordinator, renderer);
            surface.attachHostView(navBar);
            entry = new BoundNav(surface);
            boundNavBars.put(navBar, entry);
            BoundNav captured = entry;
            entry.scheduler.attach(navBar, captured.surface::markBackdropDirty);
            navBar.setOnApplyWindowInsetsListener((v, insets) -> {
                boolean imeOpen = insets != null && insets.isVisible(android.view.WindowInsets.Type.ime());
                onImeVisibilityChanged(v, imeOpen, config);
                return v.onApplyWindowInsets(insets);
            });
            health.recordAttach(SURFACE_NAME);
        }

        float density = navBar.getResources() != null
                ? navBar.getResources().getDisplayMetrics().density
                : 3.0f;
        entry.surface.updateConfig(config, density, 0f, true);
        if (!entry.imeSuspended) {
            coordinator.registerGlassHost(SURFACE_NAME, navBar);
            navBar.setBackground(entry.surface);
            navBar.setBackgroundTintList(null);
        }
    }

    /**
     * Replaces Spotify's tall pitch-black bottom gradient with a lightweight legibility scrim so
     * colorful album/feed artwork reaches the navbar glass lens without losing label contrast.
     */
    public synchronized void bindGradientScrim(View gradientView, ConfigSnapshot config) {
        if (gradientView == null || config == null || !config.isSurfaceEnabled(SURFACE_NAME)) {
            return;
        }
        stateStore.captureIfAbsent(gradientView);
        GradientDrawable subtleScrim = boundGradients.get(gradientView);
        if (subtleScrim == null) {
            subtleScrim = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00000000, 0x38000000});
            boundGradients.put(gradientView, subtleScrim);
        }
        gradientView.setBackground(subtleScrim);
    }

    public synchronized void onImeVisibilityChanged(View navBar, boolean imeVisible, ConfigSnapshot config) {
        if (navBar == null) return;
        BoundNav entry = boundNavBars.get(navBar);
        if (entry == null) return;
        if (imeVisible == entry.imeSuspended) return;

        entry.imeSuspended = imeVisible;
        if (imeVisible) {
            entry.scheduler.onHostStopped();
            coordinator.unregisterGlassHost(navBar);
            stateStore.applyNativeBackground(navBar);
        } else if (config != null && config.isSurfaceEnabled(SURFACE_NAME)) {
            entry.scheduler.onHostResumed();
            coordinator.registerGlassHost(SURFACE_NAME, navBar);
            navBar.setBackground(entry.surface);
            navBar.setBackgroundTintList(null);
            entry.surface.markBackdropDirty();
        }
    }

    public synchronized boolean isImeSuspended(View navBar) {
        BoundNav entry = navBar == null ? null : boundNavBars.get(navBar);
        return entry != null && entry.imeSuspended;
    }

    public synchronized void scanAndBindHierarchy(View windowRoot, ConfigSnapshot config) {
        if (windowRoot == null || config == null || !config.isSurfaceEnabled(SURFACE_NAME)) {
            return;
        }
        View nav = ViewTreeAdapter.findFirstByEntryNames(windowRoot, ViewTreeAdapter.NAVBAR_IDS);
        if (nav != null) {
            bindNavigationBar(nav, config);
        }
        View grad = ViewTreeAdapter.findFirstByEntryNames(windowRoot, ViewTreeAdapter.GRADIENT_IDS);
        if (grad == null) {
            grad = ViewTreeAdapter.findFirstByClassName(
                    windowRoot, "com.spotify.mainlayout.ui.view.gradient.MainLayoutGradientView");
        }
        if (grad != null) {
            bindGradientScrim(grad, config);
        }
    }

    public synchronized void installHooks(
            ClassLoader classLoader,
            ReflectionProfile profile,
            ConfigSnapshot config) throws ReflectiveOperationException {
        Constructor<?> gradientCtor = (Constructor<?>) profile.resolveMethod("navigation.gradient", classLoader);
        Method setBottomColor = (Method) profile.resolveMethod("navigation.bottomColor", classLoader);
        Method getTopColor = (Method) profile.resolveMethod("navigation.getTopColor", classLoader);

        unhooks.add(XposedBridge.hookMethod(gradientCtor, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof View gv) {
                    bindGradientScrim(gv, config);
                }
            }
        }));

        unhooks.add(XposedBridge.hookMethod(setBottomColor, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View gv)) return;
                Integer bottom = (Integer) param.args[0];
                Integer top = null;
                try {
                    top = (Integer) getTopColor.invoke(gv);
                } catch (Throwable ignored) {
                }
                stateStore.recordGradientColors(gv, top, bottom);
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof View gv && config.isSurfaceEnabled(SURFACE_NAME)) {
                    bindGradientScrim(gv, config);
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

        List<Map.Entry<View, BoundNav>> navSnapshot = new ArrayList<>(boundNavBars.entrySet());
        boundNavBars.clear();
        for (Map.Entry<View, BoundNav> e : navSnapshot) {
            View v = e.getKey();
            BoundNav b = e.getValue();
            if (b != null) {
                b.scheduler.detach();
                b.surface.release();
            }
            if (v != null) {
                coordinator.unregisterGlassHost(v);
                stateStore.restore(v);
            }
        }

        List<View> gradSnapshot = new ArrayList<>(boundGradients.keySet());
        boundGradients.clear();
        for (View gv : gradSnapshot) {
            if (gv != null) {
                stateStore.restore(gv);
            }
        }
    }
}
