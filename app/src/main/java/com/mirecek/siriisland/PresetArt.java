package com.mirecek.siriisland;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

/**
 * The picture on a preset card: the preview wallpaper with a small glass pill drawn in that
 * preset's frost, tint, colours, vibrancy, brightness, rim and shadow. A still approximation of the
 * island (the real shaders need the live view); drawn once per page open or preset change.
 */
final class PresetArt {
    private PresetArt() {}

    static Bitmap render(Context c, Bitmap wallpaper, int[] v, int w, int h) {
        float dp = c.getResources().getDisplayMetrics().density;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint wp = new Paint(Paint.FILTER_BITMAP_FLAG);
        Rect src = wallpaper != null ? centreCrop(wallpaper, w, h) : null;
        if (wallpaper != null) cv.drawBitmap(wallpaper, src, new RectF(0, 0, w, h), wp);
        else cv.drawColor(0xFF1C1C1E);

        float pw = w * 0.72f, ph = h * 0.36f;
        RectF pill = new RectF((w - pw) / 2f, (h - ph) / 2f, (w + pw) / 2f, (h + ph) / 2f);
        float r = ph / 2f;

        // Shadow (v[8] = Shadow %).
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        sh.setColor(Color.argb(Math.round(70 * v[8] / 100f), 0, 0, 0));
        sh.setMaskFilter(new BlurMaskFilter(6 * dp, BlurMaskFilter.Blur.NORMAL));
        cv.drawRoundRect(new RectF(pill.left, pill.top + 3 * dp, pill.right, pill.bottom + 3 * dp), r, r, sh);

        // Backdrop through the glass: blurred by frost (v[0]), vibrancy (v[5]) and brightness (v[6]).
        if (wallpaper != null) {
            int down = Math.max(1, Math.round(1 + v[0] / 100f * 10));
            // Frost 0 draws the source directly; otherwise a down-scaled copy of the cropped area is the blur.
            Bitmap small = down == 1 ? null : blurSource(wallpaper, src, Math.max(1, w / down), Math.max(1, h / down));
            ColorMatrix m = new ColorMatrix();
            m.setSaturation(v[5] / 100f);
            float shift = 255f * 0.5f * v[6] / 100f;
            float[] a = m.getArray();
            a[4] += shift; a[9] += shift; a[14] += shift;
            Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
            bp.setColorFilter(new ColorMatrixColorFilter(m));
            cv.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(pill, r, r, android.graphics.Path.Direction.CW);
            cv.clipPath(clip);
            if (small != null) cv.drawBitmap(small, null, new RectF(0, 0, w, h), bp);
            else cv.drawBitmap(wallpaper, src, new RectF(0, 0, w, h), bp);
            cv.restore();
            if (small != null) small.recycle();
        }

        // Body: tint colour (v[10], 0 = the dark body) at the Glass tint strength (v[1]).
        int body = v[10] != 0 ? v[10] : 0xFF0A0A0C;
        float alpha = GlassProfile.bodyAlpha(v[1] / 100f);
        Paint bodyP = new Paint(Paint.ANTI_ALIAS_FLAG);
        bodyP.setColor(body);
        bodyP.setAlpha(Math.round(255 * Math.min(1f, alpha)));
        cv.drawRoundRect(pill, r, r, bodyP);

        // Rim: rim colour (v[11], 0 = white) at Rim strength (v[4]).
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(1.2f * dp);
        rim.setColor(v[11] != 0 ? v[11] : Color.WHITE);
        rim.setAlpha(Math.round(Math.min(255f, 150f * v[4] / 100f)));
        cv.drawRoundRect(pill, r, r, rim);
        return out;
    }

    /** The largest centred rectangle of the wallpaper with the aspect ratio of w x h. */
    private static Rect centreCrop(Bitmap b, int w, int h) {
        int bw = b.getWidth(), bh = b.getHeight();
        int cw = bw, ch = bh;
        if ((long) bw * h > (long) bh * w) cw = Math.max(1, Math.round(bh * (float) w / h));
        else ch = Math.max(1, Math.round(bw * (float) h / w));
        int l = (bw - cw) / 2, t = (bh - ch) / 2;
        return new Rect(l, t, l + cw, t + ch);
    }

    /** The cropped area scaled to w x h; always a new bitmap (never the wallpaper itself), so it can be recycled. */
    private static Bitmap blurSource(Bitmap wallpaper, Rect crop, int w, int h) {
        Bitmap area = Bitmap.createBitmap(wallpaper, crop.left, crop.top, crop.width(), crop.height());
        Bitmap s = Bitmap.createScaledBitmap(area, w, h, true);
        if (area != wallpaper && area != s) area.recycle();
        return s == wallpaper ? Bitmap.createBitmap(s) : s;
    }
}
