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

    private static float centroid(float[] w, int n, int channel) {
        float c = 0f;
        for (int i = 0; i < n; i++) c += w[i * 3 + channel] * Spectral.position(i, n);
        return c;
    }

    @Test public void eachChannelSumsToOneSoWhiteStaysWhite() {
        for (float[] w : new float[][]{Spectral.W7, Spectral.W5}) {
            float[] s = sums(w);
            for (float v : s) assertEquals(1f, v, 1e-5f);
        }
    }

    @Test public void redSitsOnTheLowRefractionEndAndBlueOnTheHighOne() {
        for (int n : new int[]{Spectral.WALLPAPER, Spectral.LIGHT}) {
            float[] w = Spectral.weights(n);
            assertTrue(centroid(w, n, 0) < -0.2f);
            assertEquals(0f, centroid(w, n, 1), 1e-5f);
            assertTrue(centroid(w, n, 2) > 0.2f);
        }
    }
}
