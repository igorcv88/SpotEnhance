package io.github.igorcv88.spotenhance.glass;

import android.annotation.TargetApi;
import android.graphics.Rect;
import android.graphics.RenderNode;

/**
 * Immutable snapshot metadata for a recorded local GPU {@link RenderNode} backdrop generation.
 */
public final class SceneFrame {
    public final long generation;
    public final long vsyncFrameNs;
    public final Rect captureWindowRect;
    public final long estimatedGpuBytes;
    private final RenderNode renderNode;

    @TargetApi(33)
    public SceneFrame(
            long generation,
            long vsyncFrameNs,
            Rect captureWindowRect,
            long estimatedGpuBytes,
            RenderNode renderNode) {
        this.generation = generation;
        this.vsyncFrameNs = vsyncFrameNs;
        this.captureWindowRect = new Rect(captureWindowRect);
        this.estimatedGpuBytes = Math.max(0L, estimatedGpuBytes);
        this.renderNode = renderNode;
    }

    @TargetApi(33)
    public RenderNode renderNode() {
        return renderNode;
    }
}
