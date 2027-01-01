package io.github.igorcv88.spotenhance.bootstrap;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-surface health counters for local diagnostics.
 *
 * <p>Stores exclusively numerical counters and short sanitized reason codes (exception simple names
 * or enum codes); never stores track titles, artist names, URIs, tokens, or account identifiers.</p>
 */
public final class FeatureHealth {

    public static final class SurfaceHealth {
        public final String surface;
        public final long attached;
        public final long drawn;
        public final long recordings;
        public final long shaderCompilations;
        public final long fallbacks;
        public final String lastFallbackReason;

        SurfaceHealth(
                String surface,
                long attached,
                long drawn,
                long recordings,
                long shaderCompilations,
                long fallbacks,
                String lastFallbackReason) {
            this.surface = surface;
            this.attached = attached;
            this.drawn = drawn;
            this.recordings = recordings;
            this.shaderCompilations = shaderCompilations;
            this.fallbacks = fallbacks;
            this.lastFallbackReason = lastFallbackReason == null ? "none" : lastFallbackReason;
        }
    }

    private static final class MutableCounters {
        long attached;
        long drawn;
        long recordings;
        long shaderCompilations;
        long fallbacks;
        String lastReason = "none";
    }

    private final Map<String, MutableCounters> map = new LinkedHashMap<>();

    private MutableCounters getOrCreateLocked(String surface) {
        String key = surface == null || surface.isEmpty() ? "unknown" : surface;
        MutableCounters c = map.get(key);
        if (c == null) {
            c = new MutableCounters();
            map.put(key, c);
        }
        return c;
    }

    public synchronized void recordAttach(String surface) {
        getOrCreateLocked(surface).attached++;
    }

    public synchronized void recordDraw(String surface) {
        getOrCreateLocked(surface).drawn++;
    }

    public synchronized void recordBackdropRecording(String surface) {
        getOrCreateLocked(surface).recordings++;
    }

    public synchronized void recordShaderCompilation(String surface) {
        getOrCreateLocked(surface).shaderCompilations++;
    }

    public synchronized void recordFallback(String surface, String shortReasonCode) {
        MutableCounters c = getOrCreateLocked(surface);
        c.fallbacks++;
        c.lastReason = sanitizeCode(shortReasonCode);
    }

    public synchronized SurfaceHealth snapshot(String surface) {
        MutableCounters c = map.get(surface);
        if (c == null) {
            return new SurfaceHealth(surface, 0L, 0L, 0L, 0L, 0L, "none");
        }
        return new SurfaceHealth(surface, c.attached, c.drawn, c.recordings,
                c.shaderCompilations, c.fallbacks, c.lastReason);
    }

    public synchronized Map<String, SurfaceHealth> snapshotAll() {
        Map<String, SurfaceHealth> copy = new LinkedHashMap<>();
        for (Map.Entry<String, MutableCounters> e : map.entrySet()) {
            MutableCounters c = e.getValue();
            copy.put(e.getKey(), new SurfaceHealth(
                    e.getKey(), c.attached, c.drawn, c.recordings,
                    c.shaderCompilations, c.fallbacks, c.lastReason));
        }
        return Collections.unmodifiableMap(copy);
    }

    private static String sanitizeCode(String raw) {
        if (raw == null || raw.isEmpty()) return "unknown";
        StringBuilder sb = new StringBuilder(Math.min(48, raw.length()));
        for (int i = 0; i < raw.length() && sb.length() < 48; i++) {
            char ch = raw.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9') || ch == '_' || ch == '-') {
                sb.append(ch);
            }
        }
        return sb.length() == 0 ? "sanitized" : sb.toString();
    }
}
