package com.mirecek.siriisland;

import android.animation.TimeInterpolator;
import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.os.Build;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * Settings pages stacked inside one screen, with iOS-style push / pop slides and back handling.
 * The page on top casts a soft shadow onto the one below, which sits dimmed and shifted left
 * (parallax). On Android 14+ the back gesture is interactive (predictive back): the top page follows
 * the swipe, shrinks a little into a rounded card that leans with the finger's height, and the page
 * below brightens as it slides in. Letting go finishes the pop from there, at the swipe's pace;
 * cancelling springs the card back. Reduce Motion turns the slides into short fades.
 */
final class SettingsNav {
    interface Page {
        String title();

        View view();

        default void refresh() {}
    }

    interface Listener {
        void onDepthChanged(Page top, int depth);
    }

    private static final long DURATION_MS = 350;
    /** Shortest finish after a swipe that was let go near its end. */
    private static final long MIN_FINISH_MS = 160;
    /** The page below: shifted left by this fraction of the width and dimmed by DIM. */
    private static final float PARALLAX = 0.3f;
    private static final float DIM = 0.35f;
    /** Predictive back: the card shrinks to this scale and rounds its corners to CORNER_DP. */
    private static final float CARD_SCALE = 0.92f;
    private static final float CORNER_DP = 28f;
    private final TimeInterpolator ease = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
    /** Finishing a let-go swipe: no ease-in, it is already moving. */
    private final TimeInterpolator decelerate = new PathInterpolator(0.2f, 0.9f, 0.3f, 1f);
    private final Activity activity;
    private final FrameLayout container;
    private final Listener listener;
    private final ArrayDeque<Page> stack = new ArrayDeque<>();
    private final OnBackInvokedCallback back = Build.VERSION.SDK_INT >= 34 ? animatedBack() : this::pop;
    /** A back swipe is in progress: the two pages follow it. */
    private boolean gesture;
    private View gestureIn, gestureOut;
    private float gestureStartY;
    /** Black veil between the two pages: the page below dims as the top one covers it. */
    private final View dim;
    private final float dp;
    /** Corner radius of the top page while it is a card (predictive back), px. */
    private float corner;
    private boolean backRegistered;

    SettingsNav(Activity activity, FrameLayout container, Listener listener) {
        this.activity = activity;
        this.container = container;
        this.listener = listener;
        dp = activity.getResources().getDisplayMetrics().density;
        dim = new View(activity);
        dim.setBackgroundColor(0xFF000000);
        dim.setAlpha(0f);
        dim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private boolean reduceMotion() { return Prefs.reduceMotion(activity); }

    /** Puts the veil just under {@code top} and fades it to {@code alpha}. */
    private void veil(View top) {
        detached(dim);
        container.addView(dim, container.indexOfChild(top), new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    /** Shadow on the top page's leading edge (elevation) and optional rounded card corners. */
    private void raise(View v, boolean on) {
        v.setTranslationZ(on ? 16 * dp : 0f);
        if (!on) {
            setCorner(v, 0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setTranslationY(0f);
        }
    }

    private void setCorner(View v, float r) {
        corner = r;
        if (r <= 0f) {
            v.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            v.setClipToOutline(false);
            return;
        }
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner);
            }
        });
        v.setClipToOutline(true);
        v.invalidateOutline();
    }

    /** The page below is blurred up to this radius while covered (with the veil's darkening). */
    private static final float BLUR_DP = 12f;
    private android.animation.ValueAnimator shadeAnim;

    /**
     * How covered {@code below} is, 0..1: the veil darkens it and it blurs, both in step. 0 clears
     * the blur (no RenderEffect left on an idle page).
     */
    private void shade(View below, float k) {
        dim.setAlpha(DIM * k);
        float r = BLUR_DP * dp * k;
        below.setRenderEffect(r < 0.5f ? null
                : android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP));
    }

    /** Animates {@link #shade} from {@code from} to {@code to}; {@code end} may be null. */
    private void animateShade(View below, float from, float to, long ms, TimeInterpolator curve, Runnable end) {
        if (shadeAnim != null) shadeAnim.cancel();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(from, to);
        a.setDuration(ms);
        a.setInterpolator(curve);
        a.addUpdateListener(v -> shade(below, (float) v.getAnimatedValue()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator x) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (cancelled) return;
                shade(below, to);
                if (end != null) end.run();
            }
        });
        shadeAnim = a;
        a.start();
    }

    private void stopShade() {
        if (shadeAnim != null) shadeAnim.cancel();
        shadeAnim = null;
    }

    Page top() { return stack.peek(); }

    int depth() { return stack.size() - 1; }

    void setRoot(Page root) {
        stack.clear();
        container.removeAllViews();
        stack.push(root);
        container.addView(detached(root.view()), new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        changed();
    }

    void push(Page page) {
        if (stack.contains(page)) return;
        View out = stack.peek().view();
        stack.push(page);
        View in = detached(page.view());
        container.addView(in, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        float w = container.getWidth();
        in.setAlpha(1f);
        in.setVisibility(View.VISIBLE);
        if (reduceMotion()) {
            in.setTranslationX(0f);
            in.setAlpha(0f);
            in.animate().alpha(1f).setDuration(150).withEndAction(() -> out.setVisibility(View.INVISIBLE)).start();
        } else {
            veil(in);
            raise(in, true);
            in.setTranslationX(w);
            in.animate().translationX(0f).setDuration(DURATION_MS).setInterpolator(ease)
                    .withEndAction(() -> raise(in, false)).start();
            animateShade(out, 0f, 1f, DURATION_MS, ease, () -> {
                // Hidden under the new page: no blur left running, no veil.
                shade(out, 0f);
                detached(dim);
            });
            out.animate().translationX(-PARALLAX * w).setDuration(DURATION_MS).setInterpolator(ease)
                    .withEndAction(() -> out.setVisibility(View.INVISIBLE)).start();
        }
        page.refresh();
        changed();
    }

    boolean pop() {
        if (stack.size() <= 1) return false;
        Page leaving = stack.pop();
        Page showing = stack.peek();
        View out = leaving.view();
        View in = showing.view();
        float w = container.getWidth();
        Runnable done = () -> {
            container.removeView(out);
            raise(out, false);
            out.setTranslationX(0f);
            out.setAlpha(1f);
            shade(in, 0f);
            detached(dim);
        };
        if (reduceMotion()) {
            gesture = false;
            stopShade();
            in.animate().cancel();
            in.setVisibility(View.VISIBLE);
            in.setTranslationX(0f);
            in.setAlpha(1f);
            out.animate().alpha(0f).setDuration(150).withEndAction(done).start();
        } else {
            long ms = DURATION_MS;
            TimeInterpolator curve = ease;
            if (gesture) {
                // A swipe continues from where it is, at its pace: less left, less time, no ease-in.
                float left = 1f - Math.min(1f, out.getTranslationX() / Math.max(1f, w));
                ms = Math.max(MIN_FINISH_MS, Math.round(DURATION_MS * left));
                curve = decelerate;
            } else {
                // A tap on back: start from the resting positions.
                in.animate().cancel();
                in.setVisibility(View.VISIBLE);
                in.setTranslationX(-PARALLAX * w);
                in.setAlpha(1f);
                veil(out);
                shade(in, 1f);
                raise(out, true);
            }
            in.animate().translationX(0f).alpha(1f).setDuration(ms).setInterpolator(curve).start();
            animateShade(in, DIM > 0f ? dim.getAlpha() / DIM : 0f, 0f, ms, curve, null);
            out.animate().setUpdateListener(null);
            out.animate().translationX(w).translationY(0f).setDuration(ms).setInterpolator(curve)
                    .withEndAction(done).start();
        }
        gesture = false;
        showing.refresh();
        changed();
        return true;
    }

    private static View detached(View v) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        return v;
    }

    private void changed() {
        boolean want = stack.size() > 1;
        if (want != backRegistered) {
            OnBackInvokedDispatcher d = activity.getOnBackInvokedDispatcher();
            if (want) d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back);
            else d.unregisterOnBackInvokedCallback(back);
            backRegistered = want;
        }
        listener.onDepthChanged(stack.peek(), stack.size() - 1);
    }

    @android.annotation.TargetApi(34)
    private OnBackInvokedCallback animatedBack() {
        return new OnBackAnimationCallback() {
            @Override public void onBackStarted(BackEvent e) { gestureStart(e.getTouchY()); }

            @Override public void onBackProgressed(BackEvent e) { gestureProgress(e.getProgress(), e.getTouchY()); }

            @Override public void onBackInvoked() { pop(); }

            @Override public void onBackCancelled() { gestureCancel(); }
        };
    }

    private void gestureStart(float touchY) {
        if (stack.size() <= 1 || reduceMotion()) return;
        Iterator<Page> it = stack.iterator();
        gestureOut = it.next().view();
        gestureIn = it.next().view();
        gestureOut.animate().cancel();
        gestureOut.animate().setUpdateListener(null);
        gestureIn.animate().cancel();
        stopShade();
        gestureIn.setVisibility(View.VISIBLE);
        gestureIn.setTranslationX(-PARALLAX * container.getWidth());
        gestureIn.setAlpha(1f);
        veil(gestureOut);
        shade(gestureIn, 1f);
        raise(gestureOut, true);
        gestureOut.setPivotX(gestureOut.getWidth() * 0.5f);
        gestureOut.setPivotY(gestureOut.getHeight() * 0.5f);
        gestureStartY = touchY;
        gesture = true;
    }

    /**
     * {@code p} 0..1: how far the swipe has gone (already eased by the system). The card shrinks
     * and rounds over the first third of the swipe, then slides; it leans slightly with the finger.
     */
    private void gestureProgress(float p, float touchY) {
        if (!gesture) return;
        float w = container.getWidth(), h = container.getHeight();
        float card = Math.min(1f, p * 3f);
        float s = 1f - (1f - CARD_SCALE) * card;
        gestureOut.setScaleX(s);
        gestureOut.setScaleY(s);
        setCorner(gestureOut, CORNER_DP * dp * card);
        gestureOut.setTranslationX(p * w * 0.9f);
        float lean = Math.max(-1f, Math.min(1f, (touchY - gestureStartY) / Math.max(1f, h * 0.5f)));
        gestureOut.setTranslationY(lean * 0.04f * h * card);
        gestureIn.setTranslationX(-PARALLAX * w * (1f - p));
        shade(gestureIn, 1f - p);
    }

    private void gestureCancel() {
        if (!gesture) return;
        gesture = false;
        View in = gestureIn, out = gestureOut;
        float from = corner;
        out.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(DURATION_MS).setInterpolator(ease)
                .setUpdateListener(a -> setCorner(out, from * (1f - a.getAnimatedFraction())))
                .withEndAction(() -> {
                    out.animate().setUpdateListener(null);
                    raise(out, false);
                }).start();
        animateShade(in, DIM > 0f ? dim.getAlpha() / DIM : 1f, 1f, DURATION_MS, ease, () -> {
            shade(in, 0f);
            detached(dim);
        });
        in.animate().translationX(-PARALLAX * container.getWidth()).setDuration(DURATION_MS)
                .setInterpolator(ease).withEndAction(() -> in.setVisibility(View.INVISIBLE)).start();
    }
}
