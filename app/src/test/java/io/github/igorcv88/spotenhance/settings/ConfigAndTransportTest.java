package io.github.igorcv88.spotenhance.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;

@RunWith(RobolectricTestRunner.class)
public final class ConfigAndTransportTest {

    @Test
    public void configSnapshotClampsValuesAndRoundTripsCleanly() {
        ConfigSnapshot custom = ConfigSnapshot.bootstrapDefault().toBuilder()
                .enabled(true)
                .effectsEnabled(true)
                .style(ConfigSnapshot.Style.CLEAR)
                .blur(150) // clamped to 100
                .refraction(-20) // clamped to 0
                .transitionDurationMs(500) // clamped to 320
                .navbarGlass(true)
                .miniPlayerGlass(false)
                .build();

        assertEquals(100, custom.blur);
        assertEquals(0, custom.refraction);
        assertEquals(320, custom.transitionDurationMs);

        ConfigSnapshot minDur = custom.toBuilder().transitionDurationMs(50).build();
        assertEquals(180, minDur.transitionDurationMs);

        String json = custom.toJson();
        ConfigSnapshot restored = ConfigSnapshot.fromJson(json);
        assertEquals(custom, restored);

        ConfigSnapshot fallback = ConfigSnapshot.fromJson("{malformed-json");
        assertNotNull(fallback);
        assertFalse(fallback.effectsEnabled);
    }

    @Test
    public void snapshotIsRevealedOnlyToSpotifyAndOnlyForReading() {
        StringBuilder grants = new StringBuilder();
        ConfigTransport.revealToSpotify(new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override
            public void grantUriPermission(String toPackage, Uri uri, int modeFlags) {
                grants.append(toPackage).append(' ').append(uri).append(' ').append(modeFlags);
            }
        });
        assertEquals("com.spotify.music " + ConfigTransport.SNAPSHOT_URI + " "
                + Intent.FLAG_GRANT_READ_URI_PERMISSION, grants.toString());
        ConfigTransport.revealToSpotify(new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override
            public void grantUriPermission(String toPackage, Uri uri, int modeFlags) {
                throw new SecurityException("Spotify is not installed");
            }
        });
    }

    @Test
    public void configTransportIsReadOnlyAndExposesValidatedSnapshotToOwnUid() {
        Context context = RuntimeEnvironment.getApplication();
        ConfigSnapshot saved = ConfigSnapshot.bootstrapDefault().toBuilder()
                .enabled(true)
                .effectsEnabled(true)
                .transitionDurationMs(240)
                .build();
        Preferences.save(context, saved);

        ConfigTransport provider = Robolectric.setupContentProvider(
                ConfigTransport.class, ConfigTransport.AUTHORITY);

        try (Cursor c = provider.query(ConfigTransport.SNAPSHOT_URI, null, null, null, null)) {
            assertNotNull(c);
            ConfigSnapshot loaded = ConfigTransport.fromCursor(c);
            assertTrue(loaded.enabled);
            assertTrue(loaded.effectsEnabled);
            assertEquals(240, loaded.transitionDurationMs);
        }

        try {
            provider.insert(ConfigTransport.SNAPSHOT_URI, new ContentValues());
            fail("Expected ConfigTransport to be strictly read-only");
        } catch (UnsupportedOperationException expected) {
            // expected
        }
    }
}
