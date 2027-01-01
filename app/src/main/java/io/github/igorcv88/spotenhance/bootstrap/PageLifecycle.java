package io.github.igorcv88.spotenhance.bootstrap;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Tracks live Spotify Activities via standard lifecycle callbacks without periodic timers. */
public final class PageLifecycle implements Application.ActivityLifecycleCallbacks {

    public interface Listener {
        default void onActivityResumed(Activity activity) {}
        default void onActivityPaused(Activity activity) {}
        default void onActivityStopped(Activity activity) {}
        default void onActivityDestroyed(Activity activity) {}
    }

    private final Set<Activity> resumed = Collections.newSetFromMap(new WeakHashMap<>());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    public void install(Application application) {
        if (application != null) {
            application.registerActivityLifecycleCallbacks(this);
        }
    }

    public void addListener(Listener listener) {
        if (listener != null) listeners.add(listener);
    }

    public synchronized List<Activity> resumedActivities() {
        return new ArrayList<>(resumed);
    }

    @Override
    public void onActivityResumed(Activity activity) {
        synchronized (this) {
            resumed.add(activity);
        }
        deliver(l -> l.onActivityResumed(activity));
    }

    @Override
    public void onActivityPaused(Activity activity) {
        synchronized (this) {
            resumed.remove(activity);
        }
        deliver(l -> l.onActivityPaused(activity));
    }

    @Override
    public void onActivityStopped(Activity activity) {
        deliver(l -> l.onActivityStopped(activity));
    }

    @Override
    public void onActivityDestroyed(Activity activity) {
        synchronized (this) {
            resumed.remove(activity);
        }
        deliver(l -> l.onActivityDestroyed(activity));
    }

    private void deliver(Consumer<Listener> event) {
        for (Listener listener : listeners) {
            try {
                event.accept(listener);
            } catch (Throwable failure) {
                ModuleLog.error("Lifecycle listener failed", failure);
            }
        }
    }

    @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
}
