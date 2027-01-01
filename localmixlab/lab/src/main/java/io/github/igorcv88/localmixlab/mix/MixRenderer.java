package io.github.igorcv88.localmixlab.mix;

import java.io.Closeable;
import java.io.IOException;

import io.github.igorcv88.localmixlab.audio.PcmStream;

/** Renders a plan to 48 kHz stereo PCM, opening each track only while it is needed. */
public final class MixRenderer implements Closeable {
    public static final int RATE = 48_000;
    /** cos + sin peaks at √2, so this fixed gain rules out clipping in the overlap. */
    private static final double HEADROOM = Math.sqrt(0.5) * Short.MAX_VALUE;
    /** B is opened ahead of its entry, while the output buffer still covers the delay. */
    private static final double OPEN_AHEAD_MS = 1500;

    @FunctionalInterface
    public interface Opener {
        PcmStream open(MixPlan.Track track, double startMs) throws IOException;
    }

    private final MixPlan plan;
    private final MixTimeline timeline;
    private final Opener opener;
    private final double startMs;
    private long frames;
    private VarispeedReader a;
    private VarispeedReader b;
    private boolean endedB;

    public MixRenderer(MixPlan plan, double startMs, Opener opener) {
        this.plan = plan;
        this.timeline = new MixTimeline(plan);
        this.startMs = Math.max(0, startMs);
        this.opener = opener;
    }

    public double positionMs() {
        return startMs + frames * 1000.0 / RATE;
    }

    /** Fills {@code out} with up to {@code count} stereo frames; 0 means the mix is over. */
    public int render(short[] out, int count) throws IOException {
        double now = positionMs();
        if (frames == 0 && now < plan.fadeEndMs()) {
            a = new VarispeedReader(opener.open(plan.a(), now), RATE);
        }
        if (b == null && now >= plan.fadeStartMs() - OPEN_AHEAD_MS) {
            b = new VarispeedReader(opener.open(plan.b(), timeline.positionB(now)), RATE);
        }
        for (int i = 0; i < count; i++) {
            double ms = positionMs();
            double left = 0, right = 0;
            if (a != null) {
                if (ms >= plan.fadeEndMs()) {
                    a.close();
                    a = null;
                } else {
                    a.advance(1);
                    double gain = timeline.gainA(ms);
                    left += gain * a.outLeft;
                    right += gain * a.outRight;
                }
            }
            if (b != null && ms >= plan.fadeStartMs() && !endedB) {
                endedB = !b.advance(timeline.speedB(ms));
                double gain = timeline.gainB(ms);
                left += gain * b.outLeft;
                right += gain * b.outRight;
            }
            if (endedB && a == null) return i;
            out[2 * i] = toPcm(left);
            out[2 * i + 1] = toPcm(right);
            frames++;
        }
        return count;
    }

    private static short toPcm(double value) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(value * HEADROOM)));
    }

    @Override
    public void close() {
        if (a != null) a.close();
        if (b != null) b.close();
        a = b = null;
        endedB = true;
    }
}
