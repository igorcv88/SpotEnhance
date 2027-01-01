package io.github.igorcv88.spotenhance.glass;

import android.animation.ValueAnimator;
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
    private Object lensOwner;
    private RuntimeShader lens;
    private boolean unsupported;
    private int left, top, width;
    private final int[] origin = new int[2];
    private final int[] panel = new int[2];

    // The bottom edge is outside the viewport, as on a bottom-anchored MIUIX sheet.
    // Sample only the page underneath. Text and controls never pass through this shader.
    private static final String REFRACTION = """
            uniform shader scene;
            uniform float4 box;
            half4 main(float2 p) {
                float d = box.w;
                float r = min(28.0*d, box.z);
                float2 local = p - box.xy;
                float2 q = float2(abs(local.x) - box.z + r, r - local.y);
                float2 edge = max(q, float2(0.0));
                float depth = r - length(edge) - min(max(q.x,q.y), 0.0);
                if (depth <= 0.0 || depth >= 20.0*d) return scene.eval(p);
                float2 n = float2(sign(local.x), -1.0)*edge/max(length(edge), 0.001);
                float t = depth/(20.0*d);
                float bend = (1.0-smoothstep(0.0, 1.0, t))*smoothstep(0.0, 0.07, t);
                half4 c = scene.eval(p - n*(21.0*d*bend));
                half shine = half((1.0-smoothstep(0.0, 1.4*d, depth))*(0.18-0.12*n.y));
                return half4(mix(c.rgb, half3(c.a), shine), c.a);
            }
            """;

    /** Track the actual sheet, including drag reversals and windows with different origins. */
    public static void follow(View page, Object owner, View sheet) {
        PageBlur state = PAGES.get(page);
        if (state == null || !state.owners.contains(owner) || state.unsupported) return;
        if (sheet == null || sheet.getWidth() <= 0) {
            if (state.lensOwner == owner) {
                state.lensOwner = null;
                state.show(page, state.shown);
            }
            return;
        }
        page.getLocationOnScreen(state.origin);
        sheet.getLocationOnScreen(state.panel);
        int x = state.panel[0] - state.origin[0];
        int y = state.panel[1] - state.origin[1];
        if (state.lensOwner == owner && state.left == x && state.top == y
                && state.width == sheet.getWidth()) return;
        state.left = x;
        state.top = y;
        state.width = sheet.getWidth();
        state.lensOwner = owner;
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
        else if (state.owners.remove(owner) && state.lensOwner == owner) {
            state.lensOwner = null;
            if (!state.owners.isEmpty()) state.show(page, state.shown);
        }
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
        RenderEffect base = effect(part * (lensOwner == null ? RADIUS_DP : 13f) * density);
        if (lensOwner != null && !unsupported) {
            try {
                if (lens == null) lens = new RuntimeShader(REFRACTION);
                lens.setFloatUniform("box", left + width / 2f, top, width / 2f, density);
                RenderEffect glass = RenderEffect.createRuntimeShaderEffect(lens, "scene");
                page.setRenderEffect(base == null ? glass : RenderEffect.createChainEffect(glass, base));
                return;
            } catch (RuntimeException unavailable) {
                io.github.igorcv88.spotenhance.bootstrap.ModuleLog.error("Sheet lens unavailable", unavailable);
                unsupported = true;
                lensOwner = null;
                base = effect(part * RADIUS_DP * density);
            }
        }
        page.setRenderEffect(base);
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
