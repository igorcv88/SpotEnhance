package io.github.igorcv88.spotenhance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
public final class ManifestAndScopeTest {

    @Test
    public void manifestDeclaresZeroPermissionsIncludingNoInternet() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        PackageInfo pkg = context.getPackageManager().getPackageInfo(
                context.getPackageName(), PackageManager.GET_PERMISSIONS);
        if (pkg.requestedPermissions != null) {
            assertEquals("SpotEnhance must declare zero permissions",
                    0, pkg.requestedPermissions.length);
        }
    }

    @Test
    public void manifestDeclaresSharedPreferencesAndExclusiveSpotifyScope() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        ApplicationInfo appInfo = context.getPackageManager().getApplicationInfo(
                context.getPackageName(), PackageManager.GET_META_DATA);
        assertNotNull(appInfo.metaData);
        assertTrue(appInfo.metaData.getBoolean("xposedmodule"));
        // 93 opts in to the preferences LSPosed shares with the host.
        assertEquals(93, appInfo.metaData.getInt("xposedminversion"));
        assertTrue(appInfo.metaData.getBoolean("xposedsharedprefs"));

        int scopeRes = appInfo.metaData.getInt("xposedscope");
        String[] scope = context.getResources().getStringArray(scopeRes);
        assertEquals(Arrays.asList("com.spotify.music"), Arrays.asList(scope));
    }

    @Test
    public void moduleIdentityDoesNotImpersonateSpotifyBrand() {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals("io.github.igorcv88.spotenhance", context.getPackageName());
        String label = context.getString(R.string.app_name);
        assertEquals("SpotEnhance", label);
        assertFalse(label.toLowerCase(Locale.ROOT).contains("spotify"));
        assertFalse(context.getPackageName().toLowerCase(Locale.ROOT).contains("spotify"));
    }
}
