package androidx.coordinatorlayout.widget;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import com.google.android.material.appbar.AppBarLayout;

/** Test double simulating CoordinatorLayout + AppBarLayout.ScrollingViewBehavior positioning. */
public class CoordinatorLayout extends FrameLayout {

    public static class LayoutParams extends FrameLayout.LayoutParams {
        private Object behavior;

        public LayoutParams(int width, int height) {
            super(width, height);
        }

        public Object getBehavior() {
            return behavior;
        }

        public void setBehavior(Object behavior) {
            this.behavior = behavior;
        }
    }

    public CoordinatorLayout(Context context) {
        super(context);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        View appBar = null;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child instanceof AppBarLayout) {
                appBar = child;
                break;
            }
        }
        if (appBar == null) return;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child == appBar) continue;
            if (child.getLayoutParams() instanceof LayoutParams lp
                    && lp.getBehavior() instanceof AppBarLayout.ScrollingViewBehavior) {
                int y = appBar.getBottom() + lp.topMargin;
                child.layout(child.getLeft(), y, child.getRight(), y + child.getMeasuredHeight());
            }
        }
    }
}
