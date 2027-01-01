package io.github.igorcv88.spotenhance.features.library;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import io.github.igorcv88.spotenhance.bootstrap.MixHookAllowlist;
import io.github.igorcv88.spotenhance.bootstrap.ModuleLog;
import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/** Runs inside Spotify: answers the library screen's questions about the catalog with Spotify's own search. */
public final class HostSearch {
    public static final String SERVICES = "library.services";
    static final String MODULE = "io.github.igorcv88.spotenhance";
    static final String ACTION = MODULE + ".FIND_TRACK";
    static final String QUERY = "query";
    static final String COVER = "cover";
    static final String MATCHES = "matches";
    private static final String CALLER = "android-search-onlineproto";
    private static final int WAIT_SECONDS = 8;
    /** Answers travel through a channel that holds one megabyte for the whole app. */
    private static final int MAX_COVER = 500_000;

    private final List<Object> factories = new CopyOnWriteArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "library-search");
        thread.setDaemon(true);
        return thread;
    });
    private final Class<?> searchType;
    private final Method create;
    private final Method search;
    private final Method subscribe;
    private final Method bytes;

    private HostSearch(ClassLoader loader, ReflectionProfile profile) throws ReflectiveOperationException {
        create = method(profile, "library.createService", loader);
        search = method(profile, "library.search", loader);
        searchType = search.getDeclaringClass();
        subscribe = method(profile, "mix.subscribeSingle", loader);
        bytes = method(profile, "mix.messageBytes", loader);
    }

    /** Returns null when the search is not available. */
    public static HostSearch install(Context context, ClassLoader loader, ReflectionProfile profile) {
        if (!profile.methodTargets().containsKey(SERVICES)) return null;
        // Older versions cannot say who sent a request.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null;
        try {
            HostSearch host = new HostSearch(loader, profile);
            if (!MixHookAllowlist.isAllowed(profile.methodTarget(SERVICES).descriptor(), false)) return null;
            XposedBridge.hookMethod((Constructor<?>) profile.resolveMethod(SERVICES, loader), new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!param.hasThrowable()) host.factories.add(0, param.thisObject);
                }
            });
            context.registerReceiver(host.receiver(), new IntentFilter(ACTION), Context.RECEIVER_EXPORTED);
            ModuleLog.info("Library search: active");
            return host;
        } catch (Throwable failure) {
            ModuleLog.error("Library search: not available", failure);
            return null;
        }
    }

    private BroadcastReceiver receiver() {
        return new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (!isOrderedBroadcast() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                        || !MODULE.equals(getSentFromPackage())) return;
                String query = intent.getStringExtra(QUERY);
                String cover = intent.getStringExtra(COVER);
                PendingResult result = goAsync();
                worker.execute(() -> {
                    try {
                        Bundle answer = new Bundle();
                        if (query != null) answer.putString(MATCHES, TrackMatch.toJson(find(query)));
                        if (cover != null) answer.putByteArray(COVER, download(cover));
                        result.setResultExtras(answer);
                        result.setResultCode(Activity.RESULT_OK);
                    } catch (Throwable failure) {
                        ModuleLog.error("Library search: failed", failure);
                        result.setResultCode(Activity.RESULT_FIRST_USER);
                    } finally {
                        result.finish();
                    }
                });
            }
        };
    }

    /** Waits for the answer, so never call it on a thread of Spotify. */
    public List<TrackMatch> find(String query) throws Exception {
        Exception last = new IOException("Spotify is not connected");
        // The newest one belongs to the signed-in session; an older one may not be allowed to search.
        for (Object factory : factories) {
            try {
                Map<String, String> parameters = TrackMatch.parameters(query, UUID.randomUUID().toString(),
                        Locale.getDefault().toString(), System.currentTimeMillis());
                Object service = create.invoke(factory, searchType, CALLER);
                byte[] answer = await(search.invoke(service, parameters, Map.of()));
                List<TrackMatch> matches = TrackMatch.read(answer);
                ModuleLog.info("Library search: " + matches.size() + " tracks in " + answer.length + " bytes");
                return matches;
            } catch (Exception failure) {
                last = failure;
                Throwable reason = failure.getCause() == null ? failure : failure.getCause();
                ModuleLog.info("Library search: one client failed: " + reason.getClass().getName());
            }
        }
        throw last;
    }

    private byte[] await(Object single) throws Exception {
        CompletableFuture<byte[]> answer = new CompletableFuture<>();
        subscribe.invoke(single, consumer(message -> {
            try {
                answer.complete((byte[]) bytes.invoke(message));
            } catch (ReflectiveOperationException | RuntimeException failure) {
                answer.completeExceptionally(failure);
            }
        }), consumer(failure -> answer.completeExceptionally((Throwable) failure)));
        return answer.get(WAIT_SECONDS, TimeUnit.SECONDS);
    }

    private Object consumer(java.util.function.Consumer<Object> action) {
        Class<?> type = subscribe.getParameterTypes()[0];
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, called, args) ->
                switch (called.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "HostSearch";
                    default -> {
                        action.accept(args[0]);
                        yield null;
                    }
                });
    }

    private static byte[] download(String image) throws IOException {
        String address = new TrackMatch("", "", "", "", image).imageUrl();
        if (address == null) throw new IOException("not a Spotify cover");
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(WAIT_SECONDS * 500);
        connection.setReadTimeout(WAIT_SECONDS * 500);
        connection.setInstanceFollowRedirects(false);
        try (InputStream in = connection.getInputStream()) {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("no cover");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            for (int count; (count = in.read(buffer)) >= 0; ) {
                out.write(buffer, 0, count);
                if (out.size() > MAX_COVER) throw new IOException("cover too large");
            }
            return out.toByteArray();
        } finally {
            connection.disconnect();
        }
    }

    private static Method method(ReflectionProfile profile, String role, ClassLoader loader)
            throws ReflectiveOperationException {
        Method method = (Method) profile.resolveMethod(role, loader);
        method.setAccessible(true);
        return method;
    }
}
