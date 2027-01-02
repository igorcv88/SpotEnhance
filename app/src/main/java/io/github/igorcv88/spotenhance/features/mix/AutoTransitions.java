package io.github.igorcv88.spotenhance.features.mix;

import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Transitions for pairs with a local track that the user left on "Auto". Spotify computes the transition with
 * its effects, as it does for the editor, and {@link LocalTransition} places it on the beats of both tracks.
 */
final class AutoTransitions {
    interface Computer {
        /** Sends an encoded request to Spotify, waits for the answer and completes it; null when there is none. */
        byte[] compute(byte[] request) throws Exception;
    }

    static final long RETRY_MS = 20_000;
    /** A transition this early means that the end of the first track is unknown. */
    static final long MIN_START_MS = 15_000;
    private static final int KEPT = 30;

    private record Pair(String first, String second) {}

    private static final class Slot {
        long failedAt = -1;
        KeptTransition transition;
    }

    private final Map<Pair, Slot> entries = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Pair, Slot> eldest) {
            return size() > KEPT;
        }
    };
    private final Computer computer;
    private final Executor executor;
    private final LongSupplier clock;
    private final Consumer<String> log;
    private final Runnable ready;

    /** @param ready told when another pair has its transition */
    AutoTransitions(Computer computer, Executor executor, LongSupplier clock, Consumer<String> log, Runnable ready) {
        this.computer = computer;
        this.executor = executor;
        this.clock = clock;
        this.log = log;
        this.ready = ready;
    }

    /** Returns the transition, or null while it is being computed or when there is none. */
    KeptTransition get(String first, String second) {
        Pair pair = new Pair(first, second);
        Slot slot;
        synchronized (entries) {
            Slot known = entries.get(pair);
            if (known != null && (known.failedAt < 0 || clock.getAsLong() - known.failedAt < RETRY_MS)) {
                return known.transition;
            }
            slot = new Slot();
            entries.put(pair, slot);
        }
        executor.execute(() -> compute(pair, slot));
        return null;
    }

    private void compute(Pair pair, Slot slot) {
        KeptTransition found = null;
        try {
            byte[] answer = computer.compute(request(pair.first(), pair.second()));
            found = answer == null ? null : first(answer);
        } catch (Exception | LinkageError failure) {
            log.accept("automatic transition failed: " + failure);
        }
        if (found != null && (!found.firstUri().equals(pair.first()) || !found.secondUri().equals(pair.second())
                || found.startA() < MIN_START_MS)) found = null;
        synchronized (entries) {
            slot.transition = found;
            if (found == null) slot.failedAt = clock.getAsLong();
        }
        log.accept("automatic transition " + pair.first() + " -> " + pair.second() + ": "
                + (found == null ? "none" : "at " + found.startA() + " into " + found.startB() + " for " + found.durationMs() + " ms"));
        if (found != null) ready.run();
    }

    static byte[] request(String first, String second) {
        ByteArrayOutputStream pair = new ByteArrayOutputStream();
        WireFormat.writeText(pair, 1, first);
        WireFormat.writeText(pair, 2, second);
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        WireFormat.writeBytes(request, 1, pair.toByteArray());
        return request.toByteArray();
    }

    /** The transition Spotify puts first is the one it would use itself. */
    private static KeptTransition first(byte[] answer) {
        byte[] transition = field(field(answer));
        return transition == null ? null : KeptTransition.read(Base64.getEncoder().encodeToString(transition));
    }

    private static byte[] field(byte[] message) {
        if (message == null) return null;
        byte[][] found = new byte[1][];
        WireFormat.rewrite(message, (number, value) -> {
            if (number == 1 && found[0] == null) found[0] = value;
            return value;
        });
        return found[0];
    }
}
