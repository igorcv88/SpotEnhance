package com.google.android.material.appbar;

/** Test double carrying the Material app bar class name. */
public class AppBarLayout extends android.widget.FrameLayout {
    public static class ScrollingViewBehavior {}

    private int totalScrollRange;

    public AppBarLayout(android.content.Context context) { super(context); }

    public int getTotalScrollRange() { return totalScrollRange; }

    public void setTotalScrollRange(int range) { this.totalScrollRange = range; }
}
