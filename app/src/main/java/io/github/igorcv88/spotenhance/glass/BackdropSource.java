package io.github.igorcv88.spotenhance.glass;

import android.annotation.TargetApi;
import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.view.View;

import java.util.List;

import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;

/**
 * Local GPU {@link RenderNode} backdrop recorder for a bounded window region.
 *
 * <p>Records exclusively sampleable background views collected by {@link ViewTreeAdapter} without
 * mutating view visibility, allocating bitmaps, or invoking {@code PixelCopy}.</p>
 */
@TargetApi(33)
public final class BackdropSource {
    private final RenderNode node = new RenderNode("se_backdrop_region");
    private boolean recording;
    private long allocatedBytes;

    public boolean recordRegion(
            Rect captureWindowRect, List<ViewTreeAdapter.Layer> layers, long estimatedBytes) {
        if (recording || captureWindowRect == null || captureWindowRect.isEmpty()) {
            return false;
        }
        int w = captureWindowRect.width();
        int h = captureWindowRect.height();
        if (w <= 0 || h <= 0) {
            return false;
        }
        recording = true;
        try {
            node.setPosition(0, 0, w, h);
            RecordingCanvas canvas = node.beginRecording(w, h);
            try {
                canvas.clipRect(0, 0, w, h);
                paintRegion(canvas, captureWindowRect, layers);
            } finally {
                node.endRecording();
            }
            allocatedBytes = Math.max(0L, estimatedBytes);
            return true;
        } catch (Throwable ignored) {
            release();
            return false;
        } finally {
            recording = false;
        }
    }

    /** Paints {@code layers} into {@code canvas}, whose origin is the capture rect's top-left. */
    public static void paintRegion(
            Canvas canvas, Rect captureWindowRect, List<ViewTreeAdapter.Layer> layers) {
        if (layers == null) return;
        for (int i = 0, n = layers.size(); i < n; i++) {
            View v = layers.get(i).view();
            if (v == null || v.getVisibility() != View.VISIBLE) continue;
            Rect vr = ViewTreeAdapter.computeWindowRect(v);
            if (vr.isEmpty() || !Rect.intersects(vr, captureWindowRect)) continue;
            int save = canvas.save();
            canvas.translate(vr.left - captureWindowRect.left, vr.top - captureWindowRect.top);
            canvas.clipRect(0, 0, vr.width(), vr.height());
            if (layers.get(i).backgroundOnly()) {
                Drawable background = v.getBackground();
                if (background != null) {
                    if (background.getBounds().isEmpty()) {
                        background.setBounds(0, 0, v.getWidth(), v.getHeight());
                    }
                    background.draw(canvas);
                }
            } else {
                // View.draw leaves the view's own scroll to its parent.
                canvas.translate(-v.getScrollX(), -v.getScrollY());
                v.draw(canvas);
            }
            canvas.restoreToCount(save);
        }
    }

    public RenderNode renderNode() {
        return node;
    }

    public long allocatedBytes() {
        return allocatedBytes;
    }

    public void release() {
        allocatedBytes = 0L;
        try {
            node.discardDisplayList();
        } catch (Throwable ignored) {
        }
    }
}
