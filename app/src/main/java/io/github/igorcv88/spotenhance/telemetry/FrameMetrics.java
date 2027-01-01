package io.github.igorcv88.spotenhance.telemetry;

import android.annotation.SuppressLint;
import android.os.Looper;
import android.os.Trace;

import java.util.Arrays;

/**
 * Local frame timing and Perfetto trace sections ({@code SE:<slot>}) with outermost-interval
 * main-thread accounting adapted from OneUILiquidGlass {@code FrameAccount} (MIT).
 */
public final class FrameMetrics {
    public static final int SLOT_PREDRAW = 0;
    public static final int SLOT_BACKDROP_RECORD = 1;
    public static final int SLOT_GLASS_DRAW = 2;
    public static final int SLOT_TRANSITION = 3;
    public static final int SLOT_COUNT = 4;

    private static final String[] SLOT_NAMES = {
            "predraw", "backdropRecord", "glassDraw", "transition"
    };
    private static final String[] TRACE_SECTIONS = {
            "SE:predraw", "SE:backdropRecord", "SE:glassDraw", "SE:transition"
    };
    private static final int RING_CAPACITY = 512;

    private static volatile boolean diagnosticsEnabled;

    public static void setDiagnosticsEnabled(boolean enabled) {
        diagnosticsEnabled = enabled;
    }

    public static boolean isDiagnosticsEnabled() {
        return diagnosticsEnabled;
    }

    /** Outermost-interval main-thread time accumulator per Choreographer vsync frame. */
    public static final class FrameAccount {
        private int depth;
        private long frameKey = Long.MIN_VALUE;
        private long frameNs;
        private long outsideNs;

        public void enter() {
            depth++;
        }

        public long exit(long elapsedNs, long vsyncFrameNs) {
            if (depth > 0) depth--;
            if (depth > 0) return -1L;
            if (vsyncFrameNs == Long.MIN_VALUE) {
                outsideNs += elapsedNs;
                return -1L;
            }
            long finished = -1L;
            if (vsyncFrameNs != frameKey) {
                if (frameKey != Long.MIN_VALUE) {
                    finished = frameNs;
                }
                frameKey = vsyncFrameNs;
                frameNs = 0L;
            }
            frameNs += elapsedNs;
            return finished;
        }

        public long takeOutsideNs() {
            long v = outsideNs;
            outsideNs = 0L;
            return v;
        }

        public int depth() {
            return depth;
        }
    }

    public static final class Percentiles {
        public final int count;
        public final long p50Us;
        public final long p90Us;
        public final long p95Us;
        public final long p99Us;
        public final long maxUs;

        Percentiles(int count, long p50Us, long p90Us, long p95Us, long p99Us, long maxUs) {
            this.count = count;
            this.p50Us = p50Us;
            this.p90Us = p90Us;
            this.p95Us = p95Us;
            this.p99Us = p99Us;
            this.maxUs = maxUs;
        }
    }

    private static final class RingHistogram {
        private final long[] samplesNs = new long[RING_CAPACITY];
        private int size;
        private int cursor;

        void add(long ns) {
            samplesNs[cursor] = Math.max(0L, ns);
            cursor = (cursor + 1) % RING_CAPACITY;
            if (size < RING_CAPACITY) size++;
        }

        Percentiles snapshot() {
            if (size == 0) return new Percentiles(0, 0L, 0L, 0L, 0L, 0L);
            long[] copy = Arrays.copyOf(samplesNs, size);
            Arrays.sort(copy);
            return new Percentiles(
                    size,
                    percentileUs(copy, 50),
                    percentileUs(copy, 90),
                    percentileUs(copy, 95),
                    percentileUs(copy, 99),
                    copy[copy.length - 1] / 1_000L);
        }

        private static long percentileUs(long[] sortedNs, int pct) {
            int idx = Math.min(sortedNs.length - 1,
                    Math.max(0, (int) Math.ceil((pct / 100.0) * sortedNs.length) - 1));
            return sortedNs[idx] / 1_000L;
        }
    }

    private final RingHistogram[] slots = new RingHistogram[SLOT_COUNT];
    private final RingHistogram frames = new RingHistogram();
    private final FrameAccount account = new FrameAccount();

    public FrameMetrics() {
        for (int i = 0; i < SLOT_COUNT; i++) {
            slots[i] = new RingHistogram();
        }
    }

    @SuppressLint("UnclosedTrace")
    public long begin(int slot) {
        if (!diagnosticsEnabled || slot < 0 || slot >= SLOT_COUNT) return 0L;
        if (isMainThread()) {
            synchronized (this) {
                account.enter();
            }
        }
        long now = System.nanoTime();
        if (Trace.isEnabled()) {
            Trace.beginSection(TRACE_SECTIONS[slot]);
            return -now;
        }
        return now;
    }

    public void end(int slot, long token, long vsyncFrameNs) {
        if (token == 0L || slot < 0 || slot >= SLOT_COUNT) return;
        long started = token;
        if (token < 0L) {
            Trace.endSection();
            started = -token;
        }
        long elapsed = System.nanoTime() - started;
        boolean main = isMainThread();
        synchronized (this) {
            slots[slot].add(elapsed);
            if (main) {
                long finishedFrame = account.exit(elapsed, vsyncFrameNs);
                if (finishedFrame >= 0L) {
                    frames.add(finishedFrame);
                }
            }
        }
    }

    public synchronized void recordSampleNs(int slot, long elapsedNs) {
        if (slot >= 0 && slot < SLOT_COUNT) {
            slots[slot].add(elapsedNs);
        }
    }

    public synchronized Percentiles snapshotSlot(int slot) {
        if (slot < 0 || slot >= SLOT_COUNT) return new Percentiles(0, 0L, 0L, 0L, 0L, 0L);
        return slots[slot].snapshot();
    }

    public synchronized Percentiles snapshotFrames() {
        return frames.snapshot();
    }

    public static String slotName(int slot) {
        return slot >= 0 && slot < SLOT_COUNT ? SLOT_NAMES[slot] : "unknown";
    }

    private static boolean isMainThread() {
        try {
            Looper main = Looper.getMainLooper();
            return main != null && Looper.myLooper() == main;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
