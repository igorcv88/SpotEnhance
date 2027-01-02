package io.github.igorcv88.spotenhance.features.sheets;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.bootstrap.PageLifecycle;
import io.github.igorcv88.spotenhance.features.nowplaying.ExpandedNowPlayingController;
import io.github.igorcv88.spotenhance.glass.GlassLayer;
import io.github.igorcv88.spotenhance.glass.PageBlur;
import io.github.igorcv88.spotenhance.host.MediaSurfacePolicy;
import io.github.igorcv88.spotenhance.host.OriginalStateStore;
import io.github.igorcv88.spotenhance.host.SurfaceDecorator;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;

/**
 * Restyles bottom sheets, context menus, queue chrome and the lyrics card in any host window.
 * Track menus slide in on the dialog content. Dragging and dismissal stay with the host.
 * Dialog windows additionally get compositor blur when the system allows it.
 *
 * <p>Ids come from the {@code 9.1.94.1929} resources. Dialogs that the host draws with Compose have
 * no backgrounds to replace; over a blurred screen their dark pixels become translucent instead.</p>
 */
public final class SheetChrome implements PageLifecycle.Listener {
    public static final String SHEETS = "sheet";
    public static final String LYRICS = "lyrics";

    private static final float SHEET_RADIUS_DP = 28f;
    private static final float CARD_RADIUS_DP = 12f;
    private static final float BLUR_RADIUS_DP = 24f;
    private static final int OPAQUE_ALPHA = 0xF0;
    /** Over a blurred screen {@link GlassLayer} makes the sheet and everything painted on it translucent. */
    private static final int GLASS_ALPHA = 0xFF;
    /** The sheet of the track menu has no id. */
    private static final String PLAIN_SHEET = "com.spotify.bottomsheet.core.ScrollableContentWithHeaderLayout";
    private static final long MENU_ENTER_MS = 440;
    private static final long REMOVAL_CHECK_MS = 700;
    /** A sheet inside a window counts as open from this part of the height; less is empty or only peeks out. */
    private static final float OPEN_PART = 0.2f;
    /** The blur already sets the page apart. */
    private static final float GLASS_DIM = 0.25f;
    private static final int LYRICS_CARD_COLOR = 0x33000000;

    private enum Shape { SHEET, FLAT, CARD, BUTTON }

    private static final Map<String, Shape> SHEET_IDS = new LinkedHashMap<>();

    static {
        SHEET_IDS.put("bottom_sheet_container", Shape.SHEET);
        SHEET_IDS.put("design_bottom_sheet", Shape.SHEET);
        SHEET_IDS.put("bottom_sheet_root", Shape.SHEET);
        SHEET_IDS.put("bottom_sheet", Shape.SHEET);
        SHEET_IDS.put("queue_sheet", Shape.SHEET);
        SHEET_IDS.put("queue_controls_content_area", Shape.FLAT);
        SHEET_IDS.put("queue_header_container", Shape.FLAT);
    }

    private final ConfigSnapshot config;
    private final FeatureHealth health;
    private final Predicate<Context> crossWindowBlur;
    private final Map<View, WindowSession> windows = new IdentityHashMap<>();
    /** Contents of the activity in front; what a dialog or translucent activity lies over. */
    private boolean playerInFront;
    private WeakReference<View> front = new WeakReference<>(null);

    public SheetChrome(ConfigSnapshot config, FeatureHealth health) {
        this(config, health, context -> {
            WindowManager manager = context.getSystemService(WindowManager.class);
            return manager != null && manager.isCrossWindowBlurEnabled();
        });
    }

    public SheetChrome(ConfigSnapshot config, FeatureHealth health, Predicate<Context> crossWindowBlur) {
        this.config = config;
        this.health = health;
        this.crossWindowBlur = crossWindowBlur;
    }

    @Override
    public void onActivityResumed(Activity activity) {
        TypedArray style = activity.obtainStyledAttributes(new int[]{android.R.attr.windowIsTranslucent});
        boolean overlay = style.getBoolean(0, false);
        style.recycle();
        View content = activity.findViewById(android.R.id.content);
        View behind = front.get();
        if (content != behind) attach(activity.getWindow(), activity, false, overlay, behind);
        else attach(activity.getWindow(), activity, false, overlay, null);
        front = new WeakReference<>(content);
        playerInFront = ExpandedNowPlayingController.TARGET.equals(activity.getClass().getName());
    }

    @Override
    public void onActivityStopped(Activity activity) {
        Window window = activity.getWindow();
        if (window != null) release(window.peekDecorView());
    }

    @Override
    public void onActivityDestroyed(Activity activity) {
        onActivityStopped(activity);
    }

    /** Dialogs have their own window; it is released when the window detaches. */
    public void onDialogShown(Dialog dialog) {
        if (dialog != null) attach(dialog.getWindow(), dialog.getContext(), true, true, front.get());
    }

    int windowCount() {
        return windows.size();
    }

    /** A dialog dismissed before its first frame never reports a detach. */
    private void releaseRemovedDialogs() {
        for (Map.Entry<View, WindowSession> entry : new ArrayList<>(windows.entrySet())) {
            if (entry.getValue().dialog && entry.getKey().getParent() == null) {
                release(entry.getKey());
            }
        }
    }

    private void attach(Window window, Context context, boolean dialog, boolean overlay, View behind) {
        if (window == null || !(config.isSurfaceEnabled(SHEETS) || config.isSurfaceEnabled(LYRICS))) {
            return;
        }
        releaseRemovedDialogs();
        View decor = window.getDecorView();
        WindowSession session = windows.get(decor);
        if (session == null) {
            session = new WindowSession(window, decor, context, dialog, overlay, overlay ? behind : null);
            windows.put(decor, session);
            decor.addOnAttachStateChangeListener(session);
            decor.getViewTreeObserver().addOnGlobalLayoutListener(session);
            decor.getViewTreeObserver().addOnPreDrawListener(session);
        }
        session.onGlobalLayout();
        // Otherwise the page below would stay blurred until the next dialog.
        if (dialog && behind != null) behind.postDelayed(this::releaseRemovedDialogs, REMOVAL_CHECK_MS);
    }

    private void release(View decor) {
        WindowSession session = decor == null ? null : windows.remove(decor);
        if (session != null) session.close(false);
    }

    // Spotify first lays out a short spinner, then replaces it with the rows.
    // Move from the last visible top towards the new target over the remaining
    // part of the curve. A layout change alone must never advance the edge.
    static float nextTop(float previous, float target, float before, float now) {
        if (now >= 1f) return target;
        return previous + (target - previous) * ((now - before) / (1f - before));
    }

    private final class WindowSession implements ViewTreeObserver.OnGlobalLayoutListener,
            ViewTreeObserver.OnPreDrawListener,
            View.OnAttachStateChangeListener {
        private final Window window;
        private final View decor;
        private final Context context;
        private final boolean dialog;
        private final boolean playerDialog;
        private boolean clearMenu;
        /** Shown over another screen, which can be blurred. */
        private final boolean overlay;
        private View composed;
        private final OriginalStateStore store = new OriginalStateStore();
        private final Map<View, SheetDrawable> styled = new IdentityHashMap<>();
        private boolean blurred;
        private int savedBlurRadius;
        private boolean hadBlurFlag;
        private float savedDim;
        /** The page below, when it belongs to this app. */
        private final WeakReference<View> behind;
        /** What a sheet inside this window lies over. */
        private final Set<View> pages = Collections.newSetFromMap(new WeakHashMap<>());
        private final Set<View> sheets = Collections.newSetFromMap(new WeakHashMap<>());
        private boolean blursBelow;
        private String noted;
        private View rimHost;
        private SheetDrawable rim;
        private String panelInfo;
        private Integer savedAnimations;
        private boolean entered;
        private ValueAnimator entrance;
        private View movingContent;
        private float baseY, visibleTop, lastFraction;
        private final int[] location = new int[2];

        private void slideIn(View surface) {
            if (!clearMenu || surface == null || surface.getHeight() <= 0 || decor.getHeight() <= 0) return;
            if (!entered) {
                entered = true;
                if (!ValueAnimator.areAnimatorsEnabled()) {
                    finishEntrance(false);
                    return;
                }
                movingContent = decor.findViewById(android.R.id.content);
                if (movingContent == null) {
                    finishEntrance(false);
                    return;
                }
                baseY = movingContent.getTranslationY();
                decor.getLocationOnScreen(location);
                visibleTop = location[1] + decor.getHeight();
                entrance = ValueAnimator.ofFloat(0f, 1f);
                entrance.setDuration(MENU_ENTER_MS);
                entrance.addUpdateListener(animation -> decor.invalidate());
                entrance.start();
            }
            if (entrance == null) return;
            surface.getLocationOnScreen(location);
            float target = location[1] - Math.round(movingContent.getTranslationY() - baseY);
            float fraction = entrance.getAnimatedFraction();
            visibleTop = nextTop(visibleTop, target, lastFraction, fraction);
            lastFraction = fraction;
            movingContent.setTranslationY(baseY + (visibleTop - target));
            if (fraction >= 1f) finishEntrance(false);
        }

        private void finishEntrance(boolean detaching) {
            if (entrance != null) {
                entrance.cancel();
                entrance = null;
                movingContent.setTranslationY(baseY);
                movingContent = null;
            }
            if (savedAnimations != null) {
                if (detaching) window.getAttributes().windowAnimations = savedAnimations;
                else window.setWindowAnimations(savedAnimations);
                savedAnimations = null;
            }
        }

        // A background on the sheet is painted before opaque menu rows. Draw the
        // specular edge on top of those rows without changing their touch targets.
        private void followRim(View surface) {
            if (surface != rimHost) {
                if (rimHost != null) rimHost.getOverlay().remove(rim);
                rimHost = surface;
                rim = null;
                if (surface == null) return;
                float d = surface.getResources().getDisplayMetrics().density;
                rim = new SheetDrawable(0, SHEET_RADIUS_DP * d, 0, 1.6f * d);
                surface.getOverlay().add(rim);
            }
            if (rim != null && (rim.getBounds().width() != surface.getWidth()
                    || rim.getBounds().height() != surface.getHeight())) {
                rim.setBounds(0, 0, surface.getWidth(), surface.getHeight());
            }
        }


        WindowSession(Window window, View decor, Context context, boolean dialog, boolean overlay, View behind) {
            this.behind = new WeakReference<>(behind);
            this.overlay = overlay;
            this.window = window;
            this.decor = decor;
            this.context = context;
            this.dialog = dialog;
            playerDialog = dialog && behind != null && playerInFront;
        }

        @Override
        public void onGlobalLayout() {
            try {
                sync();
            } catch (Throwable failure) {
                ModuleLog.error("Sheet styling failed; restoring the window", failure);
                release(decor);
            }
        }

        @Override
        public void onViewAttachedToWindow(View v) {}

        @Override
        public void onViewDetachedFromWindow(View v) {
            if (windows.remove(decor) == this) close(true);
        }

        private void sync() {
            Map<Integer, Shape> byId = new LinkedHashMap<>();
            if (config.isSurfaceEnabled(SHEETS)) {
                for (Map.Entry<String, Shape> entry : SHEET_IDS.entrySet()) {
                    put(byId, entry.getKey(), entry.getValue());
                }
            }
            if (config.isSurfaceEnabled(LYRICS)) {
                put(byId, "lyrics_element", Shape.CARD);
            }
            Map<View, Shape> wanted = new LinkedHashMap<>();
            if (!byId.isEmpty()) collect(decor, byId, wanted);

            if (wanted.containsValue(Shape.SHEET)) {
                int queueId = ViewTreeAdapter.identifierOf(decor, "queue_sheet");
                float insetThreshold = 4f * decor.getResources().getDisplayMetrics().density;
                // Keep a single sheet rim and hardware alpha layer for nested sheet containers.
                for (View child : new ArrayList<>(wanted.keySet())) {
                    if (wanted.get(child) != Shape.SHEET) continue;
                    for (View v = child; v.getParent() instanceof View parent; v = parent) {
                        if (wanted.get(parent) != Shape.SHEET) continue;
                        int childTop = ViewTreeAdapter.computeWindowRect(child).top;
                        int parentTop = ViewTreeAdapter.computeWindowRect(parent).top;
                        boolean outerStylable = dialog || solidColor(parent.getBackground()) != null;
                        boolean keepOuter = outerStylable && ((queueId != 0 && child.getId() == queueId)
                                || (childTop - parentTop > insetThreshold));
                        if (keepOuter) {
                            wanted.remove(child);
                            break;
                        } else {
                            wanted.remove(parent);
                        }
                    }
                }
            }
            if (config.isSurfaceEnabled(SHEETS)) {
                int controlsId = ViewTreeAdapter.identifierOf(decor, "queue_controls_content_area");
                if (controlsId != 0) {
                    for (View view : new ArrayList<>(wanted.keySet())) {
                        if (view.getId() == controlsId) collectQueueButtons(view, wanted);
                    }
                }
            }
            for (View view : new ArrayList<>(styled.keySet())) {
                if (!wanted.containsKey(view)) {
                    styled.remove(view);
                    if (sheets.remove(view)) GlassLayer.remove(view);
                    store.restore(view);
                }
            }
            Set<View> under = Collections.newSetFromMap(new IdentityHashMap<>());
            wanted.forEach((view, shape) -> {
                if (shape == Shape.SHEET && !dialog) addPagesBelow(view, under);
            });
            for (View page : new ArrayList<>(pages)) {
                if (!under.contains(page)) PageBlur.setSheet(page, this, false);
            }
            pages.clear();
            pages.addAll(under);
            boolean blurBelow = overlay && (behind.get() != null || crossWindowBlur.test(context));
            boolean blur = blurBelow || !pages.isEmpty();
            clearMenu = dialog && behind.get() != null && wanted.entrySet().stream().anyMatch(entry ->
                    entry.getValue() == Shape.SHEET && (PLAIN_SHEET.equals(entry.getKey().getClass().getName())
                    || playerDialog && ViewTreeAdapter.identifierOf(decor, "queue_sheet") != entry.getKey().getId()));
            // Suppress the window-level zoom before the first traversal. Only
            // view translations are visible to the lens on the underlying page.
            if (clearMenu && !entered && savedAnimations == null && ValueAnimator.areAnimatorsEnabled()) {
                savedAnimations = window.getAttributes().windowAnimations;
                window.setWindowAnimations(0);
            } else if (!clearMenu) {
                finishEntrance(false);
            }
            for (Map.Entry<View, Shape> entry : wanted.entrySet()) {
                style(entry.getKey(), entry.getValue(), blur);
            }
            boolean sheetStyled = styled.keySet().stream()
                    .anyMatch(view -> wanted.get(view) == Shape.SHEET);
            sheets.clear();
            for (View view : styled.keySet()) if (wanted.get(view) == Shape.SHEET) sheets.add(view);
            blursBelow = blurBelow;
            View content = dialog && blurBelow && !sheetStyled && config.isSurfaceEnabled(SHEETS)
                    ? plainContent() : null;
            if (content != composed) {
                if (composed != null) {
                    GlassLayer.remove(composed);
                    store.restore(composed);
                }
                composed = content;
                if (content != null) GlassLayer.apply(content);
            }
            if (content != null && content.getHeight() > 0 && content.getHeight() < decor.getHeight()
                    && !store.hasCaptured(content)) {
                store.clipDecorated(content, new android.view.ViewOutlineProvider() {
                    @Override public void getOutline(View view, android.graphics.Outline outline) {
                        float radius = SHEET_RADIUS_DP * view.getResources().getDisplayMetrics().density;
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight() + (int) Math.ceil(radius), radius);
                    }
                });
            }
            setBlur(blurBelow && (sheetStyled || content != null), true);
            onPreDraw();
            note(wanted, content);
        }

        /** One line per kind of window, so that a log tells which panels were reached. */
        private void note(Map<View, Shape> wanted, View content) {
            if (wanted.isEmpty() && !dialog) return;
            String what = (dialog ? "dialog in " : "window of ") + context.getClass().getName() + ": "
                    + styled.size() + " of " + wanted.size() + " panels, " + (content != null ? "whole content, " : "")
                    + (!pages.isEmpty() ? "blurs " + pages.size() + " views" : blurred ? "blurs the page below" : "no blur");
            if (what.equals(noted)) return;
            noted = what;
            ModuleLog.info("Sheet: " + what);
        }

        /** Sheets inside a window slide without a layout pass. */
        @Override
        public boolean onPreDraw() {
            boolean open = false;
            View surface = composed != null && composed.getHeight() < decor.getHeight() ? composed : null;
            for (View sheet : sheets) {
                boolean glass = blursBelow || !pages.isEmpty() && isOpen(sheet);
                open |= glass;
                if (glass) {
                    GlassLayer.apply(sheet, clearMenu);
                    if (sheet.isShown() && (surface == null || sheet.getWidth() > surface.getWidth()
                            || sheet.getWidth() == surface.getWidth() && sheet.getHeight() > surface.getHeight())) {
                        surface = sheet;
                    }
                }
                else if (sheet.getLayerType() == View.LAYER_TYPE_HARDWARE) GlassLayer.remove(sheet);
            }
            slideIn(surface);
            followRim(open ? surface : null);
            blurPages(open);
            View below = behind.get();
            if (blurred && below != null) PageBlur.follow(below, this, surface, clearMenu);
            for (View page : pages) PageBlur.follow(page, this, surface);
            return true;
        }

        private boolean isOpen(View sheet) {
            if (!sheet.isShown() || sheet.getHeight() == 0) return false;
            Rect bounds = ViewTreeAdapter.computeWindowRect(sheet);
            int visible = Math.min(bounds.bottom, decor.getHeight()) - Math.max(bounds.top, 0);
            // A tall moving sheet gets its lens from the first visible pixel.
            return visible > 0 && sheet.getHeight() >= decor.getHeight() * OPEN_PART;
        }

        /** Repeating it changes nothing. */
        private void blurPages(boolean enable) {
            for (View page : pages) PageBlur.setSheet(page, this, enable);
        }

        /** Full-screen views painted before the sheet in the same window. */
        private void addPagesBelow(View sheet, Set<View> out) {
            View child = sheet;
            while (child != decor && child.getParent() instanceof ViewGroup parent) {
                for (int i = 0; i < parent.indexOfChild(child); i++) {
                    View page = parent.getChildAt(i);
                    if (page.getVisibility() == View.VISIBLE && page instanceof ViewGroup
                            && page.getWidth() >= decor.getWidth() * 0.9f && page.getHeight() >= decor.getHeight() * 0.5f) {
                        out.add(page);
                    }
                }
                child = parent;
            }
        }

        private View plainContent() {
            View compose = composeContent(decor);
            if (compose != null && compose.getHeight() >= decor.getHeight() * 0.3f) return compose;
            View content = decor.findViewById(android.R.id.content);
            return content instanceof ViewGroup group && group.getChildCount() > 0
                    && MediaSurfacePolicy.classifySubtree(group, null) != MediaSurfacePolicy.Mode.ACTIVE_VIDEO_SURFACE
                    ? group.getChildAt(0) : null;
        }

        private void put(Map<Integer, Shape> byId, String name, Shape shape) {
            int id = ViewTreeAdapter.identifierOf(decor, name);
            if (id != 0) byId.put(id, shape);
        }

        private void style(View view, Shape shape, boolean blur) {
            SheetDrawable current = styled.get(view);
            Drawable background = view.getBackground();
            if (current != null && background == current) return;
            float density = view.getResources().getDisplayMetrics().density;
            if (shape == Shape.BUTTON) {
                SheetDrawable drawable = SheetDrawable.glassButton(CARD_RADIUS_DP * density, density);
                styled.put(view, drawable);
                store.decorate(view, drawable);
                store.clipDecorated(view, android.view.ViewOutlineProvider.BACKGROUND);
                health.recordAttach(SHEETS);
                return;
            }
            Integer nativeColor = solidColor(background);
            boolean painted = nativeColor != null && (nativeColor >>> 24) != 0;
            int color;
            if (shape == Shape.CARD) {
                // The host's own lyrics colour wins; only an unpainted card gets one.
                if (painted) color = nativeColor;
                else if (background == null || nativeColor != null) color = LYRICS_CARD_COLOR;
                else return;
            } else {
                if (dialog && shape == Shape.SHEET && blur) {
                    String info = view.getClass().getName() + " bg="
                            + (background == null ? "none" : background.getClass().getName())
                            + " bounds=" + ViewTreeAdapter.computeWindowRect(view);
                    if (!info.equals(panelInfo)) {
                        ModuleLog.info("Sheet panel " + info);
                        panelInfo = info;
                    }
                    // The track dialog has a known panel but its own drawable need
                    // not expose a solid colour. Keep the glass on that panel.
                    if (!painted) nativeColor = 0xFF18191E;
                } else if (!painted && shape == Shape.SHEET && PLAIN_SHEET.equals(view.getClass().getName())
                        && background == null) {
                    nativeColor = 0xFF17171A;
                } else if (!painted) return;
                color = clearMenu && shape == Shape.SHEET ? android.graphics.Color.TRANSPARENT
                        : (nativeColor & 0x00FFFFFF) | ((blur ? GLASS_ALPHA : OPAQUE_ALPHA) << 24);
            }
            float top = shape == Shape.SHEET ? SHEET_RADIUS_DP * density
                    : shape == Shape.CARD ? CARD_RADIUS_DP * density : 0f;
            float bottom = shape == Shape.CARD ? top : 0f;
            // The moving overlay already draws the rim above blurred sheets; flat inner areas draw none.
            float stroke = shape == Shape.FLAT || (blur && shape == Shape.SHEET) ? 0f : density;
            SheetDrawable drawable = new SheetDrawable(color, top, bottom, stroke);
            styled.put(view, drawable);
            store.decorate(view, drawable);
            if (shape == Shape.SHEET) store.clipDecorated(view, android.view.ViewOutlineProvider.BACKGROUND);
            health.recordAttach(shape == Shape.CARD ? LYRICS : SHEETS);
        }

        private void collectQueueButtons(View container, Map<View, Shape> out) {
            if (!(container instanceof ViewGroup group) || container.getWidth() <= 0) return;
            float density = container.getResources().getDisplayMetrics().density;
            float minW = 48f * density;
            float maxW = container.getWidth() * 0.65f;
            float minH = 36f * density;
            float maxH = 120f * density;
            collectQueueButtonsRecursive(group, minW, maxW, minH, maxH, 4, out);
        }

        private void collectQueueButtonsRecursive(
                ViewGroup group, float minW, float maxW, float minH, float maxH, int depth, Map<View, Shape> out) {
            if (depth <= 0 || SurfaceDecorator.holdsRecycledContent(group)) return;
            float slop = 4f * group.getResources().getDisplayMetrics().density;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE || out.containsKey(child)) continue;
                int w = child.getWidth();
                int h = child.getHeight();
                if (w >= minW && w <= maxW && h >= minH && h <= maxH
                        && (child.isClickable() || child.getBackground() != null)) {
                    // If a clickable wrapper holds a single full-size painted card child, style the card.
                    if (child instanceof ViewGroup wrapper && wrapper.getChildCount() == 1) {
                        View only = wrapper.getChildAt(0);
                        if (only.getVisibility() == View.VISIBLE && only.getBackground() != null
                                && only.getWidth() >= w - slop && only.getHeight() >= h - slop) {
                            out.put(only, Shape.BUTTON);
                            continue;
                        }
                    }
                    out.put(child, Shape.BUTTON);
                    continue;
                }
                if (child instanceof ViewGroup nested) {
                    collectQueueButtonsRecursive(nested, minW, maxW, minH, maxH, depth - 1, out);
                }
            }
        }

        private void collect(View view, Map<Integer, Shape> byId, Map<View, Shape> out) {
            if (view.getVisibility() != View.VISIBLE) return;
            Shape shape = byId.get(view.getId());
            if (shape == null && byId.containsValue(Shape.SHEET)
                    && PLAIN_SHEET.equals(view.getClass().getName())) shape = Shape.SHEET;
            // A card with no height is an empty stub: draw nothing until the host fills it.
            if (shape != null && (shape != Shape.CARD || view.getHeight() > 0)) {
                out.put(view, shape);
            }
            if (!(view instanceof ViewGroup group)
                    || SurfaceDecorator.holdsRecycledContent(view)) {
                return;
            }
            for (int i = 0; i < group.getChildCount(); i++) {
                collect(group.getChildAt(i), byId, out);
            }
        }

        /**
         * @param notify push the attributes to the window manager; off while the window is being
         *               removed, where only the values kept for a later show need resetting
         */
        private void setBlur(boolean enable, boolean notify) {
            if (enable == blurred) {
                if (enable) {
                    float dim = clearMenu ? 0f : Math.min(savedDim, GLASS_DIM);
                    if (window.getAttributes().dimAmount != dim) window.setDimAmount(dim);
                }
                return;
            }
            WindowManager.LayoutParams attributes = window.getAttributes();
            View page = behind.get();
            PageBlur.setSheet(page, this, enable);
            if (enable) {
                savedDim = attributes.dimAmount;
                attributes.dimAmount = clearMenu ? 0f : Math.min(savedDim, GLASS_DIM);
                hadBlurFlag = (attributes.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0;
                savedBlurRadius = attributes.getBlurBehindRadius();
                if (page != null) attributes.flags &= ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                else attributes.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                if (page == null) attributes.setBlurBehindRadius(
                        Math.round(BLUR_RADIUS_DP * context.getResources().getDisplayMetrics().density));
            } else {
                attributes.dimAmount = savedDim;
                if (hadBlurFlag) attributes.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                else attributes.flags &= ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                attributes.setBlurBehindRadius(savedBlurRadius);
            }
            blurred = enable;
            if (notify) window.setAttributes(attributes);
        }

        void close(boolean detaching) {
            decor.removeOnAttachStateChangeListener(this);
            ViewTreeObserver tree = decor.getViewTreeObserver();
            if (tree.isAlive()) {
                tree.removeOnGlobalLayoutListener(this);
                tree.removeOnPreDrawListener(this);
            }
            finishEntrance(detaching);
            followRim(null);
            blurPages(false);
            pages.clear();
            sheets.forEach(GlassLayer::remove);
            sheets.clear();
            if (composed != null) GlassLayer.remove(composed);
            composed = null;
            styled.clear();
            store.restoreAll();
            setBlur(false, !detaching);
        }
    }

    /** The first view that draws with Compose, or null. */
    private static View composeContent(View view) {
        if (view.getVisibility() != View.VISIBLE) return null;
        for (Class<?> type = view.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().startsWith("androidx.compose.ui.platform.")) return view;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = composeContent(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** The single colour a background paints, or {@code null} when it cannot be known. */
    private static Integer solidColor(Drawable drawable) {
        if (drawable instanceof ColorDrawable color) return color.getColor();
        if (drawable instanceof GradientDrawable shape) {
            return shape.getColor() == null ? null : shape.getColor().getDefaultColor();
        }
        if (drawable instanceof InsetDrawable inset) return solidColor(inset.getDrawable());
        if (drawable instanceof LayerDrawable layers && layers.getNumberOfLayers() > 0) {
            return solidColor(layers.getDrawable(0));
        }
        return null;
    }
}
