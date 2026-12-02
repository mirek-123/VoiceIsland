package com.mirecek.siriisland;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;
import android.widget.RemoteViews;

/**
 * Home-screen widgets: Theme (2×2), Floating orb (2×2) and Switch (2×1). Widgets cannot run
 * animation code or blur, so the art is drawn here as still pictures in the current theme and wave
 * style, and the layouts animate them with ViewFlippers:
 * <ul>
 *   <li>Idle: {@link #FRAMES} frames (wave drifting and breathing, glow pulsing, the orb's nebula
 *   circling) cross-fade in a loop.</li>
 *   <li>Theme change: every animated part has two slots. The new theme is drawn into the hidden
 *   slot and the flipper switches to it, so the old theme pops out and the new one pops in.</li>
 * </ul>
 * Drawing is slow (software blur), so it runs on a background thread.
 */
final class IslandWidgets {
    private IslandWidgets() {}

    /** Idle frames per loop (see widget_idle_in/out: 800 ms each, a 4.8 s loop). */
    static final int FRAMES = 6;

    /** Glow colours when a theme is spectral (Rainbow): the prism's anchors. */
    private static final int[] SPECTRAL_GLOW = {0xFF5EA8, 0x6AD5FF, 0xFF9F43, 0x7B7BFF};

    /** Slot (0/1) showing the current theme, and the theme drawn in it. */
    private static final String KEY_SLOT = "widget_slot";
    private static final String KEY_SLOT_THEME = "widget_slot_theme";

    private static final java.util.concurrent.ExecutorService RENDER =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> new Thread(r, "IslandWidgets"));

    private static final int[][] ORB = {
            {R.id.widget_orb_0_0, R.id.widget_orb_0_1, R.id.widget_orb_0_2, R.id.widget_orb_0_3, R.id.widget_orb_0_4, R.id.widget_orb_0_5},
            {R.id.widget_orb_1_0, R.id.widget_orb_1_1, R.id.widget_orb_1_2, R.id.widget_orb_1_3, R.id.widget_orb_1_4, R.id.widget_orb_1_5}};
    private static final int[][] ISLAND = {
            {R.id.widget_island_0_0, R.id.widget_island_0_1, R.id.widget_island_0_2, R.id.widget_island_0_3, R.id.widget_island_0_4, R.id.widget_island_0_5},
            {R.id.widget_island_1_0, R.id.widget_island_1_1, R.id.widget_island_1_2, R.id.widget_island_1_3, R.id.widget_island_1_4, R.id.widget_island_1_5}};
    private static final int[][] SWITCH_ICON = {
            {R.id.widget_switch_icon_0_0, R.id.widget_switch_icon_0_1, R.id.widget_switch_icon_0_2, R.id.widget_switch_icon_0_3, R.id.widget_switch_icon_0_4, R.id.widget_switch_icon_0_5},
            {R.id.widget_switch_icon_1_0, R.id.widget_switch_icon_1_1, R.id.widget_switch_icon_1_2, R.id.widget_switch_icon_1_3, R.id.widget_switch_icon_1_4, R.id.widget_switch_icon_1_5}};
    private static final int[] GLOW = {R.id.widget_glow_0, R.id.widget_glow_1};
    private static final int[] SWATCH = {R.id.widget_swatch_0, R.id.widget_swatch_1};
    private static final int[] NAME = {R.id.widget_name_0, R.id.widget_name_1};
    private static final int[] COUNT = {R.id.widget_count_0, R.id.widget_count_1};
    private static final int[] SWITCH_GLOW = {R.id.widget_switch_glow_0, R.id.widget_switch_glow_1};

    /** Prefs that change what a widget shows (null: all prefs were cleared). */
    static boolean affects(String key) {
        return key == null || Prefs.THEME.equals(key) || Prefs.WAVE_STYLE.equals(key) || Prefs.ENABLED.equals(key)
                || Prefs.WIDGET_IDLE.equals(key) || Prefs.WIDGET_GLASS.equals(key);
    }

    /** Latest redraw request; queued requests that are no longer the latest are skipped. */
    private static final java.util.concurrent.atomic.AtomicInteger REQUEST = new java.util.concurrent.atomic.AtomicInteger();

    /** Redraws every widget in the background; {@code done} (may be null) runs afterwards. */
    static void updateAll(Context c, Runnable done) {
        Context app = c.getApplicationContext();
        int request = REQUEST.incrementAndGet();
        RENDER.execute(() -> {
            try {
                if (request == REQUEST.get()) render(app);
            } finally {
                if (done != null) done.run();
            }
        });
    }

    private static void render(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] theme = m.getAppWidgetIds(new ComponentName(c, ThemeWidget.class));
        int[] orb = m.getAppWidgetIds(new ComponentName(c, OrbWidget.class));
        int[] sw = m.getAppWidgetIds(new ComponentName(c, SwitchWidget.class));
        if (theme.length + orb.length + sw.length == 0) return;
        Themes.Theme t = Prefs.theme(c);
        int slot = slotFor(c, t);
        boolean dark = Prefs.night(c);
        // Each theme and switch widget gets its glass drawn at its own size, so nothing is stretched.
        if (theme.length > 0) {
            Bitmap[] island = frames(c, phase -> islandArt(c, t, 156, 50, true, phase));
            for (int id : theme) m.updateAppWidget(id, themeViews(c, id, slot, t, size(m, id, 170, 170), island, dark));
        }
        for (int id : orb) m.updateAppWidget(id, orbViews(c, id, slot));
        if (sw.length > 0) {
            Bitmap[] icon = frames(c, phase -> islandArt(c, t, 40, 20, false, phase));
            for (int id : sw) m.updateAppWidget(id, switchViews(c, id, slot, t, size(m, id, 250, 60), icon, dark));
        }
    }

    /** The widget's size in dp as the launcher reports it (portrait: min width, max height). */
    private static int[] size(AppWidgetManager m, int id, int defW, int defH) {
        android.os.Bundle o = m.getAppWidgetOptions(id);
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        int h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        return new int[]{w > 0 ? w : defW, h > 0 ? h : defH};
    }

    /**
     * The slot to draw theme {@code t} into: the shown one when the theme is unchanged (or the
     * theme-change animation is off, so the new theme simply replaces the old), the hidden one
     * when it changed (the flipper then animates over to it).
     */
    private static int slotFor(Context c, Themes.Theme t) {
        android.content.SharedPreferences p = Prefs.get(c);
        int slot = p.getInt(KEY_SLOT, 0);
        String drawn = p.getString(KEY_SLOT_THEME, null);
        if (t.id.equals(drawn)) return slot;
        if (drawn != null && Prefs.widgetThemeAnim(c)) slot = 1 - slot;
        p.edit().putInt(KEY_SLOT, slot).putString(KEY_SLOT_THEME, t.id).apply();
        return slot;
    }

    /** Whether the idle loop plays: the user's toggle, and not with Android's "Remove animations". */
    private static boolean idle(Context c) {
        return Prefs.widgetIdle(c) && !Prefs.reduceMotion(c);
    }

    /** One loop of idle frames; all the same picture when the idle loop is off. */
    private static Bitmap[] frames(Context c, java.util.function.Function<Float, Bitmap> draw) {
        Bitmap[] out = new Bitmap[FRAMES];
        boolean still = !idle(c);
        for (int i = 0; i < FRAMES; i++) {
            // The same Bitmap object is sent once (RemoteViews caches bitmaps by identity).
            out[i] = still && i > 0 ? out[0] : draw.apply((float) (2 * Math.PI * i / FRAMES));
        }
        return out;
    }

    /**
     * Idle flippers run every 800 ms, or practically never when the loop is off (they cannot be
     * stopped from a widget update). A new interval takes effect the next time the home screen is
     * shown, which is always the case after changing the setting in the app.
     */
    private static void idleFlippers(RemoteViews v, Context c, int idle0, int idle1) {
        int interval = idle(c) ? 800 : Integer.MAX_VALUE;
        v.setInt(idle0, "setFlipInterval", interval);
        v.setInt(idle1, "setFlipInterval", interval);
    }

    // --- Views -------------------------------------------------------------------------------

    private static RemoteViews themeViews(Context c, int id, int slot, Themes.Theme t, int[] sizeDp, Bitmap[] island, boolean dark) {
        float dp = c.getResources().getDisplayMetrics().density;
        int w = Math.round(sizeDp[0] * dp), h = Math.round(sizeDp[1] * dp);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_theme);
        v.setImageViewBitmap(GLOW[slot], themeGlass(c, id, w, h, t, dark));
        for (int i = 0; i < FRAMES; i++) v.setImageViewBitmap(ISLAND[slot][i], island[i]);
        v.setImageViewBitmap(SWATCH[slot], swatchArt(c, t));
        v.setTextViewText(NAME[slot], t.name);
        v.setTextViewText(COUNT[slot], "Theme " + (indexOf(t) + 1) + " of " + Themes.ALL.length);
        v.setTextColor(NAME[slot], dark ? 0xFFFFFFFF : 0xFF1C1C1E);
        v.setTextColor(COUNT[slot], dark ? 0x99FFFFFF : 0x993C3C43);
        // ClearPDF's glass capsule under the name, with round glass buttons in it.
        v.setImageViewBitmap(R.id.widget_bar, glassCard(c, w - Math.round(20 * dp), Math.round(40 * dp), 20 * dp, t, dark, 0f, 0.7f, null));
        v.setImageViewBitmap(R.id.widget_prev, glassButton(c, 32, dark, false));
        v.setImageViewBitmap(R.id.widget_next, glassButton(c, 32, dark, true));
        for (int flipper : new int[]{R.id.widget_glow_slots, R.id.widget_preview_slots, R.id.widget_swatch_slots, R.id.widget_label_slots}) {
            v.setDisplayedChild(flipper, slot);
        }
        idleFlippers(v, c, R.id.widget_island_idle0, R.id.widget_island_idle1);
        v.setOnClickPendingIntent(R.id.widget_prev, broadcast(c, ThemeWidget.class, ThemeWidget.ACTION_PREV));
        v.setOnClickPendingIntent(R.id.widget_next, broadcast(c, ThemeWidget.class, ThemeWidget.ACTION_NEXT));
        v.setOnClickPendingIntent(R.id.widget_preview_slots, activity(c, new Intent(c, MainActivity.class)));
        v.setContentDescription(R.id.widget_preview_slots, "Theme " + t.name + ". Open Voice Island");
        return v;
    }

    private static RemoteViews orbViews(Context c, int id, int slot) {
        Themes.Theme t = Prefs.theme(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_orb);
        Bitmap glass = orbGlass(c, id);
        v.setViewVisibility(R.id.widget_orb_glass, glass != null ? View.VISIBLE : View.GONE);
        if (glass != null) v.setImageViewBitmap(R.id.widget_orb_glass, glass);
        Bitmap[] f = frames(c, phase -> orbArt(c, t, ORB_DP, phase, glass != null));
        for (int i = 0; i < FRAMES; i++) v.setImageViewBitmap(ORB[slot][i], f[i]);
        v.setDisplayedChild(R.id.widget_orb_slots, slot);
        idleFlippers(v, c, R.id.widget_orb_idle0, R.id.widget_orb_idle1);
        v.setOnClickPendingIntent(android.R.id.background, activity(c, new Intent(c, AskActivity.class)));
        return v;
    }

    private static final int ORB_DP = 150;
    /** The orb's radius as a fraction of its picture (see orbArt). */
    private static final float ORB_R = 0.31f;

    /**
     * The orb's liquid glass: a picture the size of the orb's (both fitCenter in the widget) with the
     * wallpaper behind the orb bent through a round lens where the orb is. Null without a backdrop.
     */
    private static Bitmap orbGlass(Context c, int id) {
        Rect b = WidgetGlass.bounds(c, id);
        if (b == null) return null;
        int s = Math.round(ORB_DP * c.getResources().getDisplayMetrics().density);
        float screenR = ORB_R * Math.min(b.width(), b.height());
        Rect ball = new Rect(Math.round(b.exactCenterX() - screenR), Math.round(b.exactCenterY() - screenR),
                Math.round(b.exactCenterX() + screenR), Math.round(b.exactCenterY() + screenR));
        int d = Math.round(2 * ORB_R * s);
        Bitmap lens = WidgetGlass.backdrop(c, ball, d, d, d / 2f, 0.1f);
        if (lens == null) return null;
        Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        float r = s * ORB_R;
        Path clip = new Path();
        clip.addCircle(s / 2f, s / 2f, r, Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawBitmap(lens, null, new RectF(s / 2f - r, s / 2f - r, s / 2f + r, s / 2f + r), new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    /** The theme widget's glass card ({@code w}×{@code h} px). */
    private static Bitmap themeGlass(Context c, int id, int w, int h, Themes.Theme t, boolean dark) {
        float radius = c.getResources().getDimension(android.R.dimen.system_app_widget_background_radius);
        // Liquid glass: the wallpaper behind the widget, lightly frosted and bent at the edge.
        Bitmap glass = WidgetGlass.backdrop(c, WidgetGlass.bounds(c, id), w, h, radius, 0.15f);
        return glassCard(c, w, h, radius, t, dark, 1f, 0.7f, glass);
    }

    /** The switch widget's glass capsule ({@code w}×{@code h} px). */
    private static Bitmap switchGlass(Context c, int id, int w, int h, Themes.Theme t, boolean dark, boolean on) {
        float frost = Prefs.widgetSwitchBlur(c);
        Bitmap glass = WidgetGlass.backdrop(c, WidgetGlass.bounds(c, id), w, h, h / 2f, frost);
        return glassCard(c, w, h, h / 2f, t, dark, on ? 0.8f : 0f, frost, glass);
    }

    /**
     * Live glass: redraws only the glass of widgets {@code ids} (a partial update, so the island,
     * texts and animations stay as they are). In the background, in order with full redraws.
     */
    static void updateGlass(Context c, java.util.Collection<Integer> ids) {
        Context app = c.getApplicationContext();
        RENDER.execute(() -> {
            AppWidgetManager m = AppWidgetManager.getInstance(app);
            Themes.Theme t = Prefs.theme(app);
            boolean dark = Prefs.night(app);
            int slot = Prefs.get(app).getInt(KEY_SLOT, 0);
            float dp = app.getResources().getDisplayMetrics().density;
            for (int id : ids) {
                android.appwidget.AppWidgetProviderInfo info = m.getAppWidgetInfo(id);
                if (info == null) continue;
                String cls = info.provider.getClassName();
                RemoteViews v;
                if (cls.equals(ThemeWidget.class.getName())) {
                    int[] s = size(m, id, 170, 170);
                    v = new RemoteViews(app.getPackageName(), R.layout.widget_theme);
                    v.setImageViewBitmap(GLOW[slot], themeGlass(app, id, Math.round(s[0] * dp), Math.round(s[1] * dp), t, dark));
                } else if (cls.equals(SwitchWidget.class.getName())) {
                    int[] s = size(m, id, 250, 60);
                    v = new RemoteViews(app.getPackageName(), R.layout.widget_switch);
                    v.setImageViewBitmap(SWITCH_GLOW[slot], switchGlass(app, id, Math.round(s[0] * dp), Math.round(s[1] * dp),
                            t, dark, Prefs.enabled(app)));
                } else if (cls.equals(OrbWidget.class.getName())) {
                    Bitmap glass = orbGlass(app, id);
                    if (glass == null) continue;
                    v = new RemoteViews(app.getPackageName(), R.layout.widget_orb);
                    v.setImageViewBitmap(R.id.widget_orb_glass, glass);
                } else {
                    continue;
                }
                m.partiallyUpdateAppWidget(id, v);
            }
        });
    }

    private static RemoteViews switchViews(Context c, int id, int slot, Themes.Theme t, int[] sizeDp, Bitmap[] icon, boolean dark) {
        boolean on = Prefs.enabled(c);
        float dp = c.getResources().getDisplayMetrics().density;
        int w = Math.round(sizeDp[0] * dp), h = Math.round(sizeDp[1] * dp);
        // Narrow: island and switch; from 200 dp wide: the name and state too.
        boolean withText = sizeDp[0] >= 200;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_switch);
        v.setImageViewBitmap(SWITCH_GLOW[slot], switchGlass(c, id, w, h, t, dark, on));
        v.setImageViewBitmap(R.id.widget_switch_well, glassWell(c, 48, 32, dark));
        for (int i = 0; i < FRAMES; i++) {
            v.setImageViewBitmap(SWITCH_ICON[slot][i], icon[i]);
            v.setInt(SWITCH_ICON[slot][i], "setImageAlpha", on ? 255 : 110);
        }
        v.setDisplayedChild(R.id.widget_switch_glow_slots, slot);
        v.setDisplayedChild(R.id.widget_switch_icon_slots, slot);
        idleFlippers(v, c, R.id.widget_switch_idle0, R.id.widget_switch_idle1);
        v.setViewVisibility(R.id.widget_switch_texts, withText ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.widget_switch_space, withText ? View.GONE : View.VISIBLE);
        v.setTextViewText(R.id.widget_switch_state, on ? "On · " + t.name : "Off");
        v.setTextColor(R.id.widget_switch_title, dark ? 0xFFFFFFFF : 0xFF1C1C1E);
        v.setTextColor(R.id.widget_switch_state, dark ? 0x99FFFFFF : 0x993C3C43);
        // Both states are in a flipper, so a tap cross-fades the switch instead of swapping it.
        v.setImageViewBitmap(R.id.widget_switch_toggle_off, toggleArt(c, false));
        v.setImageViewBitmap(R.id.widget_switch_toggle_on, toggleArt(c, true));
        v.setDisplayedChild(R.id.widget_switch_toggle, on ? 1 : 0);
        v.setOnClickPendingIntent(android.R.id.background, broadcast(c, SwitchWidget.class, SwitchWidget.ACTION_TOGGLE));
        v.setContentDescription(android.R.id.background, "Voice Island " + (on ? "on" : "off") + ". Double-tap to switch");
        return v;
    }

    static int indexOf(Themes.Theme t) {
        for (int i = 0; i < Themes.ALL.length; i++) if (Themes.ALL[i] == t) return i;
        return 0;
    }

    private static PendingIntent broadcast(Context c, Class<?> receiver, String action) {
        Intent i = new Intent(c, receiver).setAction(action);
        return PendingIntent.getBroadcast(c, action.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent activity(Context c, Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, i.getComponent().getClassName().hashCode(), i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // --- Art helpers ---------------------------------------------------------------------------

    /** The theme's four glow colours, opaque. */
    private static int[] glowColors(Themes.Theme t) {
        int[] src = t.spectral ? SPECTRAL_GLOW : t.colors;
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) out[i] = 0xFF000000 | src[i];
        return out;
    }

    private static int alpha(int color, float a) {
        return Math.round(255 * a) << 24 | (color & 0xFFFFFF);
    }

    private static float sin(float a) { return (float) Math.sin(a); }

    private static float cos(float a) { return (float) Math.cos(a); }

    /**
     * {@code box} for idle frame {@code phase}: shifted sideways by up to {@code drift} and stretched
     * vertically by up to 18 % (out of step with the drift, so the wave seems to flow and breathe).
     */
    private static RectF idleBox(RectF box, float phase, float drift) {
        float dx = drift * sin(phase);
        float grow = box.height() * 0.09f * sin(phase + 1.2f);
        return new RectF(box.left + dx, box.top - grow, box.right + dx, box.bottom + grow);
    }

    /** A soft blurred blob of colour. */
    private static void blob(Canvas canvas, float cx, float cy, float rx, float ry, int color, float blur) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setMaskFilter(new BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL));
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, p);
    }

    /**
     * The theme's wave (as on the Look page's cards) drawn into {@code box}, clipped to {@code clip}.
     * It is screened over what is already there, so the wave's black tile adds nothing, and fades
     * out towards the left and right ends so it melts into the glass instead of being cut.
     */
    private static void drawWave(Context c, Canvas canvas, Themes.Theme t, RectF box, Path clip) {
        MiniWaveView wave = new MiniWaveView(c, t, MiniWaveView.modeFor(Prefs.waveStyle(c)));
        int w = Math.round(box.width()), h = Math.round(box.height());
        wave.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        wave.layout(0, 0, w, h);
        int save = canvas.save();
        canvas.clipPath(clip);
        Paint screen = new Paint();
        screen.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        int layer = canvas.saveLayer(box, screen);
        canvas.translate(box.left, box.top);
        wave.draw(canvas);
        canvas.translate(-box.left, -box.top);
        Paint fade = new Paint();
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        fade.setShader(new LinearGradient(box.left, 0, box.right, 0,
                new int[]{0x00000000, 0xFF000000, 0xFF000000, 0x00000000},
                new float[]{0.04f, 0.3f, 0.7f, 0.96f}, Shader.TileMode.CLAMP));
        canvas.drawRect(box, fade);
        canvas.restoreToCount(layer);
        canvas.restoreToCount(save);
    }

    /** Glass rim: white at the top left, faint on the sides, the theme's colour at the bottom right. */
    private static Paint rim(RectF r, float width, float alpha, int tint) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                new int[]{alpha(0xFFFFFF, alpha), alpha(0xFFFFFF, alpha * 0.12f), alpha(tint, alpha * 0.8f)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        return p;
    }

    /**
     * ClearPDF's liquid-glass fringe: a thin spectrum just inside a rim, soft, strongest where the
     * light hits (top) and at the bottom reflection. {@code shape} is the glass outline.
     */
    private static void spectrumRim(Canvas canvas, Path shape, float cx, float cy, float width, float alpha) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setMaskFilter(new BlurMaskFilter(width * 0.6f, BlurMaskFilter.Blur.NORMAL));
        p.setShader(new android.graphics.SweepGradient(cx, cy,
                new int[]{0xFF7AF0FF, 0xFF8C7BFF, 0xFFFF7AD9, 0xFFFFC46B, 0xFFB6FF8A, 0xFF7AF0FF}, null));
        p.setAlpha(Math.round(255 * alpha));
        int save = canvas.save();
        canvas.clipPath(shape);
        canvas.drawPath(shape, p);
        canvas.restoreToCount(save);
    }

    /** A crisp curved highlight along the top inside edge of a glass shape. */
    private static void topSheen(Canvas canvas, RectF r, float radius, Path clip, float strength) {
        int save = canvas.save();
        canvas.clipPath(clip);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float h = r.height() * 0.42f;
        p.setShader(new LinearGradient(0, r.top, 0, r.top + h,
                alpha(0xFFFFFF, strength), 0x00FFFFFF, Shader.TileMode.CLAMP));
        float inset = r.width() * 0.08f;
        canvas.drawRoundRect(r.left + inset, r.top + r.height() * 0.035f, r.right - inset, r.top + h,
                radius, radius, p);
        canvas.restoreToCount(save);
    }

    // --- Art ---------------------------------------------------------------------------------

    /**
     * The island capsule: black glass with the theme's wave melting in from the sides, a coloured
     * bloom underneath (when {@code bloom}), a top sheen and a lit rim. {@code phase} (0..2π) moves
     * the idle loop: the wave drifts sideways and breathes, the bloom pulses.
     */
    static Bitmap islandArt(Context c, Themes.Theme t, int wDp, int hDp, boolean bloom, float phase) {
        float dp = c.getResources().getDisplayMetrics().density;
        // Room for the bloom's blur to fade out completely, so the picture shows no square edge.
        float pad = bloom ? 28 * dp : 1.5f * dp;
        int bw = Math.round(wDp * dp + 2 * pad), bh = Math.round(hDp * dp + 2 * pad);
        Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        int[] g = glowColors(t);
        RectF r = new RectF(pad, pad, bw - pad, bh - pad);
        float radius = r.height() / 2f;

        if (bloom) {
            float cy = r.bottom - r.height() * 0.1f;
            float a = 0.55f * (0.8f + 0.2f * (float) Math.sin(phase + 2f));
            float sway = r.width() * 0.04f * (float) Math.sin(phase);
            blob(canvas, r.centerX() - r.width() * 0.18f + sway, cy, r.width() * 0.3f, r.height() * 0.32f, alpha(g[0], a), 12 * dp);
            blob(canvas, r.centerX() + r.width() * 0.18f + sway, cy, r.width() * 0.3f, r.height() * 0.32f, alpha(g[2], a), 12 * dp);
        }

        Path clip = new Path();
        clip.addRoundRect(r, radius, radius, Path.Direction.CW);
        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        body.setColor(0xFF000000);
        canvas.drawPath(clip, body);
        drawWave(c, canvas, t, idleBox(new RectF(r.left, r.top - r.height() * 0.15f, r.right, r.bottom + r.height() * 0.15f),
                phase, r.width() * 0.08f), clip);
        topSheen(canvas, r, radius, clip, 0.1f);
        spectrumRim(canvas, clip, r.centerX(), r.centerY(), Math.max(1.2f, 1.6f * dp), 0.35f);
        canvas.drawRoundRect(r, radius, radius, rim(r, Math.max(1f, 1.2f * dp), 0.8f, g[2]));
        return b;
    }

    /**
     * A Siri-style glass orb floating on the wallpaper: a coloured halo behind it, a dark body with
     * a nebula of the theme's colours inside, the wave across the middle, glass depth towards the
     * edge, a crisp top highlight, a coloured reflection at the bottom and a lit rim. {@code phase}
     * (0..2π) moves the idle loop: the nebula circles, the wave drifts and breathes, the halo pulses.
     */
    static Bitmap orbArt(Context c, Themes.Theme t, int sizeDp, float phase, boolean overGlass) {
        float dp = c.getResources().getDisplayMetrics().density;
        int size = Math.round(sizeDp * dp);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        int[] g = glowColors(t);
        float cx = size / 2f, cy = size / 2f, r = size * ORB_R;

        // Halo: the theme's light spilling onto the wallpaper, warmer below, cooler above. Sized to
        // fade out before the bitmap's edge, so it never shows a square cut.
        float pulse = 0.85f + 0.15f * (float) Math.sin(phase);
        blob(canvas, cx - r * 0.2f, cy + r * 0.3f, r * 0.85f, r * 0.75f, alpha(g[0], 0.4f * pulse), r * 0.3f);
        blob(canvas, cx + r * 0.25f, cy - r * 0.2f, r * 0.8f, r * 0.75f, alpha(g[3], 0.36f * pulse), r * 0.3f);
        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(0x73000000);
        shadow.setMaskFilter(new BlurMaskFilter(r * 0.12f, BlurMaskFilter.Blur.NORMAL));
        canvas.drawCircle(cx, cy + r * 0.06f, r, shadow);
        if (overGlass) {
            // The halo and shadow stay outside: inside, the glass below shows through.
            Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
            hole.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            canvas.drawCircle(cx, cy, r, hole);
        }

        Path clip = new Path();
        clip.addCircle(cx, cy, r, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (overGlass) {
            // Liquid glass under the orb (widget_orb_glass): the dark body thins to tint it.
            body.setShader(new RadialGradient(cx, cy - r * 0.2f, r * 1.2f, 0x4D15151C, 0x99000000, Shader.TileMode.CLAMP));
        } else {
            body.setShader(new RadialGradient(cx, cy - r * 0.2f, r * 1.2f, 0xFF15151C, 0xFF000000, Shader.TileMode.CLAMP));
        }
        canvas.drawCircle(cx, cy, r, body);
        // Nebula: the theme's colours drifting round inside the glass.
        float d = r * 0.2f;
        blob(canvas, cx - r * 0.45f + d * cos(phase), cy + r * 0.55f + d * sin(phase), r * 0.7f, r * 0.45f, alpha(g[0], 0.55f), r * 0.35f);
        blob(canvas, cx + r * 0.5f + d * cos(phase + 2.1f), cy + r * 0.45f + d * sin(phase + 2.1f), r * 0.65f, r * 0.45f, alpha(g[2], 0.55f), r * 0.35f);
        blob(canvas, cx + r * 0.1f + d * cos(phase + 4.2f), cy - r * 0.6f + d * sin(phase + 4.2f), r * 0.6f, r * 0.35f, alpha(g[3], 0.35f), r * 0.35f);
        canvas.restoreToCount(save);

        drawWave(c, canvas, t, idleBox(new RectF(cx - r * 1.1f, cy - r * 0.62f, cx + r * 1.1f, cy + r * 0.62f), phase, r * 0.12f), clip);

        save = canvas.save();
        canvas.clipPath(clip);
        // Glass depth: clear in the middle, darker towards the edge.
        Paint depth = new Paint(Paint.ANTI_ALIAS_FLAG);
        depth.setShader(new RadialGradient(cx, cy, r, new int[]{0x00000000, 0x00000000, 0xB3000000},
                new float[]{0f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r, depth);
        // Coloured reflection hugging the bottom edge.
        Paint low = new Paint(Paint.ANTI_ALIAS_FLAG);
        low.setStyle(Paint.Style.STROKE);
        low.setStrokeWidth(r * 0.09f);
        low.setMaskFilter(new BlurMaskFilter(r * 0.06f, BlurMaskFilter.Blur.NORMAL));
        low.setShader(new LinearGradient(cx - r, 0, cx + r, 0, new int[]{alpha(g[0], 0f), alpha(g[1], 0.9f), alpha(g[2], 0.9f), alpha(g[3], 0f)},
                null, Shader.TileMode.CLAMP));
        RectF inner = new RectF(cx - r * 0.93f, cy - r * 0.93f, cx + r * 0.93f, cy + r * 0.93f);
        canvas.drawArc(inner, 35, 110, false, low);
        // Top highlight: a crisp crescent of light, brightest at the top.
        Paint spec = new Paint(Paint.ANTI_ALIAS_FLAG);
        spec.setShader(new LinearGradient(0, cy - r, 0, cy - r * 0.45f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawOval(cx - r * 0.62f, cy - r * 0.93f, cx + r * 0.62f, cy - r * 0.3f, spec);
        canvas.restoreToCount(save);

        RectF bounds = new RectF(cx - r, cy - r, cx + r, cy + r);
        spectrumRim(canvas, clip, cx, cy, Math.max(1.5f, 2.2f * dp), 0.45f);
        // The app's glass: the top sinks in under an inner shadow, Kyant's highlight ring catches the light.
        innerShadow(canvas, clip, bounds, r, r * 0.14f, 0.35f);
        canvas.drawCircle(cx, cy, r, rim(bounds, Math.max(1f, 1.4f * dp), 0.6f, g[2]));
        highlightRing(canvas, clip, bounds, Math.max(1f, 1.2f * dp), 0.75f);
        return b;
    }

    // --- Liquid glass (the look of the app's bars, buttons and switches) ---------------------

    /**
     * Kyant's Highlight.Default as a ring just inside {@code shape}: white where the outline faces
     * the light from 45° (the top left, and the opposite edge), fading toward the sides, blurred by
     * half its width.
     */
    private static void highlightRing(Canvas canvas, Path shape, RectF b, float width, float alpha) {
        int n = 25;
        int[] cols = new int[n];
        float[] pos = new float[n];
        for (int i = 0; i < n; i++) {
            double ang = 2 * Math.PI * i / (n - 1);
            cols[i] = alpha(0xFFFFFF, (float) Math.abs(Math.cos(ang - Math.PI / 4)) * alpha);
            pos[i] = i / (float) (n - 1);
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * width);
        p.setShader(new android.graphics.SweepGradient(b.centerX(), b.centerY(), cols, pos));
        p.setMaskFilter(new BlurMaskFilter(Math.max(0.5f, width * 0.5f), BlurMaskFilter.Blur.NORMAL));
        int save = canvas.save();
        canvas.clipPath(shape);
        canvas.drawPath(shape, p);
        canvas.restoreToCount(save);
    }

    /**
     * ClearPDF's InnerShadow (radius {@code r}, offset {@code r} down, black at {@code alpha}): the
     * outline blurred and shifted, painted inside the shape, so its top edge sinks in.
     */
    private static void innerShadow(Canvas canvas, Path shape, RectF b, float radius, float r, float alpha) {
        Path hole = new Path();
        hole.addRect(b.left - 4 * r, b.top - 4 * r, b.right + 4 * r, b.bottom + 4 * r, Path.Direction.CW);
        RectF o = new RectF(b);
        o.offset(0, r);
        hole.addRoundRect(o, radius, radius, Path.Direction.CCW);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(alpha(0x000000, alpha));
        p.setMaskFilter(new BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL));
        int save = canvas.save();
        canvas.clipPath(shape);
        canvas.drawPath(hole, p);
        canvas.restoreToCount(save);
    }

    /**
     * A liquid-glass panel drawn at its exact pixel size (no stretching): see-through dark glass (light
     * glass in light mode) lit from behind by the theme ({@code glow} 0..1, as the app's bubble
     * throws its light), an inner shadow sinking the top edge, a top sheen, a faint rainbow fringe,
     * a thin edge and Kyant's highlight ring. {@code frost} 0..1: from clear glass with a crisp glow
     * to frosted glass with a soft, spread glow. {@code backdrop} (may be null): the wallpaper behind
     * the widget through the lens ({@link WidgetGlass}); the body then only tints it.
     */
    static Bitmap glassCard(Context c, int w, int h, float radius, Themes.Theme t, boolean dark, float glow, float frost,
            Bitmap backdrop) {
        float dp = c.getResources().getDisplayMetrics().density;
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        RectF r = new RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        radius = Math.min(radius, Math.min(r.width(), r.height()) / 2f);
        Path shape = new Path();
        shape.addRoundRect(r, radius, radius, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(shape);
        if (backdrop != null) canvas.drawBitmap(backdrop, null, new RectF(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        Paint base = new Paint();
        // Over the real wallpaper the body only tints it (and the theme's light is fainter), so the glass reads as glass.
        float body = backdrop != null ? (dark ? 0.06f : 0.12f) + 0.25f * frost : 0.3f + 0.65f * frost;
        base.setShader(new LinearGradient(0, 0, 0, h,
                dark ? alpha(0x2C2C31, body) : alpha(0xFFFFFF, Math.min(1f, body * 1.12f)),
                dark ? alpha(0x151518, body) : alpha(0xECECF1, Math.min(1f, body * 1.03f)), Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, base);
        if (glow > 0f) {
            int[] g = glowColors(t);
            float s = Math.min(w, h), a = (dark ? 0.30f : 0.22f) * glow * (backdrop != null ? 0.45f : 1f);
            float soft = s * (0.06f + 0.2f * frost);
            blob(canvas, w * 0.22f, h * 0.42f, w * 0.3f, h * 0.3f, alpha(g[0], a), soft);
            blob(canvas, w * 0.78f, h * 0.42f, w * 0.3f, h * 0.3f, alpha(g[2], a), soft);
            blob(canvas, w * 0.5f, h * 1.02f, w * 0.45f, h * 0.22f, alpha(g[3], a * 0.8f), soft);
        }
        Paint sheen = new Paint();
        float sh = Math.min(h * 0.45f, 60 * dp);
        sheen.setShader(new LinearGradient(0, 0, 0, sh, alpha(0xFFFFFF, dark ? 0.09f : 0.45f), 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, sh, sheen);
        Paint low = new Paint();
        float lh = Math.min(h * 0.2f, 18 * dp);
        low.setShader(new LinearGradient(0, h - lh, 0, h, 0x00FFFFFF, alpha(0xFFFFFF, dark ? 0.05f : 0.2f), Shader.TileMode.CLAMP));
        canvas.drawRect(0, h - lh, w, h, low);
        canvas.restoreToCount(save);
        innerShadow(canvas, shape, r, radius, 8 * dp, dark ? 0.32f : 0.1f);
        spectrumRim(canvas, shape, r.centerX(), r.centerY(), 2 * dp, dark ? 0.2f : 0.14f);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, 0.8f * dp));
        edge.setColor(dark ? 0x1FFFFFFF : 0x14000000);
        canvas.drawPath(shape, edge);
        highlightRing(canvas, shape, r, Math.max(1f, 1f * dp), dark ? 0.55f : 0.9f);
        return b;
    }

    /** A round glass button (the app's glass buttons) with a chevron pointing back or forward. */
    static Bitmap glassButton(Context c, int sizeDp, boolean dark, boolean forward) {
        float dp = c.getResources().getDisplayMetrics().density;
        int s = Math.round(sizeDp * dp);
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        RectF r = new RectF(1, 1, s - 1, s - 1);
        Path shape = new Path();
        shape.addOval(r, Path.Direction.CW);
        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        body.setShader(new LinearGradient(0, 0, 0, s, dark ? 0x2EFFFFFF : 0xB3FFFFFF, dark ? 0x14FFFFFF : 0x80FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawPath(shape, body);
        innerShadow(canvas, shape, r, s / 2f, 4 * dp, dark ? 0.3f : 0.08f);
        highlightRing(canvas, shape, r, Math.max(1f, 0.9f * dp), dark ? 0.6f : 0.9f);
        Paint chev = new Paint(Paint.ANTI_ALIAS_FLAG);
        chev.setStyle(Paint.Style.STROKE);
        chev.setStrokeWidth(2f * dp);
        chev.setStrokeCap(Paint.Cap.ROUND);
        chev.setStrokeJoin(Paint.Join.ROUND);
        chev.setColor(dark ? 0xFFFFFFFF : 0xFF1C1C1E);
        float cx = s / 2f + (forward ? 1.2f : -1.2f) * dp, cy = s / 2f, k = s * 0.14f;
        Path p = new Path();
        float dir = forward ? 1f : -1f;
        p.moveTo(cx - dir * k * 0.6f, cy - k);
        p.lineTo(cx + dir * k * 0.6f, cy);
        p.lineTo(cx - dir * k * 0.6f, cy + k);
        canvas.drawPath(p, chev);
        return b;
    }

    /** The dark, sunken glass well the switch widget's island icon sits in. */
    static Bitmap glassWell(Context c, int wDp, int hDp, boolean dark) {
        float dp = c.getResources().getDisplayMetrics().density;
        int w = Math.round(wDp * dp), h = Math.round(hDp * dp);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        RectF r = new RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        Path shape = new Path();
        shape.addRoundRect(r, h / 2f, h / 2f, Path.Direction.CW);
        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        body.setColor(dark ? 0x8C000000 : 0xD9141416);
        canvas.drawPath(shape, body);
        innerShadow(canvas, shape, r, h / 2f, 3 * dp, 0.6f);
        highlightRing(canvas, shape, r, Math.max(1f, 0.8f * dp), 0.35f);
        return b;
    }

    /** The theme's four colours as small glass dots. */
    static Bitmap swatchArt(Context c, Themes.Theme t) {
        float dp = c.getResources().getDisplayMetrics().density;
        int[] g = glowColors(t);
        float d = 8 * dp, gap = 5 * dp;
        int w = Math.round(4 * d + 3 * gap + 2 * dp), h = Math.round(d + 2 * dp);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Math.max(1f, 0.8f * dp));
        ring.setColor(0x4DFFFFFF);
        for (int i = 0; i < 4; i++) {
            float x = dp + d / 2f + i * (d + gap), y = h / 2f;
            p.setColor(g[i]);
            canvas.drawCircle(x, y, d / 2f, p);
            canvas.drawCircle(x, y, d / 2f, ring);
        }
        return b;
    }

    /**
     * The iOS 27 switch as in the app ({@link LiquidToggle}): a 64x28 dp green or grey track with a
     * glass sheen and a 40x24 dp white capsule thumb with a soft shadow and a lit top edge.
     */
    static Bitmap toggleArt(Context c, boolean on) {
        float dp = c.getResources().getDisplayMetrics().density;
        float pad = 3 * dp;
        int w = Math.round(64 * dp + 2 * pad), h = Math.round(28 * dp + 2 * pad);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        RectF r = new RectF(pad, pad, w - pad, h - pad);
        float rr = r.height() / 2f;
        Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        track.setColor(on ? 0xFF30D158 : 0x5C787880);
        canvas.drawRoundRect(r, rr, rr, track);
        Paint trackSheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        trackSheen.setShader(new LinearGradient(0, r.top, 0, r.centerY(), 0x2EFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(r, rr, rr, trackSheen);
        float tw = 40 * dp, th = 24 * dp, inset = 2 * dp;
        float left = on ? r.right - inset - tw : r.left + inset;
        RectF k = new RectF(left, r.centerY() - th / 2f, left + tw, r.centerY() + th / 2f);
        float kr = th / 2f;
        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(0x40000000);
        shadow.setMaskFilter(new BlurMaskFilter(2.5f * dp, BlurMaskFilter.Blur.NORMAL));
        canvas.drawRoundRect(k.left, k.top + 1.2f * dp, k.right, k.bottom + 1.2f * dp, kr, kr, shadow);
        Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
        knob.setShader(new LinearGradient(0, k.top, 0, k.bottom, 0xFFFFFFFF, 0xFFF0F0F5, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(k, kr, kr, knob);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, 0.8f * dp));
        edge.setShader(new LinearGradient(0, k.top, 0, k.bottom, 0x00FFFFFF, 0x14000000, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(k, kr, kr, edge);
        return b;
    }
}
