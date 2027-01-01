package io.github.igorcv88.spotenhance.features.nowplaying;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.List;

import io.github.igorcv88.spotenhance.host.ViewTreeAdapter;

/**
 * The covers of the player's carousel.
 *
 * @param all every cover-sized image, also of the pages beside the screen
 * @param current the one in the middle of the screen, or null
 * @param next the one to its right, or null when that page is not laid out
 */
record PlayerCovers(List<ImageView> all, ImageView current, ImageView next) {
    /** Smaller images are icons and avatars. */
    private static final float MIN_WIDTH = 0.4f;

    static PlayerCovers find(View carousel, int screenWidth) {
        List<ImageView> all = new ArrayList<>();
        collect(carousel, screenWidth * MIN_WIDTH, all);
        ImageView current = null;
        ImageView next = null;
        int nearest = screenWidth / 2;
        int following = Integer.MAX_VALUE;
        for (ImageView cover : all) {
            Rect place = ViewTreeAdapter.computeWindowRect(cover);
            int distance = Math.abs(place.centerX() - screenWidth / 2);
            if (distance < nearest) {
                nearest = distance;
                current = cover;
            }
        }
        for (ImageView cover : all) {
            int centre = ViewTreeAdapter.computeWindowRect(cover).centerX();
            if (cover != current && centre >= screenWidth && centre < following) {
                following = centre;
                next = cover;
            }
        }
        return new PlayerCovers(all, current, next);
    }

    private static void collect(View view, float minWidth, List<ImageView> out) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        if (view instanceof ImageView image) {
            if (image.getWidth() >= minWidth && image.getHeight() >= minWidth) out.add(image);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), minWidth, out);
        }
    }
}
