package io.github.igorcv88.spotenhance.features.mix;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.nio.charset.StandardCharsets;

import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/**
 * Beats of the catalog track next to a local one. The editor loads them only after it has chosen where
 * the transition starts, so the same request is made a moment earlier through Spotify's own client.
 */
final class CatalogBeats {
    private static final Pattern TRACK_URI = Pattern.compile("spotify:track:[A-Za-z0-9]{22}");
    private static final byte ADD_ALL = 16;

    private static final class Pending {
        final CompletableFuture<TrackBeats> result = new CompletableFuture<>();
        Object beats;
        Object waveform;
        Object subscription;
    }

    private final Map<String, Pending> tracks = new ConcurrentHashMap<>();
    private final Constructor<?> item;
    private final Constructor<?> items;
    private final Constructor<?> query;
    private final Method send;
    private final Method subscribe;
    private final Method dispose;
    private final Method read;
    private final Field value;
    private final Class<?> beatsType;
    private final Class<?> waveformType;
    private final Field beatList;
    private final Field beatTime;
    private final Field beatPosition;
    private final Field bucketMs;
    private final Field low;
    private final Field mid;
    private final Field level;
    private volatile Object client;
    private volatile String caller;

    CatalogBeats(ClassLoader loader, ReflectionProfile profile) throws ReflectiveOperationException {
        item = (Constructor<?>) profile.resolveMethod("mix.queryItem", loader);
        items = (Constructor<?>) profile.resolveMethod("mix.queryItems", loader);
        query = (Constructor<?>) profile.resolveMethod("mix.query", loader);
        send = (Method) profile.resolveMethod("mix.sendQuery", loader);
        subscribe = (Method) profile.resolveMethod("mix.subscribe", loader);
        dispose = (Method) profile.resolveMethod("mix.dispose", loader);
        read = (Method) profile.resolveMethod("mix.readAnswer", loader);
        value = profile.resolveField("mix.trackDataValue", loader);
        beatsType = profile.resolveMethod("mix.trackBeats", loader).getDeclaringClass();
        waveformType = profile.resolveMethod("mix.trackWaveform", loader).getDeclaringClass();
        beatList = profile.resolveField("mix.beatList", loader);
        beatTime = profile.resolveField("mix.beatTime", loader);
        beatPosition = profile.resolveField("mix.beatPosition", loader);
        bucketMs = profile.resolveField("mix.waveformBucket", loader);
        low = profile.resolveField("mix.waveformLow", loader);
        mid = profile.resolveField("mix.waveformMid", loader);
        level = profile.resolveField("mix.waveformValue", loader);
    }

    void useClient(Object client, String caller) {
        this.client = client;
        this.caller = caller;
    }

    /** Requests the beats of the catalog tracks that an encoded request names, once per track. */
    void startMentioned(byte[] request) {
        Matcher uris = TRACK_URI.matcher(new String(request, StandardCharsets.ISO_8859_1));
        while (uris.find()) start(uris.group());
    }

    private void start(String uri) {
        Object sender = client;
        if (sender == null) return;
        Pending pending = new Pending();
        if (tracks.putIfAbsent(uri, pending) != null) return;
        try {
            Object answers = ask(sender, uri, beatsType, waveformType);
            // Reading the answer passes through onTrackData below.
            Object onAnswer = consumer(answer -> {
                read.invoke(answer, beatsType, uri);
                read.invoke(answer, waveformType, uri);
            });
            Object onError = consumer(failure -> {
                tracks.remove(uri, pending);
                pending.result.complete(null);
            });
            Object subscription = subscribe.invoke(answers, onAnswer, onError);
            synchronized (pending) {
                pending.subscription = subscription;
            }
            if (pending.result.isDone()) dispose.invoke(subscription);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            tracks.remove(uri, pending);
            pending.result.complete(null);
            ModuleLog.error("Mix probe: beats not requested", failure);
        }
    }

    /** Loads one kind of data of a catalog track. Waits, so never call it on a thread of Spotify. */
    Object load(String uri, Class<?> type, long waitMs) throws Exception {
        Object sender = client;
        if (sender == null) throw new IOException("Spotify has not loaded any track data yet");
        CompletableFuture<Object> result = new CompletableFuture<>();
        Object subscription = subscribe.invoke(ask(sender, uri, type), consumer(answer -> {
            Object found = value.get(read.invoke(answer, type, uri));
            // The first answer can be empty while the data is still being fetched.
            if (found != null) result.complete(found);
        }), consumer(failure -> result.completeExceptionally((Throwable) failure)));
        try {
            return result.get(waitMs, TimeUnit.MILLISECONDS);
        } finally {
            dispose.invoke(subscription);
        }
    }

    private Object ask(Object sender, String uri, Class<?>... types) throws ReflectiveOperationException {
        ArrayList<Object> wanted = new ArrayList<>();
        for (Class<?> type : types) wanted.add(item.newInstance(uri, type, false));
        return send.invoke(sender, query.newInstance(caller, false, items.newInstance(wanted, ADD_ALL)));
    }

    private interface Action {
        void accept(Object value) throws Exception;
    }

    private Object consumer(Action action) {
        Class<?> type = subscribe.getParameterTypes()[0];
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) ->
                switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "CatalogBeats";
                    default -> {
                        action.accept(args[0]);
                        yield null;
                    }
                });
    }

    /** Called for everything that Spotify reads about a catalog track. */
    void onTrackData(String uri, Object data) throws ReflectiveOperationException {
        Pending pending = data == null ? null : tracks.get(uri);
        if (pending == null || pending.result.isDone()) return;
        Object subscription;
        synchronized (pending) {
            if (beatsType.isInstance(data)) pending.beats = data;
            if (waveformType.isInstance(data)) pending.waveform = data;
            if (pending.beats == null || pending.waveform == null) return;
            pending.result.complete(read(pending.beats, pending.waveform));
            pending.beats = pending.waveform = null;
            subscription = pending.subscription;
        }
        if (subscription != null) dispose.invoke(subscription);
    }

    private TrackBeats read(Object beats, Object waveform) throws ReflectiveOperationException {
        List<?> list = (List<?>) beatList.get(beats);
        double[] times = new double[list.size()];
        int[] positions = new int[list.size()];
        for (int i = 0; i < times.length; i++) {
            times[i] = beatTime.getFloat(list.get(i)) * 1000d;
            positions[i] = beatPosition.getInt(list.get(i));
        }
        int bucket = bucketMs.getInt(waveform);
        double end = bucket <= 0 ? Double.MAX_VALUE
                : TrackBeats.audibleEnd(levels(low.get(waveform)), levels(mid.get(waveform)), bucket);
        return TrackBeats.of(times, positions, end);
    }

    private byte[] levels(Object values) throws IllegalAccessException {
        List<?> list = (List<?>) values;
        byte[] out = new byte[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = level.getByte(list.get(i));
        return out;
    }

    /** Returns null when the beats are unknown or not here in time. */
    TrackBeats get(String uri, long waitMs) {
        Pending pending = uri == null ? null : tracks.get(uri);
        if (pending == null) return null;
        try {
            return pending.result.get(waitMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (TimeoutException | ExecutionException unavailable) {
            return null;
        }
    }
}
