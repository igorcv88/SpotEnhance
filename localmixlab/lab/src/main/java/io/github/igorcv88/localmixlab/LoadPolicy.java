package io.github.igorcv88.localmixlab;

import android.os.PowerManager;

/** What the lab may do at a given thermal status and battery mode. */
public enum LoadPolicy {
    /** Playhead at 30 Hz. */
    NORMAL(33),
    /** Playhead at 4 Hz; audio is unchanged. */
    REDUCED(250),
    /** No playback and no analysis. */
    STOP(0);

    public final int playheadIntervalMs;

    LoadPolicy(int playheadIntervalMs) {
        this.playheadIntervalMs = playheadIntervalMs;
    }

    public static LoadPolicy of(int thermalStatus, boolean powerSave) {
        if (thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) return STOP;
        return powerSave || thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE ? REDUCED : NORMAL;
    }
}
