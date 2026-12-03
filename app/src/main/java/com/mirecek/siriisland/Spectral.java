package com.mirecek.siriisland;

/**
 * Smooth chromatic aberration for the island's glass: the colour channels are sampled at a few
 * positions spread along the glass's refraction (red refracts least, blue most) and weighed by a
 * smooth spectrum, so the rim shows a continuous fringe instead of two or three colour ghosts. Each
 * channel's weights sum to 1, so a flat white stays white and nothing shifts in tint or brightness.
 * Pure Java; the shaders take the weights as uniforms.
 */
final class Spectral {
    private Spectral() {}

    /** Samples spread over the glass's wallpaper (cheap texture reads) and over the strands light (costly). */
    static final int WALLPAPER = 7, LIGHT = 5;
    /** Sensitivity of the channels along the spread (-1 red end .. +1 blue end): centre and width. */
    private static final float EDGE = 0.65f, WIDTH = 0.55f;

    /** Weights of {@link #WALLPAPER} samples as float3 per sample (r, g, b), for {@code uSpec7}. */
    static final float[] W7 = weights(WALLPAPER);
    /** Weights of {@link #LIGHT} samples, for {@code uSpec5}. */
    static final float[] W5 = weights(LIGHT);

    /** Position of sample {@code i} of {@code n} along the spread: -1 (red) .. +1 (blue). */
    static float position(int i, int n) { return -1f + 2f * i / (n - 1); }

    /** r, g, b weight triples for {@code n} samples; each channel's weights sum to 1. */
    static float[] weights(int n) {
        float[] w = new float[n * 3];
        float[] sum = new float[3];
        for (int i = 0; i < n; i++) {
            float t = position(i, n);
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
        "uniform float3 uSpec7[7];",  // Spectral.W7
        "uniform float3 uSpec5[5];"); // Spectral.W5

    /** A per-pixel offset in -0.5..0.5 (interleaved gradient noise): moves the samples by a fraction of their spacing so the steps don't band. */
    static final String JITTER = String.join("\n",
        "float specJit(float2 fc) {",
        "    return fract(52.9829189 * fract(dot(fc, float2(0.06711056, 0.00583715)))) - 0.5;",
        "}");
}
