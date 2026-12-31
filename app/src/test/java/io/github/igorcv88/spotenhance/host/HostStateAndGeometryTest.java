package io.github.igorcv88.spotenhance.host;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RunWith(RobolectricTestRunner.class)
public final class HostStateAndGeometryTest {

    @Test
    public void originalStateStoreCapturesReplaysAndRestoresExactViewState() {
        Context ctx = RuntimeEnvironment.getApplication();
        View view = new View(ctx);
        Drawable initialBg = new ColorDrawable(0xFF121212);
        ColorStateList initialTint = ColorStateList.valueOf(0xFF1DB954);
        view.setBackground(initialBg);
        view.setBackgroundTintList(initialTint);
        view.setPadding(8, 10, 12, 14);
        view.setClipToOutline(true);

        OriginalStateStore store = new OriginalStateStore();
        store.captureIfAbsent(view);
        store.recordComposeColor(view, 0xFF18181800000000L);
        store.recordGradientColors(view, Color.TRANSPARENT, 0xFF000000);

        // Decorate view with glass placeholder
        view.setBackground(new ColorDrawable(Color.TRANSPARENT));
        view.setBackgroundTintList(null);

        // Native host updates background while glass is active -> replayed into stored baseline
        Drawable updatedNativeBg = new ColorDrawable(0xFF282828);
        store.updateNativeBackground(view, updatedNativeBg);

        assertTrue(store.restore(view));
        assertSame(updatedNativeBg, view.getBackground());
        assertEquals(initialTint, view.getBackgroundTintList());
        assertEquals(8, view.getPaddingLeft());
        assertEquals(14, view.getPaddingBottom());
        assertTrue(view.getClipToOutline());
    }

    @Test
    public void viewTreeAdapterComputesGeometryAndExcludesForegroundGlassHostsFromBackdrop() {
        Context ctx = RuntimeEnvironment.getApplication();
        FrameLayout root = new FrameLayout(ctx);
        View feedContent = new View(ctx);
        FrameLayout miniPlayer = new FrameLayout(ctx);
        View miniButton = new View(ctx);
        miniPlayer.addView(miniButton);
        FrameLayout navBar = new FrameLayout(ctx);

        root.addView(feedContent);
        root.addView(miniPlayer);
        root.addView(navBar);

        root.layout(0, 0, 1080, 2400);
        feedContent.layout(0, 0, 1080, 2400);
        miniPlayer.layout(24, 2000, 1056, 2160);
        miniButton.layout(900, 20, 1000, 120);
        navBar.layout(0, 2160, 1080, 2400);

        Set<View> activeHosts = new HashSet<>(Arrays.asList(miniPlayer, navBar));
        Rect captureWindowRect = new Rect(0, 1960, 1080, 2400);

        List<View> sampleable = ViewTreeAdapter.collectBackdropViews(root, captureWindowRect, activeHosts);
        assertTrue(sampleable.contains(feedContent));
        assertFalse("Mini-player must never reflect itself in backdrop", sampleable.contains(miniPlayer));
        assertFalse("Mini-player child controls must never reflect in backdrop", sampleable.contains(miniButton));
        assertFalse("Navbar must never reflect itself in backdrop", sampleable.contains(navBar));

        // Verify RTL + translation + scroll coordinate mapping
        miniPlayer.setTranslationX(-12f);
        miniPlayer.setTranslationY(6f);
        miniPlayer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ViewTreeAdapter.SurfaceGeometry geo = ViewTreeAdapter.captureGeometry(miniPlayer, 3.0f, 48, 0);
        assertTrue(geo.isRtl);
        assertEquals(12, geo.windowRect.left);
        assertEquals(2006, geo.windowRect.top);
        assertEquals(48, geo.bottomSystemInsetPx);
    }

    @Test
    public void mediaSurfacePolicyDetectsVisibleSurfaceViewAndFallsBackSafely() {
        Context ctx = RuntimeEnvironment.getApplication();
        FrameLayout container = new FrameLayout(ctx);
        container.layout(0, 0, 1080, 200);

        assertEquals(MediaSurfacePolicy.Mode.SAMPLEABLE_CONTENT,
                MediaSurfacePolicy.classifySubtree(container, Collections.emptySet()));

        SurfaceView videoSurface = new SurfaceView(ctx);
        videoSurface.setVisibility(View.VISIBLE);
        container.addView(videoSurface);
        videoSurface.layout(16, 16, 160, 106);

        assertEquals(MediaSurfacePolicy.Mode.ACTIVE_VIDEO_SURFACE,
                MediaSurfacePolicy.classifySubtree(container, Collections.emptySet()));

        videoSurface.setVisibility(View.GONE);
        assertEquals(MediaSurfacePolicy.Mode.SAMPLEABLE_CONTENT,
                MediaSurfacePolicy.classifySubtree(container, Collections.emptySet()));
    }
}
