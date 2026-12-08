package com.mirecek.siriisland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpectralTest {
    private static float[] sums(float[] w) {
        float[] s = new float[3];
        for (int i = 0; i < w.length; i++) s[i % 3] += w[i];
        return s;
    }

    /** Where the channel sits along the spread, in the shader's direction for that style. */
    private static float centroid(float[] w, int channel, boolean corners) {
        int n = w.length / 3;
        float c = 0f;
        for (int i = 0; i < n; i++) c += w[i * 3 + channel] * Spectral.position(i, n, corners);
        return c;
    }

    @Test public void eachChannelSumsToOneSoWhiteStaysWhite() {
        for (float[] w : new float[][]{Spectral.W7, Spectral.W5, Spectral.SMOOTH7, Spectral.SMOOTH5}) {
            float[] s = sums(w);
            for (float v : s) assertEquals(1f, v, 1e-5f);
        }
    }

    @Test public void cornersPutRedOnTheFullDisplacementAndPurpleOnTheOtherEnd() {
        for (float[] w : new float[][]{Spectral.w7(true), Spectral.w5(true)}) {
            float r = centroid(w, 0, true), g = centroid(w, 1, true), b = centroid(w, 2, true);
            assertTrue(r > 0.2f);
            assertTrue(r > g && g > b);
            assertTrue(b < -0.2f);
        }
    }

    @Test public void allRoundRefractsRedLeastAndBlueMostWithGreenCentred() {
        for (float[] w : new float[][]{Spectral.w7(false), Spectral.w5(false)}) {
            assertTrue(centroid(w, 0, false) < -0.2f);
            assertEquals(0f, centroid(w, 1, false), 1e-5f);
            assertTrue(centroid(w, 2, false) > 0.2f);
        }
    }
}
