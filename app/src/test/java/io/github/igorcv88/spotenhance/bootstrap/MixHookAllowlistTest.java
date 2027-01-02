package io.github.igorcv88.spotenhance.bootstrap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import io.github.igorcv88.spotenhance.compat.ReflectionProfile;
import io.github.igorcv88.spotenhance.compat.TargetResolver;
import io.github.igorcv88.spotenhance.features.library.HostSearch;
import io.github.igorcv88.spotenhance.features.mix.MixProbeHooks;

public final class MixHookAllowlistTest {
    private static final ReflectionProfile PROFILE =
            TargetResolver.resolve("9.2.14.2576", 150226544L).profile();

    @Test
    public void permitsOnlyThePinnedTargets() {
        String signal = PROFILE.methodTarget(MixProbeHooks.SEND_SIGNAL).descriptor();
        String state = PROFILE.methodTarget(MixProbeHooks.PLAYER_STATE).descriptor();
        assertTrue(MixHookAllowlist.isAllowed(signal, true));
        assertTrue(MixHookAllowlist.isAllowed(state, false));
        assertFalse(MixHookAllowlist.isAllowed(state, true));
        assertTrue(MixHookAllowlist.isAllowed(PROFILE.methodTarget(MixProbeHooks.PLAYLIST_ITEM).descriptor(), true));
        String computed = PROFILE.methodTarget(MixProbeHooks.COMPUTED).descriptor();
        assertTrue(MixHookAllowlist.isAllowed(computed, true));
        assertFalse(MixHookAllowlist.isAllowed(computed.replace("->p(", "->w("), true));
        assertTrue(MixHookAllowlist.isAllowed(PROFILE.methodTarget(MixProbeHooks.TRACK_DATA).descriptor(), true));
        String failed = PROFILE.methodTarget(MixProbeHooks.PAGE_FAILED).descriptor();
        assertTrue(MixHookAllowlist.isAllowed(failed, false));
        assertFalse(MixHookAllowlist.isAllowed(failed, true));
        String source = PROFILE.methodTarget(MixProbeHooks.TRACK_DATA_SOURCE).descriptor();
        assertTrue(MixHookAllowlist.isAllowed(source, false));
        assertFalse(MixHookAllowlist.isAllowed(source, true));
        for (String role : new String[] {MixProbeHooks.PLAY, MixProbeHooks.PLAY_DIRECT,
                MixProbeHooks.OPEN_STREAM, MixProbeHooks.STREAM_MESSAGE,
                MixProbeHooks.QUEUE_SERVICE, MixProbeHooks.TRACK_DATA_READER, HostSearch.SERVICES}) {
            assertTrue(MixHookAllowlist.isAllowed(PROFILE.methodTarget(role).descriptor(), false));
            assertFalse(MixHookAllowlist.isAllowed(PROFILE.methodTarget(role).descriptor(), true));
        }
        String verify = PROFILE.methodTarget(MixProbeHooks.VERIFY_SAVE).descriptor();
        assertTrue(MixHookAllowlist.isAllowed(verify, true));
        assertFalse(MixHookAllowlist.isAllowed(verify.replace("->Q(", "->R("), true));
        String save = PROFILE.methodTarget(MixProbeHooks.ITEM_SIGNAL).descriptor();
        assertTrue(MixHookAllowlist.isAllowed(save, true));
        assertFalse(MixHookAllowlist.isAllowed(save.replace("->v(", "->u("), true));
        assertFalse(MixHookAllowlist.isAllowed(signal.replace("->d0(", "->z("), true));
        assertFalse(MixHookAllowlist.isAllowed(null, false));
    }

    @Test
    public void cosmeticAllowlistStillRejectsTheSignalTarget() {
        assertFalse(CosmeticHookAllowlist.isAllowedTarget("mix",
                PROFILE.methodTarget(MixProbeHooks.SEND_SIGNAL).ownerClassName(), false));
    }

    @Test
    public void probeIsOffByDefaultAndIndependentOfGlass() {
        ConfigSnapshot off = ConfigSnapshot.bootstrapDefault();
        assertFalse(off.isMixLocalProbeEnabled());
        ConfigSnapshot on = off.toBuilder().mixLocalProbe(true).build();
        assertTrue(on.isMixLocalProbeEnabled());
        assertFalse(on.effectsEnabled);
        assertFalse(on.toBuilder().enabled(false).build().isMixLocalProbeEnabled());
        assertEquals(on, ConfigSnapshot.fromJson(on.toJson()));
        assertFalse(on.equals(off));
    }

    @Test
    public void unsupportedProfileIsRefused() {
        assertFalse(MixProbeHooks.supports(TargetResolver.resolve("9.1.94.1929", 147600575L).profile()));
        assertTrue(MixProbeHooks.supports(PROFILE));
    }
}
