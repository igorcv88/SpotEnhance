package io.github.igorcv88.spotenhance.host;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.ScrollView;

import java.lang.reflect.Method;

import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;

/** One reversible viewport adjustment per full-width header, never per recycled row. */
final class HeaderUnderlay {
    private static final String COORDINATOR_LAYOUT = "androidx.coordinatorlayout.widget.CoordinatorLayout";
    private static final String APP_BAR_LAYOUT = "com.google.android.material.appbar.AppBarLayout";
    private static final String SCROLLING_BEHAVIOR = "ScrollingViewBehavior";

    private final View bar;
    private final OriginalStateStore backgrounds = new OriginalStateStore();
    private ViewGroup list;
    private View branch;
    private View top;
    private View rejectedBranch;
    private Object savedBehavior;
    private boolean behaviorCleared;
    private boolean marginAdjusted;
    private int margin, padding, inset, height, originalBranchTop;
    private float elevation;
    private boolean clip;
    private boolean raised;
    private boolean verified;
    private String noted;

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
                    && top.getParent() == branch.getParent() && bar.getHeight() == height) {
                verifyUnderlap();
                return;
            }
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
                // The neutral page base often lives above a transparent coordinator or on the window decor.
                View page = parent;
                while (page.getBackground() == null && page.getParent() instanceof View ancestor) {
                    page = ancestor;
                }
                if (page != parent && page.getBackground() instanceof ColorDrawable bg
                        && neutral(bg.getColor())) {
                    backgrounds.decorate(parent, new ColorDrawable(Color.BLACK));
                } else {
                    darken(parent);
                }
                if (branch != rejectedBranch) extend(parent);
                note(parent);
                return;
            }
            child = parent;
        }
    }

    private void verifyUnderlap() {
        if (inset <= 0 || verified || branch == null || branch.isLayoutRequested()) return;
        // If the parent layout ignored the margin/behavior adjustment (e.g. ConstraintLayout),
        // revert immediately so we never leave an empty gap above the first list item.
        if (branch.getTop() >= originalBranchTop - 2) {
            View failed = branch;
            revertExtend();
            rejectedBranch = failed;
            return;
        }
        verified = true;
    }

    private void note(ViewGroup parent) {
        String id = ViewTreeAdapter.resourceEntryName(bar);
        String msg = (id != null ? id : bar.getClass().getSimpleName())
                + " in " + parent.getClass().getSimpleName()
                + " inset=" + inset
                + (behaviorCleared ? " (coordinator)" : marginAdjusted ? " (margin)" : " (overlay)");
        if (msg.equals(noted)) return;
        noted = msg;
        ModuleLog.info("Header underlay: " + msg);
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

        boolean coordinator = SurfaceDecorator.isA(parent, COORDINATOR_LAYOUT);
        Object behavior = coordinator ? getBehavior(lp) : null;
        if (behavior != null && isScrollingBehavior(behavior)) {
            // Collapsible AppBarLayouts shift their dependent via offsetChildAsNeeded, which
            // ignores topMargin and would jump by +inset on the first scroll pixel.
            if (scrollRangeOf(top) > 0) return;
            if (!setBehavior(lp, null)) return;
            savedBehavior = behavior;
            behaviorCleared = true;
            branch.setLayoutParams(lp);
        } else {
            margin = lp.topMargin;
            lp.topMargin = margin - gap;
            if (lp.height > 0) lp.height += gap;
            marginAdjusted = true;
            branch.setLayoutParams(lp);
        }

        inset = gap;
        originalBranchTop = branch.getTop();
        verified = false;
        padding = list.getPaddingTop();
        clip = list.getClipToPadding();
        list.setPadding(list.getPaddingLeft(), padding + inset, list.getPaddingRight(), list.getPaddingBottom());
        list.setClipToPadding(false);
        if (parent.indexOfChild(top) < parent.indexOfChild(branch) && top.getZ() <= branch.getZ()) {
            elevation = top.getElevation();
            top.setElevation(elevation + branch.getZ() - top.getZ() + 1f);
            raised = true;
        }
    }

    private void revertExtend() {
        if (inset > 0 && branch != null && list != null) {
            ViewGroup.LayoutParams rawLp = branch.getLayoutParams();
            if (behaviorCleared && rawLp != null) {
                setBehavior(rawLp, savedBehavior);
                branch.setLayoutParams(rawLp);
            } else if (marginAdjusted && rawLp instanceof ViewGroup.MarginLayoutParams lp
                    && lp.topMargin == margin - inset) {
                lp.topMargin = margin;
                if (lp.height > 0) lp.height -= inset;
                branch.setLayoutParams(lp);
            }
            if (list.getPaddingTop() == padding + inset) {
                list.setPadding(list.getPaddingLeft(), padding, list.getPaddingRight(), list.getPaddingBottom());
            }
            list.setClipToPadding(clip);
            if (raised && top != null) top.setElevation(elevation);
        }
        savedBehavior = null;
        behaviorCleared = false;
        marginAdjusted = false;
        raised = false;
        verified = false;
        inset = 0;
    }

    void release() {
        revertExtend();
        backgrounds.restoreAll();
        rejectedBranch = null;
        list = null;
        branch = top = null;
    }

    private static boolean isScrollingBehavior(Object behavior) {
        for (Class<?> c = behavior.getClass(); c != null; c = c.getSuperclass()) {
            if (c.getSimpleName().contains(SCROLLING_BEHAVIOR)) return true;
        }
        return false;
    }

    private static int scrollRangeOf(View view) {
        if (!SurfaceDecorator.isA(view, APP_BAR_LAYOUT)) return 0;
        try {
            Method m = view.getClass().getMethod("getTotalScrollRange");
            Object result = m.invoke(view);
            return result instanceof Integer n ? n : 0;
        } catch (ReflectiveOperationException ignored) {
            return 0;
        }
    }

    private static Object getBehavior(ViewGroup.LayoutParams lp) {
        try {
            return lp.getClass().getMethod("getBehavior").invoke(lp);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static boolean setBehavior(ViewGroup.LayoutParams lp, Object behavior) {
        for (Method m : lp.getClass().getMethods()) {
            if ("setBehavior".equals(m.getName()) && m.getParameterCount() == 1) {
                try {
                    m.invoke(lp, behavior);
                    return true;
                } catch (ReflectiveOperationException ignored) {
                    return false;
                }
            }
        }
        return false;
    }
}
