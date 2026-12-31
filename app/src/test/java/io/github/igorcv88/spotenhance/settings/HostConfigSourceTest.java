package io.github.igorcv88.spotenhance.settings;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;

@RunWith(RobolectricTestRunner.class)
public final class HostConfigSourceTest {
    private static ConfigSnapshot on() {
        return ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();
    }

    @Test
    public void sharedPreferencesReachTheHostWhenTheProviderIsInvisible() {
        ConfigSnapshot resolved = ConfigTransport.resolveHostConfig(
                on().toJson(), ConfigSnapshot::bootstrapDefault);
        assertTrue(resolved.effectsEnabled);
    }

    @Test
    public void providerIsUsedWhenNoSharedSnapshotExists() {
        assertTrue(ConfigTransport.resolveHostConfig(null, HostConfigSourceTest::on).effectsEnabled);
    }

    @Test
    public void unreadableSourcesLeaveEffectsDisabled() {
        ConfigSnapshot resolved = ConfigTransport.resolveHostConfig("", () -> {
            throw new SecurityException("not visible");
        });
        assertFalse(resolved.effectsEnabled);
    }
}
