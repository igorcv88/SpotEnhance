package io.github.igorcv88.spotenhance.compat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;

public final class TargetResolverAndProfileTest {

    public static final class SampleHostView {
        public String label = "ok";
        public static int count = 7;
        public SampleHostView(String init) { this.label = init; }
        public int compute(int x, long y, String z) { return x + (int) y + z.length(); }
    }

    @Test
    public void resolvesExactPinnedProfileFor9_1_94_1929() {
        TargetResolver.Result res = TargetResolver.resolve("9.1.94.1929", 147600575L);
        assertTrue(res.isSupported());
        ReflectionProfile profile = res.profile();
        assertNotNull(profile);
        assertEquals("9.1.94.1929", profile.versionName());
        assertEquals(147600575L, profile.versionCode());
        assertEquals("V0", profile.fieldTarget("player.overlayDrawable").fieldName());
        assertEquals(
                "Lcom/spotify/player/model/PlayerState;->track()Lp/t1q0;",
                profile.methodTarget("artwork.currentTrack").descriptor());
    }

    @Test
    public void resolvesExactPinnedProfileFor9_2_14_2576() {
        TargetResolver.Result res = TargetResolver.resolve("9.2.14.2576", 150226544L);
        assertTrue(res.isSupported());
        ReflectionProfile profile = res.profile();
        assertNotNull(profile);
        assertEquals("9.2.14.2576", profile.versionName());
        assertEquals(150226544L, profile.versionCode());
        assertEquals("S0", profile.fieldTarget("player.overlayDrawable").fieldName());
        assertEquals(
                "Lcom/spotify/player/model/PlayerState;->track()Lp/uyw0;",
                profile.methodTarget("artwork.currentTrack").descriptor());
    }

    @Test
    public void failsClosedOnUnknownVersionOrMismatchedVersionCode() {
        assertFalse(TargetResolver.resolve("9.3.0.1000", 160000000L).isSupported());
        assertFalse(TargetResolver.resolve("9.1.94.1929", 150226544L).isSupported());
        assertFalse(TargetResolver.resolve("9.2.14.2576", 147600575L).isSupported());
        assertFalse(TargetResolver.resolve(null, 147600575L).isSupported());
    }

    @Test
    public void failsClosedOnBuildsNextToTheSupportedOnes() {
        for (long code : new long[] {147600574L, 147600576L, 150226543L, 150226545L}) {
            String name = code < 150000000L ? "9.1.94.1929" : "9.2.14.2576";
            assertFalse(name + "/" + code, TargetResolver.resolve(name, code).isSupported());
        }
        for (String name : new String[] {
                "", "9.1.94", "9.1.94.1928", "9.2.14.2577", "9.2.14.2576-beta", " 9.2.14.2576x"}) {
            assertFalse(name, TargetResolver.resolve(name, 150226544L).isSupported());
        }
    }

    @Test
    public void visualTargetParsesAndResolvesMethodsConstructorsAndFieldsExact() throws Exception {
        ClassLoader cl = SampleHostView.class.getClassLoader();
        String ownerDesc = "L" + SampleHostView.class.getName().replace('.', '/') + ";";

        VisualTarget.MethodTarget ctorTarget = new VisualTarget.MethodTarget(
                ownerDesc + "-><init>(Ljava/lang/String;)V");
        Constructor<?> ctor = (Constructor<?>) ctorTarget.resolve(cl);
        SampleHostView instance = (SampleHostView) ctor.newInstance("glass");

        VisualTarget.MethodTarget methodTarget = new VisualTarget.MethodTarget(
                ownerDesc + "->compute(IJLjava/lang/String;)I");
        Method m = (Method) methodTarget.resolve(cl);
        assertEquals(12, m.invoke(instance, 3, 4L, "hello"));

        VisualTarget.FieldTarget fieldTarget = new VisualTarget.FieldTarget(
                SampleHostView.class.getName(), "label", "java.lang.String", false);
        Field f = fieldTarget.resolve(cl);
        assertEquals("glass", f.get(instance));
    }

    @Test
    public void dexDiscoveryRejectsZeroAndMultipleAmbiguousCandidates() {
        try {
            DexDiscoveryTool.selectUnique("test.role", Collections.emptyList());
            fail("Expected zero candidates to fail closed");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("0"));
        }

        try {
            DexDiscoveryTool.selectUnique("test.role", Arrays.asList("Lp/a;->x()V", "Lp/b;->x()V"));
            fail("Expected multiple candidates to fail closed");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("2"));
        }

        assertEquals("Lp/only;->x()V",
                DexDiscoveryTool.selectUnique("test.role", Collections.singletonList("Lp/only;->x()V")));
    }
}
