package io.github.igorcv88.spotenhance.glass;

import android.annotation.TargetApi;
import android.graphics.Rect;
import android.view.View;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;
import io.github.igorcv88.spotenhance.telemetry.FrameMetrics;

/**
 * Per-window backdrop coordinator sharing a single local {@link BackdropSource} across adjacent
 * bottom-chrome surfaces ({@code navbar} + {@code miniplayer}).
 *
 * <p>Enforces two key 120 Hz performance invariants:
 * <ol>
 *   <li><b>At most one recording per vsync frame</b> for the shared chrome union region.</li>
 *   <li><b>Zero re-recordings during steady idle</b> when content is clean and geometry is unchanged.</li>
 *   <li><b>Hard 16 MiB GPU offscreen budget</b> ({@link #MAX_GPU_BUDGET_BYTES}).</li>
 * </ol></p>
 */
@TargetApi(33)
public final class BackdropCoordinator {
    public static final long MAX_GPU_BUDGET_BYTES = 16L * 1024L * 1024L;
    private static final long BYTES_PER_PIXEL_RGBA = 4L;

    private final View windowRoot;
    private final FeatureHealth health;
    private final FrameMetrics frameMetrics;
    private final Map<View, String> activeHosts = new WeakHashMap<>();
    private final Map<View, Long> lensBytes = new WeakHashMap<>();
    private final BackdropSource sharedChromeSource = new BackdropSource();

    private SceneFrame currentFrame;
    private long generation;
    private long recordingCount;
    private long lastRecordedVsyncNs = Long.MIN_VALUE;
    private int lastGeometryHash;
    private boolean dirtyFlag = true;

    public BackdropCoordinator(View windowRoot, FeatureHealth health) {
        this(windowRoot, health, null);
    }

    public BackdropCoordinator(View windowRoot, FeatureHealth health, FrameMetrics frameMetrics) {
        this.windowRoot = windowRoot;
        this.health = health == null ? new FeatureHealth() : health;
        this.frameMetrics = frameMetrics;
    }

    public static long estimateGpuBytes(int widthPx, int heightPx) {
        if (widthPx <= 0 || heightPx <= 0) return 0L;
        return (long) widthPx * (long) heightPx * BYTES_PER_PIXEL_RGBA;
    }

    public static boolean withinGpuBudget(int widthPx, int heightPx, long alreadyAllocatedBytes) {
        if (widthPx <= 0 || heightPx <= 0 || alreadyAllocatedBytes < 0L) {
            return false;
        }
        long requested = estimateGpuBytes(widthPx, heightPx);
        return requested > 0L && (alreadyAllocatedBytes + requested) <= MAX_GPU_BUDGET_BYTES;
    }

    public synchronized void registerGlassHost(String surfaceName, View hostView) {
        if (hostView == null) return;
        activeHosts.put(hostView, surfaceName == null ? "chrome" : surfaceName);
        dirtyFlag = true;
    }

    public synchronized void unregisterGlassHost(View hostView) {
        if (hostView == null) return;
        lensBytes.remove(hostView);
        if (activeHosts.remove(hostView) != null) {
            dirtyFlag = true;
        }
        if (activeHosts.isEmpty()) {
            release();
        }
    }

    public synchronized Set<View> registeredHostViews() {
        return Collections.unmodifiableSet(new HashSet<>(activeHosts.keySet()));
    }

    public synchronized void markDirty() {
        dirtyFlag = true;
    }

    public synchronized long recordingCount() {
        return recordingCount;
    }

    public View windowRoot() {
        return windowRoot;
    }

    /**
     * Returns a coherent {@link SceneFrame} covering {@code requestedWindowBounds} expanded by
     * {@code marginPx} (and unioned across active adjacent chrome hosts in the same window).
     */
    public synchronized SceneFrame acquireSharedChromeFrame(
            Rect requestedWindowBounds,
            int marginPx,
            long vsyncFrameNs,
            boolean callerDirty) {
        if (windowRoot == null || requestedWindowBounds == null || requestedWindowBounds.isEmpty()) {
            return null;
        }
        Rect rootBounds = ViewTreeAdapter.computeWindowRect(windowRoot);
        if (rootBounds.isEmpty()) {
            return null;
        }
        Rect union = computeSharedCaptureRectLocked(requestedWindowBounds, Math.max(0, marginPx), rootBounds);
        if (union.isEmpty()) {
            return null;
        }
        if (!withinGpuBudget(union.width(), union.height(), lensTotalLocked(null))) {
            health.recordFallback("backdrop", "gpu_budget_exceeded");
            return null;
        }

        int geoHash = Objects.hash(union.left, union.top, union.right, union.bottom, activeHosts.size());
        boolean needsRecord = currentFrame == null
                || geoHash != lastGeometryHash
                || ((callerDirty || dirtyFlag) && vsyncFrameNs != lastRecordedVsyncNs);

        if (!needsRecord) {
            return currentFrame;
        }

        long token = frameMetrics == null ? 0L : frameMetrics.begin(FrameMetrics.SLOT_BACKDROP_RECORD);
        try {
            Set<View> excluded = new HashSet<>(activeHosts.keySet());
            List<ViewTreeAdapter.Layer> sampleable =
                    ViewTreeAdapter.collectBackdropLayers(windowRoot, union, excluded);
            long bytes = estimateGpuBytes(union.width(), union.height());
            if (!sharedChromeSource.recordRegion(union, sampleable, bytes)) {
                health.recordFallback("backdrop", "record_failed");
                return currentFrame;
            }
            generation++;
            recordingCount++;
            lastRecordedVsyncNs = vsyncFrameNs;
            lastGeometryHash = geoHash;
            dirtyFlag = false;
            health.recordBackdropRecording("backdrop");
            currentFrame = new SceneFrame(generation, vsyncFrameNs, union, bytes, sharedChromeSource.renderNode());
            return currentFrame;
        } finally {
            if (frameMetrics != null) {
                frameMetrics.end(FrameMetrics.SLOT_BACKDROP_RECORD, token, vsyncFrameNs);
            }
        }
    }

    private Rect computeSharedCaptureRectLocked(Rect requested, int marginPx, Rect rootBounds) {
        Rect union = new Rect(requested);
        for (View host : activeHosts.keySet()) {
            if (host == null || host.getVisibility() != View.VISIBLE) continue;
            Rect hr = ViewTreeAdapter.computeWindowRect(host);
            if (!hr.isEmpty()) {
                union.union(hr);
            }
        }
        union.inset(-marginPx, -marginPx);
        if (!union.intersect(rootBounds)) {
            return new Rect();
        }
        return union;
    }

    /**
     * Claims offscreen bytes for one host's lens layers. Returns {@code false}, claiming nothing,
     * when the shared capture plus all lenses would exceed {@link #MAX_GPU_BUDGET_BYTES}.
     */
    public synchronized boolean tryReserveLens(View host, long bytes) {
        if (host == null || bytes <= 0L) return false;
        long capture = currentFrame == null ? 0L : currentFrame.estimatedGpuBytes;
        if (capture + lensTotalLocked(host) + bytes > MAX_GPU_BUDGET_BYTES) {
            lensBytes.remove(host);
            return false;
        }
        lensBytes.put(host, bytes);
        return true;
    }

    public synchronized long reservedBytes() {
        return (currentFrame == null ? 0L : currentFrame.estimatedGpuBytes) + lensTotalLocked(null);
    }

    private long lensTotalLocked(View except) {
        long total = 0L;
        for (Map.Entry<View, Long> e : lensBytes.entrySet()) {
            if (e.getKey() != except) total += e.getValue();
        }
        return total;
    }

    public synchronized void release() {
        lensBytes.clear();
        currentFrame = null;
        lastRecordedVsyncNs = Long.MIN_VALUE;
        lastGeometryHash = 0;
        dirtyFlag = true;
        sharedChromeSource.release();
    }
}
