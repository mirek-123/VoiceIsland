package com.mirecek.siriisland;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;

/**
 * The picture on a preset card: a small copy of the preview island in that look. The wallpaper is
 * cropped around where the island sits, and the open bubble (the real squircle or orb, at its real
 * proportions) is drawn over it with the preset's frost, tint (the same tint model as the shaders),
 * vibrancy and brightness, the Siri colours as a glow strip across the middle, a two-sided specular
 * rim in the rim colour, the colour split of the dispersion and the soft shadow. A still
 * approximation (the real shaders need the live view); drawn once per page open or preset change.
 */
final class PresetArt {
    private PresetArt() {}

    /** Open bubble height as a fraction of the card picture's height. */
    private static final float BUBBLE_HEIGHT = 0.74f;
    /** Where the preview island sits on the preview wallpaper, as fractions of its width (see IslandLayout). */
    private static final float ISLAND_W = 0.44f, ORB_W = 0.31f, ISLAND_TOP = 0.01f, ORB_TOP = 0.04f;

    /** @param backdrop the text-free preview wallpaper (PreviewHeader.artWallpaper), or null for a flat dark card */
    static Bitmap render(Context c, Bitmap backdrop, int[] v, int w, int h) {
        float dp = c.getResources().getDisplayMetrics().density;
        boolean orb = Prefs.orb(c);
        boolean light = !Prefs.night(c);
        float aspect = IslandView.aspect(orb);

        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);

        float bh = h * BUBBLE_HEIGHT, bw = bh / aspect;
        if (bw > w * 0.92f) { bw = w * 0.92f; bh = bw * aspect; }
        RectF bub = new RectF((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f);
        Path shape = new Path();
        IslandView.squircle(shape, bub.left, bub.top, bw, bh, orb ? 2f : 2.4f);

        Rect src = backdrop != null ? crop(backdrop, w, h, bw, orb, aspect) : null;
        RectF all = new RectF(0, 0, w, h);
        if (backdrop != null) cv.drawBitmap(backdrop, src, all, new Paint(Paint.FILTER_BITMAP_FLAG));
        else cv.drawColor(0xFF1C1C1E);

        float frost = v[0] / 100f, tint = v[1] / 100f, vibrancy = v[5] / 100f, brightness = v[6] / 100f;
        float rim = v[4] / 100f, split = v[3] / 100f, shadow = v[8] / 100f, fill = v[13] / 100f, haze = v[14] / 100f;
        float[] t = Themes.strandsColors(Prefs.theme(c));

        // Soft shadow under the bubble.
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        sh.setColor(Color.argb(clamp255(115 * shadow), 0, 0, 0));
        sh.setMaskFilter(new BlurMaskFilter(Math.max(1f, 5 * dp), BlurMaskFilter.Blur.NORMAL));
        cv.save();
        cv.translate(0, 3 * dp);
        cv.drawPath(shape, sh);
        cv.restore();

        // The dark outline just outside the glass.
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(2f * dp);
        edge.setColor(Color.argb(light ? 90 : 76, 0, 0, 0));
        cv.drawPath(shape, edge);

        cv.save();
        cv.clipPath(shape);

        // The backdrop through the glass: blurred by frost, then vibrancy and brightness.
        if (backdrop != null) {
            int down = Math.max(1, Math.round(1 + frost * 14));
            Bitmap small = down == 1 ? null : blurSource(backdrop, src, Math.max(1, w / down), Math.max(1, h / down));
            ColorMatrix m = new ColorMatrix();
            m.setSaturation(vibrancy);
            float shift = 255f * 0.5f * brightness;
            float[] a = m.getArray();
            a[4] += shift; a[9] += shift; a[14] += shift;
            Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
            bp.setColorFilter(new ColorMatrixColorFilter(m));
            // A hair of magnification, as the lens has.
            cv.scale(1.05f, 1.05f, w / 2f, h / 2f);
            if (small != null) cv.drawBitmap(small, null, all, bp);
            else cv.drawBitmap(backdrop, src, all, bp);
            cv.scale(1f / 1.05f, 1f / 1.05f, w / 2f, h / 2f);
            if (small != null) small.recycle();
        }

        // Body: the glass body (near-black, or white on the light orb) tinted by the tint colour,
        // never replaced by it; the same blend as StrandsLight.orbShade.
        boolean tinted = v[10] != 0;
        float ta = tinted ? GlassProfile.tintK(tint) : 0f;
        float[] tc = {Color.red(v[10]) / 255f, Color.green(v[10]) / 255f, Color.blue(v[10]) / 255f};
        int[] rgb = new int[3];
        // Frosted glass is milky: a lighter body that lets the blurred wallpaper through (StrandsLight.orbShade).
        float[] milk = {0.62f, 0.66f, 0.74f};
        for (int i = 0; i < 3; i++) {
            float dark = lerp(tinted ? 0.04f : 0f, milk[i], 0.55f * frost);
            float body = light ? lerp(0.93f, tc[i], ta * 0.6f) : lerp(dark, tc[i] * 0.45f, ta);
            rgb[i] = Math.round(255 * body);
        }
        Paint bodyP = new Paint(Paint.ANTI_ALIAS_FLAG);
        bodyP.setColor(Color.rgb(rgb[0], rgb[1], rgb[2]));
        // The picture lets more of the wallpaper through than the live glass, so frost, vibrancy and brightness read.
        float cover = (GlassProfile.bodyAlpha(tint) - GlassProfile.BODY_CLEAR) / (GlassProfile.BODY_MAX - GlassProfile.BODY_CLEAR);
        bodyP.setAlpha(clamp255(255 * (0.4f + 0.55f * Math.max(0f, Math.min(1f, cover))) * (1f - 0.5f * frost)));
        cv.drawPath(shape, bodyP);

        // Camera patch at the top, as on the real island: the light-orb patch (smaller, softer) once the
        // body is light, picked from the body's luminance like IslandView.drawCameraPatch.
        float lum = 0.2126f * rgb[0] / 255f + 0.7152f * rgb[1] / 255f + 0.0722f * rgb[2] / 255f;
        float patchLight = IslandView.smoothstep(0.35f, 0.6f, lum);
        float cr = bh * lerp(0.17f, 0.1f, patchLight);
        Paint cam = new Paint(Paint.ANTI_ALIAS_FLAG);
        cam.setShader(new RadialGradient(bub.centerX(), bub.top + bh * 0.15f, cr,
                new int[]{0xF0000000, 0xB0000000, 0x00000000}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        cam.setAlpha(clamp255(lerp(255f, 190f, patchLight)));
        cv.drawCircle(bub.centerX(), bub.top + bh * 0.15f, cr, cam);

        // The Siri strands as a glow strip across the middle: blue, cyan, white, orange from left to right.
        float gy = bub.centerY() + bh * 0.12f;
        float gx0 = bub.centerX() - bw * 0.40f, gx1 = bub.centerX() + bw * 0.40f;
        int[] ribbon = {rgb(t, 5), rgb(t, 4), mixWhite(rgb(t, 3), 0.5f), rgb(t, 1), rgb(t, 0)};
        float[] pos = {0f, 0.28f, 0.5f, 0.78f, 1f};
        Paint strip = new Paint(Paint.ANTI_ALIAS_FLAG);
        strip.setShader(new LinearGradient(gx0, 0, gx1, 0, ribbon, pos, Shader.TileMode.CLAMP));
        float g = Math.min(2f, fill);
        strip.setAlpha(clamp255(150 * g));
        strip.setMaskFilter(new BlurMaskFilter(Math.max(1f, 4 * dp), BlurMaskFilter.Blur.NORMAL));
        cv.drawOval(new RectF(gx0, gy - bh * 0.09f, gx1, gy + bh * 0.09f), strip);
        strip.setAlpha(clamp255(255 * Math.min(1f, g)));
        strip.setMaskFilter(new BlurMaskFilter(Math.max(1f, 1.2f * dp), BlurMaskFilter.Blur.NORMAL));
        cv.drawOval(new RectF(gx0 + bw * 0.1f, gy - bh * 0.035f, gx1 - bw * 0.1f, gy + bh * 0.035f), strip);
        Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
        core.setColor(Color.WHITE);
        core.setAlpha(clamp255(230 * Math.min(1f, g)));
        core.setMaskFilter(new BlurMaskFilter(Math.max(1f, 1.5f * dp), BlurMaskFilter.Blur.NORMAL));
        cv.drawOval(new RectF(bub.centerX() - bw * 0.22f, gy - bh * 0.016f, bub.centerX() + bw * 0.22f, gy + bh * 0.016f), core);

        // Haze: milky light along the rim, stronger with the Haze setting.
        Paint hz = new Paint(Paint.ANTI_ALIAS_FLAG);
        hz.setStyle(Paint.Style.STROKE);
        hz.setStrokeWidth(5 * dp);
        hz.setColor(Color.argb(clamp255(40 * haze * Math.max(rim, 0.3f)), 255, 255, 255));
        hz.setMaskFilter(new BlurMaskFilter(Math.max(1f, 4 * dp), BlurMaskFilter.Blur.NORMAL));
        cv.drawPath(shape, hz);

        // Colour split, as on the island: a soft fringe all round the rim (red just outside, blue just inside),
        // or with Corner rainbow ClearPDF's prism fringes on the four diagonals only; growing with the dispersion.
        if (Prefs.cornerRainbow(c)) {
            float fringe = Math.max(0f, Math.min(0.8f, split * 0.4f));
            if (fringe > 0.02f) {
                Paint fr = new Paint(Paint.ANTI_ALIAS_FLAG);
                fr.setStyle(Paint.Style.STROKE);
                fr.setStrokeWidth(1.6f * dp);
                fr.setMaskFilter(new BlurMaskFilter(Math.max(1f, 0.7f * dp), BlurMaskFilter.Blur.NORMAL));
                float off = 1.2f * dp * Math.min(2f, split);
                int[] fringeRgb = {Color.rgb(255, 80, 40), Color.rgb(255, 220, 40), Color.rgb(60, 230, 255), Color.rgb(150, 70, 255)};
                float[] shift = {1f, 0.35f, -0.35f, -1f};
                float[] stops = {0f, 0.125f, 0.25f, 0.375f, 0.5f, 0.625f, 0.75f, 0.875f, 1f};
                for (int i = 0; i < fringeRgb.length; i++) {
                    int on = clamp255(255 * fringe) << 24 | (fringeRgb[i] & 0xFFFFFF);
                    int off0 = fringeRgb[i] & 0xFFFFFF;
                    fr.setShader(new SweepGradient(bub.centerX(), bub.centerY(),
                            new int[]{off0, on, off0, on, off0, on, off0, on, off0}, stops));
                    cv.save();
                    cv.scale(1f + shift[i] * off / (bw / 2f), 1f + shift[i] * off / (bh / 2f), bub.centerX(), bub.centerY());
                    cv.drawPath(shape, fr);
                    cv.restore();
                }
            }
        } else {
            float fringe = Math.max(0f, Math.min(0.7f, split * 0.3f));
            if (fringe > 0.02f) {
                Paint fr = new Paint(Paint.ANTI_ALIAS_FLAG);
                fr.setStyle(Paint.Style.STROKE);
                fr.setStrokeWidth(1.4f * dp);
                fr.setMaskFilter(new BlurMaskFilter(Math.max(1f, 0.9f * dp), BlurMaskFilter.Blur.NORMAL));
                float off = 0.9f * dp * Math.min(2f, split);
                int[] fringeRgb = {Color.rgb(255, 70, 60), Color.rgb(90, 255, 120), Color.rgb(70, 110, 255)};
                float[] shift = {1f, 0f, -1f};
                for (int i = 0; i < fringeRgb.length; i++) {
                    fr.setColor(fringeRgb[i]);
                    fr.setAlpha(clamp255(255 * fringe * (i == 1 ? 0.5f : 1f)));
                    cv.save();
                    cv.scale(1f + shift[i] * off / (bw / 2f), 1f + shift[i] * off / (bh / 2f), bub.centerX(), bub.centerY());
                    cv.drawPath(shape, fr);
                    cv.restore();
                }
            }
        }
        cv.restore();

        // Two-sided specular hairline: bright at the key light (top left), weaker opposite.
        int rimRgb = v[11] != 0 ? v[11] & 0xFFFFFF : 0xFFFFFF;
        int hi = clamp255(255 * Math.min(1f, 0.95f * rim));
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeWidth(1.2f * dp);
        sp.setShader(new LinearGradient(bub.left, bub.top, bub.right, bub.bottom,
                new int[]{hi << 24 | rimRgb, (hi / 8) << 24 | rimRgb, (hi / 3) << 24 | rimRgb},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        Path inner = new Path();
        IslandView.squircle(inner, bub.left + 0.6f * dp, bub.top + 0.6f * dp, bw - 1.2f * dp, bh - 1.2f * dp, orb ? 2f : 2.4f);
        cv.drawPath(inner, sp);
        return out;
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private static int clamp255(float x) { return Math.max(0, Math.min(255, Math.round(x))); }

    /** Colour role {@code i} of Themes.strandsColors as opaque ARGB. */
    private static int rgb(float[] t, int i) {
        return Color.rgb(clamp255(255 * t[i * 3]), clamp255(255 * t[i * 3 + 1]), clamp255(255 * t[i * 3 + 2]));
    }

    private static int mixWhite(int c, float k) {
        return Color.rgb(Math.round(lerp(Color.red(c), 255, k)), Math.round(lerp(Color.green(c), 255, k)),
                Math.round(lerp(Color.blue(c), 255, k)));
    }

    /**
     * The part of the wallpaper around where the island sits, at the scale the bubble has on the
     * card (the island is ISLAND_W of the wallpaper's width and the bubble bw of the card's).
     */
    private static Rect crop(Bitmap b, int w, int h, float bw, boolean orb, float aspect) {
        int bmW = b.getWidth(), bmH = b.getHeight();
        float islandW = (orb ? ORB_W : ISLAND_W) * bmW;
        float cw = islandW * w / bw, ch = cw * h / w;
        if (ch > bmH) { ch = bmH; cw = ch * w / h; }
        if (cw > bmW) { cw = bmW; ch = cw * h / w; }
        float centreY = (orb ? ORB_TOP : ISLAND_TOP) * bmW + islandW * aspect / 2f;
        int l = Math.round((bmW - cw) / 2f);
        int t = Math.round(Math.max(0f, Math.min(bmH - ch, centreY - ch / 2f)));
        return new Rect(l, t, l + Math.max(1, Math.round(cw)), t + Math.max(1, Math.round(ch)));
    }

    /** The cropped area scaled to w x h; always a new bitmap (never the wallpaper itself), so it can be recycled. */
    private static Bitmap blurSource(Bitmap wallpaper, Rect crop, int w, int h) {
        Bitmap area = Bitmap.createBitmap(wallpaper, crop.left, crop.top, crop.width(), crop.height());
        Bitmap s = Bitmap.createScaledBitmap(area, w, h, true);
        if (area != wallpaper && area != s) area.recycle();
        return s == wallpaper ? Bitmap.createBitmap(s) : s;
    }
}
