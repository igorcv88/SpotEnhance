package io.github.igorcv88.spotenhance.glass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;
import io.github.igorcv88.spotenhance.ui.MainActivity;
import io.github.igorcv88.spotenhance.ui.OpticalLabActivity;

@RunWith(RobolectricTestRunner.class)
public final class OpticalLabAndShaderTest {

    @Test
    public void lensShaderContainsRequiredAgslUniformsAndPreservesFoldFreeInwardMath() {
        String agsl = LensShader.SOURCE;
        assertTrue(agsl.contains("uniform shader backdrop;"));
        assertTrue(agsl.contains("uniform float2 uSize;"));
        assertTrue(agsl.contains("uniform float2 uOrigin;"));
        assertTrue(agsl.contains("uniform float4 uRadii;"));
        assertTrue(agsl.contains("half4 main(float2 coord)"));

        GlassMaterial mat = GlassMaterial.fromConfig(
                ConfigSnapshot.bootstrapDefault().toBuilder()
                        .style(ConfigSnapshot.Style.LIQUID)
                        .refraction(76)
                        .blur(13)
                        .dispersion(60)
                        .build(),
                360f, 64f, 32f, 3.0f, true);

        // Band never exceeds half of short side; inward shift never exceeds fold-free limit (< band)
        assertTrue(mat.bandPx > 0f && mat.bandPx <= 32f + 0.01f);
        assertTrue(mat.shiftPx > 0f && mat.shiftPx < mat.bandPx);
        // Chromaticity preserved (no global desaturation, saturation >= 1.0)
        assertTrue(mat.saturation >= 1.0f);
        // Wash alpha stays translucent (no opaque grey veil)
        assertTrue(mat.washAlpha < 0.45f);

        // Analytical displacement verification: 0 outside/beyond band, strictly inward inside band
        assertEquals(0f, LensShader.evaluateInwardShiftPx(mat.bandPx + 5f, mat.bandPx, mat.shiftPx, false, 1.48f), 1e-4f);
        float nearEdge = LensShader.evaluateInwardShiftPx(1f, mat.bandPx, mat.shiftPx, false, 1.48f);
        float midBand = LensShader.evaluateInwardShiftPx(mat.bandPx * 0.5f, mat.bandPx, mat.shiftPx, false, 1.48f);
        assertTrue(nearEdge > midBand && midBand > 0f);
    }

    @Test
    public void companionMainActivityAndOpticalLabActivityLaunchCleanly() {
        MainActivity main = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertNotNull(main);

        OpticalLabActivity lab = Robolectric.buildActivity(OpticalLabActivity.class).setup().get();
        assertNotNull(lab);
        assertNotNull(lab.calibrationView());
    }
}
