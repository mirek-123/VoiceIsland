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

    // Tab glass: the pressed blob of ClearPDF's sliding tab bar (GlassTabBar), measured on its 56 dp blob.
    /** The blob's height at full press (inner height 40 dp x 78/56). */
    static final float TAB_BLOB_DP = 56f;
    /** Lens at full press: refraction height 10 dp and amount 14 dp, as fractions of the blob's short side. */
    static final float TAB_LENS_HEIGHT = 10f / TAB_BLOB_DP;
    static final float TAB_LENS_AMOUNT = 14f / TAB_BLOB_DP;
    /** InnerShadow: radius and offset 8 dp, black 15 %; the lens's own glint, white 4 %. */
    static final float TAB_SHADOW_SIZE = 8f / TAB_BLOB_DP;
    static final float TAB_SHADOW_ALPHA = 0.15f;
    static final float TAB_GLINT = 0.04f;
    /** The light under the blob: white 15 % (0x26), radius 1.5 x the height. */
    static final float TAB_GLOW_ALPHA = 0.15f;
    static final float TAB_GLOW_RADIUS = 1.5f;
    /** The pill surface (0xFF404044) and its light-mode counterpart. */
    static final float[] TAB_PILL = {0x40 / 255f, 0x40 / 255f, 0x44 / 255f};
    static final float TAB_PILL_LIGHT = 0.93f;
    /** The pill surface's opacity over the wallpaper at Glass tint 0 and at the slider's maximum. */
    static final float TAB_BODY_MIN = 0.86f;
    static final float TAB_BODY_MAX = 0.98f;
    /** The lens band at the rim stays clear: the body fades in over this many lens heights, down to this share of clear. */
    static final float TAB_BAND = 1.3f;
    static final float TAB_RIM_CLEAR = 0.85f;
    /** Frosted lets the blurred wallpaper through the pill: its opacity drops by this share at Clear ↔ Frosted 100 %, and its grey turns milky. */
    static final float TAB_FROST_SEE = 0.45f;
    static final float TAB_FROST_MILK = 0.5f;

    /** The pill's opacity over the wallpaper for a Glass tint of {@code tint} (0..0.9) and Clear ↔ Frosted {@code frost} (0..1). */
    static float tabBodyAlpha(float tint, float frost) {
        float a = TAB_BODY_MIN + (TAB_BODY_MAX - TAB_BODY_MIN) * clamp01(tint / GlassProfile.TINT_MAX);
        return a * (1f - TAB_FROST_SEE * clamp01(frost));
    }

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

    private static final String LENS_UNIFORMS = String.join("\n",
            "uniform shader content;",
            "uniform float2 uSize;",
            "uniform float2 uOffset;",
            "uniform float uRefractionHeight;",
            "uniform float uRefractionAmount;",
            "uniform float uDepthEffect;",
            "uniform float uChromatic;",
            "uniform float4 uJelly;");

    /** The lens up to the refracted point; {@code d * grad} is the refraction displacement. */
    private static final String LENS_GEOMETRY = String.join("\n",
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
            "    float2 refracted = coord + d * grad;");

    /**
     * Kyant's RoundedRectRefractionWithDispersion (capsule radius), plus the island's jelly: uJelly
     * (a, b, tx, ty) scales the glass about its centre and shifts it, so the lens follows the pull
     * while the wallpaper stays put. {@code coord} is in the backdrop's space; uOffset moves it into
     * the bubble's.
     */
    static final String LENS = String.join("\n",
            LENS_UNIFORMS,
            LENS_GEOMETRY,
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

    /** How far the colours spread along the refraction displacement at Chromatic aberration 100 %, as a share of it (red end to blue end: twice this). */
    static final float ISLAND_SPREAD = 0.2f;

    /**
     * The same lens for the island, with a smooth chromatic aberration all round the rim: the wallpaper is
     * read at 7 points along the refraction displacement (red refracts least, blue most), whatever the
     * position on the rim, and weighed by {@link Spectral#W7}. Kyant's own split ({@link #LENS}, kept for
     * the tab bar and the controls) is proportional to x * y: nothing along the middle of each side.
     */
    static final String ISLAND_LENS = String.join("\n",
            LENS_UNIFORMS,
            "uniform float3 uSpec7[7];",  // Spectral.W7
            Spectral.JITTER,
            LENS_GEOMETRY,
            "    float2 disp = d * grad * (uChromatic * " + ISLAND_SPREAD + ");",
            "    if (abs(uChromatic) < 0.001) return content.eval(refracted);",
            "    float jit = specJit(coord);",
            "    half4 color = half4(0.0);",
            "    for (int i = 0; i < 7; i++) {",
            "        float t = float(i) / 3.0 - 1.0 + jit * 0.33;",
            "        half4 s = content.eval(refracted + disp * t);",
            "        color.rgb += s.rgb * half3(uSpec7[i]);",
            "        color.a += s.a / 7.0;",
            "    }",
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

    /**
     * The blob's surface and finish as one premultiplied layer: the pill body (uBody at uBodyAlpha, fading
     * out over uBand px toward the rim by uRimClear, so the lens band stays clear), the inner shadow (black:
     * the outline blurred by uShadowR and shifted down by uShadowOff, painted inside) and the white glint.
     * Coordinates are island-local.
     */
    static final String TAB_FINISH = String.join("\n",
            "uniform float2 uSize;",
            "uniform float3 uBody;",
            "uniform float uBodyAlpha;",
            "uniform float uBand;",
            "uniform float uRimClear;",
            "uniform float uShadowR;",
            "uniform float uShadowOff;",
            "uniform float uShadowAlpha;",
            "uniform float uGlint;",
            SDF,
            "half4 main(float2 coord) {",
            "    float2 halfSize = uSize * 0.5;",
            "    float2 p = coord - halfSize;",
            "    float radius = min(halfSize.x, halfSize.y);",
            "    float depth = -sdRoundedRect(p, halfSize, radius);",
            "    float ba = uBodyAlpha * mix(1.0, smoothstep(0.0, max(uBand, 1.0), depth), uRimClear);",
            "    float sd = sdRoundedRect(p - float2(0.0, uShadowOff), halfSize, radius);",
            "    float s = uShadowAlpha * smoothstep(-uShadowR, uShadowR, sd);",
            "    float3 c = uBody * ba * (1.0 - s);",
            "    float a = ba + s * (1.0 - ba);",
            "    c = c * (1.0 - uGlint) + uGlint;",
            "    a = a + uGlint * (1.0 - a);",
            "    return half4(half3(c), a);",
            "}");
}
