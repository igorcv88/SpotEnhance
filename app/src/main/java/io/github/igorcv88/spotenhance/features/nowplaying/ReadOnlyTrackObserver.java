package io.github.igorcv88.spotenhance.features.nowplaying;

import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;
import io.github.igorcv88.spotenhance.motion.ArtworkPalette;
import io.github.igorcv88.spotenhance.motion.VisualTrackState;

final class ReadOnlyTrackObserver {
    private int identity;
    private int generation;
    private VisualTrackState cached;

    VisualTrackState read(ImageView cover) {
        Drawable image = cover == null ? null : cover.getDrawable();
        int id = System.identityHashCode(image);
        int version = image instanceof ColorDrawable c ? c.getColor() : 0;
        if (image instanceof BitmapDrawable b && b.getBitmap() != null) {
            if (b.getBitmap().isRecycled()) return null;
            version = b.getBitmap().getGenerationId();
        }
        if (identity != id || generation != version) {
            cached = ArtworkPalette.read(image);
            identity = id;
            generation = version;
        }
        return cached;
    }
}
