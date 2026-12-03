package com.mirecek.siriisland;

/** Pure tilt maths for TiltLight (no Android types). */
final class TiltMath {
    private TiltMath() {}

    /**
     * Left/right tilt in radians from a gravity vector in device coordinates (x right, y up the
     * screen, z out of it; at rest it reads the reaction to gravity, so upright is (0, +g, 0)).
     * Positive when the phone's right edge goes down. Unlike roll from an orientation matrix this
     * stays well defined with the phone upright and when it lies flat.
     */
    static float sideTilt(float gx, float gy, float gz) {
        return (float) Math.atan2(-gx, Math.sqrt((double) gy * gy + (double) gz * gz));
    }

    /** One low-pass step of value toward target after clamping the target to ±max. */
    static float step(float value, float target, float smooth, float max) {
        float t = Math.max(-max, Math.min(max, target));
        return value + (t - value) * smooth;
    }
}
