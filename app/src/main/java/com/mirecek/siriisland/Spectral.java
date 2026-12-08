package com.mirecek.siriisland;

/**
 * Chromatic aberration for the island's glass, as ClearPDF's tab blob shows it (Kyant's
 * RoundedRectRefractionWithDispersion, AndroidLiquidGlass, Apache 2.0): the glass is read at a few
 * points along the refraction displacement, from red (sample 0) to purple (the last), and each sample
 * adds to the channels of its prism colour. The split is scaled by {@link #CORNER}, so it is strongest
 * toward the diagonals and gone along the middle of each side, with the colour order flipping from one
 * quadrant to the next. Each channel's weights sum to 1, so a flat white stays white.
 * Pure Java; the shaders take the weights as uniforms.
 */
final class Spectral {
    private Spectral() {}

    /** Samples spread over the glass's wallpaper (cheap texture reads) and over the strands light (costly). */
    static final int WALLPAPER = 7, LIGHT = 5;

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

    /** Position of sample {@code i} of {@code n} along the spread: +1 (red, full displacement) .. -1 (purple). */
    static float position(int i, int n) { return 1f - 2f * i / (n - 1); }

    static final String UNIFORMS = String.join("\n",
        "uniform float3 uSpec7[7];",  // Spectral.W7
        "uniform float3 uSpec5[5];"); // Spectral.W5

    /**
     * Kyant's corner weight of the split: x * y over the half size (p relative to the glass centre), signed.
     * 0 along the axes, 1 at the box corners, about 0.5 where a round rim crosses the diagonals.
     */
    static final String CORNER = String.join("\n",
        "float specCorner(float2 p, float2 halfSize) {",
        "    return p.x * p.y / (halfSize.x * halfSize.y);",
        "}");
}
