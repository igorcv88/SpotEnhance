package io.github.igorcv88.spotenhance.features.chrome;

import android.graphics.BlendMode;
import android.graphics.LinearGradient;
import android.graphics.RenderEffect;
import android.graphics.Shader;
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
    private View content;
    private int step;
    private int edge;
    private boolean right;
    private float pin;
    private boolean pinned;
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
                content = ViewTreeAdapter.findFirstByEntryNames(page, Collections.singleton("coordinator_layout"));
                return;
            }
        }
    }

    /** Call before each frame. */
    public void frame() {
        if (panel == null || page == null) return;
        int width = panel.getWidth();
        boolean rtl = panel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float start = panel.getX();
        int visible = !panel.isShown() ? 0 : Math.max(0, Math.round(Math.min(
                start + width, ((View) panel.getParent()).getWidth()) - Math.max(0, start)));
        if (width == 0 || visible == 0) {
            show(0, 0, rtl);
            return;
        }
        // Drawer hosts can move the content by relayout, translation, or both.
        // Preserve layout and the gesture coordinates of the sliding sibling.
        pin = ((View) page.getParent()).getPaddingLeft() - page.getLeft();
        if (page.getTranslationX() != pin) page.setTranslationX(pin);
        pinned = true;
        // Some host builds translate a full-width content wrapper inside MainLayout.
        // Only cancel motion matching the drawer, never unrelated horizontal carousels.
        for (View v = content; v != null && v != page; v = v.getParent() instanceof View p ? p : null) {
            if (v.getWidth() >= page.getWidth() * .9f
                    && Math.abs(v.getTranslationX() - (rtl ? -visible : visible)) < 2f) {
                v.setTranslationX(0);
                break;
            }
        }
        int boundary = Math.round((rtl ? start : start + width) - page.getX());
        show((int) Math.ceil(visible * (float) STEPS / width), boundary, rtl);
    }

    private void show(int next, int boundary, boolean rtl) {
        if (next == step && (next == 0 || (boundary == edge && right == rtl))) return;
        if (step == 0) makeClear();
        step = next;
        edge = boundary;
        right = rtl;
        if (next == 0) {
            page.setRenderEffect(null);
            if (pinned && page.getTranslationX() == pin) page.setTranslationX(0);
            pinned = false;
            restore();
            return;
        }
        float density = page.getResources().getDisplayMetrics().density;
        float radius = Math.max(1, BLUR_DP * density * next / STEPS);
        float outside = Math.max(1, rtl ? edge : page.getWidth() - edge);
        float fade = Math.min(96 * density, outside) * (rtl ? -1 : 1);
        LinearGradient mask = new LinearGradient(edge, 0, edge + fade, 0,
                new int[]{0xFF000000, 0xD7000000, 0x28000000, 0},
                new float[]{0, .25f, .75f, 1}, Shader.TileMode.CLAMP);
        RenderEffect glass = RenderEffect.createBlendModeEffect(PageBlur.effect(radius),
                RenderEffect.createShaderEffect(mask), BlendMode.DST_IN);
        page.setRenderEffect(RenderEffect.createBlendModeEffect(
                RenderEffect.createOffsetEffect(0, 0), glass, BlendMode.SRC_OVER));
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
        if (panel != null && page != null) show(0, 0, false);
        content = null;
        panel = null;
        page = null;
        drawer = null;
    }

    private static boolean contains(View ancestor, View view) {
        for (ViewParent p = view.getParent(); p != null; p = p.getParent()) if (p == ancestor) return true;
        return ancestor == view;
    }
}
