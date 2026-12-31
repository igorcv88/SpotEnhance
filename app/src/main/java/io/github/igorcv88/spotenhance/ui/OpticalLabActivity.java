package io.github.igorcv88.spotenhance.ui;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;

/**
 * Isolated Optical Calibration Lab comparing InstaEclipse smooth-slab vs OneUILiquidGlass Snell
 * bevel refraction over a calibrated high-contrast grid without requiring Spotify.
 */
public final class OpticalLabActivity extends Activity {
    private CalibrationGridView calibrationView;
    private TextView statusLabel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(12f * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0A0D12);

        statusLabel = new TextView(this);
        statusLabel.setTextColor(0xFFD7E6FF);
        statusLabel.setPadding(pad, pad, pad, pad / 2);

        calibrationView = new CalibrationGridView(this);
        LinearLayout.LayoutParams canvasParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(pad, pad / 2, pad, pad);

        Button toggleProfile = new Button(this);
        toggleProfile.setText("Slab / Snell");
        toggleProfile.setOnClickListener(v -> {
            ConfigSnapshot cur = calibrationView.config();
            ConfigSnapshot.LensProfile next = cur.lensProfile == ConfigSnapshot.LensProfile.SMOOTH_SLAB
                    ? ConfigSnapshot.LensProfile.SNELL_BEVEL
                    : ConfigSnapshot.LensProfile.SMOOTH_SLAB;
            calibrationView.setConfig(cur.toBuilder().lensProfile(next).build());
            refreshStatus();
        });

        Button cycleStyle = new Button(this);
        cycleStyle.setText("Liquid / Clear / Frosted");
        cycleStyle.setOnClickListener(v -> {
            ConfigSnapshot cur = calibrationView.config();
            ConfigSnapshot.Style next = switch (cur.style) {
                case LIQUID -> ConfigSnapshot.Style.CLEAR;
                case CLEAR -> ConfigSnapshot.Style.FROSTED;
                case FROSTED -> ConfigSnapshot.Style.LIQUID;
            };
            calibrationView.setConfig(cur.toBuilder().style(next).build());
            refreshStatus();
        });

        SeekBar scrollBar = new SeekBar(this);
        scrollBar.setMax(400);
        scrollBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                calibrationView.setScrollOffsetPx(progress * d * 0.5f);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        controls.addView(toggleProfile);
        controls.addView(cycleStyle);

        root.addView(statusLabel);
        root.addView(calibrationView, canvasParams);
        root.addView(scrollBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(controls);

        setContentView(root);
        refreshStatus();
    }

    public CalibrationGridView calibrationView() {
        return calibrationView;
    }

    private void refreshStatus() {
        ConfigSnapshot c = calibrationView.config();
        statusLabel.setText("Style=" + c.style.id
                + " | LensMath=" + c.lensProfile.id
                + " | Blur=" + c.blur
                + " | Refract=" + c.refraction);
        statusLabel.setBackgroundColor(Color.TRANSPARENT);
    }
}
