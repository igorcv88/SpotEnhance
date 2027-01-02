package io.github.igorcv88.spotenhance.features.sheets;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Frosted sheet material: the host's own colour at high opacity with a light rim along the top,
 * or a translucent glass tile with a subtle full border for queue control buttons.
 * It records no backdrop and allocates no offscreen layer, so any sheet size is free.
 */
final class SheetDrawable extends Drawable {
    private static final int BUTTON_FILL_TOP = 0x24FFFFFF;
    private static final int BUTTON_FILL_BOTTOM = 0x0EFFFFFF;
    private static final int BUTTON_RIM_TOP = 0x58FFFFFF;
    private static final int BUTTON_RIM_BOTTOM = 0x24FFFFFF;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Path rimShape = new Path();
    private final float[] radii;
    private final int alpha;
    private final boolean glassButton;
    private int fillColor;

    SheetDrawable(int color, float topRadiusPx, float bottomRadiusPx, float strokePx) {
        this(color, topRadiusPx, bottomRadiusPx, strokePx, false);
    }

    static SheetDrawable glassButton(float radiusPx, float strokePx) {
        return new SheetDrawable(BUTTON_FILL_TOP, radiusPx, radiusPx, strokePx, true);
    }

    private SheetDrawable(int color, float topRadiusPx, float bottomRadiusPx, float strokePx, boolean glassButton) {
        this.glassButton = glassButton;
        radii = new float[]{topRadiusPx, topRadiusPx, topRadiusPx, topRadiusPx,
                bottomRadiusPx, bottomRadiusPx, bottomRadiusPx, bottomRadiusPx};
        fillColor = color;
        alpha = color >>> 24;
        fill.setColor(color);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(strokePx);
        rim.setColor(glassButton ? BUTTON_RIM_TOP : 0x85FFFFFF);
    }

    int fillColor() {
        return fillColor;
    }

    boolean isGlassButton() {
        return glassButton;
    }

    float rimStrokePx() {
        return rim.getStrokeWidth();
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        shape.reset();
        shape.addRoundRect(new RectF(bounds), radii, Path.Direction.CW);
        if (glassButton) {
            rimShape.reset();
            float inset = rim.getStrokeWidth() / 2f;
            RectF inner = new RectF(bounds.left + inset, bounds.top + inset,
                    bounds.right - inset, bounds.bottom - inset);
            float r = Math.max(0f, radii[0] - inset);
            rimShape.addRoundRect(inner, r, r, Path.Direction.CW);
            fill.setShader(new LinearGradient(0, bounds.top, 0, bounds.bottom,
                    BUTTON_FILL_TOP, BUTTON_FILL_BOTTOM, Shader.TileMode.CLAMP));
            rim.setShader(new LinearGradient(0, bounds.top, 0, bounds.bottom,
                    BUTTON_RIM_TOP, BUTTON_RIM_BOTTOM, Shader.TileMode.CLAMP));
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (alpha != 0) canvas.drawPath(shape, fill);
        if (rim.getStrokeWidth() == 0f) return;
        if (glassButton) {
            canvas.drawPath(rimShape, rim);
            return;
        }
        int save = canvas.save();
        if (alpha != 0) canvas.clipRect(getBounds().left, getBounds().top, getBounds().right,
                getBounds().top + Math.max(radii[0], rim.getStrokeWidth() * 2f));
        canvas.drawPath(shape, rim);
        canvas.restoreToCount(save);
    }

    @Override
    public void getOutline(Outline outline) {
        Rect bounds = getBounds();
        // An outline has one radius, so square bottom corners are pushed past the view's edge.
        int overhang = radii[4] < radii[0] ? (int) Math.ceil(radii[0]) : 0;
        outline.setRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom + overhang,
                radii[0]);
    }

    @Override
    public void setAlpha(int hostAlpha) {
        fill.setAlpha(alpha * Math.max(0, Math.min(255, hostAlpha)) / 255);
        fillColor = fill.getColor();
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {}

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
