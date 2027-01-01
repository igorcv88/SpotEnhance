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
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * Background of the full player: the cover from edge to edge at the top, melting into a soft blur of its own
 * colours. Covers dissolve into each other; during a mix slowly, with a small label.
 */
final class PlayerBackdrop extends Drawable {
    static final String LABEL = "AutoMix";
    private static final int MIX_MS = 900;
    /** Height of the cover while mixing, as a part of the screen: it reaches down to the controls. */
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
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF area = new RectF();
    private Layer shown;
    private Layer incoming;
    private float progress;
    /** 0 normally, 1 while mixing. */
    private float mix;
    private float labelMiddle;
    private ValueAnimator blend;
    private ValueAnimator mixFade;
    private boolean mixing;

    PlayerBackdrop(float density) {
        this.density = density;
        soft.setColorFilter(new PorterDuffColorFilter(DIM, PorterDuff.Mode.MULTIPLY));
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setTextSize(13 * density);
        text.setTextAlign(Paint.Align.CENTER);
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

    /** @param middle height of the label, or 0 to place it by itself */
    void labelAt(float middle) {
        if (labelMiddle == middle) return;
        labelMiddle = middle;
        if (mix > 0) invalidateSelf();
    }

    void mixing(boolean now, boolean animate) {
        if (now == mixing) return;
        mixing = now;
        if (mixFade != null) mixFade.cancel();
        mixFade = null;
        if (!animate) {
            mix = now ? 1 : 0;
            invalidateSelf();
            return;
        }
        mixFade = ValueAnimator.ofFloat(mix, now ? 1 : 0);
        mixFade.setDuration(MIX_MS);
        mixFade.setInterpolator(new AccelerateDecelerateInterpolator());
        mixFade.addUpdateListener(frame -> {
            mix = (float) frame.getAnimatedValue();
            invalidateSelf();
        });
        mixFade.start();
    }

    void stop() {
        if (blend != null) blend.cancel();
        if (mixFade != null) mixFade.cancel();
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
        float size = height > width ? width + Math.max(0, height * TALL - width) * mix : 0;
        paint(canvas, shown, 1, 1 + ZOOM * progress, width, height, size);
        if (incoming != null) paint(canvas, incoming, progress, 1 + ZOOM * (1 - progress), width, height, size);
        float top = 132 * density;
        scrim.setShader(new LinearGradient(0, 0, 0, top, 0x73000000, 0, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, top, scrim);
        if (mix > 0) drawLabel(canvas, width, labelMiddle > 0 ? labelMiddle : height * 0.69f);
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

    private void drawLabel(Canvas canvas, int width, float middle) {
        float half = text.measureText(LABEL) / 2 + 12 * density;
        float reach = 14 * density;
        area.set(width / 2f - half, middle - reach, width / 2f + half, middle + reach);
        pill.setColor(Color.argb(Math.round(0x3D * mix), 255, 255, 255));
        canvas.drawRoundRect(area, reach, reach, pill);
        text.setColor(Color.argb(Math.round(0xF0 * mix), 255, 255, 255));
        canvas.drawText(LABEL, width / 2f, middle - (text.ascent() + text.descent()) / 2, text);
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
