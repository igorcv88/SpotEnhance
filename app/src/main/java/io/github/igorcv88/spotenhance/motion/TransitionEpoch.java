package io.github.igorcv88.spotenhance.motion;

public final class TransitionEpoch {
    private VisualTrackState current;
    private long epoch;

    public boolean update(VisualTrackState next) {
        if (java.util.Objects.equals(current, next)) return false;
        current = next;
        epoch++;
        return true;
    }

    public long value() { return epoch; }
}
