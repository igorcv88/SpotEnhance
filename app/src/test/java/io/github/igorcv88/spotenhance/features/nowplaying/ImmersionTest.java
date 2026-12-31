package io.github.igorcv88.spotenhance.features.nowplaying;

import android.app.Activity;
import android.view.View;
import android.view.WindowInsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class ImmersionTest {
    @Test public void restoresStatusBarRequest() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View root = activity.getWindow().getDecorView();
        int flags = activity.getWindow().getAttributes().flags;
        NowPlayingImmersionController bars = new NowPlayingImmersionController();
        boolean visible = root.getRootWindowInsets().isVisible(WindowInsets.Type.statusBars());
        bars.enter(root);
        bars.restore();
        assertEquals(flags, activity.getWindow().getAttributes().flags);
        assertEquals(visible, root.getRootWindowInsets().isVisible(WindowInsets.Type.statusBars()));
    }
}
