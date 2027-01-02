package io.github.igorcv88.spotenhance.features.mix;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

import de.robv.android.xposed.XC_MethodHook;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/**
 * Makes open screens read a playlist again after a transition was kept on the phone. Spotify only does so
 * when the playlist itself changes, so its last message is delivered once more, unchanged. Spotify has two
 * ways to open such a stream; which one it uses is decided at run time.
 */
final class PlaylistRefresh {
    private static final String SERVICE = "spotify.playlist_esperanto.proto.PlaylistDataService";
    private static final String METHOD = "Subscribe";

    private final StreamReplay streams = new StreamReplay();
    private final Field service;
    private final Field method;
    private final Field scope;
    private final Field receiverScope;
    private final Method send;
    private final Method combine;
    private final Object trigger;
    private final Method fire;
    private final Object keepMessage;

    PlaylistRefresh(ClassLoader loader, ReflectionProfile profile) throws ReflectiveOperationException {
        service = profile.resolveField("mix.streamService", loader);
        method = profile.resolveField("mix.streamMethod", loader);
        scope = profile.resolveField("mix.streamScope", loader);
        receiverScope = profile.resolveField("mix.receiverScope", loader);
        send = (Method) profile.resolveMethod("mix.streamMessage", loader);
        combine = (Method) profile.resolveMethod("mix.combineLatest", loader);
        trigger = ((Constructor<?>) profile.resolveMethod("mix.trigger", loader)).newInstance(0);
        fire = (Method) profile.resolveMethod("mix.fireTrigger", loader);
        Class<?> function = combine.getParameterTypes()[2];
        keepMessage = Proxy.newProxyInstance(function.getClassLoader(), new Class<?>[]{function},
                (proxy, called, args) -> switch (called.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "PlaylistRefresh";
                    default -> args[0];
                });
    }

    /** The coroutine that opens a stream. */
    XC_MethodHook openObserver() {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (!isPlaylist(service.get(param.thisObject), method.get(param.thisObject))) return;
                    // Cleared once the stream is open.
                    Object opening = scope.get(param.thisObject);
                    if (opening != null) streams.opened(opening);
                } catch (Throwable failure) {
                    ModuleLog.error("Mix probe: playlist stream not followed", failure);
                }
            }
        };
    }

    XC_MethodHook messageObserver() {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    streams.received(receiverScope.get(param.thisObject), param.thisObject, (byte[]) param.args[0]);
                } catch (Throwable failure) {
                    ModuleLog.error("Mix probe: playlist message not followed", failure);
                }
            }
        };
    }

    /** The other kind of stream, which gets a second source that repeats its latest message. */
    XC_MethodHook streamExtender() {
        return new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable() || param.getResult() == null || !isPlaylist(param.args[0], param.args[1])) return;
                try {
                    param.setResult(combine.invoke(null, param.getResult(), trigger, keepMessage));
                } catch (Throwable failure) {
                    ModuleLog.error("Mix probe: playlist stream left unchanged", failure);
                }
            }
        };
    }

    void refresh() {
        try {
            int replayed = streams.replay((receiver, message) -> send.invoke(receiver, (Object) message));
            fire.invoke(trigger, 0);
            ModuleLog.info("Mix probe: playlist screens refreshed, direct streams=" + replayed);
        } catch (Throwable failure) {
            ModuleLog.error("Mix probe: playlist screens not refreshed", failure);
        }
    }

    private static boolean isPlaylist(Object service, Object method) {
        return SERVICE.equals(service) && METHOD.equals(method);
    }
}
