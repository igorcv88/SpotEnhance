package io.github.igorcv88.spotenhance.features.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ScrollView;

import com.spotify.mainlayout.ui.view.containers.MainLayoutContentContainerView;
import com.spotify.music.SpotifyMainActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.GraphicsMode;

import java.util.concurrent.atomic.AtomicInteger;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.bootstrap.PageLifecycle;
import io.github.igorcv88.spotenhance.glass.BackdropCoordinator;
import io.github.igorcv88.spotenhance.glass.BackdropSource;
import io.github.igorcv88.spotenhance.glass.GlassRenderer;
import io.github.igorcv88.spotenhance.glass.GlassSurface;
import io.github.igorcv88.spotenhance.host.OriginalStateStore;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;
import io.github.igorcv88.spotenhance.host.VisualHost;
import io.github.igorcv88.spotenhance.telemetry.FrameMetrics;

@RunWith(RobolectricTestRunner.class)
public final class ChromeRegressionTest {

    private static ConfigSnapshot enabled() {
        return ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();
    }

    private static Context ctx() { return RuntimeEnvironment.getApplication(); }

    private static MiniPlayerChromeController miniController(View root, OriginalStateStore store) {
        FeatureHealth health = new FeatureHealth();
        return new MiniPlayerChromeController(store, new BackdropCoordinator(root, health),
                new GlassRenderer(health), health);
    }

    @Test
    public void hostBackgroundSetWhileGlassActiveSurvivesRestore() {
        FrameLayout root = new FrameLayout(ctx());
        FrameLayout mini = new FrameLayout(ctx());
        root.addView(mini);
        root.layout(0, 0, 1080, 2400);
        mini.layout(0, 2000, 1080, 2160);
        mini.setBackground(new ColorDrawable(0xFF111111));

        MiniPlayerChromeController controller = miniController(root, new OriginalStateStore());
        controller.bindMiniPlayer(mini, enabled());
        Drawable nextTrackColor = new ColorDrawable(0xFF553311);
        mini.setBackground(nextTrackColor);
        controller.refresh(mini, enabled());
        assertTrue(mini.getBackground() instanceof GlassSurface);

        controller.restoreAll();
        assertSame(nextTrackColor, mini.getBackground());
    }

    @Test
    public void restoreKeepsHostAlphaItNeverChanged() {
        View view = new View(ctx());
        OriginalStateStore store = new OriginalStateStore();
        store.captureIfAbsent(view);
        view.setAlpha(0.25f);
        view.setElevation(7f);
        store.restore(view);
        assertEquals(0.25f, view.getAlpha(), 0f);
        assertEquals(7f, view.getElevation(), 0f);
    }

    @Test
    public void navbarBindingKeepsHostInsetsListener() {
        FrameLayout root = new FrameLayout(ctx());
        FrameLayout nav = new FrameLayout(ctx());
        root.addView(nav);
        AtomicInteger hostCalls = new AtomicInteger();
        nav.setOnApplyWindowInsetsListener((v, insets) -> {
            hostCalls.incrementAndGet();
            return insets;
        });
        FeatureHealth health = new FeatureHealth();
        new NavbarChromeController(new OriginalStateStore(), new BackdropCoordinator(root, health),
                new GlassRenderer(health), health).bindNavigationBar(nav, enabled());

        nav.dispatchApplyWindowInsets(new WindowInsets.Builder().build());
        assertEquals(1, hostCalls.get());
    }

    @Test
    public void unchangedConfigDoesNotInvalidateTheLensAgain() {
        FeatureHealth health = new FeatureHealth();
        GlassSurface surface = new GlassSurface("navbar", null, new GlassRenderer(health));
        AtomicInteger invalidations = new AtomicInteger();
        surface.setCallback(new Drawable.Callback() {
            @Override public void invalidateDrawable(Drawable who) { invalidations.incrementAndGet(); }
            @Override public void scheduleDrawable(Drawable who, Runnable what, long when) {}
            @Override public void unscheduleDrawable(Drawable who, Runnable what) {}
        });
        surface.updateConfig(enabled(), 3f, 24f, true);
        surface.updateConfig(enabled(), 3f, 24f, true);
        assertEquals(1, invalidations.get());
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void backdropPaintHonoursAncestorBackgroundAndContainerScroll() {
        FrameLayout root = new FrameLayout(ctx());
        root.setBackgroundColor(Color.GREEN);
        ScrollView scroller = new ScrollView(ctx());
        FrameLayout content = new FrameLayout(ctx());
        View stripe = new View(ctx());
        stripe.setBackgroundColor(Color.RED);
        content.addView(stripe);
        scroller.addView(content);
        FrameLayout nav = new FrameLayout(ctx());
        root.addView(scroller);
        root.addView(nav);
        root.layout(0, 0, 100, 100);
        scroller.layout(0, 0, 100, 60);
        content.layout(0, 0, 100, 200);
        stripe.layout(0, 40, 100, 50);
        nav.layout(0, 80, 100, 100);
        scroller.scrollTo(0, 20);

        Bitmap out = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        BackdropSource.paintRegion(new Canvas(out), new Rect(0, 0, 100, 100),
                ViewTreeAdapter.collectBackdropLayers(root, new Rect(0, 0, 100, 100),
                        java.util.Collections.singleton(nav)));

        assertEquals("scrolled stripe", Color.RED, out.getPixel(50, 25));
        assertEquals("window background behind uncovered area", Color.GREEN, out.getPixel(50, 90));
    }

    @Test
    public void lensReservationsNeverExceedSixteenMiB() {
        FrameLayout root = new FrameLayout(ctx());
        BackdropCoordinator coordinator = new BackdropCoordinator(root, new FeatureHealth());
        View a = new View(ctx());
        View b = new View(ctx());
        View c = new View(ctx());
        long sixMiB = 6L * 1024 * 1024;
        assertTrue(coordinator.tryReserveLens(a, sixMiB));
        assertTrue(coordinator.tryReserveLens(b, sixMiB));
        assertTrue("same host may re-reserve", coordinator.tryReserveLens(b, sixMiB));
        org.junit.Assert.assertFalse(coordinator.tryReserveLens(c, sixMiB));
        coordinator.registerGlassHost("x", a);
        coordinator.unregisterGlassHost(a);
        assertTrue(coordinator.tryReserveLens(c, sixMiB));
        assertTrue(coordinator.reservedBytes() <= BackdropCoordinator.MAX_GPU_BUDGET_BYTES);
    }

    @Test
    public void throwingListenerNeverReachesTheHost() {
        PageLifecycle lifecycle = new PageLifecycle();
        AtomicInteger delivered = new AtomicInteger();
        lifecycle.addListener(new PageLifecycle.Listener() {
            @Override public void onActivityResumed(Activity activity) { throw new IllegalStateException("boom"); }
        });
        lifecycle.addListener(new PageLifecycle.Listener() {
            @Override public void onActivityResumed(Activity activity) { delivered.incrementAndGet(); }
        });
        lifecycle.onActivityResumed(Robolectric.buildActivity(Activity.class).setup().get());
        assertEquals(1, delivered.get());
    }

    @Test
    public void hostColorHookReusesTheWindowSessionSurfaceAndRestoresLatestHostColor() {
        SpotifyMainActivity activity = Robolectric.buildActivity(SpotifyMainActivity.class).setup().get();
        MainLayoutContentContainerView mini = new MainLayoutContentContainerView(activity);
        mini.setId(io.github.igorcv88.spotenhance.R.id.now_playing_bar_layout);
        mini.setBackgroundColor(0xFF101010);
        activity.setContentView(mini, new FrameLayout.LayoutParams(600, 100));

        VisualHost host = new VisualHost(new FeatureHealth(), new FrameMetrics(), enabled());
        host.onActivityResumed(activity);
        Drawable sessionSurface = mini.getBackground();
        assertTrue(sessionSurface instanceof GlassSurface);

        mini.setBackgroundColor(0xFF224466);
        host.onHostMiniBackgroundChanged(mini);
        assertSame(sessionSurface, mini.getBackground());

        host.onActivityStopped(activity);
        assertEquals(0xFF224466, ((ColorDrawable) mini.getBackground()).getColor());
    }

    /** On the first opening the frame exists before the card, which then hid the glass. */
    @Test
    public void theCardGetsTheGlassEvenWhenItsFrameWasThereFirst() {
        SpotifyMainActivity activity = Robolectric.buildActivity(SpotifyMainActivity.class).setup().get();
        MainLayoutContentContainerView frame = new MainLayoutContentContainerView(activity);
        frame.setId(io.github.igorcv88.spotenhance.R.id.now_playing_view_container);
        activity.setContentView(frame, new FrameLayout.LayoutParams(600, 192));
        VisualHost host = new VisualHost(new FeatureHealth(), new FrameMetrics(), enabled());
        host.onActivityResumed(activity);
        host.onHostMiniBackgroundChanged(frame);
        org.junit.Assert.assertFalse(frame.getBackground() instanceof GlassSurface);

        FrameLayout card = new FrameLayout(activity);
        card.setId(io.github.igorcv88.spotenhance.R.id.now_playing_bar_layout);
        Drawable black = new ColorDrawable(0xFF101010);
        card.setBackground(black);
        frame.addView(card, new FrameLayout.LayoutParams(600, 168));
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();

        assertTrue(card.getBackground() instanceof GlassSurface);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) frame.getLayoutParams();
        assertTrue(params.leftMargin > 0 && params.leftMargin == params.rightMargin);
        host.onActivityStopped(activity);
        assertSame(black, card.getBackground());
        assertEquals(0, ((FrameLayout.LayoutParams) frame.getLayoutParams()).leftMargin);
    }

    @Test
    public void navigationBarFloatsAndReturnsToItsPlace() {
        SpotifyMainActivity activity = Robolectric.buildActivity(SpotifyMainActivity.class).setup().get();
        FrameLayout nav = new FrameLayout(activity);
        nav.setId(io.github.igorcv88.spotenhance.R.id.navigation_bar);
        activity.setContentView(nav, new FrameLayout.LayoutParams(600, 144));
        VisualHost host = new VisualHost(new FeatureHealth(), new FrameMetrics(), enabled());
        host.onActivityResumed(activity);
        for (int i = 0; i < 5; i++) activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();

        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) nav.getLayoutParams();
        assertTrue(params.leftMargin > 0 && params.bottomMargin > 0);
        int padding = nav.getPaddingTop();
        assertTrue(padding > 0 && padding == nav.getPaddingBottom());

        host.onActivityStopped(activity);
        assertEquals(0, params.leftMargin + params.rightMargin + params.bottomMargin);
        assertEquals(0, nav.getPaddingTop() + nav.getPaddingLeft());
    }

    @Test
    public void sharedContainerClassAloneIsNotTreatedAsTheMiniPlayer() {
        // Spotify reuses this class for the navigation bar, banners and agent containers.
        SpotifyMainActivity activity = Robolectric.buildActivity(SpotifyMainActivity.class).setup().get();
        MainLayoutContentContainerView banner = new MainLayoutContentContainerView(activity);
        Drawable nativeBackground = new ColorDrawable(0xFF101010);
        banner.setBackground(nativeBackground);
        activity.setContentView(banner, new FrameLayout.LayoutParams(600, 100));

        VisualHost host = new VisualHost(new FeatureHealth(), new FrameMetrics(), enabled());
        host.onActivityResumed(activity);
        host.onHostMiniBackgroundChanged(banner);

        assertSame(nativeBackground, banner.getBackground());
    }

    @Test
    public void restoringANativeDrawableKeepsTheHostsPadding() {
        android.graphics.drawable.GradientDrawable padded = new android.graphics.drawable.GradientDrawable();
        padded.setPadding(2, 2, 2, 2);
        View view = new View(ctx());
        view.setBackground(padded);
        view.setPadding(20, 21, 22, 23);

        OriginalStateStore store = new OriginalStateStore();
        store.decorate(view, new ColorDrawable(0));
        store.restore(view);

        assertSame(padded, view.getBackground());
        assertEquals(20, view.getPaddingLeft());
        assertEquals(23, view.getPaddingBottom());
    }
}
