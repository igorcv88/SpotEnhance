package io.github.igorcv88.spotenhance.features.mix;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Lets Spotify read its track data at once, although data of a local track is still being prepared.
 * Spotify reads on the only thread of its core, which must never wait: while it does, nothing in the app
 * loads. The reader gets the same message once more when the data is there.
 */
final class LateAnswers {
    interface Delivery {
        void deliver(Object reader, Object message) throws Exception;
    }

    private record Reading(Object reader, Object message) {}

    private static final class Waiting {
        final Set<String> uris = new HashSet<>();
        Object message;
        int reading;
        boolean due;
    }

    /** Readers compare by identity; an entry leaves as soon as nothing is missing. */
    private final Map<Object, Waiting> readers = new IdentityHashMap<>();
    private final ThreadLocal<Reading> current = new ThreadLocal<>();
    private final Delivery delivery;
    private final Executor executor;
    private final Consumer<String> log;

    LateAnswers(Delivery delivery, Executor executor, Consumer<String> log) {
        this.delivery = delivery;
        this.executor = executor;
        this.log = log;
    }

    synchronized void enter(Object reader, Object message) {
        current.set(new Reading(reader, message));
        Waiting waiting = readers.get(reader);
        if (waiting == null) return;
        waiting.message = message;
        waiting.reading++;
    }

    /** The message that this thread is reading lacks data of a track. */
    synchronized void missing(String uri) {
        Reading reading = current.get();
        if (reading == null) return;
        Waiting waiting = readers.get(reading.reader());
        if (waiting == null) {
            waiting = new Waiting();
            waiting.message = reading.message();
            waiting.reading = 1;
            readers.put(reading.reader(), waiting);
        }
        waiting.uris.add(uri);
    }

    synchronized void leave(Object reader) {
        current.remove();
        Waiting waiting = readers.get(reader);
        if (waiting == null) return;
        waiting.reading--;
        deliverIfDue(reader, waiting);
    }

    synchronized void ready(String uri) {
        for (Map.Entry<Object, Waiting> entry : new IdentityHashMap<>(readers).entrySet()) {
            if (!entry.getValue().uris.remove(uri)) continue;
            entry.getValue().due = true;
            deliverIfDue(entry.getKey(), entry.getValue());
        }
    }

    private void deliverIfDue(Object reader, Waiting waiting) {
        if (!waiting.due || waiting.reading > 0) return;
        waiting.due = false;
        Object message = waiting.message;
        if (waiting.uris.isEmpty()) readers.remove(reader);
        executor.execute(() -> {
            try {
                delivery.deliver(reader, message);
            } catch (Exception failure) {
                log.accept("late track data not delivered: " + failure);
            }
        });
    }
}
