package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import android.graphics.Bitmap;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
public final class LocalCoversTest {
    @Test
    public void readsEachLocalFileOnceAndLeavesTheCatalogAlone() {
        List<String> read = new ArrayList<>();
        Bitmap cover = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        LocalCovers covers = new LocalCovers(uri -> {
            read.add(uri);
            return uri.contains("None") ? null : cover;
        }, Runnable::run);
        covers.want("spotify:track:a");
        covers.want("spotify:local:::None:10");
        assertEquals(0, covers.version());
        covers.want("spotify:local:::Song:10");
        covers.want("spotify:local:::Song:10");
        covers.want("spotify:local:::None:10");
        assertEquals(List.of("spotify:local:::None:10", "spotify:local:::Song:10"), read);
        assertEquals(1, covers.version());
        assertEquals(1, covers.all().size());
        assertSame(cover, covers.all().get(0));
    }
}
