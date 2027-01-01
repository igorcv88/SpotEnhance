package io.github.igorcv88.spotenhance.features.mix;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;

import android.os.SystemClock;
import de.robv.android.xposed.XC_MethodHook;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/** Connects {@link LiveTransitions} with Spotify's player: reads its state and sends it commands. */
final class PlayerLink implements LiveTransitions.Player, LiveTransitions.Timer {
    private static final String SERVICE = "spotify.player.esperanto.proto.ContextPlayer";
    private static final String AUTOMIX = "spotify.automix.esperanto.proto.Automix";
    private static final long COMPUTE_WAIT_MS = 15_000;
    private static final String FEATURE = "playlist";
    /** Describe the engine of playback, not the playlist. */
    private static final Set<String> MOMENTARY = Set.of("player.arch", "initiated_from_list_play_esperanto",
            "playlist_volatile_context_id");

    private final ScheduledExecutorService executor;
    private final LiveTransitions transitions;
    private final Method uri;
    private final Method uid;
    private final Method provider;
    private final Method metadata;
    private final Method next;
    private final Method contextUri;
    private final Method contextMetadata;
    private final Method options;
    private final Method shuffling;
    private final Method repeating;
    private final Method playing;
    private final Method paused;
    private final Method buffering;
    private final Method position;
    private final Method present;
    private final Method value;
    private final Method call;
    private final Method subscribe;
    private final Class<?> consumer;
    private final Field wrapped;
    private final Field transport;
    private volatile Object channel;
    private ScheduledFuture<?> waiting;

    PlayerLink(ClassLoader loader, ReflectionProfile profile, LocalRecipes recipes, ScheduledExecutorService executor,
            BiFunction<String, String, KeptTransition> automatic) throws ReflectiveOperationException {
        this.executor = executor;
        transitions = new LiveTransitions(recipes::get, automatic, this, this, SystemClock::elapsedRealtime,
                line -> ModuleLog.info("Mix probe: " + line));
        uri = method(profile, "mix.trackUri", loader);
        uid = method(profile, "artwork.trackUid", loader);
        provider = method(profile, "mix.trackProvider", loader);
        metadata = method(profile, "artwork.trackMetadata", loader);
        next = method(profile, "mix.nextTracks", loader);
        contextUri = method(profile, "mix.contextUri", loader);
        contextMetadata = method(profile, "mix.contextMetadata", loader);
        options = method(profile, "mix.playerOptions", loader);
        shuffling = method(profile, "mix.shuffling", loader);
        repeating = method(profile, "mix.repeating", loader);
        playing = method(profile, "mix.isPlaying", loader);
        paused = method(profile, "mix.isPaused", loader);
        buffering = method(profile, "mix.isBuffering", loader);
        position = method(profile, "mix.position", loader);
        present = method(profile, "artwork.trackPresent", loader);
        value = method(profile, "artwork.trackValue", loader);
        call = method(profile, "mix.callSingle", loader);
        subscribe = method(profile, "mix.subscribeSingle", loader);
        consumer = subscribe.getParameterTypes()[0];
        wrapped = profile.resolveField("mix.wrappedPlayer", loader);
        transport = profile.resolveField("mix.playerTransport", loader);
    }

    LiveTransitions transitions() {
        return transitions;
    }

    /** Spotify hands its player client, sometimes inside a wrapper, to its queue service. */
    XC_MethodHook playerObserver() {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object client = param.args[0];
                    if (wrapped.getDeclaringClass().isInstance(client)) client = wrapped.get(client);
                    if (transport.getDeclaringClass().isInstance(client)) channel = transport.get(client);
                    else ModuleLog.info("Mix probe: unknown player client");
                } catch (Throwable failure) {
                    ModuleLog.error("Mix probe: player channel not found", failure);
                }
            }
        };
    }

    void onState(Object state, Object current) throws ReflectiveOperationException {
        if (channel == null) return;
        List<?> upcoming = (List<?>) next.invoke(state);
        Object modes = options.invoke(state);
        LocalCovers.SHARED.want((String) uri.invoke(current));
        if (!upcoming.isEmpty()) LocalCovers.SHARED.want((String) uri.invoke(upcoming.get(0)));
        PlaybackLog.Track track = describe(current);
        Map<?, ?> playlist = (Map<?, ?>) contextMetadata.invoke(state);
        if (!track.isPreview()) {
            MixSignal.onTrack(track.uid(), track.metadata(),
                    playlist != null && "true".equals(String.valueOf(playlist.get("mix"))),
                    is(playing, state) && !is(paused, state), positionOf(state));
        }
        transitions.onState(new LiveTransitions.Now((String) contextUri.invoke(state),
                (Map<?, ?>) contextMetadata.invoke(state), describe(current),
                upcoming.isEmpty() ? null : describe(upcoming.get(0)),
                is(playing, state) && !is(paused, state) && !is(buffering, state), is(shuffling, modes),
                is(repeating, modes), () -> positionOf(state)));
    }

    /** Asks Spotify for the transitions of an encoded request. Waits, so never call it on a thread of Spotify. */
    byte[] compute(byte[] request) throws Exception {
        CompletableFuture<byte[]> answer = new CompletableFuture<>();
        subscribe.invoke(call.invoke(channel, AUTOMIX, "GetComputedTransitions", request),
                consumer(result -> answer.complete((byte[]) result)),
                consumer(failure -> answer.completeExceptionally((Throwable) failure)));
        return answer.get(COMPUTE_WAIT_MS, TimeUnit.MILLISECONDS);
    }

    @Override
    public void mix(KeptTransition transition, long leadMs) {
        MixSignal.announce(leadMs + LiveTransitions.LATENCY_MS, transition.durationMs());
        send("Signal", transition.playRequest(leadMs));
    }

    @Override
    public void ended() {
        MixSignal.end();
    }

    @Override
    public void goOn(LiveTransitions.Now before, long positionMs) {
        send("Play", playRequest(before, positionMs));
    }

    @Override
    public synchronized void set(Runnable action, long delayMs) {
        if (waiting != null) waiting.cancel(false);
        waiting = action == null ? null : executor.schedule(() -> {
            try {
                action.run();
            } catch (Throwable failure) {
                ModuleLog.error("Mix probe: transition not played", failure);
            }
        }, delayMs, TimeUnit.MILLISECONDS);
    }

    /** Encodes a {@code PlayRequest} for the next track of a playlist. */
    static byte[] playRequest(LiveTransitions.Now playlist, long positionMs) {
        ByteArrayOutputStream context = new ByteArrayOutputStream();
        playlist.contextMetadata().forEach((key, content) -> {
            if (content == null || MOMENTARY.contains(String.valueOf(key))) return;
            ByteArrayOutputStream entry = new ByteArrayOutputStream();
            WireFormat.writeText(entry, 1, String.valueOf(key));
            WireFormat.writeText(entry, 2, String.valueOf(content));
            WireFormat.writeBytes(context, 2, entry.toByteArray());
        });
        WireFormat.writeText(context, 3, playlist.contextUri());
        ByteArrayOutputStream track = new ByteArrayOutputStream();
        WireFormat.writeText(track, 3, playlist.next().uid());
        WireFormat.writeText(track, 4, playlist.next().uri());
        ByteArrayOutputStream modes = new ByteArrayOutputStream();
        WireFormat.writeBytes(modes, 1, optional(playlist.shuffling() ? 1 : 0));
        WireFormat.writeBytes(modes, 2, optional(playlist.repeating() ? 1 : 0));
        ByteArrayOutputStream start = new ByteArrayOutputStream();
        WireFormat.writeBytes(start, 3, track.toByteArray());
        WireFormat.writeBytes(start, 4, optional(positionMs));
        WireFormat.writeBytes(start, 7, modes.toByteArray());
        ByteArrayOutputStream origin = new ByteArrayOutputStream();
        WireFormat.writeText(origin, 1, FEATURE);
        WireFormat.writeText(origin, 3, playlist.contextUri());
        ByteArrayOutputStream prepare = new ByteArrayOutputStream();
        WireFormat.writeBytes(prepare, 1, context.toByteArray());
        WireFormat.writeBytes(prepare, 2, start.toByteArray());
        WireFormat.writeBytes(prepare, 3, origin.toByteArray());
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        WireFormat.writeBytes(request, 1, prepare.toByteArray());
        return request.toByteArray();
    }

    /** An {@code OptionalInt64} or {@code OptionalBoolean}. */
    private static byte[] optional(long number) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WireFormat.writeNumber(out, 1, number);
        return out.toByteArray();
    }

    private void send(String command, byte[] request) {
        try {
            subscribe.invoke(call.invoke(channel, SERVICE, command, request),
                    consumer(answer -> onAnswer(command, (byte[]) answer)), consumer(failure -> onFailure(command, failure)));
        } catch (Throwable failure) {
            onFailure(command, failure);
        }
    }

    private void onAnswer(String command, byte[] answer) {
        try {
            long error = WireFormat.varint(answer, 1, 0);
            ModuleLog.info("Mix probe: " + command + (error == 0 ? " accepted"
                    : " refused " + error + " " + WireFormat.text(answer, 2)));
            if (error != 0) transitions.failed();
        } catch (IllegalArgumentException unreadable) {
            onFailure(command, unreadable);
        }
    }

    private void onFailure(String command, Object failure) {
        transitions.failed();
        ModuleLog.error("Mix probe: " + command + " failed", failure instanceof Throwable cause ? cause : null);
    }

    private Object consumer(java.util.function.Consumer<Object> action) {
        return Proxy.newProxyInstance(consumer.getClassLoader(), new Class<?>[]{consumer}, (proxy, called, args) ->
                switch (called.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "PlayerLink";
                    default -> {
                        action.accept(args[0]);
                        yield null;
                    }
                });
    }

    private long positionOf(Object state) {
        try {
            Object place = position.invoke(state, System.currentTimeMillis());
            return is(present, place) ? (Long) value.invoke(place) : 0;
        } catch (ReflectiveOperationException unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }

    private PlaybackLog.Track describe(Object item) throws ReflectiveOperationException {
        return new PlaybackLog.Track((String) uri.invoke(item), (String) uid.invoke(item),
                (String) provider.invoke(item), (Map<?, ?>) metadata.invoke(item));
    }

    private static boolean is(Method question, Object target) throws ReflectiveOperationException {
        return Boolean.TRUE.equals(question.invoke(target));
    }

    private static Method method(ReflectionProfile profile, String role, ClassLoader loader)
            throws ReflectiveOperationException {
        Method method = (Method) profile.resolveMethod(role, loader);
        method.setAccessible(true);
        return method;
    }
}
