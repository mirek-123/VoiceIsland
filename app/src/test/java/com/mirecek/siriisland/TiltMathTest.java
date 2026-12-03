package com.mirecek.siriisland;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TiltMathTest {
    private static final float G = 9.81f;
    private static final float DEG = (float) Math.toRadians(1);
    private static final float S30 = (float) Math.sin(Math.toRadians(30));
    private static final float C30 = (float) Math.cos(Math.toRadians(30));

    @Test
    public void uprightPortraitIsNoTilt() {
        assertEquals(0f, TiltMath.sideTilt(0f, G, 0f), 0.001f);
    }

    @Test
    public void uprightRightEdgeDown30() {
        assertEquals(Math.toRadians(30), TiltMath.sideTilt(-G * S30, G * C30, 0f), DEG);
    }

    @Test
    public void uprightLeftEdgeDown30() {
        assertEquals(Math.toRadians(-30), TiltMath.sideTilt(G * S30, G * C30, 0f), DEG);
    }

    @Test
    public void flatOnTableIsNoTilt() {
        assertEquals(0f, TiltMath.sideTilt(0f, 0f, G), 0.001f);
    }

    @Test
    public void flatTiltedRight30() {
        assertEquals(Math.toRadians(30), TiltMath.sideTilt(-G * S30, 0f, G * C30), DEG);
    }

    @Test
    public void uprightWithForwardLeanDoesNotMoveIt() {
        // Leaning the top away (z reads positive) must not read as a side tilt.
        float pitch = (float) Math.toRadians(40);
        assertEquals(0f, TiltMath.sideTilt(0f, G * (float) Math.cos(pitch), G * (float) Math.sin(pitch)), 0.001f);
    }

    @Test
    public void stepClampsTheTarget() {
        float max = (float) Math.toRadians(60);
        assertEquals(max, TiltMath.step(max, 10f, 0.5f, max), 1e-6f);
        assertEquals(-max, TiltMath.step(-max, -10f, 0.5f, max), 1e-6f);
        assertEquals(max / 2, TiltMath.step(0f, 10f, 0.5f, max), 1e-6f);
    }

    @Test
    public void stepLowPasses() {
        assertEquals(0.25f, TiltMath.step(0f, 1f, 0.25f, 2f), 1e-6f);
        float v = 0f;
        for (int i = 0; i < 40; i++) v = TiltMath.step(v, 1f, 0.25f, 2f);
        assertEquals(1f, v, 0.001f);
    }
}
