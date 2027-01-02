package io.github.igorcv88.spotenhance.features.nowplaying;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Round glass bubble behind a button of the full player. What lies behind it is the cover or its soft blur,
 * so a light fill and a rim that catches light from above are all that glass adds.
 */
final class GlassPlate extends Drawable {
    /** Where a button of a row is drawn. */
    record Bubble(float x, float y, float alpha, float span) {
        Bubble(float x, float y, float alpha) { this(x, y, alpha, 0); }
    }

    private static final float DIAMETER_DP = 42f;
    private static final float MIN_ICON_DP = 12f;
    private static final float MAX_ICON_DP = 72f;
    /** Middle of the icon that a wide view, such as a Bluetooth device or Jam pill, starts with. */
    private static final float LEADING_ICON_DP = 24f;
    private static final float WIDE_ICON_DP = 52f;
    private static final int FILL_TOP = 0x0CFFFFFF;
    private static final int FILL_BOTTOM = 0x02000000;
    private static final int RIM_TOP = 0x60FFFFFF;
    private static final int RIM_BOTTOM = 0x1FFFFFFF;

    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float shaded;

    GlassPlate(float density) {
        this.density = density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(density);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        paint(canvas, bounds.exactCenterX(), bounds.exactCenterY(),
                Math.min(DIAMETER_DP * density, Math.min(bounds.width(), bounds.height())) / 2, 1, 0);
    }

    void draw(Canvas canvas, Bubble bubble) {
        paint(canvas, bubble.x(), bubble.y(), DIAMETER_DP * density / 2, bubble.alpha(), bubble.span() / 2);
    }

    private void paint(Canvas canvas, float x, float y, float radius, float alpha, float half) {
        if (radius != shaded) {
            shaded = radius;
            fill.setShader(new LinearGradient(0, -radius, 0, radius, FILL_TOP, FILL_BOTTOM, Shader.TileMode.CLAMP));
            rim.setShader(new LinearGradient(0, -radius, 0, radius, RIM_TOP, RIM_BOTTOM, Shader.TileMode.CLAMP));
        }
        fill.setAlpha(Math.round(alpha * 255));
        rim.setAlpha(Math.round(alpha * 255));
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.drawRoundRect(-half - radius, -radius, half + radius, radius, radius, radius, fill);
        float edge = radius - density / 2;
        canvas.drawRoundRect(-half - edge, -edge, half + edge, edge, edge, edge, rim);
        canvas.restoreToCount(save);
    }

    /**
     * The buttons of a row, in coordinates of the page. Rows clip what sticks out of them, so the page draws these.
     */
    static List<Bubble> buttonsOf(View row, ViewGroup page) {
        if (!(row instanceof ViewGroup group)) return List.of();
        float x = 0;
        float y = 0;
        float alpha = 1;
        for (View v = row; v != page; v = (View) v.getParent()) {
            if (v.getVisibility() != View.VISIBLE || !(v.getParent() instanceof View parent)) return List.of();
            x += v.getX() - parent.getScrollX();
            y += v.getY() - parent.getScrollY();
            alpha *= v.getAlpha();
        }
        float density = row.getResources().getDisplayMetrics().density;
        List<Bubble> found = new ArrayList<>();
        collect(group, x, y, alpha, density, found);
        // Pair adjacent actions on the trailing side only. Hit targets remain native.
        boolean rtl = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        found.sort((a, b) -> Float.compare(a.x(), b.x()));
        if (found.size() >= 2) {
            int index = rtl ? 0 : found.size() - 2;
            Bubble a = found.get(index);
            Bubble b = found.get(index + 1);
            float distance = b.x() - a.x();
            float mid = x + row.getWidth() / 2f;
            if ((rtl ? b.x() < mid : a.x() > mid) && distance <= 60 * density
                    && Math.abs(a.y() - b.y()) <= 6 * density) {
                found.set(index, new Bubble((a.x() + b.x()) / 2, (a.y() + b.y()) / 2,
                        Math.min(a.alpha(), b.alpha()), distance));
                found.remove(index + 1);
            }
        }
        return found;
    }

    private static void collect(ViewGroup group, float x, float y, float alpha, float density, List<Bubble> out) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            float seen = alpha * child.getAlpha();
            if (child.getVisibility() != View.VISIBLE || seen == 0 || child instanceof TextView) continue;
            float left = x + child.getX();
            float top = y + child.getY();
            float width = child.getWidth();
            float height = child.getHeight();
            if (child instanceof ViewGroup inner && !child.getClass().getName().startsWith("androidx.compose.")) {
                collect(inner, left, top, seen, density, out);
                continue;
            }
            if (Math.min(width, height) < MIN_ICON_DP * density || height > MAX_ICON_DP * density) continue;
            boolean wide = width > Math.max(height * 1.25f, WIDE_ICON_DP * density);
            float leading = Math.min(height / 2f, LEADING_ICON_DP * density);
            boolean rtl = child.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                    || group.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            float middle = !wide ? left + width / 2f
                    : rtl ? left + width - leading : left + leading;
            boolean known = out.stream().anyMatch(other -> Math.abs(other.x() - middle) < DIAMETER_DP * density / 2);
            if (!known) out.add(new Bubble(middle, top + height / 2, seen));
        }
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
