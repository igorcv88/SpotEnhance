package io.github.igorcv88.localmixlab.analysis;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.function.BooleanSupplier;

import io.github.igorcv88.localmixlab.AtomicFiles;

/**
 * Analyses and manual corrections stored by the SHA-256 of the file's bytes, so a renamed or moved
 * file is recognised and an edited one is analysed again. Corrections live in their own file and
 * survive an analyzer upgrade.
 */
public final class AnalysisCache {
    /** Raise when {@link TrackAnalyzer} changes its results. */
    static final int ANALYZER_VERSION = 1;

    private final File directory;

    public AnalysisCache(File directory) {
        this.directory = directory;
    }

    /** SHA-256 in hex, or {@code null} when {@code cancelled} turned true. */
    public static String hash(InputStream in, BooleanSupplier cancelled) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) >= 0; ) {
                if (cancelled.getAsBoolean()) return null;
                digest.update(buffer, 0, n);
            }
            StringBuilder hex = new StringBuilder(64);
            for (byte b : digest.digest()) {
                hex.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public TrackAnalysis load(String hash) {
        File file = file(hash, ".analysis.json");
        try {
            JSONObject o = new JSONObject(AtomicFiles.read(file));
            if (o.getInt("version") != ANALYZER_VERSION) return null;
            return new TrackAnalysis(o.getDouble("durationMs"), grid(o.optJSONObject("grid")),
                    Base64.getDecoder().decode(o.getString("peaks")), o.getDouble("bucketMs"));
        } catch (IOException | JSONException | IllegalArgumentException missingOrDamaged) {
            return null;
        }
    }

    public void save(String hash, TrackAnalysis analysis) throws IOException {
        try {
            AtomicFiles.write(file(hash, ".analysis.json"), new JSONObject()
                    .put("version", ANALYZER_VERSION)
                    .put("durationMs", analysis.durationMs())
                    .put("grid", json(analysis.grid()))
                    .put("peaks", Base64.getEncoder().encodeToString(analysis.peaks()))
                    .put("bucketMs", analysis.bucketMs()).toString());
        } catch (JSONException invalid) {
            throw new IOException(invalid);
        }
    }

    /** The grid the user set for this content, or {@code null}. */
    public BeatGrid loadCorrection(String hash) {
        File file = file(hash, ".manual.json");
        try {
            return grid(new JSONObject(AtomicFiles.read(file)));
        } catch (IOException | JSONException | IllegalArgumentException missingOrDamaged) {
            return null;
        }
    }

    /** Stores a manual grid; {@code null} returns to the detected one. */
    public void saveCorrection(String hash, BeatGrid grid) throws IOException {
        File file = file(hash, ".manual.json");
        if (grid != null) {
            try {
                AtomicFiles.write(file, json(grid).toString());
            } catch (JSONException invalid) {
                throw new IOException(invalid);
            }
        } else if (file.exists() && !file.delete()) {
            throw new IOException("Could not remove the correction");
        }
    }

    private File file(String hash, String suffix) {
        if (!hash.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Not a SHA-256");
        return new File(directory, hash + suffix);
    }

    private static JSONObject json(BeatGrid grid) throws JSONException {
        return grid == null ? null : new JSONObject().put("bpm", grid.bpm())
                .put("firstBeatMs", grid.firstBeatMs()).put("confidence", grid.confidence());
    }

    private static BeatGrid grid(JSONObject o) throws JSONException {
        return o == null ? null : new BeatGrid(
                o.getDouble("bpm"), o.getDouble("firstBeatMs"), o.getDouble("confidence"));
    }
}
