package io.github.igorcv88.localmixlab.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import io.github.igorcv88.localmixlab.analysis.BeatGrid;
import io.github.igorcv88.localmixlab.analysis.TrackAnalysis;

/** Waveform overview with the overlap shaded, beats inside it and the playhead. */
final class WaveformView extends View {
    private final Paint wave = new Paint();
    private final Paint overlap = new Paint();
    private final Paint beat = new Paint();
    private final Paint head = new Paint();
    private TrackAnalysis analysis;
    private BeatGrid grid;
    private double fromMs;
    private double toMs;
    private double playheadMs = -1;
    private float[] lines = new float[0];

    WaveformView(Context context, int color) {
        super(context);
        float density = getResources().getDisplayMetrics().density;
        wave.setColor(color);
        overlap.setColor(0x33FFFFFF);
        beat.setColor(0x99FFFFFF);
        beat.setStrokeWidth(Math.max(1, density / 2));
        head.setColor(0xFFFFFFFF);
        head.setStrokeWidth(2 * density);
        setBackgroundColor(0xFF10161F);
    }

    void setTrack(TrackAnalysis next, BeatGrid nextGrid) {
        analysis = next;
        grid = nextGrid;
        buildLines();
        invalidate();
    }

    void setOverlap(double from, double to) {
        fromMs = from;
        toMs = to;
        invalidate();
    }

    /** Negative hides the playhead. */
    void setPlayhead(double ms) {
        if (ms == playheadMs) return;
        playheadMs = ms;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        buildLines();
    }

    private void buildLines() {
        int width = getWidth();
        if (analysis == null || width == 0 || analysis.peaks().length == 0) {
            lines = new float[0];
            return;
        }
        byte[] peaks = analysis.peaks();
        float middle = getHeight() / 2f;
        lines = new float[width * 4];
        for (int x = 0; x < width; x++) {
            int from = (int) ((long) x * peaks.length / width);
            int to = Math.max(from + 1, (int) ((long) (x + 1) * peaks.length / width));
            int peak = 0;
            for (int i = from; i < to; i++) peak = Math.max(peak, peaks[i] & 0xFF);
            float half = Math.max(0.5f, peak / 255f * middle);
            lines[4 * x] = lines[4 * x + 2] = x + 0.5f;
            lines[4 * x + 1] = middle - half;
            lines[4 * x + 3] = middle + half;
        }
    }

    private float x(double ms) {
        return (float) (ms / analysis.durationMs() * getWidth());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (analysis == null) return;
        canvas.drawLines(lines, wave);
        if (toMs > fromMs) {
            canvas.drawRect(x(fromMs), 0, x(toMs), getHeight(), overlap);
            if (grid != null) {
                for (long k = Math.max(0, grid.beatIndexAtOrBefore(fromMs)); grid.beatMs(k) <= toMs; k++) {
                    canvas.drawLine(x(grid.beatMs(k)), getHeight() * 0.8f, x(grid.beatMs(k)), getHeight(), beat);
                }
            }
        }
        if (playheadMs >= 0) canvas.drawLine(x(playheadMs), 0, x(playheadMs), getHeight(), head);
    }
}
