package io.github.igorcv88.spotenhance.bootstrap;

import android.util.Log;

import de.robv.android.xposed.XposedBridge;

/** Sanitized logger usable both in the host Xposed process and in unit tests / companion app. */
public final class ModuleLog {
    private static final String TAG = "SpotEnhance";

    private ModuleLog() {}

    public static void info(String message) {
        String safe = "[SpotEnhance] " + (message == null ? "" : message);
        try {
            XposedBridge.log(safe);
        } catch (Throwable ignored) {
            try { Log.i(TAG, safe); } catch (Throwable ignoredToo) {}
        }
    }

    public static void error(String message, Throwable error) {
        String suffix = error == null ? "" : (" (" + error.getClass().getSimpleName() + ")");
        String safe = "[SpotEnhance][ERR] " + (message == null ? "" : message) + suffix;
        try {
            XposedBridge.log(safe);
        } catch (Throwable ignored) {
            try { Log.e(TAG, safe); } catch (Throwable ignoredToo) {}
        }
    }
}
