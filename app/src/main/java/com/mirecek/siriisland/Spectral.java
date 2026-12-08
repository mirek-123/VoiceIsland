package com.mirecek.siriisland;

/**
 * Chromatic aberration for the island's glass, in two styles (Prefs.CLEARPDF_ABERRATION). In both the
 * colours split along the glass's refraction, so the fringe shows wherever the lens bends the picture, and
 * each channel's weights sum to 1, so a flat white stays white.
 * <ul>
 * <li><b>Smooth</b> (default): the channels are read at a few points along the refraction (red refracting
 * least, blue most) and weighed by a smooth spectrum ({@link #SMOOTH7}, {@link #SMOOTH5}), with a per-pixel
 * jitter, for one soft, continuous fringe.</li>
 * <li><b>ClearPDF colour aberration</b>, after ClearPDF's tab blob (Kyant's RoundedRectRefractionWithDispersion,
 * AndroidLiquidGlass, Apache 2.0): a wider split read from red (sample 0, the full spread) to purple (the
 * last), each sample adding to the channels of its prism colour ({@link #W7}, {@link #W5}), so the fringe
 * shows as distinct, vivid bands.</li>
 * </ul>
 * Pure Java; the shaders take the weights and {@code uPrism} as uniforms and use {@link #FUNCTIONS}.
 */
final class Spectral {
    private Spectral() {}

    /** Kyant's 7 samples: red, orange, yellow, green, cyan, blue, purple; r, g, b per sample, for {@code uSpec7}. */
    static final float[] W7 = {
        1f / 3.5f, 0f, 0f,
        1f / 3.5f, 1f / 7f, 0f,
        1f / 3.5f, 1f / 3.5f, 0f,
        0f, 1f / 3.5f, 0f,
        0f, 1f / 3.5f, 1f / 3f,
        0f, 0f, 1f / 3f,
        1f / 7f, 0f, 1f / 3f,
    };

    /** The same prism over 5 samples: red, yellow, green, cyan, purple; for {@code uSpec5}. */
    static final float[] W5 = {
        0.4f, 0f, 0f,
        0.4f, 1f / 3f, 0f,
        0f, 1f / 3f, 0f,
        0f, 1f / 3f, 0.5f,
        0.2f, 0f, 0.5f,
    };

    /** Sensitivity of the channels along the smooth spread (-1 red end .. +1 blue end): centre and width. */
    private static final float EDGE = 0.65f, WIDTH = 0.55f;
    /** The smooth spectrum over 7 and 5 samples, red at sample 0. */
    static final float[] SMOOTH7 = smooth(7), SMOOTH5 = smooth(5);

    static float[] w7(boolean prism) { return prism ? W7 : SMOOTH7; }

    static float[] w5(boolean prism) { return prism ? W5 : SMOOTH5; }

    /**
     * Where sample {@code i} of {@code n} sits along the spread, without jitter, as the shaders' specT:
     * smooth from -1 (red, refracting least) to +1; prism from +1 (red, the full spread) to -1.
     */
    static float position(int i, int n, boolean prism) {
        float t = -1f + 2f * i / (n - 1);
        return prism ? -t : t;
    }

    /** r, g, b weight triples of the smooth spectrum for {@code n} samples; each channel's weights sum to 1. */
    static float[] smooth(int n) {
        float[] w = new float[n * 3];
        float[] sum = new float[3];
        for (int i = 0; i < n; i++) {
            float t = position(i, n, false);
            for (int c = 0; c < 3; c++) {
                float d = (t - (c - 1) * EDGE) / WIDTH;
                w[i * 3 + c] = (float) Math.exp(-d * d);
                sum[c] += w[i * 3 + c];
            }
        }
        for (int i = 0; i < n; i++) for (int c = 0; c < 3; c++) w[i * 3 + c] /= sum[c];
        return w;
    }

    static final String UNIFORMS = String.join("\n",
        "uniform float3 uSpec7[7];",   // Spectral.w7
        "uniform float3 uSpec5[5];",   // Spectral.w5
        "uniform float uPrism;"); // 1: ClearPDF colour aberration, 0: the smooth one

    /**
     * specJit: a per-pixel offset in -0.5..0.5 (interleaved gradient noise) that moves the smooth samples by a
     * fraction of their spacing so the steps don't band. specT: sample {@code i}'s position (see position()).
     * specK: the spread, {@code soft} (smooth style) or {@code prism} by style. Need uPrism declared first.
     */
    static final String FUNCTIONS = String.join("\n",
        "float specJit(float2 fc) {",
        "    return fract(52.9829189 * fract(dot(fc, float2(0.06711056, 0.00583715)))) - 0.5;",
        "}",
        "float specT(int i, float step, float jit) {",
        "    float t = -1.0 + float(i) * step;",
        "    return mix(t + jit * step, -t, uPrism);",
        "}",
        "float specK(float soft, float prism) {",
        "    return mix(soft, prism, uPrism);",
        "}");

    /**
     * ClearPDF's dispersion (Kyant's RoundedRectRefractionWithDispersion): the wallpaper is read at 7 points
     * on a straight line from {@code at} along {@code disp}, red at +disp, purple at -disp, each adding to the
     * channels of its prism colour (uSpec7 = {@link #W7}). {@code disp} is a share of the refraction
     * displacement in wallpaper pixels, so the colours split only where the glass moves the picture, and in
     * straight bands, never along the lens curve. Needs {@code content} and uSpec7 declared first.
     */
    static final String PRISM = String.join("\n",
        "half3 prismSample(float2 at, float2 disp) {",
        "    half3 c = half3(0.0);",
        "    for (int i = 0; i < 7; i++) {",
        "        c += content.eval(at + disp * (1.0 - float(i) / 3.0)).rgb * half3(uSpec7[i]);",
        "    }",
        "    return c;",
        "}");
}
