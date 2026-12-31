package io.github.igorcv88.spotenhance.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.glass.GlassMaterial;
import io.github.igorcv88.spotenhance.glass.LensShader;

/**
 * Isolated optical calibration testbench view (PR A gate).
 *
 * <p>Draws a calibrated high-contrast backdrop (grid lines, pure RGB bars, AMOLED #000000 band,
 * and crisp white typography), records ONLY the backdrop into a bounded {@code RenderNode}
 * (proving zero self-reflection of the foreground controls), applies blur + {@link LensShader},
 * and overlays crisp foreground text/controls on top. Dragging moves the lens across the grid.</p>
 */
public final class CalibrationGridView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF lensRect = new RectF();
    private final FeatureHealth health = new FeatureHealth();

    private ConfigSnapshot config = ConfigSnapshot.bootstrapDefault().toBuilder()
            .enabled(true)
            .effectsEnabled(true)
            .build();
    private RenderNode blurNode;
    private RenderNode clipNode;
    private LensShader lensShader;
    private int cachedFingerprint = Integer.MIN_VALUE;
    private float lensCenterX = -1f;
    private float lensCenterY = -1f;
    private float scrollOffsetPx = 0f;

    public CalibrationGridView(Context context) {
        super(context);
        float d = context.getResources().getDisplayMetrics().density;
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(14f * d);
        textPaint.setFakeBoldText(true);
    }

    public void setConfig(ConfigSnapshot snapshot) {
        if (snapshot == null) return;
        this.config = snapshot;
        this.cachedFingerprint = Integer.MIN_VALUE;
        invalidate();
    }

    public ConfigSnapshot config() {
        return config;
    }

    public FeatureHealth health() {
        return health;
    }

    public void setScrollOffsetPx(float offsetPx) {
        this.scrollOffsetPx = offsetPx;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                || event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            lensCenterX = event.getX();
            lensCenterY = event.getY();
            invalidate();
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void drawCalibratedBackdrop(Canvas c, int w, int h, float d) {
        // 1. AMOLED pure black base (#000000)
        c.drawColor(Color.BLACK);

        int save = c.save();
        c.translate(0f, -scrollOffsetPx);

        // 2. High-contrast calibration grid lines
        int step = Math.max(16, Math.round(24f * d));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 1.2f * d));
        paint.setColor(0xFF2B3548);
        for (int x = 0; x <= w; x += step) {
            c.drawLine(x, -h, x, h * 2, paint);
        }
        for (int y = -h; y <= h * 2; y += step) {
            c.drawLine(0, y, w, y, paint);
        }

        // 3. Pure RGB chromaticity bars (verifies zero grey veil and zero global desaturation)
        paint.setStyle(Paint.Style.FILL);
        float barH = 26f * d;
        float top = h * 0.22f;
        paint.setColor(0xFFFF1744);
        c.drawRect(w * 0.08f, top, w * 0.36f, top + barH, paint);
        paint.setColor(0xFF00E676);
        c.drawRect(w * 0.36f, top, w * 0.64f, top + barH, paint);
        paint.setColor(0xFF2979FF);
        c.drawRect(w * 0.64f, top, w * 0.92f, top + barH, paint);

        // 4. Crisp reference lines & typography behind the lens
        paint.setColor(Color.WHITE);
        c.drawRect(w * 0.12f, h * 0.48f, w * 0.88f, h * 0.48f + 2f * d, paint);
        c.drawText("CALIBRATION GRID  •  PURE RGB  •  AMOLED #000000", w * 0.10f, h * 0.44f, textPaint);
        c.drawText("120 Hz RenderNode + AGSL Refraction Probe", w * 0.10f, h * 0.56f, textPaint);

        c.restoreToCount(save);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float d = getResources().getDisplayMetrics().density;

        // Draw native scene directly onto host canvas
        drawCalibratedBackdrop(canvas, w, h, d);

        // Position movable glass capsule
        float lw = Math.min(w * 0.84f, 340f * d);
        float lh = Math.min(h * 0.22f, 76f * d);
        float cx = lensCenterX < 0f ? w * 0.5f : Math.max(lw * 0.5f, Math.min(w - lw * 0.5f, lensCenterX));
        float cy = lensCenterY < 0f ? h * 0.46f : Math.max(lh * 0.5f, Math.min(h - lh * 0.5f, lensCenterY));
        lensRect.set(cx - lw * 0.5f, cy - lh * 0.5f, cx + lw * 0.5f, cy + lh * 0.5f);
        float radius = lh * 0.5f;

        boolean drewHardwareGlass = false;
        if (canvas.isHardwareAccelerated() && Build.VERSION.SDK_INT >= 33) {
            drewHardwareGlass = drawHardwareLens(canvas, w, h, d, radius);
        }
        if (!drewHardwareGlass) {
            // Safe software/Robolectric fallback
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x33101824);
            canvas.drawRoundRect(lensRect, radius, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f * d);
            paint.setColor(0x88BCE3FF);
            canvas.drawRoundRect(lensRect, radius, radius, paint);
        }

        // Foreground control label drawn AFTER backdrop recording: never reflected inside the lens!
        canvas.drawText("SpotEnhance Lens  •  Drag to inspect refraction",
                lensRect.left + 20f * d, lensRect.centerY() + 5f * d, textPaint);
    }

    private boolean drawHardwareLens(Canvas canvas, int sceneW, int sceneH, float density, float radius) {
        try {
            if (blurNode == null) {
                blurNode = new RenderNode("se_lab_blur");
                clipNode = new RenderNode("se_lab_clip");
                lensShader = new LensShader();
                health.recordAttach("optical_lab");
            }
            int lw = Math.round(lensRect.width());
            int lh = Math.round(lensRect.height());
            int margin = Math.round(GlassMaterial.MARGIN_DP * density);
            int bw = lw + 2 * margin;
            int bh = lh + 2 * margin;

            GlassMaterial mat = GlassMaterial.fromConfig(config, lw, lh, radius, density, true);
            boolean uniformsChanged = lensShader.updateUniforms(
                    margin, margin, lw, lh, new float[]{radius, radius, radius, radius}, mat);
            int fp = config.effectFingerprint();
            if (uniformsChanged || fp != cachedFingerprint) {
                RenderEffect shaderFx = RenderEffect.createRuntimeShaderEffect(
                        lensShader.shader(), LensShader.INPUT_SHADER_NAME);
                RenderEffect combined = mat.blurPx >= 0.5f
                        ? RenderEffect.createChainEffect(
                                shaderFx,
                                RenderEffect.createBlurEffect(mat.blurPx, mat.blurPx, Shader.TileMode.CLAMP))
                        : shaderFx;
                blurNode.setRenderEffect(combined);
                cachedFingerprint = fp;
                health.recordShaderCompilation("optical_lab");
            }

            blurNode.setPosition(0, 0, bw, bh);
            RecordingCanvas rc = blurNode.beginRecording(bw, bh);
            try {
                rc.translate(-(lensRect.left - margin), -(lensRect.top - margin));
                drawCalibratedBackdrop(rc, sceneW, sceneH, density);
                health.recordBackdropRecording("optical_lab");
            } finally {
                blurNode.endRecording();
            }

            int left = Math.round(lensRect.left);
            int top = Math.round(lensRect.top);
            clipNode.setPosition(left, top, left + lw, top + lh);
            Outline outline = new Outline();
            outline.setRoundRect(0, 0, lw, lh, radius);
            clipNode.setOutline(outline);
            clipNode.setClipToOutline(true);
            RecordingCanvas cc = clipNode.beginRecording(lw, lh);
            try {
                cc.translate(-margin, -margin);
                cc.drawRenderNode(blurNode);
            } finally {
                clipNode.endRecording();
            }

            canvas.drawRenderNode(clipNode);
            health.recordDraw("optical_lab");
            return true;
        } catch (Throwable t) {
            health.recordFallback("optical_lab", t.getClass().getSimpleName());
            return false;
        }
    }
}
