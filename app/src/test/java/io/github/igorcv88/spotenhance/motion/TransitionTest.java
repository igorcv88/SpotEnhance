package io.github.igorcv88.spotenhance.motion;

import android.graphics.drawable.ColorDrawable;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class TransitionTest {
    @Test public void skipReturnAndFallback() {
        VisualTrackState a = ArtworkPalette.read(new ColorDrawable(0xffff0000));
        VisualTrackState b = ArtworkPalette.read(new ColorDrawable(0xff00ff00));
        VisualTrackState c = ArtworkPalette.read(new ColorDrawable(0xff0000ff));
        TransitionEpoch epoch = new TransitionEpoch();
        assertTrue(epoch.update(a));
        assertFalse(epoch.update(a));
        assertTrue(epoch.update(b));
        assertTrue(epoch.update(a));
        assertEquals(3, epoch.value());
        VisualTransitionController motion = new VisualTransitionController();
        motion.apply(a, false, true, 200);
        motion.apply(b, false, true, 200);
        motion.apply(c, false, false, 200);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofSeconds(1));
        assertEquals(c.tint(), motion.overlay().getColor());
        motion.apply(a, true, true, 200);
        assertEquals(0, motion.overlay().getColor());
        motion.apply(b, false, false, 200);
        motion.apply(ArtworkPalette.read(null), false, true, 200);
        assertEquals(0, motion.overlay().getColor());
    }
}
