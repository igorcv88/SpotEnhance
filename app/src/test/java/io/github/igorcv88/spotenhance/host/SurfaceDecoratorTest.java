package io.github.igorcv88.spotenhance.host;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.SurfaceView;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.PageHost;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.igorcv88.spotenhance.R;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.glass.GlassSurface;

@RunWith(RobolectricTestRunner.class)
public final class SurfaceDecoratorTest {
    private static final ConfigSnapshot ON =
            ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();
    private static final List<DecorationSpec> SPECS = Arrays.asList(
            new DecorationSpec("nowplaying", Arrays.asList("app_bar_layout", "toolbar"),
                    0f, DecorationSpec.Region.TOP, true));

    private Activity activity;
    private FrameLayout root;
    private SurfaceDecorator decorator;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        decorator = new SurfaceDecorator(activity.getWindow().getDecorView(), new FeatureHealth());
    }

    private FrameLayout header(int id, Drawable background, android.view.ViewGroup parent) {
        FrameLayout header = new FrameLayout(activity);
        header.setId(id);
        header.setBackground(background);
        parent.addView(header, new FrameLayout.LayoutParams(600, 80));
        return header;
    }

    private static ColorDrawable solid() { return new ColorDrawable(0xFF121212); }

    @Test
    public void decoratesHeaderKeepingChildrenClicksAndAccessibilityThenRestores() {
        Drawable nativeBackground = solid();
        FrameLayout header = header(R.id.app_bar_layout, nativeBackground, root);
        Button back = new Button(activity);
        back.setContentDescription("Back");
        AtomicInteger clicks = new AtomicInteger();
        back.setOnClickListener(v -> clicks.incrementAndGet());
        header.addView(back);

        decorator.sync(SPECS, ON);

        assertTrue(header.getBackground() instanceof GlassSurface);
        assertEquals(1, header.getChildCount());
        assertEquals("Back", back.getContentDescription().toString());
        assertTrue(back.performClick());
        assertEquals(1, clicks.get());

        decorator.release();
        assertSame(nativeBackground, header.getBackground());
        assertEquals(0, decorator.boundCount());
    }

    @Test
    public void listItemsAreNeverDecoratedButPagerPagesAre() {
        RecyclerView list = new RecyclerView(activity);
        root.addView(list);
        Drawable itemBackground = solid();
        FrameLayout item = header(R.id.toolbar, itemBackground, list);
        PageHost pager = new PageHost(activity);
        root.addView(pager);
        FrameLayout pageHeader = header(R.id.toolbar, solid(), pager);

        decorator.sync(SPECS, ON);

        assertSame(itemBackground, item.getBackground());
        assertTrue(pageHeader.getBackground() instanceof GlassSurface);
    }

    @Test
    public void detachedViewIsCleanBeforeItCanBeReused() {
        Drawable nativeBackground = solid();
        FrameLayout header = header(R.id.toolbar, nativeBackground, root);
        decorator.sync(SPECS, ON);

        root.removeView(header);

        assertSame(nativeBackground, header.getBackground());
        assertEquals(0, decorator.boundCount());
    }

    @Test
    public void viewThatChangesIdentityIsRestored() {
        Drawable nativeBackground = solid();
        FrameLayout header = header(R.id.toolbar, nativeBackground, root);
        decorator.sync(SPECS, ON);

        header.setId(View.generateViewId());
        decorator.sync(SPECS, ON);

        assertSame(nativeBackground, header.getBackground());
    }

    @Test
    public void repeatedTabSwitchesNeverAccumulateBindings() {
        FrameLayout tabA = new FrameLayout(activity);
        FrameLayout tabB = new FrameLayout(activity);
        root.addView(tabA);
        root.addView(tabB);
        Drawable bgA = solid();
        FrameLayout a = header(R.id.app_bar_layout, bgA, tabA);
        FrameLayout b = header(R.id.app_bar_layout, solid(), tabB);

        for (int i = 0; i < 100; i++) {
            tabA.setVisibility(i % 2 == 0 ? View.VISIBLE : View.GONE);
            tabB.setVisibility(i % 2 == 0 ? View.GONE : View.VISIBLE);
            decorator.sync(SPECS, ON);
            assertEquals(1, decorator.boundCount());
        }
        assertSame(bgA, a.getBackground());
        assertTrue(b.getBackground() instanceof GlassSurface);
    }

    @Test
    public void nestedTargetsGetOneLensAndTheDepthBudgetCapsTheRest() {
        FrameLayout bar = header(R.id.app_bar_layout, solid(), root);
        FrameLayout inner = header(R.id.toolbar, solid(), bar);
        for (int i = 0; i < 5; i++) header(R.id.toolbar, solid(), root);

        decorator.sync(SPECS, ON);

        assertTrue(bar.getBackground() instanceof GlassSurface);
        assertFalse(inner.getBackground() instanceof GlassSurface);
        assertEquals(SurfaceDecorator.MAX_LENSES, decorator.boundCount());
    }

    @Test
    public void transparentChromeVideoChromeAndKillSwitchStayNative() {
        FrameLayout transparent = header(R.id.toolbar, null, root);
        Drawable videoBackground = solid();
        FrameLayout video = header(R.id.app_bar_layout, videoBackground, root);
        video.addView(new SurfaceView(activity), new FrameLayout.LayoutParams(100, 50));
        root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 600, 800);

        decorator.sync(SPECS, ON);
        assertNull(transparent.getBackground());
        assertSame(videoBackground, video.getBackground());

        transparent.setBackground(solid());
        decorator.sync(SPECS, ON);
        assertTrue(transparent.getBackground() instanceof GlassSurface);
        decorator.sync(SPECS, ON.toBuilder().nowPlayingGlass(false).build());
        assertFalse(transparent.getBackground() instanceof GlassSurface);
    }

    @Test
    public void releasedViewsCanBeCollected() throws InterruptedException {
        WeakReference<View> reference = bindAndRemove();
        for (int i = 0; i < 50 && reference.get() != null; i++) {
            System.gc();
            Thread.sleep(10);
        }
        assertNull("decorator must not retain removed host views", reference.get());
    }

    private WeakReference<View> bindAndRemove() {
        FrameLayout header = header(R.id.toolbar, solid(), root);
        decorator.sync(SPECS, ON);
        root.removeView(header);
        decorator.sync(SPECS, ON);
        return new WeakReference<>(header);
    }
}
