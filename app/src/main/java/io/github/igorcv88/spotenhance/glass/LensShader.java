package io.github.igorcv88.spotenhance.glass;

import android.annotation.TargetApi;
import android.graphics.Color;
import android.graphics.RuntimeShader;

import java.util.Arrays;

/**
 * Single-pass AGSL optical lens shader over a pre-blurred local {@code RenderNode} backdrop.
 *
 * <p>Combines 4-corner rounded-box SDF geometry, selectable inward displacement profile
 * ({@code uProfile == 0}: smooth bounded Hermite slab from InstaEclipse/Kyant0;
 * {@code uProfile == 1}: quarter-circle Snell refraction from OneUILiquidGlass), bounded 3-channel
 * chromatic dispersion, saturation-preserving neutral wash (no grey veil), and backdrop-aware
 * directional grazing rim light in premultiplied RGBA.</p>
 */
public final class LensShader {
    public static final String INPUT_SHADER_NAME = "backdrop";

    public static final String SOURCE = ""
            + "uniform shader backdrop;\n"
            + "uniform float2 uSize;\n"
            + "uniform float2 uOrigin;\n"
            + "uniform float4 uRadii;\n"
            + "uniform float uBand;\n"
            + "uniform float uShift;\n"
            + "uniform float uProfile;\n"
            + "uniform float uIor;\n"
            + "uniform float uDispersion;\n"
            + "uniform float uSaturation;\n"
            + "uniform float4 uWash;\n"
            + "uniform float uStrokeW;\n"
            + "uniform float uHighlight;\n"
            + "uniform float uContour;\n"
            + "\n"
            + "float sdRoundBox(float2 p, float2 hs, float r) {\n"
            + "    float2 q = abs(p) - hs + r;\n"
            + "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n"
            + "}\n"
            + "\n"
            + "float shapeField(float2 p, float2 hs) {\n"
            + "    float r = p.x < 0.0 ? (p.y < 0.0 ? uRadii.x : uRadii.w)\n"
            + "                        : (p.y < 0.0 ? uRadii.y : uRadii.z);\n"
            + "    return sdRoundBox(p, hs, clamp(r, 0.0, min(hs.x, hs.y)));\n"
            + "}\n"
            + "\n"
            + "float2 outwardNormal(float2 p, float2 hs) {\n"
            + "    float2 n = float2(shapeField(p + float2(1.0, 0.0), hs) - shapeField(p - float2(1.0, 0.0), hs),\n"
            + "                      shapeField(p + float2(0.0, 1.0), hs) - shapeField(p - float2(0.0, 1.0), hs));\n"
            + "    float nl = length(n);\n"
            + "    return nl > 0.0001 ? n / nl : float2(0.0, -1.0);\n"
            + "}\n"
            + "\n"
            + "float snellShift(float depth, float b, float maxShift) {\n"
            + "    if (depth >= b || b <= 0.0) return 0.0;\n"
            + "    float u = 1.0 - depth / b;\n"
            + "    float s = sqrt(max(1.0 - u * u, 0.0004));\n"
            + "    float t1 = atan(u / s);\n"
            + "    float t2 = asin(clamp(sin(t1) / max(uIor, 1.05), -1.0, 1.0));\n"
            + "    return min(maxShift, b * s * tan(t1 - t2));\n"
            + "}\n"
            + "\n"
            + "float smoothSlabShift(float depth, float b, float maxShift) {\n"
            + "    if (depth >= b || b <= 0.0) return 0.0;\n"
            + "    float x = 1.0 - depth / b;\n"
            + "    return maxShift * x * x * (3.0 - 2.0 * x);\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 coord) {\n"
            + "    float2 hs = uSize * 0.5;\n"
            + "    float2 p = coord - uOrigin - hs;\n"
            + "    float sd = shapeField(p, hs);\n"
            + "    float cov = clamp(0.5 - sd, 0.0, 1.0);\n"
            + "    if (cov <= 0.002) return half4(0.0);\n"
            + "\n"
            + "    float depth = max(-sd, 0.0);\n"
            + "    float2 n = outwardNormal(p, hs);\n"
            + "    float shift = 0.0;\n"
            + "    if (uBand > 0.0 && uShift > 0.0 && depth < uBand) {\n"
            + "        shift = uProfile > 0.5 ? snellShift(depth, uBand, uShift)\n"
            + "                               : smoothSlabShift(depth, uBand, uShift);\n"
            + "    }\n"
            + "\n"
            + "    float4 col;\n"
            + "    if (shift > 0.2 && uDispersion > 0.0) {\n"
            + "        float sp = 0.65 * uDispersion;\n"
            + "        float4 cr = float4(backdrop.eval(coord - n * shift));\n"
            + "        float4 cg = float4(backdrop.eval(coord - n * (shift * (1.0 - 0.5 * sp))));\n"
            + "        float4 cb = float4(backdrop.eval(coord - n * (shift * (1.0 - sp))));\n"
            + "        col = float4(cr.r, cg.g, cb.b, (cr.a + cg.a + cb.a) / 3.0);\n"
            + "    } else {\n"
            + "        col = float4(backdrop.eval(coord - n * shift));\n"
            + "    }\n"
            + "\n"
            + "    float3 rgb = clamp(col.rgb / max(col.a, 0.0001), 0.0, 1.0);\n"
            + "    float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));\n"
            + "    rgb = clamp(mix(float3(luma), rgb, uSaturation), 0.0, 1.0);\n"
            + "    rgb = rgb * (1.0 - uWash.a) + uWash.rgb * uWash.a;\n"
            + "\n"
            + "    if (uContour > 0.0 || uHighlight > 0.0) {\n"
            + "        float2 lightTop = normalize(float2(-0.55, -0.83));\n"
            + "        float2 lightOpp = normalize(float2(0.45, 0.89));\n"
            + "        float facing = max(dot(n, lightTop), 0.0);\n"
            + "        float opposite = max(dot(n, lightOpp), 0.0);\n"
            + "        float sigma = max(uStrokeW * 0.65, 0.75);\n"
            + "        float contour = exp(-0.5 * depth * depth / (sigma * sigma));\n"
            + "        float response = mix(0.32, 1.0, smoothstep(0.05, 0.82, luma));\n"
            + "        float contourTerm = contour * (0.09 + 0.30 * response) * (0.82 + 0.18 * facing) * uContour;\n"
            + "        float bevelW = max(uStrokeW * 5.0, 4.0);\n"
            + "        float bt = clamp(depth / bevelW, 0.0, 1.0);\n"
            + "        float env = 16.0 * bt * bt * (1.0 - bt) * (1.0 - bt);\n"
            + "        float bevelTerm = (pow(facing, 4.0) + 0.32 * pow(opposite, 4.0)) * env * uHighlight * response;\n"
            + "        float refl = clamp(contourTerm + bevelTerm, 0.0, 0.78);\n"
            + "        float3 tintRefl = mix(float3(0.96, 0.98, 1.0), rgb, 0.14);\n"
            + "        rgb += max(tintRefl - rgb, float3(0.0)) * refl;\n"
            + "    }\n"
            + "\n"
            + "    rgb = clamp(rgb, 0.0, 1.0);\n"
            + "    return half4(half3(rgb * cov), half(cov));\n"
            + "}\n";

    private final RuntimeShader runtimeShader;
    private float[] lastUniforms;

    @TargetApi(33)
    public LensShader() {
        this.runtimeShader = new RuntimeShader(SOURCE);
    }

    @TargetApi(33)
    public RuntimeShader shader() {
        return runtimeShader;
    }

    /**
     * Pure Java mirror of the shader's inward displacement profile for unit-test calibration.
     */
    public static float evaluateInwardShiftPx(
            float depthPx, float bandPx, float maxShiftPx, boolean snellProfile, float ior) {
        if (depthPx < 0f || depthPx >= bandPx || bandPx <= 0f || maxShiftPx <= 0f) {
            return 0f;
        }
        if (snellProfile) {
            float u = 1f - depthPx / bandPx;
            float s = (float) Math.sqrt(Math.max(1.0 - u * u, 0.0004));
            float t1 = (float) Math.atan(u / s);
            float sinT2 = Math.max(-1f, Math.min(1f, (float) Math.sin(t1) / Math.max(ior, 1.05f)));
            float t2 = (float) Math.asin(sinT2);
            return Math.min(maxShiftPx, bandPx * s * (float) Math.tan(t1 - t2));
        }
        float x = 1f - depthPx / bandPx;
        return maxShiftPx * x * x * (3f - 2f * x);
    }

    /**
     * Updates uniforms only when values actually changed; returns {@code true} when the caller
     * must rebuild its chained {@code RenderEffect}.
     */
    @TargetApi(33)
    public boolean updateUniforms(
            float originX,
            float originY,
            float width,
            float height,
            float[] radii,
            GlassMaterial m) {
        float r0 = radii != null && radii.length > 0 ? radii[0] : 0f;
        float r1 = radii != null && radii.length > 1 ? radii[1] : r0;
        float r2 = radii != null && radii.length > 2 ? radii[2] : r0;
        float r3 = radii != null && radii.length > 3 ? radii[3] : r0;
        float wr = Color.red(m.washColor) / 255f;
        float wg = Color.green(m.washColor) / 255f;
        float wb = Color.blue(m.washColor) / 255f;
        float[] current = new float[]{
                originX, originY, width, height, r0, r1, r2, r3,
                m.bandPx, m.shiftPx, m.snellProfile ? 1f : 0f, m.ior,
                m.dispersion, m.saturation, wr, wg, wb, m.washAlpha,
                m.strokePx, m.highlightGain, m.contourGain
        };
        if (Arrays.equals(current, lastUniforms)) {
            return false;
        }
        runtimeShader.setFloatUniform("uSize", width, height);
        runtimeShader.setFloatUniform("uOrigin", originX, originY);
        runtimeShader.setFloatUniform("uRadii", r0, r1, r2, r3);
        runtimeShader.setFloatUniform("uBand", m.bandPx);
        runtimeShader.setFloatUniform("uShift", m.shiftPx);
        runtimeShader.setFloatUniform("uProfile", m.snellProfile ? 1f : 0f);
        runtimeShader.setFloatUniform("uIor", m.ior);
        runtimeShader.setFloatUniform("uDispersion", m.dispersion);
        runtimeShader.setFloatUniform("uSaturation", m.saturation);
        runtimeShader.setFloatUniform("uWash", wr, wg, wb, m.washAlpha);
        runtimeShader.setFloatUniform("uStrokeW", m.strokePx);
        runtimeShader.setFloatUniform("uHighlight", m.highlightGain);
        runtimeShader.setFloatUniform("uContour", m.contourGain);
        lastUniforms = current;
        return true;
    }
}
