package com.mirecek.siriisland;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

/**
 * A new version, what it changes, and Update now, as a glass sheet in the app's own window (after the
 * update sheet of Lelonio's Square music player): the page dims, the sheet slides up from the bottom
 * frosted over the page behind it, with a drag handle, the version and download size, the release notes
 * (scrolling past 240 dp), and Later / Update now as two capsules of equal width. While it downloads they
 * give way to a progress bar. Dragged down past a quarter of its height, or flung, it goes.
 */
final class UpdateSheet extends FrameLayout {
    private static final int SHEET_MS = 350;
    private static final PathInterpolator EASE_OUT = new PathInterpolator(0.215f, 0.61f, 0.355f, 1f);
    private static final PathInterpolator EASE_IN = new PathInterpolator(0.55f, 0.055f, 0.675f, 0.19f);
    private static final int INK_DIM = 0x99FFFFFF;
    private static final long RECHECK_MS = 12 * 60 * 60 * 1000L;

    private static UpdateSheet open;
    private static boolean checking;

    private final MainActivity a;
    private final Ui ui;
    private final UpdateFeed.Release release;
    private final View barrier;
    private final FrameLayout sheet;
    private final ImageView frost;
    /** Where the sheet was when the frost was last lined up with the page behind. */
    private final int[] frostAt = {Integer.MIN_VALUE, 0};
    private final android.graphics.Matrix frostMatrix = new android.graphics.Matrix();
    private final FrameLayout actions;
    private final LinearLayout buttons;
    private final LinearLayout progress;
    private final Bar bar;
    private final TextView percent;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final OnBackInvokedCallback back = this::dismiss;
    private final int[] loc = new int[2];
    private boolean downloading;
    private boolean closing;

    // ---- checking ----

    /**
     * Opening the app: looks for a new version at most every 12 hours (not when updates are off), and
     * straight away while an update the system wanted confirmed is still waiting.
     */
    static void checkOnOpen(MainActivity a) {
        if (Prefs.UPDATE_OFF.equals(Prefs.updateMode(a))) return;
        String waiting = Prefs.get(a).getString(Prefs.UPDATE_INSTALLING, null);
        long last = Prefs.get(a).getLong(Prefs.UPDATE_LAST_CHECK, 0);
        boolean due = System.currentTimeMillis() - last >= RECHECK_MS;
        if (due || (waiting != null && UpdateFeed.isNewer(waiting, Updater.installedVersion(a)))) check(a, false);
    }

    /** Looks for a new version and shows the sheet for it; {@code manual} also says when there is none. */
    static void check(MainActivity a, boolean manual) {
        if (checking || open != null) return;
        checking = true;
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            UpdateFeed.Release r = null;
            String error = null;
            try {
                r = Updater.fetch();
                Prefs.get(a).edit().putLong(Prefs.UPDATE_LAST_CHECK, System.currentTimeMillis()).apply();
            } catch (IOException e) {
                error = e.getMessage();
                if (manual) ErrorLog.note(a, "update.check", e);
            }
            UpdateFeed.Release found = r;
            String why = error;
            main.post(() -> {
                checking = false;
                if (a.isFinishing() || a.isDestroyed()) return;
                if (Updater.offers(a, found)) show(a, found);
                else if (manual && why != null) Toast.makeText(a, "Could not check for updates: " + why, Toast.LENGTH_LONG).show();
                else if (manual) Toast.makeText(a, "Voice Island " + Updater.installedVersion(a) + " is the newest version", Toast.LENGTH_SHORT).show();
            });
        }, "update-check").start();
    }

    /** Captures the page for the frosted glass, then slides the sheet up over it. */
    static void show(MainActivity a, UpdateFeed.Release r) {
        if (open != null) return;
        ViewGroup content = a.findViewById(android.R.id.content);
        View decor = a.getWindow().getDecorView();
        Bitmap page = Bitmap.createBitmap(Math.max(1, decor.getWidth()), Math.max(1, decor.getHeight()), Bitmap.Config.ARGB_8888);
        open = new UpdateSheet(a, r);
        PixelCopy.request(a.getWindow(), page, result -> {
            if (a.isFinishing() || a.isDestroyed() || open == null) return;
            if (result == PixelCopy.SUCCESS) open.frost.setImageBitmap(page);
            content.addView(open, new LayoutParams(Ui.MATCH, Ui.MATCH));
            open.enter();
            // So later updates can say they are ready or done.
            a.askNotificationsOnce();
        }, new Handler(Looper.getMainLooper()));
    }

    // ---- the sheet ----

    private UpdateSheet(MainActivity a, UpdateFeed.Release r) {
        super(a);
        this.a = a;
        this.ui = a.ui();
        this.release = r;

        barrier = new View(a);
        barrier.setBackgroundColor(0x8A000000); // 54 % black
        barrier.setOnClickListener(v -> dismiss());
        addView(barrier, new LayoutParams(Ui.MATCH, Ui.MATCH));

        sheet = new FrameLayout(a);
        float radius = ui.px(32);
        sheet.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        sheet.setClipToOutline(true);
        // The page behind, frosted, held still on screen while the sheet moves over it.
        // Sized by the sheet, never by the full-screen picture it shows.
        frost = new ImageView(a) {
            @Override protected void onMeasure(int w, int h) {
                setMeasuredDimension(MeasureSpec.getMode(w) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(w) : 0,
                        MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(h) : 0);
            }
        };
        frost.setScaleType(ImageView.ScaleType.MATRIX);
        frost.setRenderEffect(RenderEffect.createBlurEffect(ui.px(30), ui.px(30), Shader.TileMode.CLAMP));
        sheet.addView(frost, new LayoutParams(Ui.MATCH, Ui.MATCH));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(ui.px(20), 0, ui.px(20), ui.px(24));
        // The glass tint and rim over the frost; the column has the sheet's size (a plain view would fill the screen).
        col.setBackground(ui.glass(32, 0x991C1C1E, 0.35f));
        View handle = new View(a);
        GradientDrawable hd = new GradientDrawable();
        hd.setColor(0x59FFFFFF);
        hd.setCornerRadius(ui.px(2));
        handle.setBackground(hd);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ui.px(36), ui.px(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.topMargin = ui.px(8);
        hlp.bottomMargin = ui.px(8);
        col.addView(handle, hlp);

        TextView title = ui.text("Voice Island " + r.version, 17, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        col.addView(title, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        if (r.apkSize > 0) {
            TextView size = ui.text(String.format(Locale.ROOT, "%.1f MB", r.apkSize / 1048576.0), 13, INK_DIM, false);
            size.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
            slp.topMargin = ui.px(4);
            col.addView(size, slp);
        }
        CharSequence notes = notes(r.notes);
        if (notes.length() > 0) {
            ScrollView scroll = new ScrollView(a) {
                @Override protected void onMeasure(int w, int h) {
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(ui.px(240), MeasureSpec.AT_MOST));
                }
            };
            scroll.setVerticalScrollBarEnabled(false);
            TextView body = ui.text("", 15, INK_DIM, false);
            body.setText(notes);
            body.setLineSpacing(0, 1.2f);
            scroll.addView(body);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
            nlp.topMargin = ui.px(14);
            col.addView(scroll, nlp);
        }

        actions = new FrameLayout(a);
        buttons = new LinearLayout(a);
        TextView later = ui.button("Later", 0xFF3A3A3C, this::dismiss);
        TextView now = ui.button("Update now", Ui.ACCENT, this::download);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, Ui.WRAP, 1f);
        buttons.addView(later, blp);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(0, Ui.WRAP, 1f);
        blp2.leftMargin = ui.px(12);
        buttons.addView(now, blp2);
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
        alp.topMargin = ui.px(20);
        actions.addView(buttons, alp);
        progress = new LinearLayout(a);
        progress.setOrientation(LinearLayout.VERTICAL);
        progress.setGravity(Gravity.CENTER_HORIZONTAL);
        bar = new Bar(a);
        progress.addView(bar, new LinearLayout.LayoutParams(Ui.MATCH, ui.px(4)));
        percent = ui.text("", 13, INK_DIM, false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        plp.topMargin = ui.px(10);
        progress.addView(percent, plp);
        progress.setVisibility(GONE);
        FrameLayout.LayoutParams pglp = new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
        pglp.topMargin = ui.px(24);
        actions.addView(progress, pglp);
        col.addView(actions, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        sheet.addView(col, new LayoutParams(Ui.MATCH, Ui.WRAP));

        LayoutParams lp = new LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM);
        lp.setMargins(ui.px(8), ui.px(8), ui.px(8), ui.px(8));
        addView(sheet, lp);
        sheet.setOnTouchListener(new Drag());
        // Swallows taps on the sheet so they do not reach the barrier.
        sheet.setClickable(true);
        getViewTreeObserver().addOnPreDrawListener(() -> {
            sheet.getLocationInWindow(loc);
            if (loc[0] != frostAt[0] || loc[1] != frostAt[1]) {
                frostAt[0] = loc[0];
                frostAt[1] = loc[1];
                frostMatrix.setTranslate(-loc[0], -loc[1]);
                frost.setImageMatrix(frostMatrix);
            }
            return true;
        });
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets in) {
        int bottom = in.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.ime()).bottom;
        LayoutParams lp = (LayoutParams) sheet.getLayoutParams();
        lp.bottomMargin = ui.px(8) + bottom;
        sheet.setLayoutParams(lp);
        return in;
    }

    private void enter() {
        a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, back);
        barrier.setAlpha(0f);
        barrier.animate().alpha(1f).setDuration(SHEET_MS).setInterpolator(EASE_OUT).start();
        sheet.setTranslationY(getResources().getDisplayMetrics().heightPixels);
        sheet.post(() -> {
            sheet.setTranslationY(sheet.getHeight() + ui.px(16));
            sheet.animate().translationY(0f).setDuration(SHEET_MS).setInterpolator(EASE_OUT).start();
        });
    }

    /** Later, the barrier, Back or a drag down; not while it downloads, as there would be nothing to come back to. */
    void dismiss() {
        if (downloading || closing) return;
        closing = true;
        a.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(back);
        barrier.animate().alpha(0f).setDuration(SHEET_MS).setInterpolator(EASE_IN).start();
        sheet.animate().translationY(sheet.getHeight() + ui.px(16)).setDuration(SHEET_MS).setInterpolator(EASE_IN)
                .withEndAction(() -> {
                    ((ViewGroup) getParent()).removeView(this);
                    if (open == this) open = null;
                }).start();
    }

    /** Update now: download, check, install; the system takes over from there. */
    private void download() {
        if (downloading) return;
        downloading = true;
        buttons.setVisibility(INVISIBLE);
        progress.setVisibility(VISIBLE);
        percent.setText("Downloading\u2026");
        Context app = a.getApplicationContext();
        new Thread(() -> {
            try {
                File apk = Updater.download(app, release, (done, total) -> {
                    if (total <= 0) return;
                    float f = done / (float) total;
                    main.post(() -> {
                        bar.set(f);
                        percent.setText((int) (f * 100) + " %");
                    });
                });
                Updater.verify(app, apk);
                main.post(() -> percent.setText("Installing\u2026"));
                Updater.install(app, apk, release.version);
                // The system installer, or a replaced app, takes it from here.
                main.postDelayed(() -> { downloading = false; dismiss(); }, 600);
            } catch (IOException e) {
                ErrorLog.note(app, "update.download", e);
                main.post(() -> {
                    downloading = false;
                    progress.setVisibility(GONE);
                    buttons.setVisibility(VISIBLE);
                    bar.set(0f);
                    Toast.makeText(a, "Update failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }, "update-download").start();
    }

    /** The notes as prose: headings and **bold** in full white, bullets as dots, the rest dimmed. */
    private static CharSequence notes(String markdown) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        for (UpdateFeed.NoteLine l : UpdateFeed.notes(markdown)) {
            if (s.length() > 0) s.append('\n');
            if (l.bullet) s.append("\u2022  ");
            int start = s.length();
            s.append(l.text);
            if (l.heading) emphasise(s, start, s.length());
            for (int i = 0; i + 1 < l.bold.length; i += 2) emphasise(s, start + l.bold[i], start + l.bold[i + 1]);
        }
        return s;
    }

    private static void emphasise(SpannableStringBuilder s, int from, int to) {
        s.setSpan(new ForegroundColorSpan(Color.WHITE), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new StyleSpan(Typeface.BOLD), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Drag down to dismiss; a finger on the sheet swells it a little. */
    private final class Drag implements OnTouchListener {
        private float downY;
        private VelocityTracker vt;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> {
                    downY = e.getRawY();
                    vt = VelocityTracker.obtain();
                    vt.addMovement(e);
                    sheet.animate().scaleX(1.01f).scaleY(1.01f).setDuration(100).start();
                }
                case MotionEvent.ACTION_MOVE -> {
                    if (vt != null) vt.addMovement(e);
                    if (!downloading) sheet.setTranslationY(Math.max(0f, e.getRawY() - downY));
                }
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    float vy = 0;
                    if (vt != null) {
                        vt.addMovement(e);
                        vt.computeCurrentVelocity(1000);
                        vy = vt.getYVelocity();
                        vt.recycle();
                        vt = null;
                    }
                    sheet.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    if (!downloading && (sheet.getTranslationY() > sheet.getHeight() * 0.25f || vy > 500f)) {
                        dismiss();
                    } else {
                        ValueAnimator back = ValueAnimator.ofFloat(sheet.getTranslationY(), 0f).setDuration(250);
                        back.setInterpolator(EASE_OUT);
                        back.addUpdateListener(an -> sheet.setTranslationY((float) an.getAnimatedValue()));
                        back.start();
                    }
                }
                default -> { }
            }
            return false; // the buttons and the notes keep their own touches
        }
    }

    /** The download's progress: an accent line over a faint track, round at the ends. */
    private static final class Bar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float f;

        Bar(Context c) {
            super(c);
            track.setColor(0x2EFFFFFF);
            fill.setColor(Ui.ACCENT);
        }

        void set(float f) {
            this.f = f;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float h = getHeight();
            c.drawRoundRect(0, 0, getWidth(), h, h / 2, h / 2, track);
            if (f > 0) c.drawRoundRect(0, 0, Math.max(h, getWidth() * f), h, h / 2, h / 2, fill);
        }
    }
}
