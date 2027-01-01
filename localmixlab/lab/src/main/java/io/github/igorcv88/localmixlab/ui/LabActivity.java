package io.github.igorcv88.localmixlab.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;

import io.github.igorcv88.localmixlab.LoadPolicy;
import io.github.igorcv88.localmixlab.TrackLoader;
import io.github.igorcv88.localmixlab.TrackLoader.Loaded;
import io.github.igorcv88.localmixlab.analysis.AnalysisCache;
import io.github.igorcv88.localmixlab.analysis.BeatGrid;
import io.github.igorcv88.localmixlab.mix.MixPlan;
import io.github.igorcv88.localmixlab.mix.MixPlayer;
import io.github.igorcv88.localmixlab.mix.MixTimeline;
import io.github.igorcv88.localmixlab.mix.PlanStore;
import io.github.igorcv88.localmixlab.mix.TransitionPlanner;

/** Pick two local files, adjust one transition, listen to it. */
public final class LabActivity extends Activity {
    private static final String TAG = "LocalMixLab";
    private static final int DEFAULT_BEATS = 16;
    private static final double LEAD_MS = 8000;
    private static final long SAVE_EVERY_MS = 5000;

    /** One of the two tracks on screen. */
    private final class Deck {
        final int request;
        final String label;
        final AtomicInteger loads = new AtomicInteger();
        WaveformView waveform;
        TextView text;
        Button correct;
        Loaded loaded;
        /** Retries the last load; set while the phone is too hot to run it. */
        Runnable waiting;

        Deck(int request, String label) {
            this.request = request;
            this.label = label;
        }
    }

    private final Deck a = new Deck(1, "A");
    private final Deck b = new Deck(2, "B");
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        task.run();
    }, "analysis"));
    private final ExecutorService disk = Executors.newSingleThreadExecutor();
    private final PowerManager.OnThermalStatusChangedListener thermalListener = status -> applyPolicy();

    private DocumentFiles files;
    private AnalysisCache cache;
    private TrackLoader loader;
    private PlanStore plans;
    private MixPlayer player;
    private PowerManager power;
    private LoadPolicy policy = LoadPolicy.NORMAL;
    private MixPlan plan;
    private long lastSave;
    private boolean watchingHeat;
    private LinearLayout page;
    private LinearLayout controls;
    private TextView planText;
    private TextView status;
    private Button resume;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        files = new DocumentFiles(getContentResolver());
        cache = new AnalysisCache(new File(getFilesDir(), "analysis"));
        loader = new TrackLoader(files, cache);
        plans = new PlanStore(new File(getFilesDir(), "plans"));
        player = new MixPlayer(this, (track, ms) -> files.audio(track.uri(), ms), this::onPlaybackEnded);
        power = getSystemService(PowerManager.class);
        buildPage();
        List<MixPlan> saved = plans.list();
        if (!saved.isEmpty()) open(saved.get(0));
    }

    @Override
    protected void onStart() {
        super.onStart();
        try {
            power.addThermalStatusListener(getMainExecutor(), thermalListener);
            watchingHeat = true;
        } catch (RuntimeException refused) {
            Log.w(TAG, "No thermal updates on this device", refused);
        }
        applyPolicy();
    }

    @Override
    protected void onStop() {
        player.stop();
        if (watchingHeat) power.removeThermalStatusListener(thermalListener);
        watchingHeat = false;
        // The process may be killed from here on, so the plan must be on disk before returning.
        Future<?> written = save();
        try {
            if (written != null) written.get(1, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException slow) {
            Log.w(TAG, "Plan not saved in time", slow);
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        a.loads.incrementAndGet();
        b.loads.incrementAndGet();
        main.removeCallbacksAndMessages(null);
        worker.shutdown();
        disk.shutdown();
        super.onDestroy();
    }

    // ---- Page ----

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void buildPage() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0B0F15);
        scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(16), dp(16), dp(16));
        scroll.addView(page, new ViewGroup.LayoutParams(-1, -2));

        TextView title = text(22);
        title.setText(getTitle());
        buildDeck(a, 0xFF6FC3FF);
        buildDeck(b, 0xFFFFB26B);
        status = text(14);
        status.setText("Pick two audio files from this phone.");
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setVisibility(View.GONE);
        page.addView(controls);
        LinearLayout outer = page;
        page = controls;
        planText = text(14);
        row(button("Play transition", v -> play(plan.fadeStartMs() - LEAD_MS)),
                resume = button("Resume", v -> play(plan.positionMs())),
                button("Stop", v -> player.stop()));
        text(13).setText("B enters, in beats of A");
        row(shift(-16, n -> edit(p -> TransitionPlanner.moveStart(p, a.loaded.side(), n))),
                shift(-1, n -> edit(p -> TransitionPlanner.moveStart(p, a.loaded.side(), n))),
                shift(1, n -> edit(p -> TransitionPlanner.moveStart(p, a.loaded.side(), n))),
                shift(16, n -> edit(p -> TransitionPlanner.moveStart(p, a.loaded.side(), n))));
        text(13).setText("Cue point, in beats of B");
        row(shift(-16, n -> edit(p -> TransitionPlanner.moveCue(p, b.loaded.side(), n))),
                shift(-1, n -> edit(p -> TransitionPlanner.moveCue(p, b.loaded.side(), n))),
                shift(1, n -> edit(p -> TransitionPlanner.moveCue(p, b.loaded.side(), n))),
                shift(16, n -> edit(p -> TransitionPlanner.moveCue(p, b.loaded.side(), n))));
        text(13).setText("Length, in beats");
        row(length(4), length(8), length(16), length(32));
        row(button("Match tempo on/off", v -> edit(p -> p.withSpeed(p.speedB() != 1 ? 1
                        : TransitionPlanner.matchSpeed(a.loaded.grid(), b.loaded.grid())))),
                button("Fade curve", v -> edit(p -> p.withCurve(
                        p.curve() == MixPlan.Curve.LINEAR ? MixPlan.Curve.EQUAL_POWER : MixPlan.Curve.LINEAR))));
        page = outer;
        row(button("Saved transitions", v -> chooseSaved()));
        setContentView(scroll);
    }

    private void buildDeck(Deck deck, int color) {
        deck.text = text(15);
        deck.text.setText("Track " + deck.label + ": none");
        deck.waveform = new WaveformView(this, color);
        deck.waveform.setContentDescription("Waveform of track " + deck.label);
        page.addView(deck.waveform, new LinearLayout.LayoutParams(-1, dp(72)));
        deck.correct = button("Correct beats", v -> correct(deck));
        deck.correct.setEnabled(false);
        row(button("Choose track " + deck.label, v -> pick(deck)), deck.correct);
    }

    private TextView text(float size) {
        TextView view = new TextView(this);
        view.setTextSize(size);
        view.setTextColor(0xFFE6EDF7);
        view.setPadding(0, dp(8), 0, dp(4));
        page.addView(view);
        return view;
    }

    private Button button(String label, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(action);
        return button;
    }

    private interface Shift {
        void by(int beats);
    }

    private Button shift(int beats, Shift action) {
        return button((beats > 0 ? "+" : "−") + Math.abs(beats), v -> action.by(beats));
    }

    private Button length(int beats) {
        return button(Integer.toString(beats),
                v -> edit(p -> TransitionPlanner.resize(p, a.loaded.side(), b.loaded.side(), beats)));
    }

    private void row(Button... buttons) {
        LinearLayout row = new LinearLayout(this);
        for (Button button : buttons) row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(row);
    }

    // ---- Tracks ----

    private void pick(Deck deck) {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), deck.request);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException notPersistable) {
            Log.i(TAG, "Provider grants access for this session only");
        }
        player.stop();
        plan = null;
        load(request == a.request ? a : b, uri.toString(), files.displayName(uri));
    }

    private void open(MixPlan saved) {
        player.stop();
        plan = saved;
        load(a, saved.a().uri(), saved.a().name());
        load(b, saved.b().uri(), saved.b().name());
    }

    private void load(Deck deck, String uri, String name) {
        int id = deck.loads.incrementAndGet();
        show(deck, null);
        deck.waiting = () -> load(deck, uri, name);
        if (policy == LoadPolicy.STOP) {
            deck.text.setText("Track " + deck.label + ": " + name + " – waiting for the phone to cool down");
            return;
        }
        deck.text.setText("Track " + deck.label + ": " + name + " – analysing…");
        worker.execute(() -> {
            TrackLoader.Outcome outcome = loader.load(uri, name, () -> deck.loads.get() != id);
            main.post(() -> {
                if (deck.loads.get() == id) onLoaded(deck, name, outcome);
            });
        });
    }

    private void onLoaded(Deck deck, String name, TrackLoader.Outcome outcome) {
        deck.waiting = null;
        if (outcome.status() != TrackLoader.Status.READY) {
            deck.text.setText("Track " + deck.label + ": " + name + " – " + explain(outcome.status()));
            return;
        }
        show(deck, outcome.loaded());
        if (a.loaded == null || b.loaded == null) return;
        MixPlan.Track trackA = a.loaded.track();
        MixPlan.Track trackB = b.loaded.track();
        boolean changed = plan != null
                && !(plan.a().hash().equals(trackA.hash()) && plan.b().hash().equals(trackB.hash()));
        if (plan == null || changed) plan = plans.find(trackA.hash(), trackB.hash());
        if (plan == null) {
            plan = TransitionPlanner.propose(a.loaded.side(), b.loaded.side(), DEFAULT_BEATS);
        } else {
            // Same content, possibly picked from another place since.
            plan = new MixPlan(trackA, trackB, plan.fadeStartMs(), plan.fadeMs(), plan.cueMs(),
                    plan.speedB(), plan.curve(), plan.positionMs());
        }
        status.setText(changed ? "A file changed since this transition was saved, so it was set up again."
                : "Ready.");
        save();
        showPlan();
    }

    static String explain(TrackLoader.Status status) {
        return switch (status) {
            case MISSING -> "file not found. It was moved or deleted; choose it again.";
            case REVOKED -> "access was withdrawn. Choose the file again to allow it.";
            case UNREADABLE -> "this file cannot be decoded.";
            case CANCELLED -> "cancelled.";
            case READY -> "ready.";
        };
    }

    private void show(Deck deck, Loaded loaded) {
        deck.loaded = loaded;
        deck.correct.setEnabled(loaded != null);
        deck.waveform.setOverlap(0, 0);
        deck.waveform.setPlayhead(-1);
        if (loaded == null) {
            deck.waveform.setTrack(null, null);
            controls.setVisibility(View.GONE);
            return;
        }
        deck.waveform.setTrack(loaded.analysis(), loaded.grid());
        BeatGrid grid = loaded.grid();
        String beats = grid == null ? "no steady beat found"
                : String.format(Locale.ROOT, "%.2f BPM, first beat %.0f ms, %s", grid.bpm(), grid.firstBeatMs(),
                        loaded.manual() != null ? "set by you"
                                : String.format(Locale.ROOT, "confidence %.0f%%", grid.confidence() * 100));
        deck.text.setText("Track " + deck.label + ": " + loaded.track().name() + "\n" + beats);
    }

    private void correct(Deck deck) {
        Loaded loaded = deck.loaded;
        BeatGrid grid = loaded.grid();
        EditText bpm = number(grid == null ? "120" : String.format(Locale.ROOT, "%.3f", grid.bpm()), "BPM");
        EditText first = number(grid == null ? "0" : String.format(Locale.ROOT, "%.1f", grid.firstBeatMs()),
                "First beat (ms)");
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        form.addView(bpm);
        form.addView(first);
        LinearLayout factors = new LinearLayout(this);
        factors.addView(button("Half", v -> scale(bpm, 0.5)));
        factors.addView(button("Double", v -> scale(bpm, 2)));
        form.addView(factors);
        new AlertDialog.Builder(this).setTitle("Beats of track " + deck.label).setView(form)
                .setPositiveButton("Save", (d, w) -> {
                    try {
                        setCorrection(deck, loaded, new BeatGrid(Double.parseDouble(bpm.getText().toString()),
                                Double.parseDouble(first.getText().toString()), 1));
                    } catch (IllegalArgumentException invalid) {
                        status.setText("Not saved: enter a BPM from 40 to 260 and an offset in milliseconds.");
                    }
                })
                .setNeutralButton("Use detected", (d, w) -> setCorrection(deck, loaded, null))
                .setNegativeButton("Cancel", null).show();
    }

    private EditText number(String value, String hint) {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setHint(hint);
        field.setContentDescription(hint);
        field.setText(value);
        return field;
    }

    private static void scale(EditText field, double factor) {
        try {
            double value = Double.parseDouble(field.getText().toString()) * factor;
            field.setText(String.format(Locale.ROOT, "%.3f", value));
        } catch (NumberFormatException empty) {
            field.setText("120");
        }
    }

    private void setCorrection(Deck deck, Loaded loaded, BeatGrid grid) {
        if (deck.loaded != loaded) return;
        disk.execute(() -> {
            try {
                cache.saveCorrection(loaded.track().hash(), grid);
            } catch (IOException failure) {
                Log.w(TAG, "Correction not saved", failure);
                main.post(() -> status.setText("The correction could not be stored."));
            }
        });
        show(deck, new Loaded(loaded.track(), loaded.analysis(), grid));
        if (a.loaded == null || b.loaded == null) return;
        player.stop();
        plan = TransitionPlanner.propose(a.loaded.side(), b.loaded.side(), DEFAULT_BEATS);
        status.setText("Beats updated; the transition was set up again.");
        save();
        showPlan();
    }

    // ---- Transition ----

    private void edit(UnaryOperator<MixPlan> change) {
        MixPlan next = change.apply(plan);
        if (next.equals(plan)) {
            status.setText("That change does not fit these tracks.");
            return;
        }
        player.stop();
        plan = next;
        save();
        showPlan();
    }

    private void showPlan() {
        controls.setVisibility(View.VISIBLE);
        resume.setEnabled(plan.positionMs() > 0);
        planText.setText(String.format(Locale.ROOT,
                "B enters at %s from %s, over %.1f s\nSpeed of B %.3f×, %s fade", clock(plan.fadeStartMs()),
                clock(plan.cueMs()), plan.fadeMs() / 1000, plan.speedB(),
                plan.curve() == MixPlan.Curve.LINEAR ? "linear" : "equal-power"));
        a.waveform.setOverlap(plan.fadeStartMs(), plan.fadeEndMs());
        b.waveform.setOverlap(plan.cueMs(), new MixTimeline(plan).positionB(plan.fadeEndMs()));
        showPosition(plan.positionMs());
    }

    private void showPosition(double ms) {
        a.waveform.setPlayhead(ms < plan.fadeEndMs() ? ms : -1);
        b.waveform.setPlayhead(ms >= plan.fadeStartMs() ? new MixTimeline(plan).positionB(ms) : -1);
    }

    static String clock(double ms) {
        long tenths = Math.round(ms / 100);
        return String.format(Locale.ROOT, "%d:%04.1f", tenths / 600, tenths % 600 / 10.0);
    }

    private Future<?> save() {
        MixPlan current = plan;
        // Without both files loaded the plan on screen is the stored one.
        if (current == null || a.loaded == null || b.loaded == null) return null;
        lastSave = System.currentTimeMillis();
        return disk.submit(() -> {
            try {
                plans.save(current);
            } catch (IOException failure) {
                Log.w(TAG, "Plan not saved", failure);
                main.post(() -> status.setText("The transition could not be stored."));
            }
        });
    }

    private void chooseSaved() {
        List<MixPlan> saved = plans.list();
        if (saved.isEmpty()) {
            status.setText("No saved transitions yet.");
            return;
        }
        String[] names = new String[saved.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = saved.get(i).a().name() + " → " + saved.get(i).b().name();
        }
        new AlertDialog.Builder(this).setTitle("Saved transitions")
                .setItems(names, (d, which) -> open(saved.get(which)))
                .setNegativeButton("Cancel", null).show();
    }

    // ---- Playback ----

    private void play(double fromMs) {
        applyPolicy();
        if (policy == LoadPolicy.STOP) {
            status.setText("The phone is too hot to play.");
            return;
        }
        if (!player.start(plan, Math.max(0, fromMs))) {
            status.setText("Another app is using the audio output.");
            return;
        }
        status.setText("Playing.");
        main.post(playhead);
    }

    private final Runnable playhead = new Runnable() {
        @Override
        public void run() {
            if (!player.isPlaying()) return;
            plan = plan.withPosition(player.positionMs());
            showPosition(plan.positionMs());
            if (System.currentTimeMillis() - lastSave > SAVE_EVERY_MS) save();
            main.removeCallbacks(this);
            main.postDelayed(this, Math.max(33, policy.playheadIntervalMs));
        }
    };

    private void onPlaybackEnded(MixPlayer.End end, double positionMs, int underruns, Throwable failure) {
        Log.i(TAG, "playback " + end + ", underruns " + underruns);
        plan = plan.withPosition(end == MixPlayer.End.FINISHED ? 0 : positionMs);
        resume.setEnabled(plan.positionMs() > 0);
        showPosition(plan.positionMs());
        save();
        switch (end) {
            case STOPPED -> status.setText("Stopped at " + clock(positionMs) + ".");
            case FINISHED -> status.setText("The mix ended.");
            case INTERRUPTED -> status.setText("Paused by another app or an unplugged headset.");
            case FAILED -> {
                Log.w(TAG, "Playback failed", failure);
                // Find out which file is at fault and say so next to it.
                MixPlan current = plan;
                status.setText("Playback stopped: a file could not be read.");
                load(a, current.a().uri(), current.a().name());
                load(b, current.b().uri(), current.b().name());
            }
        }
    }

    private void applyPolicy() {
        LoadPolicy next = LoadPolicy.of(power.getCurrentThermalStatus(), power.isPowerSaveMode());
        LoadPolicy previous = policy;
        policy = next;
        if (next == LoadPolicy.STOP && previous != LoadPolicy.STOP) {
            player.stop();
            status.setText("The phone is too hot: playback and analysis stopped.");
        }
        if ((next == LoadPolicy.STOP) != (previous == LoadPolicy.STOP)) {
            // Restarting a load cancels it: hot, it waits; cool again, it runs.
            for (Deck deck : new Deck[]{a, b}) {
                if (deck.waiting != null) deck.waiting.run();
            }
        }
    }
}
