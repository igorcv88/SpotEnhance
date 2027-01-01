package io.github.igorcv88.spotenhance.features.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;

import com.spotify.mainlayout.ui.view.MainLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import io.github.igorcv88.spotenhance.R;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.features.sheets.SheetChrome;
import io.github.igorcv88.spotenhance.glass.PageBlur;

@RunWith(RobolectricTestRunner.class)
public final class PanelGlassTest {
    public static final class DrawerHost extends FrameLayout {
        int scrim = 0xB3000000;

        DrawerHost(Context context) {
            super(context);
        }

        public void setScrimColor(int color) {
            scrim = color;
        }
    }

    private Activity activity;
    private DrawerHost host;
    private MainLayout page;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        host = new DrawerHost(activity);
        page = new MainLayout(activity);
        host.addView(page, new FrameLayout.LayoutParams(600, 1000));
        activity.setContentView(host);
    }

    private void layout() {
        host.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
        host.layout(0, 0, 600, 1000);
    }

    @Test
    public void openSideMenuLetsThePageThroughAndGivesTheBlackPanelBack() {
        Drawable black = new ColorDrawable(Color.BLACK);
        Drawable grey = new ColorDrawable(0xFF1F1F1F);
        FrameLayout panel = new FrameLayout(activity);
        panel.setBackground(black);
        panel.setOutlineAmbientShadowColor(0xFF123456);
        panel.setOutlineSpotShadowColor(0xFF654321);
        int ambient = panel.getOutlineAmbientShadowColor();
        int spot = panel.getOutlineSpotShadowColor();
        FrameLayout inner = new FrameLayout(activity);
        inner.setBackground(grey);
        View compose = new View(activity);
        compose.setId(R.id.sidedrawer_compose_view);
        inner.addView(compose);
        panel.addView(inner);
        host.addView(panel, new FrameLayout.LayoutParams(460, 1000));
        layout();

        Drawable hostBackground = host.getBackground();
        DrawerChrome chrome = new DrawerChrome(host);
        chrome.scan();
        panel.offsetLeftAndRight(-460);
        chrome.frame();
        assertSame("closed: untouched", black, panel.getBackground());

        panel.offsetLeftAndRight(230);
        page.offsetLeftAndRight(50);
        page.setTranslationX(180);
        chrome.frame();
        assertEquals(0f, page.getX(), 0f);
        page.offsetLeftAndRight(-50);
        panel.offsetLeftAndRight(230);
        chrome.frame();
        assertEquals(0, Color.alpha(((ColorDrawable) panel.getBackground()).getColor()));
        assertEquals(0, panel.getOutlineAmbientShadowColor());
        assertEquals(0, panel.getOutlineSpotShadowColor());
        assertNull(inner.getBackground());
        assertTrue(Color.alpha(host.scrim) < 128);
        assertEquals(View.LAYER_TYPE_HARDWARE, compose.getLayerType());

        // A settling scroller can move the page after the pre-draw listener.
        page.setTranslationX(460);
        host.getBackground().draw(new android.graphics.Canvas());
        assertEquals(0f, page.getX(), 0f);
        panel.offsetLeftAndRight(-460);
        chrome.frame();
        page.setTranslationX(28);
        chrome.frame();
        assertEquals(0f, page.getX(), 0f);
        chrome.release();
        assertSame(hostBackground, host.getBackground());
        assertEquals(ambient, panel.getOutlineAmbientShadowColor());
        assertEquals(spot, panel.getOutlineSpotShadowColor());
        assertSame(black, panel.getBackground());
        assertSame(grey, inner.getBackground());
        assertEquals(0xB3000000, host.scrim);
        assertEquals(View.LAYER_TYPE_NONE, compose.getLayerType());
    }

    @Test
    public void createMenuBecomesGlassOnlyWhileItIsOpen() {
        FrameLayout content = new FrameLayout(activity);
        content.setId(R.id.coordinator_layout);
        FrameLayout overlay = new FrameLayout(activity);
        overlay.setId(R.id.fragment_overlay_container);
        page.addView(content);
        page.addView(overlay);
        layout();
        OverlayChrome chrome = new OverlayChrome(host);
        chrome.scan();
        assertFalse(PageBlur.isBlurred(content));

        View menu = new View(activity);
        overlay.addView(menu, new FrameLayout.LayoutParams(300, 300));
        layout();
        chrome.scan();
        assertTrue(PageBlur.isBlurred(content));
        assertEquals(View.LAYER_TYPE_HARDWARE, overlay.getLayerType());

        overlay.removeView(menu);
        chrome.scan();
        assertFalse(PageBlur.isBlurred(content));
        assertEquals(View.LAYER_TYPE_NONE, overlay.getLayerType());
    }

    private SheetChrome sheets() {
        return new SheetChrome(ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build(),
                new FeatureHealth(), context -> false);
    }

    private FrameLayout sheetOver(FrameLayout parent, int height) {
        FrameLayout sheet = new FrameLayout(activity);
        sheet.setId(R.id.bottom_sheet_container);
        sheet.setBackground(new ColorDrawable(0xFF1F1F1F));
        parent.addView(sheet, new FrameLayout.LayoutParams(-1, height, android.view.Gravity.BOTTOM));
        return sheet;
    }

    private void idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    @Test
    public void waitingForPanelBoundsAndDismissingNeverBlurTheWholePage() {
        int[] filters = {0};
        View below = new View(activity) {
            @Override public void setRenderEffect(android.graphics.RenderEffect effect) {
                if (effect != null) filters[0]++;
                super.setRenderEffect(effect);
            }
        };
        host.addView(below);
        layout();
        Object first = new Object();
        Object second = new Object();
        PageBlur.setSheet(below, first, true);
        PageBlur.follow(below, first, null);
        PageBlur.setSheet(below, second, true);
        PageBlur.setSheet(below, second, false);
        assertTrue(PageBlur.isBlurred(below));
        PageBlur.setSheet(below, first, false);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        assertFalse(PageBlur.isBlurred(below));
        assertEquals(0, filters[0]);
    }

    @Test
    public void openSheetInsideAWindowBlursThePageWithoutFlicker() {
        View decor = activity.getWindow().getDecorView();
        int[] changes = {0};
        FrameLayout below = new FrameLayout(activity) {
            @Override
            public void setRenderEffect(android.graphics.RenderEffect effect) {
                changes[0]++;
                super.setRenderEffect(effect);
            }
        };
        host.removeAllViews();
        host.addView(below, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout sheet = sheetOver(host, decor.getHeight() / 2);
        idle();
        SheetChrome chrome = sheets();
        chrome.onActivityResumed(activity);
        assertTrue(PageBlur.isBlurred(below));
        assertEquals(View.LAYER_TYPE_HARDWARE, sheet.getLayerType());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        int settled = changes[0];
        decor.getViewTreeObserver().dispatchOnGlobalLayout();
        idle();
        assertEquals("a new layout leaves the blur alone", settled, changes[0]);

        chrome.onActivityStopped(activity);
        assertFalse(PageBlur.isBlurred(below));
        assertEquals(View.LAYER_TYPE_NONE, sheet.getLayerType());
    }

    @Test
    public void emptyOrPeekingSheetLeavesThePageSharp() {
        for (int height : new int[]{0, 30}) {
            host.removeAllViews();
            FrameLayout below = new FrameLayout(activity);
            host.addView(below, new FrameLayout.LayoutParams(-1, -1));
            FrameLayout sheet = sheetOver(host, height);
            idle();
            SheetChrome chrome = sheets();
            chrome.onActivityResumed(activity);
            assertFalse("height " + height, PageBlur.isBlurred(below));
            assertEquals(View.LAYER_TYPE_NONE, sheet.getLayerType());
            chrome.onActivityStopped(activity);
        }
    }

    @Test
    public void translucentScreenBlursTheOneBelowToo() {
        SheetChrome chrome = sheets();
        chrome.onActivityResumed(activity);
        View content = activity.findViewById(android.R.id.content);
        Activity menu = Robolectric.buildActivity(Activity.class).create().get();
        menu.setTheme(android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout root = new FrameLayout(menu);
        root.addView(new FrameLayout(menu), new FrameLayout.LayoutParams(-1, -1));
        FrameLayout sheet = new FrameLayout(menu);
        sheet.setId(R.id.bottom_sheet_container);
        sheet.setBackground(new ColorDrawable(0xFF1F1F1F));
        root.addView(sheet, new FrameLayout.LayoutParams(-1, 300, android.view.Gravity.BOTTOM));
        menu.setContentView(root);
        menu.getWindow().getDecorView().measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
        menu.getWindow().getDecorView().layout(0, 0, 600, 1000);
        chrome.onActivityResumed(menu);
        assertTrue(PageBlur.isBlurred(content));
        chrome.onActivityStopped(menu);
        assertFalse(PageBlur.isBlurred(content));
    }

    @Test
    public void dialogBlursThePageWithoutHelpFromTheSystem() {
        ConfigSnapshot on = ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();
        SheetChrome chrome = new SheetChrome(on, new FeatureHealth());
        chrome.onActivityResumed(activity);
        View content = activity.findViewById(android.R.id.content);

        Dialog dialog = new Dialog(activity);
        FrameLayout sheet = new FrameLayout(dialog.getContext());
        sheet.setId(R.id.design_bottom_sheet);
        sheet.setBackground(new ColorDrawable(0xFF282828));
        dialog.setContentView(sheet);
        dialog.show();
        float dim = dialog.getWindow().getAttributes().dimAmount;
        chrome.onDialogShown(dialog);
        assertTrue(PageBlur.isBlurred(content));
        assertTrue(dialog.getWindow().getAttributes().dimAmount <= Math.min(dim, 0.25f));

        dialog.dismiss();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        assertFalse(PageBlur.isBlurred(content));
    }
}
