package io.github.igorcv88.spotenhance.telemetry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.compat.ApkIdentity;
import io.github.igorcv88.spotenhance.compat.TargetResolver;

public final class TelemetryAndRedactionTest {

    @Test
    public void frameAccountCountsOnlyOutermostIntervalsPerVsyncFrame() {
        FrameMetrics.FrameAccount account = new FrameMetrics.FrameAccount();
        // Frame 1000: outer interval 600us containing nested interval 250us -> total must be 600us, not 850us
        account.enter();
        account.enter();
        assertEquals(-1L, account.exit(250_000L, 1000L));
        assertEquals(-1L, account.exit(600_000L, 1000L));

        // Frame 2000 starts -> finishes Frame 1000 and returns 600_000ns
        account.enter();
        long finishedFrame1 = account.exit(400_000L, 2000L);
        assertEquals(600_000L, finishedFrame1);

        // Outside-frame callback does not corrupt frame sum
        account.enter();
        assertEquals(-1L, account.exit(120_000L, Long.MIN_VALUE));
        assertEquals(120_000L, account.takeOutsideNs());
    }

    @Test
    public void frameMetricsComputesPercentilesAccurately() {
        FrameMetrics metrics = new FrameMetrics();
        for (int i = 1; i <= 100; i++) {
            metrics.recordSampleNs(FrameMetrics.SLOT_GLASS_DRAW, i * 10_000L); // 10us .. 1000us
        }
        FrameMetrics.Percentiles p = metrics.snapshotSlot(FrameMetrics.SLOT_GLASS_DRAW);
        assertEquals(100, p.count);
        assertEquals(500L, p.p50Us);
        assertEquals(900L, p.p90Us);
        assertEquals(950L, p.p95Us);
        assertEquals(990L, p.p99Us);
        assertEquals(1000L, p.maxUs);
    }

    @Test
    public void compatibilityReportRedactsUrisTokensPathsAndTrackData() {
        String dirty = "reason=ok uri=spotify:track:5VY6hyEVuUELSUDEtpeMrt local=spotify:local:Artist:Title:180 "
                + "token=Bearer eyJhbGciOiJIUzI1NiJ9.secret url=https://spclient.wg.spotify.com/abc "
                + "path=/storage/emulated/0/Music/MySong.mp3";
        String clean = CompatibilityReport.redact(dirty);
        assertFalse(clean.contains("5VY6hyEVuUELSUDEtpeMrt"));
        assertFalse(clean.contains("Artist:Title"));
        assertFalse(clean.contains("eyJhbGci"));
        assertFalse(clean.contains("spclient.wg.spotify.com"));
        assertFalse(clean.contains("MySong.mp3"));

        ApkIdentity id = new ApkIdentity(
                "com.spotify.music", "9.2.14.2576", 150226544L,
                "com.spotify.music", "arm64-v8a", "c9afd411b92e", 4);
        FeatureHealth health = new FeatureHealth();
        health.recordAttach("navbar");
        health.recordDraw("navbar");
        FrameMetrics fm = new FrameMetrics();
        fm.recordSampleNs(FrameMetrics.SLOT_GLASS_DRAW, 350_000L);

        String json = CompatibilityReport.buildJson(
                id, TargetResolver.resolve("9.2.14.2576", 150226544L), health, fm);
        assertTrue(json.contains("\"versionName\":\"9.2.14.2576\""));
        assertTrue(json.contains("\"supported\":true"));
        assertTrue(json.contains("\"navbar\""));
    }
}
