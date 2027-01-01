package io.github.igorcv88.spotenhance.features.mix;

import android.content.ContentUris;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import io.github.igorcv88.spotenhance.features.library.LibraryCopier;

/** Finds a local track through the media library, which Spotify may already read, and decodes it. */
final class LocalFileAnalyzer {
    private static final String[] COLUMNS = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DURATION};
    private static final int BLOCK = 4096;

    private LocalFileAnalyzer() {}

    /** @param expectedBpm Spotify's tempo of the same music, or 0 */
    static TrackAnalysis analyze(Context context, String uri, double expectedBpm) throws IOException {
        List<LocalFileMatcher.Candidate> files = files(context);
        LocalFileMatcher.Candidate file = LocalFileMatcher.find(uri, files);
        if (file == null) throw new FileNotFoundException("no single match among " + files.size() + " audio files");
        Uri content = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, file.id());
        AssetFileDescriptor descriptor = context.getContentResolver().openAssetFileDescriptor(content, "r");
        if (descriptor == null) throw new FileNotFoundException("file not readable");
        try (PcmDecoder decoder = PcmDecoder.open(descriptor, 0)) {
            TrackAnalyzer analyzer = new TrackAnalyzer(decoder.sampleRate(), expectedBpm);
            float[] stereo = new float[2 * BLOCK];
            float[] mono = new float[BLOCK];
            for (int count; (count = decoder.read(stereo, BLOCK)) >= 0; ) {
                for (int i = 0; i < count; i++) mono[i] = (stereo[2 * i] + stereo[2 * i + 1]) / 2;
                analyzer.add(mono, count);
            }
            return analyzer.finish();
        }
    }

    /** Returns the file of a local track, or null when there is not exactly one. */
    static LocalFileMatcher.Candidate find(Context context, String uri) {
        return LocalFileMatcher.find(uri, files(context));
    }

    /** Whether the track is a copy made by "Adjust library". */
    static boolean isCopy(Context context, String uri) {
        LocalFileMatcher.Candidate file = LocalFileMatcher.find(uri, files(context));
        if (file == null) return false;
        Uri content = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, file.id());
        try (Cursor row = context.getContentResolver().query(content,
                new String[]{MediaStore.Audio.Media.RELATIVE_PATH}, null, null, null)) {
            return row != null && row.moveToFirst() && LibraryCopier.FOLDER.equals(row.getString(0));
        }
    }

    private static List<LocalFileMatcher.Candidate> files(Context context) {
        List<LocalFileMatcher.Candidate> files = new ArrayList<>();
        try (Cursor rows = context.getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, COLUMNS, null, null, null)) {
            while (rows != null && rows.moveToNext()) {
                files.add(new LocalFileMatcher.Candidate(rows.getLong(0), rows.getString(1), rows.getString(2),
                        rows.getString(3), rows.getLong(4)));
            }
        }
        return files;
    }
}
