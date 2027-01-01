package io.github.igorcv88.probe;

import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageReader;
import android.os.Looper;

import java.nio.ByteBuffer;
import java.util.Arrays;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.glass.*;

/** Off-screen run of the module's renderer on a real GPU. Touches no other app. */
public final class LensProbe {
    static final int W = 1440, H = 600;
    static final Rect LENS = new Rect(60, 150, 1380, 450);

    static Bitmap render(ImageReader reader, HardwareRenderer renderer, RenderNode root) {
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw();
        Image image = null;
        for (int i = 0; i < 200 && image == null; i++) {
            image = reader.acquireLatestImage();
            if (image == null) try { Thread.sleep(5); } catch (InterruptedException ignored) {}
        }
        if (image == null) throw new IllegalStateException("no frame produced");
        try (Image frame = image; HardwareBuffer buffer = frame.getHardwareBuffer()) {
            return Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB))
                    .copy(Bitmap.Config.ARGB_8888, false);
        }
    }

    /** Vertical black and white stripes: blur and displacement are easy to measure on them. */
    static void stripes(Canvas canvas) {
        canvas.drawColor(Color.BLACK);
        Paint white = new Paint();
        white.setColor(Color.WHITE);
        for (int x = 0; x < W; x += 80) canvas.drawRect(x, 0, x + 40, H, white);
    }

    static int contrast(Bitmap b, int y, int from, int to) {
        int min = 255, max = 0;
        for (int x = from; x < to; x++) {
            int v = Color.green(b.getPixel(x, y));
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        return max - min;
    }

    static long pct(long[] sorted, int n, int p) {
        return n == 0 ? -1 : sorted[Math.min(n - 1, (int) Math.ceil(p / 100.0 * n) - 1)] / 1000;
    }

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        new LensShader();
        System.out.println("shader_compile=ok chars=" + LensShader.SOURCE.length());

        ImageReader reader = ImageReader.newInstance(W, H, PixelFormat.RGBA_8888, 3,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
        HardwareRenderer renderer = new HardwareRenderer();
        renderer.setSurface(reader.getSurface());
        RenderNode root = new RenderNode("probe_root");
        root.setPosition(0, 0, W, H);
        renderer.setContentRoot(root);
        renderer.start();

        RenderNode backdrop = new RenderNode("probe_backdrop");
        backdrop.setPosition(0, 0, W, H);
        stripes(backdrop.beginRecording());
        backdrop.endRecording();
        SceneFrame scene = new SceneFrame(1L, 0L, new Rect(0, 0, W, H), W * H * 4L, backdrop);

        for (ConfigSnapshot.Style style : ConfigSnapshot.Style.values()) {
            for (ConfigSnapshot.LensProfile profile : ConfigSnapshot.LensProfile.values()) {
                ConfigSnapshot config = ConfigSnapshot.bootstrapDefault().toBuilder()
                        .effectsEnabled(true).style(style).lensProfile(profile).build();
                GlassMaterial material = GlassMaterial.fromConfig(
                        config, LENS.width(), LENS.height(), 72f, 3.75f, true);
                GlassRenderer glass = new GlassRenderer(new FeatureHealth());
                GlassRenderer.LensState state = glass.createLensState();
                RecordingCanvas canvas = root.beginRecording();
                canvas.drawRenderNode(backdrop);
                glass.render("probe", canvas, LENS, LENS, scene, material,
                        new float[]{72f, 72f, 72f, 72f}, state, 0L);
                root.endRecording();
                Bitmap out = render(reader, renderer, root);
                System.out.println("style=" + style + " profile=" + profile
                        + " blurPx=" + Math.round(material.blurPx)
                        + " contrast_outside=" + contrast(out, 60, 200, 1200)
                        + " contrast_inside=" + contrast(out, H / 2, 300, 1100)
                        + " lensBytes=" + GlassRenderer.lensBytes(material, LENS.width(), LENS.height()));
            }
        }

        ConfigSnapshot config = ConfigSnapshot.bootstrapDefault().toBuilder().effectsEnabled(true).build();
        for (int lenses : new int[]{0, 1, 3, 0, 1, 3, 0, 1, 3, 0, 1, 3, 0, 1, 3}) {
            GlassMaterial material = GlassMaterial.fromConfig(config, 1320, 150, 72f, 3.75f, true);
            GlassRenderer glass = new GlassRenderer(new FeatureHealth());
            GlassRenderer.LensState[] states = new GlassRenderer.LensState[lenses];
            for (int i = 0; i < lenses; i++) states[i] = glass.createLensState();
            long[] samples = new long[300];
            int produced = 0, dropped = 0;
            for (int f = -30; f < samples.length; f++) {
                RecordingCanvas canvas = root.beginRecording();
                canvas.translate(f % 7, 0);
                canvas.drawRenderNode(backdrop);
                for (int i = 0; i < lenses; i++) {
                    Rect r = new Rect(60, 20 + i * 190, 1380, 170 + i * 190);
                    glass.render("probe", canvas, r, r, scene, material,
                            new float[]{72f, 72f, 72f, 72f}, states[i], 0L);
                }
                root.endRecording();
                long start = System.nanoTime();
                int status = renderer.createRenderRequest()
                        .setVsyncTime(start).setWaitForPresent(true).syncAndDraw();
                Image image = null;
                while (image == null && System.nanoTime() - start < 100_000_000L) {
                    image = reader.acquireNextImage();
                }
                long elapsed = System.nanoTime() - start;
                if (image != null) image.close();
                if (f < 0) continue;
                if (image == null || status != HardwareRenderer.SYNC_OK) dropped++;
                else samples[produced++] = elapsed;
                // Pace like a 120 Hz display so the GPU clock is not inflated by a tight loop.
                Thread.sleep(8);
            }
            Arrays.sort(samples, 0, produced);
            System.out.println("lenses=" + lenses + " frames=" + produced + " dropped=" + dropped
                    + " p50_us=" + pct(samples, produced, 50) + " p95_us=" + pct(samples, produced, 95)
                    + " p99_us=" + pct(samples, produced, 99));
        }
        renderer.destroy();
        System.exit(0);
    }
}
