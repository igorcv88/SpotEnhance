package io.github.igorcv88.spotenhance.features.mix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import io.github.igorcv88.spotenhance.features.mix.LocalMixGate.Save;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

public final class LocalMixGateTest {
    private static final String LOCAL = PreviewTrackSwapTest.LOCAL;
    private static final String TRACK = "spotify:track:bbbbbbbbbbbbbbbbbbbbbb";
    private static final Map<String, String> BLOCKED =
            Map.of("not-mixable", "true", "not-mixable.reason", "entity-kind", "item.speed", "1.0");

    private final List<String> log = new ArrayList<>();
    private File file;
    private LocalRecipes recipes;
    private LocalMixGate gate;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Before
    public void setUp() {
        file = new File(folder.getRoot(), "recipes");
        recipes = new LocalRecipes(() -> file);
        gate = new LocalMixGate(log::add, recipes,
                new PreviewFades(new LocalRecipes(() -> null), line -> { }));
    }

    @Test
    public void removesTheMarkFromLocalItemsOnly() {
        assertEquals(Map.of("item.speed", "1.0"), gate.unlock("row1", LOCAL, BLOCKED));
        assertNull(gate.unlock("row2", TRACK, BLOCKED));
        assertNull(gate.unlock("row3", null, BLOCKED));
        assertEquals("the host's map is not modified", 3, BLOCKED.size());
    }

    @Test
    public void leavesLocalItemsWithoutTheMarkAlone() {
        assertNull(gate.unlock("row1", LOCAL, Map.of("item.speed", "1.0")));
        assertNull(gate.unlock("row1", LOCAL, null));
    }

    @Test
    public void logsTheReasonOncePerItem() {
        gate.unlock("row1", LOCAL, BLOCKED);
        gate.unlock("row1", LOCAL, BLOCKED);
        assertEquals(1, log.size());
        assertTrue(log.get(0).contains("not-mixable.reason=entity-kind"));
    }

    private static byte[] saving(String recipe) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WireFormat.writeVarint(out, 10);
        WireFormat.writeVarint(out, recipe.length());
        out.writeBytes(recipe.getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private static String recipe(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void keepsATransitionThatNamesALocalTrackOnThePhone() {
        for (String prefix : List.of("", "a", "ab")) {
            String recipe = recipe(prefix + LOCAL);
            assertEquals(Save.KEPT, gate.save("set-transition", "row2", saving(recipe)));
            assertEquals(recipe, new LocalRecipes(() -> file).get("row2"));
        }
        assertEquals("shown again on the item it starts from", Map.of("a", "b", LocalMixGate.RECIPE, recipe("ab" + LOCAL)),
                gate.unlock("row2", TRACK, Map.of("a", "b")));
        assertNull(gate.unlock("row3", TRACK, Map.of("a", "b")));
        assertTrue(gate.keeps("row2"));
        assertFalse("catalog saves are still verified", gate.keeps("row3"));
    }

    @Test
    public void removingAKeptTransitionStaysOnThePhone() {
        gate.save("set-transition", "row2", saving(recipe(LOCAL)));
        assertEquals(Save.KEPT, gate.save("set-transition", "row2", null));
        assertNull(recipes.get("row2"));
        assertEquals("nothing of ours is left to remove", Save.PASS_ON, gate.save("set-transition", "row2", null));
    }

    @Test
    public void everyTransitionChangeOnALocalItemStaysOnThePhone() {
        gate.unlock("row1", LOCAL, Map.of());
        assertEquals(Save.KEPT, gate.save("set-transition", "row1", null));
    }

    @Test
    public void letsLocalItemsStartATransition() {
        assertEquals(List.of("other", "set-transition"),
                gate.permitSaving(LOCAL, List.of("other"), String::valueOf, () -> "set-transition"));
        assertNull(gate.permitSaving(LOCAL, List.of("set-transition"), String::valueOf, () -> "x"));
        assertNull("catalog items keep what the playlist allows",
                gate.permitSaving(TRACK, List.of(), String::valueOf, () -> "x"));
    }

    @Test
    public void reportsAFailedSaveInsteadOfWritingToThePlaylist() {
        file = new File(folder.getRoot(), "missing/recipes");
        assertEquals(Save.FAILED, gate.save("set-transition", "row2", saving(recipe(LOCAL))));
        file = null;
        assertEquals(Save.FAILED, gate.save("set-transition", "row2", saving(recipe(LOCAL))));
        assertNull(gate.unlock("row2", TRACK, Map.of()));
    }

    @Test
    public void letsCatalogTransitionsAndOtherSignalsThrough() {
        gate.save("set-transition", "row2", saving(recipe(LOCAL)));
        assertEquals(Save.PASS_ON, gate.save("set-transition", "row2", saving(recipe(TRACK))));
        assertNull("the catalog pair replaced ours", recipes.get("row2"));
        assertEquals(Save.PASS_ON, gate.save("set-transition", null, null));
        assertEquals(Save.PASS_ON, gate.save("other-signal", "row1", LOCAL.getBytes(StandardCharsets.UTF_8)));
    }
}
