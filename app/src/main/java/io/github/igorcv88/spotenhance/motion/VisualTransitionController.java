package io.github.igorcv88.spotenhance.motion;

import android.animation.ValueAnimator;
import android.graphics.drawable.ColorDrawable;

public final class VisualTransitionController {
    private final TransitionEpoch epochs = new TransitionEpoch();
    private final ColorDrawable tint = new ColorDrawable(0);
    private ValueAnimator animator;

    public ColorDrawable overlay() { return tint; }

    public void apply(VisualTrackState next, boolean video, boolean enabled, int duration) {
        if (video) next = null;
        boolean changed = epochs.update(next);
        if (!changed && (enabled || animator == null)) return;
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        if (next == null || !enabled) {
            tint.setColor(next == null ? 0 : next.tint());
            return;
        }
        long token = epochs.value();
        animator = ValueAnimator.ofArgb(tint.getColor(), next.tint());
        animator.setDuration(Math.max(180, Math.min(320, duration)));
        animator.addUpdateListener(frame -> {
            if (epochs.value() == token) tint.setColor((int) frame.getAnimatedValue());
        });
        animator.start();
    }
}
