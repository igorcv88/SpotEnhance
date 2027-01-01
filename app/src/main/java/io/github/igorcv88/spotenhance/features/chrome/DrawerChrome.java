package io.github.igorcv88.spotenhance.features.chrome;

import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewParent;

import java.util.Collections;
import java.util.Set;

import io.github.igorcv88.spotenhance.glass.GlassLayer;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;

/** Glass for the side menu: the page behind it blurs as the menu slides in. */
public final class DrawerChrome {
    private static final Set<String> DRAWER = Collections.singleton("sidedrawer_compose_view");
    private static final String PAGE = "com.spotify.mainlayout.ui.view.MainLayout";
    private static final float BLUR_DP = 26f;
    private static final int STEPS = 13;

    private final View root;
    private View panel;
    private View page;
    private int step;

    public DrawerChrome(View root) {
        this.root = root;
    }

    /** Call after a layout pass. */
    public void scan() {
        View drawer = ViewTreeAdapter.findFirstByEntryNames(root, DRAWER);
        if (drawer != null && panel != null && page != null && contains(panel, drawer)) return;
        release();
        if (drawer == null) return;
        page = ViewTreeAdapter.findFirstByClassName(root, PAGE);
        if (page == null) return;
        // The part that slides is the page's sibling.
        for (View v = drawer; v != null; v = v.getParent() instanceof View parent ? parent : null) {
            if (v.getParent() == page.getParent()) {
                panel = v;
                return;
            }
        }
    }

    /** Call before each frame. */
    public void frame() {
        if (panel == null || page == null) return;
        Rect bounds = ViewTreeAdapter.computeWindowRect(panel);
        float open = panel.getVisibility() != View.VISIBLE || bounds.width() == 0 ? 0
                : Math.max(0, Math.min(1, bounds.left < 0 ? bounds.right / (float) bounds.width()
                : (root.getWidth() - bounds.left) / (float) bounds.width()));
        show((int) Math.ceil(open * STEPS));
    }

    private void show(int next) {
        if (next == step) return;
        if (step == 0) GlassLayer.apply(panel);
        step = next;
        float radius = BLUR_DP * page.getResources().getDisplayMetrics().density * next / STEPS;
        page.setRenderEffect(next == 0 ? null
                : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
        if (next == 0) GlassLayer.remove(panel);
    }

    public void release() {
        if (panel != null && page != null) show(0);
        panel = null;
        page = null;
    }

    private static boolean contains(View ancestor, View view) {
        for (ViewParent p = view.getParent(); p != null; p = p.getParent()) if (p == ancestor) return true;
        return ancestor == view;
    }
}
