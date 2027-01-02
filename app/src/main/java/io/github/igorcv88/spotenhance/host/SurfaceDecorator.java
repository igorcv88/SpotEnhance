package io.github.igorcv88.spotenhance.host;

import android.annotation.TargetApi;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.AbsListView;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.glass.BackdropCoordinator;
import io.github.igorcv88.spotenhance.glass.FrameScheduler;
import io.github.igorcv88.spotenhance.glass.GlassRenderer;
import io.github.igorcv88.spotenhance.glass.GlassSurface;
import io.github.igorcv88.spotenhance.glass.WindowGlassState;
import io.github.igorcv88.spotenhance.telemetry.FrameMetrics;

/**
 * Keeps glass backgrounds on the host chrome named by a set of {@link DecorationSpec}s.
 *
 * <p>Call {@link #sync} after each layout pass. The guarantees it enforces:</p>
 * <ul>
 *   <li>No list item is ever decorated, so scrolling never creates a per-card lens.</li>
 *   <li>A view is restored the moment it detaches, and on the next pass if it is hidden, changes
 *       id, moves into a list or its surface is switched off.</li>
 *   <li>At most {@link #MAX_LENSES} lenses per window, inside the shared 16 MiB budget.</li>
 *   <li>Only the background is replaced: children, listeners, focus and accessibility are
 *       untouched.</li>
 * </ul>
 */
@TargetApi(33)
public final class SurfaceDecorator {
    public static final int MAX_LENSES = 3;

    private final class Binding implements View.OnAttachStateChangeListener {
        final View view;
        final int id;
        final DecorationSpec spec;
        final GlassSurface glass;
        final HeaderUnderlay underlay;
        final BackdropCoordinator coordinator;
        final FrameScheduler scheduler = new FrameScheduler();

        Binding(View view, DecorationSpec spec) {
            this.view = view;
            this.id = view.getId();
            this.spec = spec;
            underlay = "header".equals(spec.surface()) && spec.cornerRadiusDp() == 0f
                    ? new HeaderUnderlay(view) : null;
            this.coordinator = coordinators.computeIfAbsent(spec.region(),
                    region -> new BackdropCoordinator(windowRoot, health, frameMetrics, glassState));
            this.glass = new GlassSurface(spec.surface(), coordinator, renderer);
            glass.attachHostView(view);
        }

        @Override public void onViewAttachedToWindow(View v) {}

        @Override public void onViewDetachedFromWindow(View v) {
            release(v);
        }
    }

    private final View windowRoot;
    private final FeatureHealth health;
    private final FrameMetrics frameMetrics;
    private final WindowGlassState glassState;
    private final GlassRenderer renderer;
    private final OriginalStateStore store = new OriginalStateStore();
    private final Map<DecorationSpec.Region, BackdropCoordinator> coordinators =
            new EnumMap<>(DecorationSpec.Region.class);
    private final Map<View, Binding> bindings = new IdentityHashMap<>();

    public SurfaceDecorator(View windowRoot, FeatureHealth health) {
        this(windowRoot, health, null, new WindowGlassState());
    }

    public SurfaceDecorator(View windowRoot, FeatureHealth health, FrameMetrics frameMetrics,
            WindowGlassState glassState) {
        this.windowRoot = windowRoot;
        this.health = health == null ? new FeatureHealth() : health;
        this.frameMetrics = frameMetrics;
        this.glassState = glassState;
        this.renderer = new GlassRenderer(this.health, frameMetrics);
    }

    public int boundCount() {
        return bindings.size();
    }

    public void sync(List<DecorationSpec> specs, ConfigSnapshot config) {
        Map<Integer, DecorationSpec> byId = new LinkedHashMap<>();
        DecorationSpec appBarFallback = null;
        for (DecorationSpec spec : specs) {
            if (config == null || !config.isSurfaceEnabled(spec.surface())) continue;
            if (appBarFallback == null && "header".equals(spec.surface())
                    && spec.entryNames().contains("app_bar")) {
                appBarFallback = spec;
            }
            for (String name : spec.entryNames()) {
                int id = ViewTreeAdapter.identifier(windowRoot, name);
                if (id != 0) byId.putIfAbsent(id, spec);
            }
        }
        Map<View, DecorationSpec> wanted = new LinkedHashMap<>();
        if (!byId.isEmpty() || appBarFallback != null) {
            collect(windowRoot, byId, appBarFallback, wanted);
        }

        for (Binding binding : new ArrayList<>(bindings.values())) {
            if (binding.id != binding.view.getId() || wanted.get(binding.view) != binding.spec) {
                release(binding.view);
            }
        }
        for (Map.Entry<View, DecorationSpec> entry : wanted.entrySet()) {
            Binding binding = bindings.get(entry.getKey());
            if (binding == null) {
                if (bindings.size() >= MAX_LENSES) continue;
                binding = bind(entry.getKey(), entry.getValue());
            }
            refresh(binding, config);
        }
    }

    public void release() {
        for (View view : new ArrayList<>(bindings.keySet())) {
            release(view);
        }
    }

    private Binding bind(View view, DecorationSpec spec) {
        Binding binding = new Binding(view, spec);
        bindings.put(view, binding);
        view.addOnAttachStateChangeListener(binding);
        binding.scheduler.attach(view, binding.glass::markBackdropDirty);
        health.recordAttach(spec.surface());
        return binding;
    }

    private void refresh(Binding binding, ConfigSnapshot config) {
        float density = binding.view.getResources().getDisplayMetrics().density;
        binding.glass.updateConfig(config, density, binding.spec.cornerRadiusDp() * density, true);
        binding.coordinator.registerGlassHost(binding.spec.surface(), binding.view);
        store.decorate(binding.view, binding.glass);
        if (binding.underlay != null) binding.underlay.sync();
        binding.glass.markBackdropDirty();
    }

    private void release(View view) {
        Binding binding = bindings.remove(view);
        if (binding == null) return;
        view.removeOnAttachStateChangeListener(binding);
        binding.scheduler.detach();
        if (binding.underlay != null) binding.underlay.release();
        binding.coordinator.unregisterGlassHost(view);
        store.restore(view);
        binding.glass.release();
    }

    private void collect(View view, Map<Integer, DecorationSpec> byId,
            DecorationSpec appBarFallback, Map<View, DecorationSpec> out) {
        if (view.getVisibility() != View.VISIBLE) return;
        DecorationSpec spec = byId.get(view.getId());
        // Library variants can use their own id for the Material app bar.
        if (spec == null && appBarFallback != null && view instanceof ViewGroup && view.getHeight() > 0
                && view.getWidth() >= windowRoot.getWidth() * .85f
                && isA(view, "com.google.android.material.appbar.AppBarLayout")
                && ViewTreeAdapter.computeWindowRect(view).top
                        <= 160f * view.getResources().getDisplayMetrics().density) {
            spec = appBarFallback;
        }
        if (spec != null && accepts(view, spec)) {
            out.put(view, spec);
            return;
        }
        if (!(view instanceof ViewGroup group) || holdsRecycledContent(view)) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            collect(group.getChildAt(i), byId, appBarFallback, out);
        }
    }

    private boolean accepts(View view, DecorationSpec spec) {
        if (spec.requiresNativeBackground() && !bindings.containsKey(view)
                && isInvisible(view.getBackground())) {
            return false;
        }
        float density = view.getResources().getDisplayMetrics().density;
        if (spec.maxHeightDp() > 0f && view.getHeight() > spec.maxHeightDp() * density) {
            return false;
        }
        if (spec.onlyWhenCollapsed() && !isCollapsed(view)) {
            return false;
        }
        return MediaSurfacePolicy.classifySubtree(view, null)
                != MediaSurfacePolicy.Mode.ACTIVE_VIDEO_SURFACE;
    }

    private static boolean isInvisible(Drawable background) {
        return background == null
                || background instanceof ColorDrawable color && (color.getColor() >>> 24) == 0;
    }

    /**
     * Lists and Compose hosts reuse the views inside them. ViewPager2 pages are recycler items
     * too, but they are whole screens, not cards.
     */
    public static boolean holdsRecycledContent(View view) {
        if (view instanceof AbsListView) return true;
        if (view.getClass().getName().startsWith("androidx.viewpager2.")) return false;
        return isA(view, "androidx.recyclerview.widget.RecyclerView")
                || isA(view, "androidx.compose.ui.platform.ComposeView")
                || isA(view, "androidx.compose.ui.platform.AbstractComposeView");
    }

    /** True unless an enclosing app bar still shows more than the bar itself. */
    private static boolean isCollapsed(View view) {
        for (ViewParent p = view.getParent(); p instanceof View ancestor; p = p.getParent()) {
            if (isA(ancestor, "com.google.android.material.appbar.AppBarLayout")) {
                return ancestor.getBottom() <= view.getHeight() * 1.25f;
            }
        }
        return true;
    }

    static boolean isA(View view, String className) {
        for (Class<?> type = view.getClass(); type != null; type = type.getSuperclass()) {
            if (className.equals(type.getName())) return true;
        }
        return false;
    }
}
