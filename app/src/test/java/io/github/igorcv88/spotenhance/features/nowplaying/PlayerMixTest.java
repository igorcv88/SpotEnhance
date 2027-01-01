package io.github.igorcv88.spotenhance.features.nowplaying;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.TransitionDrawable;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.spotify.nowplaying.musicinstallation.NowPlayingActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.GraphicsMode;

import java.time.Duration;
import java.util.ArrayDeque;

import io.github.igorcv88.spotenhance.R;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.features.mix.MixSignal;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class PlayerMixTest {
    private static final ConfigSnapshot ON =
            ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();
    private static final int WIDTH = 600;
    private static final int HEIGHT = 1300;

    private NowPlayingActivity activity;
    private FrameLayout page;
    private FrameLayout carousel;
    private ImageView first;
    private ImageView second;
    private View mixing;
    private final Drawable nativePage = new ColorDrawable(0xFF333333);
    private ExpandedNowPlayingController controller;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(NowPlayingActivity.class).setup().get();
        page = new FrameLayout(activity);
        page.setId(R.id.overlay_controls_layout);
        page.setBackground(nativePage);
        mixing = new View(activity);
        mixing.setId(R.id.mixing_gradient_view);
        mixing.setVisibility(View.GONE);
        page.addView(mixing, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        carousel = new FrameLayout(activity);
        carousel.setId(R.id.track_carousel);
        carousel.setClipChildren(false);
        page.addView(carousel, new FrameLayout.LayoutParams(WIDTH, 600));
        first = cover(50, Color.RED);
        second = cover(WIDTH + 50, Color.BLUE);
        activity.setContentView(page);
        controller = new ExpandedNowPlayingController(ON, false);
    }

    private static Bitmap bitmap(int color) {
        Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        return bitmap;
    }

    private ImageView cover(int left, int color) {
        ImageView view = new ImageView(activity);
        view.setImageDrawable(new BitmapDrawable(activity.getResources(), bitmap(color)));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(500, 500);
        params.leftMargin = left;
        carousel.addView(view, params);
        return view;
    }

    private void frame() {
        View decor = activity.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, WIDTH, HEIGHT);
        decor.getViewTreeObserver().dispatchOnGlobalLayout();
        decor.getViewTreeObserver().dispatchOnPreDraw();
    }

    /** Covers are read on another thread. */
    private void settle() throws InterruptedException {
        for (int i = 0; i < 40 && !(page.getBackground() instanceof PlayerBackdrop); i++) {
            frame();
            Thread.sleep(25);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        // The neighbour is read right after.
        Thread.sleep(150);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        frame();
    }

    private int colourAt(int y) {
        Bitmap out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        page.getBackground().setBounds(0, 0, WIDTH, HEIGHT);
        page.getBackground().draw(new Canvas(out));
        return out.getPixel(WIDTH / 2, y);
    }

    @Test
    public void coverFillsTheTopAndIsGivenBackOnPause() throws Exception {
        controller.onActivityResumed(activity);
        settle();

        assertTrue(page.getBackground() instanceof PlayerBackdrop);
        assertEquals(0, first.getTransitionAlpha(), 0);
        int top = colourAt(WIDTH / 2);
        int bottom = colourAt(HEIGHT - 20);
        assertTrue("the cover itself", Color.red(top) > 240 && Color.blue(top) < 20);
        assertTrue("its colour, darker, behind the controls", Color.red(bottom) > 90 && Color.red(bottom) < 200);

        controller.onActivityPaused(activity);
        assertSame(nativePage, page.getBackground());
        assertEquals(1, first.getTransitionAlpha(), 0);
        assertEquals(1, second.getTransitionAlpha(), 0);
    }

    @Test
    public void mixBlendsIntoTheNextCoverAndStaysThere() throws Exception {
        controller.onActivityResumed(activity);
        settle();
        PlayerBackdrop backdrop = (PlayerBackdrop) page.getBackground();
        PlayerArtwork red = backdrop.target();

        mixing.setVisibility(View.VISIBLE);
        frame();
        assertFalse("already on its way to the next cover", red.looksLike(backdrop.target()));
        assertEquals("Spotify's own animation is not drawn", 0, mixing.getTransitionAlpha(), 0);

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ExpandedNowPlayingController.MIX_BLEND_MS + 200));
        frame();
        PlayerArtwork blue = backdrop.target();
        assertTrue(Color.blue(colourAt(WIDTH / 2)) > 240);

        // The carousel still shows the old page for a moment after the mix.
        mixing.setVisibility(View.GONE);
        frame();
        assertSame(blue, backdrop.target());
        controller.onActivityPaused(activity);
    }

    @Test
    public void ourOwnMixBlendsAlthoughTheCarouselLosesItsNextPage() throws Exception {
        controller.onActivityResumed(activity);
        settle();
        PlayerBackdrop backdrop = (PlayerBackdrop) page.getBackground();
        PlayerArtwork red = backdrop.target();
        MixSignal.announce(4000, 8000);
        try {
            carousel.removeView(second);
            frame();
            assertSame("not heard yet", red, backdrop.target());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(4100));
            frame();
            assertFalse(red.looksLike(backdrop.target()));
        } finally {
            MixSignal.end();
            controller.onActivityPaused(activity);
        }
    }

    @Test
    public void aBrieflyMissingCoverDoesNotFlicker() throws Exception {
        controller.onActivityResumed(activity);
        settle();
        first.setImageDrawable(null);
        frame();
        assertTrue(page.getBackground() instanceof PlayerBackdrop);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ExpandedNowPlayingController.HOLD_MS + 10));
        frame();
        assertSame(nativePage, page.getBackground());
        controller.onActivityPaused(activity);
    }

    @Test
    public void playerStaysNativeWithoutAReadableCover() {
        first.setImageDrawable(new ColorDrawable(Color.GREEN));
        controller.onActivityResumed(activity);
        frame();
        assertSame(nativePage, page.getBackground());
        assertEquals(1, first.getTransitionAlpha(), 0);
        controller.onActivityPaused(activity);
    }

    @Test
    public void coversAreReadOnceAndOffTheFramePath() {
        ArrayDeque<Runnable> work = new ArrayDeque<>();
        ArtworkReader reader = new ArtworkReader(work::add, Runnable::run, () -> { });
        assertNull(reader.read(first));
        assertNull(reader.read(first));
        assertEquals(1, work.size());
        work.remove().run();
        PlayerArtwork read = reader.read(first);
        assertNotNull(read);

        // A crossfading image counts as the one it fades in.
        ImageView fading = new ImageView(activity);
        fading.setImageDrawable(new TransitionDrawable(new Drawable[]{
                new ColorDrawable(Color.BLUE), first.getDrawable()}));
        assertSame(read, reader.read(fading));
    }

    @Test
    public void theSameCoverInAnotherBitmapIsRecognised() {
        PlayerArtwork red = PlayerArtwork.of(bitmap(Color.RED), bitmap(Color.RED));
        assertTrue(red.looksLike(PlayerArtwork.of(bitmap(0xFFFC0202), bitmap(0xFFFC0202))));
        assertFalse(red.looksLike(PlayerArtwork.of(bitmap(Color.BLUE), bitmap(Color.BLUE))));
    }
}
