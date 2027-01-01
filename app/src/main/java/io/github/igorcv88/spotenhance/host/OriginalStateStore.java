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
        Drawable decoration;
        boolean outlineMutated;
        Long composeColor;
        Integer gradientTopColor;
        Integer gradientBottomColor;

        SavedState(View v) {
            this.background = v.getBackground();
            this.backgroundTintList = v.getBackgroundTintList();
            this.outlineProvider = v.getOutlineProvider();
            this.clipToOutline = v.getClipToOutline();
        }

        /** Restores only properties decoration mutates; alpha, padding etc. stay host-owned. */
        void applyTo(View v) {
            setBackgroundKeepingPadding(v, background);
            restoreTint(v);
            restoreOutline(v);
        }

        /** Writing a null tint would erase the tint a native drawable carries itself. */
        void restoreTint(View v) {
            if (backgroundTintList != null) v.setBackgroundTintList(backgroundTintList);
        }

        void restoreOutline(View v) {
            if (!outlineMutated) return;
            outlineMutated = false;
            v.setOutlineProvider(outlineProvider);
            v.setClipToOutline(clipToOutline);
        }
    }

    private final Map<View, SavedState> states = new WeakHashMap<>();

    public synchronized void captureIfAbsent(View view) {
        if (view == null || states.containsKey(view)) {
            return;
        }
        states.put(view, new SavedState(view));
    }

    /**
     * Sets {@code decoration} as background, first recording any background or tint the host
     * assigned since the previous decoration so that restore returns the latest host state.
     */
    public synchronized void decorate(View view, Drawable decoration) {
        if (view == null) return;
        captureIfAbsent(view);
        SavedState state = states.get(view);
        Drawable current = view.getBackground();
        if (current != decoration && current != state.decoration) {
            state.background = current;
        }
        if (view.getBackgroundTintList() != null) {
            state.backgroundTintList = view.getBackgroundTintList();
        }
        state.decoration = decoration;
        if (current != decoration) {
            setBackgroundKeepingPadding(view, decoration);
        }
        if (view.getBackgroundTintList() != null) {
            view.setBackgroundTintList(null);
        }
    }

    /** Clips {@code view} to {@code provider}; the original outline is restored with the view. */
    public synchronized void clipDecorated(View view, ViewOutlineProvider provider) {
        if (view == null) return;
        captureIfAbsent(view);
        states.get(view).outlineMutated = true;
        view.setOutlineProvider(provider);
        view.setClipToOutline(true);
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

    /** Restores native background, tint and outline without forgetting the baseline snapshot. */
    public synchronized boolean applyNativeBackground(View view) {
        if (view == null) return false;
        SavedState state = states.get(view);
        if (state == null) return false;
        state.restoreOutline(view);
        // A background the host assigned over the decoration is already the native one.
        if (state.decoration != null && view.getBackground() != state.decoration) {
            state.background = view.getBackground();
            return true;
        }
        setBackgroundKeepingPadding(view, state.background);
        state.restoreTint(view);
        return true;
    }

    public synchronized boolean restore(View view) {
        if (view == null) return false;
        SavedState state = states.remove(view);
        if (state == null) return false;
        adoptHostBackground(view, state);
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
                adoptHostBackground(v, s);
                s.applyTo(v);
                count++;
            }
        }
        return count;
    }

    /** {@code setBackground} applies the drawable's own padding over the host's. */
    private static void setBackgroundKeepingPadding(View view, Drawable background) {
        int left = view.getPaddingLeft();
        int top = view.getPaddingTop();
        int right = view.getPaddingRight();
        int bottom = view.getPaddingBottom();
        view.setBackground(background);
        view.setPadding(left, top, right, bottom);
    }

    private static void adoptHostBackground(View view, SavedState state) {
        Drawable current = view.getBackground();
        if (state.decoration != null && current != state.decoration) {
            state.background = current;
        }
    }
}
