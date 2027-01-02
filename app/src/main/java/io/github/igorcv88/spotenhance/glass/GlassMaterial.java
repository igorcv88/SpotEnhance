package io.github.igorcv88.spotenhance.glass;

import android.graphics.Color;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;

/**
 * Computed per-surface physical parameters (in pixels) for the AGSL optical pass.
 *
 * <p>Guarantees fold-free inward displacement ({@code shiftPx < bandPx}), chromaticity preservation
 * ({@code saturation >= 1.0f}), and low-veil neutral wash ({@code washAlpha < 0.45f} for clear/liquid
 * presets so dark AMOLED stays dark and colours never turn milky grey).</p>
 */
public final class GlassMaterial {
    public static final float MAX_BAND_DP = 16f;
    public static final float MAX_BAND_FRACTION = 0.22f;
    public static final float MAX_SHIFT_FRACTION = 0.40f;
    public static final float MARGIN_DP = 24f;

    public final float blurPx;
    public final float bandPx;
    public final float shiftPx;
    public final float dispersion;
    public final float saturation;
    public final int washColor;
    public final float washAlpha;
    public final float strokePx;
    public final float highlightGain;
    public final float contourGain;
    public final boolean snellProfile;
    public final float ior;

    public GlassMaterial(
            float blurPx,
            float bandPx,
            float shiftPx,
            float dispersion,
            float saturation,
            int washColor,
            float washAlpha,
            float strokePx,
            float highlightGain,
            float contourGain,
            boolean snellProfile,
            float ior) {
        this.blurPx = Math.max(0f, blurPx);
        this.bandPx = Math.max(0f, bandPx);
        this.shiftPx = Math.max(0f, shiftPx);
        this.dispersion = Math.max(0f, Math.min(1f, dispersion));
        this.saturation = Math.max(1.0f, saturation);
        this.washColor = washColor;
        this.washAlpha = Math.max(0f, Math.min(0.85f, washAlpha));
        this.strokePx = Math.max(0.75f, strokePx);
        this.highlightGain = Math.max(0f, highlightGain);
        this.contourGain = Math.max(0f, contourGain);
        this.snellProfile = snellProfile;
        this.ior = Math.max(1.05f, ior);
    }

    /**
     * Padding around a lens layer. Displacement samples only inward, so only the pre-blur kernel
     * needs surrounding pixels.
     */
    public int lensMarginPx() {
        return (int) Math.ceil(blurPx) + 4;
    }

    public static GlassMaterial fromConfig(
            ConfigSnapshot cfg,
            float widthPx,
            float heightPx,
            float cornerRadiusPx,
            float density,
            boolean darkTheme) {
        ConfigSnapshot c = cfg == null ? ConfigSnapshot.bootstrapDefault() : cfg;
        float d = Math.max(1f, density);
        float shortSide = Math.max(1f, Math.min(widthPx, heightPx));

        boolean frosted = c.style == ConfigSnapshot.Style.FROSTED;
        boolean clear = c.style == ConfigSnapshot.Style.CLEAR;

        float blurDp = frosted
                ? 18f + (c.blur / 100f) * 10f
                : (clear ? 1.2f + (c.blur / 100f) * 4f : (c.blur == 0 ? 0f : (float) (9.0 + 20.0 * Math.pow(c.blur / 100.0, 0.92))));
        float blurPx = blurDp * d;

        float bandPx = 0f;
        float shiftPx = 0f;
        float disp = 0f;
        if (!frosted && c.refraction > 0) {
            float wantedBand = (c.refraction / 100f) * MAX_BAND_DP * d;
            bandPx = Math.min(wantedBand, shortSide * MAX_BAND_FRACTION);
            if (cornerRadiusPx > 1f) {
                bandPx = Math.min(bandPx, Math.max(cornerRadiusPx, shortSide * 0.25f));
            }
            shiftPx = bandPx * MAX_SHIFT_FRACTION;
            disp = (c.dispersion / 100f) * 0.15f;
        }

        // Preserve chromaticity: never desaturate (< 1.0); gently boost vibrancy through blur
        float sat = frosted ? 1.12f : (clear ? 1.22f : 1.18f);

        // Neutral wash: black in dark mode (zero grey milky veil on AMOLED), white in light mode
        int baseRgb = darkTheme ? Color.BLACK : Color.WHITE;
        float maxWash = frosted ? 0.36f : (clear ? 0.10f : 0.34f);
        float washAlpha = Math.min(maxWash, (c.tint / 100f) * (frosted ? 0.42f : (clear ? 0.28f : 0.80f)));

        float edgeFactor = c.edgeHighlight / 100f;
        float strokePx = 1.15f * d;
        float highlightGain = 0.34f * edgeFactor;
        float contourGain = 1.55f * edgeFactor;
        boolean snell = c.lensProfile == ConfigSnapshot.LensProfile.SNELL_BEVEL;

        return new GlassMaterial(
                blurPx, bandPx, shiftPx, disp, sat, baseRgb, washAlpha,
                strokePx, highlightGain, contourGain, snell, 1.48f);
    }
}
