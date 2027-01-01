package io.github.igorcv88.spotenhance.features.nowplaying;

import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import io.github.igorcv88.spotenhance.features.mix.LocalCovers;

/** Turns covers the host already shows into {@link PlayerArtwork}, each once and in the background. */
final class ArtworkReader {
    private static final int KEPT = 4;
    private static final int DEPTH = 4;
    /** The host's copy of a cover is small and has rounded corners. */
    private static final int SAME_COVER = 12;

    private final Executor worker;
    private final Executor poster;
    private final Runnable ready;
    private final LocalCovers originals;
    private int version;
    /** By bitmap; null marks one that is being read or cannot be read. */
    private final Map<Bitmap, PlayerArtwork> known = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Bitmap, PlayerArtwork> eldest) {
            return size() > KEPT;
        }
    };

    /** @param ready called on the main thread whenever another cover can be read */
    ArtworkReader(Runnable ready) {
        this(backgroundWorker(), new Handler(Looper.getMainLooper())::post, ready);
    }

    ArtworkReader(Executor worker, Executor poster, Runnable ready) {
        this(worker, poster, ready, LocalCovers.SHARED);
    }

    ArtworkReader(Executor worker, Executor poster, Runnable ready, LocalCovers originals) {
        this.originals = originals;
        this.worker = worker;
        this.poster = poster;
        this.ready = ready;
    }

    /** Returns null while the cover is not loaded or not read yet. */
    PlayerArtwork read(ImageView cover) {
        Bitmap bitmap = bitmapOf(cover);
        if (bitmap == null) return null;
        if (version != originals.version()) {
            version = originals.version();
            // What was read before may now have an original.
            for (Map.Entry<Bitmap, PlayerArtwork> entry : known.entrySet()) {
                if (entry.getValue() != null && !entry.getValue().original()) worker.execute(() -> read(entry.getKey()));
            }
        }
        if (!known.containsKey(bitmap)) {
            known.put(bitmap, null);
            worker.execute(() -> read(bitmap));
        }
        return known.get(bitmap);
    }

    static Bitmap bitmapOf(ImageView cover) {
        Bitmap bitmap = cover == null ? null : bitmapOf(cover.getDrawable(), DEPTH);
        return bitmap == null || bitmap.isRecycled() ? null : bitmap;
    }

    private static Bitmap bitmapOf(Drawable image, int depth) {
        if (image == null || depth == 0) return null;
        if (image instanceof BitmapDrawable drawable) return drawable.getBitmap();
        // A crossfade keeps the layer it fades in last.
        if (image instanceof LayerDrawable layers) {
            return layers.getNumberOfLayers() == 0 ? null
                    : bitmapOf(layers.getDrawable(layers.getNumberOfLayers() - 1), depth - 1);
        }
        if (image instanceof DrawableWrapper wrapper) return bitmapOf(wrapper.getDrawable(), depth - 1);
        if (image.getClass().getName().startsWith("android.")) return null;
        // The host's image loader wraps a freshly loaded cover in a fade of its own; its first field is the new image.
        for (Field field : image.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            try {
                field.setAccessible(true);
                Object inner = field.get(image);
                if (inner instanceof Bitmap bitmap) return bitmap;
                if (inner instanceof Drawable next && !(inner instanceof ColorDrawable)) {
                    Bitmap found = bitmapOf(next, depth - 1);
                    if (found != null) return found;
                }
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                // Another field may do.
            }
        }
        return null;
    }

    private void read(Bitmap bitmap) {
        PlayerArtwork artwork = null;
        try {
            Bitmap readable = bitmap.copy(Bitmap.Config.ARGB_8888, false);
            // The host reuses the memory of software bitmaps for other covers, so those are kept as a copy.
            if (readable != null) {
                artwork = PlayerArtwork.of(bitmap.getConfig() == Bitmap.Config.HARDWARE ? bitmap : readable, readable);
                PlayerArtwork best = null;
                for (Bitmap original : originals.all()) {
                    PlayerArtwork candidate = PlayerArtwork.of(original, original, true);
                    int difference = candidate.difference(artwork);
                    if (difference < SAME_COVER && (best == null || difference < best.difference(artwork))) best = candidate;
                }
                if (best != null) artwork = best;
            }
        } catch (RuntimeException | OutOfMemoryError unreadable) {
            // The host may recycle or withhold the bitmap; the native player stays.
        }
        PlayerArtwork result = artwork;
        poster.execute(() -> {
            if (result == null || !known.containsKey(bitmap)) return;
            known.put(bitmap, result);
            ready.run();
        });
    }

    private static Executor backgroundWorker() {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), task -> {
                    Thread thread = new Thread(task, "se-artwork");
                    thread.setPriority(Thread.MIN_PRIORITY);
                    return thread;
                });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }
}
