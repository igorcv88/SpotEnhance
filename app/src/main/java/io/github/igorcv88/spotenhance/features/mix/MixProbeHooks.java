package io.github.igorcv88.spotenhance.features.mix;

import android.app.AndroidAppHelper;
import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import io.github.igorcv88.spotenhance.bootstrap.FeatureHealth;
import io.github.igorcv88.spotenhance.bootstrap.MixHookAllowlist;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/** Installs the hooks behind {@link MixPreviewProbe} and {@link LocalMixGate}; either all are active or none is. */
public final class MixProbeHooks {
    public static final String SEND_SIGNAL = "mix.sendSignal";
    public static final String PLAYER_STATE = "artwork.playerStateBuild";
    public static final String PLAYLIST_ITEM = "mix.playlistItem";
    public static final String ITEM_SIGNAL = "mix.itemSignal";
    public static final String COMPUTED = "mix.computedTransitions";
    public static final String TRACK_DATA = "mix.trackData";
    public static final String TRACK_DATA_SOURCE = "mix.trackDataSource";
    public static final String QUEUE_SERVICE = "mix.queueService";
    public static final String OPEN_STREAM = "mix.openStream";
    public static final String STREAM_MESSAGE = "mix.streamMessage";
    public static final String OBSERVABLE_STREAM = "mix.observableStream";
    public static final String VERIFY_SAVE = "mix.verifySave";
    public static final String PLAY = "mix.play";
    public static final String PLAY_DIRECT = "mix.playDirect";
    public static final String PAGE_FAILED = "mix.pageFailed";
    /** What Spotify's own parser uses when the mode is not given; 0 is invalid and crashes it. */
    private static final int KEY_MODE_UNKNOWN = 3;
    private static final long ANALYSIS_WAIT_MS = 8000;
    private static final long BEATS_WAIT_MS = 2500;
    private static final int MAX_COMPUTED_LOGS = 40;
    private static final int ITEM_ID = 0;
    private static final int ITEM_URI = 2;
    private static final int ITEM_PERMISSIONS = 5;
    private static final int ITEM_METADATA = 6;
    /** Spotify's own value for "Ready". */
    private static final int PERMISSION_READY = 1;
    private static final String RECIPES_FILE = "spotenhance-mix.properties";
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
            PlaybackLog playback = new PlaybackLog(line -> ModuleLog.info("Mix probe: " + line));
            LocalRecipes recipes = new LocalRecipes(MixProbeHooks::recipesFile);
            QueueTransitions transitions = new QueueTransitions(recipes::get,
                    line -> ModuleLog.info("Mix probe: " + line));
            QueueUpdater queue = new QueueUpdater(loader, profile, transitions, singleThread("mix-queue"));
            installed.add(hook(loader, profile, QUEUE_SERVICE, false, queue.serviceObserver()));
            installed.add(hook(loader, profile, PLAYER_STATE, false,
                    stateObserver(loader, profile, probe, playback, recipes, transitions, queue)));
            installed.add(hook(loader, profile, PLAY, false, playObserver(loader, profile, playback)));
            installed.add(hook(loader, profile, PLAY_DIRECT, false, playObserver(loader, profile, playback)));
            installed.add(hook(loader, profile, SEND_SIGNAL, true, signalEditor(loader, profile, probe)));
            LocalMixGate gate = new LocalMixGate(line -> ModuleLog.info("Mix probe: " + line), recipes);
            PlaylistRefresh refresh = new PlaylistRefresh(loader, profile);
            installed.add(hook(loader, profile, OPEN_STREAM, false, refresh.openObserver()));
            installed.add(hook(loader, profile, STREAM_MESSAGE, false, refresh.messageObserver()));
            installed.add(hook(loader, profile, OBSERVABLE_STREAM, true, refresh.streamExtender()));
            // The save guard goes first: the editor must never open for a local pair without it.
            installed.add(hook(loader, profile, ITEM_SIGNAL, true, saveGuard(loader, profile, gate, refresh)));
            installed.add(hook(loader, profile, VERIFY_SAVE, true, saveVerifier(loader, profile, gate)));
            installed.add(hook(loader, profile, PLAYLIST_ITEM, true, itemUnlocker(loader, profile, gate)));
            LocalAnalyses analyses = new LocalAnalyses(
                    uri -> LocalFileAnalyzer.analyze(AndroidAppHelper.currentApplication(), uri),
                    singleThread("mix-analysis"), line -> ModuleLog.info("Mix probe: " + line));
            CatalogBeats catalog = new CatalogBeats(loader, profile);
            installed.add(hook(loader, profile, TRACK_DATA_SOURCE, false, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!param.hasThrowable()) catalog.useClient(param.args[0], (String) param.args[2]);
                }
            }));
            installed.add(hook(loader, profile, COMPUTED, true, computedCompleter(loader, profile, analyses, catalog)));
            installed.add(hook(loader, profile, TRACK_DATA, true, trackDataProvider(loader, profile, analyses, catalog)));
            installed.add(hook(loader, profile, PAGE_FAILED, false, failureObserver(loader, profile)));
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
            MixPreviewProbe probe, PlaybackLog playbackLog, LocalRecipes recipes, QueueTransitions transitions,
            QueueUpdater queue) throws ReflectiveOperationException {
        Method uid = method(profile, "artwork.trackUid", loader);
        Method provider = method(profile, "mix.trackProvider", loader);
        Method next = method(profile, "mix.nextTracks", loader);
        Method contextMetadata = method(profile, "mix.contextMetadata", loader);
        Method revision = method(profile, "mix.queueRevision", loader);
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
            private String examined;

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
                    List<?> upcoming = (List<?>) next.invoke(state);
                    List<PlaybackLog.Track> shown = new ArrayList<>();
                    shown.add(describe(current));
                    for (Object item : upcoming.subList(0, Math.min(PlaybackLog.SHOWN_TRACKS, upcoming.size()))) {
                        shown.add(describe(item));
                    }
                    playbackLog.onState((String) context.invoke(state), (Map<?, ?>) contextMetadata.invoke(state),
                            (String) revision.invoke(state), upcoming.size(), shown);
                    updateQueue(state, current, upcoming);
                } catch (Throwable unreadable) {
                    // States are frequent; one line is enough to explain a silent probe.
                    if (!failed) ModuleLog.error("Mix probe: player state unreadable", unreadable);
                    failed = true;
                }
            }

            private void updateQueue(Object state, Object current, List<?> upcoming)
                    throws ReflectiveOperationException {
                if (upcoming.isEmpty() || !queue.ready() || recipes.isEmpty()) return;
                // Most states only move the position; the queue needs a look when something in it changed.
                String position = context.invoke(state) + " " + revision.invoke(state) + " " + uid.invoke(current)
                        + " " + recipes.version();
                synchronized (this) {
                    if (position.equals(examined)) return;
                    examined = position;
                }
                List<PlaybackLog.Track> tracks = new ArrayList<>();
                tracks.add(describe(current));
                for (Object item : upcoming) tracks.add(describe(item));
                Map<Integer, Map<Object, Object>> changes = transitions.plan((String) context.invoke(state),
                        (Map<?, ?>) contextMetadata.invoke(state), tracks);
                if (!changes.isEmpty()) queue.send(state, (String) revision.invoke(state), upcoming, changes);
            }

            private PlaybackLog.Track describe(Object item) throws ReflectiveOperationException {
                return new PlaybackLog.Track((String) uri.invoke(item), (String) uid.invoke(item),
                        (String) provider.invoke(item), (Map<?, ?>) metadata.invoke(item));
            }
        };
    }

    private static XC_MethodHook playObserver(ClassLoader loader, ReflectionProfile profile, PlaybackLog playback)
            throws ReflectiveOperationException {
        Method bytes = method(profile, "mix.messageBytes", loader);
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                // A resumed coroutine passes the method again without a request.
                if (param.args[0] == null) return;
                try {
                    playback.onPlay((byte[]) bytes.invoke(param.args[0]));
                } catch (Throwable unreadable) {
                    ModuleLog.error("Mix probe: play request unreadable", unreadable);
                }
            }
        };
    }

    private static ExecutorService singleThread(String name) {
        return Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    private static File recipesFile() {
        Context app = AndroidAppHelper.currentApplication();
        return app == null ? null : new File(app.getFilesDir(), RECIPES_FILE);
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

    /** Logs the transitions the editor starts from and completes those of pairs with a local track. */
    private static XC_MethodHook computedCompleter(ClassLoader loader, ReflectionProfile profile,
            LocalAnalyses analyses, CatalogBeats catalog)
            throws ReflectiveOperationException {
        Method bytes = method(profile, "mix.messageBytes", loader);
        Method parse = method(profile, "mix.parseMessage", loader);
        Object answerType = profile.resolveField("mix.computedDefault", loader).get(null);
        AtomicInteger remaining = new AtomicInteger(MAX_COMPUTED_LOGS);
        return new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                // The coroutine runs twice: first with the request, then without it when the answer arrives.
                analyse(param.args[0]);
                write("computed request", param.args[0]);
                if (param.hasThrowable()) {
                    ModuleLog.error("Mix probe: computed answer failed", param.getThrowable());
                } else {
                    write("computed answer", param.getResult());
                    complete(param);
                }
            }

            /** The editor asks for a transition first, which gives the analysis a head start. */
            private void analyse(Object request) {
                if (!bytes.getDeclaringClass().isInstance(request)) return;
                try {
                    byte[] encoded = (byte[]) bytes.invoke(request);
                    if (!LocalUris.mentionedIn(encoded)) return;
                    analyses.startMentioned(encoded);
                    catalog.startMentioned(encoded);
                } catch (Throwable failure) {
                    ModuleLog.error("Mix probe: analysis not started", failure);
                }
            }

            private void complete(MethodHookParam param) {
                if (!answerType.getClass().isInstance(param.getResult())) return;
                try {
                    byte[] completed = LocalTransition.complete(
                            (byte[]) bytes.invoke(param.getResult()), this::beats);
                    if (completed == null) return;
                    param.setResult(parse.invoke(null, answerType, completed));
                    ModuleLog.info("Mix probe: starting transition set for a local pair on "
                            + Thread.currentThread().getName());
                } catch (Throwable failure) {
                    ModuleLog.error("Mix probe: computed answer left unchanged", failure);
                }
            }

            private TrackBeats beats(String uri) {
                long wait = Looper.myLooper() == Looper.getMainLooper() ? 0 : BEATS_WAIT_MS;
                TrackBeats beats = LocalUris.isLocal(uri)
                        ? TrackBeats.of(analyses.get(uri, ANALYSIS_WAIT_MS * wait / BEATS_WAIT_MS))
                        : catalog.get(uri, wait);
                ModuleLog.info("Mix probe: beats of the " + (LocalUris.isLocal(uri) ? "local" : "catalog") + " track: "
                        + (beats == null ? "unknown" : beats.bpm() + " bpm, " + beats.downbeatsMs().length
                        + " bars, music until " + Math.round(beats.endMs()) + " ms"));
                return beats;
            }

            private void write(String name, Object message) {
                // Anything else, such as the marker of a suspended coroutine, is not a message.
                if (!bytes.getDeclaringClass().isInstance(message) || remaining.getAndDecrement() <= 0) return;
                try {
                    MessageLog.write(line -> ModuleLog.info("Mix probe: " + line), name, (byte[]) bytes.invoke(message));
                } catch (Throwable unreadable) {
                    ModuleLog.error("Mix probe: " + name + " unreadable", unreadable);
                }
            }
        };
    }

    /** The page only says that something went wrong; the exception names what. */
    private static XC_MethodHook failureObserver(ClassLoader loader, ReflectionProfile profile)
            throws ReflectiveOperationException {
        Class<?> editor = profile.resolveMethod("mix.editorPage", loader).getDeclaringClass();
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (editor.isInstance(param.thisObject)) ModuleLog.info("Mix probe: editor failed: " + param.args[0]);
            }
        };
    }

    /**
     * The catalog has no data for local files; length, title and artist are in the URI itself,
     * tempo, key, beats and waveform come from the file, the cover is given as unknown.
     */
    private static XC_MethodHook trackDataProvider(ClassLoader loader, ReflectionProfile profile,
            LocalAnalyses analyses, CatalogBeats catalog)
            throws ReflectiveOperationException {
        Method type = method(profile, "mix.trackDataType", loader);
        Field value = profile.resolveField("mix.trackDataValue", loader);
        Object found = profile.resolveField("mix.trackDataFound", loader).get(null);
        Constructor<?> result = (Constructor<?>) profile.resolveMethod("mix.trackDataResult", loader);
        Constructor<?> status = (Constructor<?>) profile.resolveMethod("mix.trackDataStatus", loader);
        Constructor<?> length = (Constructor<?>) profile.resolveMethod("mix.trackLength", loader);
        Constructor<?> identity = (Constructor<?>) profile.resolveMethod("mix.trackIdentity", loader);
        Constructor<?> artist = (Constructor<?>) profile.resolveMethod("mix.trackArtist", loader);
        Constructor<?> tempo = (Constructor<?>) profile.resolveMethod("mix.trackTempo", loader);
        Constructor<?> key = (Constructor<?>) profile.resolveMethod("mix.trackKey", loader);
        Constructor<?> cover = (Constructor<?>) profile.resolveMethod("mix.trackCover", loader);
        Constructor<?> images = (Constructor<?>) profile.resolveMethod("mix.trackImages", loader);
        LocalMixData mixData = new LocalMixData(loader, profile);
        Set<String> missing = ConcurrentHashMap.newKeySet();
        return new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                String uri = (String) param.args[0];
                if (uri == null || param.args[1] == null || param.hasThrowable()) return;
                try {
                    if (param.getResult() == null) return;
                    Object present = value.get(param.getResult());
                    if (!LocalUris.isLocal(uri)) {
                        catalog.onTrackData(uri, present);
                        if (mixData.isWaveform(present) && missing.add("catalog waveform")) {
                            ModuleLog.info("Mix probe: catalog waveform " + mixData.describe(present));
                        }
                        return;
                    }
                    if (present != null) return;
                    Class<?> wanted = (Class<?>) type.invoke(param.args[1]);
                    Object data = localData(wanted, uri);
                    if (missing.add(wanted.getName())) {
                        ModuleLog.info("Mix probe: no catalog data " + wanted.getName() + " for local tracks"
                                + (data != null ? ", supplied" : ""));
                    }
                    if (data == null) return;
                    // Spotify hashes these on its main thread, where an invalid value would end the app.
                    data.hashCode();
                    param.setResult(result.newInstance(uri, data, status.newInstance(true, found)));
                } catch (Throwable failure) {
                    ModuleLog.error("Mix probe: track data left unchanged", failure);
                }
            }

            private TrackAnalysis analysis(String uri) {
                boolean mainThread = Looper.myLooper() == Looper.getMainLooper();
                return analyses.get(uri, mainThread ? 0 : ANALYSIS_WAIT_MS);
            }

            private Object localData(Class<?> wanted, String uri) throws ReflectiveOperationException {
                long durationMs = LocalUris.durationMs(uri);
                if (wanted == length.getDeclaringClass() && durationMs > 0) {
                    // Kotlin stores a duration as nanoseconds shifted by one bit.
                    return length.newInstance(durationMs * 1_000_000L << 1, List.of(), List.of(), List.of());
                }
                if (wanted == identity.getDeclaringClass()) {
                    String name = LocalUris.artist(uri);
                    List<?> artists = name.isEmpty() ? List.of() : List.of(artist.newInstance(name, ""));
                    return identity.newInstance(LocalUris.title(uri), "", "", artists, null, List.of());
                }
                // Only the editor asks for these two.
                if (mixData.provides(wanted)) {
                    analyses.start(uri);
                    TrackAnalysis analysis = analysis(uri);
                    return analysis == null ? null : mixData.create(wanted, analysis);
                }
                // The editor refuses to open without these two, but accepts them as unknown.
                if (wanted == tempo.getDeclaringClass()) {
                    TrackAnalysis analysis = analysis(uri);
                    double bpm = analysis != null && analysis.hasBeats() ? analysis.grid().bpm() : 0;
                    String camelot = analysis != null && analysis.camelot() != null ? analysis.camelot() : "";
                    return tempo.newInstance(bpm, "", KEY_MODE_UNKNOWN, key.newInstance(camelot, ""));
                }
                if (wanted == cover.getDeclaringClass()) {
                    return cover.newInstance(images.newInstance(List.of(), null, 1), null, null, null, null, null);
                }
                return null;
            }
        };
    }

    private static XC_MethodHook itemUnlocker(ClassLoader loader, ReflectionProfile profile, LocalMixGate gate)
            throws ReflectiveOperationException {
        Constructor<?> permission = (Constructor<?>) profile.resolveMethod("mix.itemPermission", loader);
        Field name = profile.resolveField("mix.permissionName", loader);
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Map<?, ?> unlocked = gate.unlock((String) param.args[ITEM_ID], (String) param.args[ITEM_URI],
                            (Map<?, ?>) param.args[ITEM_METADATA]);
                    if (unlocked != null) param.args[ITEM_METADATA] = unlocked;
                    List<?> permissions = gate.permitSaving((String) param.args[ITEM_URI],
                            (List<?>) param.args[ITEM_PERMISSIONS], this::nameOf, this::savePermission);
                    if (permissions != null) param.args[ITEM_PERMISSIONS] = permissions;
                } catch (Throwable failure) {
                    ModuleLog.error("Mix probe: playlist item left unchanged", failure);
                }
            }

            private String nameOf(Object present) {
                try {
                    return (String) name.get(present);
                } catch (IllegalAccessException failure) {
                    throw new IllegalStateException(failure);
                }
            }

            private Object savePermission() {
                try {
                    return permission.newInstance(PERMISSION_READY, LocalMixGate.SAVE_SIGNAL, new byte[0]);
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException(failure);
                }
            }
        };
    }

    private static XC_MethodHook saveGuard(ClassLoader loader, ReflectionProfile profile, LocalMixGate gate,
            PlaylistRefresh refresh)
            throws ReflectiveOperationException {
        Method bytes = method(profile, "mix.bytes", loader);
        Constructor<?> failed = (Constructor<?>) profile.resolveMethod("mix.failedResult", loader);
        Constructor<?> succeeded = (Constructor<?>) profile.resolveMethod("mix.succeededResult", loader);
        Constructor<?> reason = (Constructor<?>) profile.resolveMethod("mix.failure", loader);
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                String signal = (String) param.args[2];
                if (!LocalMixGate.SAVE_SIGNAL.equals(signal)) return;
                Object payload = param.args[3];
                // Spotify's own result types; the callers only look at success or failure.
                switch (gate.save(signal, (String) param.args[1],
                        payload == null ? null : (byte[]) bytes.invoke(payload))) {
                    case KEPT -> {
                        param.setResult(succeeded.newInstance(List.of()));
                        refresh.refresh();
                    }
                    case FAILED -> param.setResult(failed.newInstance(reason.newInstance("Not saved: local track", -1)));
                    case PASS_ON -> { }
                }
            }
        };
    }

    /** After a save Spotify waits for the official playlist to show the transition; ours never appears there. */
    private static XC_MethodHook saveVerifier(ClassLoader loader, ReflectionProfile profile, LocalMixGate gate)
            throws ReflectiveOperationException {
        Object done = profile.resolveField("mix.unit", loader).get(null);
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                // A resumed coroutine passes the method again without the item.
                if (param.args[0] != null && gate.keeps((String) param.args[0])) param.setResult(done);
            }
        };
    }

    private static Method method(ReflectionProfile profile, String role, ClassLoader loader)
            throws ReflectiveOperationException {
        return (Method) profile.resolveMethod(role, loader);
    }
}
