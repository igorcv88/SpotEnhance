package io.github.igorcv88.localmixlab;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.BooleanSupplier;

import io.github.igorcv88.localmixlab.analysis.AnalysisCache;
import io.github.igorcv88.localmixlab.analysis.BeatGrid;
import io.github.igorcv88.localmixlab.analysis.TrackAnalysis;
import io.github.igorcv88.localmixlab.analysis.TrackAnalyzer;
import io.github.igorcv88.localmixlab.audio.PcmStream;
import io.github.igorcv88.localmixlab.mix.MixPlan;
import io.github.igorcv88.localmixlab.mix.TransitionPlanner;

/** Hashes a picked file and returns its cached or fresh analysis. Call from a worker thread. */
public final class TrackLoader {

    /** Access to picked documents; the production version wraps {@code ContentResolver}. */
    public interface Files {
        InputStream bytes(String uri) throws IOException;
        PcmStream audio(String uri, double startMs) throws IOException;
        boolean isGranted(String uri);
    }

    public enum Status { READY, CANCELLED, MISSING, REVOKED, UNREADABLE }

    /** @param manual the user's grid, which wins over the detected one; may be {@code null} */
    public record Loaded(MixPlan.Track track, TrackAnalysis analysis, BeatGrid manual) {
        public BeatGrid grid() {
            return manual != null ? manual : analysis.grid();
        }

        public TransitionPlanner.Side side() {
            return new TransitionPlanner.Side(track, analysis.durationMs(), grid());
        }
    }

    public record Outcome(Status status, Loaded loaded) {}

    private final Files files;
    private final AnalysisCache cache;

    public TrackLoader(Files files, AnalysisCache cache) {
        this.files = files;
        this.cache = cache;
    }

    public Outcome load(String uri, String name, BooleanSupplier cancelled) {
        try {
            String hash;
            try (InputStream in = files.bytes(uri)) {
                hash = AnalysisCache.hash(in, cancelled);
            }
            if (hash == null) return new Outcome(Status.CANCELLED, null);
            TrackAnalysis analysis = cache.load(hash);
            if (analysis == null) {
                analysis = analyse(uri, cancelled);
                if (analysis == null) return new Outcome(Status.CANCELLED, null);
                cache.save(hash, analysis);
            }
            return new Outcome(Status.READY, new Loaded(
                    new MixPlan.Track(uri, name, hash), analysis, cache.loadCorrection(hash)));
        } catch (IOException | RuntimeException failure) {
            return new Outcome(classify(failure, files.isGranted(uri)), null);
        }
    }

    private TrackAnalysis analyse(String uri, BooleanSupplier cancelled) throws IOException {
        try (PcmStream audio = files.audio(uri, 0)) {
            TrackAnalyzer analyzer = new TrackAnalyzer(audio.sampleRate());
            float[] samples = new float[2 * 4096];
            for (int n; (n = audio.read(samples, 4096)) >= 0; ) {
                if (cancelled.getAsBoolean()) return null;
                for (int i = 0; i < n; i++) samples[i] = (samples[2 * i] + samples[2 * i + 1]) / 2;
                analyzer.add(samples, n);
            }
            TrackAnalysis analysis = analyzer.finish();
            if (analysis.durationMs() <= 0) throw new IOException("Empty audio");
            return analysis;
        }
    }

    /** Providers report a deleted file and a withdrawn grant alike; the grant list tells them apart. */
    public static Status classify(Throwable failure, boolean granted) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof SecurityException || t instanceof FileNotFoundException) {
                return granted ? Status.MISSING : Status.REVOKED;
            }
        }
        return Status.UNREADABLE;
    }
}
