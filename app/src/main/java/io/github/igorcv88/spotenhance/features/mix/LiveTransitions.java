package io.github.igorcv88.spotenhance.features.mix;

import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Plays kept transitions in a playlist. Spotify's playlist engine leaves local tracks out of the mix, but the
 * preview of the editor mixes them. So shortly before the transition the preview takes over at the place the
 * track has reached, and shortly after it the playlist goes on with the second track, again at its place.
 */
final class LiveTransitions {
    /** What the player does right now. */
    record Now(String contextUri, Map<?, ?> contextMetadata, PlaybackLog.Track current, PlaybackLog.Track next,
            boolean running, boolean shuffling, boolean repeating, LongSupplier positionMs) {}

    interface Player {
        void mix(KeptTransition transition, long leadMs);

        /** Goes on with the playlist of {@code before} at its next track. */
        void goOn(Now before, long positionMs);

        /** The mix is over, for whatever reason. */
        default void ended() {}
    }

    interface Timer {
        /** Runs the action later, in place of the one that was waiting; null only cancels that one. */
        void set(Runnable action, long delayMs);
    }

    static final long LEAD_MS = 4000;
    static final long SETTLE_MS = 800;
    /** A preview that starts closer to the transition than this could miss it. */
    static final long MIN_LEAD_MS = 700;
    /** After a jump into the transition it is played from this long before its start, like in the editor. */
    static final long REWIND_MS = 3000;
    /** The player needs about this long until a command is heard. */
    static final long LATENCY_MS = 150;
    private static final long START_TIMEOUT_MS = 4000;
    private static final String PLAYLIST = "spotify:playlist:";

    private final Function<String, String> recipes;
    private final BiFunction<String, String, KeptTransition> automatic;
    private final Player player;
    private final Timer timer;
    private final LongSupplier clock;
    private final Consumer<String> log;
    private Now latest;
    /** The playlist as it was when our mix began, or null while none is playing. */
    private Now before;
    private KeptTransition mixing;
    private long mixingSince;
    private String done;
    private String noted;

    LiveTransitions(Function<String, String> recipes, Player player, Timer timer, LongSupplier clock, Consumer<String> log) {
        this(recipes, (first, second) -> null, player, timer, clock, log);
    }

    /** @param automatic gives the transition of a pair without a kept one, or null while there is none */
    LiveTransitions(Function<String, String> recipes, BiFunction<String, String, KeptTransition> automatic,
            Player player, Timer timer, LongSupplier clock, Consumer<String> log) {
        this.automatic = automatic;
        this.recipes = recipes;
        this.player = player;
        this.timer = timer;
        this.clock = clock;
        this.log = log;
    }

    synchronized void onState(Now now) {
        latest = now;
        if (before != null) {
            if (now.current().isPreview()) {
                followMix(now);
                return;
            }
            // States of the playlist can still arrive while the mix is starting.
            if (clock.getAsLong() - mixingSince < START_TIMEOUT_MS) return;
            log.accept("mix ended early");
            forget();
        }
        if (now.current().isPreview()) {
            timer.set(null, 0);
            return;
        }
        String item = now.current().uid();
        if (done != null && !done.equals(item)) done = null;
        KeptTransition transition = next(now);
        note(now, transition);
        // The user went back in the same track and will reach the transition once more.
        if (transition != null && now.positionMs().getAsLong() < transition.startA() - LEAD_MS) done = null;
        if (transition == null || !now.running() || item.equals(done)) {
            timer.set(null, 0);
            return;
        }
        long wait = transition.startA() - LEAD_MS - now.positionMs().getAsLong();
        timer.set(() -> begin(item), Math.max(0, wait));
    }

    /** Looks again after an automatic transition has arrived. */
    synchronized void refresh() {
        if (latest != null && before == null) onState(latest);
    }

    /** The user started something in the editor; that must not be interrupted. */
    synchronized void onEditorPreview() {
        timer.set(null, 0);
        forget();
    }

    synchronized void failed() {
        if (before == null) return;
        timer.set(null, 0);
        forget();
    }

    private synchronized void begin(String item) {
        Now now = latest;
        if (before != null || now.current().isPreview() || !now.running() || !item.equals(now.current().uid())) return;
        KeptTransition transition = next(now);
        if (transition == null) return;
        long lead = transition.startA() - now.positionMs().getAsLong() - LATENCY_MS;
        if (lead < MIN_LEAD_MS && lead > -transition.durationMs()) {
            // Spotify itself offers jumps to the end of a track, which can lead into the transition.
            log.accept("inside the transition, lead=" + lead);
            lead = REWIND_MS;
        }
        if (lead < MIN_LEAD_MS) {
            log.accept("too late to mix " + item + ", lead=" + lead);
            return;
        }
        // The place may have changed since the timer was set.
        if (lead > LEAD_MS + 1000) {
            timer.set(() -> begin(item), lead - LEAD_MS);
            return;
        }
        before = now;
        mixing = transition;
        mixingSince = clock.getAsLong();
        done = item;
        log.accept("mixing " + item + " into " + now.next().uid() + ", lead=" + lead + " duration=" + transition.durationMs());
        player.mix(transition, lead);
    }

    private void followMix(Now now) {
        if (now.current().uri().equals(mixing.firstUri())) return;
        if (!now.current().uri().equals(mixing.secondUri())) {
            log.accept("another preview took over");
            forget();
            return;
        }
        if (!now.running()) {
            timer.set(null, 0);
            return;
        }
        timer.set(this::finish, Math.max(0, mixing.endB() + SETTLE_MS - now.positionMs().getAsLong()));
    }

    private synchronized void finish() {
        if (before == null || !latest.current().isPreview() || !latest.running()) return;
        long position = latest.positionMs().getAsLong() + LATENCY_MS;
        if (position < mixing.endB()) {
            timer.set(this::finish, mixing.endB() + SETTLE_MS - position);
            return;
        }
        log.accept("mix done, playlist goes on at " + position);
        Now playlist = before;
        forget();
        player.goOn(playlist, position);
    }

    /** Says once per pair with a local track whether its transition will be played. */
    private void note(Now now, KeptTransition transition) {
        if (now.next() == null || !LocalUris.isLocal(now.current().uri()) && !LocalUris.isLocal(now.next().uri())) return;
        String pair = now.current().uid() + " -> " + now.next().uid() + (transition == null ? "" : " ");
        if (pair.equals(noted)) return;
        noted = pair;
        log.accept("pair " + pair + (transition != null ? " mixes at " + transition.startA()
                : isMixed(now) ? " has no transition yet" : " is in a playlist without Mix, context=" + now.contextUri()
                        + " mix=" + (now.contextMetadata() == null ? null : now.contextMetadata().get("mix"))));
    }

    private void forget() {
        if (before != null) player.ended();
        before = null;
        mixing = null;
    }

    private static boolean isMixed(Now now) {
        return now.contextUri() != null && now.contextUri().startsWith(PLAYLIST) && now.contextMetadata() != null
                && "true".equals(String.valueOf(now.contextMetadata().get("mix")));
    }

    /** Returns the kept transition between the current and the next track, or null. */
    private KeptTransition next(Now now) {
        if (now.next() == null || now.current().uid() == null || !isMixed(now)) return null;
        String first = now.current().uri();
        String second = now.next().uri();
        if (!LocalUris.isLocal(first) && !LocalUris.isLocal(second)) return null;
        String recipe = recipes.apply(now.current().uid());
        // With shuffle or a new order another track may follow.
        return KeptTransition.belongsTo(recipe, first, second) ? KeptTransition.read(recipe)
                : automatic.apply(first, second);
    }
}
