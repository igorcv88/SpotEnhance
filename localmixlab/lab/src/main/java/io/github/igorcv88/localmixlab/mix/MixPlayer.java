package io.github.igorcv88.localmixlab.mix;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.io.IOException;

/**
 * Plays one plan at a time while the lab is on screen. Main thread only; rendering runs on its own
 * thread and reports back to the main thread.
 */
public final class MixPlayer {
    private static final int BLOCK = 1024;
    private static final int BUFFER_FRAMES = MixRenderer.RATE / 2;

    public enum End { STOPPED, FINISHED, INTERRUPTED, FAILED }

    public interface Listener {
        /** @param failure the cause when {@code end} is {@link End#FAILED}, otherwise {@code null} */
        void onEnded(End end, double positionMs, int underruns, Throwable failure);
    }

    private static final class Session {
        AudioTrack track;
        Thread thread;
        double startMs;
        double lastMs;
        volatile boolean stopping;
    }

    private final Context context;
    private final AudioManager audio;
    private final MixRenderer.Opener opener;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(change -> {
                if (change < 0) end(End.INTERRUPTED, null);
            }, main).build();
    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            end(End.INTERRUPTED, null);
        }
    };
    private Session session;

    public MixPlayer(Context context, MixRenderer.Opener opener, Listener listener) {
        this.context = context.getApplicationContext();
        this.audio = this.context.getSystemService(AudioManager.class);
        this.opener = opener;
        this.listener = listener;
    }

    public boolean isPlaying() {
        return session != null;
    }

    /** Returns {@code false} when another app keeps the audio focus. */
    public boolean start(MixPlan plan, double positionMs) {
        stop();
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false;
        Session next = new Session();
        next.startMs = next.lastMs = positionMs;
        try {
            next.track = new AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(MixRenderer.RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(BUFFER_FRAMES * 4)
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
        } catch (UnsupportedOperationException unavailable) {
            audio.abandonAudioFocusRequest(focus);
            return false;
        }
        session = next;
        context.registerReceiver(unplugged,
                new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), Context.RECEIVER_NOT_EXPORTED);
        next.thread = new Thread(() -> run(next, plan), "mix-audio");
        next.thread.start();
        return true;
    }

    public void stop() {
        end(End.STOPPED, null);
    }

    /** Position the listener hears, on A's timeline. */
    public double positionMs() {
        Session s = session;
        if (s == null) return 0;
        long heard = s.track.getPlaybackHeadPosition() & 0xFFFFFFFFL;
        s.lastMs = Math.max(s.lastMs, s.startMs + heard * 1000.0 / MixRenderer.RATE);
        return s.lastMs;
    }

    private void run(Session s, MixPlan plan) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        Throwable failure = null;
        try (MixRenderer renderer = new MixRenderer(plan, s.startMs, opener)) {
            short[] block = new short[2 * BLOCK];
            long written = 0;
            boolean playing = false;
            for (int n; !s.stopping && (n = renderer.render(block, BLOCK)) > 0; ) {
                // Fill most of the buffer first, so opening the codecs costs no underrun.
                if (!playing && written + n > BUFFER_FRAMES - BLOCK) {
                    s.track.play();
                    playing = true;
                }
                int samples = s.track.write(block, 0, 2 * n, AudioTrack.WRITE_BLOCKING);
                if (samples < 0) throw new IOException("Audio output failed: " + samples);
                written += samples / 2;
            }
            if (!s.stopping) {
                if (!playing) s.track.play();
                drain(s, written);
            }
        } catch (IOException | RuntimeException broken) {
            failure = broken;
        }
        Throwable cause = failure;
        main.post(() -> {
            if (session == s) end(cause == null ? End.FINISHED : End.FAILED, cause);
        });
    }

    private static void drain(Session s, long written) {
        long left = written - (s.track.getPlaybackHeadPosition() & 0xFFFFFFFFL);
        // Plays what is buffered. The head position reads 0 from here on, so wait by the clock.
        s.track.stop();
        long millis = Math.max(0, Math.min(left, 2L * BUFFER_FRAMES)) * 1000 / MixRenderer.RATE + 50;
        long deadline = System.nanoTime() + millis * 1_000_000;
        while (!s.stopping && System.nanoTime() < deadline) SystemClock.sleep(10);
    }

    private void end(End end, Throwable failure) {
        Session s = session;
        if (s == null) return;
        double position = positionMs();
        int underruns = s.track.getUnderrunCount();
        session = null;
        s.stopping = true;
        try {
            s.track.pause();
            s.track.flush();
        } catch (IllegalStateException alreadyStopped) {
            // Nothing is playing any more.
        }
        // The track is released only after its writer has left it.
        Thread reaper = new Thread(() -> {
            try {
                s.thread.join();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            s.track.release();
        }, "mix-release");
        reaper.start();
        context.unregisterReceiver(unplugged);
        audio.abandonAudioFocusRequest(focus);
        listener.onEnded(end, position, underruns, failure);
    }
}
