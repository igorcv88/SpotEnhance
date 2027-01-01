package io.github.igorcv88.spotenhance.host;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.concurrent.atomic.AtomicInteger;

import io.github.igorcv88.spotenhance.R;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.features.chrome.MiniPlayerChromeController;
import io.github.igorcv88.spotenhance.glass.BackdropCoordinator;
import io.github.igorcv88.spotenhance.glass.FrameScheduler;
import io.github.igorcv88.spotenhance.glass.GlassRenderer;
import io.github.igorcv88.spotenhance.glass.GlassSurface;

/** Defects found while reviewing PRs B to F as one change. */
@RunWith(RobolectricTestRunner.class)
public final class ConsolidationReviewTest {
    private final ConfigSnapshot config =
            ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();
    private final FeatureHealth health = new FeatureHealth();
    private final OriginalStateStore store = new OriginalStateStore();
    private Context context;
    private FrameLayout root;
    private BackdropCoordinator coordinator;
    private MiniPlayerChromeController controller;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        root = new FrameLayout(context);
        root.layout(0, 0, 1080, 2400);
        coordinator = new BackdropCoordinator(root, health);
        controller = new MiniPlayerChromeController(
                store, coordinator, new GlassRenderer(health), health);
    }

    private FrameLayout child(FrameLayout parent, int id) {
        FrameLayout view = new FrameLayout(context);
        view.setId(id);
        parent.addView(view);
        view.layout(0, 0, 1000, 160);
        return view;
    }

    @Test
    public void restoreLeavesTheTintTheHostPutOnItsOwnDrawable() {
        AtomicInteger tintWrites = new AtomicInteger();
        Drawable tinted = new ColorDrawable(0xFF202020) {
            @Override public void setTintList(ColorStateList tint) { tintWrites.incrementAndGet(); }
        };
        View view = new View(context);
        view.setBackground(tinted);

        store.decorate(view, new ColorDrawable(0));
        store.applyNativeBackground(view);
        store.decorate(view, new ColorDrawable(0));
        store.restore(view);

        assertSame(tinted, view.getBackground());
        assertEquals("setBackgroundTintList(null) erases a drawable's own tint", 0, tintWrites.get());
    }

    @Test
    public void backgroundTheHostClearedStaysCleared() {
        View view = new View(context);
        view.setBackground(new ColorDrawable(0xFF202020));
        store.decorate(view, new ColorDrawable(0));
        view.setBackground(null);
        store.restore(view);
        assertNull(view.getBackground());
    }

    @Test
    public void reattachedHostKeepsReportingDamageUnlessItWasStopped() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout parent = new FrameLayout(activity);
        View host = new View(activity);
        parent.addView(host);
        activity.setContentView(parent);
        AtomicInteger damage = new AtomicInteger();
        FrameScheduler scheduler = new FrameScheduler();
        scheduler.attach(host, damage::incrementAndGet);

        parent.removeView(host);
        assertFalse(scheduler.isActive());
        parent.addView(host);
        assertTrue(scheduler.isActive());
        assertEquals(1, damage.get());

        scheduler.onHostStopped();
        parent.removeView(host);
        parent.addView(host);
        assertFalse("a stopped surface stays stopped", scheduler.isActive());
    }

    @Test
    public void miniPlayerOutlineFollowsTheHostCornerRadius() {
        FrameLayout mini = child(root, R.id.now_playing_bar_layout);
        controller.bindMiniPlayer(mini, config);
        controller.onHostBackgroundChanged(mini, 20f, config);

        Outline outline = new Outline();
        mini.getOutlineProvider().getOutline(mini, outline);
        float expected = 20f * context.getResources().getDisplayMetrics().density;
        assertEquals(expected, outline.getRadius(), 0.01f);
        assertEquals(expected, ((GlassSurface) mini.getBackground()).cornerRadiusPx(), 0.01f);
    }

    @Test
    public void videoFallbackReturnsTheNativeOutlineToo() {
        FrameLayout mini = child(root, R.id.now_playing_bar_layout);
        ViewOutlineProvider nativeOutline = mini.getOutlineProvider();
        controller.bindMiniPlayer(mini, config);
        assertTrue(mini.getClipToOutline());

        SurfaceView video = new SurfaceView(context);
        mini.addView(video);
        video.layout(0, 0, 100, 100);
        controller.refresh(mini, config);
        assertSame(nativeOutline, mini.getOutlineProvider());
        assertFalse(mini.getClipToOutline());

        video.setVisibility(View.GONE);
        controller.refresh(mini, config);
        assertTrue("glass clips again", mini.getClipToOutline());
        controller.restoreAll();
        assertSame(nativeOutline, mini.getOutlineProvider());
        assertFalse(mini.getClipToOutline());
    }

    @Test
    public void nestedMiniPlayerContainersShareOneLensWhicheverIsSeenFirst() {
        FrameLayout container = child(root, R.id.now_playing_mini_container);
        Drawable cardColor = new ColorDrawable(0xFF303030);
        container.setBackground(cardColor);
        FrameLayout bar = child(container, R.id.now_playing_bar_layout);

        controller.scanAndBindHierarchy(root, config);
        controller.onHostBackgroundChanged(container, null, config);
        for (int pass = 0; pass < 2; pass++) {
            assertTrue("the painted container is the lens", container.getBackground() instanceof GlassSurface);
            assertNull("the bar inside it is native again", bar.getBackground());
            assertEquals(1, coordinator.registeredHostViews().size());
            controller.scanAndBindHierarchy(root, config);
            controller.onHostBackgroundChanged(bar, null, config);
        }
        controller.restoreAll();
        assertSame(cardColor, container.getBackground());
    }

    @Test
    public void lensThatGetsNoBackdropGivesItsBudgetBack() {
        root.layout(0, 0, 3000, 3000);
        View host = new View(context);
        root.addView(host);
        host.layout(0, 0, 3000, 100);
        View far = new View(context);
        root.addView(far);
        far.layout(0, 2900, 3000, 3000);
        coordinator.registerGlassHost("x", host);
        coordinator.registerGlassHost("x", far);

        GlassSurface surface = new GlassSurface("x", coordinator, new GlassRenderer(health));
        surface.attachHostView(host);
        surface.updateConfig(config, 1f, 0f, true);
        surface.setBounds(0, 0, 3000, 100);
        surface.draw(new Canvas() {
            @Override public boolean isHardwareAccelerated() { return true; }
        });
        assertEquals("the 36 MB capture does not fit", 0L, coordinator.reservedBytes());
    }
}
