package io.github.igorcv88.spotenhance.features.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public final class TabStripTest {
    private static int[] bar(int... lights) {
        int[] columns = new int[lights.length * 90];
        for (int tab = 0; tab < lights.length; tab++) {
            for (int x = 20; x < 70; x++) columns[tab * 90 + x] = x % 9 == 0 ? 0 : lights[tab];
            // The space in "Your Library".
            for (int x = 40; x < 46; x++) columns[tab * 90 + x] = 0;
        }
        return columns;
    }

    @Test
    public void theWhiteTabIsSelected() {
        assertEquals(new TabStrip(4, 2), TabStrip.find(bar(179, 179, 255, 179), 18));
        assertEquals(new TabStrip(5, 0), TabStrip.find(bar(255, 179, 179, 179, 179), 18));
        assertEquals(new TabStrip(3, 2), TabStrip.find(bar(179, 170, 255), 18));
    }

    @Test
    public void noPillWhenNothingStandsOut() {
        assertNull(TabStrip.find(bar(179, 179, 179, 179), 18));
        assertNull(TabStrip.find(new int[400], 18));
        assertNull(TabStrip.find(bar(255), 18));
    }
}
