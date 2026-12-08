package com.mirecek.siriisland;

import android.accessibilityservice.AccessibilityService;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.ColorSpace;
import android.graphics.HardwareRenderer;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageReader;
import android.os.SystemClock;
import android.util.Log;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Real liquid glass for the home-screen widgets. A widget is a still picture in the launcher, so
 * the glass is baked: while the home screen shows, the accessibility service finds where each
 * widget sits, Shizuku captures the screen without the launcher (the wallpaper as it shows), and
 * each widget's glass is drawn from the wallpaper behind it through ClearPDF's lens (blur,
 * refraction, colour split) on the GPU. Redrawn when a widget moves or the wallpaper changes.
 * Without Shizuku (or off HyperOS, which can't leave the launcher out) the widgets keep their
 * frosted glass.
 */
final class WidgetGlass {
    private WidgetGlass() {}

    private static final String TAG = "SiriIsland";
    /** Own prefs file, so storing bounds doesn't wake the main settings listener. */
    private static final String STORE = "widget_glass";
    private static final String FILE = "widget_wallpaper.png";
    /** Capture scale: the glass is blurred, so half resolution is plenty. */
    private static final float SCALE = 0.5f;
    /** Wait for the home screen to settle (app-closing animation) before looking. */
    static final long SETTLE_MS = 900;
    private static final long MIN_GAP_MS = 4000;
    /** Mean channel difference (0..255) of 8×8 thumbnails above which the wallpaper changed. */
    private static final int CHANGED = 6;
    /** The same, live: any visible movement counts. */
    private static final int CHANGED_LIVE = 1;

    /** The view that spans each widget's glass, per provider. */
    private static final Class<?>[] PROVIDERS = {ThemeWidget.class, SwitchWidget.class, OrbWidget.class};
    private static final String[] GLASS_VIEWS = {"widget_glow_slots", "widget_switch_glow_slots", "widget_orb_slots"};

    private static final ExecutorService CAPTURE = Executors.newSingleThreadExecutor(r -> new Thread(r, "WidgetGlass"));

    private static volatile Bitmap wallpaper;
    private static long lastRun;
    private static String home;

    /** The default launcher's package. */
    static String home(Context c) {
        if (home == null) {
            ResolveInfo r = c.getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            home = r != null && r.activityInfo != null ? r.activityInfo.packageName : "";
        }
        return home;
    }

    /**
     * Home screen shown: looks for the widgets and, when Shizuku is ready, captures the wallpaper
     * behind them; redraws the widgets if they moved or the wallpaper changed. With live glass on,
     * starts the live loop instead. Main thread.
     */
    static void refresh(AccessibilityService s) {
        if (!Prefs.widgetGlass(s)) return;
        if (Prefs.widgetLive(s)) {
            startLive(s);
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastRun < MIN_GAP_MS) return;
        IShellService shell = ShellClient.current();
        if (shell == null) {
            ShellClient.request(s, null);
            return;
        }
        boolean[] moved = new boolean[1];
        java.util.Set<Integer> seen = locate(s, moved);
        if (seen.isEmpty()) return;
        lastRun = now;
        capture(s, shell, seen, moved[0], false);
    }

    /**
     * Finds the widgets on the visible home screen page and stores where they are; {@code moved[0]}
     * is set when one moved. Returns their IDs (empty: none on screen, or the launcher isn't shown).
     */
    private static java.util.Set<Integer> locate(AccessibilityService s, boolean[] moved) {
        java.util.Set<Integer> visible = new java.util.HashSet<>();
        AppWidgetManager m = AppWidgetManager.getInstance(s);
        float dp = s.getResources().getDisplayMetrics().density;
        SharedPreferences.Editor store = store(s).edit();
        java.util.Map<String, List<Rect>> seen = find(s, home(s));
        for (int t = 0; t < PROVIDERS.length; t++) {
            List<Rect> found = seen.get(s.getPackageName() + ":id/" + GLASS_VIEWS[t]);
            if (found == null) continue;
            int[] ids = m.getAppWidgetIds(new ComponentName(s, PROVIDERS[t]));
            boolean[] used = new boolean[ids.length];
            for (Rect r : found) {
                // Several widgets of one kind: the one whose size the launcher reported is closest.
                int best = -1;
                float bestErr = Float.MAX_VALUE;
                for (int i = 0; i < ids.length; i++) {
                    if (used[i]) continue;
                    android.os.Bundle o = m.getAppWidgetOptions(ids[i]);
                    float err = Math.abs(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) * dp - r.width())
                            + Math.abs(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) * dp - r.height());
                    if (err < bestErr) {
                        bestErr = err;
                        best = i;
                    }
                }
                if (best < 0) break;
                used[best] = true;
                visible.add(ids[best]);
                String key = "b" + ids[best], flat = r.flattenToString();
                if (!flat.equals(store(s).getString(key, null))) {
                    store.putString(key, flat);
                    moved[0] = true;
                }
            }
        }
        if (moved[0]) store.apply();
        return visible;
    }

    private static final java.util.concurrent.atomic.AtomicBoolean capturing = new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * Captures the wallpaper (launcher left out) in the background and redraws the widgets if it
     * changed or they moved: live, only the glass of {@code ids}; otherwise everything.
     */
    private static void capture(AccessibilityService s, IShellService shell, java.util.Set<Integer> ids,
            boolean moved, boolean live) {
        if (!capturing.compareAndSet(false, true)) return;
        Rect screen = s.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
        // The launcher (and what is drawn over it) left out: just the wallpaper, as it shows.
        String[] hide = {home(s), "StatusBar", "NavigationBar", "NotificationShade"};
        Context app = s.getApplicationContext();
        CAPTURE.execute(() -> {
            try {
                int[] info = new int[2];
                HardwareBuffer buffer = shell.captureWithout(screen, SCALE, hide, info);
                if (buffer == null) return;
                ColorSpace.Named[] named = ColorSpace.Named.values();
                Bitmap hw = Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(
                        info[0] >= 0 && info[0] < named.length ? named[info[0]] : ColorSpace.Named.SRGB));
                buffer.close();
                if (hw == null) return;
                Bitmap shot = hw.copy(Bitmap.Config.ARGB_8888, false);
                hw.recycle();
                Bitmap old = wallpaper(app);
                boolean changed = moved || old == null || differs(old, shot, live ? CHANGED_LIVE : CHANGED);
                if (!changed) return;
                wallpaper = shot;
                if (live) {
                    IslandWidgets.updateGlass(app, ids);
                    return;
                }
                // Kept for redraws after the app restarts (live frames are not worth writing out).
                try (FileOutputStream out = new FileOutputStream(new File(app.getFilesDir(), FILE))) {
                    shot.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                Log.d(TAG, "Widget glass: new wallpaper backdrop " + shot.getWidth() + "x" + shot.getHeight());
                IslandWidgets.updateAll(app, null);
            } catch (Exception e) {
                Log.w(TAG, "Widget glass capture failed: " + e.getMessage());
                ErrorLog.note(app, "widget.glass", e);
            } finally {
                capturing.set(false);
            }
        });
    }

    // Live glass: while the page with the widgets is on screen, capture and redraw the glass
    // Prefs.widgetLiveRate() times a second. On another home screen page it only checks once a
    // second whether they're back; it stops when the launcher is gone (app opened, screen off) and
    // starts again with the next home-screen event.
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private static AccessibilityService liveService;
    private static final Runnable LIVE_TICK = WidgetGlass::liveTick;

    private static void startLive(AccessibilityService s) {
        boolean running = liveService != null;
        liveService = s;
        if (ShellClient.current() == null) ShellClient.request(s, null);
        if (!running) {
            Log.d(TAG, "Widget glass: live on");
            MAIN.post(LIVE_TICK);
        }
    }

    static void stopLive() {
        if (liveService != null) Log.d(TAG, "Widget glass: live off");
        liveService = null;
        MAIN.removeCallbacks(LIVE_TICK);
    }

    private static void liveTick() {
        AccessibilityService s = liveService;
        if (s == null) return;
        if (!Prefs.widgetGlass(s) || !Prefs.widgetLive(s)
                || !s.getSystemService(android.os.PowerManager.class).isInteractive()) {
            stopLive();
            return;
        }
        boolean[] moved = new boolean[1];
        java.util.Set<Integer> ids = locate(s, moved);
        if (ids.isEmpty()) {
            if (launcherShown(s)) MAIN.postDelayed(LIVE_TICK, 1000);
            else stopLive();
            return;
        }
        IShellService shell = ShellClient.current();
        if (shell != null) capture(s, shell, ids, moved[0], true);
        MAIN.postDelayed(LIVE_TICK, 1000 / Prefs.widgetLiveRate(s));
    }

    /** The launcher is in an active, on-screen window (not covered by an app). */
    private static boolean launcherShown(AccessibilityService s) {
        String launcher = home(s);
        for (AccessibilityWindowInfo w : s.getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || !w.isActive()) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root != null && launcher.equals(String.valueOf(root.getPackageName()))) return true;
        }
        return false;
    }

    /**
     * On-screen bounds of this app's views in the launcher, by view ID name (visible ones only).
     * A walk, not findAccessibilityNodeInfosByViewId: that resolves the name in the launcher's own
     * resources, where a widget's IDs don't exist.
     */
    private static java.util.Map<String, List<Rect>> find(AccessibilityService s, String launcher) {
        java.util.Map<String, List<Rect>> out = new java.util.HashMap<>();
        String own = s.getPackageName();
        for (AccessibilityWindowInfo w : s.getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || !launcher.equals(String.valueOf(root.getPackageName()))) continue;
            java.util.ArrayDeque<AccessibilityNodeInfo> todo = new java.util.ArrayDeque<>();
            todo.add(root);
            while (!todo.isEmpty()) {
                AccessibilityNodeInfo n = todo.poll();
                String id = n.getViewIdResourceName();
                if (id != null && id.startsWith(own + ":id/widget_") && id.endsWith("_slots")) {
                    Rect r = new Rect();
                    n.getBoundsInScreen(r);
                    if (n.isVisibleToUser() && !r.isEmpty()) out.computeIfAbsent(id, k -> new ArrayList<>()).add(r);
                    continue; // nothing to find inside a widget's glass
                }
                for (int i = 0; i < n.getChildCount(); i++) {
                    AccessibilityNodeInfo child = n.getChild(i);
                    if (child != null) todo.add(child);
                }
            }
        }
        return out;
    }

    private static SharedPreferences store(Context c) {
        return c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    private static Bitmap wallpaper(Context c) {
        Bitmap w = wallpaper;
        if (w != null) return w;
        File f = new File(c.getFilesDir(), FILE);
        if (!f.exists()) return null;
        w = BitmapFactory.decodeFile(f.getPath());
        wallpaper = w;
        return w;
    }

    private static boolean differs(Bitmap a, Bitmap b, int threshold) {
        Bitmap x = Bitmap.createScaledBitmap(a, 8, 8, true), y = Bitmap.createScaledBitmap(b, 8, 8, true);
        long sum = 0;
        for (int i = 0; i < 64; i++) {
            int p = x.getPixel(i % 8, i / 8), q = y.getPixel(i % 8, i / 8);
            sum += Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255))
                    + Math.abs((p & 255) - (q & 255));
        }
        return sum / (64 * 3) >= threshold;
    }

    /** Where widget {@code id}'s glass sits on screen, or null when it has not been seen yet. */
    static Rect bounds(Context c, int id) {
        String flat = store(c).getString("b" + id, null);
        return flat == null ? null : Rect.unflattenFromString(flat);
    }

    /** Forgets widgets that were removed. */
    static void forget(Context c, int[] ids) {
        SharedPreferences.Editor e = store(c).edit();
        for (int id : ids) e.remove("b" + id);
        e.apply();
    }

    /**
     * The wallpaper behind {@code screen} seen through a {@code w}×{@code h} glass with corner
     * {@code radius}: blurred ({@code frost} 0..1), refracted at the edge and split into colours.
     * Null without a captured wallpaper or with liquid glass widgets off. Any thread.
     */
    static Bitmap backdrop(Context c, Rect screen, int w, int h, float radius, float frost) {
        if (screen == null || w <= 0 || h <= 0 || !Prefs.widgetGlass(c)) return null;
        Bitmap wp = wallpaper(c);
        if (wp == null) return null;
        Rect src = new Rect(Math.round(screen.left * SCALE), Math.round(screen.top * SCALE),
                Math.round(screen.right * SCALE), Math.round(screen.bottom * SCALE));
        if (!src.intersect(0, 0, wp.getWidth(), wp.getHeight())) return null;
        try {
            return lens(c, wp, src, w, h, radius, frost);
        } catch (RuntimeException e) {
            Log.w(TAG, "Widget glass render failed", e);
            ErrorLog.note(c, "widget.glass", e);
            return null;
        }
    }

    /** ClearPDF's lens with a free corner radius (widgets are rounded rectangles, not capsules). */
    private static final String LENS = String.join("\n",
            "uniform shader content;",
            "uniform float2 uSize;",
            "uniform float uRadius;",
            "uniform float uRefractionHeight;",
            "uniform float uRefractionAmount;",
            "uniform float uDepthEffect;",
            "uniform float uChromatic;",
            ClearPdfGlass.SDF,
            "float circleMap(float x) { return 1.0 - sqrt(1.0 - x * x); }",
            "half4 main(float2 coord) {",
            "    float2 halfSize = uSize * 0.5;",
            "    float2 p = coord - halfSize;",
            "    float radius = min(uRadius, min(halfSize.x, halfSize.y));",
            "    float sd = sdRoundedRect(p, halfSize, radius);",
            "    if (-sd >= uRefractionHeight) return content.eval(coord);",
            "    sd = min(sd, 0.0);",
            "    float d = circleMap(1.0 - -sd / uRefractionHeight) * -uRefractionAmount;",
            "    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));",
            "    float2 grad = normalize(gradSdRoundedRect(p, halfSize, gradRadius) + uDepthEffect * normalize(p + 1e-4));",
            "    float2 refracted = coord + d * grad;",
            "    float2 disp = d * grad * (uChromatic * (p.x * p.y) / (halfSize.x * halfSize.y));",
            "    half4 r = content.eval(refracted + disp);",
            "    half4 g = content.eval(refracted);",
            "    half4 b = content.eval(refracted - disp);",
            "    return half4(r.r, g.g, b.b, (r.a + g.a + b.a) / 3.0);",
            "}");

    private static Bitmap lens(Context c, Bitmap wp, Rect src, int w, int h, float radius, float frost) {
        float dp = c.getResources().getDisplayMetrics().density;
        RuntimeShader s = new RuntimeShader(LENS);
        s.setFloatUniform("uSize", w, h);
        s.setFloatUniform("uRadius", radius);
        s.setFloatUniform("uRefractionHeight", Math.min(Math.min(w, h) / 2f, 24 * dp));
        s.setFloatUniform("uRefractionAmount", 30 * dp * Prefs.pct(c, Prefs.GLASS_REFRACTION, 100));
        s.setFloatUniform("uDepthEffect", ClearPdfGlass.DEPTH_EFFECT);
        s.setFloatUniform("uChromatic", ClearPdfGlass.CHROMATIC_ABERRATION * Prefs.pct(c, Prefs.GLASS_DISPERSION, 100));
        RenderEffect vibrancy = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(ClearPdfGlass.vibrancyMatrix()));
        float blur = (3f + 22f * Math.max(0f, Math.min(1f, frost))) * dp;
        RenderEffect body = RenderEffect.createChainEffect(
                RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP), vibrancy);
        RenderNode node = new RenderNode("widget-glass");
        node.setPosition(0, 0, w, h);
        node.setRenderEffect(RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "content"), body));
        RecordingCanvas rc = node.beginRecording(w, h);
        rc.drawBitmap(wp, src, new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        node.endRecording();

        ImageReader reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
        HardwareRenderer renderer = new HardwareRenderer();
        try {
            renderer.setSurface(reader.getSurface());
            renderer.setContentRoot(node);
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw();
            Image image = reader.acquireNextImage();
            if (image == null) return null;
            try (HardwareBuffer hb = image.getHardwareBuffer()) {
                Bitmap hw = Bitmap.wrapHardwareBuffer(hb, wp.getColorSpace());
                if (hw == null) return null;
                Bitmap out = hw.copy(Bitmap.Config.ARGB_8888, false);
                hw.recycle();
                return out;
            } finally {
                image.close();
            }
        } finally {
            renderer.destroy();
            reader.close();
            node.discardDisplayList();
        }
    }
}
