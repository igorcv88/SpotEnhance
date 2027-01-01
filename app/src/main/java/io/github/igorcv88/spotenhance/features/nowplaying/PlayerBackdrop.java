package io.github.igorcv88.spotenhance.features.nowplaying;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import java.util.List;

/**
 * Background of the full player: the cover from edge to edge at the top, melting into a soft blur of its own
 * colours. Covers dissolve into each other; during a mix slowly, with a subtle highlight.
 */
final class PlayerBackdrop extends Drawable {
    /** Height of the cover as a part of the screen: it reaches down to the controls. */
    private static final float TALL = 0.78f;
    /** Hides the corners the host has rounded. */
    private static final float CORNERS = 1.03f;
    /** The cover starts to melt here, as a part of its height. */
    private static final float SOLID = 0.68f;
    private static final float ZOOM = 0.05f;
    private static final int DIM = 0xFF9A9A9A;

    private static final class Layer {
        final PlayerArtwork artwork;
        final Paint cover = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float width;

        Layer(PlayerArtwork artwork) {
            this.artwork = artwork;
        }

        /** The cover with its lower part fading out, in one shader instead of an offscreen layer. */
        void prepare(float size) {
            if (width == size) return;
            width = size;
            Bitmap image = artwork.image();
            BitmapShader picture = new BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float scale = size / (float) Math.min(image.getWidth(), image.getHeight())
                    * (artwork.rounded() ? CORNERS : 1);
            Matrix matrix = new Matrix();
            matrix.setScale(scale, scale);
            matrix.postTranslate((size - image.getWidth() * scale) / 2, (size - image.getHeight() * scale) / 2);
            picture.setLocalMatrix(matrix);
            Shader fade = new LinearGradient(0, 0, 0, size,
                    new int[]{Color.BLACK, Color.BLACK, 0x8C000000, 0x26000000, 0},
                    new float[]{0, SOLID, 0.84f, 0.95f, 1}, Shader.TileMode.CLAMP);
            cover.setShader(new ComposeShader(picture, fade, PorterDuff.Mode.DST_IN));
        }
    }

    private final float density;
    private final Paint soft = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint scrim = new Paint();
    private final RectF area = new RectF();
    private Layer shown;
    private Layer incoming;
    private float progress;
    private final MixLabel label;
    private final GlassPlate glass;
    private List<GlassPlate.Bubble> bubbles = List.of();
    private float labelCenter;
    private float labelBaseline;
    private ValueAnimator blend;

    PlayerBackdrop(float density) {
        this.density = density;
        glass = new GlassPlate(density);
        label = new MixLabel(density, this::invalidateSelf);
        soft.setColorFilter(new PorterDuffColorFilter(DIM, PorterDuff.Mode.MULTIPLY));
    }

    /** The cover that is on screen or on its way, or null. */
    PlayerArtwork target() {
        Layer layer = incoming != null ? incoming : shown;
        return layer == null ? null : layer.artwork;
    }

    /** @param durationMs 0 changes at once */
    void show(PlayerArtwork next, int durationMs, boolean slow) {
        if (blend != null) blend.cancel();
        blend = null;
        if (incoming != null) {
            // Goes on from whatever is more visible.
            if (progress >= 0.5f) shown = incoming;
            incoming = null;
        }
        progress = 0;
        if (shown == null || durationMs <= 0) {
            shown = new Layer(next);
            invalidateSelf();
            return;
        }
        Layer layer = new Layer(next);
        incoming = layer;
        blend = ValueAnimator.ofFloat(0, 1);
        blend.setDuration(durationMs);
        blend.setInterpolator(slow ? new AccelerateDecelerateInterpolator() : new LinearInterpolator());
        blend.addUpdateListener(frame -> {
            if (incoming != layer) return;
            progress = (float) frame.getAnimatedValue();
            if (progress >= 1) {
                shown = layer;
                incoming = null;
                progress = 0;
            }
            invalidateSelf();
        });
        blend.start();
    }

    /** Puts a sharper copy in the place of the cover on screen. */
    void sharpen(PlayerArtwork better) {
        Layer layer = new Layer(better);
        if (incoming != null) {
            // The running blend follows its own layer.
            return;
        }
        shown = layer;
        invalidateSelf();
    }

    void setBubbles(List<GlassPlate.Bubble> next) {
        if (next.equals(bubbles)) return;
        bubbles = List.copyOf(next);
        invalidateSelf();
    }

    List<GlassPlate.Bubble> bubbles() {
        return bubbles;
    }

    /** Where the word appears, from the top left. */
    void labelAt(float center, float baseline) {
        if (labelCenter == center && labelBaseline == baseline) return;
        labelCenter = center;
        labelBaseline = baseline;
        invalidateSelf();
    }

    /** Call when a transition becomes audible. */
    void announceMix(boolean animate) {
        label.start(animate);
    }

    void hideLabel() {
        label.stop();
    }

    boolean showsLabel() {
        return label.isShown();
    }

    void stop() {
        if (blend != null) blend.cancel();
        label.stop();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty() || shown == null) return;
        int save = canvas.save();
        canvas.translate(bounds.left, bounds.top);
        int width = bounds.width();
        int height = bounds.height();
        // In landscape the cover would push everything else away.
        float size = height > width ? Math.max(width, height * TALL) : 0;
        paint(canvas, shown, 1, 1 + ZOOM * progress, width, height, size);
        if (incoming != null) paint(canvas, incoming, progress, 1 + ZOOM * (1 - progress), width, height, size);
        float top = 132 * density;
        scrim.setShader(new LinearGradient(0, 0, 0, top, 0x73000000, 0, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, top, scrim);
        for (GlassPlate.Bubble bubble : bubbles) glass.draw(canvas, bubble);
        label.draw(canvas, labelCenter, labelBaseline);
        canvas.restoreToCount(save);
    }

    private void paint(Canvas canvas, Layer layer, float alpha, float zoom, int width, int height, float size) {
        soft.setAlpha(Math.round(alpha * 255));
        area.set(0, 0, width, height);
        canvas.drawBitmap(layer.artwork.soft(), null, area, soft);
        if (size == 0 || layer.artwork.image().isRecycled()) return;
        layer.prepare(size);
        layer.cover.setAlpha(Math.round(alpha * 255));
        int save = canvas.save();
        canvas.translate((width - size) / 2, 0);
        canvas.scale(zoom, zoom, size / 2, size / 2);
        canvas.drawRect(0, 0, size, size, layer.cover);
        canvas.restoreToCount(save);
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
