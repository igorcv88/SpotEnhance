package io.github.igorcv88.localmixlab.mix;

/** Gains, speed and source positions of a plan at any point of A's timeline. */
public final class MixTimeline {
    /** After the overlap B returns to its own tempo over this time. */
    static final double RAMP_MS = 8000;

    private final MixPlan plan;

    public MixTimeline(MixPlan plan) {
        this.plan = plan;
    }

    private double progress(double ms) {
        return Math.max(0, Math.min(1, (ms - plan.fadeStartMs()) / plan.fadeMs()));
    }

    double gainA(double ms) {
        double t = progress(ms);
        return plan.curve() == MixPlan.Curve.LINEAR ? 1 - t : Math.cos(t * Math.PI / 2);
    }

    double gainB(double ms) {
        double t = progress(ms);
        return plan.curve() == MixPlan.Curve.LINEAR ? t : Math.sin(t * Math.PI / 2);
    }

    double speedB(double ms) {
        double ramp = Math.max(0, Math.min(1, (ms - plan.fadeEndMs()) / RAMP_MS));
        return plan.speedB() + (1 - plan.speedB()) * ramp;
    }

    /** Position inside B, the integral of {@link #speedB}. */
    public double positionB(double ms) {
        double matched = Math.max(0, ms - plan.fadeStartMs());
        double ramped = Math.max(0, Math.min(RAMP_MS, ms - plan.fadeEndMs()));
        double after = Math.max(0, ms - plan.fadeEndMs() - RAMP_MS);
        double gain = 1 - plan.speedB();
        return plan.cueMs() + plan.speedB() * matched + gain * ramped * ramped / (2 * RAMP_MS) + gain * after;
    }
}
