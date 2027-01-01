package io.github.igorcv88.spotenhance.features.library;

import android.app.Activity;
import android.app.BroadcastOptions;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;

import org.json.JSONException;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Asks Spotify, through {@link HostSearch}, about the catalog. This app itself has no internet access. */
public final class CatalogClient implements AutoCloseable {
    private static final String SPOTIFY = "com.spotify.music";
    private static final String SERVICE =
            "com.spotify.mediabrowserservice.mediabrowserservice.SpotifyMediaBrowserService";
    private static final long START_MS = 15_000;
    private static final long ANSWER_MS = 25_000;

    private final Context context;
    /** Only keeps Spotify running: Android does not deliver messages to a sleeping app. */
    private final ServiceConnection awake = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {}

        @Override
        public void onServiceDisconnected(ComponentName name) {}
    };

    public CatalogClient(Context context) {
        this.context = context.getApplicationContext();
        this.context.bindService(new Intent("android.media.browse.MediaBrowserService")
                .setComponent(new ComponentName(SPOTIFY, SERVICE)), awake, Context.BIND_AUTO_CREATE);
    }

    public List<TrackMatch> search(String query) throws IOException {
        String found = ask(new Intent().putExtra(HostSearch.QUERY, query)).getString(HostSearch.MATCHES);
        try {
            return found == null ? List.of() : TrackMatch.fromJson(found);
        } catch (JSONException unreadable) {
            throw new IOException("Unreadable answer", unreadable);
        }
    }

    public byte[] cover(TrackMatch match) throws IOException {
        return ask(new Intent().putExtra(HostSearch.COVER, match.image())).getByteArray(HostSearch.COVER);
    }

    private Bundle ask(Intent request) throws IOException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) throw new IOException("Needs Android 14");
        request.setAction(HostSearch.ACTION).setPackage(SPOTIFY).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        long deadline = SystemClock.elapsedRealtime() + START_MS;
        while (true) {
            CompletableFuture<Bundle> answer = new CompletableFuture<>();
            Bundle identity = BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle();
            context.sendOrderedBroadcast(request, null, identity, new BroadcastReceiver() {
                @Override
                public void onReceive(Context receiving, Intent intent) {
                    if (getResultCode() == Activity.RESULT_OK) answer.complete(getResultExtras(true));
                    else if (getResultCode() == Activity.RESULT_CANCELED) answer.complete(null);
                    else answer.completeExceptionally(new IOException("Spotify could not answer"));
                }
            }, null, Activity.RESULT_CANCELED, null, null);
            try {
                Bundle result = answer.get(ANSWER_MS, TimeUnit.MILLISECONDS);
                if (result != null) return result;
                // Nobody listened: Spotify is still starting.
                if (SystemClock.elapsedRealtime() > deadline) {
                    throw new IOException("Spotify did not answer; open it once and try again");
                }
                Thread.sleep(700);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("Cancelled", interrupted);
            } catch (ExecutionException failure) {
                throw new IOException(failure.getCause().getMessage(), failure);
            } catch (TimeoutException slow) {
                throw new IOException("Spotify took too long", slow);
            }
        }
    }

    @Override
    public void close() {
        context.unbindService(awake);
    }
}
