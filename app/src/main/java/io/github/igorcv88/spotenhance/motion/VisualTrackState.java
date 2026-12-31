package io.github.igorcv88.spotenhance.motion;

/** Visual identity only. Two tracks sharing artwork may have the same state. */
public record VisualTrackState(int identity, int generation, int tint) {}
