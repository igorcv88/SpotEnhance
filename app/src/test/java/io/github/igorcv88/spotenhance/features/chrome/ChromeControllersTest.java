package io.github.igorcv88.spotenhance.features.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.SurfaceView;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.concurrent.atomic.AtomicInteger;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.glass.BackdropCoordinator;
import io.github.igorcv88.spotenhance.glass.GlassRenderer;
import io.github.igorcv88.spotenhance.glass.GlassSurface;
import io.github.igorcv88.spotenhance.host.OriginalStateStore;

@RunWith(RobolectricTestRunner.class)
public final class ChromeControllersTest {

    @Test
    public void navbarControllerPreservesAllTabsClicksAndAccessibilityAndRestoresOriginalState() {
        Context ctx = RuntimeEnvironment.getApplication();
        FrameLayout windowRoot = new FrameLayout(ctx);
        View gradientView = new View(ctx);
        Drawable nativeGradient = new ColorDrawable(0xCC000000);
        gradientView.setBackground(nativeGradient);

        LinearLayout navBar = new LinearLayout(ctx);
        Drawable nativeNavBg = new ColorDrawable(0xFF121212);
        navBar.setBackground(nativeNavBg);

        // Include Home, Search, Library, Create, and Premium tabs — NONE may be removed or hidden!
        String[] tabs = {"Home", "Search", "Your Library", "Create", "Premium"};
        AtomicInteger clicks = new AtomicInteger();
        for (String tabName : tabs) {
            Button tab = new Button(ctx);
            tab.setText(tabName);
            tab.setContentDescription(tabName);
            tab.setOnClickListener(v -> clicks.incrementAndGet());
            navBar.addView(tab);
        }

        windowRoot.addView(gradientView);
        windowRoot.addView(navBar);
        windowRoot.layout(0, 0, 1080, 2400);
        gradientView.layout(0, 2000, 1080, 2400);
        navBar.layout(0, 2180, 1080, 2400);

        FeatureHealth health = new FeatureHealth();
        OriginalStateStore store = new OriginalStateStore();
        BackdropCoordinator coordinator = new BackdropCoordinator(windowRoot, health);
        GlassRenderer renderer = new GlassRenderer(health);
        ConfigSnapshot config = ConfigSnapshot.bootstrapDefault().toBuilder()
                .enabled(true)
                .effectsEnabled(true)
                .navbarGlass(true)
                .build();

        NavbarChromeController controller = new NavbarChromeController(store, coordinator, renderer, health);
        controller.bindNavigationBar(navBar, config);
        controller.bindGradientScrim(gradientView, config);

        assertTrue(navBar.getBackground() instanceof GlassSurface);
        assertNotSame("Decorative dark gradient must be separated from lens", nativeGradient, gradientView.getBackground());
        assertEquals("All 5 tabs including Create and Premium must remain intact", 5, navBar.getChildCount());

        for (int i = 0; i < navBar.getChildCount(); i++) {
            View child = navBar.getChildAt(i);
            assertEquals(View.VISIBLE, child.getVisibility());
            assertEquals(tabs[i], child.getContentDescription().toString());
            assertTrue(child.performClick());
        }
        assertEquals(5, clicks.get());

        // IME keyboard open -> suspends glass capture cleanly
        controller.onImeVisibilityChanged(navBar, true, config);
        assertTrue(controller.isImeSuspended(navBar));
        controller.onImeVisibilityChanged(navBar, false, config);
        assertFalse(controller.isImeSuspended(navBar));

        // Disable -> restores 100% original drawables
        controller.restoreAll();
        assertSame(nativeNavBg, navBar.getBackground());
        assertSame(nativeGradient, gradientView.getBackground());
    }

    @Test
    public void miniPlayerControllerAppliesGlassHandlesOpenCloseVideoFallbackAndFullRestore() {
        Context ctx = RuntimeEnvironment.getApplication();
        FrameLayout windowRoot = new FrameLayout(ctx);
        FrameLayout miniBar = new FrameLayout(ctx);
        Drawable nativeCardBg = new ColorDrawable(0xFF282430);
        miniBar.setBackground(nativeCardBg);

        Button playPause = new Button(ctx);
        playPause.setContentDescription("Play");
        AtomicInteger playClicks = new AtomicInteger();
        playPause.setOnClickListener(v -> playClicks.incrementAndGet());
        miniBar.addView(playPause);

        windowRoot.addView(miniBar);
        windowRoot.layout(0, 0, 1080, 2400);
        miniBar.layout(24, 2000, 1056, 2168);

        FeatureHealth health = new FeatureHealth();
        OriginalStateStore store = new OriginalStateStore();
        BackdropCoordinator coordinator = new BackdropCoordinator(windowRoot, health);
        GlassRenderer renderer = new GlassRenderer(health);
        ConfigSnapshot config = ConfigSnapshot.bootstrapDefault().toBuilder()
                .enabled(true)
                .effectsEnabled(true)
                .miniPlayerGlass(true)
                .build();

        MiniPlayerChromeController controller = new MiniPlayerChromeController(store, coordinator, renderer, health);
        controller.bindMiniPlayer(miniBar, config);
        assertTrue(miniBar.getBackground() instanceof GlassSurface);
        assertTrue(playPause.performClick());
        assertEquals(1, playClicks.get());

        // Open/close cycle (GONE -> VISIBLE): zero orphan views in windowRoot
        miniBar.setVisibility(View.GONE);
        controller.onVisibilityChanged(miniBar, config);
        miniBar.setVisibility(View.VISIBLE);
        controller.onVisibilityChanged(miniBar, config);
        assertEquals("Zero extra/orphan views added to windowRoot", 1, windowRoot.getChildCount());
        assertTrue(miniBar.getBackground() instanceof GlassSurface);

        // Video surface becomes visible inside mini-player -> falls back to native background
        SurfaceView video = new SurfaceView(ctx);
        video.setVisibility(View.VISIBLE);
        miniBar.addView(video);
        video.layout(12, 12, 180, 108);
        controller.refresh(miniBar, config);
        assertSame("Visible VideoSurfaceView must fall back to native background",
                nativeCardBg, miniBar.getBackground());

        // Video hidden again -> glass resumes
        video.setVisibility(View.GONE);
        controller.refresh(miniBar, config);
        assertTrue(miniBar.getBackground() instanceof GlassSurface);

        // Restore all -> back to exact native background
        controller.restoreAll();
        assertSame(nativeCardBg, miniBar.getBackground());
    }

    @Test
    public void miniPlayerClipsSquareCoverToCircleAndRestoresOnVideoOrRelease() {
        Context ctx = RuntimeEnvironment.getApplication();
        FrameLayout windowRoot = new FrameLayout(ctx);
        FrameLayout miniBar = new FrameLayout(ctx);
        miniBar.setBackground(new ColorDrawable(0xFF282430));

        android.widget.ImageView cover = new android.widget.ImageView(ctx);
        miniBar.addView(cover);
        windowRoot.addView(miniBar);
        windowRoot.layout(0, 0, 1080, 2400);
        miniBar.layout(24, 2000, 1056, 2168);
        cover.layout(16, 16, 152, 152);

        FeatureHealth health = new FeatureHealth();
        OriginalStateStore store = new OriginalStateStore();
        BackdropCoordinator coordinator = new BackdropCoordinator(windowRoot, health);
        GlassRenderer renderer = new GlassRenderer(health);
        ConfigSnapshot config = ConfigSnapshot.bootstrapDefault().toBuilder()
                .enabled(true)
                .effectsEnabled(true)
                .miniPlayerGlass(true)
                .build();

        MiniPlayerChromeController controller = new MiniPlayerChromeController(store, coordinator, renderer, health);
        controller.bindMiniPlayer(miniBar, config);

        assertTrue("cover must be clipped to circular outline", cover.getClipToOutline());
        android.graphics.Outline outline = new android.graphics.Outline();
        cover.getOutlineProvider().getOutline(cover, outline);
        assertFalse(outline.isEmpty());
        assertEquals(68f, outline.getRadius(), 0.5f);

        SurfaceView video = new SurfaceView(ctx);
        miniBar.addView(video);
        video.layout(12, 12, 180, 108);
        controller.refresh(miniBar, config);
        assertFalse("video fallback restores cover outline", cover.getClipToOutline());

        video.setVisibility(View.GONE);
        controller.refresh(miniBar, config);
        assertTrue(cover.getClipToOutline());

        controller.restoreAll();
        assertFalse("restoreAll clears circular cover clip", cover.getClipToOutline());
    }
}
