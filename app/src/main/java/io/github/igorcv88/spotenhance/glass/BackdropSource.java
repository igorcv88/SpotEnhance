package io.github.igorcv88.spotenhance.glass;

import android.annotation.TargetApi;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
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

    public boolean recordRegion(Rect captureWindowRect, List<View> backdropViews, long estimatedBytes) {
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
                if (backdropViews != null) {
                    for (int i = 0, n = backdropViews.size(); i < n; i++) {
                        View v = backdropViews.get(i);
                        if (v == null || v.getVisibility() != View.VISIBLE) continue;
                        Rect vr = ViewTreeAdapter.computeWindowRect(v);
                        if (vr.isEmpty() || !Rect.intersects(vr, captureWindowRect)) continue;
                        int save = canvas.save();
                        canvas.translate(vr.left - captureWindowRect.left, vr.top - captureWindowRect.top);
                        v.draw(canvas);
                        canvas.restoreToCount(save);
                    }
                }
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
