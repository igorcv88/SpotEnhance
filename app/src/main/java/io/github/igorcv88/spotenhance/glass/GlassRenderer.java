package io.github.igorcv88.spotenhance.glass;

import android.annotation.TargetApi;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;

import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.telemetry.FrameMetrics;

/**
 * Stateless GPU composition helper that renders a {@link SceneFrame} through a per-surface
 * pre-blur {@link RenderNode} and single-pass AGSL {@link LensShader} {@link RenderNode}.
 *
 * <p>Rebuilds {@link RenderEffect} instances strictly on parameter changes (zero shader compilation
 * during steady scroll) and provides a deterministic translucent software fallback when drawn onto
 * a non-hardware-accelerated {@link Canvas} (such as Robolectric unit tests).</p>
 */
@TargetApi(33)
public final class GlassRenderer {

    public static final class LensState {
        final Object instanceId = new Object();
        final LensShader lensShader = new LensShader();
        final RenderNode blurNode = new RenderNode("se_lens_blur");
        final RenderNode clipNode = new RenderNode("se_lens_optical");
        final Paint fallbackFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint fallbackRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF scratchRect = new RectF();
        float lastBlurPx = -1f;
        boolean hasCompiledEffect;

        LensState() {
            fallbackFill.setStyle(Paint.Style.FILL);
            fallbackRim.setStyle(Paint.Style.STROKE);
        }

        void release() {
            lastBlurPx = -1f;
            try {
                blurNode.discardDisplayList();
                clipNode.discardDisplayList();
            } catch (Throwable ignored) {
            }
        }
    }

    private final FeatureHealth health;
    private final FrameMetrics frameMetrics;

    public GlassRenderer(FeatureHealth health) {
        this(health, null);
    }

    public GlassRenderer(FeatureHealth health, FrameMetrics frameMetrics) {
        this.health = health == null ? new FeatureHealth() : health;
        this.frameMetrics = frameMetrics;
    }

    /** Offscreen bytes of the blur and optical layers of a {@code w}×{@code h} lens. */
    public static long lensBytes(GlassMaterial material, int w, int h) {
        int margin = material.lensMarginPx();
        return 2L * BackdropCoordinator.estimateGpuBytes(w + margin * 2, h + margin * 2);
    }

    public LensState createLensState() {
        return new LensState();
    }

    public void render(
            String surfaceName,
            Canvas targetCanvas,
            Rect localBounds,
            Rect lensWindowRect,
            SceneFrame sceneFrame,
            GlassMaterial material,
            float[] cornerRadii,
            LensState state,
            long vsyncFrameNs) {
        if (targetCanvas == null || localBounds == null || localBounds.isEmpty() || material == null || state == null) {
            return;
        }
        long token = frameMetrics == null ? 0L : frameMetrics.begin(FrameMetrics.SLOT_GLASS_DRAW);
        try {
            int w = localBounds.width();
            int h = localBounds.height();
            float r0 = cornerRadii != null && cornerRadii.length > 0 ? cornerRadii[0] : 0f;

            if (targetCanvas.isHardwareAccelerated()
                    && sceneFrame != null
                    && sceneFrame.renderNode() != null
                    && sceneFrame.renderNode().hasDisplayList()
                    && lensWindowRect != null) {
                renderHardware(surfaceName, targetCanvas, localBounds, lensWindowRect,
                        sceneFrame, material, cornerRadii, state, w, h);
            } else {
                renderSoftwareFallback(targetCanvas, localBounds, material, r0, state);
            }
            health.recordDraw(surfaceName);
        } finally {
            if (frameMetrics != null) {
                frameMetrics.end(FrameMetrics.SLOT_GLASS_DRAW, token, vsyncFrameNs);
            }
        }
    }

    private void renderHardware(
            String surfaceName,
            Canvas targetCanvas,
            Rect localBounds,
            Rect lensWindowRect,
            SceneFrame sceneFrame,
            GlassMaterial material,
            float[] radii,
            LensState state,
            int w,
            int h) {
        int marginPx = material.lensMarginPx();
        int bw = w + marginPx * 2;
        int bh = h + marginPx * 2;

        if (Math.abs(material.blurPx - state.lastBlurPx) > 0.2f) {
            state.lastBlurPx = material.blurPx;
            if (material.blurPx >= 0.6f) {
                state.blurNode.setRenderEffect(RenderEffect.createBlurEffect(
                        material.blurPx, material.blurPx, Shader.TileMode.CLAMP));
            } else {
                state.blurNode.setRenderEffect(null);
            }
        }

        state.blurNode.setPosition(0, 0, bw, bh);
        RecordingCanvas blurCanvas = state.blurNode.beginRecording(bw, bh);
        try {
            float dx = (sceneFrame.captureWindowRect.left - lensWindowRect.left) + marginPx;
            float dy = (sceneFrame.captureWindowRect.top - lensWindowRect.top) + marginPx;
            blurCanvas.translate(dx, dy);
            blurCanvas.drawRenderNode(sceneFrame.renderNode());
        } finally {
            state.blurNode.endRecording();
        }

        boolean uniformsChanged = state.lensShader.updateUniforms(
                marginPx, marginPx, w, h, radii, material);
        if (uniformsChanged || !state.hasCompiledEffect) {
            state.clipNode.setRenderEffect(RenderEffect.createRuntimeShaderEffect(
                    state.lensShader.shader(), LensShader.INPUT_SHADER_NAME));
            if (!state.hasCompiledEffect || uniformsChanged) {
                health.recordShaderCompilation(surfaceName);
                state.hasCompiledEffect = true;
            }
        }

        state.clipNode.setPosition(0, 0, bw, bh);
        RecordingCanvas opticalCanvas = state.clipNode.beginRecording(bw, bh);
        try {
            opticalCanvas.drawRenderNode(state.blurNode);
        } finally {
            state.clipNode.endRecording();
        }

        int save = targetCanvas.save();
        targetCanvas.translate(localBounds.left - marginPx, localBounds.top - marginPx);
        targetCanvas.drawRenderNode(state.clipNode);
        targetCanvas.restoreToCount(save);
    }

    private static void renderSoftwareFallback(
            Canvas canvas,
            Rect bounds,
            GlassMaterial material,
            float radiusPx,
            LensState state) {
        state.scratchRect.set(bounds);
        int washAlpha = Math.max(18, Math.min(210, Math.round(material.washAlpha * 255f)));
        int fill = Color.argb(
                washAlpha,
                Color.red(material.washColor),
                Color.green(material.washColor),
                Color.blue(material.washColor));
        state.fallbackFill.setColor(fill);
        canvas.drawRoundRect(state.scratchRect, radiusPx, radiusPx, state.fallbackFill);

        int rimAlpha = Math.max(20, Math.min(110, Math.round(material.highlightGain * 180f)));
        state.fallbackRim.setStrokeWidth(material.strokePx);
        state.fallbackRim.setColor(Color.argb(rimAlpha, 245, 250, 255));
        float inset = material.strokePx * 0.5f;
        state.scratchRect.inset(inset, inset);
        canvas.drawRoundRect(state.scratchRect, Math.max(0f, radiusPx - inset), Math.max(0f, radiusPx - inset), state.fallbackRim);
    }
}
