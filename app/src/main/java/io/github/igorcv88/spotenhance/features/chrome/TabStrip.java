package io.github.igorcv88.spotenhance.features.chrome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.ViewGroup;

/**
 * Finds the selected tab of a navigation bar that is drawn without views. Spotify paints the selected
 * tab white and the others grey, so the brightest group of columns is the selected one.
 *
 * @param count number of tabs
 * @param selected index of the selected tab, from the left
 */
record TabStrip(int count, int selected) {
    private static final float SCALE = 0.5f;
    private static final int VISIBLE = 48;
    /** White against Spotify's grey is 255 to 179. */
    private static final float BRIGHTER = 1.12f;
    private static final float GAP_DP = 12f;

    /** Draws only the children, so the glass behind them does not count. Returns null when unclear. */
    static TabStrip read(ViewGroup bar, float density) {
        int width = Math.round(bar.getWidth() * SCALE);
        int height = Math.round(bar.getHeight() * SCALE);
        if (width <= 0 || height <= 0) return null;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bitmap);
            canvas.scale(SCALE, SCALE);
            for (int i = 0; i < bar.getChildCount(); i++) {
                int save = canvas.save();
                canvas.translate(bar.getChildAt(i).getLeft(), bar.getChildAt(i).getTop());
                bar.getChildAt(i).draw(canvas);
                canvas.restoreToCount(save);
            }
            int[] pixels = new int[width * height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
            return find(columns(pixels, width), Math.round(GAP_DP * density * SCALE));
        } finally {
            bitmap.recycle();
        }
    }

    private static int[] columns(int[] pixels, int width) {
        int[] columns = new int[width];
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int light = ((p >> 16 & 255) * 3 + (p >> 8 & 255) * 6 + (p & 255)) / 10 * (p >>> 24) / 255;
            columns[i % width] = Math.max(columns[i % width], light);
        }
        return columns;
    }

    /** @param gap empty columns that separate two tabs; words of one label are closer together */
    static TabStrip find(int[] columns, int gap) {
        int count = 0;
        int best = 0;
        int second = 0;
        int selected = -1;
        int peak = 0;
        int empty = gap;
        for (int x = 0; x <= columns.length + gap; x++) {
            int light = x < columns.length ? columns[x] : 0;
            if (light >= VISIBLE) {
                if (empty >= gap) count++;
                empty = 0;
                peak = Math.max(peak, light);
            } else if (++empty == gap && peak > 0) {
                if (peak > best) {
                    second = best;
                    best = peak;
                    selected = count - 1;
                } else {
                    second = Math.max(second, peak);
                }
                peak = 0;
            }
        }
        return count >= 2 && count <= 6 && best > second * BRIGHTER ? new TabStrip(count, selected) : null;
    }
}
