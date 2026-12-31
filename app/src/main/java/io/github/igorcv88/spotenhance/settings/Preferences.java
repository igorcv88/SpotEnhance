package io.github.igorcv88.spotenhance.settings;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;

/** Local SharedPreferences storage for the companion app (zero network, exclusive scope). */
public final class Preferences {
    public static final String PREFS_NAME = "spotenhance_config";
    public static final String KEY_JSON = "config_snapshot_json";

    private Preferences() {}

    /**
     * LSPosed permits world-readable preferences for enabled modules declaring
     * {@code xposedsharedprefs}, which is how the host reads them. Without LSPosed the framework
     * throws and the file stays private. The stored snapshot holds only visual settings.
     */
    @SuppressLint("WorldReadableFiles")
    @SuppressWarnings("deprecation")
    public static SharedPreferences open(Context context) {
        try {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_WORLD_READABLE);
        } catch (SecurityException moduleNotActive) {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        }
    }

    public static ConfigSnapshot load(Context context) {
        if (context == null) return ConfigSnapshot.bootstrapDefault();
        String raw = open(context).getString(KEY_JSON, null);
        return ConfigSnapshot.fromJson(raw);
    }

    public static void save(Context context, ConfigSnapshot snapshot) {
        if (context == null || snapshot == null) return;
        ConfigSnapshot bumped = snapshot.toBuilder()
                .generation(snapshot.generation + 1L)
                .build();
        open(context).edit().putString(KEY_JSON, bumped.toJson()).apply();
    }
}
