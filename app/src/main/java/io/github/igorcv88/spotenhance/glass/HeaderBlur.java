package io.github.igorcv88.spotenhance.glass;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;

/** Crossfade the live scene into its blurred copy. The toolbar children draw afterwards. */
final class HeaderBlur {
    private final Paint mask = new Paint();
    private final Paint shade = new Paint();
    private RenderNode node;
    private int height;
    private float radius;

    HeaderBlur() {
        mask.setBlendMode(BlendMode.DST_IN);
    }

    void draw(Canvas canvas, Rect bounds, Rect window, SceneFrame frame, float density) {
        int w = bounds.width(), h = bounds.height();
        if (height != h) {
            height = h;
            mask.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0xff000000, 0xf5000000, 0x90000000, 0},
                    new float[]{0f, .36f, .74f, 1f}, Shader.TileMode.CLAMP));
            shade.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0xc0000000, 0x78000000, 0},
                    new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP));
        }
        int save = canvas.save();
        try {
            canvas.translate(bounds.left, bounds.top);
            if (frame != null && canvas.isHardwareAccelerated()) {
                if (node == null) node = new RenderNode("SpotEnhance header blur");
                float blur = 15f * density;
                if (radius != blur) {
                    node.setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP));
                    radius = blur;
                }
                Rect src = frame.captureWindowRect;
                node.setPosition(0, 0, src.width(), src.height());
                Canvas recording = node.beginRecording();
                try {
                    recording.drawRenderNode(frame.renderNode());
                } finally {
                    node.endRecording();
                }
                int layer = canvas.saveLayer(0, 0, w, h, null);
                canvas.clipRect(0, 0, w, h);
                int offset = canvas.save();
                canvas.translate(src.left - window.left, src.top - window.top);
                canvas.drawRenderNode(node);
                canvas.restoreToCount(offset);
                canvas.drawRect(0, 0, w, h, mask);
                canvas.restoreToCount(layer);
            }
            canvas.drawRect(0, 0, w, h, shade);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    void release() {
        if (node != null) node.discardDisplayList();
    }
}
