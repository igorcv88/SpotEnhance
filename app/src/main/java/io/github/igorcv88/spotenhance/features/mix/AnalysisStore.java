package io.github.igorcv88.spotenhance.features.mix;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.function.Supplier;

/** Keeps analyses in Spotify's private files, so that each local track is analysed only once. */
final class AnalysisStore {
    /** Raise it whenever the analysis gives other results. */
    private static final int VERSION = 4;
    private static final int MAX_ITEMS = 1 << 20;

    private final Supplier<File> folder;

    AnalysisStore(Supplier<File> folder) {
        this.folder = folder;
    }

    /**
     * @param expectedBpm tempo the analysis has to be based on, or 0 for any
     * @return null when there is no usable analysis
     */
    TrackAnalysis load(String uri, double expectedBpm) {
        File file = file(uri);
        if (file == null || !file.isFile()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (in.readInt() != VERSION || !in.readUTF().equals(uri)) return null;
            double based = in.readDouble();
            if (expectedBpm > 0 && Math.abs(based - expectedBpm) > 0.01) return null;
            double duration = in.readDouble();
            BeatGrid grid = in.readBoolean() ? new BeatGrid(in.readDouble(), in.readDouble(), in.readDouble()) : null;
            String camelot = in.readBoolean() ? in.readUTF() : null;
            int downbeat = in.readInt();
            int bucket = in.readInt();
            byte[] low = bytes(in);
            byte[] mid = bytes(in);
            byte[] high = bytes(in);
            double[] beats = in.readBoolean() ? new double[size(in)] : null;
            for (int i = 0; beats != null && i < beats.length; i++) beats[i] = in.readDouble();
            return new TrackAnalysis(duration, grid, camelot, downbeat, bucket, low, mid, high, beats);
        } catch (IOException | IllegalArgumentException damaged) {
            // It is analysed again and written anew.
            return null;
        }
    }

    void save(String uri, double expectedBpm, TrackAnalysis analysis) throws IOException {
        File file = file(uri);
        if (file == null) throw new IOException("no private folder");
        File parent = file.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("folder not created");
        File fresh = new File(file.getPath() + ".new");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(fresh)))) {
            out.writeInt(VERSION);
            out.writeUTF(uri);
            out.writeDouble(expectedBpm);
            out.writeDouble(analysis.durationMs());
            BeatGrid grid = analysis.grid();
            out.writeBoolean(grid != null);
            if (grid != null) {
                out.writeDouble(grid.bpm());
                out.writeDouble(grid.firstBeatMs());
                out.writeDouble(grid.confidence());
            }
            out.writeBoolean(analysis.camelot() != null);
            if (analysis.camelot() != null) out.writeUTF(analysis.camelot());
            out.writeInt(analysis.downbeat());
            out.writeInt(analysis.bucketMs());
            for (byte[] band : new byte[][]{analysis.low(), analysis.mid(), analysis.high()}) {
                out.writeInt(band.length);
                out.write(band);
            }
            double[] beats = analysis.beatsMs();
            out.writeBoolean(beats != null);
            if (beats != null) {
                out.writeInt(beats.length);
                for (double beat : beats) out.writeDouble(beat);
            }
        }
        Files.move(fresh.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private File file(String uri) {
        File parent = folder.get();
        return parent == null ? null
                : new File(parent, UUID.nameUUIDFromBytes(uri.getBytes(StandardCharsets.UTF_8)).toString());
    }

    private static int size(DataInputStream in) throws IOException {
        int size = in.readInt();
        if (size < 0 || size > MAX_ITEMS) throw new IOException("damaged");
        return size;
    }

    private static byte[] bytes(DataInputStream in) throws IOException {
        byte[] data = new byte[size(in)];
        in.readFully(data);
        return data;
    }
}
