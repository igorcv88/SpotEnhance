package io.github.igorcv88.spotenhance.features.mix;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

import io.github.igorcv88.spotenhance.features.library.TrackMatch;

/**
 * Spotify's own tempo and key for the copies that the user matched with a catalog track in "Adjust library".
 * Such a copy carries the exact names of that track, so the track is found again through them, also for copies
 * made before this existed. Everything happens in the background; the link is kept on the phone.
 *
 * @param <D> Spotify's tempo data
 */
final class OfficialTracks<D> {
    interface Search {
        List<TrackMatch> find(String query) throws Exception;
    }

    interface Data<D> {
        D load(String trackUri) throws Exception;
    }

    private static final String COPY_MARK = " 44k";
    static final long RETRY_MS = 30_000;

    private static final class Task<D> {
        final CompletableFuture<D> result = new CompletableFuture<>();
        volatile long failedAt = -1;
    }

    private final Map<String, Task<D>> tasks = new ConcurrentHashMap<>();
    private final LocalRecipes links;
    private final Predicate<String> copies;
    private final Search search;
    private final Data<D> data;
    private final Executor executor;
    private final LongSupplier clock;
    private final Consumer<String> log;
    private final Consumer<String> ready;

    /**
     * @param copies whether a local track is a copy made by "Adjust library"
     * @param ready told about each local track whose lookup is over
     */
    OfficialTracks(LocalRecipes links, Predicate<String> copies, Search search, Data<D> data, Executor executor,
            LongSupplier clock, Consumer<String> log, Consumer<String> ready) {
        this.links = links;
        this.copies = copies;
        this.search = search;
        this.data = data;
        this.executor = executor;
        this.clock = clock;
        this.log = log;
        this.ready = ready;
    }

    /** Starts the lookup once; one that failed, such as without a connection, starts again after a while. */
    void start(String uri) {
        Task<D> fresh = new Task<>();
        Task<D> used = tasks.compute(uri, (key, known) -> known == null
                || known.failedAt >= 0 && clock.getAsLong() - known.failedAt >= RETRY_MS ? fresh : known);
        if (used != fresh) return;
        executor.execute(() -> {
            D found = null;
            try {
                found = load(uri);
            } catch (Exception | LinkageError failure) {
                fresh.failedAt = clock.getAsLong();
                log.accept("official track not loaded: " + failure);
            }
            fresh.result.complete(found);
            ready.accept(uri);
        });
    }

    boolean isPending(String uri) {
        Task<D> task = tasks.get(uri);
        return task != null && !task.result.isDone();
    }

    /** Returns null when the track has no official data or they are not here in time. */
    D get(String uri, long waitMs) {
        Task<D> task = tasks.get(uri);
        if (task == null) return null;
        try {
            return task.result.get(waitMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (TimeoutException | ExecutionException unavailable) {
            return null;
        }
    }

    private D load(String uri) throws Exception {
        String track = links.get(uri);
        if (track == null) {
            // Without an artist the copy kept the names of its file, so no track was chosen.
            if (LocalUris.artist(uri).isBlank() || !copies.test(uri)) return null;
            track = find(uri);
            if (track == null) {
                log.accept("no catalog track with the names of " + uri);
                return null;
            }
            links.put(uri, track);
        }
        D loaded = data.load(track);
        log.accept("official data of " + track + " used for " + uri);
        return loaded;
    }

    private String find(String uri) throws Exception {
        String title = LocalUris.title(uri);
        if (title.endsWith(COPY_MARK)) title = title.substring(0, title.length() - COPY_MARK.length());
        String artists = LocalUris.artist(uri);
        String sameNames = null;
        for (String query : List.of(TrackMatch.query(title + " " + artists.split(",")[0]),
                TrackMatch.query(artists + " " + title))) {
            List<TrackMatch> found = search.find(query);
            if (found == null) throw new IOException("search not available");
            for (TrackMatch match : found) {
                if (!same(match.name(), title) || !same(match.artists(), artists)) continue;
                if (same(match.album(), LocalUris.album(uri))) return match.uri();
                if (sameNames == null) sameNames = match.uri();
            }
        }
        // The same recording can be on a single and on an album.
        return sameNames;
    }

    private static boolean same(String one, String other) {
        return plain(one).equals(plain(other));
    }

    private static String plain(String text) {
        return text == null ? "" : text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
