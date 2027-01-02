package io.github.igorcv88.spotenhance.features.chrome;

import android.view.View;
import android.view.ViewGroup;

import java.util.Collections;
import java.util.Set;

import io.github.igorcv88.spotenhance.glass.GlassLayer;
import io.github.igorcv88.spotenhance.glass.PageBlur;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;

/** Glass for panels that open inside the main screen, such as the Create menu. */
public final class OverlayChrome {
    private static final Set<String> OVERLAY = Collections.singleton("fragment_overlay_container");
    private static final Set<String> PAGE = Collections.singleton("coordinator_layout");

    private final View root;
    private View overlay;
    private View page;

    public OverlayChrome(View root) {
        this.root = root;
    }

    /** Call after a layout pass. */
    public void scan() {
        View found = ViewTreeAdapter.findFirstByEntryNames(root, OVERLAY);
        boolean open = found instanceof ViewGroup group && showsSomething(group);
        if (open && overlay == found) return;
        release();
        if (!open) return;
        page = ViewTreeAdapter.findFirstByEntryNames(root, PAGE);
        if (page == null) return;
        overlay = found;
        GlassLayer.apply(overlay);
        PageBlur.set(page, this, true);
    }

    public void release() {
        if (overlay == null) return;
        GlassLayer.remove(overlay);
        PageBlur.set(page, this, false);
        overlay = null;
        page = null;
    }

    private static boolean showsSomething(ViewGroup group) {
        if (group.getVisibility() != View.VISIBLE) return false;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() == View.VISIBLE && child.getWidth() > 0 && child.getHeight() > 0) return true;
        }
        return false;
    }
}
