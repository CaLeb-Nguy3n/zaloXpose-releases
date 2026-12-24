package io.github.electroheavenvn.zaloxposed.utilities;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

/**
 * Pure neutral Apple-style optical glass AGSL shader (Android 13+ / API 33+).
 * Zero fake rainbow stripes, zero full-screen FBO copy, zero scroll lag.
 *
 * Renders neutral crystal glass with Fresnel rim lighting, tubular top/bottom white
 * specular reflections, and realistic curved-bezel magnification when a wallpaper
 * backdrop is active behind the surface.
 */
public final class LiquidGlassShader
{
    private LiquidGlassShader() {}

    public static final String OPTICAL_GLASS_AGSL =
        "uniform float2 uOrigin;\n" +
        "uniform float2 uSize;\n" +
        "uniform float uRadius;\n" +
        "uniform float uOpacity;\n" +
        "uniform float uLight;\n" +
        "uniform float uDark;\n" +
        "uniform float4 uTint;\n" +
        "uniform float4 uAccent;\n" +
        "float sdRoundBox(float2 p, float2 b, float r) {\n" +
        "    float2 q = abs(p) - b + float2(r);\n" +
        "    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
        "}\n" +
        "float frostGrain(float2 p) {\n" +
        "    return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453) - 0.5;\n" +
        "}\n" +
        "half4 main(float2 fragCoord) {\n" +
        "    float2 local = fragCoord - uOrigin;\n" +
        "    float2 halfSz = max(uSize * 0.5, float2(1.0));\n" +
        "    float r = min(uRadius, min(halfSz.x, halfSz.y));\n" +
        "    float2 p = local - halfSz;\n" +
        "    float d = sdRoundBox(p, halfSz, r);\n" +
        "    if (d > 0.5) return half4(0.0);\n" +
        "    float aa = 1.0 - smoothstep(-0.75, 0.5, d);\n" +
        "    float bezelW = clamp(min(halfSz.x, halfSz.y) * 0.38, 8.0, 28.0);\n" +
        "    float bezel = smoothstep(-bezelW, 0.0, d);\n" +
        "    float2 eps = float2(1.0, 0.0);\n" +
        "    float2 grad = float2(\n" +
        "        sdRoundBox(p + eps.xy, halfSz, r) - sdRoundBox(p - eps.xy, halfSz, r),\n" +
        "        sdRoundBox(p + eps.yx, halfSz, r) - sdRoundBox(p - eps.yx, halfSz, r)\n" +
        "    );\n" +
        "    float2 n = grad / max(length(grad), 0.0001);\n" +
        "    float clearBoost = 1.0 + (1.0 - uOpacity) * 0.34;\n" +
        "    float topRim = smoothstep(-3.2, -0.35, d) * clamp(-n.y * 0.85 + 0.35, 0.0, 1.0);\n" +
        "    float botRim = smoothstep(-2.6, -0.35, d) * clamp(n.y * 0.70 + 0.22, 0.0, 1.0) * 0.44;\n" +
        "    float sideFresnel = pow(bezel, 2.8) * 0.18 * uLight * clearBoost;\n" +
        "    float innerDepth = smoothstep(-bezelW * 0.85, -bezelW * 0.2, d) * (1.0 - smoothstep(-2.2, 0.0, d));\n" +
        "    float3 baseCol = uTint.rgb;\n" +
        "    float gradY = clamp(local.y / max(uSize.y, 1.0), 0.0, 1.0);\n" +
        "    baseCol *= mix(1.05, 0.93, gradY);\n" +
        "    baseCol = mix(baseCol, baseCol * (uDark > 0.5 ? 0.70 : 0.91), innerDepth * 0.32 * (1.0 - uOpacity * 0.5));\n" +
        "    float grain = frostGrain(fragCoord) * (uDark > 0.5 ? 0.022 : 0.016) * (1.0 - uOpacity * 0.65);\n" +
        "    float3 chromaRim = float3(clamp(n.x, 0.0, 1.0), 0.25, clamp(-n.x, 0.0, 1.0)) * pow(bezel, 4.0) * 0.08 * uLight;\n" +
        "    float3 caustic = mix(float3(1.0), uAccent.rgb, 0.22) * (botRim * (uDark > 0.5 ? 0.28 : 0.52));\n" +
        "    float3 spec = float3(1.0) * (topRim * (uDark > 0.5 ? 0.50 : 0.88) + sideFresnel) * uLight + caustic * uLight + chromaRim;\n" +
        "    float opCurve = uOpacity * uOpacity;\n" +
        "    float baseA = mix(uDark > 0.5 ? 0.18 : 0.22, 0.96, opCurve);\n" +
        "    float edgeA = clamp((topRim * 0.60 + botRim * 0.32 + sideFresnel) * uLight, 0.0, 0.90);\n" +
        "    float outA = clamp(max(baseA, edgeA), 0.0, 1.0) * aa;\n" +
        "    return half4(clamp(baseCol + spec + float3(grain), 0.0, 1.0) * outA, outA);\n" +
        "}\n";

    public static final String BACKDROP_REFRACT_AGSL =
        "uniform shader uBackdrop;\n" +
        "uniform float2 uOrigin;\n" +
        "uniform float2 uSize;\n" +
        "uniform float2 uScreenOffset;\n" +
        "uniform float uRadius;\n" +
        "uniform float uOpacity;\n" +
        "uniform float uLight;\n" +
        "uniform float uDark;\n" +
        "uniform float4 uTint;\n" +
        "uniform float4 uAccent;\n" +
        "float sdRoundBox(float2 p, float2 b, float r) {\n" +
        "    float2 q = abs(p) - b + float2(r);\n" +
        "    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
        "}\n" +
        "float frostGrain(float2 p) {\n" +
        "    return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453) - 0.5;\n" +
        "}\n" +
        "half4 main(float2 fragCoord) {\n" +
        "    float2 local = fragCoord - uOrigin;\n" +
        "    float2 halfSz = max(uSize * 0.5, float2(1.0));\n" +
        "    float r = min(uRadius, min(halfSz.x, halfSz.y));\n" +
        "    float2 p = local - halfSz;\n" +
        "    float d = sdRoundBox(p, halfSz, r);\n" +
        "    if (d > 0.5) return half4(0.0);\n" +
        "    float aa = 1.0 - smoothstep(-0.75, 0.5, d);\n" +
        "    float bezelW = clamp(min(halfSz.x, halfSz.y) * 0.44, 12.0, 32.0);\n" +
        "    float bezel = smoothstep(-bezelW, 0.0, d);\n" +
        "    float2 eps = float2(1.0, 0.0);\n" +
        "    float2 grad = float2(\n" +
        "        sdRoundBox(p + eps.xy, halfSz, r) - sdRoundBox(p - eps.xy, halfSz, r),\n" +
        "        sdRoundBox(p + eps.yx, halfSz, r) - sdRoundBox(p - eps.yx, halfSz, r)\n" +
        "    );\n" +
        "    float2 n = grad / max(length(grad), 0.0001);\n" +
        "    float bend = pow(bezel, 2.1) * (15.0 + 6.5 * uLight) * (1.0 - uOpacity * 0.76);\n" +
        "    float disp = 0.085 * uLight * bezel;\n" +
        "    float2 uvBase = local + uScreenOffset;\n" +
        "    float2 off = -n * bend;\n" +
        "    float rCh = uBackdrop.eval(uvBase + off * (1.0 + disp)).r;\n" +
        "    float gCh = uBackdrop.eval(uvBase + off).g;\n" +
        "    float bCh = uBackdrop.eval(uvBase + off * (1.0 - disp)).b;\n" +
        "    float3 refracted = float3(rCh, gCh, bCh);\n" +
        "    float topRim = smoothstep(-3.0, -0.35, d) * clamp(-n.y * 0.85 + 0.35, 0.0, 1.0);\n" +
        "    float botRim = smoothstep(-2.4, -0.35, d) * clamp(n.y * 0.70 + 0.22, 0.0, 1.0) * 0.44;\n" +
        "    float rimGlow = pow(bezel, 3.0) * 0.22 * uLight;\n" +
        "    float grain = frostGrain(fragCoord) * (uDark > 0.5 ? 0.020 : 0.014) * (1.0 - uOpacity * 0.6);\n" +
        "    float tintMix = mix(uDark > 0.5 ? 0.20 : 0.22, 0.94, uOpacity * uOpacity);\n" +
        "    float3 glassRgb = mix(refracted, uTint.rgb, tintMix) + float3(grain);\n" +
        "    glassRgb += float3(1.0) * (topRim * (uDark > 0.5 ? 0.50 : 0.82) + botRim * 0.36 + rimGlow) * uLight;\n" +
        "    float outA = clamp(mix(0.84, 1.0, uOpacity), 0.0, 1.0) * aa;\n" +
        "    return half4(clamp(glassRgb, 0.0, 1.0) * outA, outA);\n" +
        "}\n";

    /**
     * Live GPU backdrop lens shader chained on top of RenderEffect.createBlurEffect (API 33+).
     * Runs strictly inside the small floating dock RenderNode (zero full-screen copy):
     * - Bends blurred behind-content smoothly along the curved glass bezel with chromatic dispersion
     * - Preserves Apple-style vibrancy, frosted micro-grain, and backlight glow shining through
     * - Adapts cleanly between Zalo Light & Dark themes with crystal Fresnel rims
     */
    public static final String LIVE_BACKDROP_LENS_AGSL =
        "uniform shader uBackdrop;\n" +
        "uniform float2 uSize;\n" +
        "uniform float uRadius;\n" +
        "uniform float uOpacity;\n" +
        "uniform float uLight;\n" +
        "uniform float uDark;\n" +
        "uniform float4 uTint;\n" +
        "float sdRoundBox(float2 p, float2 b, float r) {\n" +
        "    float2 q = abs(p) - b + float2(r);\n" +
        "    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
        "}\n" +
        "float frostGrain(float2 p) {\n" +
        "    return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453) - 0.5;\n" +
        "}\n" +
        "half4 main(float2 fragCoord) {\n" +
        "    float2 halfSz = max(uSize * 0.5, float2(1.0));\n" +
        "    float r = min(uRadius, min(halfSz.x, halfSz.y));\n" +
        "    float2 p = fragCoord - halfSz;\n" +
        "    float d = sdRoundBox(p, halfSz, r);\n" +
        "    if (d > 0.5) return half4(0.0);\n" +
        "    float aa = 1.0 - smoothstep(-0.75, 0.5, d);\n" +
        "    float bezelW = clamp(min(halfSz.x, halfSz.y) * 0.44, 12.0, 28.0);\n" +
        "    float bezel = smoothstep(-bezelW, 0.0, d);\n" +
        "    float2 eps = float2(1.0, 0.0);\n" +
        "    float2 grad = float2(\n" +
        "        sdRoundBox(p + eps.xy, halfSz, r) - sdRoundBox(p - eps.xy, halfSz, r),\n" +
        "        sdRoundBox(p + eps.yx, halfSz, r) - sdRoundBox(p - eps.yx, halfSz, r)\n" +
        "    );\n" +
        "    float2 n = grad / max(length(grad), 0.0001);\n" +
        "    float bend = pow(bezel, 2.2) * (10.5 + 4.8 * uLight) * (1.0 - uOpacity * 0.68);\n" +
        "    float disp = 0.075 * uLight * bezel;\n" +
        "    float2 minUv = float2(1.0);\n" +
        "    float2 maxUv = max(uSize - float2(1.0), float2(1.0));\n" +
        "    float2 off = -n * bend;\n" +
        "    float rCh = uBackdrop.eval(clamp(fragCoord + off * (1.0 + disp), minUv, maxUv)).r;\n" +
        "    float gCh = uBackdrop.eval(clamp(fragCoord + off, minUv, maxUv)).g;\n" +
        "    float bCh = uBackdrop.eval(clamp(fragCoord + off * (1.0 - disp), minUv, maxUv)).b;\n" +
        "    float3 bg = float3(rCh, gCh, bCh);\n" +
        "    float luma = dot(bg, float3(0.299, 0.587, 0.114));\n" +
        "    float satBoost = uDark > 0.5 ? 1.32 : 1.24;\n" +
        "    float3 vibrantBg = clamp(mix(float3(luma), bg, satBoost), 0.0, 1.0);\n" +
        "    float opCurve = uOpacity * uOpacity;\n" +
        "    float tintMix = mix(uDark > 0.5 ? 0.18 : 0.24, 0.92, opCurve);\n" +
        "    float backlight = smoothstep(0.26, 0.95, luma) * (1.0 - opCurve * 0.65) * (0.20 + 0.10 * uLight);\n" +
        "    float grain = frostGrain(fragCoord) * (uDark > 0.5 ? 0.018 : 0.012) * (1.0 - opCurve * 0.65);\n" +
        "    float3 glassRgb = mix(vibrantBg, uTint.rgb, tintMix) + vibrantBg * backlight + float3(grain);\n" +
        "    float gradY = clamp(fragCoord.y / max(uSize.y, 1.0), 0.0, 1.0);\n" +
        "    glassRgb += float3(1.0) * (1.0 - gradY) * (uDark > 0.5 ? 0.045 : 0.09) * uLight;\n" +
        "    float topRim = smoothstep(-3.0, -0.3, d) * clamp(-n.y * 0.88 + 0.32, 0.0, 1.0);\n" +
        "    float botRim = smoothstep(-2.4, -0.3, d) * clamp(n.y * 0.72 + 0.20, 0.0, 1.0) * 0.46;\n" +
        "    float sideFresnel = pow(bezel, 3.0) * (uDark > 0.5 ? 0.20 : 0.26) * uLight;\n" +
        "    glassRgb += float3(1.0) * (topRim * (uDark > 0.5 ? 0.48 : 0.84) + botRim * (uDark > 0.5 ? 0.26 : 0.48) + sideFresnel) * uLight;\n" +
        "    return half4(clamp(glassRgb, 0.0, 1.0) * aa, aa);\n" +
        "}\n";

    public static boolean isAgslSupported()
    {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    public static boolean isLiveBlurSupported()
    {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    /**
     * Builds a GPU RenderEffect for a live blurred translucent glass RenderNode.
     * - API 33+: Blur -> Live Curved-Bezel Backlight Lens AGSL chain
     * - API 31-32: Native Skia Gaussian Blur
     */
    public static RenderEffect createLiveDockRenderEffect(
        float width, float height, float cornerRadius,
        int tintRgb, float opacity, float lightingIntensity, boolean dark, float density)
    {
        if (!isLiveBlurSupported() || width <= 1f || height <= 1f) return null;
        try
        {
            float op = LiquidGlassKit.clamp(opacity, 0f, 1f);
            float light = LiquidGlassKit.clamp(lightingIntensity, 0f, 1.5f);
            float blurPx = Math.max(4f, density * (16f + (1f - op) * 10f));
            RenderEffect blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP);
            if (!isAgslSupported()) return blur;

            RuntimeShader rs = new RuntimeShader(LIVE_BACKDROP_LENS_AGSL);
            rs.setFloatUniform("uSize", width, height);
            rs.setFloatUniform("uRadius", Math.max(1f, cornerRadius));
            rs.setFloatUniform("uOpacity", op);
            rs.setFloatUniform("uLight", light);
            rs.setFloatUniform("uDark", dark ? 1f : 0f);
            rs.setFloatUniform("uTint",
                Color.red(tintRgb) / 255f,
                Color.green(tintRgb) / 255f,
                Color.blue(tintRgb) / 255f,
                1f);
            RenderEffect lens = RenderEffect.createRuntimeShaderEffect(rs, "uBackdrop");
            return RenderEffect.createChainEffect(lens, blur);
        }
        catch (Throwable t)
        {
            Logger.e("createLiveDockRenderEffect failed", t);
            return null;
        }
    }

    public static Shader createGlassShader(
        float originX, float originY, float width, float height, float cornerRadius,
        int tintRgb, int accentRgb, float opacity, float lightingIntensity, boolean dark,
        Bitmap optionalBackdrop, float screenOffX, float screenOffY, float screenW, float screenH)
    {
        if (!isAgslSupported() || width <= 1f || height <= 1f) return null;
        try
        {
            boolean useBackdrop = optionalBackdrop != null && !optionalBackdrop.isRecycled()
                && screenW > 1f && screenH > 1f;
            RuntimeShader rs = new RuntimeShader(useBackdrop ? BACKDROP_REFRACT_AGSL : OPTICAL_GLASS_AGSL);
            rs.setFloatUniform("uOrigin", originX, originY);
            rs.setFloatUniform("uSize", width, height);
            rs.setFloatUniform("uRadius", Math.max(1f, cornerRadius));
            rs.setFloatUniform("uOpacity", LiquidGlassKit.clamp(opacity, 0f, 1f));
            rs.setFloatUniform("uLight", LiquidGlassKit.clamp(lightingIntensity, 0f, 1.5f));
            rs.setFloatUniform("uDark", dark ? 1f : 0f);
            rs.setFloatUniform("uTint",
                Color.red(tintRgb) / 255f,
                Color.green(tintRgb) / 255f,
                Color.blue(tintRgb) / 255f,
                1f);
            rs.setFloatUniform("uAccent",
                Color.red(accentRgb) / 255f,
                Color.green(accentRgb) / 255f,
                Color.blue(accentRgb) / 255f,
                1f);

            if (useBackdrop)
            {
                BitmapShader bmpShader = new BitmapShader(
                    optionalBackdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                Matrix m = new Matrix();
                float bw = optionalBackdrop.getWidth();
                float bh = optionalBackdrop.getHeight();
                float scale = Math.max(screenW / Math.max(1f, bw), screenH / Math.max(1f, bh));
                float dx = (screenW - bw * scale) * 0.5f;
                float dy = (screenH - bh * scale) * 0.5f;
                m.setScale(scale, scale);
                m.postTranslate(dx, dy);
                bmpShader.setLocalMatrix(m);
                rs.setInputShader("uBackdrop", bmpShader);
                rs.setFloatUniform("uScreenOffset", screenOffX, screenOffY);
            }
            return rs;
        }
        catch (Throwable t)
        {
            Logger.e("LiquidGlassShader compile failed", t);
            return null;
        }
    }
}
