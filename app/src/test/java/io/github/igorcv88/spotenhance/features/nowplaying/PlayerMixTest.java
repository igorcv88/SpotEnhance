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

import org.junit.After;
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

    @After
    public void tearDown() {
        MixSignal.end();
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
    public void coverFillsTheTopSurvivesPauseOverlayAndRestoresOnStop() throws Exception {
        controller.onActivityResumed(activity);
        settle();

        assertTrue(page.getBackground() instanceof PlayerBackdrop);
        assertEquals(0, first.getTransitionAlpha(), 0);
        int top = colourAt(WIDTH / 2);
        int bottom = colourAt(HEIGHT - 20);
        assertTrue("the cover itself", Color.red(top) > 240 && Color.blue(top) < 20);
        assertTrue("its colour, darker, behind the controls", Color.red(bottom) > 90 && Color.red(bottom) < 200);

        // Translucent Queue or Share activities pause NowPlayingActivity while it stays visible behind.
        controller.onActivityPaused(activity);
        assertTrue("backdrop must stay active behind Queue/Share overlays", page.getBackground() instanceof PlayerBackdrop);
        assertEquals(0, first.getTransitionAlpha(), 0);

        controller.onActivityStopped(activity);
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
        MixSignal.announce(0, 8000);
        frame();
        assertFalse("already on its way to the next cover", red.looksLike(backdrop.target()));
        assertEquals("Spotify's own animation is not drawn", 0, mixing.getTransitionAlpha(), 0);

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ExpandedNowPlayingController.MIX_BLEND_MS + 200));
        frame();
        PlayerArtwork blue = backdrop.target();
        assertTrue(Color.blue(colourAt(WIDTH / 2)) > 240);

        // The carousel still shows the old page for a moment after the mix.
        mixing.setVisibility(View.GONE);
        MixSignal.end();
        frame();
        assertSame(blue, backdrop.target());
        controller.onActivityStopped(activity);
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
            controller.onActivityStopped(activity);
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
        controller.onActivityStopped(activity);
    }

    /** Like the fade of the host's image loader, which is no platform class. */
    private static final class HostFade extends android.graphics.drawable.ColorDrawable {
        private final Drawable a;
        private final Drawable b = new ColorDrawable(Color.GRAY);

        HostFade(Drawable cover) {
            a = cover;
        }
    }

    @Test
    public void aCoverInTheHostsOwnFadeIsRead() throws Exception {
        first.setImageDrawable(new HostFade(first.getDrawable()));
        controller.onActivityResumed(activity);
        settle();
        assertTrue(page.getBackground() instanceof PlayerBackdrop);
        assertEquals("the native cover never shows on top", 0, first.getTransitionAlpha(), 0);
        controller.onActivityStopped(activity);
    }

    @Test
    public void transportStaysPlainAndFooterTracksItsIcons() throws Exception {
        Drawable own = new ColorDrawable(0x22000000);
        FrameLayout header = new FrameLayout(activity);
        header.setId(R.id.player_overlay_header);
        View close = new View(activity);
        View title = new View(activity);
        View share = new View(activity);
        header.addView(close, new FrameLayout.LayoutParams(48, 48));
        header.addView(title, new FrameLayout.LayoutParams(400, 48));
        FrameLayout controls = new FrameLayout(activity);
        controls.setId(R.id.playback_controls_container);
        controls.setBackground(own);
        FrameLayout footer = new FrameLayout(activity);
        footer.setId(R.id.revised_template_overlay_footer);
        footer.addView(share, new FrameLayout.LayoutParams(24, 24));
        android.widget.TextView device = new android.widget.TextView(activity);
        footer.addView(device, new FrameLayout.LayoutParams(70, 24, android.view.Gravity.END));
        page.addView(footer, new FrameLayout.LayoutParams(WIDTH, 60));
        page.addView(header, new FrameLayout.LayoutParams(WIDTH, 60));
        int[] places = {20, WIDTH / 4, WIDTH / 2 - 24, WIDTH * 3 / 4, WIDTH - 68};
        for (int place : places) {
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(48, 48);
            at.leftMargin = place;
            controls.addView(new View(activity), at);
        }
        FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(WIDTH, 90);
        low.topMargin = 300;
        page.addView(controls, low);
        controller.onActivityResumed(activity);
        settle();

        assertTrue(close.getBackground() instanceof GlassPlate);
        assertNull("the title is no button", title.getBackground());
        assertSame("rows have no plate of their own", own, controls.getBackground());
        assertNull(footer.getBackground());
        java.util.List<GlassPlate.Bubble> bubbles = ((PlayerBackdrop) page.getBackground()).bubbles();
        assertEquals("only the footer icon", 1, bubbles.size());
        assertTrue(bubbles.contains(new GlassPlate.Bubble(12, 12, 1)));
        footer.setAlpha(0.5f);
        frame();
        assertTrue(((PlayerBackdrop) page.getBackground()).bubbles()
                .contains(new GlassPlate.Bubble(12, 12, 0.5f)));
        colourAt(10);
        controller.onActivityStopped(activity);
        assertNull(close.getBackground());
        assertSame(own, controls.getBackground());
    }

    @Test
    public void adjacentFooterActionsShareOnePlate() {
        FrameLayout row = new FrameLayout(activity);
        page.addView(row);
        row.layout(0, 0, 320, 48);
        for (int x : new int[]{12, 240, 284}) {
            View icon = new View(activity);
            row.addView(icon);
            icon.layout(x, 12, x + 24, 36);
        }
        assertEquals(java.util.List.of(new GlassPlate.Bubble(24, 24, 1),
                new GlassPlate.Bubble(274, 24, 1, 44)), GlassPlate.buttonsOf(row, page));
    }

    @Test
    public void expandedConnectAndJamButtonsKeepBubbleCenteredOnLeadingIcon() {
        FrameLayout row = new FrameLayout(activity);
        page.addView(row);
        row.layout(0, 0, 400, 48);
        androidx.compose.ui.platform.ComposeView connect =
                new androidx.compose.ui.platform.ComposeView(activity);
        row.addView(connect);

        // Idle square 48x48 button at left=8 -> center at 8 + 24 = 32
        connect.layout(8, 0, 56, 48);
        assertEquals(java.util.List.of(new GlassPlate.Bubble(32, 24, 1)),
                GlassPlate.buttonsOf(row, page));

        // Short Jam label (68dp wide) -> leading icon center stays at 8 + 24 = 32
        connect.layout(8, 0, 76, 48);
        assertEquals(java.util.List.of(new GlassPlate.Bubble(32, 24, 1)),
                GlassPlate.buttonsOf(row, page));

        // Long Bluetooth / Connecting... label (160dp wide) -> leading icon center stays at 8 + 24 = 32
        connect.layout(8, 0, 168, 48);
        assertEquals(java.util.List.of(new GlassPlate.Bubble(32, 24, 1)),
                GlassPlate.buttonsOf(row, page));

        // RTL layout mirrors the leading icon to the right side of the expanded button.
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        connect.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        connect.layout(232, 0, 392, 48);
        assertEquals(java.util.List.of(new GlassPlate.Bubble(368, 24, 1)),
                GlassPlate.buttonsOf(row, page));
    }

    @Test
    public void theCoverReachesDownToTheControls() throws Exception {
        controller.onActivityResumed(activity);
        settle();
        assertTrue("always", Color.red(colourAt(HEIGHT / 2)) > 240);
        mixing.setVisibility(View.VISIBLE);
        MixSignal.announce(0, 8000);
        frame();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ExpandedNowPlayingController.MIX_BLEND_MS + 200));
        frame();
        assertTrue("the cover itself", Color.blue(colourAt(HEIGHT / 2)) > 240);
        controller.onActivityStopped(activity);
    }

    @Test
    public void theWordAppearsOnlyWhenTheTransitionIsHeard() throws Exception {
        controller.onActivityResumed(activity);
        settle();
        PlayerBackdrop backdrop = (PlayerBackdrop) page.getBackground();
        mixing.setVisibility(View.VISIBLE);
        frame();
        assertFalse("Spotify's view also shows at other times", backdrop.showsLabel());
        MixSignal.announce(1000, 8000);
        frame();
        assertFalse(backdrop.showsLabel());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1100));
        frame();
        assertTrue(backdrop.showsLabel());
        colourAt(10);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(6500));
        frame();
        assertTrue(backdrop.showsLabel());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500));
        frame();
        assertFalse(backdrop.showsLabel());
        controller.onActivityStopped(activity);
    }

    @Test
    public void playerStaysNativeWithoutAReadableCover() {
        first.setImageDrawable(new ColorDrawable(Color.GREEN));
        controller.onActivityResumed(activity);
        frame();
        assertSame(nativePage, page.getBackground());
        assertEquals(1, first.getTransitionAlpha(), 0);
        controller.onActivityStopped(activity);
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
