package io.github.igorcv88.spotenhance.host;

import android.content.res.Resources;
import android.graphics.Insets;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Resolves Spotify view-tree chrome targets, computes window-space geometry (including RTL,
 * translation, scroll, and {@link WindowInsets}), and collects backdrop subtrees while strictly
 * excluding active foreground glass hosts so a lens never reflects itself.
 */
public final class ViewTreeAdapter {

    public static final Set<String> NAVBAR_IDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "navigation_bar",
            "navigation_bar_wrapper",
            "bottom_navigation_container",
            "tab_bar"
    )));

    public static final Set<String> GRADIENT_IDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "bottom_gradient",
            "bottom_gradient_black_fade",
            "navigation_gradient"
    )));

    public static final Set<String> MINI_PLAYER_IDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "now_playing_bar_layout",
            "now_playing_mini_container",
            "floating_now_playing_bar"
    )));

    /** Frame around the mini player's card. It exists before the card does and is taller than it. */
    public static final Set<String> MINI_PLAYER_FRAME_IDS = Collections.singleton("now_playing_view_container");

    private ViewTreeAdapter() {}

    public static final class SurfaceGeometry {
        public final Rect windowRect;
        public final float density;
        public final boolean isRtl;
        public final int bottomSystemInsetPx;
        public final int imeBottomInsetPx;
        public final float scaleX;
        public final float scaleY;
        public final int geometryHash;

        SurfaceGeometry(
                Rect windowRect,
                float density,
                boolean isRtl,
                int bottomSystemInsetPx,
                int imeBottomInsetPx,
                float scaleX,
                float scaleY) {
            this.windowRect = new Rect(windowRect);
            this.density = Math.max(1f, density);
            this.isRtl = isRtl;
            this.bottomSystemInsetPx = Math.max(0, bottomSystemInsetPx);
            this.imeBottomInsetPx = Math.max(0, imeBottomInsetPx);
            this.scaleX = scaleX;
            this.scaleY = scaleY;
            this.geometryHash = Objects.hash(
                    windowRect.left, windowRect.top, windowRect.right, windowRect.bottom,
                    isRtl, bottomSystemInsetPx, imeBottomInsetPx,
                    Float.floatToIntBits(scaleX), Float.floatToIntBits(scaleY));
        }
    }

    public static SurfaceGeometry captureGeometry(
            View view,
            float density,
            int bottomSystemInsetPx,
            int imeBottomInsetPx) {
        Rect rect = computeWindowRect(view);
        boolean rtl = view != null && view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float sx = view == null ? 1f : view.getScaleX();
        float sy = view == null ? 1f : view.getScaleY();
        return new SurfaceGeometry(rect, density, rtl, bottomSystemInsetPx, imeBottomInsetPx, sx, sy);
    }

    /**
     * Computes deterministic window-relative bounds accounting for ancestor offsets, scroll, and
     * {@code translationX/Y} without allocating temporary arrays.
     */
    public static Rect computeWindowRect(View view) {
        if (view == null) {
            return new Rect();
        }
        float x = view.getLeft() + view.getTranslationX();
        float y = view.getTop() + view.getTranslationY();
        ViewParent parent = view.getParent();
        while (parent instanceof View pv) {
            x += pv.getLeft() + pv.getTranslationX() - pv.getScrollX();
            y += pv.getTop() + pv.getTranslationY() - pv.getScrollY();
            parent = pv.getParent();
        }
        int left = Math.round(x);
        int top = Math.round(y);
        int width = Math.max(0, Math.round(view.getWidth() * view.getScaleX()));
        int height = Math.max(0, Math.round(view.getHeight() * view.getScaleY()));
        return new Rect(left, top, left + width, top + height);
    }

    /**
     * One backdrop paint step. {@code backgroundOnly} marks a container of an excluded host: only
     * its own background is painted and its children are listed separately.
     */
    public record Layer(View view, boolean backgroundOnly) {}

    /**
     * Collects what lies behind the glass in painter's order, excluding any view in
     * {@code activeGlassHosts} and all of its descendants.
     *
     * <p>When a {@link ViewGroup} contains no excluded host anywhere inside its subtree, the
     * {@link ViewGroup} itself is collected as a single unit so HWUI reuses its existing display
     * list instead of flattening inner leaves.</p>
     */
    public static List<Layer> collectBackdropLayers(
            View root,
            Rect captureWindowRect,
            Set<View> activeGlassHosts) {
        if (root == null || captureWindowRect == null || captureWindowRect.isEmpty()) {
            return Collections.emptyList();
        }
        Set<View> excluded = activeGlassHosts == null ? Collections.emptySet() : activeGlassHosts;
        if (excluded.contains(root)) {
            return Collections.emptyList();
        }
        Set<View> ancestorsOfExcluded = computeExcludedAncestors(excluded);
        List<Layer> out = new ArrayList<>(8);
        collectRecursive(root, captureWindowRect, excluded, ancestorsOfExcluded, out);
        return out;
    }

    /** The views of {@link #collectBackdropLayers} that are painted with their whole subtree. */
    public static List<View> collectBackdropViews(
            View root,
            Rect captureWindowRect,
            Set<View> activeGlassHosts) {
        List<View> views = new ArrayList<>(8);
        for (Layer layer : collectBackdropLayers(root, captureWindowRect, activeGlassHosts)) {
            if (!layer.backgroundOnly()) views.add(layer.view());
        }
        return views;
    }

    private static void collectRecursive(
            View node,
            Rect captureRect,
            Set<View> excluded,
            Set<View> ancestorsOfExcluded,
            List<Layer> out) {
        if (node == null || excluded.contains(node)) {
            return;
        }
        if (node.getVisibility() != View.VISIBLE || node.getAlpha() <= 0.005f) {
            return;
        }
        Rect bounds = computeWindowRect(node);
        if (bounds.isEmpty() || !Rect.intersects(bounds, captureRect)) {
            return;
        }
        if (node instanceof ViewGroup vg && ancestorsOfExcluded.contains(node)) {
            if (node.getBackground() != null) {
                out.add(new Layer(node, true));
            }
            int count = vg.getChildCount();
            for (int i = 0; i < count; i++) {
                collectRecursive(vg.getChildAt(i), captureRect, excluded, ancestorsOfExcluded, out);
            }
            return;
        }
        out.add(new Layer(node, false));
    }

    private static Set<View> computeExcludedAncestors(Set<View> excluded) {
        if (excluded.isEmpty()) {
            return Collections.emptySet();
        }
        Set<View> ancestors = new HashSet<>();
        for (View host : excluded) {
            if (host == null) continue;
            ViewParent p = host.getParent();
            while (p instanceof View pv) {
                if (!ancestors.add(pv)) {
                    break;
                }
                p = pv.getParent();
            }
        }
        return ancestors;
    }

    public static String resourceEntryName(View view) {
        if (view == null) return null;
        int id = view.getId();
        if (id == View.NO_ID || (id >>> 24) == 0) {
            return null;
        }
        Resources res = view.getResources();
        if (res == null) return null;
        try {
            return res.getResourceEntryName(id);
        } catch (Resources.NotFoundException ignored) {
            return null;
        }
    }

    private static final Map<Resources, Map<String, Integer>> ID_CACHE = new WeakHashMap<>();

    /**
     * Returns the first view carrying one of {@code entryNames}, in the set's iteration order when
     * the names resolve to ids of the host package (no per-view string allocation), otherwise by a
     * depth-first walk comparing entry names.
     */
    public static View findFirstByEntryNames(View root, Set<String> entryNames) {
        if (root == null || entryNames == null || entryNames.isEmpty()) {
            return null;
        }
        boolean resolved = false;
        for (String name : entryNames) {
            int id = identifier(root, name);
            if (id == 0) continue;
            resolved = true;
            View found = root.findViewById(id);
            if (found != null) return found;
        }
        return resolved ? null : walkByEntryNames(root, entryNames);
    }

    /** The host-package id named {@code name}, or {@code 0}. */
    public static int identifierOf(View root, String name) {
        return identifier(root, name);
    }

    static synchronized int identifier(View root, String name) {
        Resources res = root.getResources();
        if (res == null || root.getContext() == null) return 0;
        Map<String, Integer> byName = ID_CACHE.computeIfAbsent(res, key -> new HashMap<>());
        Integer id = byName.get(name);
        if (id == null) {
            id = res.getIdentifier(name, "id", root.getContext().getPackageName());
            byName.put(name, id);
        }
        return id;
    }

    private static View walkByEntryNames(View root, Set<String> entryNames) {
        String name = resourceEntryName(root);
        if (name != null && entryNames.contains(name)) {
            return root;
        }
        if (root instanceof ViewGroup vg) {
            int count = vg.getChildCount();
            for (int i = 0; i < count; i++) {
                View found = walkByEntryNames(vg.getChildAt(i), entryNames);
                if (found != null) return found;
            }
        }
        return null;
    }

    public static View findFirstByClassName(View root, String exactClassName) {
        if (root == null || exactClassName == null) return null;
        if (exactClassName.equals(root.getClass().getName())) {
            return root;
        }
        if (root instanceof ViewGroup vg) {
            int count = vg.getChildCount();
            for (int i = 0; i < count; i++) {
                View found = findFirstByClassName(vg.getChildAt(i), exactClassName);
                if (found != null) return found;
            }
        }
        return null;
    }

    public static int extractBottomSystemInset(View view) {
        if (view == null) return 0;
        WindowInsets insets = view.getRootWindowInsets();
        if (insets == null) return 0;
        Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
        return Math.max(0, bars.bottom);
    }

    public static int extractImeBottomInset(View view) {
        if (view == null) return 0;
        WindowInsets insets = view.getRootWindowInsets();
        if (insets == null || !insets.isVisible(WindowInsets.Type.ime())) return 0;
        Insets ime = insets.getInsets(WindowInsets.Type.ime());
        return Math.max(0, ime.bottom);
    }
}
