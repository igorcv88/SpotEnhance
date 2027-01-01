package io.github.igorcv88.localmixlab.mix;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * One editable transition from track {@code a} to track {@code b}.
 *
 * @param fadeStartMs position in A where B enters
 * @param fadeMs length of the overlap
 * @param cueMs position in B that lines up with {@code fadeStartMs}
 * @param speedB playback speed of B during the overlap; 1 leaves the tempo alone
 * @param positionMs where playback stopped, on A's timeline
 */
public record MixPlan(Track a, Track b, double fadeStartMs, double fadeMs, double cueMs,
        double speedB, Curve curve, double positionMs) {

    public enum Curve { EQUAL_POWER, LINEAR }

    /** A user-picked document; {@code hash} identifies its content. */
    public record Track(String uri, String name, String hash) {
        public Track {
            if (uri == null || uri.isEmpty() || name == null || hash == null
                    || !hash.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Incomplete track");
            }
        }
    }

    public static final double MIN_FADE_MS = 250;

    public MixPlan {
        if (a == null || b == null || curve == null) throw new IllegalArgumentException("Incomplete plan");
        requireAtLeast(0, fadeStartMs);
        requireAtLeast(MIN_FADE_MS, fadeMs);
        requireAtLeast(0, cueMs);
        requireAtLeast(0, positionMs);
        if (!(speedB >= 0.5 && speedB <= 2)) throw new IllegalArgumentException("Speed out of range");
    }

    private static void requireAtLeast(double minimum, double value) {
        if (!(value >= minimum) || Double.isInfinite(value)) {
            throw new IllegalArgumentException("Value out of range: " + value);
        }
    }

    public double fadeEndMs() {
        return fadeStartMs + fadeMs;
    }

    public MixPlan withTransition(double newFadeStartMs, double newFadeMs, double newCueMs) {
        return new MixPlan(a, b, newFadeStartMs, newFadeMs, newCueMs, speedB, curve, positionMs);
    }

    public MixPlan withSpeed(double speed) {
        return new MixPlan(a, b, fadeStartMs, fadeMs, cueMs, speed, curve, positionMs);
    }

    public MixPlan withCurve(Curve next) {
        return new MixPlan(a, b, fadeStartMs, fadeMs, cueMs, speedB, next, positionMs);
    }

    public MixPlan withPosition(double ms) {
        return new MixPlan(a, b, fadeStartMs, fadeMs, cueMs, speedB, curve, Math.max(0, ms));
    }

    String toJson() {
        try {
            return new JSONObject().put("version", 1).put("a", json(a)).put("b", json(b))
                    .put("fadeStartMs", fadeStartMs).put("fadeMs", fadeMs).put("cueMs", cueMs)
                    .put("speedB", speedB).put("curve", curve.name())
                    .put("positionMs", positionMs).toString();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static MixPlan fromJson(String text) throws JSONException {
        JSONObject o = new JSONObject(text);
        if (o.getInt("version") != 1) throw new JSONException("Unknown plan version");
        return new MixPlan(track(o.getJSONObject("a")), track(o.getJSONObject("b")),
                o.getDouble("fadeStartMs"), o.getDouble("fadeMs"), o.getDouble("cueMs"),
                o.getDouble("speedB"), Curve.valueOf(o.getString("curve")), o.getDouble("positionMs"));
    }

    private static JSONObject json(Track t) throws JSONException {
        return new JSONObject().put("uri", t.uri()).put("name", t.name()).put("hash", t.hash());
    }

    private static Track track(JSONObject o) throws JSONException {
        return new Track(o.getString("uri"), o.getString("name"), o.getString("hash"));
    }
}
