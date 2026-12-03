package com.mirecek.siriisland;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import java.util.function.Consumer;

/**
 * Light follows tilt: the phone's tilt turns the glass's rim light around the edge, up to MAX_RAD
 * either way from the fixed light, both scaled by the strength slider (100 % = 1x). Listens only
 * between start() and stop().
 */
final class TiltLight implements SensorEventListener {
    private static final float MAX_RAD = (float) Math.toRadians(60);
    /** At 100 %, a comfortable ±30° wrist tilt reaches the ±60° maximum. */
    private static final float GAIN = 2f;
    /** Low-pass for the raw accelerometer fallback (gravity sensors arrive already filtered). */
    private static final float ACC_SMOOTH = 0.2f;
    /** Low-pass factor per sensor event (SENSOR_DELAY_UI, about 15 a second). */
    private static final float SMOOTH = 0.25f;

    private final Context c;
    private final SensorManager sm;
    private final Sensor sensor;
    private final Consumer<Float> onRotation;
    private final float[] grav = new float[3];
    private boolean gravSeeded;
    private float value;
    private boolean running;
    private float strength = 1f;

    TiltLight(Context c, Consumer<Float> onRotation) {
        this.c = c;
        sm = c.getSystemService(SensorManager.class);
        Sensor s = sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
        sensor = s != null ? s : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        this.onRotation = onRotation;
    }

    /** Also called on every setting change while running: picks up a new strength. */
    void start() {
        strength = Prefs.tiltStrengthPct(c) / 100f;
        if (running || sensor == null) return;
        running = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
    }

    void stop() {
        if (!running) return;
        sm.unregisterListener(this);
        running = false;
        gravSeeded = false;
        value = 0f;
        onRotation.accept(0f);
    }

    @Override public void onSensorChanged(SensorEvent e) {
        float gx = e.values[0], gy = e.values[1], gz = e.values[2];
        if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            if (!gravSeeded) {
                System.arraycopy(e.values, 0, grav, 0, 3);
                gravSeeded = true;
            } else {
                for (int i = 0; i < 3; i++) grav[i] += (e.values[i] - grav[i]) * ACC_SMOOTH;
            }
            gx = grav[0]; gy = grav[1]; gz = grav[2];
        }
        value = TiltMath.step(value, GAIN * strength * TiltMath.sideTilt(gx, gy, gz), SMOOTH, MAX_RAD * strength);
        onRotation.accept(value);
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) {}
}
