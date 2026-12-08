package com.mirecek.siriisland;

/**
 * Chromatic aberration for the island's glass, in two styles (Prefs.CORNER_RAINBOW):
 * <ul>
 * <li><b>All round</b> (default): the colour channels are read at a few points along the glass's
 * refraction (red refracting least, blue most) and weighed by a smooth spectrum ({@link #SMOOTH7},
 * {@link #SMOOTH5}), with a per-pixel jitter, so the whole rim shows one even, continuous fringe.</li>
 * <li><b>Corners</b>, as ClearPDF's tab blob shows it (Kyant's RoundedRectRefractionWithDispersion,
 * AndroidLiquidGlass, Apache 2.0): the glass is read along the displacement from red (sample 0) to
 * purple (the last), each sample adding to the channels of its prism colour ({@link #W7},
 * {@link #W5}). The split is scaled by x * y, so it is strongest on the diagonals and gone along the
 * middle of each side, with the colour order flipping from one quadrant to the next.</li>
 * </ul>
 * Each channel's weights sum to 1 in both, so a flat white stays white. Pure Java; the shaders take
 * the weights and {@code uCornerSplit} as uniforms and use {@link #FUNCTIONS} for the spread.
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

    static float[] w7(boolean corners) { return corners ? W7 : SMOOTH7; }

    static float[] w5(boolean corners) { return corners ? W5 : SMOOTH5; }

    /**
     * Where sample {@code i} of {@code n} sits along the spread, without jitter, as the shaders' specT:
     * all round from -1 (red, refracting least) to +1; corners from +1 (red, the full displacement) to -1.
     */
    static float position(int i, int n, boolean corners) {
        float t = -1f + 2f * i / (n - 1);
        return corners ? -t : t;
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
        "uniform float uCornerSplit;"); // 1: ClearPDF's corner split, 0: the smooth one all round

    /**
     * specJit: a per-pixel offset in -0.5..0.5 (interleaved gradient noise) that moves the smooth samples by a
     * fraction of their spacing so the steps don't band. specT: sample {@code i}'s position (see position()).
     * specK: the spread, {@code allRound} everywhere or {@code corner} times Kyant's x * y over the half size
     * ({@code p} relative to the glass centre; 0 along the axes, about 0.5 where a round rim meets a diagonal).
     * Need uCornerSplit declared first.
     */
    static final String FUNCTIONS = String.join("\n",
        "float specJit(float2 fc) {",
        "    return fract(52.9829189 * fract(dot(fc, float2(0.06711056, 0.00583715)))) - 0.5;",
        "}",
        "float specT(int i, float step, float jit) {",
        "    float t = -1.0 + float(i) * step;",
        "    return mix(t + jit * step, -t, uCornerSplit);",
        "}",
        "float specK(float allRound, float corner, float2 p, float2 halfSize) {",
        "    return mix(allRound, corner * p.x * p.y / (halfSize.x * halfSize.y), uCornerSplit);",
        "}");
}
