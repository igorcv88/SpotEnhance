package io.github.igorcv88.spotenhance.features.chrome;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.RuntimeShader;
import android.graphics.RenderEffect;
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
    private View host;
    private Drawable original;
    private Drawable beforeChildren;
    private int logged = -1;
    private boolean lateMotion;
    private int settle;
    private boolean fallback;
    private RuntimeShader reveal;
    private static final String REVEAL = """
            uniform shader sourcePage;
            uniform float2 ramp;
            half4 main(float2 pos) {
                float t = (pos.x - ramp.x) * ramp.y;
                if (t <= 0.0) return half4(0.0);
                return sourcePage.eval(pos) * half(smoothstep(0.0, 1.0, t));
            }
            """;

    // DrawerLayout can advance its scroller after pre-draw. Its background is recorded
    // after computeScroll and before dispatchDraw, including frames driven by a fling.
    private void watch(View parent) {
        host = parent;
        original = parent.getBackground();
        Drawable probe = new ColorDrawable(0) {
            @Override public void draw(Canvas canvas) {
                if (host != parent || page == null || panel == null) return;
                try {
                    update(true);
                } catch (RuntimeException failure) {
                    ModuleLog.error("Side menu draw pass", failure);
                }
            }
        };
        beforeChildren = original == null ? probe : new LayerDrawable(new Drawable[]{original, probe});
        parent.setBackground(beforeChildren);
    }
    /** The host paints the panel black, which also keeps it from drawing the page behind it. */
    private final Map<View, Drawable> painted = new LinkedHashMap<>();
    private int ambient, spot;
    private int inkWidth;
    private boolean inkRtl;
    private RuntimeShader ink;
    private boolean noInk;
    // Only the dark Compose background tapers off; preserve bright glyphs and avatars.
    private static final String INK = """
            uniform shader menu;
            uniform float2 edgeFade;
            half4 main(float2 p) {
                half4 c = menu.eval(p);
                float distanceIn = (p.x - edgeFade.x) * edgeFade.y;
                half bright = max(c.r, max(c.g, c.b));
                half keep = smoothstep(half(0.10), half(0.34), bright);
                half fade = half(smoothstep(0.0, 1.0, distanceIn));
                return c * mix(fade, half(1.0), keep);
            }
            """;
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
                if (v.getParent() instanceof View parent) watch(parent);
                content = ViewTreeAdapter.findFirstByEntryNames(page, Collections.singleton("coordinator_layout"));
                return;
            }
        }
    }

    /** Call before each frame. */
    public void frame() {
        update(false);
    }

    private void update(boolean drawing) {
        if (panel == null || page == null || host == null || panel.getParent() != host
                || page.getParent() != host) return;
        int width = panel.getWidth();
        boolean rtl = panel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float start = panel.getX();
        int visible = !panel.isShown() ? 0 : Math.max(0, Math.round(Math.min(
                start + width, host.getWidth()) - Math.max(0, start)));
        if (width == 0 || visible == 0) {
            if (step != 0) {
                settle = 3;
                ModuleLog.info("Side menu closed lateMotion=" + lateMotion + " x=" + page.getX());
                logged = -1;
                lateMotion = false;
            }
            show(0, 0, rtl);
            if (settle > 0) {
                if (page.getTranslationX() != 0) page.setTranslationX(0);
                if (!drawing) {
                    settle--;
                    host.postInvalidateOnAnimation();
                }
            }
            return;
        }
        // Drawer hosts can move the content by relayout, translation, or both.
        // Preserve layout and the gesture coordinates of the sliding sibling.
        settle = 0;
        pin = host.getPaddingLeft() - page.getLeft();
        if (drawing && page.getTranslationX() != pin) lateMotion = true;
        int phase = visible >= width - 1 ? 2 : visible > width / 2 ? 1 : 0;
        if (phase != logged) {
            logged = phase;
            ModuleLog.info("Side menu host=" + host.getClass().getName() + " visible=" + visible
                    + "/" + width + " pageX=" + page.getX() + " left=" + page.getLeft()
                    + " contentX=" + (content == null ? "-" : content.getX()) + " draw=" + drawing);
        }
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
        if (next != 0 && step != 0) softenInk(rtl);
        if (next == step && (next == 0 || (boundary == edge && right == rtl))) return;
        if (step == 0) makeClear(rtl);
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
        RenderEffect base = PageBlur.effect(radius);
        float outside = rtl ? edge : page.getWidth() - edge;
        if (!fallback && outside > 1) {
            // Start with a fully blurred page. Reveal the original only beyond the panel.
            float fade = Math.min(96 * density, outside) * (rtl ? -1 : 1);
            try {
                if (reveal == null) reveal = new RuntimeShader(REVEAL);
                reveal.setFloatUniform("ramp", edge, 1f / fade);
                RenderEffect sharp = RenderEffect.createRuntimeShaderEffect(reveal, "sourcePage");
                base = RenderEffect.createBlendModeEffect(base, sharp, BlendMode.SRC_OVER);
            } catch (RuntimeException failure) {
                fallback = true;
                ModuleLog.error("Side menu uses full blur", failure);
            }
        }
        page.setRenderEffect(base);
    }

    private void softenInk(boolean rtl) {
        int width = drawer.getWidth();
        if (noInk || width <= 0 || (inkWidth == width && inkRtl == rtl)) return;
        float fade = Math.min(width * .3f, 60f * drawer.getResources().getDisplayMetrics().density);
        try {
            if (ink == null) ink = new RuntimeShader(INK);
            ink.setFloatUniform("edgeFade", rtl ? 0f : width, (rtl ? 1f : -1f) / fade);
            drawer.setRenderEffect(RenderEffect.createRuntimeShaderEffect(ink, "menu"));
            inkWidth = width;
            inkRtl = rtl;
        } catch (RuntimeException unavailable) {
            noInk = true;
            ModuleLog.error("Side menu ink fade unavailable", unavailable);
        }
    }

    private void makeClear(boolean rtl) {
        for (View v = drawer; v != null; v = v == panel ? null : (View) v.getParent()) {
            if (v.getBackground() == null) continue;
            painted.put(v, v.getBackground());
            v.setBackground(null);
        }
        painted.putIfAbsent(panel, panel.getBackground());
        // Keep Z and drawing order intact. The panel must not cast a vertical
        // shadow or paint a hard rectangular tint over the continuous page blur.
        ambient = panel.getOutlineAmbientShadowColor();
        spot = panel.getOutlineSpotShadowColor();
        panel.setOutlineAmbientShadowColor(0);
        panel.setOutlineSpotShadowColor(0);
        panel.setBackgroundColor(0);
        softenInk(rtl);
        GlassLayer.apply(drawer);
        scrim(SCRIM);
    }

    private void restore() {
        if (inkWidth > 0) drawer.setRenderEffect(null);
        inkWidth = 0;
        panel.setOutlineAmbientShadowColor(ambient);
        panel.setOutlineSpotShadowColor(spot);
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
        if (host != null && host.getBackground() == beforeChildren) host.setBackground(original);
        ink = reveal = null;
        noInk = false;
        host = null;
        beforeChildren = original = null;
        settle = 0;
        logged = -1;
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
