package io.github.igorcv88.spotenhance.glass;

import android.animation.ValueAnimator;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.RenderEffect;
import android.graphics.Shader;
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
        page.setRenderEffect(effect(part * RADIUS_DP * page.getResources().getDisplayMetrics().density));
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
