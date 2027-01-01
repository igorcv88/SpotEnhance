package io.github.igorcv88.spotenhance.features.mix;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Analyses each local track once, in the background, when the editor first asks about it. */
final class LocalAnalyses {
    interface Analyzer {
        /** @param expectedBpm tempo known from elsewhere, or 0 */
        TrackAnalysis analyze(String uri, double expectedBpm) throws Exception;
    }

    private static final Pattern LOCAL_URI = Pattern.compile("spotify:local:[^:]*:[^:]*:[^:]*:\\d+");

    private final Map<String, FutureTask<TrackAnalysis>> tasks = new ConcurrentHashMap<>();
    private final Analyzer analyzer;
    private final Executor executor;
    private final Consumer<String> log;
    private final AnalysisStore store;
    private final Consumer<String> ready;
    private final ToDoubleFunction<String> tempo;

    LocalAnalyses(Analyzer analyzer, AnalysisStore store, Executor executor, Consumer<String> log) {
        this(analyzer, store, executor, log, uri -> 0, uri -> {});
    }

    /**
     * @param tempo asked in the background for the tempo known from elsewhere, or 0
     * @param ready told about each track whose work is over, also when it failed
     */
    LocalAnalyses(Analyzer analyzer, AnalysisStore store, Executor executor, Consumer<String> log,
            ToDoubleFunction<String> tempo, Consumer<String> ready) {
        this.tempo = tempo;
        this.ready = ready;
        this.store = store;
        this.analyzer = analyzer;
        this.executor = executor;
        this.log = log;
    }

    void start(String uri) {
        FutureTask<TrackAnalysis> task = new FutureTask<>(() -> analyze(uri)) {
            @Override
            protected void done() {
                ready.accept(uri);
            }
        };
        if (tasks.putIfAbsent(uri, task) == null) executor.execute(task);
    }

    /** True while a started track has no result yet. */
    boolean isPending(String uri) {
        FutureTask<TrackAnalysis> task = tasks.get(uri);
        return task != null && !task.isDone();
    }

    /** Starts every local track that an encoded request names. */
    void startMentioned(byte[] request) {
        Matcher uris = LOCAL_URI.matcher(new String(request, StandardCharsets.ISO_8859_1));
        while (uris.find()) start(uris.group());
    }

    /** Returns null when the track was not started, is not ready in time or could not be analysed. */
    TrackAnalysis get(String uri, long waitMs) {
        FutureTask<TrackAnalysis> task = tasks.get(uri);
        if (task == null) return null;
        try {
            return task.get(waitMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (TimeoutException | ExecutionException unavailable) {
            return null;
        }
    }

    private TrackAnalysis analyze(String uri) {
        long start = System.nanoTime();
        double expected = tempo.applyAsDouble(uri);
        TrackAnalysis known = store.load(uri, expected);
        if (known != null) return known;
        try {
            TrackAnalysis result = analyzer.analyze(uri, expected);
            BeatGrid grid = result.grid();
            log.accept("analysed in " + (System.nanoTime() - start) / 1_000_000 + " ms: "
                    + (grid == null ? "no beats" : grid + " downbeat=" + result.downbeat())
                    + ", key " + result.camelot() + ", " + result.low().length + " buckets of " + result.bucketMs() + " ms");
            try {
                store.save(uri, expected, result);
            } catch (java.io.IOException unsaved) {
                log.accept("analysis not kept: " + unsaved);
            }
            return result;
        } catch (Exception | LinkageError | OutOfMemoryError failure) {
            log.accept("analysis failed: " + failure);
            return null;
        }
    }
}
