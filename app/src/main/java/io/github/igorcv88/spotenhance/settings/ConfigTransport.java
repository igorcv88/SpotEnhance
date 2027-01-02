package io.github.igorcv88.spotenhance.settings;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Process;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.Supplier;

import de.robv.android.xposed.XSharedPreferences;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.bootstrap.XposedEntry;

/**
 * Strictly read-only ContentProvider delivering validated {@link ConfigSnapshot} exclusively to
 * the module's own UID and the official Spotify UID ({@code com.spotify.music}).
 */
public final class ConfigTransport extends ContentProvider {
    public static final String AUTHORITY = "io.github.igorcv88.spotenhance.config";
    static final String LAST_KNOWN_FILE = "spotenhance-config.json";
    private static final String MODULE_PACKAGE = "io.github.igorcv88.spotenhance";
    public static final Uri SNAPSHOT_URI = Uri.parse("content://" + AUTHORITY + "/v1/snapshot");

    @Override
    public boolean onCreate() {
        return true;
    }

    private void authorizeCaller() {
        int callingUid = Binder.getCallingUid();
        if (callingUid == Process.myUid()) {
            return;
        }
        Context ctx = getContext();
        if (ctx != null) {
            try {
                PackageManager pm = ctx.getPackageManager();
                int spotifyUid = pm.getPackageUid(XposedEntry.SPOTIFY_PACKAGE, 0);
                String[] names = pm.getPackagesForUid(callingUid);
                if (callingUid == spotifyUid && names != null
                        && Arrays.asList(names).contains(XposedEntry.SPOTIFY_PACKAGE)) {
                    return;
                }
            } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            }
        }
        throw new SecurityException("SpotEnhance config is restricted to SpotEnhance and com.spotify.music");
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        authorizeCaller();
        if (uri == null || !SNAPSHOT_URI.equals(uri)
                || selection != null || selectionArgs != null || sortOrder != null) {
            throw new IllegalArgumentException("Unsupported ConfigTransport query");
        }
        Context ctx = getContext();
        ConfigSnapshot snapshot = Preferences.load(ctx);
        MatrixCursor cursor = new MatrixCursor(new String[]{"json"});
        cursor.addRow(new Object[]{snapshot.toJson()});
        return cursor;
    }

    public static ConfigSnapshot fromCursor(Cursor cursor) {
        if (cursor == null || !cursor.moveToFirst()) {
            return ConfigSnapshot.bootstrapDefault();
        }
        int col = cursor.getColumnIndex("json");
        String raw = col >= 0 ? cursor.getString(col) : null;
        return ConfigSnapshot.fromJson(raw);
    }

    /**
     * Reads the config inside the host process. Android's package visibility normally hides this
     * provider from Spotify, so LSPosed's shared preferences come first and the provider second.
     */
    public static ConfigSnapshot loadInHost(Context hostContext) {
        return resolveHostConfig(readSharedSnapshot(), () -> queryFromHost(hostContext));
    }

    /**
     * Android hides this provider from Spotify until the module grants it a URI. The grant lasts
     * until the phone restarts, so the app renews it each time it opens.
     */
    public static void revealToSpotify(Context context) {
        try {
            context.grantUriPermission(XposedEntry.SPOTIFY_PACKAGE, SNAPSHOT_URI,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (RuntimeException notInstalled) {
            ModuleLog.error("Config not revealed to Spotify", notInstalled);
        }
    }

    static ConfigSnapshot resolveHostConfig(String sharedJson, Supplier<ConfigSnapshot> provider) {
        if (sharedJson != null && !sharedJson.trim().isEmpty()) {
            return ConfigSnapshot.fromJson(sharedJson);
        }
        try {
            return provider.get();
        } catch (Throwable ignored) {
            return ConfigSnapshot.bootstrapDefault();
        }
    }

    private static String readSharedSnapshot() {
        try {
            XSharedPreferences shared = new XSharedPreferences(MODULE_PACKAGE, Preferences.PREFS_NAME);
            String json = shared.getString(Preferences.KEY_JSON, null);
            if (json == null) {
                ModuleLog.info("No shared config (readable=" + shared.getFile().canRead() + "); trying the provider");
            }
            return json;
        } catch (Throwable failure) {
            ModuleLog.error("Shared config unavailable; trying the provider", failure);
            return null;
        }
    }

    public static ConfigSnapshot queryFromHost(Context hostContext) {
        if (hostContext == null) return ConfigSnapshot.bootstrapDefault();
        try (Cursor c = hostContext.getContentResolver().query(SNAPSHOT_URI, null, null, null, null)) {
            if (c != null) {
                ConfigSnapshot current = fromCursor(c);
                remember(hostContext, current);
                return current;
            }
            ModuleLog.info("Config provider not visible; using the last known config");
        } catch (Throwable failure) {
            ModuleLog.error("Config provider failed; using the last known config", failure);
        }
        return remembered(hostContext);
    }

    /** An update or a restart hides the provider again until the app is opened; this bridges that gap. */
    private static void remember(Context hostContext, ConfigSnapshot config) {
        try {
            Files.write(lastKnown(hostContext), config.toJson().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException failure) {
            ModuleLog.error("Config not remembered", failure);
        }
    }

    private static ConfigSnapshot remembered(Context hostContext) {
        try {
            Path file = lastKnown(hostContext);
            if (Files.exists(file)) {
                return ConfigSnapshot.fromJson(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            }
        } catch (IOException | RuntimeException failure) {
            ModuleLog.error("Last known config unreadable; using defaults", failure);
        }
        return ConfigSnapshot.bootstrapDefault();
    }

    private static Path lastKnown(Context hostContext) {
        return new File(hostContext.getFilesDir(), LAST_KNOWN_FILE).toPath();
    }

    @Override
    public String getType(Uri uri) {
        authorizeCaller();
        return "vnd.android.cursor.item/vnd.spotenhance.config";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("ConfigTransport is read-only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("ConfigTransport is read-only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("ConfigTransport is read-only");
    }
}
