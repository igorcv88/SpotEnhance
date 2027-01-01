package io.github.igorcv88.spotenhance.features.chrome;

import android.view.View;
import android.view.ViewGroup.MarginLayoutParams;

import java.util.Map;
import java.util.WeakHashMap;

/** Moves host bars away from the screen edges through their margins, so the host still lays them out. */
final class FloatingLayout {
    /** A host that keeps writing its own margins wins, rather than laying out forever. */
    private static final int MAX_CORRECTIONS = 40;

    private static final class Original {
        int left;
        int right;
        int bottom;
        int paddingX;
        int paddingY;
        int corrections;
        boolean padded;
    }

    private final Map<View, Original> originals = new WeakHashMap<>();

    void margins(View view, int side, int bottom) {
        if (!(view.getLayoutParams() instanceof MarginLayoutParams params)) return;
        if (params.leftMargin == side && params.rightMargin == side && params.bottomMargin == bottom) return;
        Original original = originals.get(view);
        if (original == null) {
            original = new Original();
            original.left = params.leftMargin;
            original.right = params.rightMargin;
            original.bottom = params.bottomMargin;
            originals.put(view, original);
        }
        if (original.corrections++ >= MAX_CORRECTIONS) return;
        params.leftMargin = side;
        params.rightMargin = side;
        params.bottomMargin = bottom;
        view.setLayoutParams(params);
    }

    /** Call after {@link #margins}. */
    void padding(View view, int horizontal, int vertical) {
        Original original = originals.get(view);
        if (original == null || original.padded) return;
        original.padded = true;
        original.paddingX = horizontal;
        original.paddingY = vertical;
        pad(view, horizontal, vertical);
    }

    void restore(View view) {
        Original original = originals.remove(view);
        if (original == null) return;
        if (original.padded) pad(view, -original.paddingX, -original.paddingY);
        if (view.getLayoutParams() instanceof MarginLayoutParams params) {
            params.leftMargin = original.left;
            params.rightMargin = original.right;
            params.bottomMargin = original.bottom;
            view.setLayoutParams(params);
        }
    }

    private static void pad(View view, int horizontal, int vertical) {
        view.setPadding(view.getPaddingLeft() + horizontal, view.getPaddingTop() + vertical,
                view.getPaddingRight() + horizontal, view.getPaddingBottom() + vertical);
    }
}
