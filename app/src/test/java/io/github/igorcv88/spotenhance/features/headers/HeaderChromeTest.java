package io.github.igorcv88.spotenhance.features.headers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;

import androidx.compose.ui.platform.ComposeView;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.AppBarLayout;
import com.spotify.music.SpotifyMainActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import io.github.igorcv88.spotenhance.R;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.glass.GlassSurface;
import io.github.igorcv88.spotenhance.host.VisualHost;
import io.github.igorcv88.spotenhance.telemetry.FrameMetrics;

@RunWith(RobolectricTestRunner.class)
public final class HeaderChromeTest {
    private static final ConfigSnapshot ON =
            ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();

    private SpotifyMainActivity activity;
    private FrameLayout root;
    private VisualHost host;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(SpotifyMainActivity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
    }

    private static ColorDrawable solid() { return new ColorDrawable(0xFF121212); }

    private <T extends View> T add(android.view.ViewGroup parent, T view, int id, Drawable bg,
            int height) {
        view.setId(id);
        view.setBackground(bg);
        parent.addView(view, new FrameLayout.LayoutParams(1080, height));
        return view;
    }

    private void resume(ConfigSnapshot config) {
        layout();
        host = new VisualHost(new FeatureHealth(), new FrameMetrics(), config);
        host.onActivityResumed(activity);
    }

    private void layout() {
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2400);
    }

    private void frame() {
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();
    }

    private void scroll() {
        // The framework's own scroll dispatch is not part of the public SDK.
        org.robolectric.util.ReflectionHelpers.callInstanceMethod(
                activity.getWindow().getDecorView().getViewTreeObserver(), "dispatchOnScrollChanged");
    }

    @Test
    public void libraryListScrollsUnderBarWithoutMovingItsFirstItemAndRestores() {
        Drawable nativePage = solid();
        root.setBackground(nativePage);
        AppBarLayout bar = add(root, new AppBarLayout(activity), View.generateViewId(), null, 120);
        RecyclerView list = add(root, new RecyclerView(activity), View.generateViewId(), null, 2000);
        ((FrameLayout.LayoutParams) list.getLayoutParams()).topMargin = 120;
        list.setPadding(8, 16, 8, 22);
        list.setClipToPadding(true);
        resume(ON);
        layout();
        frame();
        scroll();
        assertTrue(bar.getBackground() instanceof GlassSurface);
        assertEquals(0, list.getTop());
        assertEquals(136, list.getPaddingTop());
        assertEquals(2120, list.getBottom());
        assertFalse(list.getClipToPadding());
        assertEquals(0xff000000, ((ColorDrawable) root.getBackground()).getColor());
        host.onActivityStopped(activity);
        layout();
        assertEquals(120, list.getTop());
        assertEquals(16, list.getPaddingTop());
        assertEquals(22, list.getPaddingBottom());
        assertTrue(list.getClipToPadding());
        assertSame(nativePage, root.getBackground());
    }

    @Test
    public void overlayDoesNotDoubleInsetListOrRecolorArtwork() {
        ColorDrawable artwork = new ColorDrawable(0xff192b24);
        RecyclerView list = add(root, new RecyclerView(activity), View.generateViewId(), artwork, 2000);
        list.setPadding(0, 120, 0, 10);
        add(root, new FrameLayout(activity), R.id.toolbar_wrapper, solid(), 120);
        resume(ON);
        scroll();
        assertSame(artwork, list.getBackground());
        assertEquals(120, list.getPaddingTop());
        assertEquals(0, ((FrameLayout.LayoutParams) list.getLayoutParams()).topMargin);
        host.onActivityStopped(activity);
    }

    @Test
    public void searchAppBarBecomesGlassAndStopRestoresIt() {
        Drawable nativeBar = solid();
        AppBarLayout bar = add(root, new AppBarLayout(activity), R.id.browse_app_bar, nativeBar, 120);
        resume(ON);

        assertTrue(bar.getBackground() instanceof GlassSurface);
        host.onActivityStopped(activity);
        assertSame(nativeBar, bar.getBackground());
    }

    @Test
    public void collapsingToolbarIsGlassOnlyWhileCollapsed() {
        AppBarLayout appBar = add(root, new AppBarLayout(activity), View.generateViewId(), solid(), 600);
        FrameLayout toolbar = add(appBar, new FrameLayout(activity), R.id.toolbar, null, 100);
        resume(ON);
        assertFalse("expanded artwork header stays native",
                toolbar.getBackground() instanceof GlassSurface);

        appBar.offsetTopAndBottom(-500);
        scroll();
        assertTrue(toolbar.getBackground() instanceof GlassSurface);

        appBar.offsetTopAndBottom(500);
        scroll();
        assertEquals(null, toolbar.getBackground());
    }

    @Test
    public void cardsComposeContentAndOversizedBarsStayNative() {
        RecyclerView list = add(root, new RecyclerView(activity), View.generateViewId(), null, 1000);
        Drawable card = solid();
        FrameLayout cardToolbar = add(list, new FrameLayout(activity), R.id.toolbar, card, 100);
        ComposeView compose = add(root, new ComposeView(activity), View.generateViewId(), null, 600);
        Drawable hosted = solid();
        FrameLayout composeChild = add(compose, new FrameLayout(activity), R.id.toolbar, hosted, 100);
        Drawable huge = solid();
        AppBarLayout hero = add(root, new AppBarLayout(activity), R.id.app_bar, huge, 1400);
        resume(ON);

        assertSame(card, cardToolbar.getBackground());
        assertSame(hosted, composeChild.getBackground());
        assertSame(huge, hero.getBackground());
    }

    @Test
    public void switchingTabsReleasesTheOutgoingHeader() {
        FrameLayout home = add(root, new FrameLayout(activity), View.generateViewId(), null, 800);
        Drawable homeBg = solid();
        AppBarLayout homeBar = add(home, new AppBarLayout(activity), R.id.app_bar, homeBg, 120);
        resume(ON);

        for (int i = 0; i < 20; i++) {
            home.setVisibility(View.GONE);
            frame();
            assertSame(homeBg, homeBar.getBackground());
            home.setVisibility(View.VISIBLE);
            layout();
            frame();
            assertTrue(homeBar.getBackground() instanceof GlassSurface);
        }
        root.removeView(home);
        assertSame(homeBg, homeBar.getBackground());
    }

    @Test
    public void headerKillSwitchLeavesHeadersNativeWhileBottomChromeStaysOn() {
        Drawable nativeBar = solid();
        AppBarLayout bar = add(root, new AppBarLayout(activity), R.id.browse_app_bar, nativeBar, 120);
        Drawable nativeNav = solid();
        FrameLayout nav = add(root, new FrameLayout(activity), R.id.navigation_bar, nativeNav, 200);
        resume(ON.toBuilder().headerGlass(false).build());

        assertSame(nativeBar, bar.getBackground());
        assertTrue(nav.getBackground() instanceof GlassSurface);
    }

    @Test
    public void staticCoordinatorLayoutClearsScrollingBehaviorForUnderlapAndRestores() {
        androidx.coordinatorlayout.widget.CoordinatorLayout coord =
                new androidx.coordinatorlayout.widget.CoordinatorLayout(activity);
        root.addView(coord, new FrameLayout.LayoutParams(1080, 2400));
        activity.getWindow().getDecorView().setBackground(new ColorDrawable(0xFF121212));

        AppBarLayout bar = new AppBarLayout(activity);
        bar.setId(R.id.browse_app_bar);
        bar.setTotalScrollRange(0);
        coord.addView(bar, new androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams(1080, 120));

        RecyclerView list = new RecyclerView(activity);
        androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams lp =
                new androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams(1080, 2000);
        AppBarLayout.ScrollingViewBehavior behavior = new AppBarLayout.ScrollingViewBehavior();
        lp.setBehavior(behavior);
        list.setPadding(0, 12, 0, 10);
        list.setClipToPadding(true);
        coord.addView(list, lp);

        resume(ON);
        layout();
        frame();

        assertTrue(bar.getBackground() instanceof GlassSurface);
        assertEquals(null, lp.getBehavior());
        assertEquals(0, list.getTop());
        assertEquals(132, list.getPaddingTop());
        assertFalse(list.getClipToPadding());
        assertEquals(0xFF000000, ((ColorDrawable) coord.getBackground()).getColor());

        host.onActivityStopped(activity);
        layout();
        assertSame(behavior, lp.getBehavior());
        assertEquals(120, list.getTop());
        assertEquals(12, list.getPaddingTop());
        assertTrue(list.getClipToPadding());
        assertEquals(null, coord.getBackground());
    }

    @Test
    public void collapsibleCoordinatorAppBarDoesNotJumpWithNegativeMargin() {
        androidx.coordinatorlayout.widget.CoordinatorLayout coord =
                new androidx.coordinatorlayout.widget.CoordinatorLayout(activity);
        root.addView(coord, new FrameLayout.LayoutParams(1080, 2400));

        AppBarLayout bar = new AppBarLayout(activity);
        bar.setId(R.id.app_bar);
        bar.setTotalScrollRange(120);
        coord.addView(bar, new androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams(1080, 120));

        RecyclerView list = new RecyclerView(activity);
        androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams lp =
                new androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams(1080, 2000);
        AppBarLayout.ScrollingViewBehavior behavior = new AppBarLayout.ScrollingViewBehavior();
        lp.setBehavior(behavior);
        list.setPadding(0, 16, 0, 0);
        coord.addView(list, lp);

        resume(ON);
        layout();
        frame();

        assertSame("scrolling behavior stays intact for collapsible bars", behavior, lp.getBehavior());
        assertEquals(0, lp.topMargin);
        assertEquals(16, list.getPaddingTop());
        host.onActivityStopped(activity);
    }

    @Test
    public void layoutIgnoringNegativeMarginRevertsPaddingWithoutLeavingAGap() {
        FrameLayout rigidParent = new FrameLayout(activity) {
            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                if (getChildCount() >= 2) {
                    getChildAt(0).layout(0, 0, right - left, 120);
                    getChildAt(1).layout(0, 120, right - left, bottom - top);
                }
            }
        };
        root.addView(rigidParent, new FrameLayout.LayoutParams(1080, 2400));
        add(rigidParent, new AppBarLayout(activity), R.id.app_bar, solid(), 120);
        RecyclerView list = add(rigidParent, new RecyclerView(activity), View.generateViewId(), null, 2000);
        list.setPadding(0, 16, 0, 0);
        list.setClipToPadding(true);

        resume(ON);
        layout();
        frame();

        assertEquals("padding reverted when parent ignored topMargin", 16, list.getPaddingTop());
        assertTrue(list.getClipToPadding());
        assertEquals(0, ((FrameLayout.LayoutParams) list.getLayoutParams()).topMargin);
        host.onActivityStopped(activity);
    }
}
