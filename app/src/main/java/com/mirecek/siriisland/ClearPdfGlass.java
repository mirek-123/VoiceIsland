package com.mirecek.siriisland;

/**
 * "ClearPDF Glass": the glass of ClearPDF's buttons, which is Kyant's AndroidLiquidGlass
 * (Apache 2.0) LiquidButton: vibrancy (saturation 1.5) -> 2 dp blur -> lens (refraction height 12 dp,
 * amount 24 dp on a 48 dp capsule, depth effect, chromatic aberration) -> 0.5 dp specular highlight
 * (white 50 %, 45°). Defaults are the user's OpenPDF Liquid Glass settings (Blur, Refraction height
 * and amount, Tint, Specular 1.00; Vibrancy 1.50; Brightness 0; Depth effect and Chromatic
 * aberration on). The lens sizes scale with the bubble's height, so the bubble bends light the way
 * a 48 dp button does, only larger.
 *
 * This app's glass sliders keep adjusting it: Clear ↔ Frosted adds blur on top of the 2 dp, Glass
 * tint darkens the body, Refraction scales the lens amount, Colour split the chromatic aberration
 * and Rim the specular highlight.
 */
final class ClearPdfGlass {
    private ClearPdfGlass() {}

    /** Kyant's LiquidButton measured on its 48 dp height. */
    static final float BUTTON_HEIGHT_DP = 48f;
    static final float BLUR_DP = 2f;
    static final float REFRACTION_HEIGHT_DP = 12f;
    static final float REFRACTION_AMOUNT_DP = 24f;
    /** OpenPDF Vibrancy 1.50 (Kyant's vibrancy() saturation). */
    static final float SATURATION = 1.5f;
    /** OpenPDF Brightness 0.00. */
    static final float BRIGHTNESS = 0f;
    /** OpenPDF Depth effect and Chromatic aberration: on. */
    static final float DEPTH_EFFECT = 1f;
    static final float CHROMATIC_ABERRATION = 1f;
    /** Kyant HighlightStyle.Default: white at 50 %, light from 45°, 0.5 dp wide, blurred by half its width. */
    static final float HIGHLIGHT_ALPHA = 0.5f;
    static final float HIGHLIGHT_ANGLE_DEG = 45f;
    static final float HIGHLIGHT_WIDTH_DP = 0.5f;
    /** Clear ↔ Frosted 100 % adds this much blur (the Strands glass uses the same). */
    static final float FROSTED_EXTRA_DP = GlassProfile.FROSTED_BLUR_DP;
    /**
     * Body over the glass at Glass tint 0 and at the slider's 90 % maximum. ClearPDF's buttons carry a
     * surface colour; here it is dark (light in light mode) so the strands keep their contrast.
     */
    static final float TINT_BODY_MIN = 0.3f;
    static final float TINT_BODY_MAX = 0.85f;

    /** Lens values for a bubble {@code h} px tall, from the button's dp values. */
    static float refractionHeight(float h) { return h * REFRACTION_HEIGHT_DP / BUTTON_HEIGHT_DP; }

    static float refractionAmount(float h, float refraction) {
        return h * REFRACTION_AMOUNT_DP / BUTTON_HEIGHT_DP * Math.max(0f, refraction);
    }

    static float blurPx(float frost, float dp) { return (BLUR_DP + FROSTED_EXTRA_DP * clamp01(frost)) * dp; }

    static float bodyAlpha(float tint) {
        return TINT_BODY_MIN + (TINT_BODY_MAX - TINT_BODY_MIN) * clamp01(tint / GlassProfile.TINT_MAX);
    }

    /** Saturation matrix of Kyant's colorControls (brightness 0, contrast 1), row-major 4x5. */
    static float[] vibrancyMatrix() {
        float s = SATURATION, inv = 1f - s;
        float r = 0.213f * inv, g = 0.715f * inv, b = 0.072f * inv;
        float t = BRIGHTNESS * 255f;
        return new float[]{
                r + s, g, b, 0f, t,
                r, g + s, b, 0f, t,
                r, g, b + s, 0f, t,
                0f, 0f, 0f, 1f, 0f};
    }

    private static float clamp01(float x) { return Math.max(0f, Math.min(1f, x)); }

    static final String SDF = String.join("\n",
            "float sdRoundedRect(float2 coord, float2 halfSize, float radius) {",
            "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));",
            "    float outside = length(max(cornerCoord, 0.0)) - radius;",
            "    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);",
            "    return outside + inside;",
            "}",
            "float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {",
            "    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));",
            "    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {",
            "        return sign(coord) * normalize(max(cornerCoord, 0.0));",
            "    } else {",
            "        float gradX = step(cornerCoord.y, cornerCoord.x);",
            "        return sign(coord) * float2(gradX, 1.0 - gradX);",
            "    }",
            "}");

    /**
     * Kyant's RoundedRectRefractionWithDispersion (capsule radius), plus the island's jelly: uJelly
     * (a, b, tx, ty) scales the glass about its centre and shifts it, so the lens follows the pull
     * while the wallpaper stays put. {@code coord} is in the backdrop's space; uOffset moves it into
     * the bubble's.
     */
    static final String LENS = String.join("\n",
            "uniform shader content;",
            "uniform float2 uSize;",
            "uniform float2 uOffset;",
            "uniform float uRefractionHeight;",
            "uniform float uRefractionAmount;",
            "uniform float uDepthEffect;",
            "uniform float uChromatic;",
            "uniform float4 uJelly;",
            SDF,
            "float circleMap(float x) { return 1.0 - sqrt(1.0 - x * x); }",
            "half4 main(float2 coord) {",
            "    float2 halfSize = uSize * 0.5;",
            "    float2 p = coord + uOffset - halfSize;",
            "    p = (p - uJelly.zw) / uJelly.xy;",
            "    float radius = min(halfSize.x, halfSize.y);",
            "    float sd = sdRoundedRect(p, halfSize, radius);",
            "    if (-sd >= uRefractionHeight) return content.eval(coord);",
            "    sd = min(sd, 0.0);",
            "    float d = circleMap(1.0 - -sd / uRefractionHeight) * -uRefractionAmount;",
            "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));",
            "    float2 grad = normalize(gradSdRoundedRect(p, halfSize, gradRadius) + uDepthEffect * normalize(p + 1e-4));",
            "    float2 refracted = coord + d * grad;",
            "    float2 disp = d * grad * (uChromatic * (p.x * p.y) / (halfSize.x * halfSize.y));",
            "    half4 color = half4(0.0);",
            "    half4 red = content.eval(refracted + disp);",
            "    color.r += red.r / 3.5; color.a += red.a / 7.0;",
            "    half4 orange = content.eval(refracted + disp * (2.0 / 3.0));",
            "    color.r += orange.r / 3.5; color.g += orange.g / 7.0; color.a += orange.a / 7.0;",
            "    half4 yellow = content.eval(refracted + disp * (1.0 / 3.0));",
            "    color.r += yellow.r / 3.5; color.g += yellow.g / 3.5; color.a += yellow.a / 7.0;",
            "    half4 green = content.eval(refracted);",
            "    color.g += green.g / 3.5; color.a += green.a / 7.0;",
            "    half4 cyan = content.eval(refracted - disp * (1.0 / 3.0));",
            "    color.g += cyan.g / 3.5; color.b += cyan.b / 3.0; color.a += cyan.a / 7.0;",
            "    half4 blue = content.eval(refracted - disp * (2.0 / 3.0));",
            "    color.b += blue.b / 3.0; color.a += blue.a / 7.0;",
            "    half4 purple = content.eval(refracted - disp);",
            "    color.r += purple.r / 7.0; color.b += purple.b / 3.0; color.a += purple.a / 7.0;",
            "    return color;",
            "}");

    /**
     * Kyant's Default highlight, drawn as a thin ring: white where the outline faces the 45° light
     * (and the opposite edge), fading by |cos| toward the sides. Coordinates are bubble-local.
     */
    static final String HIGHLIGHT = String.join("\n",
            "uniform float2 uSize;",
            "uniform float uAngle;",
            "uniform float uWidth;",
            "uniform float uAlpha;",
            "uniform float3 uColor;",
            SDF,
            "half4 main(float2 coord) {",
            "    float2 halfSize = uSize * 0.5;",
            "    float2 p = coord - halfSize;",
            "    float radius = min(halfSize.x, halfSize.y);",
            "    float sd = sdRoundedRect(p, halfSize, radius);",
            "    float ring = 1.0 - smoothstep(0.0, uWidth * 1.5, abs(sd + uWidth * 0.5));",
            "    float2 grad = gradSdRoundedRect(p, halfSize, min(radius * 1.5, radius));",
            "    float d = dot(grad, float2(cos(uAngle), sin(uAngle)));",
            "    float a = ring * abs(d) * uAlpha;",
            "    return half4(half3(uColor * a), a);",
            "}");
}
