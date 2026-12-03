package com.mirecek.siriisland;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import java.util.function.Consumer;

/**
 * Light follows tilt: the phone's tilt turns the glass's rim light around the edge, up to MAX_RAD
 * either way from the fixed light. Listens only between start() and stop().
 */
final class TiltLight implements SensorEventListener {
    private static final float MAX_RAD = (float) Math.toRadians(60);
    /** Low-pass factor per sensor event (SENSOR_DELAY_UI, about 15 a second). */
    private static final float SMOOTH = 0.25f;

    private final SensorManager sm;
    private final Sensor sensor;
    private final Consumer<Float> onRotation;
    private final float[] rot = new float[9];
    private final float[] orient = new float[3];
    private float value;
    private boolean running;

    TiltLight(Context c, Consumer<Float> onRotation) {
        sm = c.getSystemService(SensorManager.class);
        Sensor s = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        sensor = s != null ? s : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        this.onRotation = onRotation;
    }

    void start() {
        if (running || sensor == null) return;
        running = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
    }

    void stop() {
        if (!running) return;
        sm.unregisterListener(this);
        running = false;
        value = 0f;
        onRotation.accept(0f);
    }

    @Override public void onSensorChanged(SensorEvent e) {
        float roll;
        if (e.sensor.getType() == Sensor.TYPE_GAME_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rot, e.values);
            SensorManager.getOrientation(rot, orient);
            roll = orient[2];
        } else {
            roll = (float) Math.atan2(-e.values[0], e.values[2]);
        }
        float target = Math.max(-MAX_RAD, Math.min(MAX_RAD, roll));
        value += (target - value) * SMOOTH;
        onRotation.accept(value);
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) {}
}
