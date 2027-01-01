package io.github.igorcv88.spotenhance.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.bootstrap.XposedEntry;
import io.github.igorcv88.spotenhance.compat.ApkIdentity;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;
import io.github.igorcv88.spotenhance.compat.TargetResolver;
import io.github.igorcv88.spotenhance.settings.ConfigTransport;
import io.github.igorcv88.spotenhance.settings.Preferences;
import io.github.igorcv88.spotenhance.telemetry.CompatibilityReport;
import io.github.igorcv88.spotenhance.telemetry.FrameMetrics;

/**
 * Companion configuration and redacted diagnostics activity.
 *
 * <p>Operates strictly offline (no {@code INTERNET} permission) and provides per-surface kill
 * switches, optical presets, compatibility check against installed Spotify, and launch of the
 * isolated {@link OpticalLabActivity}.</p>
 */
public final class MainActivity extends Activity {
    private ConfigSnapshot current;
    private TextView diagSummary;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        current = Preferences.load(this);
        ConfigTransport.revealToSpotify(this);
        float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(16f * d);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0E121A);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("SpotEnhance");
        title.setTextSize(22f);
        title.setTextColor(0xFFEAF2FF);
        container.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Cosmetic-only AGSL optical module • Zero network • Fail-closed profiles");
        subtitle.setTextColor(0xFF9BB0CC);
        subtitle.setPadding(0, 0, 0, pad);
        container.addView(subtitle);

        container.addView(buildToggle("Enable module", current.enabled,
                checked -> update(current.toBuilder().enabled(checked).build())));
        container.addView(buildToggle("Enable live glass surfaces", current.effectsEnabled,
                checked -> update(current.toBuilder().effectsEnabled(checked).build())));
        container.addView(buildToggle("Bottom navigation glass", current.navbarGlass,
                checked -> update(current.toBuilder().navbarGlass(checked).build())));
        container.addView(buildToggle("Mini-player glass", current.miniPlayerGlass,
                checked -> update(current.toBuilder().miniPlayerGlass(checked).build())));
        container.addView(buildToggle("Expanded Now Playing glass", current.nowPlayingGlass,
                checked -> update(current.toBuilder().nowPlayingGlass(checked).build())));
        container.addView(buildToggle("Now Playing WindowInsets immersion", current.nowPlayingImmersion,
                checked -> update(current.toBuilder().nowPlayingImmersion(checked).build())));
        container.addView(buildToggle("Page header glass", current.headerGlass,
                checked -> update(current.toBuilder().headerGlass(checked).build())));
        container.addView(buildToggle("Sheets, menus and queue", current.sheetGlass,
                checked -> update(current.toBuilder().sheetGlass(checked).build())));
        container.addView(buildToggle("Lyrics card", current.lyricsStyle,
                checked -> update(current.toBuilder().lyricsStyle(checked).build())));
        container.addView(buildToggle("Local Perfetto / frame diagnostics", current.diagnosticsEnabled,
                checked -> update(current.toBuilder().diagnosticsEnabled(checked).build())));

        container.addView(buildToggle("Test: Mix with local files (transitions are not saved)", current.mixLocalProbe,
                checked -> update(current.toBuilder().mixLocalProbe(checked).build())));

        Button adjustLibrary = new Button(this);
        adjustLibrary.setText("Adjust library for Mix");
        adjustLibrary.setOnClickListener(v -> startActivity(new Intent(this, LibraryActivity.class)));
        container.addView(adjustLibrary);

        Button openLab = new Button(this);
        openLab.setText("Open Optical Calibration Lab");
        openLab.setOnClickListener(v -> startActivity(new Intent(this, OpticalLabActivity.class)));
        container.addView(openLab);

        Button copyDiag = new Button(this);
        copyDiag.setText("Copy Redacted Compatibility Report");
        copyDiag.setOnClickListener(v -> copyRedactedReport());
        container.addView(copyDiag);

        diagSummary = new TextView(this);
        diagSummary.setTextColor(0xFFC5D6ED);
        diagSummary.setPadding(0, pad, 0, 0);
        container.addView(diagSummary);

        scroll.addView(container, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        refreshDiagnostics();
    }

    private interface BoolConsumer {
        void accept(boolean value);
    }

    private CheckBox buildToggle(String label, boolean initial, BoolConsumer onChanged) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextColor(0xFFEAF2FF);
        box.setChecked(initial);
        box.setOnCheckedChangeListener((btn, isChecked) -> onChanged.accept(isChecked));
        return box;
    }

    private void update(ConfigSnapshot next) {
        this.current = next;
        Preferences.save(this, next);
        this.current = Preferences.load(this);
        refreshDiagnostics();
    }

    private String buildReportJson() {
        ApkIdentity hostId;
        TargetResolver.Result res;
        try {
            hostId = ApkIdentity.fromContextFast(this, XposedEntry.SPOTIFY_PACKAGE, XposedEntry.SPOTIFY_PACKAGE);
            res = TargetResolver.resolve(hostId.versionName, hostId.versionCode);
        } catch (Exception notInstalled) {
            hostId = new ApkIdentity(XposedEntry.SPOTIFY_PACKAGE, "not_installed", 0L, "none", "unknown", "none", 0);
            res = TargetResolver.resolve("", 0L);
        }
        return CompatibilityReport.buildJson(hostId, res, new FeatureHealth(), new FrameMetrics());
    }

    private void refreshDiagnostics() {
        StringBuilder sb = new StringBuilder("Verified Profiles:\n");
        for (ReflectionProfile p : TargetResolver.supportedProfiles()) {
            sb.append(" • ").append(p.versionName()).append(" (").append(p.versionCode()).append(")\n");
        }
        sb.append("\nRedacted Host Check:\n").append(buildReportJson());
        diagSummary.setText(sb.toString());
    }

    private void copyRedactedReport() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("SpotEnhance Report", buildReportJson()));
            Toast.makeText(this, "Redacted report copied", Toast.LENGTH_SHORT).show();
        }
    }
}
