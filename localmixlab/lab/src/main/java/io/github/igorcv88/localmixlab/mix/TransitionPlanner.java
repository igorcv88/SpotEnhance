package io.github.igorcv88.localmixlab.mix;

import io.github.igorcv88.localmixlab.analysis.BeatGrid;

/** Beat-aligned starting points and edits for a {@link MixPlan}. */
public final class TransitionPlanner {
    /** Varispeed changes pitch too; beyond 8 % it is obvious, so the tempo is left alone. */
    static final double MAX_STRETCH = 0.08;
    private static final double DEFAULT_BEAT_MS = 500;

    private TransitionPlanner() {}

    /** A track together with the grid in force (manual or detected, possibly {@code null}). */
    public record Side(MixPlan.Track track, double durationMs, BeatGrid grid) {
        double beatMs() {
            return grid == null ? DEFAULT_BEAT_MS : grid.periodMs();
        }
    }

    /** Ends A with a fade of {@code beats} beats, entering B on its first beat. */
    public static MixPlan propose(Side a, Side b, int beats) {
        double speed = matchSpeed(a.grid(), b.grid());
        double cue = b.grid() == null ? 0 : Math.min(b.grid().firstBeatMs(), b.durationMs() / 2);
        double fade = Math.min(beats * a.beatMs(),
                Math.min(a.durationMs(), (b.durationMs() - cue) / speed));
        fade = Math.max(MixPlan.MIN_FADE_MS, fade);
        double start = snapDown(a, Math.max(0, a.durationMs() - fade));
        return new MixPlan(a.track(), b.track(), start, fade, cue, speed,
                MixPlan.Curve.EQUAL_POWER, 0);
    }

    /** Speed that gives B the tempo of A, allowing half and double time, or 1 if too far. */
    public static double matchSpeed(BeatGrid a, BeatGrid b) {
        if (a == null || b == null) return 1;
        double best = a.bpm() / b.bpm();
        for (double candidate : new double[]{best / 2, best * 2}) {
            if (Math.abs(Math.log(candidate)) < Math.abs(Math.log(best))) best = candidate;
        }
        return Math.abs(best - 1) <= MAX_STRETCH ? best : 1;
    }

    /** Moves the entry of B by whole beats of A, staying inside A. */
    public static MixPlan moveStart(MixPlan plan, Side a, int beats) {
        double start = plan.fadeStartMs() + beats * a.beatMs();
        if (start < 0 || start + plan.fadeMs() > a.durationMs() + 1) return plan;
        return plan.withTransition(start, plan.fadeMs(), plan.cueMs());
    }

    /** Moves the cue of B by whole beats of B, leaving enough of B for the fade. */
    public static MixPlan moveCue(MixPlan plan, Side b, int beats) {
        double cue = plan.cueMs() + beats * b.beatMs();
        if (cue < 0 || cue + plan.fadeMs() * plan.speedB() > b.durationMs()) return plan;
        return plan.withTransition(plan.fadeStartMs(), plan.fadeMs(), cue);
    }

    /** Changes the length, moving the start earlier when A would end first. */
    public static MixPlan resize(MixPlan plan, Side a, Side b, int beats) {
        double fade = beats * a.beatMs();
        if (fade > a.durationMs() || plan.cueMs() + fade * plan.speedB() > b.durationMs()) return plan;
        double start = plan.fadeStartMs();
        if (start + fade > a.durationMs()) start = snapDown(a, a.durationMs() - fade);
        return plan.withTransition(start, fade, plan.cueMs());
    }

    private static double snapDown(Side a, double ms) {
        if (a.grid() == null) return ms;
        long beat = a.grid().beatIndexAtOrBefore(ms);
        return beat < 0 ? ms : a.grid().beatMs(beat);
    }
}
