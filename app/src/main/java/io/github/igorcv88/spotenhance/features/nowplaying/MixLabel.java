package io.github.igorcv88.spotenhance.features.nowplaying;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.animation.LinearInterpolator;

/** The word "AutoMix" when a transition begins: colours run through the letters and a little glitter around them. */
final class MixLabel {
    static final String TEXT = "AutoMix";
    static final int SHOWN_MS = 6000;
    private static final int STILL_MS = 2500;
    private static final float IN_MS = 350;
    private static final float OUT_MS = 800;
    private static final float SWEEP_MS = 1900;
    private static final int STARS = 16;
    private static final int[] COLOURS = {0xFFFFFFFF, 0xFFFF6FB5, 0xFFFFB25E, 0xFFFFF07A, 0xFF6BF5B8, 0xFF67CBFF,
            0xFFB98CFF, 0xFFFFFFFF, 0xFFFFFFFF};

    private final float density;
    private final Runnable changed;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Matrix move = new Matrix();
    private final float width;
    private final LinearGradient colours;
    private ValueAnimator clock;
    private boolean still;
    /** Milliseconds since the word appeared, or -1. */
    private float time = -1;

    MixLabel(float density, Runnable changed) {
        this.density = density;
        this.changed = changed;
        text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        text.setTextSize(20 * density);
        // Readable on any cover without a plate behind it.
        text.setShadowLayer(7 * density, 0, density, 0xB3000000);
        width = text.measureText(TEXT);
        colours = new LinearGradient(0, 0, width * 2, width * 0.5f, COLOURS, null, Shader.TileMode.REPEAT);
    }

    boolean isShown() {
        return time >= 0;
    }

    void start(boolean animate) {
        stop();
        still = !animate;
        time = 0;
        changed.run();
        // Animators are instant when the user has switched them off, so a still word needs its own clock.
        clock = ValueAnimator.ofFloat(0, SHOWN_MS);
        clock.setDuration(SHOWN_MS);
        clock.setInterpolator(new LinearInterpolator());
        if (still) return;
        clock.addUpdateListener(frame -> {
            time = (float) frame.getAnimatedValue();
            if (time >= SHOWN_MS) time = -1;
            changed.run();
        });
        clock.start();
    }

    /** How long a word that does not move stays; the caller then hides it. */
    static int stillMs() {
        return STILL_MS;
    }

    void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        if (time < 0) return;
        time = -1;
        changed.run();
    }

    void draw(Canvas canvas, float left, float baseline) {
        if (time < 0) return;
        float alpha = still ? 1 : Math.min(1, Math.min(time / IN_MS, (SHOWN_MS - time) / OUT_MS));
        if (alpha <= 0) return;
        int save = canvas.save();
        canvas.translate(left, baseline + (still ? 0 : (1 - Math.min(1, time / IN_MS)) * 6 * density));
        move.setTranslate(still ? 0 : width * 2 * (time / SWEEP_MS), 0);
        colours.setLocalMatrix(move);
        text.setShader(colours);
        text.setAlpha(Math.round(alpha * 255));
        canvas.drawText(TEXT, 0, 0, text);
        if (!still) for (int i = 0; i < STARS; i++) drawStar(canvas, i, alpha);
        canvas.restoreToCount(save);
    }

    /** Every star has its own place, colour and rhythm, always the same ones. */
    private void drawStar(Canvas canvas, int i, float alpha) {
        float seed = i * 0.618034f % 1;
        float other = i * 0.754878f % 1;
        float phase = (time / (900 + 700 * other) + seed) % 1;
        float glow = (float) Math.sin(Math.PI * phase);
        float size = (1.6f + 2.8f * other) * density * glow;
        if (size < 0.3f) return;
        float x = -8 * density + (width + 24 * density) * seed;
        float y = -20 * density + 26 * density * other - 5 * density * phase;
        shape.rewind();
        shape.moveTo(x, y - size);
        shape.quadTo(x, y, x + size, y);
        shape.quadTo(x, y, x, y + size);
        shape.quadTo(x, y, x - size, y);
        shape.quadTo(x, y, x, y - size);
        int colour = COLOURS[i % COLOURS.length];
        star.setColor(Color.argb(Math.round(alpha * glow * 255), Color.red(colour), Color.green(colour), Color.blue(colour)));
        canvas.drawPath(shape, star);
    }
}
