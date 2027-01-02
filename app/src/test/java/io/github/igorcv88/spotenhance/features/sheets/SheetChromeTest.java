package io.github.igorcv88.spotenhance.features.sheets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.RecyclerView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

import java.util.concurrent.atomic.AtomicInteger;

import io.github.igorcv88.spotenhance.R;
import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;

@RunWith(RobolectricTestRunner.class)
public final class SheetChromeTest {
    private static final ConfigSnapshot ON =
            ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();

    private Activity activity;
    private FrameLayout root;
    private boolean blurSupported;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
    }

    private SheetChrome chrome(ConfigSnapshot config) {
        return new SheetChrome(config, new FeatureHealth(), context -> blurSupported);
    }

    private FrameLayout add(android.view.ViewGroup parent, int id, Drawable background) {
        FrameLayout view = new FrameLayout(parent.getContext());
        view.setId(id);
        view.setBackground(background);
        parent.addView(view, new FrameLayout.LayoutParams(1080, 900));
        return view;
    }

    private static GradientDrawable shape(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        return shape;
    }

    private void layout(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1080, 2400);
    }

    @Test
    public void sheetKeepsColourOutlineChildrenAndClicksThenRestoresOnStop() {
        Drawable nativeBackground = shape(0xFF282828);
        FrameLayout sheet = add(root, R.id.bottom_sheet_container, nativeBackground);
        Button item = new Button(activity);
        item.setContentDescription("Add to queue");
        AtomicInteger clicks = new AtomicInteger();
        item.setOnClickListener(v -> clicks.incrementAndGet());
        sheet.addView(item);
        sheet.setPadding(3, 5, 7, 11);
        layout(root);

        SheetChrome chrome = chrome(ON);
        chrome.onActivityResumed(activity);

        SheetDrawable glass = (SheetDrawable) sheet.getBackground();
        assertEquals(0x282828, glass.fillColor() & 0xFFFFFF);
        assertTrue("text stays readable over whatever is behind",
                Color.alpha(glass.fillColor()) >= 0xEB);
        Outline outline = new Outline();
        glass.setBounds(0, 0, 1080, 900);
        glass.getOutline(outline);
        assertFalse(outline.isEmpty());
        assertTrue(sheet.getClipToOutline());
        assertEquals(28f * sheet.getResources().getDisplayMetrics().density, outline.getRadius(), 0.01f);
        assertEquals(1, sheet.getChildCount());
        assertEquals("Add to queue", item.getContentDescription().toString());
        assertTrue(item.performClick());
        assertEquals(5, sheet.getPaddingTop());

        chrome.onActivityStopped(activity);
        assertSame(nativeBackground, sheet.getBackground());
        assertEquals(11, sheet.getPaddingBottom());
        assertFalse(sheet.getClipToOutline());
    }

    @Test
    public void dialogSheetGetsCompositorBlurAndIsRestoredWhenDismissed() {
        blurSupported = true;
        Dialog dialog = new Dialog(activity);
        FrameLayout content = new FrameLayout(dialog.getContext());
        dialog.setContentView(content);
        Drawable nativeBackground = new ColorDrawable(0xFF1F1F1F);
        FrameLayout sheet = add(content, R.id.design_bottom_sheet, nativeBackground);
        dialog.show();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        int flags = dialog.getWindow().getAttributes().flags;

        SheetChrome chrome = chrome(ON);
        chrome.onDialogShown(dialog);
        layout(dialog.getWindow().getDecorView());
        dialog.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();

        assertTrue(sheet.getBackground() instanceof SheetDrawable);
        WindowManager.LayoutParams attrs = dialog.getWindow().getAttributes();
        assertNotEquals(0, attrs.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        assertTrue(attrs.getBlurBehindRadius() > 0);

        dialog.dismiss();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertSame(nativeBackground, sheet.getBackground());
        assertEquals(flags, dialog.getWindow().getAttributes().flags);
        assertEquals(0, chrome.windowCount());
    }

    @Test
    public void menuKeepsItsVisibleTopWhenLoadingPanelGrows() {
        float top = SheetChrome.nextTop(2400f, 2100f, 0f, .2f);
        assertEquals(2340f, top, .001f);
        assertEquals(top, SheetChrome.nextTop(top, 960f, .2f, .2f), .001f);
        float middle = SheetChrome.nextTop(top, 960f, .2f, .6f);
        assertEquals(1650f, middle, .001f);
        assertEquals(960f, SheetChrome.nextTop(middle, 960f, .6f, 1f), 0f);
    }

    @Test
    public void playerMenuHasNoFillOrWindowDimAndRestoresOnDismissal() {
        Activity player = Robolectric.buildActivity(
                com.spotify.nowplaying.musicinstallation.NowPlayingActivity.class).setup().get();
        player.setContentView(new FrameLayout(player));
        SheetChrome chrome = chrome(ON);
        chrome.onActivityResumed(player);
        Dialog dialog = new Dialog(player);
        FrameLayout content = new FrameLayout(dialog.getContext());
        dialog.setContentView(content);
        Drawable nativePanel = new ColorDrawable(0xFF202020);
        FrameLayout sheet = add(content, R.id.design_bottom_sheet, nativePanel);
        dialog.show();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        dialog.getWindow().setDimAmount(.6f);
        int animationStyle = dialog.getWindow().getAttributes().windowAnimations;
        chrome.onDialogShown(dialog);
        View decor = dialog.getWindow().getDecorView();
        layout(decor);
        decor.getViewTreeObserver().dispatchOnGlobalLayout();
        assertEquals(Color.TRANSPARENT, ((SheetDrawable) sheet.getBackground()).fillColor());
        assertEquals(0f, dialog.getWindow().getAttributes().dimAmount, 0f);
        assertTrue(sheet.getClipToOutline());
        dialog.dismiss();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertSame(nativePanel, sheet.getBackground());
        assertEquals(animationStyle, dialog.getWindow().getAttributes().windowAnimations);
        assertEquals(0f, decor.findViewById(android.R.id.content).getTranslationY(), 0f);
        assertEquals(.6f, dialog.getWindow().getAttributes().dimAmount, .001f);
        chrome.onActivityStopped(player);
    }

    @Test
    public void dialogWithTransparentPanelDoesNotApplyGlassToTheEntireWindow() {
        SheetChrome chrome = chrome(ON);
        chrome.onActivityResumed(activity);
        Dialog dialog = new Dialog(activity);
        FrameLayout content = new FrameLayout(dialog.getContext());
        dialog.setContentView(content);
        Drawable clear = new ColorDrawable(Color.TRANSPARENT);
        FrameLayout sheet = add(content, R.id.design_bottom_sheet, clear);
        dialog.show();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        chrome.onDialogShown(dialog);
        View decor = dialog.getWindow().getDecorView();
        layout(decor);
        decor.getViewTreeObserver().dispatchOnGlobalLayout();
        assertTrue(sheet.getBackground() instanceof SheetDrawable);
        assertTrue(sheet.getClipToOutline());
        assertEquals(View.LAYER_TYPE_HARDWARE, sheet.getLayerType());
        assertEquals(View.LAYER_TYPE_NONE, content.getLayerType());
        sheet.setTranslationY(280);
        decor.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(280f, sheet.getTranslationY(), 0f);
        dialog.dismiss();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertSame(clear, sheet.getBackground());
        assertFalse(sheet.getClipToOutline());
        chrome.onActivityStopped(activity);
    }

    @Test
    public void queueSheetAndItsControlsAreStyledButListRowsAreNot() {
        FrameLayout queue = add(root, R.id.queue_sheet, shape(0xFF121212));
        FrameLayout controls = add(queue, R.id.queue_controls_content_area,
                new ColorDrawable(0xFF121212));
        RecyclerView list = new RecyclerView(activity);
        queue.addView(list, new FrameLayout.LayoutParams(1080, 400));
        Drawable row = new ColorDrawable(0xFF121212);
        FrameLayout rowView = add(list, R.id.bottom_sheet_container, row);
        layout(root);

        chrome(ON).onActivityResumed(activity);

        assertTrue(queue.getBackground() instanceof SheetDrawable);
        assertTrue(controls.getBackground() instanceof SheetDrawable);
        assertSame(row, rowView.getBackground());
    }

    @Test
    public void unreadableOrTransparentSheetBackgroundsStayNative() {
        Drawable custom = new Drawable() {
            @Override public void draw(android.graphics.Canvas canvas) {}
            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(android.graphics.ColorFilter filter) {}
            @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
        };
        FrameLayout unknown = add(root, R.id.bottom_sheet_container, custom);
        FrameLayout clear = add(root, R.id.design_bottom_sheet, new ColorDrawable(0));
        layout(root);

        chrome(ON).onActivityResumed(activity);

        assertSame(custom, unknown.getBackground());
        assertFalse(clear.getBackground() instanceof SheetDrawable);
    }

    @Test
    public void lyricsCardAppearsOnlyAroundLyricsTheHostShowsAndHasItsOwnSwitch() {
        FrameLayout lyrics = new FrameLayout(activity);
        lyrics.setId(R.id.lyrics_element);
        root.addView(lyrics, new FrameLayout.LayoutParams(1080, 0));
        layout(root);
        SheetChrome chrome = chrome(ON);
        chrome.onActivityResumed(activity);
        assertEquals(null, lyrics.getBackground());

        lyrics.getLayoutParams().height = 200;
        lyrics.requestLayout();
        layout(root);
        activity.getWindow().getDecorView().getViewTreeObserver().dispatchOnGlobalLayout();
        assertTrue(lyrics.getBackground() instanceof SheetDrawable);
        chrome.onActivityStopped(activity);
        assertEquals(null, lyrics.getBackground());

        chrome(ON.toBuilder().lyricsStyle(false).build()).onActivityResumed(activity);
        assertEquals(null, lyrics.getBackground());
    }

    @Test
    public void sheetSwitchOffLeavesSheetsNative() {
        Drawable nativeBackground = shape(0xFF282828);
        FrameLayout sheet = add(root, R.id.bottom_sheet_container, nativeBackground);
        layout(root);

        chrome(ON.toBuilder().sheetGlass(false).build()).onActivityResumed(activity);

        assertSame(nativeBackground, sheet.getBackground());
    }

    @Test
    public void lyricsCardKeepsAColourTheHostChose() {
        FrameLayout lyrics = add(root, R.id.lyrics_element, new ColorDrawable(0xFF7A3B10));
        layout(root);

        chrome(ON).onActivityResumed(activity);

        assertEquals(0xFF7A3B10, ((SheetDrawable) lyrics.getBackground()).fillColor());
    }

    @Test
    public void sheetOutlineKeepsSquareBottomCorners() {
        FrameLayout sheet = add(root, R.id.bottom_sheet_container, shape(0xFF282828));
        layout(root);
        chrome(ON).onActivityResumed(activity);

        Outline outline = new Outline();
        sheet.getBackground().setBounds(0, 0, 1080, 900);
        sheet.getBackground().getOutline(outline);
        android.graphics.Rect rect = new android.graphics.Rect();
        assertTrue(outline.getRect(rect));
        assertTrue("rounded bottom edge falls outside the view", rect.bottom > 900);
    }

    @Test
    public void dialogThatNeverReachedTheScreenIsNotRetained() {
        SheetChrome chrome = chrome(ON);
        chrome.onDialogShown(new Dialog(activity));
        Dialog shown = new Dialog(activity);
        shown.show();

        chrome.onDialogShown(shown);

        assertEquals(1, chrome.windowCount());
    }

    @Test
    public void nestedQueueSheetGetsSingleOuterRimWithoutDoubleBorder() {
        Drawable outerBg = shape(0xFF181818);
        Drawable innerBg = shape(0xFF181818);
        FrameLayout outer = add(root, R.id.bottom_sheet_container, outerBg);
        FrameLayout inner = new FrameLayout(activity);
        inner.setId(R.id.queue_sheet);
        inner.setBackground(innerBg);
        FrameLayout.LayoutParams innerLp = new FrameLayout.LayoutParams(1080, 860);
        innerLp.topMargin = 40;
        outer.addView(inner, innerLp);
        layout(root);

        SheetChrome chrome = chrome(ON);
        chrome.onActivityResumed(activity);

        assertTrue("outer container owns the sheet glass", outer.getBackground() instanceof SheetDrawable);
        assertSame("inner queue_sheet must not add a second rounded rim", innerBg, inner.getBackground());
        assertEquals(View.LAYER_TYPE_NONE, inner.getLayerType());

        chrome.onActivityStopped(activity);
        assertSame(outerBg, outer.getBackground());
        assertSame(innerBg, inner.getBackground());
    }

    @Test
    public void queueControlButtonsReceiveGlassBordersAndRestore() {
        FrameLayout queue = add(root, R.id.queue_sheet, shape(0xFF121212));
        FrameLayout controls = new FrameLayout(activity);
        controls.setId(R.id.queue_controls_content_area);
        Drawable controlsNative = new ColorDrawable(0xFF151515);
        controls.setBackground(controlsNative);
        queue.addView(controls, new FrameLayout.LayoutParams(1080, 120));

        Drawable shuffleNative = shape(0xFF363636);
        Drawable repeatNative = shape(0xFF363636);
        Drawable timerNative = shape(0xFF363636);
        Button shuffle = queueControlButton(controls, 20, shuffleNative);
        Button repeat = queueControlButton(controls, 380, repeatNative);
        Button timer = queueControlButton(controls, 740, timerNative);
        layout(root);

        SheetChrome chrome = chrome(ON);
        chrome.onActivityResumed(activity);

        assertEquals("flat controls area draws no top line", 0f,
                ((SheetDrawable) controls.getBackground()).rimStrokePx(), 0f);
        for (Button button : new Button[]{shuffle, repeat, timer}) {
            assertTrue(button.getBackground() instanceof SheetDrawable);
            SheetDrawable glass = (SheetDrawable) button.getBackground();
            assertTrue("button uses translucent glass tile mode", glass.isGlassButton());
            assertTrue("button draws thin semi-transparent border", glass.rimStrokePx() > 0f);
            assertTrue(button.getClipToOutline());
        }

        chrome.onActivityStopped(activity);
        assertSame(controlsNative, controls.getBackground());
        assertSame(shuffleNative, shuffle.getBackground());
        assertSame(repeatNative, repeat.getBackground());
        assertSame(timerNative, timer.getBackground());
        assertFalse(shuffle.getClipToOutline());
    }

    private Button queueControlButton(FrameLayout controls, int leftMargin, Drawable bg) {
        Button button = new Button(activity);
        button.setBackground(bg);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(320, 80);
        lp.leftMargin = leftMargin;
        lp.topMargin = 20;
        controls.addView(button, lp);
        return button;
    }
}
