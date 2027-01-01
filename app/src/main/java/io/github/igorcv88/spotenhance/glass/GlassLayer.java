package io.github.igorcv88.spotenhance.glass;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.view.View;

/**
 * Turns dark panels into tinted glass where the host paints panel and contents in one go, as Compose
 * does: dark pixels let what is behind shine through, while text, icons and covers stay solid.
 */
public final class GlassLayer {
    /** How much of a black pixel stays. */
    public static final float DARK_ALPHA = 0.66f;

    private GlassLayer() {}

    public static ColorMatrix matrix() {
        float gain = 1.6f;
        return new ColorMatrix(new float[]{
                1, 0, 0, 0, 0,
                0, 1, 0, 0, 0,
                0, 0, 1, 0, 0,
                0.30f * gain, 0.59f * gain, 0.11f * gain, DARK_ALPHA, 0});
    }

    public static void apply(View view) {
        if (view.getLayerType() == View.LAYER_TYPE_HARDWARE) return;
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(matrix()));
        view.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }

    public static void remove(View view) {
        view.setLayerType(View.LAYER_TYPE_NONE, null);
    }
}
