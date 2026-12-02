package com.mirecek.siriisland;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Kyant's InteractiveHighlight (the LiquidButton press of ClearPDF / OpenPDF) on a plain View:
 * <ul>
 * <li>Stretch: the control swells by 4 dp and leans toward the finger (rubber-banded with tanh),
 * stretching along the drag; on release it springs back with the Bounce strength setting.</li>
 * <li>Lift ({@link Lift}): while pressed the control and its parents up to the scroll view are
 * raised and stop clipping, so the stretched control draws above the cards around it; all of it
 * is put back once the release has settled.</li>
 * <li>Glow: a white wash (8 %) plus a radial light (15 %, radius 1.5 x the short side) under the
 * finger, added inside the control's shape. It rises with the press on Kyant's spring (damping
 * 0.5, stiffness 300), follows the finger and fades out on release. It runs only while touched
 * or settling, never on its own.</li>
 * </ul>
 * Only observes touches, so clicks work as before.
 */
final class PressEffect implements View.OnTouchListener, Choreographer.FrameCallback {
    /** Kyant's press spring: stiffness 300 (ω = √300), damping ratio 0.5. */
    private static final float GLOW_OMEGA = (float) Math.sqrt(300.0);
    private static final float GLOW_ZETA = 0.5f;
    private static final float WASH_ALPHA = 0.08f;
    private static final float LIGHT_ALPHA = 0.15f;
    private static final float LIGHT_RADIUS = 1.5f;
    /** Release overshoot tension at Bounce strength 100 %. */
    private static final float RELEASE_TENSION = 1.8f;
    private static final long RELEASE_MS = 420;

    private final View view;
    private final float dp;
    private final Glow glow = new Glow();
    private final Spring press = new Spring();
    private float x0, y0;
    private long lastFrameNs;
    private boolean framePosted;
    private boolean pressed;
    private boolean releasing;
    private final Lift lift;

    static <T extends View> T attach(T v) {
        PressEffect p = new PressEffect(v);
        v.setOnTouchListener(p);
        return v;
    }

    private PressEffect(View view) {
        this.view = view;
        dp = view.getResources().getDisplayMetrics().density;
        lift = new Lift(view);
    }

    @Override public boolean onTouch(View v, MotionEvent e) {
        float w = v.getWidth(), h = v.getHeight();
        if (w <= 0 || h <= 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                x0 = e.getRawX();
                y0 = e.getRawY();
                pressed = true;
                releasing = false;
                lift();
                glow.setFinger(e.getX(), e.getY());
                press.target = 1f;
                float s = 1f + 4f * dp / h;
                v.animate().scaleX(s).scaleY(s).translationX(0f).translationY(0f)
                        .setDuration(160).setInterpolator(new DecelerateInterpolator()).start();
                postFrame();
            }
            case MotionEvent.ACTION_MOVE -> {
                float ox = e.getRawX() - x0, oy = e.getRawY() - y0;
                float max = Math.min(w, h), maxDim = Math.max(w, h);
                v.animate().cancel();
                v.setTranslationX(max * (float) Math.tanh(0.05f * ox / max));
                v.setTranslationY(max * (float) Math.tanh(0.05f * oy / max));
                double a = Math.atan2(oy, ox);
                float s = 1f + 4f * dp / h, drag = 4f * dp / h;
                v.setScaleX(s + drag * (float) Math.abs(Math.cos(a) * ox / maxDim) * Math.min(1f, w / h));
                v.setScaleY(s + drag * (float) Math.abs(Math.sin(a) * oy / maxDim) * Math.min(1f, h / w));
                glow.setFinger(e.getX(), e.getY());
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressed = false;
                releasing = true;
                press.target = 0f;
                float tension = StrandsMotion.bounceTension(RELEASE_TENSION, Prefs.bounce(v.getContext()));
                v.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                        .setDuration(RELEASE_MS).setInterpolator(new OvershootInterpolator(tension))
                        .withEndAction(() -> {
                            releasing = false;
                            dropIfIdle();
                        }).start();
                postFrame();
            }
            default -> { }
        }
        return false;
    }

    private void postFrame() {
        if (framePosted) return;
        framePosted = true;
        lastFrameNs = 0;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override public void doFrame(long nanos) {
        framePosted = false;
        float dt = lastFrameNs == 0 ? 1f / 120f : Math.min(0.05f, (nanos - lastFrameNs) / 1e9f);
        lastFrameNs = nanos;
        press.step(dt, GLOW_OMEGA, GLOW_ZETA);
        boolean done = !pressed && press.settled(0.002f);
        if (done) press.snap(0f);
        glow.invalidateSelf();
        if (done) dropIfIdle();
        else if (pressed && press.settled(0.002f)) press.snap(1f); // held still: stop stepping
        else {
            framePosted = true;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    // ---- lift ----

    private void lift() {
        if (lift.raised()) return;
        view.getOverlay().add(glow);
        glow.setBounds(0, 0, view.getWidth(), view.getHeight());
        lift.raise();
    }

    private void dropIfIdle() {
        if (pressed || releasing || press.x > 0.002f || !lift.raised()) return;
        lift.drop();
        view.getOverlay().remove(glow);
    }

    // ---- glow ----

    /** The press light, drawn in the view's overlay and clipped to its background's outline. */
    private final class Glow extends Drawable {
        private final Paint wash = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shape = new Path();
        private final Outline outline = new Outline();
        private final Rect rect = new Rect();
        private float fx, fy;
        private RadialGradient gradient;
        private float gradientRadius;

        Glow() {
            wash.setColor(Color.WHITE);
            wash.setBlendMode(BlendMode.PLUS);
            light.setBlendMode(BlendMode.PLUS);
        }

        void setFinger(float x, float y) {
            fx = x;
            fy = y;
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            float p = Math.max(0f, Math.min(1.2f, press.x));
            if (p <= 0.002f) return;
            int w = view.getWidth(), h = view.getHeight();
            shapeFor(w, h);
            canvas.save();
            canvas.clipPath(shape);
            wash.setAlpha(Math.round(255 * Math.min(1f, WASH_ALPHA * p)));
            canvas.drawRect(0, 0, w, h, wash);
            float r = LIGHT_RADIUS * Math.min(w, h);
            if (gradient == null || r != gradientRadius) {
                // Kyant's smoothstep(radius, radius / 2, d): full inside half the radius, gone at the radius.
                int n = 8;
                int[] colors = new int[n + 2];
                float[] stops = new float[n + 2];
                colors[0] = Color.WHITE;
                for (int i = 0; i <= n; i++) {
                    float u = (float) i / n;
                    stops[i + 1] = 0.5f + 0.5f * u;
                    colors[i + 1] = Math.round(255 * (1f - u * u * (3f - 2f * u))) << 24 | 0xFFFFFF;
                }
                gradient = new RadialGradient(0f, 0f, r, colors, stops, Shader.TileMode.CLAMP);
                gradientRadius = r;
                light.setShader(gradient);
            }
            light.setAlpha(Math.round(255 * Math.min(1f, LIGHT_ALPHA * p)));
            canvas.translate(fx, fy);
            canvas.drawCircle(0f, 0f, r, light);
            canvas.restore();
        }

        private void shapeFor(int w, int h) {
            shape.rewind();
            Drawable bg = view.getBackground();
            outline.setEmpty();
            if (bg != null) bg.getOutline(outline);
            if (!outline.isEmpty() && outline.getRect(rect)) {
                float rad = outline.getRadius();
                shape.addRoundRect(rect.left, rect.top, rect.right, rect.bottom, rad, rad, Path.Direction.CW);
            } else {
                float rad = Math.min(w, h) / 2f;
                shape.addRoundRect(0, 0, w, h, rad, rad, Path.Direction.CW);
            }
        }

        @Override public void setAlpha(int alpha) {}

        @Override public void setColorFilter(ColorFilter cf) {}

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
