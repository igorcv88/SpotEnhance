package io.github.igorcv88.spotenhance.features.nowplaying;

import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Turns covers the host already shows into {@link PlayerArtwork}, each once and in the background. */
final class ArtworkReader {
    private static final int KEPT = 4;

    private final Executor worker;
    private final Executor poster;
    private final Runnable ready;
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
        this.worker = worker;
        this.poster = poster;
        this.ready = ready;
    }

    /** Returns null while the cover is not loaded or not read yet. */
    PlayerArtwork read(ImageView cover) {
        Bitmap bitmap = bitmapOf(cover);
        if (bitmap == null) return null;
        if (!known.containsKey(bitmap)) {
            known.put(bitmap, null);
            worker.execute(() -> read(bitmap));
        }
        return known.get(bitmap);
    }

    static Bitmap bitmapOf(ImageView cover) {
        Drawable image = cover == null ? null : cover.getDrawable();
        // A crossfade keeps the layer it fades in last.
        while (image instanceof LayerDrawable layers && layers.getNumberOfLayers() > 0) {
            image = layers.getDrawable(layers.getNumberOfLayers() - 1);
        }
        Bitmap bitmap = image instanceof BitmapDrawable drawable ? drawable.getBitmap() : null;
        return bitmap == null || bitmap.isRecycled() ? null : bitmap;
    }

    private void read(Bitmap bitmap) {
        PlayerArtwork artwork = null;
        try {
            Bitmap readable = bitmap.copy(Bitmap.Config.ARGB_8888, false);
            // The host reuses the memory of software bitmaps for other covers, so those are kept as a copy.
            if (readable != null) {
                artwork = PlayerArtwork.of(bitmap.getConfig() == Bitmap.Config.HARDWARE ? bitmap : readable, readable);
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
