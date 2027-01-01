package io.github.igorcv88.spotenhance.telemetry;

import android.os.Build;

import org.json.JSONObject;

import java.util.Map;
import java.util.regex.Pattern;

import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.compat.ApkIdentity;
import io.github.igorcv88.spotenhance.compat.TargetResolver;

/**
 * Local diagnostic report builder with mandatory redaction of playback URIs, HTTP URLs,
 * bearer tokens, and filesystem paths.
 */
public final class CompatibilityReport {
    private static final Pattern SPOTIFY_URI = Pattern.compile("(?i)spotify:[a-z0-9_.-]+(?::[^\\s\"']+)+");
    private static final Pattern HTTP_URL = Pattern.compile("(?i)https?://\\S+");
    private static final Pattern BEARER_TOKEN = Pattern.compile("(?i)bearer\\s+[a-z0-9._~+/-]+=*");
    private static final Pattern UNIX_PATH = Pattern.compile("(?:/storage|/sdcard|/data|/mnt)/[^\\s\"']+");

    private CompatibilityReport() {}

    public static String redact(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String out = SPOTIFY_URI.matcher(raw).replaceAll("spotify:<redacted>");
        out = BEARER_TOKEN.matcher(out).replaceAll("Bearer <redacted>");
        out = HTTP_URL.matcher(out).replaceAll("https://<redacted>");
        out = UNIX_PATH.matcher(out).replaceAll("/<redacted_path>");
        return out;
    }

    public static String buildJson(
            ApkIdentity identity,
            TargetResolver.Result resolution,
            FeatureHealth health,
            FrameMetrics frameMetrics) {
        try {
            JSONObject root = new JSONObject();
            root.put("deviceSdk", Build.VERSION.SDK_INT);
            if (identity != null) {
                root.put("packageName", redact(identity.packageName));
                root.put("versionName", redact(identity.versionName));
                root.put("versionCode", identity.versionCode);
                root.put("abi", redact(identity.primaryAbi));
                root.put("baseSha256Prefix", redact(identity.baseSha256Prefix));
                root.put("splitCount", identity.splitCount);
            }
            if (resolution != null) {
                root.put("supported", resolution.isSupported());
                root.put("resolutionReason", redact(resolution.reason()));
            }
            if (health != null) {
                JSONObject surfaces = new JSONObject();
                for (Map.Entry<String, FeatureHealth.SurfaceHealth> e : health.snapshotAll().entrySet()) {
                    FeatureHealth.SurfaceHealth sh = e.getValue();
                    JSONObject s = new JSONObject();
                    s.put("attached", sh.attached);
                    s.put("drawn", sh.drawn);
                    s.put("recordings", sh.recordings);
                    s.put("shaderCompilations", sh.shaderCompilations);
                    s.put("fallbacks", sh.fallbacks);
                    s.put("lastFallbackReason", redact(sh.lastFallbackReason));
                    surfaces.put(redact(e.getKey()), s);
                }
                root.put("surfaces", surfaces);
            }
            if (frameMetrics != null) {
                JSONObject timings = new JSONObject();
                for (int i = 0; i < FrameMetrics.SLOT_COUNT; i++) {
                    FrameMetrics.Percentiles p = frameMetrics.snapshotSlot(i);
                    if (p.count == 0) continue;
                    JSONObject pj = new JSONObject();
                    pj.put("count", p.count);
                    pj.put("p50Us", p.p50Us);
                    pj.put("p90Us", p.p90Us);
                    pj.put("p95Us", p.p95Us);
                    pj.put("p99Us", p.p99Us);
                    pj.put("maxUs", p.maxUs);
                    timings.put(FrameMetrics.slotName(i), pj);
                }
                root.put("timingsUs", timings);
            }
            return redact(root.toString());
        } catch (Exception e) {
            return "{\"error\":\"report_generation_failed\"}";
        }
    }
}
