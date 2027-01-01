package io.github.igorcv88.spotenhance.bootstrap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.igorcv88.spotenhance.compat.ReflectionProfile;
import io.github.igorcv88.spotenhance.compat.TargetResolver;

public final class CosmeticAllowlistAndRegistryTest {

    @Test
    public void processGuardAcceptsOnlyMainSpotifyUiProcess() {
        assertTrue(XposedEntry.shouldInitializeInProcess("com.spotify.music", "com.spotify.music"));
        assertFalse(XposedEntry.shouldInitializeInProcess("com.spotify.music", "com.spotify.music:service"));
        assertFalse(XposedEntry.shouldInitializeInProcess("com.spotify.music", "com.spotify.music:crash"));
        assertFalse(XposedEntry.shouldInitializeInProcess("com.android.systemui", "com.android.systemui"));
        assertFalse(XposedEntry.shouldInitializeInProcess(null, "com.spotify.music"));
    }

    @Test
    public void cosmeticAllowlistPermitsApprovedUiClassesAndBlocksProhibitedDomains() {
        assertTrue(CosmeticHookAllowlist.isAllowedTarget(
                "mini.backgroundSet",
                "com.spotify.mainlayout.ui.view.containers.MainLayoutContentContainerView",
                false));
        assertTrue(CosmeticHookAllowlist.isAllowedTarget(
                "artwork.playerStateBuild",
                "com.spotify.player.model.AutoValue_PlayerState$Builder",
                true));

        // Mutating PlayerState is strictly forbidden (read-only observe only)
        assertFalse(CosmeticHookAllowlist.isAllowedTarget(
                "artwork.playerStateBuild",
                "com.spotify.player.model.AutoValue_PlayerState$Builder",
                false));

        // Auth, entitlement, network, DRM, audio/decoder, Esperanto/Cosmos are unconditionally blocked
        assertFalse(CosmeticHookAllowlist.isAllowedTarget(
                "auth.token", "com.spotify.connectivity.auth.AuthTokenProvider", true));
        assertFalse(CosmeticHookAllowlist.isAllowedTarget(
                "entitlement.plan", "com.spotify.entitlement.ProductState", true));
        assertFalse(CosmeticHookAllowlist.isAllowedTarget(
                "drm.session", "androidx.media3.exoplayer.drm.DefaultDrmSession", true));
        assertFalse(CosmeticHookAllowlist.isAllowedTarget(
                "http.client", "okhttp3.OkHttpClient", true));
        assertFalse(CosmeticHookAllowlist.isAllowedTarget(
                "audio.decoder", "com.spotify.audio.DecoderBridge", true));
        assertFalse(CosmeticHookAllowlist.isAllowedTarget(
                "automix.esperanto", "com.spotify.automix.esperanto.proto.EsAutomix", true));
    }

    @Test
    public void hookRegistrySkipsEffectsWhenDisabledAndIsolatesFailuresWithRollback() {
        FeatureHealth health = new FeatureHealth();
        ReflectionProfile profile = TargetResolver.resolve("9.1.94.1929", 147600575L).profile();

        // Default PR A bootstrap mode: effects disabled -> zero hooks installed
        ConfigSnapshot bootstrapOnly = ConfigSnapshot.bootstrapDefault();
        assertFalse(bootstrapOnly.effectsEnabled);
        HookRegistry registry = new HookRegistry(health);
        AtomicInteger installedCount = new AtomicInteger();

        registry.registerSurface(
                "navbar",
                "com.spotify.mainlayout.ui.view.gradient.MainLayoutGradientView",
                false,
                bootstrapOnly,
                profile,
                installedCount::incrementAndGet,
                () -> {});
        assertEquals(0, installedCount.get());

        // When enabled, a throwing hook is isolated, triggers rollback, and increments fallback counter
        ConfigSnapshot active = bootstrapOnly.toBuilder().enabled(true).effectsEnabled(true).navbarGlass(true).build();
        AtomicBoolean rolledBack = new AtomicBoolean(false);
        registry.registerSurface(
                "navbar",
                "com.spotify.mainlayout.ui.view.gradient.MainLayoutGradientView",
                false,
                active,
                profile,
                () -> { throw new IllegalStateException("simulated hook error"); },
                () -> rolledBack.set(true));

        assertTrue(rolledBack.get());
        assertEquals(1, health.snapshot("navbar").fallbacks);
        assertEquals("IllegalStateException", health.snapshot("navbar").lastFallbackReason);
    }

    @Test
    public void dialogWindowsMayBeObservedForSheetStyling() {
        org.junit.Assert.assertTrue(
                CosmeticHookAllowlist.isAllowedTarget("sheet", "android.app.Dialog", false));
    }
}
