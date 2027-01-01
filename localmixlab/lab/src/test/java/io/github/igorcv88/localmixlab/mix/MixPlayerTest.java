package io.github.igorcv88.localmixlab.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.media.AudioManager;
import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.igorcv88.localmixlab.audio.PcmStream;

@RunWith(RobolectricTestRunner.class)
public final class MixPlayerTest {
    private final AtomicInteger open = new AtomicInteger();
    private final List<MixPlayer.End> ends = new ArrayList<>();
    private Throwable failure;
    private final MixPlan plan = new MixPlan(
            new MixPlan.Track("a", "a", "a".repeat(64)), new MixPlan.Track("b", "b", "b".repeat(64)),
            500, 500, 0, 1, MixPlan.Curve.LINEAR, 0);

    private PcmStream stream(int frames) {
        open.incrementAndGet();
        return new PcmStream() {
            private int left = frames;
            @Override public int sampleRate() { return 48000; }
            @Override public int read(float[] stereo, int count) {
                int n = Math.min(count, left);
                left -= n;
                return n == 0 ? -1 : n;
            }
            @Override public void close() { open.decrementAndGet(); }
        };
    }

    private MixPlayer player(MixRenderer.Opener opener) {
        return new MixPlayer(RuntimeEnvironment.getApplication(), opener, (end, ms, underruns, cause) -> {
            ends.add(end);
            failure = cause;
        });
    }

    private void waitForEnd() throws Exception {
        for (int i = 0; i < 300 && (ends.isEmpty() || open.get() > 0); i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(1, ends.size());
        assertEquals("streams closed", 0, open.get());
    }

    @Test
    public void aMixReportsItsEndOnceAndClosesBothTracks() throws Exception {
        MixPlayer player = player((track, ms) -> stream(48000));
        assertTrue(player.start(plan, 0));
        waitForEnd();
        assertEquals(List.of(MixPlayer.End.FINISHED), ends);
        assertFalse(player.isPlaying());
    }

    @Test
    public void anUnreadableTrackIsReportedOnceAndReleasesTheOther() throws Exception {
        IOException broken = new IOException("gone");
        MixPlayer player = player((track, ms) -> {
            if (track.uri().equals("b")) throw broken;
            return stream(48000);
        });
        assertTrue(player.start(plan, 0));
        waitForEnd();
        assertEquals(List.of(MixPlayer.End.FAILED), ends);
        assertEquals(broken, failure);
    }

    @Test
    public void unpluggingHeadphonesInterruptsAndStoppingTwiceIsHarmless() throws Exception {
        MixPlayer player = player((track, ms) -> stream(Integer.MAX_VALUE));
        assertTrue(player.start(plan, 0));
        RuntimeEnvironment.getApplication().sendBroadcast(new Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        waitForEnd();
        player.stop();
        assertEquals(List.of(MixPlayer.End.INTERRUPTED), ends);
    }

    @Test
    public void nothingPlaysWithoutAudioFocus() {
        AudioManager audio = RuntimeEnvironment.getApplication().getSystemService(AudioManager.class);
        shadowOf(audio).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED);
        assertFalse(player((track, ms) -> stream(1)).start(plan, 0));
        assertEquals(0, open.get());
    }
}
