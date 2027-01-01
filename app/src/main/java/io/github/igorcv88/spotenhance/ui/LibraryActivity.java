package io.github.igorcv88.spotenhance.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.igorcv88.spotenhance.features.library.LibraryCopier;

/** Lets the user pick music files and makes copies that Spotify's Mix can play. */
public final class LibraryActivity extends Activity {
    private static final int PICK = 1;
    private static final String TAG = "SpotEnhance";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final StringBuilder results = new StringBuilder();
    private volatile boolean closed;
    private Button pick;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int pad = Math.round(16f * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad, pad, pad);
        TextView help = new TextView(this);
        help.setText("Spotify's Mix needs music with 44.1 kHz. Choose files: each one with another rate gets a copy in "
                + LibraryCopier.FOLDER + ". The originals are not changed.");
        help.setTextColor(0xFFC5D6ED);
        container.addView(help);
        pick = new Button(this);
        pick.setText("Choose music files");
        pick.setOnClickListener(view -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PICK));
        container.addView(pick);
        status = new TextView(this);
        status.setTextColor(0xFFEAF2FF);
        status.setPadding(0, pad, 0, 0);
        container.addView(status);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0E121A);
        scroll.setFitsSystemWindows(true);
        scroll.addView(container);
        setContentView(scroll);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK || resultCode != RESULT_OK || data == null) return;
        List<Uri> files = new ArrayList<>();
        ClipData several = data.getClipData();
        for (int i = 0; several != null && i < several.getItemCount(); i++) files.add(several.getItemAt(i).getUri());
        if (files.isEmpty() && data.getData() != null) files.add(data.getData());
        pick.setEnabled(false);
        results.setLength(0);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        worker.execute(() -> copyAll(files));
    }

    private void copyAll(List<Uri> files) {
        LibraryCopier copier = new LibraryCopier(this);
        for (Uri file : files) {
            if (closed) return;
            String name = copier.displayName(file);
            int[] shown = {-1};
            String result;
            try {
                result = switch (copier.copy(file, percent -> {
                    if (percent == shown[0]) return;
                    shown[0] = percent;
                    show(name + ": " + percent + "%");
                }, () -> closed)) {
                    case COPIED -> "copy made";
                    case ALREADY_FITS -> "already 44.1 kHz, no copy needed";
                    case ALREADY_COPIED -> "a copy already exists";
                };
            } catch (IOException | RuntimeException failure) {
                Log.e(TAG, "Library copy failed", failure);
                result = "failed (" + failure.getMessage() + ")";
            }
            String line = name + ": " + result + "\n";
            runOnUiThread(() -> results.append(line));
        }
        show("Done.");
        runOnUiThread(() -> {
            pick.setEnabled(true);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
    }

    private void show(String current) {
        runOnUiThread(() -> status.setText(results + "\n" + current));
    }

    @Override
    protected void onDestroy() {
        closed = true;
        worker.shutdown();
        super.onDestroy();
    }
}
