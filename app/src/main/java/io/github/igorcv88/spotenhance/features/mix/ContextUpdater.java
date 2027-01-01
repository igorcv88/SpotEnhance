package io.github.igorcv88.spotenhance.features.mix;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import de.robv.android.xposed.XC_MethodHook;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/**
 * Gives kept transitions to the player. Playlists play on Spotify's list engine, which reads track metadata
 * only from the playlist itself. A play request that brings its own tracks goes to the other engine, the one
 * that also plays the previews of the editor. Playback goes on from the same place; nothing is written to
 * the playlist.
 */
final class ContextUpdater {
    private static final String SERVICE = "spotify.player.esperanto.proto.ContextPlayer";
    private static final String COMMAND = "Play";
    private static final String ENGINE = "player.arch";
    private static final String TRACKS = "playlist_number_of_tracks";
    private static final String EPISODES = "playlist_number_of_episodes";

    private final LocalRecipes recipes;
    private final QueueTransitions transitions;
    private final PreviewFades fades;
    private final Executor executor;
    private final Method uri;
    private final Method uid;
    private final Method provider;
    private final Method metadata;
    private final Method next;
    private final Method previous;
    private final Method contextUri;
    private final Method contextMetadata;
    private final Method revision;
    private final Method options;
    private final Method shuffling;
    private final Method repeating;
    private final Method playing;
    private final Method paused;
    private final Method position;
    private final Method present;
    private final Method value;
    private final Method origin;
    private final Method feature;
    private final Method featureVersion;
    private final Method viewUri;
    private final Method call;
    private final Method subscribe;
    private final Class<?> consumer;
    private final Field wrapped;
    private final Field transport;
    private volatile Object channel;
    private String examined;

    ContextUpdater(ClassLoader loader, ReflectionProfile profile, LocalRecipes recipes, QueueTransitions transitions,
            PreviewFades fades, Executor executor) throws ReflectiveOperationException {
        this.recipes = recipes;
        this.transitions = transitions;
        this.fades = fades;
        this.executor = executor;
        uri = method(profile, "mix.trackUri", loader);
        uid = method(profile, "artwork.trackUid", loader);
        provider = method(profile, "mix.trackProvider", loader);
        metadata = method(profile, "artwork.trackMetadata", loader);
        next = method(profile, "mix.nextTracks", loader);
        previous = method(profile, "mix.previousTracks", loader);
        contextUri = method(profile, "mix.contextUri", loader);
        contextMetadata = method(profile, "mix.contextMetadata", loader);
        revision = method(profile, "mix.queueRevision", loader);
        options = method(profile, "mix.playerOptions", loader);
        shuffling = method(profile, "mix.shuffling", loader);
        repeating = method(profile, "mix.repeating", loader);
        playing = method(profile, "mix.isPlaying", loader);
        paused = method(profile, "mix.isPaused", loader);
        position = method(profile, "mix.position", loader);
        present = method(profile, "artwork.trackPresent", loader);
        value = method(profile, "artwork.trackValue", loader);
        origin = method(profile, "mix.playOrigin", loader);
        feature = method(profile, "mix.originFeature", loader);
        featureVersion = method(profile, "mix.originVersion", loader);
        viewUri = method(profile, "mix.originView", loader);
        call = method(profile, "mix.callSingle", loader);
        subscribe = method(profile, "mix.subscribeSingle", loader);
        consumer = subscribe.getParameterTypes()[0];
        wrapped = profile.resolveField("mix.wrappedPlayer", loader);
        transport = profile.resolveField("mix.playerTransport", loader);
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
        if (describe(current).isPreview()) {
            List<PlaybackLog.Track> previewed = new ArrayList<>(List.of(describe(current)));
            List<?> upcoming = (List<?>) next.invoke(state);
            previewed.addAll(describeAll(upcoming.subList(0, Math.min(2, upcoming.size()))));
            fades.onPreview(previewed);
            return;
        }
        if (channel == null || recipes.isEmpty()) return;
        // A paused track must not start to sound because of this.
        if (!Boolean.TRUE.equals(playing.invoke(state)) || Boolean.TRUE.equals(paused.invoke(state))) return;
        String playlist = (String) contextUri.invoke(state);
        // Most states only move the position; another look is needed when the queue or a transition changed.
        String moment = playlist + " " + revision.invoke(state) + " " + uid.invoke(current) + " "
                + provider.invoke(current) + " " + recipes.version();
        synchronized (this) {
            if (moment.equals(examined)) return;
            examined = moment;
        }
        Map<?, ?> about = (Map<?, ?>) contextMetadata.invoke(state);
        PlaybackLog.Track now = describe(current);
        if (!QueueTransitions.applies(playlist, about, now)) return;
        transitions.reportStart(now);
        Object modes = options.invoke(state);
        if (Boolean.TRUE.equals(shuffling.invoke(modes))) {
            transitions.note("shuffle is on: transitions are not delivered");
            return;
        }
        int total = number(about.get(TRACKS)) + number(about.get(EPISODES));
        List<PlaybackLog.Track> following = describeAll((List<?>) next.invoke(state));
        List<PlaybackLog.Track> played = describeAll((List<?>) previous.invoke(state));
        List<PlaybackLog.Track> tracks = PlayingContext.order(now, following, played, total);
        if (tracks == null) {
            transitions.note("playlist not fully known: total=" + total + " next="
                    + following.size() + " previous=" + played.size());
            return;
        }
        Map<Integer, Map<Object, Object>> changes = transitions.plan(playlist, tracks);
        if (changes.isEmpty()) return;
        Object by = origin.invoke(state);
        boolean repeats = Boolean.TRUE.equals(repeating.invoke(modes));
        ModuleLog.info("Mix probe: engine=" + about.get(ENGINE) + " repeating=" + repeats);
        // States are built on Spotify's own threads, which must not wait for a command.
        executor.execute(() -> {
            try {
                Object place = position.invoke(state, System.currentTimeMillis());
                long at = Boolean.TRUE.equals(present.invoke(place)) ? (Long) value.invoke(place) : 0;
                PlayingContext.Start start = new PlayingContext.Start(now.uid(), now.uri(), at, repeats,
                        (String) feature.invoke(by), (String) featureVersion.invoke(by), (String) viewUri.invoke(by));
                send(PlayingContext.play(start, playlist, about, tracks, changes), changes, total, at);
            } catch (Throwable failure) {
                onFailure(failure);
            }
        });
    }

    private void send(byte[] request, Map<Integer, Map<Object, Object>> changes, int total, long at)
            throws ReflectiveOperationException {
        ModuleLog.info("Mix probe: playlist handed over, changed=" + changes.keySet() + " of " + total + " at " + at);
        subscribe.invoke(call.invoke(channel, SERVICE, COMMAND, request), consumer(this::onResult),
                consumer(this::onFailure));
    }

    private void onResult(Object answer) {
        try {
            long error = WireFormat.varint((byte[]) answer, 1, 0);
            if (error == 0) transitions.succeeded();
            else transitions.failed();
            ModuleLog.info("Mix probe: handover " + (error == 0 ? "accepted" : "refused " + error + " "
                    + WireFormat.text((byte[]) answer, 2)));
        } catch (Throwable unreadable) {
            onFailure(unreadable);
        }
    }

    private void onFailure(Object failure) {
        transitions.failed();
        ModuleLog.error("Mix probe: playlist not handed over", failure instanceof Throwable cause ? cause : null);
    }

    private Object consumer(java.util.function.Consumer<Object> action) {
        return Proxy.newProxyInstance(consumer.getClassLoader(), new Class<?>[]{consumer}, (proxy, called, args) ->
                switch (called.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "ContextUpdater";
                    default -> {
                        action.accept(args[0]);
                        yield null;
                    }
                });
    }

    private List<PlaybackLog.Track> describeAll(List<?> items) throws ReflectiveOperationException {
        List<PlaybackLog.Track> tracks = new ArrayList<>(items.size());
        for (Object item : items) tracks.add(describe(item));
        return tracks;
    }

    private PlaybackLog.Track describe(Object item) throws ReflectiveOperationException {
        return new PlaybackLog.Track((String) uri.invoke(item), (String) uid.invoke(item),
                (String) provider.invoke(item), (Map<?, ?>) metadata.invoke(item));
    }

    private static int number(Object text) {
        try {
            return text == null ? 0 : Integer.parseInt(String.valueOf(text));
        } catch (NumberFormatException unknown) {
            return 0;
        }
    }

    private static Method method(ReflectionProfile profile, String role, ClassLoader loader)
            throws ReflectiveOperationException {
        Method method = (Method) profile.resolveMethod(role, loader);
        method.setAccessible(true);
        return method;
    }
}
