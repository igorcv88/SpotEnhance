package io.github.igorcv88.spotenhance.telemetry;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.SystemClock;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;

/**
 * Writes what every thread of Spotify is doing to a file that adb can read. Asked for with
 * {@code am broadcast -a io.github.igorcv88.spotenhance.THREADS -p com.spotify.music}, or by itself when our
 * own code holds one of Spotify's threads for too long.
 */
public final class ThreadReport {
    static final String ACTION = "io.github.igorcv88.spotenhance.THREADS";
    private static final long TOO_LONG_MS = 2000;
    private static final long PAUSE_MS = 20_000;
    private static final int KEPT_REPORTS = 12;

    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "thread-report");
        thread.setDaemon(true);
        return thread;
    });
    private static final AtomicLong LAST = new AtomicLong(-PAUSE_MS);
    private static volatile File folder;

    private ThreadReport() {}

    public static void install(Context context) {
        folder = context.getExternalFilesDir("spotenhance-threads");
        // Only the system and adb hold this permission.
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiver, Intent intent) {
                WORKER.execute(() -> write("asked"));
            }
        }, new IntentFilter(ACTION), Manifest.permission.DUMP, null, Context.RECEIVER_EXPORTED);
    }

    /** Starts watching a call that holds the current thread; cancel the result when the call is over. */
    public static ScheduledFuture<?> watch(String what) {
        String thread = Thread.currentThread().getName();
        return WORKER.schedule(() -> {
            long now = SystemClock.elapsedRealtime();
            long last = LAST.get();
            if (now - last >= PAUSE_MS && LAST.compareAndSet(last, now)) write(what + " holds " + thread);
        }, TOO_LONG_MS, TimeUnit.MILLISECONDS);
    }

    private static void write(String reason) {
        File target = folder;
        if (target == null) return;
        try {
            File[] old = target.listFiles();
            if (old != null && old.length >= KEPT_REPORTS) {
                java.util.Arrays.sort(old);
                Files.deleteIfExists(old[0].toPath());
            }
            File file = new File(target, System.currentTimeMillis() + ".txt");
            Files.write(file.toPath(), describe(reason, Thread.getAllStackTraces()).getBytes(StandardCharsets.UTF_8));
            ModuleLog.info("Threads: " + reason + ", written to " + file.getName());
        } catch (IOException | RuntimeException failure) {
            ModuleLog.error("Threads not written", failure);
        }
    }

    static String describe(String reason, Map<Thread, StackTraceElement[]> threads) {
        Map<String, String> sorted = new TreeMap<>();
        threads.forEach((thread, stack) -> {
            StringBuilder lines = new StringBuilder(thread.getName()).append(" [").append(thread.getState()).append("]\n");
            for (StackTraceElement element : stack) lines.append("    ").append(element).append('\n');
            sorted.put(thread.getName() + '#' + thread.getId(), lines.toString());
        });
        return reason + "\n\n" + String.join("\n", sorted.values());
    }
}
