package io.github.igorcv88.spotenhance.features.mix;

import android.app.AndroidAppHelper;
import android.content.ContentUris;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Function;

import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;

/** Covers in full size out of local files; Spotify itself only shows a small copy of them. */
public final class LocalCovers {
    private static final int KEPT = 3;
    private static final int MAX_SIZE = 1440;
    public static final LocalCovers SHARED = new LocalCovers(LocalCovers::load, Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "se-local-covers");
        thread.setDaemon(true);
        return thread;
    }));

    private final Function<String, Bitmap> loader;
    private final Executor executor;
    /** By track; null marks one that is being read or has no cover. */
    private final Map<String, Bitmap> covers = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
            return size() > KEPT;
        }
    };
    private volatile int version;

    LocalCovers(Function<String, Bitmap> loader, Executor executor) {
        this.loader = loader;
        this.executor = executor;
    }

    /** Names a track that is or will soon be on screen. */
    void want(String uri) {
        if (!LocalUris.isLocal(uri)) return;
        synchronized (covers) {
            if (covers.containsKey(uri)) {
                covers.get(uri);
                return;
            }
            covers.put(uri, null);
        }
        executor.execute(() -> {
            Bitmap cover = loader.apply(uri);
            if (cover == null) return;
            synchronized (covers) {
                covers.put(uri, cover);
                version++;
            }
        });
    }

    /** Changes whenever there is another cover. */
    public int version() {
        return version;
    }

    public List<Bitmap> all() {
        synchronized (covers) {
            List<Bitmap> found = new ArrayList<>(covers.values());
            found.removeIf(java.util.Objects::isNull);
            return found;
        }
    }

    private static Bitmap load(String uri) {
        Context context = AndroidAppHelper.currentApplication();
        try (MediaMetadataRetriever file = new MediaMetadataRetriever()) {
            LocalFileMatcher.Candidate match = LocalFileAnalyzer.find(context, uri);
            if (match == null) return null;
            file.setDataSource(context, ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, match.id()));
            return decode(file.getEmbeddedPicture());
        } catch (Exception | OutOfMemoryError failure) {
            ModuleLog.info("Player: cover of a local file not read: " + failure.getClass().getSimpleName());
            return null;
        }
    }

    static Bitmap decode(byte[] picture) {
        if (picture == null) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(picture, 0, picture.length, options);
        options.inSampleSize = 1;
        while (Math.min(options.outWidth, options.outHeight) / options.inSampleSize > MAX_SIZE) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(picture, 0, picture.length, options);
    }
}
