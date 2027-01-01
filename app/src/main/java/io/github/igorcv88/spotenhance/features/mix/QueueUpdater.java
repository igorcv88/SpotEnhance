package io.github.igorcv88.spotenhance.features.mix;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import de.robv.android.xposed.XC_MethodHook;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/** Hands changed metadata to Spotify's own queue service. Tracks and their order stay as they are. */
final class QueueUpdater {
    private final Method previous;
    private final Method toBuilder;
    private final Method setMetadata;
    private final Method build;
    private final Method command;
    private final Method setQueue;
    private final Method subscribe;
    private final Method succeeded;
    private final Class<?> consumer;
    private final QueueTransitions transitions;
    private final Executor executor;
    private volatile Object service;

    QueueUpdater(ClassLoader loader, ReflectionProfile profile, QueueTransitions transitions, Executor executor)
            throws ReflectiveOperationException {
        previous = (Method) profile.resolveMethod("mix.previousTracks", loader);
        toBuilder = (Method) profile.resolveMethod("mix.trackToBuilder", loader);
        setMetadata = (Method) profile.resolveMethod("mix.trackSetMetadata", loader);
        build = (Method) profile.resolveMethod("mix.trackBuild", loader);
        command = (Method) profile.resolveMethod("mix.setQueueCommand", loader);
        setQueue = (Method) profile.resolveMethod("mix.setQueue", loader);
        subscribe = (Method) profile.resolveMethod("mix.subscribeSingle", loader);
        succeeded = (Method) profile.resolveMethod("mix.commandSucceeded", loader);
        for (Method method : List.of(previous, toBuilder, setMetadata, build, command, setQueue, subscribe, succeeded)) {
            method.setAccessible(true);
        }
        consumer = subscribe.getParameterTypes()[0];
        this.transitions = transitions;
        this.executor = executor;
    }

    XC_MethodHook serviceObserver() {
        return new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!param.hasThrowable()) service = param.thisObject;
            }
        };
    }

    boolean ready() {
        return service != null;
    }

    /** @param changes new metadata by position, where 0 is the current track and 1 the first of {@code next} */
    void send(Object state, String revision, List<?> next, Map<Integer, Map<Object, Object>> changes) {
        // States are built on Spotify's own threads, which must not wait for a command.
        executor.execute(() -> {
            try {
                List<Object> tracks = new ArrayList<>(next);
                for (Map.Entry<Integer, Map<Object, Object>> change : changes.entrySet()) {
                    int index = change.getKey() - 1;
                    Object builder = toBuilder.invoke(tracks.get(index));
                    tracks.set(index, build.invoke(setMetadata.invoke(builder, change.getValue())));
                }
                Object request = command.invoke(null, revision, tracks, previous.invoke(state));
                subscribe.invoke(setQueue.invoke(service, request), consumer(this::onResult), consumer(this::onFailure));
                ModuleLog.info("Mix probe: queue change sent, tracks=" + changes.keySet() + " revision=" + revision);
            } catch (Throwable failure) {
                onFailure(failure);
            }
        });
    }

    private void onResult(Object result) {
        try {
            if (Boolean.TRUE.equals(succeeded.invoke(result))) {
                transitions.succeeded();
                ModuleLog.info("Mix probe: queue change accepted");
            } else {
                transitions.failed();
                ModuleLog.info("Mix probe: queue change refused " + result);
            }
        } catch (Throwable unreadable) {
            onFailure(unreadable);
        }
    }

    private void onFailure(Object failure) {
        transitions.failed();
        ModuleLog.error("Mix probe: queue not changed", failure instanceof Throwable cause ? cause : null);
    }

    private Object consumer(java.util.function.Consumer<Object> action) {
        return Proxy.newProxyInstance(consumer.getClassLoader(), new Class<?>[]{consumer}, (proxy, called, args) ->
                switch (called.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "QueueUpdater";
                    default -> {
                        action.accept(args[0]);
                        yield null;
                    }
                });
    }
}
