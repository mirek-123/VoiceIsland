package com.mirecek.siriisland;

import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Segmented control ported from ClearPDF's {@code GlassTabs} (ui/glass/Tabs.kt and the
 * {@code DampedDragAnimation} in Press.kt, https://github.com/Chethan616/ClearPDF, Copyright
 * Chethan616, Apache 2.0), which builds on Kyant's AndroidLiquidGlass (Apache 2.0). Same layers:
 * <ol>
 * <li>The bar: a glass capsule with Kyant's default highlight; while held it widens by 16 dp and
 * leans up to 4 dp toward the drag, and a soft light sits under the blob (InteractiveHighlight).</li>
 * <li>The choices in white ink. While held they swell to 1.18x.</li>
 * <li>A hidden copy of the bar: the pill surface with the choices in the accent colour. It is only
 * ever seen through the blob.</li>
 * <li>The blob, one choice wide and 8 dp shorter than the bar, over the chosen one. It shows the
 * hidden copy (so the choice under it is a pill with an accent label) through Kyant's lens: refraction
 * height 10 dp and amount 14 dp times the press, with chromatic aberration, the default highlight and
 * an inner shadow (radius and offset 8 dp) as it is pressed. Pressed it grows to 78/56 of its size
 * (taller than the bar) and squashes along its velocity.</li>
 * </ol>
 * Motion is ClearPDF's: the blob follows a drag on a stiff spring (stiffness 1000, critically damped),
 * lands on the nearest choice when let go, and only shrinks back once it has nearly arrived; a tap on
 * a choice presses the blob, slides it there and releases it. The Glass page's switch, slider and tab
 * settings (lens, press size, stretch, speed, bounce, chromatic aberration, highlight) scale it.
 * While the blob is grown the bar is raised above the cards ({@link Lift}), so it is never cut.
 *
 * <p>Each choice is still a TextView (with transparent text, the bar draws the labels), so TalkBack
 * and keyboard clicks select it as before.
 */
final class GlassTabBar extends FrameLayout implements Ui.Choice {
    /** ClearPDF: the bar is 64 dp in a dock; here 48 dp, the blob 8 dp shorter, 4 dp inset. */
    private static final float BAR_H = 48, INSET = 4, ROOM = 12, SIDE = 16;
    /** DampedDragAnimation(…, initialScale 1, pressedScale 78 / 56). */
    private static final float PRESSED_SCALE = 78f / 56f;
    /** Cells swell to this while pressed (pressScale). */
    private static final float CELL_PRESS = 1.18f;
    /** The bar widens by this while pressed, and leans this far toward the drag. */
    private static final float BAR_GROW_DP = 16, LEAN_DP = 4;
    /** The blob's lens at full press: refraction height and amount. */
    private static final float LENS_HEIGHT_DP = 10, LENS_AMOUNT_DP = 14;
    /** InnerShadow(radius = 8 dp x press, offset = radius, black 15 % x press). */
    private static final float INNER_SHADOW_DP = 8, INNER_SHADOW_ALPHA = 0.15f;
    /** The pill in the hidden copy and the bar's surface (ClearPDF 2.x dark theme, as recorded). */
    private static final int PILL = 0xFF404044, BAR = 0xFF242427;
    private static final int INK = Color.WHITE;

    private final float dp;
    private final String key;
    private final String[] ids;
    private final String[] names;
    private final TextView[] items;
    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint backdropPaint = new Paint();
    private final Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RuntimeShader lens = new RuntimeShader(ClearPdfGlass.LENS);
    private final RuntimeShader highlight = new RuntimeShader(ClearPdfGlass.HIGHLIGHT);
    private final Matrix highlightMatrix = new Matrix();
    private final RenderNode tinted = new RenderNode("TabsTinted");
    private final RenderNode blobNode = new RenderNode("TabsBlob");
    private final RectF r = new RectF();
    private final RectF blob = new RectF();
    private final Path blobPath = new Path();
    private final Path shadowPath = new Path();
    private final Path barPath = new Path();
    private final Lift lift = new Lift(this);
    private final int slop;
    private final float basePx;
    private float fitWidth = -1f;

    // DampedDragAnimation: value (in choices), press, scale and velocity springs.
    private final Spring value = new Spring();
    private final Spring press = new Spring();
    private final Spring scaleX = new Spring();
    private final Spring scaleY = new Spring();
    private final Spring velocity = new Spring();
    /** The panel's drag offset (px), sprung back to 0 on release. */
    private final Spring offset = new Spring();
    private float lastValue = Float.NaN;
    /** Release waits for the blob to be nearly there (2.5 % of the range) before shrinking. */
    private boolean releasePending;

    private int selected;
    private Prefs.Feel feel;
    private boolean reduceMotion;
    private boolean touching, dragging, onBlob;
    private float downX, lastX;
    private long last;
    private final Runnable tick = this::step;

    GlassTabBar(Context c, String key, String[] ids, String[] names, String selectedId) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        this.key = key;
        this.ids = ids;
        this.names = names;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        feel = Prefs.feel(c);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);

        // Invisible TextViews: one accessibility node and click target per choice.
        LinearLayout seg = new LinearLayout(c);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        items = new TextView[ids.length];
        for (int i = 0; i < ids.length; i++) {
            int index = i;
            TextView t = new TextView(c);
            t.setText(names[i]);
            t.setTextColor(Color.TRANSPARENT);
            t.setContentDescription(names[i]);
            t.setOnClickListener(v -> tap(index));
            items[i] = t;
            seg.addView(t, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        }
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, Math.round(BAR_H * dp));
        lp.setMargins(Math.round(SIDE * dp), Math.round(ROOM * dp), Math.round(SIDE * dp), Math.round(ROOM * dp));
        addView(seg, lp);

        basePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14, c.getResources().getDisplayMetrics());
        label.setTextSize(basePx);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextAlign(Paint.Align.CENTER);
        bar.setColor(BAR);
        pill.setColor(PILL);
        backdropPaint.setColor(Ui.CARD);
        innerShadow.setColor(Color.BLACK);
        highlight.setFloatUniform("uColor", 1f, 1f, 1f);
        highlightPaint.setShader(highlight);
        highlightPaint.setBlendMode(BlendMode.PLUS);
        lens.setFloatUniform("uDepthEffect", 0f);
        lens.setFloatUniform("uJelly", 1f, 1f, 0f, 0f);

        selected = Math.max(0, index(selectedId));
        value.snap(selected);
        scaleX.snap(1f);
        scaleY.snap(1f);
        markSelected();
    }

    @Override public View view() { return this; }

    @Override public void select(String id) {
        int i = index(id);
        // Re-syncing the same choice (the settings refresh every second) must not move anything.
        if (i < 0 || i == selected) return;
        selected = i;
        markSelected();
        if (touching) return;
        animateToValue(i);
    }

    private int index(String id) {
        for (int i = 0; i < ids.length; i++) if (ids[i].equals(id)) return i;
        return -1;
    }

    private void markSelected() {
        for (int k = 0; k < items.length; k++) items[k].setSelected(k == selected);
    }

    /** A choice was made here (tap, drag or accessibility click): store it and move the blob. */
    private void tap(int i) {
        if (i != selected) {
            selected = i;
            markSelected();
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            Prefs.get(getContext()).edit().putString(key, ids[i]).apply();
        }
        animateToValue(i);
    }

    // ---- geometry ----

    private float barLeft() { return SIDE * dp; }

    private float barRight() { return getWidth() - SIDE * dp; }

    private float barTop() { return ROOM * dp; }

    private float barBottom() { return (ROOM + BAR_H) * dp; }

    /** ClearPDF: tabWidth = (width - 8 dp) / count. */
    private float tabWidth() { return (barRight() - barLeft() - 2 * INSET * dp) / ids.length; }

    /** Panel lean: 4 dp x sign x EaseOut(|offset / width|). */
    private float panelOffset() {
        float w = Math.max(1f, barRight() - barLeft());
        float f = Math.max(-1f, Math.min(1f, offset.x / w));
        float a = Math.abs(f);
        float easeOut = 1f - (1f - a) * (1f - a) * (1f - a);
        return LEAN_DP * dp * Math.signum(f) * easeOut;
    }

    // ---- DampedDragAnimation ----

    private void press() {
        if (reduceMotion) return;
        press.target = 1f;
        float s = 1f + (PRESSED_SCALE - 1f) * Math.min(1.6f, feel.press());
        scaleX.target = s;
        scaleY.target = s;
        releasePending = false;
        lift.raise();
        start();
    }

    private void release() {
        releasePending = true;
        start();
    }

    private void animateToValue(int i) {
        if (reduceMotion || getWidth() == 0) {
            value.snap(i);
            invalidate();
            return;
        }
        press();
        value.target = i;
        velocity.target = 0f;
        release();
    }

    // ---- touch ----

    @Override public boolean onInterceptTouchEvent(MotionEvent e) { return isEnabled(); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || tabWidth() <= 0) return false;
        float x = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                touching = true;
                dragging = false;
                downX = lastX = x;
                feel = Prefs.feel(getContext());
                reduceMotion = Prefs.reduceMotion(getContext());
                // The blob is the drag handle: pressing it presses at once (onDragStart).
                float bx = barLeft() + INSET * dp + value.x * tabWidth() + panelOffset();
                onBlob = x >= bx && x <= bx + tabWidth();
                if (onBlob) press();
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!touching) return false;
                if (!dragging && Math.abs(x - downX) > slop) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    if (!onBlob) press();
                }
                if (dragging) {
                    float dx = x - lastX;
                    // onDrag: updateValue(target + dx / tabWidth), and the panel's offset follows the finger.
                    value.target = Math.max(0f, Math.min(ids.length - 1f, value.target + dx / tabWidth()));
                    offset.snap(offset.x + dx);
                    start();
                }
                lastX = x;
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                if (!touching) return false;
                touching = false;
                if (dragging) {
                    // onDragStopped: land on the nearest choice; the panel springs back.
                    offset.target = 0f;
                    tap(Math.round(value.target));
                } else {
                    int i = (int) Math.floor((x - barLeft() - INSET * dp) / tabWidth());
                    playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    tap(Math.max(0, Math.min(ids.length - 1, i)));
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                touching = false;
                offset.target = 0f;
                animateToValue(selected);
                return true;
            }
            default -> { return touching; }
        }
    }

    // ---- animation ----

    private void start() {
        if (last != 0) return; // already running
        last = SystemClock.uptimeMillis();
        postOnAnimation(tick);
    }

    private void step() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - last) / 1000f));
        last = now;
        // MotionSettings: Speed scales the stiffnesses (omega linearly), Bounce the damping below 1.
        float sp = feel.speed();
        float bounce = feel.bounce();
        float w1000 = (float) Math.sqrt(1000f) * sp, w250 = (float) Math.sqrt(250f) * sp, w300 = (float) Math.sqrt(300f) * sp;

        value.step(dt, w1000, 1f);
        // velocity (choices per second over the range), tracked and sprung (damping 0.5, stiffness 300)
        float range = Math.max(1f, ids.length - 1f);
        if (!Float.isNaN(lastValue)) velocity.target = (value.x - lastValue) / dt / range;
        lastValue = value.x;
        velocity.step(dt, w300, StrandsMotion.bounceZeta(0.5f, bounce));
        if (releasePending && Math.abs(value.x - value.target) < range * 0.025f) {
            releasePending = false;
            press.target = 0f;
            scaleX.target = 1f;
            scaleY.target = 1f;
        }
        press.step(dt, w1000, 1f);
        scaleX.step(dt, w250, StrandsMotion.bounceZeta(0.6f, bounce));
        scaleY.step(dt, w250, StrandsMotion.bounceZeta(0.7f, bounce));
        offset.step(dt, w300, 1f);
        invalidate();

        boolean settled = value.settled(0.001f) && press.settled(0.001f) && scaleX.settled(0.001f)
                && scaleY.settled(0.001f) && Math.abs(velocity.x) < 0.01f && offset.settled(0.5f);
        if (!settled || touching || releasePending) postOnAnimation(tick);
        else {
            last = 0;
            lastValue = Float.NaN;
            value.snap(value.target);
            press.snap(press.target);
            scaleX.snap(scaleX.target);
            scaleY.snap(scaleY.target);
            velocity.snap(0f);
            offset.snap(0f);
            invalidate();
            if (press.x <= 0.001f) lift.drop();
        }
    }

    // ---- drawing ----

    @Override
    protected void dispatchDraw(Canvas canvas) {
        int vw = getWidth(), vh = getHeight();
        float tw = tabWidth();
        if (vw == 0 || tw <= 0) return;
        float p = Math.max(0f, Math.min(1f, press.x));
        float lean = panelOffset();
        float top = barTop(), bottom = barBottom(), bh = bottom - top, cy = (top + bottom) / 2f;
        float inner = bh - 2 * INSET * dp;
        float cellScale = 1f + (CELL_PRESS - 1f) * p;

        // 1. The bar: widens while pressed, leans with the drag; the light under the blob.
        float barW = barRight() - barLeft();
        float grow = 1f + BAR_GROW_DP * dp / barW * p;
        r.set(barLeft(), top, barRight(), bottom);
        float bcx = r.centerX() + lean;
        r.set(bcx - barW * grow / 2f, cy - bh * grow / 2f, bcx + barW * grow / 2f, cy + bh * grow / 2f);
        canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, bar);
        float blobCx = barLeft() + INSET * dp + (value.x + 0.5f) * tw + lean;
        if (p > 0.01f) {
            barPath.rewind();
            barPath.addRoundRect(r, r.height() / 2f, r.height() / 2f, Path.Direction.CW);
            float lr = 1.5f * bh;
            light.setShader(new RadialGradient(blobCx, cy, lr, new int[]{0x26FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            light.setAlpha(Math.round(255 * p));
            int s = canvas.save();
            canvas.clipPath(barPath);
            canvas.drawCircle(blobCx, cy, lr, light);
            canvas.restoreToCount(s);
        }
        drawHighlight(canvas, r, 1f);

        // 2. The choices in white ink.
        drawCells(canvas, INK, lean, cellScale);

        // 3. The hidden copy: the pill surface over the inner row, the choices in the accent.
        tinted.setPosition(0, 0, vw, vh);
        RecordingCanvas tc = tinted.beginRecording();
        tc.drawRect(0, 0, vw, vh, backdropPaint); // the page behind (Kyant's combined backdrop)
        r.set(barLeft() + INSET * dp + lean, cy - inner / 2f, barRight() - INSET * dp + lean, cy + inner / 2f);
        tc.drawRoundRect(r, inner / 2f, inner / 2f, pill);
        drawCells(tc, Ui.ACCENT, lean, cellScale);
        tinted.endRecording();

        // 4. The blob: one choice wide, scaled by the press and squashed by its velocity.
        float v = reduceMotion ? 0f : velocity.x / 10f * feel.stretch();
        float sx = scaleX.x / (1f - Math.max(-0.2f, Math.min(0.2f, v * 0.75f)));
        float sy = scaleY.x * (1f - Math.max(-0.2f, Math.min(0.2f, v * 0.25f)));
        float hw = tw / 2f * sx, hh = inner / 2f * sy;
        blob.set(blobCx - hw, cy - hh, blobCx + hw, cy + hh);
        float rad = Math.min(hw, hh);
        blobPath.rewind();
        blobPath.addRoundRect(blob, rad, rad, Path.Direction.CW);

        lens.setFloatUniform("uSize", blob.width(), blob.height());
        lens.setFloatUniform("uOffset", -blob.left, -blob.top);
        lens.setFloatUniform("uRefractionHeight", Math.min(rad, LENS_HEIGHT_DP * dp * p));
        lens.setFloatUniform("uRefractionAmount", LENS_AMOUNT_DP * dp * p * feel.lens());
        lens.setFloatUniform("uChromatic", feel.chroma());
        blobNode.setPosition(0, 0, vw, vh);
        blobNode.setRenderEffect(p > 0.001f ? RenderEffect.createRuntimeShaderEffect(lens, "content") : null);
        RecordingCanvas bc = blobNode.beginRecording();
        bc.drawRenderNode(tinted);
        blobNode.endRecording();

        int save = canvas.save();
        canvas.clipPath(blobPath);
        canvas.drawRenderNode(blobNode);
        // The lens's own glint while held: white 4 %.
        surface.setColor(Color.argb(Math.round(255 * 0.04f * p), 255, 255, 255));
        canvas.drawRect(blob, surface);
        // InnerShadow: the outline blurred by 8 dp, shifted 8 dp down, painted inside the blob (darkens its top).
        if (p > 0.01f) {
            float sr = INNER_SHADOW_DP * dp * p;
            shadowPath.rewind();
            shadowPath.addRect(blob.left - 4 * sr - 1, blob.top - 4 * sr - 1, blob.right + 4 * sr + 1, blob.bottom + 4 * sr + 1, Path.Direction.CW);
            r.set(blob);
            r.offset(0f, sr);
            shadowPath.addRoundRect(r, rad, rad, Path.Direction.CCW);
            innerShadow.setAlpha(Math.round(255 * INNER_SHADOW_ALPHA * p));
            innerShadow.setMaskFilter(new BlurMaskFilter(Math.max(0.5f, sr), BlurMaskFilter.Blur.NORMAL));
            canvas.drawPath(shadowPath, innerShadow);
        }
        canvas.restoreToCount(save);
        drawHighlight(canvas, blob, p);
    }

    /** Kyant's Highlight.Default (white 50 %, 45°, 0.5 dp) round {@code rect}, at {@code alpha} x Highlight. */
    private void drawHighlight(Canvas canvas, RectF rect, float alpha) {
        float a = Math.min(1f, ClearPdfGlass.HIGHLIGHT_ALPHA * alpha * feel.highlight());
        if (a <= 0.002f) return;
        highlight.setFloatUniform("uSize", rect.width(), rect.height());
        highlight.setFloatUniform("uAngle", (float) Math.toRadians(ClearPdfGlass.HIGHLIGHT_ANGLE_DEG));
        highlight.setFloatUniform("uWidth", Math.max(1f, ClearPdfGlass.HIGHLIGHT_WIDTH_DP * dp));
        highlight.setFloatUniform("uAlpha", a);
        highlightMatrix.setTranslate(rect.left, rect.top);
        highlight.setLocalMatrix(highlightMatrix);
        float rad = Math.min(rect.width(), rect.height()) / 2f;
        canvas.drawRoundRect(rect, rad, rad, highlightPaint);
    }

    /** The labels at 14 sp, or smaller (down to 11 sp) so the longest fits its cell; recomputed only when the cell width changes. */
    private void fitLabels(float tw) {
        if (tw == fitWidth) return;
        fitWidth = tw;
        label.setTextSize(basePx);
        float widest = 1f;
        for (String n : names) widest = Math.max(widest, label.measureText(n));
        float avail = tw - 12 * dp;
        if (widest > avail * 0.96f) label.setTextSize(Math.max(basePx * 11f / 14f, basePx * avail * 0.96f / widest));
    }

    /** The choices' labels, each centred in its cell and swollen by {@code scale}. */
    private void drawCells(Canvas canvas, int color, float lean, float scale) {
        float tw = tabWidth(), cy = (barTop() + barBottom()) / 2f;
        fitLabels(tw);
        label.setColor(color);
        float baseline = -(label.ascent() + label.descent()) / 2f;
        for (int i = 0; i < names.length; i++) {
            float cx = barLeft() + INSET * dp + (i + 0.5f) * tw + lean;
            CharSequence text = TextUtils.ellipsize(names[i], label, tw - 12 * dp, TextUtils.TruncateAt.END);
            int s = canvas.save();
            canvas.scale(scale, scale, cx, cy);
            canvas.drawText(text, 0, text.length(), cx, cy + baseline, label);
            canvas.restoreToCount(s);
        }
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        super.onMeasure(wSpec, MeasureSpec.makeMeasureSpec(Math.round((BAR_H + 2 * ROOM) * dp), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        last = 0;
        touching = false;
        releasePending = false;
        press.snap(0f);
        scaleX.snap(1f);
        scaleY.snap(1f);
        value.snap(selected);
        offset.snap(0f);
        lift.drop();
        super.onDetachedFromWindow();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setCollectionInfo(AccessibilityNodeInfo.CollectionInfo.obtain(
                1, ids.length, false, AccessibilityNodeInfo.CollectionInfo.SELECTION_MODE_SINGLE));
    }
}
