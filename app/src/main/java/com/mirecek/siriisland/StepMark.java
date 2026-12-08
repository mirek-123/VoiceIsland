package com.mirecek.siriisland;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * The round marker of a setup step: its number while it is open, a large check mark that draws
 * itself in green when it is done, a dash when it was skipped. Reduce Motion skips the drawing-in.
 */
final class StepMark extends View {
    static final int OPEN = 0, DONE = 1, SKIPPED = 2;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path check = new Path();
    private final Path part = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final String number;
    private final float stroke;
    private int state = OPEN;
    /** 0..1: how far the done state has been drawn in. */
    private float pop = 1f;
    private ValueAnimator anim;

    StepMark(Context c, int number) {
        super(c);
        this.number = Integer.toString(number);
        stroke = 2.5f * c.getResources().getDisplayMetrics().density;
        setState(OPEN);
    }

    void setState(int s) {
        if (s == state && getContentDescription() != null) return;
        boolean toDone = s == DONE && state != DONE;
        state = s;
        setContentDescription(number + (s == DONE ? ", done" : s == SKIPPED ? ", skipped" : ", not done yet"));
        if (anim != null) anim.cancel();
        if (toDone && isShown() && !Prefs.reduceMotion(getContext())) {
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(420);
            anim.setInterpolator(new OvershootInterpolator(2.2f));
            anim.addUpdateListener(a -> {
                pop = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        } else {
            pop = 1f;
        }
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float r = Math.min(w, h) / 2f - stroke;
        float cx = w / 2f, cy = h / 2f;
        if (state == DONE) {
            float s = 0.55f + 0.45f * Math.min(1f, pop);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.SUCCESS);
            canvas.drawCircle(cx, cy, (r + stroke) * s, paint);
            check.rewind();
            check.moveTo(cx - r * 0.42f, cy + r * 0.02f);
            check.lineTo(cx - r * 0.12f, cy + r * 0.32f);
            check.lineTo(cx + r * 0.46f, cy - r * 0.30f);
            measure.setPath(check, false);
            part.rewind();
            measure.getSegment(0f, measure.getLength() * Math.max(0f, Math.min(1f, pop * 1.15f)), part, true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(stroke * 1.4f);
            paint.setColor(Color.WHITE);
            canvas.drawPath(part, paint);
            return;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setColor(Ui.SEPARATOR);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.SECONDARY);
        if (state == SKIPPED) {
            canvas.drawRoundRect(cx - r * 0.35f, cy - stroke / 2f, cx + r * 0.35f, cy + stroke / 2f, stroke, stroke, paint);
            return;
        }
        paint.setTextSize(r * 1.0f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(number, cx, cy - (paint.ascent() + paint.descent()) / 2f, paint);
    }
}
