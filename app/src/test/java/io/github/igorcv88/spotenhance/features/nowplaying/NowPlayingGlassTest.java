package io.github.igorcv88.spotenhance.features.nowplaying;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;

import com.spotify.nowplaying.musicinstallation.NowPlayingActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import io.github.igorcv88.spotenhance.R;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.glass.GlassSurface;

@RunWith(RobolectricTestRunner.class)
public final class NowPlayingGlassTest {
    private static final ConfigSnapshot ON =
            ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();

    private NowPlayingActivity activity;
    private FrameLayout root;
    private FrameLayout footer;
    private FrameLayout controls;
    private FrameLayout sticky;
    private final Drawable footerNative = new ColorDrawable(0x33000000);

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(NowPlayingActivity.class).setup().get();
        root = new FrameLayout(activity);
        sticky = child(R.id.revised_template_sticky_header, null);
        controls = child(R.id.playback_controls_container, null);
        footer = child(R.id.revised_template_overlay_footer, footerNative);
        activity.setContentView(root);
    }

    private FrameLayout child(int id, Drawable background) {
        FrameLayout view = new FrameLayout(activity);
        view.setId(id);
        view.setBackground(background);
        root.addView(view, new FrameLayout.LayoutParams(600, 80));
        return view;
    }

    private void frame() {
        View decor = activity.getWindow().getDecorView();
        decor.getViewTreeObserver().dispatchOnGlobalLayout();
        decor.getViewTreeObserver().dispatchOnPreDraw();
    }

    @Test
    public void headerControlsAndFooterBecomeGlassAndAreRestoredOnPause() {
        ExpandedNowPlayingController controller = new ExpandedNowPlayingController(ON, false);
        controller.onActivityResumed(activity);
        frame();

        assertTrue(sticky.getBackground() instanceof GlassSurface);
        assertTrue(controls.getBackground() instanceof GlassSurface);
        assertTrue(footer.getBackground() instanceof GlassSurface);

        controller.onActivityPaused(activity);
        assertNull(sticky.getBackground());
        assertNull(controls.getBackground());
        assertSame(footerNative, footer.getBackground());
    }

    @Test
    public void videoKeepsNowPlayingChromeNative() {
        ExpandedNowPlayingController controller = new ExpandedNowPlayingController(ON, false);
        controller.onActivityResumed(activity);
        frame();
        root.addView(new SurfaceView(activity), new FrameLayout.LayoutParams(600, 300));
        root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 600, 800);
        frame();

        assertSame(footerNative, footer.getBackground());
        controller.onActivityPaused(activity);
    }
}
