package io.github.igorcv88.spotenhance.host;

import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Weak-referenced store of unmodified host {@link View} state.
 *
 * <p>Captures original background, tint, outline, clipping, padding, alpha, and elevation before
 * cosmetic glass decoration. Native setter mutations observed while glass is active are replayed
 * into the stored baseline so disabling a surface restores the latest legitimate host state.</p>
 */
public final class OriginalStateStore {

    private static final class SavedState {
        Drawable background;
        ColorStateList backgroundTintList;
        final ViewOutlineProvider outlineProvider;
        final boolean clipToOutline;
        final int paddingLeft;
        final int paddingTop;
        final int paddingRight;
        final int paddingBottom;
        final float alpha;
        final float elevation;
        Long composeColor;
        Integer gradientTopColor;
        Integer gradientBottomColor;

        SavedState(View v) {
            this.background = v.getBackground();
            this.backgroundTintList = v.getBackgroundTintList();
            this.outlineProvider = v.getOutlineProvider();
            this.clipToOutline = v.getClipToOutline();
            this.paddingLeft = v.getPaddingLeft();
            this.paddingTop = v.getPaddingTop();
            this.paddingRight = v.getPaddingRight();
            this.paddingBottom = v.getPaddingBottom();
            this.alpha = v.getAlpha();
            this.elevation = v.getElevation();
        }

        void applyTo(View v) {
            v.setBackground(background);
            v.setBackgroundTintList(backgroundTintList);
            v.setOutlineProvider(outlineProvider);
            v.setClipToOutline(clipToOutline);
            v.setPadding(paddingLeft, paddingTop, paddingRight, paddingBottom);
            v.setAlpha(alpha);
            v.setElevation(elevation);
        }
    }

    private final Map<View, SavedState> states = new WeakHashMap<>();

    public synchronized void captureIfAbsent(View view) {
        if (view == null || states.containsKey(view)) {
            return;
        }
        states.put(view, new SavedState(view));
    }

    public synchronized boolean hasCaptured(View view) {
        return view != null && states.containsKey(view);
    }

    public synchronized void updateNativeBackground(View view, Drawable nativeBackground) {
        if (view == null) return;
        SavedState state = states.get(view);
        if (state != null) {
            state.background = nativeBackground;
        }
    }

    public synchronized void updateNativeTint(View view, ColorStateList nativeTint) {
        if (view == null) return;
        SavedState state = states.get(view);
        if (state != null) {
            state.backgroundTintList = nativeTint;
        }
    }

    public synchronized void recordComposeColor(View view, long composeColorValue) {
        if (view == null) return;
        captureIfAbsent(view);
        SavedState state = states.get(view);
        if (state != null) {
            state.composeColor = composeColorValue;
        }
    }

    public synchronized Long recordedComposeColor(View view) {
        SavedState state = view == null ? null : states.get(view);
        return state == null ? null : state.composeColor;
    }

    public synchronized void recordGradientColors(View view, Integer topColor, Integer bottomColor) {
        if (view == null) return;
        captureIfAbsent(view);
        SavedState state = states.get(view);
        if (state != null) {
            state.gradientTopColor = topColor;
            state.gradientBottomColor = bottomColor;
        }
    }

    public synchronized Drawable nativeBackground(View view) {
        SavedState state = view == null ? null : states.get(view);
        return state == null ? null : state.background;
    }

    /** Restores native background/tint without forgetting the baseline snapshot. */
    public synchronized boolean applyNativeBackground(View view) {
        if (view == null) return false;
        SavedState state = states.get(view);
        if (state == null) return false;
        view.setBackground(state.background);
        view.setBackgroundTintList(state.backgroundTintList);
        return true;
    }

    public synchronized boolean restore(View view) {
        if (view == null) return false;
        SavedState state = states.remove(view);
        if (state == null) return false;
        state.applyTo(view);
        return true;
    }

    public synchronized int restoreAll() {
        List<Map.Entry<View, SavedState>> snapshot = new ArrayList<>(states.entrySet());
        states.clear();
        int count = 0;
        for (Map.Entry<View, SavedState> entry : snapshot) {
            View v = entry.getKey();
            SavedState s = entry.getValue();
            if (v != null && s != null) {
                s.applyTo(v);
                count++;
            }
        }
        return count;
    }
}
