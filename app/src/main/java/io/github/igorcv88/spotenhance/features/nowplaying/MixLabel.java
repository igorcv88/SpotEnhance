package io.github.igorcv88.spotenhance.features.nowplaying;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.animation.LinearInterpolator;

/** Visibility belongs to MixSignal. Only the white highlight has a clock. */
final class MixLabel {
    static final String TEXT = "Mixing";
    private static final int BASE = 0xACFFFFFF;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix move = new Matrix();
    private final Runnable changed;
    private final LinearGradient light;
    private final float width;
    private ValueAnimator clock;
    private boolean shown;

    MixLabel(float density, Runnable changed) {
        this.changed = changed;
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setTextSize(10 * density);
        text.setShadowLayer(1.5f * density, 0, density / 2, 0x66000000);
        width = text.measureText(TEXT);
        light = new LinearGradient(-width * .32f, 0, width * .32f, 0,
                new int[]{BASE, 0xFFFFFFFF, BASE}, null, Shader.TileMode.CLAMP);
    }

    void start(boolean animate) {
        stop();
        shown = true;
        text.setColor(animate ? 0xFFFFFFFF : BASE);
        text.setShader(animate ? light : null);
        changed.run();
        if (!animate) return;
        clock = ValueAnimator.ofFloat(-width, width);
        clock.setInterpolator(new LinearInterpolator());
        clock.setDuration(1850);
        clock.setRepeatCount(ValueAnimator.INFINITE);
        clock.addUpdateListener(frame -> {
            move.setTranslate((float) frame.getAnimatedValue(), 0);
            light.setLocalMatrix(move);
            changed.run();
        });
        clock.start();
    }

    void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        if (!shown) return;
        shown = false;
        changed.run();
    }

    boolean isShown() { return shown; }

    void draw(Canvas canvas, float center, float baseline) {
        if (!shown) return;
        int save = canvas.save();
        canvas.translate(center, baseline);
        canvas.drawText(TEXT, 0, 0, text);
        canvas.restoreToCount(save);
    }
}
