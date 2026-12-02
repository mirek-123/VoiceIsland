package com.mirecek.siriisland;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Switch;

/**
 * iOS 27 switch after Kyant's LiquidToggle (AndroidLiquidGlass catalog, Apache 2.0), the toggle
 * ClearPDF, Convx and BitChord use: a 64x28 dp capsule track that fades from grey to green and a
 * 40x24 dp white thumb. While held the thumb grows (1.5x at Press size 100 %) and turns into a
 * real-time glass lens ({@link GlassSlider#LENS}) that refracts the track under it, with a lit rim
 * and colour fringes; it squashes along its own speed. Dragged past either end it rubber-bands
 * toward the finger and springs back on release. Tap toggles, drag slides it across, a cancelled
 * drag goes back. Lens, press size, stretch, speed and bounce come from {@link Prefs#feel}.
 */
final class LiquidToggle extends View {
    interface OnChange {
        void changed(boolean on);
    }

    private static final float TRACK_W = 64, TRACK_H = 28, THUMB_W = 40, THUMB_H = 24, PAD = 2;
    private static final float DRAG_W = TRACK_W - THUMB_W - 2 * PAD;
    /** Room around the track for the grown lens and the rubber band. */
    private static final float MARGIN = 16;
    /** Thumb scale while held at Press size 100 %; capped so the lens stays inside MARGIN. */
    private static final float PRESSED_GROW = 0.5f, MAX_GROW = 0.7f;
    /** Rubber band past either end at Drag stretch 100 %, dp. */
    private static final float OVER_DP = 8f;
    private static final int TRACK_OFF = 0x5C787880;
    private static final int TRACK_ON = 0xFF30D158;

    private final float dp;
    private final Spring value = new Spring();
    private final Spring press = new Spring();
    /** Rubber band past either end, px (signed). */
    private final Spring over = new Spring();
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final RectF thumb = new RectF();
    private final RuntimeShader lens = new RuntimeShader(GlassSlider.LENS);
    /** The track, recorded each frame, drawn as is and once more through the lens. */
    private final RenderNode under = new RenderNode("ToggleTrack");
    private final RenderNode glassNode = new RenderNode("ToggleGlass");
    /** Raised above the cards while the lens is grown, so it is never cut (see {@link Lift}). */
    private final Lift lift = new Lift(this);
    private boolean on;
    private OnChange listener;
    private long lastFrame;
    private boolean reduceMotion;
    /** Switch and slider feel (Prefs.feel), re-read when a touch or animation starts. */
    private Prefs.Feel feel;
    private boolean held, didDrag, onAtPress;
    private float lastX, downX;
    /** Unclamped drag position (0..1 inside the track); beyond it is the rubber band. */
    private float raw;

    LiquidToggle(Context c, boolean checked) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        on = checked;
        value.snap(on ? 1f : 0f);
        surface.setColor(0xFFFFFFFF);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(1.2f * dp);
        shadow.setColor(0x33000000);
        shadow.setMaskFilter(new BlurMaskFilter(4f * dp, BlurMaskFilter.Blur.NORMAL));
        lens.setFloatUniform("uDp", dp);
        lens.setColorUniform("uBg", Ui.CARD);
        feel = Prefs.feel(c);
        setClickable(true);
        setFocusable(true);
        reduceMotion = Prefs.reduceMotion(c);
        setStateDescription(on ? "On" : "Off");
    }

    void setOnChange(OnChange l) { listener = l; }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(Math.round((TRACK_W + 2 * MARGIN) * dp), Math.round(Math.max(48, TRACK_H + 2 * MARGIN) * dp));
    }

    private void commit(boolean next) {
        value.target = next ? 1f : 0f;
        if (next != on) {
            on = next;
            setStateDescription(on ? "On" : "Off");
            if (listener != null) listener.changed(on);
        }
        invalidate();
    }

    @Override
    public boolean performClick() {
        super.performClick();
        commit(!on);
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                held = true;
                didDrag = false;
                onAtPress = on;
                downX = lastX = e.getX();
                raw = value.x;
                reduceMotion = Prefs.reduceMotion(getContext());
                feel = Prefs.feel(getContext());
                press.target = reduceMotion ? 0f : 1f;
                if (!reduceMotion) lift.raise();
                lastFrame = 0;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!held) return false;
                if (!didDrag && Math.abs(e.getX() - downX) > 6 * dp) {
                    didDrag = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (didDrag) {
                    raw += (e.getX() - lastX) / (DRAG_W * dp);
                    value.x = Math.max(0f, Math.min(1f, raw));
                    value.target = value.x;
                    float excess = (raw - value.x) * DRAG_W * dp, max = OVER_DP * dp * feel.stretch();
                    over.target = max > 0f ? max * (float) Math.tanh(excess / (2f * max)) : 0f;
                    invalidate();
                }
                lastX = e.getX();
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                if (!held) return false;
                held = false;
                press.target = 0f;
                over.target = 0f;
                if (didDrag) commit(value.x >= 0.5f);
                else performClick();
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                if (!held) return false;
                held = false;
                press.target = 0f;
                over.target = 0f;
                commit(onAtPress);
                return true;
            }
            default -> { return held; }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        if (lastFrame == 0) feel = Prefs.feel(getContext());
        float bounce = feel.bounce(), speed = feel.speed();
        float dt = lastFrame == 0 ? 0f : Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (!(held && didDrag)) {
            if (reduceMotion) value.snap(value.target);
            else value.step(dt, 20f * speed, StrandsMotion.bounceZeta(0.7f, bounce));
        }
        if (reduceMotion) {
            press.snap(press.target);
            over.snap(0f);
        } else {
            press.step(dt, 30f * speed, StrandsMotion.bounceZeta(0.62f, bounce));
            over.step(dt, 30f * speed, StrandsMotion.bounceZeta(0.6f, bounce));
        }
        float f = Math.max(0f, Math.min(1f, value.x));
        float p = Math.max(0f, Math.min(1f, press.x));
        float o = over.x;

        int vw = getWidth(), vh = getHeight();
        float ox = (vw - TRACK_W * dp) / 2f, oy = (vh - TRACK_H * dp) / 2f;
        trackRect.set(ox, oy, ox + TRACK_W * dp, oy + TRACK_H * dp);
        float tr = trackRect.height() / 2f;
        track.setColor(mix(TRACK_OFF, TRACK_ON, f));
        under.setPosition(0, 0, vw, vh);
        RecordingCanvas rc = under.beginRecording();
        rc.drawRoundRect(trackRect, tr, tr, track);
        under.endRecording();
        canvas.drawRenderNode(under);

        // Thumb: grows with the press, squashes along its own speed (LiquidToggle's layer block),
        // and stretches toward the finger past either end (rubber band).
        float scale = 1f + Math.min(MAX_GROW, PRESSED_GROW * feel.press()) * press.x;
        float v = reduceMotion ? 0f : Math.abs(value.v) / 50f * feel.stretch();
        float sx = scale / (1f - Math.min(0.2f, v * 0.75f));
        float sy = scale * (1f - Math.min(0.2f, v * 0.25f));
        float cx = ox + (PAD + DRAG_W * f + THUMB_W / 2f) * dp + o / 2f, cy = trackRect.centerY();
        float hw = THUMB_W * dp * sx / 2f + Math.abs(o) / 2f;
        float hh = THUMB_H * dp * sy / 2f * (1f - 0.1f * Math.min(1f, Math.abs(o) / (OVER_DP * dp)));
        thumb.set(cx - hw, cy - hh, cx + hw, cy + hh);
        float r = thumb.height() / 2f;

        thumb.offset(0, 1f * dp);
        canvas.drawRoundRect(thumb, r, r, shadow);
        thumb.offset(0, -1f * dp);

        if (p > 0.01f) {
            // The lens refracts the real track under it: bent into the rim, a little magnified in
            // the middle, red and blue split at the edge.
            lens.setFloatUniform("uC", cx, cy);
            lens.setFloatUniform("uHalf", hw, hh);
            lens.setFloatUniform("uAlpha", p);
            lens.setFloatUniform("uRefract", feel.lens());
            lens.setFloatUniform("uChroma", feel.chroma());
            lens.setFloatUniform("uHighlight", feel.highlight());
            glassNode.setPosition(0, 0, vw, vh);
            glassNode.setRenderEffect(RenderEffect.createRuntimeShaderEffect(lens, "content"));
            RecordingCanvas gc = glassNode.beginRecording();
            gc.drawRenderNode(under);
            glassNode.endRecording();
            canvas.drawRenderNode(glassNode);
            int a = Math.min(255, Math.round(0xB0 * p * feel.highlight()));
            rim.setShader(new LinearGradient(thumb.left, thumb.top, thumb.right, thumb.bottom,
                    new int[]{a << 24 | 0xFFFFFF, (a / 5) << 24 | 0xFFFFFF, (a / 2) << 24 | 0xFFFFFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(thumb, r, r, rim);
        }
        surface.setAlpha(Math.round(255 * (1f - p)));
        canvas.drawRoundRect(thumb, r, r, surface);

        boolean settled = value.settled(0.001f) && press.settled(0.002f) && over.settled(0.05f);
        if (!settled || held) postInvalidateOnAnimation();
        else {
            lastFrame = 0;
            lift.drop();
        }
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private static int mix(int a, int b, float t) {
        int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return Math.round(aa + (ba - aa) * t) << 24 | Math.round(ar + (br - ar) * t) << 16
                | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(Switch.class.getName());
        info.setCheckable(true);
        info.setChecked(on);
    }
}
