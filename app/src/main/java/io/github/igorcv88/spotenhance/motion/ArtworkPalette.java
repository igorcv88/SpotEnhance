package io.github.igorcv88.spotenhance.motion;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;

public final class ArtworkPalette {
    private ArtworkPalette() {}

    /** The layer a crossfading {@link LayerDrawable} is fading in; other drawables unchanged. */
    public static Drawable visibleLayer(Drawable image) {
        while (image instanceof LayerDrawable layers && layers.getNumberOfLayers() > 0) {
            image = layers.getDrawable(layers.getNumberOfLayers() - 1);
        }
        return image;
    }

    public static VisualTrackState read(Drawable source) {
        Drawable image = visibleLayer(source);
        if (image instanceof ColorDrawable color) {
            return state(image, color.getColor(), color.getColor());
        }
        return image instanceof BitmapDrawable drawable ? readBitmap(drawable.getBitmap()) : null;
    }

    /** Samples a CPU-readable bitmap; {@code HARDWARE} bitmaps must be copied first. */
    public static VisualTrackState readBitmap(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled() || bitmap.getConfig() == Bitmap.Config.HARDWARE) {
            return null;
        }
        int r = 0, g = 0, b = 0, count = 0;
        for (int y = 1; y < 16; y += 2) {
            for (int x = 1; x < 16; x += 2) {
                int pixel = bitmap.getPixel(bitmap.getWidth() * x / 16, bitmap.getHeight() * y / 16);
                if (Color.alpha(pixel) < 128) continue;
                r += Color.red(pixel);
                g += Color.green(pixel);
                b += Color.blue(pixel);
                count++;
            }
        }
        return count == 0 ? null : state(bitmap, bitmap.getGenerationId(),
                Color.rgb(r / count, g / count, b / count));
    }

    private static VisualTrackState state(Object source, int generation, int color) {
        if (Color.alpha(color) < 128) return null;
        int tint = Color.argb(112, Color.red(color) / 3, Color.green(color) / 3, Color.blue(color) / 3);
        return new VisualTrackState(System.identityHashCode(source), generation, tint);
    }
}
