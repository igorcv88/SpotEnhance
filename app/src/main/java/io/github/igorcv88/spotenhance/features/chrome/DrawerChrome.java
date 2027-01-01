package io.github.igorcv88.spotenhance.features.chrome;

import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewParent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.glass.GlassLayer;
import io.github.igorcv88.spotenhance.glass.PageBlur;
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
    /** The host paints the panel black, which also keeps it from drawing the page behind it. */
    private final Map<View, Drawable> painted = new LinkedHashMap<>();
    private static final int PANEL = 0x40101014;
    private static final int SCRIM = 0x26000000;
    private static final int HOST_SCRIM = 0xB3000000;
    private View drawer;

    public DrawerChrome(View root) {
        this.root = root;
    }

    /** Call after a layout pass. */
    public void scan() {
        View found = ViewTreeAdapter.findFirstByEntryNames(root, DRAWER);
        if (found != null && found == drawer && panel != null && page != null && contains(panel, found)) return;
        release();
        drawer = found;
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
        if (open == 0) return;
        // The host pushes the page aside, which would leave nothing behind the glass.
        for (View v = page; v != null && v != panel.getParent(); v = v.getParent() instanceof View parent ? parent : null) {
            if (v.getTranslationX() != 0) v.setTranslationX(0);
        }
    }

    private void show(int next) {
        if (next == step) return;
        if (step == 0) makeClear();
        step = next;
        float radius = BLUR_DP * page.getResources().getDisplayMetrics().density * next / STEPS;
        page.setRenderEffect(PageBlur.effect(radius));
        if (next == 0) restore();
    }

    private void makeClear() {
        for (View v = drawer; v != null; v = v == panel ? null : (View) v.getParent()) {
            if (v.getBackground() == null) continue;
            painted.put(v, v.getBackground());
            v.setBackground(null);
        }
        painted.putIfAbsent(panel, panel.getBackground());
        panel.setBackgroundColor(PANEL);
        GlassLayer.apply(drawer);
        scrim(SCRIM);
    }

    private void restore() {
        if (drawer != null) GlassLayer.remove(drawer);
        painted.forEach(View::setBackground);
        painted.clear();
        scrim(HOST_SCRIM);
    }

    private void scrim(int color) {
        try {
            page.getParent().getClass().getMethod("setScrimColor", int.class).invoke(page.getParent(), color);
        } catch (ReflectiveOperationException unavailable) {
            ModuleLog.info("Side menu keeps its dark background");
        }
    }

    public void release() {
        if (panel != null && page != null) show(0);
        panel = null;
        page = null;
        drawer = null;
    }

    private static boolean contains(View ancestor, View view) {
        for (ViewParent p = view.getParent(); p != null; p = p.getParent()) if (p == ancestor) return true;
        return ancestor == view;
    }
}
