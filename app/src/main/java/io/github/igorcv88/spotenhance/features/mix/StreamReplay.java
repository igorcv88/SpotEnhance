package io.github.igorcv88.spotenhance.features.mix;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Remembers the last message of chosen streams so that it can be delivered once more. */
final class StreamReplay {
    interface Sender {
        void send(Object receiver, byte[] message) throws ReflectiveOperationException;
    }

    private static final class Last {
        WeakReference<Object> receiver;
        byte[] message;
    }

    private final Map<Object, Last> streams = new WeakHashMap<>();

    synchronized void opened(Object stream) {
        streams.putIfAbsent(stream, new Last());
    }

    /** Ignored for streams that were not chosen. */
    synchronized void received(Object stream, Object receiver, byte[] message) {
        Last last = streams.get(stream);
        if (last == null) return;
        if (last.receiver == null || last.receiver.get() != receiver) last.receiver = new WeakReference<>(receiver);
        last.message = message;
    }

    /** Returns how many streams got their last message again. */
    int replay(Sender sender) throws ReflectiveOperationException {
        List<Object> receivers = new ArrayList<>();
        List<byte[]> messages = new ArrayList<>();
        synchronized (this) {
            for (Last last : streams.values()) {
                Object receiver = last.receiver == null ? null : last.receiver.get();
                if (receiver == null) continue;
                receivers.add(receiver);
                messages.add(last.message);
            }
        }
        for (int i = 0; i < receivers.size(); i++) sender.send(receivers.get(i), messages.get(i));
        return receivers.size();
    }
}
