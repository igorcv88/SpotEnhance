package io.github.igorcv88.spotenhance.features.nowplaying;

import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import io.github.igorcv88.spotenhance.motion.ArtworkPalette;
import io.github.igorcv88.spotenhance.motion.VisualTrackState;

/**
 * Turns the artwork the host already displays into a {@link VisualTrackState}. Software artwork is
 * sampled inline; GPU-resident ({@code HARDWARE}) artwork, which cannot be read directly, is copied
 * and sampled once per image on a background thread while the previous state stays on screen.
 */
final class ReadOnlyTrackObserver {
    private final Executor worker;
    private final Executor poster;
    private int identity;
    private int generation;
    private VisualTrackState cached;

    ReadOnlyTrackObserver() {
        this(backgroundWorker(), mainPoster());
    }

    ReadOnlyTrackObserver(Executor worker, Executor poster) {
        this.worker = worker;
        this.poster = poster;
    }

    VisualTrackState read(ImageView cover) {
        Drawable image = ArtworkPalette.visibleLayer(cover == null ? null : cover.getDrawable());
        int id = System.identityHashCode(image);
        int version = image instanceof ColorDrawable c ? c.getColor() : 0;
        Bitmap bitmap = image instanceof BitmapDrawable b ? b.getBitmap() : null;
        if (bitmap != null) {
            if (bitmap.isRecycled()) return null;
            version = bitmap.getGenerationId();
        }
        if (identity == id && generation == version) return cached;
        identity = id;
        generation = version;
        if (bitmap != null && bitmap.getConfig() == Bitmap.Config.HARDWARE) {
            sample(cover, bitmap, id, version);
        } else {
            cached = ArtworkPalette.read(image);
        }
        return cached;
    }

    private void sample(ImageView cover, Bitmap hardware, int id, int version) {
        worker.execute(() -> {
            VisualTrackState state = null;
            try {
                Bitmap copy = hardware.copy(Bitmap.Config.ARGB_8888, false);
                if (copy != null) {
                    state = ArtworkPalette.readBitmap(copy);
                    copy.recycle();
                }
            } catch (RuntimeException | OutOfMemoryError unreadable) {
                // The host may recycle or withhold the bitmap; keep the native background.
            }
            VisualTrackState result = state;
            poster.execute(() -> {
                if (identity != id || generation != version) return;
                cached = result;
                cover.invalidate();
            });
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

    private static Executor mainPoster() {
        Handler handler = new Handler(Looper.getMainLooper());
        return handler::post;
    }
}
