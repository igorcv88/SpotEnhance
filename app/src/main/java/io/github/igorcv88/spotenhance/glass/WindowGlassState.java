package io.github.igorcv88.spotenhance.glass;

import android.view.View;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * State shared by every {@link BackdropCoordinator} of one window: the glass hosts no backdrop may
 * record (recording one would re-enter its lens) and the offscreen bytes counted against the
 * window-wide budget.
 */
public final class WindowGlassState {
    private final Map<View, BackdropCoordinator> hosts = new WeakHashMap<>();
    private final Map<Object, Long> reservations = new WeakHashMap<>();

    synchronized void addHost(View host, BackdropCoordinator owner) {
        hosts.put(host, owner);
    }

    synchronized void removeHost(View host) {
        hosts.remove(host);
        reservations.remove(host);
    }

    synchronized Set<View> hosts() {
        return new HashSet<>(hosts.keySet());
    }

    /** Claims bytes for {@code key}, replacing its earlier claim; claims nothing if over budget. */
    synchronized boolean tryReserve(Object key, long bytes) {
        reservations.remove(key);
        if (bytes <= 0L || total() + bytes > BackdropCoordinator.MAX_GPU_BUDGET_BYTES) {
            return false;
        }
        reservations.put(key, bytes);
        return true;
    }

    synchronized void release(Object key) {
        reservations.remove(key);
    }

    synchronized long total() {
        long total = 0L;
        for (Long bytes : reservations.values()) total += bytes;
        return total;
    }
}
