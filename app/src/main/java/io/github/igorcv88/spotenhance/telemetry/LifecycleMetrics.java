package io.github.igorcv88.spotenhance.telemetry;

/** Startup and lifecycle duration metrics in microseconds, zero sensitive payloads. */
public final class LifecycleMetrics {
    private volatile long loadPackageNs;
    private volatile long attachNs;

    public void recordLoadPackageNs(long ns) {
        this.loadPackageNs = Math.max(0L, ns);
    }

    public void recordAttachNs(long ns) {
        this.attachNs = Math.max(0L, ns);
    }

    public long loadPackageUs() {
        return loadPackageNs / 1_000L;
    }

    public long attachUs() {
        return attachNs / 1_000L;
    }
}
