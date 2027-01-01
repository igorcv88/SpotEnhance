package io.github.igorcv88.spotenhance.glass;

import android.view.View;
import android.view.ViewTreeObserver;

import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;

/**
 * Localized scroll/layout damage observer that triggers backdrop invalidation only when live
 * geometry or scrolled content changes, with zero idle timers and clean lifecycle cancellation.
 */
public final class FrameScheduler {

    private View attachedHost;
    private Runnable onDirtyCallback;
    private boolean active;
    private boolean stopped;

    private final ViewTreeObserver.OnScrollChangedListener scrollListener = this::dispatchDirty;
    private final View.OnLayoutChangeListener layoutListener =
            (v, l, t, r, b, ol, ot, or, ob) -> {
                if (l != ol || t != ot || r != or || b != ob) {
                    dispatchDirty();
                }
            };
    private final View.OnAttachStateChangeListener attachListener = new View.OnAttachStateChangeListener() {
        @Override
        public void onViewAttachedToWindow(View v) {
            registerTreeObserver(v);
            active = !stopped;
            dispatchDirty();
        }

        @Override
        public void onViewDetachedFromWindow(View v) {
            unregisterTreeObserver(v);
            active = false;
        }
    };

    public synchronized void attach(View host, Runnable onDirty) {
        detach();
        if (host == null) return;
        this.attachedHost = host;
        this.onDirtyCallback = onDirty;
        this.active = true;
        this.stopped = false;
        host.addOnLayoutChangeListener(layoutListener);
        host.addOnAttachStateChangeListener(attachListener);
        if (host.isAttachedToWindow()) {
            registerTreeObserver(host);
        }
    }

    public synchronized void onHostResumed() {
        stopped = false;
        if (attachedHost != null) {
            active = true;
            dispatchDirty();
        }
    }

    public synchronized void onHostStopped() {
        stopped = true;
        active = false;
    }

    public synchronized boolean isAttached() {
        return attachedHost != null;
    }

    public synchronized boolean isActive() {
        return attachedHost != null && active;
    }

    public synchronized void detach() {
        active = false;
        if (attachedHost != null) {
            attachedHost.removeOnLayoutChangeListener(layoutListener);
            attachedHost.removeOnAttachStateChangeListener(attachListener);
            unregisterTreeObserver(attachedHost);
            attachedHost = null;
        }
        onDirtyCallback = null;
    }

    private void registerTreeObserver(View v) {
        ViewTreeObserver vto = v.getViewTreeObserver();
        if (vto != null && vto.isAlive()) {
            vto.removeOnScrollChangedListener(scrollListener);
            vto.addOnScrollChangedListener(scrollListener);
        }
    }

    private void unregisterTreeObserver(View v) {
        ViewTreeObserver vto = v.getViewTreeObserver();
        if (vto != null && vto.isAlive()) {
            vto.removeOnScrollChangedListener(scrollListener);
        }
    }

    private void dispatchDirty() {
        Runnable cb;
        synchronized (this) {
            if (!active || attachedHost == null) return;
            cb = onDirtyCallback;
        }
        if (cb != null) {
            try {
                cb.run();
            } catch (Throwable failure) {
                ModuleLog.error("Backdrop invalidation failed", failure);
            }
        }
    }
}
