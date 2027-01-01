package io.github.igorcv88.spotenhance.glass;

import static org.junit.Assert.assertTrue;

import android.graphics.RenderEffect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import io.github.igorcv88.spotenhance.bootstrap.ConfigSnapshot;

/**
 * Compiles the real AGSL. The native Skia that Robolectric ships for SDK 33/34 predates
 * {@code shader.eval} and rejects any child-shader lens, so this runs on SDK 35. Pixel output
 * still needs a device: software canvases cannot draw a {@code RuntimeShader}.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35)
public final class LensShaderCompileTest {
    @Test
    public void lensCompilesAcceptsEveryUniformAndBuildsTheRenderEffect() {
        LensShader lens = new LensShader();
        for (ConfigSnapshot.Style style : ConfigSnapshot.Style.values()) {
            GlassMaterial material = GlassMaterial.fromConfig(
                    ConfigSnapshot.bootstrapDefault().toBuilder().style(style).build(),
                    1080f, 200f, 36f, 3f, true);
            lens.updateUniforms(8f, 8f, 1080f, 200f, new float[]{36f, 36f, 36f, 36f}, material);
            assertTrue(RenderEffect.createRuntimeShaderEffect(
                    lens.shader(), LensShader.INPUT_SHADER_NAME) != null);
        }
    }
}
