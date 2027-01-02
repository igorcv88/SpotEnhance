package io.github.igorcv88.spotenhance.glass;

import android.animation.ValueAnimator;
import android.graphics.BlendMode;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.RuntimeShader;
import android.view.View;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Blurs a page of this app while something lies over it. Unlike the blur of the window manager it works
 * on every phone, also when the system has that switched off.
 */
public final class PageBlur {
    private static final float RADIUS_DP = 24f;
    private static final int FADE_MS = 220;
    private static final float DIM = 0.72f;
    private static final Map<View, PageBlur> PAGES = new WeakHashMap<>();

    private final Set<Object> owners = Collections.newSetFromMap(new IdentityHashMap<>());
    private ValueAnimator fade;
    private float shown;
    private final java.util.List<Object> sheets = new java.util.ArrayList<>();
    private Object lensOwner;
    private RuntimeShader lens;
    private boolean unsupported;
    private boolean clearMenu;
    private int left, top, width, height;
    private RenderEffect original;
    private final int[] origin = new int[2];
    private final int[] panel = new int[2];

    // This branch only contributes pixels inside the moving panel. The other
    // branch is the unfiltered page, including the cutouts at both top corners.
    private static final String REFRACTION = """
            uniform shader scene;
            uniform float4 box;
            uniform float panelHeight;
            uniform float strength;
            half4 main(float2 p) {
                float d = box.w;
                float2 v = p - box.xy;
                if (v.y < 0.0 || v.y >= panelHeight || abs(v.x) > box.z) return half4(0.0);
                float r = min(28.0*d, box.z);
                float2 q = float2(abs(v.x) - box.z + r, r - v.y);
                float depth = r - length(max(q, float2(0.0))) - min(max(q.x,q.y), 0.0);
                if (depth <= 0.0) return half4(0.0);

                // Continuous cylindrical bend across the body, with a deeper meniscus
                // at the top and sides. Independent axes avoid a seam on the diagonals.
                float u = v.x / box.z;
                float t = v.y / panelHeight;
                float side = 1.0 - smoothstep(0.0, 72.0*d, box.z - abs(v.x));
                float lip = 1.0 - smoothstep(0.0, 92.0*d, v.y);
                float2 offset = float2(-u*(0.085*box.z + 28.0*d*side),
                        d*(32.0*lip + 12.0*(1.0-u*u)) + (0.5-t)*min(panelHeight*0.09, 46.0*d));
                half4 c = scene.eval(p + offset * strength);
                half shine = half(0.34*(1.0-smoothstep(0.0, 1.6*d, depth)));
                return half4(mix(c.rgb, half3(c.a), shine), c.a) * half(smoothstep(0.0, 1.0, depth));
            }
            """;

    /** Sheet motion supplies its own transition. Never fade a full-screen blur on dismissal. */
    public static void setSheet(View page, Object owner, boolean enabled) {
        if (page == null) return;
        PageBlur state = PAGES.get(page);
        if (state == null) {
            if (!enabled) return;
            state = new PageBlur();
            PAGES.put(page, state);
        }
        if (enabled) {
            if (!state.owners.add(owner)) return;
            if (state.fade != null) state.fade.cancel();
            state.shown = 1;
            state.sheets.add(owner);
            state.lensOwner = owner;
            state.width = 0;
            page.setRenderEffect(null);
        } else if (state.owners.remove(owner)) {
            state.sheets.removeIf(item -> item == owner);
            if (state.lensOwner != owner) return;
            int last = state.sheets.size() - 1;
            state.lensOwner = last < 0 ? null : state.sheets.get(last);
            state.width = 0;
            state.show(page, state.owners.isEmpty() ? 0 : 1);
        }
    }

    /** Track the actual sheet, including drag reversals and windows with different origins. */
    public static void follow(View page, Object owner, View sheet) {
        follow(page, owner, sheet, false);
    }

    public static void follow(View page, Object owner, View sheet, boolean clearMenu) {
        PageBlur state = PAGES.get(page);
        if (state == null || state.lensOwner != owner || state.unsupported) return;
        if (sheet == null || sheet.getWidth() <= 0 || sheet.getHeight() <= 0) {
            if (state.width > 0) {
                state.width = 0;
                page.setRenderEffect(null);
            }
            return;
        }
        page.getLocationOnScreen(state.origin);
        sheet.getLocationOnScreen(state.panel);
        int x = state.panel[0] - state.origin[0];
        int y = state.panel[1] - state.origin[1];
        if (state.clearMenu == clearMenu && state.left == x && state.top == y
                && state.width == sheet.getWidth() && state.height == sheet.getHeight()) return;
        state.clearMenu = clearMenu;
        state.left = x;
        state.top = y;
        state.width = sheet.getWidth();
        state.height = sheet.getHeight();
        state.show(page, state.shown);
    }

    private PageBlur() {}

    /** Main thread only. The page is sharp again when its last owner has let go. */
    public static void set(View page, Object owner, boolean blurred) {
        if (page == null) return;
        PageBlur state = PAGES.get(page);
        if (state == null) {
            if (!blurred) return;
            state = new PageBlur();
            PAGES.put(page, state);
        }
        boolean before = !state.owners.isEmpty();
        if (blurred) state.owners.add(owner);
        else state.owners.remove(owner);
        boolean now = !state.owners.isEmpty();
        if (now != before) state.fadeTo(page, now ? 1 : 0);
    }

    public static boolean isBlurred(View page) {
        PageBlur state = PAGES.get(page);
        return state != null && !state.owners.isEmpty();
    }

    private void fadeTo(View page, float target) {
        if (fade != null) fade.cancel();
        if (!ValueAnimator.areAnimatorsEnabled() || !page.isAttachedToWindow()) {
            show(page, target);
            return;
        }
        fade = ValueAnimator.ofFloat(shown, target);
        fade.setDuration(FADE_MS);
        fade.addUpdateListener(frame -> show(page, (float) frame.getAnimatedValue()));
        fade.start();
    }

    private void show(View page, float part) {
        shown = part;
        float density = page.getResources().getDisplayMetrics().density;
        if (lensOwner == null) {
            page.setRenderEffect(effect(part * RADIUS_DP * density));
            return;
        }
        if (unsupported || width <= 0 || height <= 0) {
            page.setRenderEffect(null);
            return;
        }
        try {
            if (lens == null) lens = new RuntimeShader(REFRACTION);
            if (original == null) original = RenderEffect.createOffsetEffect(0, 0);
            lens.setFloatUniform("box", left + width / 2f, top, width / 2f, density);
            lens.setFloatUniform("panelHeight", height);
            lens.setFloatUniform("strength", clearMenu ? 0.90f : 1f);
            RenderEffect glass = RenderEffect.createRuntimeShaderEffect(lens, "scene");
            float radius = Math.max(1f, 10f * density);
            RenderEffect blur = clearMenu
                    ? RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                    : effect(radius);
            RenderEffect filtered = RenderEffect.createChainEffect(glass, blur);
            page.setRenderEffect(RenderEffect.createBlendModeEffect(original, filtered, BlendMode.SRC_OVER));
        } catch (RuntimeException unavailable) {
            io.github.igorcv88.spotenhance.bootstrap.ModuleLog.error("Sheet lens unavailable", unavailable);
            unsupported = true;
            page.setRenderEffect(null);
        }
    }

    public static RenderEffect effect(float radiusPx) {
        if (radiusPx < 1) return null;
        // Darker and a little more colourful, so that white text stays readable over bright covers.
        ColorMatrix tone = new ColorMatrix();
        tone.setSaturation(1.25f);
        tone.postConcat(new ColorMatrix(new float[]{DIM, 0, 0, 0, 0, 0, DIM, 0, 0, 0, 0, 0, DIM, 0, 0, 0, 0, 0, 1, 0}));
        return RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(tone),
                RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP));
    }
}
