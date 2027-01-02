package io.github.igorcv88.spotenhance.host;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.ScrollView;

/** One reversible viewport adjustment per full-width header, never per recycled row. */
final class HeaderUnderlay {
    private final View bar;
    private final OriginalStateStore backgrounds = new OriginalStateStore();
    private ViewGroup list;
    private View branch;
    private View top;
    private int margin, padding, inset, height;
    private float elevation;
    private boolean clip;
    private boolean raised;

    HeaderUnderlay(View bar) {
        this.bar = bar;
    }

    private static boolean scrolling(View view) {
        return view instanceof ScrollView || view instanceof AbsListView
                || SurfaceDecorator.isA(view, "androidx.recyclerview.widget.RecyclerView")
                || SurfaceDecorator.isA(view, "androidx.core.widget.NestedScrollView");
    }

    private ViewGroup findList(View view, int depth) {
        if (!(view instanceof ViewGroup group) || view.getVisibility() != View.VISIBLE
                || view.getWidth() < bar.getWidth() * .85f || view.getHeight() < bar.getHeight() * 2) return null;
        if (scrolling(view)) return group;
        if (depth == 0 || SurfaceDecorator.holdsRecycledContent(view)
                || SurfaceDecorator.isA(view, "androidx.viewpager2.widget.ViewPager2")) return null;
        for (int i = 0; i < group.getChildCount(); i++) {
            ViewGroup result = findList(group.getChildAt(i), depth - 1);
            if (result != null) return result;
        }
        return null;
    }

    void sync() {
        if (list != null) {
            if (list.isShown() && list.getRootView() == bar.getRootView()
                    && top.getParent() == branch.getParent() && bar.getHeight() == height) return;
            release();
        }
        if (bar.getHeight() <= 0 || bar.getWidth() < bar.getRootView().getWidth() * .75f) return;
        View child = bar;
        for (int depth = 0; depth < 5 && child.getParent() instanceof ViewGroup parent; depth++) {
            if (SurfaceDecorator.holdsRecycledContent(parent)) return;
            for (int i = 0; i < parent.getChildCount(); i++) {
                View sibling = parent.getChildAt(i);
                if (sibling == child) continue;
                ViewGroup found = findList(sibling, 4);
                if (found == null) continue;
                list = found;
                branch = sibling;
                top = child;
                height = bar.getHeight();
                for (View v = list; v != parent && v.getParent() instanceof View ancestor; v = ancestor) {
                    darken(v);
                }
                // The neutral page base often lives above a transparent coordinator.
                View page = parent;
                while (page.getBackground() == null && page.getParent() instanceof View ancestor
                        && ancestor.getId() != android.R.id.content) page = ancestor;
                if (page != parent && page.getBackground() instanceof ColorDrawable bg
                        && neutral(bg.getColor())) {
                    backgrounds.decorate(parent, new ColorDrawable(Color.BLACK));
                } else {
                    darken(parent);
                }
                extend(parent);
                return;
            }
            child = parent;
        }
    }

    private void darken(View view) {
        if (!(view.getBackground() instanceof ColorDrawable bg)) return;
        if (neutral(bg.getColor())) backgrounds.decorate(view, new ColorDrawable(Color.BLACK));
    }

    private static boolean neutral(int color) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        return Color.alpha(color) == 255 && r > 0 && r <= 32 && Math.abs(r - g) <= 3 && Math.abs(r - b) <= 3;
    }

    private void extend(ViewGroup parent) {
        // A toolbar already overlaid on its list needs no second inset.
        int gap = branch.getTop() - Math.max(0, top.getTop());
        if (gap <= 0 || gap > height + bar.getResources().getDisplayMetrics().density * 48
                || Math.abs(branch.getTop() - top.getBottom()) > 2
                || !(branch.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp)) return;
        inset = gap;
        padding = list.getPaddingTop();
        clip = list.getClipToPadding();
        margin = lp.topMargin;
        lp.topMargin = margin - inset;
        if (lp.height > 0) lp.height += inset;
        branch.setLayoutParams(lp);
        list.setPadding(list.getPaddingLeft(), padding + inset, list.getPaddingRight(), list.getPaddingBottom());
        list.setClipToPadding(false);
        if (parent.indexOfChild(top) < parent.indexOfChild(branch) && top.getZ() <= branch.getZ()) {
            elevation = top.getElevation();
            top.setElevation(elevation + branch.getZ() - top.getZ() + 1f);
            raised = true;
        }
    }

    void release() {
        if (inset > 0) {
            if (branch.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp && lp.topMargin == margin - inset) {
                lp.topMargin = margin;
                if (lp.height > 0) lp.height -= inset;
                branch.setLayoutParams(lp);
            }
            if (list.getPaddingTop() == padding + inset) {
                list.setPadding(list.getPaddingLeft(), padding, list.getPaddingRight(), list.getPaddingBottom());
            }
            list.setClipToPadding(clip);
            if (raised) top.setElevation(elevation);
        }
        backgrounds.restoreAll();
        raised = false;
        inset = 0;
        list = null;
        branch = top = null;
    }
}
