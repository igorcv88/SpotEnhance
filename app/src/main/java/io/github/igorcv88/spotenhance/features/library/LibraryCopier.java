package io.github.igorcv88.spotenhance.features.library;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

import io.github.igorcv88.spotenhance.features.mix.PcmDecoder;

/**
 * Makes a copy with 44.1 kHz of a music file, the only rate Spotify's mixer plays correctly.
 *
 * <p>The original is only read. The copy goes to the public music folder, where an app may create its
 * own files without any permission.</p>
 */
public final class LibraryCopier {
    public enum Outcome { COPIED, ALREADY_FITS, ALREADY_COPIED }

    static final int RATE = 44_100;
    public static final String FOLDER = Environment.DIRECTORY_MUSIC + "/SpotEnhance/";
    /** Spotify knows local files by their tags and length, so a copy needs a title of its own. */
    private static final String SUFFIX = " 44k";
    private static final int BLOCK_FRAMES = 8192;

    private final Context context;
    private final ContentResolver resolver;

    public LibraryCopier(Context context) {
        this.context = context.getApplicationContext();
        this.resolver = context.getContentResolver();
    }

    /** What to search the catalog for. */
    public String query(Uri source) {
        try {
            M4aTags tags = tags(source);
            return TrackMatch.query((tags.artist() == null ? "" : tags.artist() + " ") + tags.title());
        } catch (IOException unreadable) {
            return TrackMatch.query(displayName(source));
        }
    }

    /**
     * @param match the same music in the catalog, whose names the copy gets, or null to keep those of the file
     * @param cover cover of the match, or null to keep that of the file
     * @param progress receives percents
     */
    public Outcome copy(Uri source, TrackMatch match, byte[] cover, IntConsumer progress, BooleanSupplier cancelled)
            throws IOException {
        M4aTags own = tags(source);
        M4aTags tags = match == null ? own : official(own, match, cover);
        String name = fileName(match == null ? tags.title() : tags.artist() + " - " + tags.title());
        if (exists(name)) return Outcome.ALREADY_COPIED;
        File encoded = File.createTempFile("copy", ".m4a", context.getCacheDir());
        try {
            if (!encode(source, encoded, match != null, progress, cancelled)) return Outcome.ALREADY_FITS;
            publish(name, encoded, tags);
            // The copy made before the track was known; the user asked for official names on all copies.
            if (match != null) remove(fileName(own.title()));
            return Outcome.COPIED;
        } catch (RuntimeException failure) {
            throw new IOException("Conversion failed", failure);
        } finally {
            if (!encoded.delete()) encoded.deleteOnExit();
        }
    }

    public String displayName(Uri source) {
        try (Cursor row = resolver.query(source, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (row != null && row.moveToFirst() && row.getString(0) != null) return row.getString(0);
        } catch (RuntimeException unavailable) {
            // Only a label.
        }
        return "audio";
    }

    private boolean encode(Uri source, File target, boolean always, IntConsumer progress, BooleanSupplier cancelled)
            throws IOException {
        AssetFileDescriptor file = resolver.openAssetFileDescriptor(source, "r");
        if (file == null) throw new IOException("File not available");
        long expected = Math.max(1, duration(source));
        try (PcmDecoder decoder = PcmDecoder.open(file, 0)) {
            int rate = decoder.sampleRate();
            if (rate == RATE && !always) return false;
            Resampler resampler = new Resampler(rate, RATE);
            try (AacFile output = new AacFile(target, RATE)) {
                float[] block = new float[2 * BLOCK_FRAMES];
                long done = 0;
                for (int count; (count = decoder.read(block, BLOCK_FRAMES)) >= 0; ) {
                    if (cancelled.getAsBoolean()) throw new IOException("Cancelled");
                    output.write(resampler.process(block, count));
                    done += count;
                    progress.accept((int) Math.min(99, done * 100_000 / rate / expected));
                }
                output.write(resampler.finish());
                output.finish();
            }
            return true;
        }
    }

    private void publish(String name, File encoded, M4aTags tags) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri item = resolver.insert(collection(), values);
        if (item == null) throw new IOException("Music folder not available");
        try {
            try (OutputStream out = resolver.openOutputStream(item, "w")) {
                if (out == null) throw new IOException("Music folder not writable");
                tags.write(encoded, out);
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(item, ready, null, null);
        } catch (IOException | RuntimeException failure) {
            resolver.delete(item, null, null);
            throw failure;
        }
    }

    /** Only ever finds files that this app made, and only in its own folder. */
    private void remove(String name) {
        resolver.delete(collection(), MediaStore.MediaColumns.DISPLAY_NAME + "=? AND "
                + MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.OWNER_PACKAGE_NAME + "=?",
                new String[]{name, FOLDER, context.getPackageName()});
    }

    private boolean exists(String name) {
        try (Cursor rows = resolver.query(collection(), new String[]{MediaStore.MediaColumns._ID},
                MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                new String[]{name, FOLDER}, null)) {
            return rows != null && rows.getCount() > 0;
        }
    }

    private static Uri collection() {
        return MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }

    private M4aTags tags(Uri source) throws IOException {
        try (MediaMetadataRetriever reader = new MediaMetadataRetriever()) {
            reader.setDataSource(context, source);
            String title = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            return new M4aTags(title(title, displayName(source)),
                    reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM), reader.getEmbeddedPicture());
        } catch (RuntimeException unreadable) {
            throw new IOException("Not an audio file", unreadable);
        }
    }

    private long duration(Uri source) throws IOException {
        try (MediaMetadataRetriever reader = new MediaMetadataRetriever()) {
            reader.setDataSource(context, source);
            return Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
        } catch (RuntimeException unknown) {
            return 0;
        }
    }

    static M4aTags official(M4aTags own, TrackMatch match, byte[] cover) {
        // Original and copy must not end up with the same names.
        boolean same = own.title().equalsIgnoreCase(match.name() + SUFFIX) && match.artists().equalsIgnoreCase(own.artist());
        return new M4aTags(same ? match.name() + SUFFIX : match.name(), match.artists(), match.album(),
                cover == null ? own.cover() : cover);
    }

    static String title(String tag, String fileName) {
        int dot = fileName.lastIndexOf('.');
        String title = tag != null && !tag.isBlank() ? tag.strip() : dot > 0 ? fileName.substring(0, dot) : fileName;
        return title + SUFFIX;
    }

    static String fileName(String title) {
        String safe = title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        return (safe.length() > 120 ? safe.substring(0, 120).strip() : safe) + ".m4a";
    }
}
