package io.github.igorcv88.spotenhance.glass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;

@RunWith(RobolectricTestRunner.class)
public final class BackdropAndGlassRendererTest {

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void sharedBackdropRecordsOncePerFrameForAdjacentChromeAndZeroTimesDuringIdle() {
        Context ctx = RuntimeEnvironment.getApplication();
        FrameLayout windowRoot = new FrameLayout(ctx);
        View feed = new View(ctx);
        FrameLayout mini = new FrameLayout(ctx);
        FrameLayout nav = new FrameLayout(ctx);
        windowRoot.addView(feed);
        windowRoot.addView(mini);
        windowRoot.addView(nav);

        windowRoot.layout(0, 0, 1080, 2400);
        feed.layout(0, 0, 1080, 2400);
        mini.layout(24, 1980, 1056, 2150);
        nav.layout(0, 2150, 1080, 2400);

        FeatureHealth health = new FeatureHealth();
        BackdropCoordinator coordinator = new BackdropCoordinator(windowRoot, health);
        coordinator.registerGlassHost("miniplayer", mini);
        coordinator.registerGlassHost("navbar", nav);

        Rect miniBounds = new Rect(24, 1980, 1056, 2150);
        Rect navBounds = new Rect(0, 2150, 1080, 2400);

        // Frame 1 (dirty = true): both miniplayer and navbar request backdrop in same vsync -> 1 shared recording
        SceneFrame f1Mini = coordinator.acquireSharedChromeFrame(miniBounds, 72, 100_000_000L, true);
        SceneFrame f1Nav = coordinator.acquireSharedChromeFrame(navBounds, 72, 100_000_000L, false);
        assertNotNull(f1Mini);
        assertNotNull(f1Nav);
        assertEquals(f1Mini.generation, f1Nav.generation);
        assertEquals(1L, coordinator.recordingCount());

        // Frames 2..10 (steady idle: dirty = false, geometry unchanged) -> ZERO extra recordings!
        for (int frame = 2; frame <= 10; frame++) {
            SceneFrame idleMini = coordinator.acquireSharedChromeFrame(miniBounds, 72, frame * 100_000_000L, false);
            SceneFrame idleNav = coordinator.acquireSharedChromeFrame(navBounds, 72, frame * 100_000_000L, false);
            assertEquals(f1Mini.generation, idleMini.generation);
            assertEquals(f1Nav.generation, idleNav.generation);
        }
        assertEquals("Steady idle must produce zero backdrop re-recordings", 1L, coordinator.recordingCount());

        // Frame 11: scroll/content dirty -> advances generation to 2
        SceneFrame scrolled = coordinator.acquireSharedChromeFrame(miniBounds, 72, 1_100_000_000L, true);
        assertEquals(2L, scrolled.generation);
        assertEquals(2L, coordinator.recordingCount());
    }

    @Test
    public void simultaneousGlassSurfacesUseIsolatedShadersAndEnforce16MiBGpuBudget() {
        Context ctx = RuntimeEnvironment.getApplication();
        FeatureHealth health = new FeatureHealth();
        FrameLayout root = new FrameLayout(ctx);
        root.layout(0, 0, 1080, 2400);
        BackdropCoordinator coordinator = new BackdropCoordinator(root, health);

        ConfigSnapshot active = ConfigSnapshot.bootstrapDefault().toBuilder()
                .enabled(true)
                .effectsEnabled(true)
                .build();

        GlassRenderer renderer = new GlassRenderer(health);
        GlassSurface navSurface = new GlassSurface("navbar", coordinator, renderer);
        GlassSurface miniSurface = new GlassSurface("miniplayer", coordinator, renderer);

        assertNotSame("Simultaneous lenses must never share mutable shader instances",
                navSurface.lensInstanceId(), miniSurface.lensInstanceId());

        // Draw onto a test canvas to verify clean execution & no crash
        Bitmap bmp = Bitmap.createBitmap(400, 120, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        navSurface.setBounds(0, 0, 400, 120);
        navSurface.updateConfig(active, 3.0f, 24f, true);
        navSurface.draw(canvas);

        // Enforce 16 MiB GPU offscreen cap (e.g., an absurd 4000x2000 = 32 MiB allocation is rejected)
        assertFalse(BackdropCoordinator.withinGpuBudget(4000, 2000, 0L));
        assertTrue(BackdropCoordinator.withinGpuBudget(1440, 420, 0L));
    }

    @Test
    public void frameSchedulerCancelsCallbacksCleanlyOnDetachAndStop() {
        Context ctx = RuntimeEnvironment.getApplication();
        View host = new View(ctx);
        FrameScheduler scheduler = new FrameScheduler();
        scheduler.attach(host, () -> {});
        assertTrue(scheduler.isAttached());

        scheduler.onHostStopped();
        assertFalse(scheduler.isActive());

        scheduler.detach();
        assertFalse(scheduler.isAttached());
    }
}
