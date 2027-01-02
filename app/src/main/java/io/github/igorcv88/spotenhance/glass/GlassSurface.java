package io.github.igorcv88.spotenhance.glass;

import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;

import java.lang.ref.WeakReference;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;

/**
 * Per-surface {@link Drawable} encapsulating an isolated {@link GlassRenderer.LensState}.
 *
 * <p>Simultaneous surfaces (e.g. {@code navbar} and {@code miniplayer}) share the window's
 * {@link BackdropCoordinator} frame when adjacent, while keeping 100% separate {@link LensShader}
 * uniforms, corner geometry, and {@code RenderNode} instances.</p>
 */
@TargetApi(33)
public final class GlassSurface extends Drawable {

    private static final int PILL_MS = 280;
    private static final float PILL_INSET_DP = 4f;

    private final String surfaceName;
    private final BackdropCoordinator coordinator;
    private final GlassRenderer renderer;
    private final GlassRenderer.LensState lensState;

    private WeakReference<View> hostViewRef = new WeakReference<>(null);
    private ConfigSnapshot config = ConfigSnapshot.bootstrapDefault();
    private float density = 3.0f;
    private float cornerRadiusPx = 0f;
    private final float[] cornerRadii = new float[4];
    private boolean darkTheme = true;
    private boolean localDirty = true;
    private int surfaceAlpha = 255;
    private boolean configured;
    private boolean failed;
    private HeaderBlur headerBlur;
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float pillLeft;
    private float pillRight;
    private ValueAnimator pillMove;

    public GlassSurface(String surfaceName, BackdropCoordinator coordinator, GlassRenderer renderer) {
        this.surfaceName = surfaceName == null ? "surface" : surfaceName;
        this.coordinator = coordinator;
        this.renderer = renderer;
        this.lensState = renderer.createLensState();
    }

    /** Distinct per-surface token proving zero shared mutable shader state across lenses. */
    public Object lensInstanceId() {
        return lensState.instanceId;
    }

    public String surfaceName() {
        return surfaceName;
    }

    public void attachHostView(View hostView) {
        this.hostViewRef = new WeakReference<>(hostView);
        this.localDirty = true;
    }

    public void updateConfig(ConfigSnapshot snapshot, float density, float cornerRadiusPx, boolean darkTheme) {
        float nextDensity = Math.max(1f, density);
        float nextRadius = Math.max(0f, cornerRadiusPx);
        if (configured && (snapshot == null || snapshot.equals(this.config))
                && nextDensity == this.density && nextRadius == this.cornerRadiusPx
                && darkTheme == this.darkTheme) {
            return;
        }
        configured = true;
        if (snapshot != null) {
            this.config = snapshot;
        }
        this.density = nextDensity;
        this.cornerRadiusPx = nextRadius;
        this.cornerRadii[0] = this.cornerRadiusPx;
        this.cornerRadii[1] = this.cornerRadiusPx;
        this.cornerRadii[2] = this.cornerRadiusPx;
        this.cornerRadii[3] = this.cornerRadiusPx;
        this.darkTheme = darkTheme;
        this.localDirty = true;
        invalidateSelf();
    }

    public float cornerRadiusPx() {
        return cornerRadiusPx;
    }

    public void markBackdropDirty() {
        this.localDirty = true;
        if (coordinator != null) {
            coordinator.markDirty();
        }
        invalidateSelf();
    }

    /** Shows a lighter pill from {@code left} to {@code right}; equal values hide it. */
    public void setPill(float left, float right, boolean animate) {
        if (pillMove != null) pillMove.cancel();
        pillMove = null;
        float fromLeft = pillLeft;
        float fromRight = pillRight;
        if (!animate || fromLeft == fromRight || left == right) {
            pillLeft = left;
            pillRight = right;
            invalidateSelf();
            return;
        }
        pillMove = ValueAnimator.ofFloat(0, 1);
        pillMove.setDuration(PILL_MS);
        pillMove.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
        pillMove.addUpdateListener(frame -> {
            float part = (float) frame.getAnimatedValue();
            pillLeft = fromLeft + (left - fromLeft) * part;
            pillRight = fromRight + (right - fromRight) * part;
            invalidateSelf();
        });
        pillMove.start();
    }

    private void drawPill(Canvas canvas, Rect bounds) {
        if (pillRight <= pillLeft) return;
        float inset = PILL_INSET_DP * density;
        float top = bounds.top + inset;
        float bottom = bounds.bottom - inset;
        float radius = (bottom - top) / 2;
        pillPaint.setStyle(Paint.Style.FILL);
        pillPaint.setColor(0x26FFFFFF);
        canvas.drawRoundRect(pillLeft, top, pillRight, bottom, radius, radius, pillPaint);
        pillPaint.setStyle(Paint.Style.STROKE);
        pillPaint.setStrokeWidth(density);
        pillPaint.setColor(0x2EFFFFFF);
        float half = density / 2;
        canvas.drawRoundRect(pillLeft + half, top + half, pillRight - half, bottom - half,
                radius - half, radius - half, pillPaint);
    }

    @Override
    public void draw(Canvas canvas) {
        if (surfaceAlpha <= 0) return;
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        try {
            compose(canvas, bounds);
            drawPill(canvas, bounds);
        } catch (Throwable failure) {
            // Never let an optical failure reach the host's draw traversal.
            if (!failed) {
                failed = true;
                ModuleLog.error("Lens draw failed for " + surfaceName + "; using flat wash", failure);
            }
        }
    }

    private void compose(Canvas canvas, Rect bounds) {
        GlassMaterial material = GlassMaterial.fromConfig(
                config, bounds.width(), bounds.height(), cornerRadiusPx, density, darkTheme);

        View host = hostViewRef.get();
        long vsyncNs = host != null && host.getDrawingTime() > 0L
                ? host.getDrawingTime() * 1_000_000L
                : System.nanoTime();

        Rect windowRect = host != null ? ViewTreeAdapter.computeWindowRect(host) : new Rect(bounds);
        SceneFrame frame = null;
        if (!failed && canvas.isHardwareAccelerated() && coordinator != null && host != null
                && !windowRect.isEmpty()
                && coordinator.tryReserveLens(host,
                        GlassRenderer.lensBytes(material, bounds.width(), bounds.height()))) {
            int marginPx = Math.round(GlassMaterial.MARGIN_DP * density);
            boolean dirty = localDirty;
            localDirty = false;
            frame = coordinator.acquireSharedChromeFrame(windowRect, marginPx, vsyncNs, dirty);
            if (frame == null) coordinator.releaseLens(host);
        }

        if ("header".equals(surfaceName) && cornerRadiusPx == 0f) {
            if (headerBlur == null) headerBlur = new HeaderBlur();
            headerBlur.draw(canvas, bounds, windowRect, frame, density);
            return;
        }
        renderer.render(surfaceName, canvas, bounds, windowRect, frame, material, cornerRadii, lensState, vsyncNs);
    }

    @Override
    public void setAlpha(int alpha) {
        this.surfaceAlpha = Math.max(0, Math.min(255, alpha));
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return surfaceAlpha;
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        // Chromaticity is controlled strictly by AGSL uniforms, never by legacy ColorFilter hooks.
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    public void release() {
        if (pillMove != null) pillMove.cancel();
        if (headerBlur != null) headerBlur.release();
        lensState.release();
    }
}
