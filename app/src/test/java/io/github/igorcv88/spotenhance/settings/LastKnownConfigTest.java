package io.github.igorcv88.spotenhance.settings;

import static org.junit.Assert.assertEquals;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class LastKnownConfigTest {
    private final Context host = RuntimeEnvironment.getApplication();

    @Test
    public void usesTheLastKnownConfigWhileTheModuleIsHidden() {
        ConfigSnapshot chosen = ConfigSnapshot.bootstrapDefault().toBuilder().mixLocalProbe(true).build();
        StubProvider provider = new StubProvider();
        ShadowContentResolver.registerProviderInternal(ConfigTransport.AUTHORITY, provider);
        assertEquals("nothing known yet", ConfigSnapshot.bootstrapDefault(), ConfigTransport.queryFromHost(host));
        provider.config = chosen;
        assertEquals(chosen, ConfigTransport.queryFromHost(host));
        provider.config = null;
        assertEquals(chosen, ConfigTransport.queryFromHost(host));
        provider.config = ConfigSnapshot.bootstrapDefault();
        assertEquals("the module decides again once visible", provider.config, ConfigTransport.queryFromHost(host));
    }

    @Test
    public void aDamagedFileGivesTheDefaults() throws Exception {
        ShadowContentResolver.registerProviderInternal(ConfigTransport.AUTHORITY, new StubProvider());
        Files.write(new File(host.getFilesDir(), ConfigTransport.LAST_KNOWN_FILE).toPath(),
                "{broken".getBytes(StandardCharsets.UTF_8));
        assertEquals(ConfigSnapshot.bootstrapDefault(), ConfigTransport.queryFromHost(host));
    }

    private static final class StubProvider extends ContentProvider {
        private ConfigSnapshot config;

        @Override
        public Cursor query(Uri uri, String[] columns, String where, String[] values, String order) {
            if (config == null) return null;
            MatrixCursor cursor = new MatrixCursor(new String[] {"json"});
            cursor.addRow(new Object[] {config.toJson()});
            return cursor;
        }

        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return null; }
        @Override public Uri insert(Uri uri, ContentValues values) { return null; }
        @Override public int delete(Uri uri, String where, String[] values) { return 0; }
        @Override public int update(Uri uri, ContentValues content, String where, String[] values) { return 0; }
    }
}
