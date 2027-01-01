package io.github.igorcv88.spotenhance.features.nowplaying;

import android.graphics.Bitmap;

/**
 * A cover as the player shows it.
 *
 * @param image the host's own bitmap, possibly only readable by the GPU
 * @param soft tiny blurred copy that fills the screen behind the controls
 * @param colours the pixels of {@code soft}
 * @param rounded whether the host has cut off the corners
 * @param original whether it comes from the file instead of the host's smaller copy
 */
record PlayerArtwork(Bitmap image, Bitmap soft, int[] colours, boolean rounded, boolean original) {
    static final int SOFT_SIZE = 24;
    private static final int SAME = 6;

    /** Takes a software bitmap. */
    static PlayerArtwork of(Bitmap image, Bitmap readable) {
        return of(image, readable, false);
    }

    static PlayerArtwork of(Bitmap image, Bitmap readable, boolean original) {
        boolean rounded = readable.getPixel(0, 0) >>> 24 < 250;
        int size = SOFT_SIZE;
        Bitmap small = readable;
        // Halving keeps every pixel in the mean; one big step would pick single pixels.
        while (small.getWidth() > size * 2 && small.getHeight() > size * 2) {
            small = Bitmap.createScaledBitmap(small, small.getWidth() / 2, small.getHeight() / 2, true);
        }
        int[] pixels = new int[size * size];
        Bitmap.createScaledBitmap(small, size, size, true).getPixels(pixels, 0, size, 0, 0, size, size);
        for (int pass = 0; pass < 3; pass++) pixels = blur(pixels, size);
        return new PlayerArtwork(image, Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888), pixels,
                rounded, original);
    }

    /** The same cover can arrive as another bitmap, for example from the next page of the carousel. */
    boolean looksLike(PlayerArtwork other) {
        if (other == null) return false;
        return other.image == image || difference(other) < SAME;
    }

    /** Mean difference per colour channel. */
    int difference(PlayerArtwork other) {
        long difference = 0;
        for (int i = 0; i < colours.length; i++) {
            for (int shift = 0; shift <= 16; shift += 8) {
                difference += Math.abs((colours[i] >> shift & 255) - (other.colours[i] >> shift & 255));
            }
        }
        return (int) (difference / (3 * SOFT_SIZE * SOFT_SIZE));
    }

    private static int[] blur(int[] in, int size) {
        int[] out = new int[in.length];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int r = 0;
                int g = 0;
                int b = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int p = in[Math.max(0, Math.min(size - 1, y + dy)) * size + Math.max(0, Math.min(size - 1, x + dx))];
                        r += p >> 16 & 255;
                        g += p >> 8 & 255;
                        b += p & 255;
                    }
                }
                out[y * size + x] = 0xFF000000 | r / 9 << 16 | g / 9 << 8 | b / 9;
            }
        }
        return out;
    }
}
