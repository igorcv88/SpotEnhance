package io.github.igorcv88.spotenhance.features.mix;

import android.os.SystemClock;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.bootstrap.MixHookAllowlist;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/** Installs the two hooks behind {@link MixPreviewProbe}; either both are active or neither is. */
public final class MixProbeHooks {
    public static final String SEND_SIGNAL = "mix.sendSignal";
    public static final String PLAYER_STATE = "artwork.playerStateBuild";
    private static final String SURFACE = "mixprobe";

    private MixProbeHooks() {}

    public static boolean supports(ReflectionProfile profile) {
        return profile.methodTargets().containsKey(SEND_SIGNAL);
    }

    public static void install(ClassLoader loader, ReflectionProfile profile, FeatureHealth health) {
        if (!supports(profile)) {
            ModuleLog.info("Mix probe: not available for Spotify " + profile.versionName());
            return;
        }
        List<XC_MethodHook.Unhook> installed = new ArrayList<>();
        try {
            MixPreviewProbe probe = new MixPreviewProbe(
                    line -> ModuleLog.info("Mix probe: " + line), SystemClock::elapsedRealtime);
            installed.add(hook(loader, profile, PLAYER_STATE, false, stateObserver(loader, profile, probe)));
            installed.add(hook(loader, profile, SEND_SIGNAL, true, signalEditor(loader, profile, probe)));
            health.recordAttach(SURFACE);
            ModuleLog.info("Mix probe: active");
        } catch (Throwable failure) {
            installed.forEach(XC_MethodHook.Unhook::unhook);
            health.recordFallback(SURFACE, failure.getClass().getSimpleName());
            ModuleLog.error("Mix probe: installation failed", failure);
        }
    }

    private static XC_MethodHook.Unhook hook(ClassLoader loader, ReflectionProfile profile, String role,
            boolean mutating, XC_MethodHook callback) throws ReflectiveOperationException {
        if (!MixHookAllowlist.isAllowed(profile.methodTarget(role).descriptor(), mutating)) {
            throw new SecurityException("Mix target not allowed: " + role);
        }
        return XposedBridge.hookMethod(profile.resolveMethod(role, loader), callback);
    }

    private static XC_MethodHook stateObserver(ClassLoader loader, ReflectionProfile profile,
            MixPreviewProbe probe) throws ReflectiveOperationException {
        Method track = method(profile, "artwork.currentTrack", loader);
        Method present = method(profile, "artwork.trackPresent", loader);
        Method value = method(profile, "artwork.trackValue", loader);
        Method metadata = method(profile, "artwork.trackMetadata", loader);
        Method uri = method(profile, "mix.trackUri", loader);
        Method context = method(profile, "mix.contextUri", loader);
        Method playing = method(profile, "mix.isPlaying", loader);
        Method paused = method(profile, "mix.isPaused", loader);
        Method buffering = method(profile, "mix.isBuffering", loader);
        return new XC_MethodHook() {
            private boolean failed;

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object state = param.getResult();
                if (param.hasThrowable() || state == null) return;
                try {
                    Object optional = track.invoke(state);
                    if (!Boolean.TRUE.equals(present.invoke(optional))) return;
                    Object current = value.invoke(optional);
                    String playback = "playing=" + playing.invoke(state) + " paused=" + paused.invoke(state)
                            + " buffering=" + buffering.invoke(state);
                    probe.onPlayerState((String) context.invoke(state), (String) uri.invoke(current), playback,
                            metadata.invoke(current) instanceof Map<?, ?> map ? map : null);
                } catch (Throwable unreadable) {
                    // States are frequent; one line is enough to explain a silent probe.
                    if (!failed) ModuleLog.error("Mix probe: player state unreadable", unreadable);
                    failed = true;
                }
            }
        };
    }

    private static XC_MethodHook signalEditor(ClassLoader loader, ReflectionProfile profile,
            MixPreviewProbe probe) throws ReflectiveOperationException {
        Field id = profile.resolveField("mix.signalId", loader);
        Field argument = profile.resolveField("mix.signalArgument", loader);
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                Object request = param.args[0];
                // A resumed coroutine passes the method again without a request.
                if (request == null) return;
                try {
                    String swapped = probe.onSignal((String) id.get(request), (String) argument.get(request));
                    // The sender builds one request per signal, so this changes nothing else.
                    if (swapped != null) argument.set(request, swapped);
                } catch (Throwable failure) {
                    ModuleLog.error("Mix probe: signal left unchanged", failure);
                }
            }
        };
    }

    private static Method method(ReflectionProfile profile, String role, ClassLoader loader)
            throws ReflectiveOperationException {
        return (Method) profile.resolveMethod(role, loader);
    }
}
