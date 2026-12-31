package io.github.igorcv88.spotenhance.features.nowplaying;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.TransitionDrawable;
import android.widget.ImageView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayDeque;

import io.github.igorcv88.spotenhance.motion.ArtworkPalette;
import io.github.igorcv88.spotenhance.motion.VisualTrackState;

@RunWith(RobolectricTestRunner.class)
public final class ReadOnlyTrackObserverTest {

    private static Bitmap hardware(int color) {
        Bitmap software = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        software.eraseColor(color);
        Bitmap hardware = software.copy(Bitmap.Config.HARDWARE, false);
        assertEquals(Bitmap.Config.HARDWARE, hardware.getConfig());
        return hardware;
    }

    private static ImageView coverWith(Drawable drawable) {
        ImageView cover = new ImageView(RuntimeEnvironment.getApplication());
        cover.setImageDrawable(drawable);
        return cover;
    }

    @Test
    public void hardwareArtworkIsSampledOffTheCallingThread() {
        ArrayDeque<Runnable> work = new ArrayDeque<>();
        ReadOnlyTrackObserver observer = new ReadOnlyTrackObserver(work::add, Runnable::run);
        ImageView cover = coverWith(new BitmapDrawable(
                RuntimeEnvironment.getApplication().getResources(), hardware(Color.RED)));

        assertNull("nothing is copied on the frame path", observer.read(cover));
        assertNull(observer.read(cover));
        assertEquals("one copy per artwork", 1, work.size());
        work.remove().run();

        VisualTrackState state = observer.read(cover);
        assertNotNull(state);
        assertEquals(0, Color.green(state.tint()));
        assertNotEquals(0, Color.red(state.tint()));
    }

    @Test
    public void staleHardwareResultNeverOverridesNewerArtwork() {
        ArrayDeque<Runnable> work = new ArrayDeque<>();
        ReadOnlyTrackObserver observer = new ReadOnlyTrackObserver(work::add, Runnable::run);
        ImageView cover = coverWith(new BitmapDrawable(
                RuntimeEnvironment.getApplication().getResources(), hardware(Color.RED)));
        observer.read(cover);

        cover.setImageDrawable(new ColorDrawable(Color.BLUE));
        VisualTrackState blue = observer.read(cover);
        work.remove().run();

        assertEquals(blue, observer.read(cover));
    }

    @Test
    public void crossfadingLayerDrawableUsesTheIncomingLayer() {
        TransitionDrawable fading = new TransitionDrawable(new Drawable[]{
                new ColorDrawable(Color.RED), new ColorDrawable(Color.BLUE)});
        assertEquals(ArtworkPalette.read(new ColorDrawable(Color.BLUE)).tint(),
                ArtworkPalette.read(fading).tint());
    }
}
