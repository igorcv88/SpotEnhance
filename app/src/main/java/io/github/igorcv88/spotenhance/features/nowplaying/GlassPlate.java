package io.github.igorcv88.spotenhance.features.nowplaying;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;

/**
 * Glass behind controls of the full player. What lies behind them is a soft blur already, so a light fill
 * and a rim that catches light from above are all that glass adds.
 */
final class GlassPlate extends Drawable {
    private static final int FILL_TOP = 0x30FFFFFF;
    private static final int FILL_BOTTOM = 0x17FFFFFF;
    private static final int RIM_TOP = 0x80FFFFFF;
    private static final int RIM_BOTTOM = 0x1FFFFFFF;

    private final WeakReference<View> host;
    private final boolean round;
    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF area = new RectF();

    /** @param round a circle around the middle instead of a capsule around the contents */
    GlassPlate(View host, boolean round) {
        this.host = new WeakReference<>(host);
        this.round = round;
        this.density = host.getResources().getDisplayMetrics().density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(density);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        place(bounds);
        fill.setShader(new LinearGradient(0, area.top, 0, area.bottom, FILL_TOP, FILL_BOTTOM, Shader.TileMode.CLAMP));
        rim.setShader(new LinearGradient(0, area.top, 0, area.bottom, RIM_TOP, RIM_BOTTOM, Shader.TileMode.CLAMP));
        float radius = Math.min(area.width(), area.height()) / 2;
        canvas.drawRoundRect(area, radius, radius, fill);
        area.inset(density / 2, density / 2);
        canvas.drawRoundRect(area, radius - density / 2, radius - density / 2, rim);
    }

    RectF place(Rect bounds) {
        area.set(bounds);
        if (round) {
            float half = Math.min(42 * density, Math.min(bounds.width(), bounds.height())) / 2;
            area.set(bounds.exactCenterX() - half, bounds.exactCenterY() - half,
                    bounds.exactCenterX() + half, bounds.exactCenterY() + half);
            return area;
        }
        // The container can reach below the buttons, for example under the gesture bar.
        float top = Float.MAX_VALUE;
        float bottom = -1;
        if (host.get() instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE || child.getHeight() == 0 || child.getWidth() == 0) continue;
                top = Math.min(top, child.getTop());
                bottom = Math.max(bottom, child.getBottom());
            }
        }
        if (bottom > top) {
            area.top = Math.max(bounds.top, top - 4 * density);
            area.bottom = Math.min(bounds.bottom, bottom + 4 * density);
        }
        area.inset(8 * density, 0);
        return area;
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
