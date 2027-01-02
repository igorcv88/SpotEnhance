package io.github.igorcv88.spotenhance.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.igorcv88.spotenhance.features.library.CatalogClient;
import io.github.igorcv88.spotenhance.features.library.LibraryCopier;
import io.github.igorcv88.spotenhance.features.library.TrackMatch;

/** Lets the user pick music files and makes copies that Spotify's Mix can play. */
public final class LibraryActivity extends Activity {
    private static final int PICK = 1;
    private static final String TAG = "SpotEnhance";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final StringBuilder results = new StringBuilder();
    private volatile boolean closed;
    private volatile CompletableFuture<Choice> question;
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
                + LibraryCopier.FOLDER + ". For each file you can pick the same track in Spotify's catalog, and its copy gets "
                + "the official names and cover. The originals are not changed.");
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

    /** @param query new words to search for, or null when {@code match} (null for none) is final */
    private record Choice(TrackMatch match, String query) {}

    private void copyAll(List<Uri> files) {
        LibraryCopier copier = new LibraryCopier(this);
        Map<Uri, TrackMatch> matches = new LinkedHashMap<>();
        try (CatalogClient catalog = new CatalogClient(this)) {
            // All questions first, so that the long part needs nobody.
            for (Uri file : files) matches.put(file, choose(catalog, copier.displayName(file), copier.query(file)));
            convertAll(copier, catalog, matches);
        } catch (RuntimeException failure) {
            Log.e(TAG, "Library stopped", failure);
            show("Stopped (" + failure.getMessage() + ")");
        }
        runOnUiThread(() -> {
            pick.setEnabled(true);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
    }

    private TrackMatch choose(CatalogClient catalog, String name, String query) {
        while (!closed) {
            show("Searching Spotify for " + query);
            List<TrackMatch> found = List.of();
            String problem = null;
            try {
                found = catalog.search(query);
            } catch (IOException failure) {
                Log.e(TAG, "Catalog search failed", failure);
                problem = failure.getMessage();
            }
            CompletableFuture<Choice> answer = new CompletableFuture<>();
            question = answer;
            List<TrackMatch> shown = found;
            String words = query;
            String note = problem;
            runOnUiThread(() -> ask(name, words, shown, note, answer));
            Choice choice = answer.join();
            if (choice.query() == null) return choice.match();
            query = choice.query();
        }
        return null;
    }

    private void ask(String name, String query, List<TrackMatch> found, String problem, CompletableFuture<Choice> answer) {
        if (closed) {
            answer.complete(new Choice(null, null));
            return;
        }
        EditText words = new EditText(this);
        words.setText(query);
        words.setSingleLine(true);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(problem != null ? name + "\n" + problem : found.isEmpty() ? name + "\nNothing found" : name)
                .setView(words)
                .setCancelable(false)
                .setPositiveButton("Search again", (view, which) -> {
                    String wanted = words.getText().toString().strip();
                    answer.complete(new Choice(null, wanted.isEmpty() ? query : wanted));
                })
                .setNegativeButton("Keep file names", (view, which) -> answer.complete(new Choice(null, null)));
        if (!found.isEmpty()) {
            dialog.setItems(found.stream().map(TrackMatch::label).toArray(String[]::new),
                    (view, which) -> answer.complete(new Choice(found.get(which), null)));
        }
        dialog.show();
    }

    private void convertAll(LibraryCopier copier, CatalogClient catalog, Map<Uri, TrackMatch> matches) {
        for (Map.Entry<Uri, TrackMatch> entry : matches.entrySet()) {
            Uri file = entry.getKey();
            TrackMatch match = entry.getValue();
            if (closed) return;
            String name = copier.displayName(file);
            int[] shown = {-1};
            String result;
            try {
                byte[] cover = match == null ? null : cover(catalog, match);
                result = switch (copier.copy(file, match, cover, percent -> {
                    if (percent == shown[0]) return;
                    shown[0] = percent;
                    show(name + ": " + percent + "%");
                }, () -> closed)) {
                    case COPIED -> match == null ? "copy made" : "copy made as " + match.name()
                            + (cover == null ? " (without cover)" : "");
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
    }

    private static byte[] cover(CatalogClient catalog, TrackMatch match) {
        try {
            return catalog.cover(match);
        } catch (IOException missing) {
            Log.e(TAG, "Cover not loaded", missing);
            return null;
        }
    }

    private void show(String current) {
        runOnUiThread(() -> status.setText(results + "\n" + current));
    }

    @Override
    protected void onDestroy() {
        closed = true;
        CompletableFuture<Choice> open = question;
        if (open != null) open.complete(new Choice(null, null));
        worker.shutdown();
        super.onDestroy();
    }
}
