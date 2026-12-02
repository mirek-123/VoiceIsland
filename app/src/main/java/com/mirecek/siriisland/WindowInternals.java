package com.mirecek.siriisland;

import android.util.Log;
import android.view.SurfaceControl;
import android.view.View;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

/**
 * The island window's internals, reached through HiddenApiBypass: its SurfaceControl, so the
 * backdrop capture can leave the island out, and Android's own background-blur drawable. Fails soft
 * (returns null) so a ROM that changes these internals only loses that glass.
 */
final class WindowInternals {
    private static final String TAG = "SiriIsland";

    private WindowInternals() {}

    private static Object viewRoot(View attached) throws Throwable {
        return HiddenApiBypass.invoke(View.class, attached, "getViewRootImpl");
    }

    static SurfaceControl surfaceControl(View attached) {
        try {
            Object root = viewRoot(attached);
            return root == null ? null : (SurfaceControl) HiddenApiBypass.invoke(root.getClass(), root, "getSurfaceControl");
        } catch (Throwable t) {
            Log.w(TAG, "No window SurfaceControl", t);
            return null;
        }
    }

    /**
     * ViewRootImpl#createBackgroundBlurDrawable (Android 12+, what Window#setBackgroundBlurRadius
     * uses): drawn in the window, it blurs whatever is behind the window inside its bounds, live,
     * in SurfaceFlinger. No capture, so no Shizuku.
     */
    static android.graphics.drawable.Drawable backgroundBlur(View attached) {
        try {
            Object root = viewRoot(attached);
            return root == null ? null : (android.graphics.drawable.Drawable)
                    HiddenApiBypass.invoke(root.getClass(), root, "createBackgroundBlurDrawable");
        } catch (Throwable t) {
            Log.w(TAG, "No background blur drawable", t);
            return null;
        }
    }

    /** BackgroundBlurDrawable#setBlurRadius; false if the call failed. */
    static boolean setBlurRadius(android.graphics.drawable.Drawable blur, int radius) {
        try {
            HiddenApiBypass.invoke(blur.getClass(), blur, "setBlurRadius", radius);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "setBlurRadius failed", t);
            return false;
        }
    }

    /** BackgroundBlurDrawable#setCornerRadius (all four corners); false if the call failed. */
    static boolean setCornerRadius(android.graphics.drawable.Drawable blur, float radius) {
        try {
            HiddenApiBypass.invoke(blur.getClass(), blur, "setCornerRadius", radius);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "setCornerRadius failed", t);
            return false;
        }
    }
}
