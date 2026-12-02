package com.mirecek.siriisland;

import android.content.Context;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.DisplayCutout;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

/**
 * Where the island sits on this phone, in screen pixels: the camera punch-hole it grows out of and
 * its expanded size. The overlay ({@link SiriAccessibilityService}) and the settings preview
 * ({@link PreviewHeader}) both use it, so the preview is the real bubble at the real size.
 */
final class IslandLayout {
    /** Punch-hole centre and diameter; {@code hasCamera} false when the display reports none. */
    float cx, cy, hole;
    boolean hasCamera;
    /** Expanded island: width, height and top edge. */
    float w, h, top;
    int screenW, screenH;

    static IslandLayout measure(Context c) {
        IslandLayout l = new IslandLayout();
        WindowMetrics metrics = c.getSystemService(WindowManager.class).getCurrentWindowMetrics();
        Rect bounds = metrics.getBounds();
        float dp = c.getResources().getDisplayMetrics().density;
        WindowInsets insets = metrics.getWindowInsets();
        DisplayCutout cutout = insets.getDisplayCutout();
        l.screenW = bounds.width();
        l.screenH = bounds.height();

        l.cx = bounds.width() / 2f;
        float statusBar = insets.getInsets(WindowInsets.Type.statusBars()).top;
        l.cy = statusBar > 0 ? statusBar / 2f : 14 * dp;
        l.hole = Math.max(18 * dp, statusBar * 0.55f);
        if (cutout != null) {
            for (Rect r : cutout.getBoundingRects()) {
                if (r.top <= 0 && r.width() < bounds.width() / 2) {
                    RectF lens = lensBounds(cutout, r);
                    if (lens != null) {
                        // The real punch-hole shape: the bounding rect can be far larger than the lens.
                        l.cx = lens.centerX();
                        l.cy = lens.centerY();
                        l.hole = Math.min(Math.min(lens.width(), lens.height()), 40 * dp);
                    } else {
                        l.cx = r.exactCenterX();
                        l.cy = r.exactCenterY();
                        l.hole = Math.min(Math.min(r.width(), r.height()), 40 * dp);
                    }
                    l.hasCamera = true;
                    break;
                }
            }
        }

        float scale = Prefs.scale(c);
        boolean orb = Prefs.orb(c);
        float screen = Math.min(bounds.width(), bounds.height());
        // iOS 27 iPhone orb (research §6.1): 0.42 of the screen width, top flush with the top of the
        // screen (0.009 W below it), the camera sitting inside the dark cap.
        l.w = screen * (orb ? 0.30f : 0.42f) * scale;
        l.h = l.w * IslandView.aspect(orb);
        l.top = orb ? Math.max(2 * dp, l.cy - l.hole / 2f - 4 * dp + Prefs.offsetDp(c) * dp)
                : Math.max(0f, screen * 0.009f + Prefs.offsetDp(c) * dp);
        return l;
    }

    /**
     * Bounds of the cutout's real shape inside the bounding rect {@code r} (the rect can be much larger
     * than the lens), or null when the display reports no usable cutout path.
     */
    private static RectF lensBounds(DisplayCutout cutout, Rect r) {
        Path shape = cutout.getCutoutPath();
        if (shape == null || shape.isEmpty()) return null;
        Path inside = new Path(shape);
        Path rect = new Path();
        rect.addRect(new RectF(r), Path.Direction.CW);
        if (!inside.op(rect, Path.Op.INTERSECT) || inside.isEmpty()) return null;
        RectF b = new RectF();
        inside.computeBounds(b, true);
        return b.isEmpty() ? null : b;
    }
}
