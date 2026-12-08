package com.mirecek.siriisland;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;

import java.util.Arrays;

/**
 * Draws the Siri island: the React Bits Strands orb ({@link StrandsGlassShader}) or the optional 3D
 * glass ({@link FluidLensShader}), morphing out of the camera punch-hole (progress 0) into the
 * expanded island or orb (progress 1). Layers: shadow, glass (refracted wallpaper, body, light,
 * rim), camera patch, glow inside and below. Geometry is in this view's pixels.
 * Spec: docs/superpowers/specs/2026-11-17-strands-bubble-design.md.
 */
final class IslandView extends View {
    interface LevelSource {
        /** Current voice energy, 0..1. Called once per frame, before the other methods. */
        float level();

        /** Energy of bass, low-mid, high-mid and treble, 0..1. */
        default void bands(float[] out) {
            float l = level();
            for (int i = 0; i < 4; i++) out[i] = l;
        }

        /** Xiao Ai stopped listening and has not answered yet. */
        default boolean thinking() { return false; }
    }

    /** Expanded height / width: island 0.755, orb round. */
    static float aspect(boolean orb) { return orb ? 1f : 0.755f; }

    private static final String TAG = "SiriIsland";
    /** Glow level of the default slider position (Prefs.glow with 35 % = 0.7) = Strands glow 1. */
    private static final float DEFAULT_GLOW = 0.7f;
    /** Ease-out for open, close and the close fade (no overshoot). */
    private static final PathInterpolator EASE_OUT = new PathInterpolator(0.23f, 1f, 0.32f, 1f);
    /** CSS {@code ease}: the Reduce Motion fades and the light crossfade. */
    private static final PathInterpolator EASE = new PathInterpolator(0.25f, 0.1f, 0.25f, 1f);
    /** React Bits Strands' intro curve. */
    private static final android.animation.TimeInterpolator INTRO_EASE = StrandsMotion::introEase;

    /** Bound as {@code content} where a shader instance never samples it. */
    private final BitmapShader noContent = new BitmapShader(
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
    private final RuntimeShader lensEffect = new RuntimeShader(StrandsGlassShader.SOURCE);
    private final RuntimeShader lensSolid = new RuntimeShader(StrandsGlassShader.SOURCE);
    private final RuntimeShader lightOnly = new RuntimeShader(StrandsGlassShader.SOURCE);
    /** Compiled on first use of 3D glass. */
    private RuntimeShader fluidEffect;
    private RuntimeShader fluidSolid;
    /** ClearPDF Glass (ClearPdfGlass), compiled on first use. */
    private RuntimeShader cpLens;
    private RuntimeShader cpHighlight;
    private RenderEffect cpVibrancy;
    private final BlurCache cpBlur = new BlurCache(Shader.TileMode.CLAMP);
    private final Paint cpBodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cpLightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cpHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix cpHighlightMatrix = new Matrix();

    private final Paint solidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bloomLayerPaint = new Paint();
    private final Paint bloomBelowPaint = new Paint();
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RenderNode glassNode = new RenderNode("SiriGlass");
    private final RenderNode bloomNode = new RenderNode("SiriBloom");
    private final RenderNode bloomBelowNode = new RenderNode("SiriBloomBelow");
    private final Path path = new Path();
    private final float dp;

    private float holeCx, holeCy, holeD;
    private boolean hasCamera;
    private float expandedW, expandedH, expandedTop;
    private float progress;
    private LevelSource levelSource;
    private ValueAnimator morphAnim;
    private long lastFrameMs;

    // Look (applyLook).
    private final float[] colors = new float[21];
    private final float[] theme = new float[12];
    private float spectral = 1f;
    private boolean strands = true;
    /** Classic style for WaveStyles: 0 prism, 1 classic, 2 bubble, 3 iOS 27. */
    private float style = 3f;
    private boolean orb;
    private float wavy = 1f;
    /** Strands reaction slider (Prefs.STRANDS_REACTION): scales the voice that drives the Strands wave. */
    private float reaction = 1f;
    /** React Bits Strands props from the settings (applyLook); 1 = the React Bits default. */
    private float sCount = 3f, sAmplitude = 1f, sSpread = 1f, sThickness = 1f, sTaper = 1f;
    private float sIntensity = 1f, sSaturation = 1f, sHue, sSpeed = 1f, sEnergy = StrandsMotion.REST;
    private float refraction = GlassProfile.REFRACTION, dispersion = GlassProfile.DISPERSION, rim = GlassProfile.RIM;
    /** Glass colours, rgba 0..1; alpha 0 = Auto. */
    private final float[] tintColor = new float[4];
    private final float[] rimColor = new float[4];
    /** Light direction rotation from TiltLight, radians; 0 = the fixed light. */
    private float lightRot;
    private float strandsCurve = 0.5f, strandsFill = 1f, strandsHaze = 1f;
    private float g3dIor = 1f, g3dThick = 1f, g3dReflect = 1f;
    private float cpdfHeight = 1f, cpdfDepth = ClearPdfGlass.DEPTH_EFFECT, cpdfWidth = 1f;
    /** Glass extras (applyLook): edge band width and shadow strength, 1 = default. */
    private float edge = 1f, shadowK = 1f;
    /** Vibrancy and brightness of the wallpaper seen through the glass, baked into bitmapPaint. */
    private final android.graphics.ColorMatrix backdropMatrix = new android.graphics.ColorMatrix();
    private boolean stretchReact = true;
    /** Jelly reaction: Strands' lean toward the pull, stretch 0..1, and its click burst. */
    private final float[] lean = new float[2];
    private float stretch, burst;
    private static final float LEAN_TAU_S = 0.12f;
    private static final float BURST_TAU_S = 0.45f;
    private float glow = DEFAULT_GLOW;
    private boolean thinkingAnim = true;
    private boolean liquid = true;
    private boolean glass3d;
    private boolean clearPdf;
    /** iOS 27 glass (Ios27GlassShader); {@link #ios27Look} is false while the frame budget has fallen back. */
    private boolean ios27;
    private boolean ios27Look;
    private float ios27Tinted = GlassPresets.IOS27_TINTED_DEFAULT / 100f;
    private RuntimeShader ios27Effect, ios27Solid;
    private RenderEffect ios27Saturate, ios27Diffuse;
    private float ios27DiffuseRadius = -1f;
    /** uTouch: xy island-local touch point in the shader's (un-jellied) space, z glow. */
    private final float[] touchUniform = new float[4];
    /** Finger position in this view's pixels, mapped through the jelly at draw time. */
    private final float[] touchPt = new float[2];
    private boolean ios27ForcedFrost;
    /** Tab glass (ClearPDF's pressed tab-bar blob, drawTab): its options, and its shaders compiled on first use. */
    private boolean tabGlass;
    private float tabLens = 1f, tabShadow = 1f, tabGlow = 1f, tabBodyA = ClearPdfGlass.tabBodyAlpha(0f, 0f);
    private RuntimeShader tabFinish;
    private android.graphics.RadialGradient tabGlowShader;
    private final Paint tabFinishPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tabGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix tabGlowMatrix = new Matrix();
    private final float[] tmpPt = new float[2];
    private long touchReleasedMs = -1;
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Bounce strength (Prefs.bounce): 0 no jiggle, 1 the original spring, 2 very springy. */
    private float bounce = 1f;
    /** Open bounce (Prefs.openBounce): 0 the plain ease-out open, 1 a clear overshoot, 2 very springy. */
    private float openBounce;
    /** ClearPDF colour aberration (Prefs.CLEARPDF_ABERRATION) and its press swell / velocity squash (Prefs.BOUNCE_STYLE). */
    private boolean clearPdfAberration, clearPdfBounce = true;
    /** Finger glint on (Prefs.islandGlint) and its fade 0..1: up while the bubble is grabbed, down after the release. */
    private boolean glintOn;
    private float glintAmt;
    private static final long GLINT_IN_MS = 150;
    private static final long GLINT_OUT_MS = 250;
    /**
     * The glint's peak light (25 %, added, so the glass brightens under the finger without turning milky)
     * and radius (0.55 x the island's height: a spot under the finger, not a wash over the island).
     */
    private static final float GLINT_ALPHA = 0.25f;
    private static final float GLINT_RADIUS = 0.55f;
    /** The rim nearest the finger brightens by this white (50 %) within 0.9 x the island's height. */
    private static final float GLINT_RIM_ALPHA = 0.5f;
    private static final float GLINT_RIM_RADIUS = 0.9f;
    private static final float GLINT_RIM_WIDTH_DP = 3f;
    private final Paint glintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glintRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix glintMatrix = new Matrix();
    private android.graphics.RadialGradient glintShader, glintRimShader;
    private float cpBody = ClearPdfGlass.bodyAlpha(0f);
    private boolean reduceMotion;
    private float frost;
    private float body = GlassProfile.BODY_CLEAR;
    /** How strongly the tint colour tints the glass (GlassProfile.tintK of Glass tint). */
    private float tintK = GlassProfile.tintK(0f);
    /** Eased value the shader and patch see. */
    private float light;
    /** Light crossfade: restarts from the current value on each target change, eased the same way both directions. */
    private float lightFrom, lightTo, lightU = 1f;
    private float lightTarget;
    private boolean lightSet;

    // Motion.
    private final StrandsMotion motion = new StrandsMotion();
    private final float[] motionVec = new float[3];
    private final float[] bands = new float[4];
    private float intro;
    private float introFrom, introTo;
    private long introStartMs, introMs;
    private android.animation.TimeInterpolator introInterp = INTRO_EASE;
    private Runnable introDone;
    private Runnable postedIntroDone;
    private boolean introPending;
    private float pulse;
    private float thinkT;
    /** Thinking layer (StrandsLight.thinkGlow): eased 0..1 amount and its own clock in seconds. */
    private float thinkAmt, thinkClock;
    private static final float THINK_FADE_S = 0.25f;
    /** Reduce Motion: the comets drift instead of orbiting. */
    private static final float THINK_CLOCK_REDUCED = 0.35f;
    /** Strands' click pulse spring {x, v} (StrandsMotion.stepClick); swells the orb by PULSE_SWELL × x. */
    private final float[] click = new float[2];
    /** Strands' hover (grab) energy, eased 0.25 s in and 0.6 s out like its pointer hover. */
    private float hover;
    private static final float PULSE_RELEASE_S = 0.15f;

    // Backdrop.
    private Bitmap backdrop;
    private final Rect backdropRect = new Rect();
    /** Reused destination of the backdrop draw. */
    private final Rect backdropDst = new Rect();
    private final BlurCache frostBlur = new BlurCache(Shader.TileMode.CLAMP);
    private final BlurCache bloomBlur = new BlurCache(Shader.TileMode.DECAL);
    private final BlurCache bloomBelowBlur = new BlurCache(Shader.TileMode.DECAL);

    /** A blur RenderEffect rebuilt only when its radius changes. */
    private static final class BlurCache {
        private final Shader.TileMode mode;
        private float radius = -1f;
        private RenderEffect effect;

        BlurCache(Shader.TileMode mode) { this.mode = mode; }

        RenderEffect get(float r) {
            if (effect == null || r != radius) {
                effect = RenderEffect.createBlurEffect(r, r, mode);
                radius = r;
            }
            return effect;
        }
    }
    private boolean backdropDirty;

    // 3D glass frame budget (spec §1.2).
    private final FrameBudget budget = new FrameBudget();
    private boolean budgetPosted;
    private final Choreographer.FrameCallback budgetTick = new Choreographer.FrameCallback() {
        @Override public void doFrame(long nanos) {
            budgetPosted = false;
            if (!(glass3d || ios27 || tabGlass) || budget.tripped() || !isAttachedToWindow()) return;
            if (budget.frame(nanos)) {
                Log.w(TAG, "Glass is over the frame budget; using the Strands lens until the bubble closes");
                invalidate();
                return;
            }
            budgetPosted = true;
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    IslandView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        bloomPaint.setShader(lightOnly);
        bloomLayerPaint.setBlendMode(BlendMode.SCREEN);
        bloomBelowPaint.setBlendMode(BlendMode.SCREEN);
        shadowPaint.setColor(Color.BLACK);
        shadowPaint.setMaskFilter(new BlurMaskFilter(GlassProfile.SHADOW_SIGMA_DP * dp, BlurMaskFilter.Blur.NORMAL));
        edgePaint.setStyle(Paint.Style.STROKE);
        lensSolid.setInputShader("content", noContent);
        lightOnly.setInputShader("content", noContent);
        setTheme(Themes.ALL[0]);
    }

    void setTheme(Themes.Theme t) {
        for (int i = 0; i < 4; i++) {
            int c = t.colors[i];
            theme[i * 3] = ((c >> 16) & 255) / 255f;
            theme[i * 3 + 1] = ((c >> 8) & 255) / 255f;
            theme[i * 3 + 2] = (c & 255) / 255f;
        }
        System.arraycopy(Themes.strandsColors(t), 0, colors, 0, colors.length);
        spectral = t.spectral ? 1f : 0f;
        invalidate();
    }

    /** Applies every look and glass setting, the system dark mode and Reduce Motion. */
    void applyLook(Context c) {
        setTheme(Prefs.theme(c));
        String st = Prefs.waveStyle(c);
        strands = !Prefs.STYLE_IOS27.equals(st) && !Prefs.STYLE_BUBBLE.equals(st)
                && !Prefs.STYLE_PRISM.equals(st) && !Prefs.STYLE_CLASSIC.equals(st);
        style = Prefs.STYLE_PRISM.equals(st) ? 0f : Prefs.STYLE_CLASSIC.equals(st) ? 1f
                : Prefs.STYLE_BUBBLE.equals(st) ? 2f : 3f;
        orb = Prefs.orb(c);
        wavy = Prefs.waviness(c);
        reaction = Prefs.strandsReaction(c);
        sCount = Prefs.strandsCount(c);
        sAmplitude = Prefs.pct(c, Prefs.STRANDS_AMPLITUDE, 100);
        sSpread = Prefs.pct(c, Prefs.STRANDS_SPREAD, 100);
        sThickness = Prefs.pct(c, Prefs.STRANDS_THICKNESS, 100);
        sTaper = Math.max(0.05f, Prefs.pct(c, Prefs.STRANDS_TAPER, 100));
        sIntensity = Prefs.pct(c, Prefs.STRANDS_INTENSITY, 100);
        sSaturation = Prefs.pct(c, Prefs.STRANDS_SATURATION, 100);
        sHue = Prefs.pct(c, Prefs.STRANDS_HUE, 0);
        sSpeed = Prefs.pct(c, Prefs.STRANDS_SPEED, 100);
        sEnergy = Prefs.strandsEnergy(c);
        refraction = Prefs.pct(c, Prefs.GLASS_REFRACTION, 100);
        dispersion = Prefs.pct(c, Prefs.GLASS_DISPERSION, 100);
        rim = Prefs.pct(c, Prefs.GLASS_RIM, 100);
        unpack(Prefs.get(c).getInt(Prefs.GLASS_TINT_COLOR, 0), tintColor);
        unpack(Prefs.get(c).getInt(Prefs.GLASS_RIM_COLOR, 0), rimColor);
        // Per-type options apply to their own type only, so values left on another type don't leak.
        String kind = Prefs.glassKind(c);
        boolean isStrands = Prefs.GLASS_STRANDS.equals(kind);
        strandsCurve = isStrands ? Prefs.pct(c, Prefs.STRANDS_CURVE, 50) : 0.5f;
        strandsFill = isStrands ? Prefs.pct(c, Prefs.STRANDS_FILL, 100) : 1f;
        strandsHaze = isStrands ? Prefs.pct(c, Prefs.STRANDS_HAZE, 100) : 1f;
        g3dIor = Prefs.pct(c, Prefs.G3D_IOR, 100);
        g3dThick = Prefs.pct(c, Prefs.G3D_THICK, 100);
        g3dReflect = Prefs.pct(c, Prefs.G3D_REFLECTION, 100);
        cpdfHeight = Prefs.pct(c, Prefs.CPDF_HEIGHT, 100);
        cpdfDepth = Prefs.get(c).getBoolean(Prefs.CPDF_DEPTH, true) ? ClearPdfGlass.DEPTH_EFFECT : 0f;
        cpdfWidth = Prefs.glassClearPdf(c) ? Prefs.pct(c, Prefs.CPDF_WIDTH, 100) : 1f;
        if (!Prefs.tiltLight(c)) lightRot = 0f;
        stretchReact = Prefs.stretchReact(c);
        glow = Prefs.glow(c);
        thinkingAnim = Prefs.thinkingAnimation(c);
        frost = Prefs.frost(c);
        body = GlassProfile.bodyAlpha(Prefs.tint(c));
        tintK = GlassProfile.tintK(Prefs.tint(c));
        glass3d = Prefs.glass3d(c);
        clearPdf = Prefs.glassClearPdf(c);
        ios27 = Prefs.glassIos27(c);
        ios27Tinted = Prefs.pct(c, Prefs.IOS27_TINTED, GlassPresets.IOS27_TINTED_DEFAULT);
        tabGlass = Prefs.glassTab(c);
        tabBodyA = ClearPdfGlass.tabBodyAlpha(Prefs.tint(c), frost);
        // Per-type options apply to their own type only.
        tabLens = tabGlass ? Prefs.pct(c, Prefs.TAB_LENS, 100) : 1f;
        tabShadow = tabGlass ? Prefs.pct(c, Prefs.TAB_SHADOW, 100) : 1f;
        float glowUnder = tabGlass ? Prefs.pct(c, Prefs.TAB_GLOW, 100) : 1f;
        if (glowUnder != tabGlow) {
            tabGlow = glowUnder;
            if (tabFinish != null) buildTabGlow();
        }
        ios27ForcedFrost = Prefs.highContrastText(c);
        cpBody = ClearPdfGlass.bodyAlpha(Prefs.tint(c));
        bounce = Prefs.bounce(c);
        openBounce = Prefs.openBounce(c);
        clearPdfAberration = Prefs.clearPdfAberration(c);
        clearPdfBounce = Prefs.clearPdfBounce(c);
        glintOn = Prefs.islandGlint(c);
        edge = Math.max(0.4f, Prefs.pct(c, Prefs.GLASS_EDGE, 100));
        shadowK = Prefs.pct(c, Prefs.GLASS_SHADOW, 100);
        float vibrancy = Prefs.pct(c, Prefs.GLASS_VIBRANCY, 100);
        float brightness = Prefs.pct(c, Prefs.GLASS_BRIGHTNESS, 0);
        if (vibrancy == 1f && brightness == 0f) {
            bitmapPaint.setColorFilter(null);
        } else {
            backdropMatrix.setSaturation(vibrancy);
            float[] m = backdropMatrix.getArray();
            float shift = 255f * 0.5f * brightness;
            m[4] += shift;
            m[9] += shift;
            m[14] += shift;
            bitmapPaint.setColorFilter(new android.graphics.ColorMatrixColorFilter(backdropMatrix));
        }
        backdropDirty = true;
        reduceMotion = Prefs.reduceMotion(c);
        lightTarget = Prefs.night(c) ? 0f : 1f;
        if (!lightSet) {
            light = lightFrom = lightTo = lightTarget;
            lightU = 1f;
            lightSet = true;
        }
        invalidate();
    }

    /** Off: no live wallpaper, the orb's own body. */
    void setLiquid(boolean on) {
        liquid = on;
        invalidate();
    }

    /** The orb is refracting a live backdrop right now. */
    boolean live() { return liquid && backdrop != null; }

    // Android's own blur behind the window: glass without a captured backdrop (no Shizuku).
    /** Blur radius at Clear and at Frosted; no lens here, so even Clear is a light frost. */
    private static final float SYSTEM_BLUR_MIN_DP = 12f;
    private static final float SYSTEM_BLUR_MAX_DP = 40f;
    private boolean systemBlurAllowed;
    /** Android's cross-window blur switch (off in battery saver and on some ROM settings). */
    private boolean crossBlurOn;
    private android.graphics.drawable.Drawable systemBlur;
    private boolean systemBlurFailed;
    private int systemBlurRadius = -1;
    private float systemBlurCorner = -1f;
    private final java.util.function.Consumer<Boolean> crossBlurListener = on -> {
        crossBlurOn = on;
        invalidate();
    };

    /** Allows the orb to fall back to Android's own blur when there is no live backdrop. */
    void setSystemBlur(boolean allowed) {
        systemBlurAllowed = allowed;
        invalidate();
    }

    /**
     * Android blur mode in the settings preview: the preview's wallpaper is a backdrop drawn in the
     * app's own window, which Android's blur can't see, so the same blur is drawn from it instead,
     * without the lens.
     */
    private boolean blurOnly;

    void setBlurOnly(boolean on) {
        blurOnly = on;
        invalidate();
    }

    /** The preview's backdrop blurred like Android's blur, clipped to the island. */
    private void drawBlurredBackdrop(Canvas canvas) {
        recordBackdrop();
        float blur = overBlurDp() * dp;
        glassNode.setRenderEffect(frostBlur.get(blur));
        canvas.save();
        canvas.clipPath(path);
        if (jellyOn) canvas.concat(jellyInverse);
        canvas.drawRenderNode(glassNode);
        canvas.restore();
    }

    /** The orb is glass over Android's own blur right now (liquid on, no live backdrop). */
    boolean systemGlass() {
        if (!liquid || !systemBlurAllowed || !crossBlurOn || backdrop != null || systemBlurFailed) return false;
        if (systemBlur == null) {
            if (!isAttachedToWindow()) return false;
            systemBlur = WindowInternals.backgroundBlur(this);
            systemBlurFailed = systemBlur == null;
        }
        return systemBlur != null;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        WindowManager wm = getContext().getSystemService(WindowManager.class);
        crossBlurOn = wm.isCrossWindowBlurEnabled();
        wm.addCrossWindowBlurEnabledListener(getContext().getMainExecutor(), crossBlurListener);
    }

    /** The blur drawable for this frame: the island's capsule, fading in with it. */
    private void drawSystemBlur(Canvas canvas, float left, float top, float w, float h) {
        int radius = Math.round(overBlurDp() * dp);
        if (radius != systemBlurRadius) {
            systemBlurRadius = radius;
            systemBlurFailed |= !WindowInternals.setBlurRadius(systemBlur, radius);
        }
        float corner = h / 2f;
        if (Math.abs(corner - systemBlurCorner) > 0.5f) {
            systemBlurCorner = corner;
            systemBlurFailed |= !WindowInternals.setCornerRadius(systemBlur, corner);
        }
        systemBlur.setBounds(Math.round(left), Math.round(top), Math.round(left + w), Math.round(top + h));
        systemBlur.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, progress))));
        systemBlur.draw(canvas);
    }

    /** New backdrop frame; {@code rect} is where it sits in this view's coordinates. */
    void setBackdrop(Bitmap frame, Rect rect) {
        backdrop = frame;
        backdropRect.set(rect);
        backdropDirty = true;
        invalidate();
    }

    void clearBackdrop() {
        backdrop = null;
        invalidate();
    }

    /** {@code hasCamera}: the display has a real punch-hole at the given position (draws the dark patch over it). */
    void setGeometry(float holeCx, float holeCy, float holeD, float expandedW, float expandedH, float expandedTop,
            boolean hasCamera) {
        this.holeCx = holeCx;
        this.holeCy = holeCy;
        this.holeD = holeD;
        this.expandedW = expandedW;
        this.expandedH = expandedH;
        this.expandedTop = expandedTop;
        this.hasCamera = hasCamera;
        invalidate();
    }

    void setLevelSource(LevelSource source) { levelSource = source; }

    /** Settings preview: the bubble goes back into the camera and opens again, to show Open bounce. */
    void replayOpen() {
        if (grabbed || lastH <= 0f || reduceMotion || holeD <= 0f) return;
        cancelPostedIntroDone();
        cancel(morphAnim);
        progress = 0f;
        intro = 0f;
        introMs = 0;
        introDone = null;
        open();
    }

    /**
     * Grow out of the camera, then Strands' intro once the morph is 60 % done. With Open bounce above 0 the
     * morph springs past full size and settles (the size overshoots, every fade stays clamped).
     */
    void open() {
        cancelPostedIntroDone();
        introDone = null;
        introMs = 0;
        introPending = true;
        if (openBounce > 0f && !reduceMotion) {
            float b = openBounce;
            animateMorph(1f, StrandsMotion.openMs(b), t -> StrandsMotion.openSpring(t, b), null);
        } else {
            animateMorph(1f, StrandsMotion.MORPH_OPEN_MS, EASE_OUT, null);
        }
        invalidate();
    }

    /**
     * Fade the strands out, then shrink back into the camera. {@code onClosed} runs on the UI thread.
     * The fade takes as long as the strands are visible: none yet (closing early in the morph) means
     * the shrink starts at once.
     */
    void close(Runnable onClosed) {
        cancelPostedIntroDone();
        introPending = false;
        if (intro <= 0.001f) {
            introMs = 0;
            introDone = null;
            animateMorph(0f, StrandsMotion.MORPH_CLOSE_MS, EASE_OUT, onClosed);
        } else {
            long full = fadeMs(StrandsMotion.INTRO_OUT_MS);
            startIntro(0f, Math.round(full * intro), reduceMotion ? EASE : EASE_OUT,
                    () -> animateMorph(0f, StrandsMotion.MORPH_CLOSE_MS, EASE_OUT, onClosed));
        }
        invalidate();
    }

    /** Fully open without animation (settings preview). */
    void showStatic() {
        cancelPostedIntroDone();
        cancel(morphAnim);
        progress = 1f;
        intro = 1f;
        introMs = 0;
        introDone = null;
        introPending = false;
        invalidate();
    }

    /**
     * Frame-stepped fades follow the system animator duration scale; at scale 0 (Reduce Motion) the
     * fade stays {@code REDUCED_FADE_MS} long, because the fade is what replaces the movement.
     */
    private long fadeMs(long normalMs) {
        if (reduceMotion) return StrandsMotion.REDUCED_FADE_MS;
        return Math.max(1L, Math.round(normalMs * ValueAnimator.getDurationScale()));
    }

    private void startIntro(float to, long ms, android.animation.TimeInterpolator interp, Runnable done) {
        introFrom = intro;
        introTo = to;
        introStartMs = SystemClock.uptimeMillis();
        introMs = Math.max(1, ms);
        introInterp = interp;
        introDone = done;
    }

    /** A finished intro's completion runs posted; a reopen must be able to take it back. */
    private void cancelPostedIntroDone() {
        if (postedIntroDone != null) removeCallbacks(postedIntroDone);
        postedIntroDone = null;
    }

    private float introAt(long now) {
        if (introMs <= 0) return intro;
        float t = Math.min(1f, (now - introStartMs) / (float) introMs);
        if (t >= 1f) {
            introMs = 0;
            Runnable done = introDone;
            introDone = null;
            if (done != null) {
                postedIntroDone = () -> {
                    postedIntroDone = null;
                    done.run();
                };
                post(postedIntroDone);
            }
            return introTo;
        }
        float e = introInterp.getInterpolation(t);
        return introFrom + (introTo - introFrom) * e;
    }

    /** Duration is scaled by the distance left, so reversing mid-morph takes only the remaining way. */
    private void animateMorph(float to, long ms, android.animation.TimeInterpolator interp, Runnable end) {
        cancel(morphAnim);
        morphAnim = ValueAnimator.ofFloat(progress, to);
        morphAnim.setDuration(Math.max(1L, Math.round(ms * Math.abs(to - progress))));
        morphAnim.setInterpolator(interp);
        morphAnim.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        if (end != null) {
            morphAnim.addListener(new AnimatorListenerAdapter() {
                private boolean cancelled;
                @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
                @Override public void onAnimationEnd(Animator animation) { if (!cancelled) end.run(); }
            });
        }
        morphAnim.start();
    }

    private static void cancel(ValueAnimator a) {
        if (a != null) a.cancel();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelPostedIntroDone();
        cancel(morphAnim);
        Choreographer.getInstance().removeFrameCallback(budgetTick);
        budgetPosted = false;
        budget.reset();
        getContext().getSystemService(WindowManager.class).removeCrossWindowBlurEnabledListener(crossBlurListener);
        // The blur drawable belongs to this window's ViewRootImpl.
        systemBlur = null;
        systemBlurFailed = false;
        systemBlurRadius = -1;
        systemBlurCorner = -1f;
        super.onDetachedFromWindow();
    }

    // Jelly: the bubble can be grabbed and pulled; it stretches along the pull and narrows across
    // it (volume kept), and on release a spring (StrandsMotion.JELLY_*) brings it back with 1-2 swings.
    /** Rubber-band limit of the pull, as a fraction of the bubble height. */
    private static final float JELLY_REACH = 0.55f;
    /** How far the bubble body follows the finger (the rest becomes stretch). */
    private static final float JELLY_FOLLOW = 0.45f;
    /** Stretch per unit of pull / bubble height. */
    private static final float JELLY_STRETCH = 0.6f;
    private final Spring jellyX = new Spring();
    private final Spring jellyY = new Spring();
    /**
     * ClearPDF's DampedDragAnimation on the bubble: held, it swells to PRESS_SCALE on two springs
     * (stiffness 250, damping 0.6 across and 0.7 up, so the axes wobble out of step on release), and
     * it stretches along its sprung velocity (stiffness 300, damping 0.5) and narrows across it.
     * The Bounce slider lowers the damping; Reduce Motion turns both off.
     */
    private static final float PRESS_SCALE = 1.1f;
    private static final float W_PRESS = (float) Math.sqrt(250f), W_VELOCITY = (float) Math.sqrt(300f);
    private final Spring pressX = restingAt(1f), pressY = restingAt(1f);
    private final Spring velX = new Spring(), velY = new Spring();

    private static Spring restingAt(float value) {
        Spring s = new Spring();
        s.snap(value);
        return s;
    }

    private float zeta(float base) {
        return reduceMotion ? 1f : StrandsMotion.bounceZeta(base, bounce);
    }

    /** Velocity stretch along one axis: along the motion up to +20 %, across it down to -20 % (ClearPDF's 0.75 / 0.25). */
    private static float velocityScale(float along, float across) {
        return (1f + Math.min(0.2f, Math.abs(along) * 0.75f)) * (1f - Math.min(0.2f, Math.abs(across) * 0.25f));
    }

    private final Matrix jellyMatrix = new Matrix();
    private final Matrix jellyInverse = new Matrix();
    /** This frame's jelly transform about the island centre (uJelly of the live glass). */
    private boolean jellyOn;
    private float jellyA = 1f, jellyB = 1f, jellyTx, jellyTy;
    private boolean grabbed;
    private float grabX, grabY;
    private long lastMoveMs;
    /** Pointer that grabbed the bubble; the others are ignored. */
    private int grabPointerId = -1;
    private static final long STALE_MOVE_MS = 80;
    /** Stretch axis: follows the pull while held, frozen on release so overshoot squashes. */
    private float axisX, axisY = 1f;
    private float lastL, lastT, lastW, lastH;
    private long lastJellyMs;

    /** Demo of the release spring (Bounce slider): the bubble is let go from a downward pull. */
    void jiggle() {
        if (grabbed || lastH <= 0f || reduceMotion) return;
        axisX = 0f;
        axisY = 1f;
        jellyX.snap(0f);
        jellyY.x = 0.3f * lastH;
        jellyY.v = 0f;
        jellyY.target = 0f;
        lastJellyMs = 0;
        invalidate();
    }

    /**
     * Handles a drag on the bubble (coordinates in this view's pixels). Returns false for a down
     * outside the bubble, so the caller can let the touch through. Pointer down also kicks Strands'
     * click pulse spring and adds its burst of energy.
     */
    boolean touch(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                float slack = 8 * dp;
                if (progress < 0.5f || lastW <= 0f
                        || e.getX() < lastL - slack || e.getX() > lastL + lastW + slack
                        || e.getY() < lastT - slack || e.getY() > lastT + lastH + slack) return false;
                grabbed = true;
                touchPt[0] = e.getX();
                touchPt[1] = e.getY();
                grabPointerId = e.getPointerId(e.getActionIndex());
                if (!reduceMotion) {
                    click[1] += StrandsMotion.CLICK_KICK;
                    if (clearPdfBounce) pressX.target = pressY.target = PRESS_SCALE;
                }
                burst = Math.min(1.2f, burst + 0.9f);
                grabX = e.getX() - unband(jellyX.x);
                grabY = e.getY() - unband(jellyY.x);
                lastMoveMs = e.getEventTime();
                jellyX.v = jellyY.v = 0f;
                postInvalidateOnAnimation();
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!grabbed) return false;
                int idx = e.findPointerIndex(grabPointerId);
                if (idx < 0) return true;
                float px = e.getX(idx), py = e.getY(idx);
                touchPt[0] = px;
                touchPt[1] = py;
                float nx = band(px - grabX), ny = band(py - grabY);
                float dt = Math.max(0.004f, (e.getEventTime() - lastMoveMs) / 1000f);
                lastMoveMs = e.getEventTime();
                // Keep the finger's speed so a flick carries into the release.
                jellyX.v = jellyX.v * 0.5f + 0.5f * (nx - jellyX.x) / dt;
                jellyY.v = jellyY.v * 0.5f + 0.5f * (ny - jellyY.x) / dt;
                jellyX.x = nx;
                jellyY.x = ny;
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP -> {
                if (!grabbed) return false;
                if (e.getPointerId(e.getActionIndex()) == grabPointerId) releaseGrab(e.getEventTime());
                return true;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!grabbed) return false;
                releaseGrab(e.getEventTime());
                return true;
            }
            default -> { return grabbed; }
        }
    }

    /** Ends the drag; a finger that rested for STALE_MOVE_MS before lifting releases without speed. */
    private void releaseGrab(long eventTime) {
        grabbed = false;
        touchReleasedMs = SystemClock.uptimeMillis();
        grabPointerId = -1;
        pressX.target = pressY.target = 1f;
        if (eventTime - lastMoveMs > STALE_MOVE_MS) jellyX.v = jellyY.v = 0f;
        postInvalidateOnAnimation();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        boolean mine = touch(e);
        if (mine && e.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        return mine || super.onTouchEvent(e);
    }

    /** Rubber band: pull distance -> displacement, approaching JELLY_REACH x height. */
    private float band(float d) {
        float reach = JELLY_REACH * Math.max(lastH, 1f);
        return d / (1f + Math.abs(d) / reach);
    }

    private float unband(float b) {
        float reach = JELLY_REACH * Math.max(lastH, 1f);
        float m = Math.min(Math.abs(b), reach * 0.99f);
        return Math.signum(b) * m / (1f - m / reach);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float dt = lastJellyMs == 0 ? 0f : Math.min(0.05f, (now - lastJellyMs) / 1000f);
        lastJellyMs = now;
        if (!grabbed) {
            float zeta = reduceMotion ? StrandsMotion.JELLY_ZETA_REDUCED
                    : StrandsMotion.bounceZeta(StrandsMotion.JELLY_ZETA, bounce);
            jellyX.step(dt, StrandsMotion.JELLY_OMEGA, zeta);
            jellyY.step(dt, StrandsMotion.JELLY_OMEGA, zeta);
        }
        if (reduceMotion) pressX.target = pressY.target = 1f;
        pressX.step(dt, W_PRESS, zeta(0.6f));
        pressY.step(dt, W_PRESS, zeta(0.7f));
        // A finger that rests while held has no speed (MOVE events stop, jelly.v keeps the last one).
        boolean resting = grabbed && now - lastMoveMs > STALE_MOVE_MS;
        boolean noSquash = reduceMotion || resting || !clearPdfBounce;
        velX.target = noSquash ? 0f : jellyX.v;
        velY.target = noSquash ? 0f : jellyY.v;
        velX.step(dt, W_VELOCITY, zeta(0.5f));
        velY.step(dt, W_VELOCITY, zeta(0.5f));
        float jx = jellyX.x, jy = jellyY.x;
        float mag = (float) Math.hypot(jx, jy);
        if (grabbed && mag > 0.5f) {
            axisX = jx / mag;
            axisY = jy / mag;
        }
        boolean pressRest = pressX.settled(0.001f) && pressY.settled(0.001f)
                && Math.abs(velX.x) < 1f && Math.abs(velY.x) < 1f;
        if (lastH <= 0f || (mag < 0.2f && !grabbed && pressRest && Math.hypot(jellyX.v, jellyY.v) < 2f)) {
            jellyX.snap(0f);
            jellyY.snap(0f);
            pressX.snap(pressX.target);
            pressY.snap(pressY.target);
            velX.snap(0f);
            velY.snap(0f);
            jellyOn = false;
            drawIsland(canvas);
            return;
        }
        // Velocity in bubble heights per second, over 10 (ClearPDF's choices per second / 10).
        float vh = 10f * Math.max(lastH, 1f);
        float vx = velX.x / vh, vy = velY.x / vh;
        // Per-axis pull: positive stretches, the overshoot past rest squashes; volume kept.
        float sx = Math.max(0.8f, Math.min(1.5f, 1f + JELLY_STRETCH * jx * axisX / lastH));
        float sy = Math.max(0.8f, Math.min(1.5f, 1f + JELLY_STRETCH * jy * axisY / lastH));
        float a = sx / (float) Math.sqrt(sy) * pressX.x * velocityScale(vx, vy);
        float b = sy / (float) Math.sqrt(sx) * pressY.x * velocityScale(vy, vx);
        float cx = lastL + lastW / 2f, cy = lastT + lastH / 2f;
        jellyMatrix.setScale(a, b, cx, cy);
        jellyMatrix.postTranslate(JELLY_FOLLOW * jx, JELLY_FOLLOW * jy);
        jellyMatrix.invert(jellyInverse);
        jellyOn = true;
        jellyA = a;
        jellyB = b;
        jellyTx = JELLY_FOLLOW * jx;
        jellyTy = JELLY_FOLLOW * jy;
        int save = canvas.save();
        canvas.concat(jellyMatrix);
        drawIsland(canvas);
        canvas.restoreToCount(save);
        postInvalidateOnAnimation();
    }

    /** Voice, thinking, intro, light crossfade and pulses for this frame. */
    private void stepState(long now, float dt) {
        float voice = levelSource != null ? levelSource.level() : 0.35f;
        if (levelSource != null) levelSource.bands(bands);
        else Arrays.fill(bands, voice);
        boolean thinking = thinkingAnim && levelSource != null && levelSource.thinking();
        // Jelly: Strands' lean follows the pull and the stretch adds energy; a grab counts as its hover.
        float reach = JELLY_REACH * Math.max(lastH, 1f);
        float jx = stretchReact ? jellyX.x : 0f, jy = stretchReact ? jellyY.x : 0f;
        stretch = Math.min(1f, (float) Math.hypot(jx, jy) / reach);
        float lx = clamp(jx / Math.max(lastW * 0.5f, 1f), -1.2f, 1.2f) * 0.8f;
        float ly = clamp(-jy / Math.max(lastH * 0.5f, 1f), -1.2f, 1.2f) * 0.8f;
        float k = 1f - (float) Math.exp(-dt / LEAN_TAU_S);
        lean[0] += (lx - lean[0]) * k;
        lean[1] += (ly - lean[1]) * k;
        burst *= (float) Math.exp(-dt / BURST_TAU_S);
        hover += ((grabbed ? 1f : 0f) - hover) * (1f - (float) Math.exp(-dt / (grabbed && hover < 1f ? 0.25f : 0.6f)));
        if (glintOn) {
            glintAmt = clamp(glintAmt + dt * 1000f / (grabbed ? GLINT_IN_MS : -GLINT_OUT_MS), 0f, 1f);
        } else {
            glintAmt = 0f;
        }
        float boost = 0.18f * hover + burst + 0.3f * stretch;
        motion.step(dt, strands ? voice * reaction : voice, thinking, reduceMotion, sEnergy, sSpeed, boost);
        motion.motion(motionVec);

        if (introPending && progress >= StrandsMotion.INTRO_START) {
            introPending = false;
            startIntro(1f, fadeMs(StrandsMotion.INTRO_MS), reduceMotion ? EASE : INTRO_EASE, null);
        }
        intro = introAt(now);

        // Restart from the current value on a new target (like a CSS transition), so both directions ease out.
        float scale = ValueAnimator.getDurationScale();
        float lightMs = StrandsMotion.LIGHT_FADE_MS * (scale > 0f ? scale : 1f);
        if (lightTarget != lightTo) {
            lightFrom = light;
            lightTo = lightTarget;
            lightU = 0f;
        }
        lightU = Math.min(1f, lightU + dt * 1000f / lightMs);
        light = lightFrom + (lightTo - lightFrom) * EASE.getInterpolation(lightU);

        if (thinking) thinkT += dt;
        else thinkT = 0f;
        thinkAmt += ((thinking ? 1f : 0f) - thinkAmt) * Math.min(1f, dt / THINK_FADE_S);
        if (thinkAmt > 0.002f) thinkClock += dt * (reduceMotion ? THINK_CLOCK_REDUCED : 1f);
        else thinkClock = 0f;
        // The thinking swell eases out on its own when thinking ends.
        float p = pulse + (0f - pulse) * Math.min(1f, dt / PULSE_RELEASE_S);
        if (!reduceMotion && thinking) p = Math.max(p, StrandsMotion.thinkPulse(thinkT));
        pulse = p;
        StrandsMotion.stepClick(click, dt);
    }

    private void drawIsland(Canvas canvas) {
        if (progress <= 0.001f || holeD <= 0f) return;
        long now = SystemClock.uptimeMillis();
        float dt = lastFrameMs == 0 ? 0f : Math.min(0.05f, (now - lastFrameMs) / 1000f);
        lastFrameMs = now;
        stepState(now, dt);

        // Width leads height slightly so the hole stretches into a capsule before it drops down.
        float pw = progress;
        float ph = StrandsMotion.heightMorph(progress);
        float w = lerp(holeD, expandedW, pw);
        float h = lerp(holeD, expandedH, ph);
        if (w < h) w = h;
        float top = lerp(holeCy - holeD / 2f, expandedTop, ph);
        // Strands' intro (94 % -> 100 %) and pulses (+3 %) scale the orb about its centre.
        float s = (reduceMotion ? 1f : 0.94f + 0.06f * intro) * (1f + StrandsMotion.PULSE_SWELL * (pulse + click[0]));
        float cy = top + h / 2f;
        w *= s;
        h *= s;
        top = cy - h / 2f;
        float left = holeCx - w / 2f;
        lastL = left;
        lastT = top;
        lastW = w;
        lastH = h;
        float n = orb ? 2f : 2f + 0.4f * Math.max(0f, Math.min(1f, progress));
        boolean use3d = glass3d && !budget.tripped();
        boolean useIos27 = ios27 && !budget.tripped();
        boolean useTab = tabGlass && !budget.tripped();
        boolean previewBlur = blurOnly && live();
        boolean overBlur = previewBlur || (!live() && systemGlass());
        ios27Look = ios27 && (useIos27 || overBlur);
        path.rewind();
        if (orb || use3d || clearPdf || useIos27 || useTab || overBlur) {
            // FluidLensShader's, ClearPDF's and iOS 27's SDFs are capsules (a circle for the orb), so clip, shadow and bloom match them;
            // so is Android's blur region.
            path.addRoundRect(left, top, left + w, top + h, h / 2f, h / 2f, Path.Direction.CW);
        } else {
            squircle(path, left, top, w, h, n);
        }

        if (use3d) ensureFluid();
        runBudget(use3d || useIos27 || useTab);

        if (useTab || (tabGlass && overBlur)) drawTabGlow(canvas, left, top, w, h);
        drawShadow(canvas);
        if (overBlur) {
            // No backdrop to bend: Android blurs what is behind, the glass's tint, light and rim go on top.
            if (previewBlur) drawBlurredBackdrop(canvas);
            else drawSystemBlur(canvas, left, top, w, h);
            if (tabGlass) drawTab(canvas, left, top, w, h, true);
            else drawClearPdf(canvas, left, top, w, h, true);
        } else if (useIos27) {
            drawIos27(canvas, left, top, w, h);
        } else if (useTab) {
            drawTab(canvas, left, top, w, h, false);
        } else if (clearPdf) {
            drawClearPdf(canvas, left, top, w, h, false);
        } else if (live()) {
            drawLive(canvas, left, top, w, h, n, use3d);
        } else {
            RuntimeShader solid = use3d ? fluidSolid : lensSolid;
            configure(solid, -left, -top, w, h, false);
            if (use3d) configureFluid(solid, h); else configureLens(solid, n, false);
            solidPaint.setShader(solid);
            canvas.drawPath(path, solidPaint);
        }
        if (glintAmt > 0.002f) drawGlint(canvas, h);
        if (ios27Look) drawDarkEdge(canvas);
        drawCameraPatch(canvas);
        drawBloom(canvas, left, top, w, h, n);
        postInvalidateOnAnimation();
    }

    private void ensureIos27() {
        if (ios27Effect != null) return;
        ios27Effect = new RuntimeShader(Ios27GlassShader.SOURCE);
        ios27Solid = new RuntimeShader(Ios27GlassShader.SOURCE);
        ios27Solid.setInputShader("content", noContent);
        android.graphics.ColorMatrix sat = new android.graphics.ColorMatrix();
        sat.setSaturation(GlassProfile.IOS27_SATURATION);
        ios27Saturate = RenderEffect.createColorFilterEffect(new android.graphics.ColorMatrixColorFilter(sat));
    }

    /** Uniforms of Ios27GlassShader beyond the shared ones that configure() sets. */
    private void configureIos27(RuntimeShader s) {
        s.setFloatUniform("uRefraction", Math.min(1.8f, refraction * (1f + 0.5f * stretch)));
        s.setFloatUniform("uEdge", edge);
        s.setFloatUniform("uDepth", lerp(GlassProfile.IOS27_DEPTH_SMALL, GlassProfile.IOS27_DEPTH_LARGE,
                Math.max(0f, Math.min(1f, progress))));
        s.setFloatUniform("uTinted", ios27Tinted);
        // Glass tint's part above the Clear body (BODY_CLEAR): extra milk over the backdrop.
        s.setFloatUniform("uTintExtra", Math.max(0f, body - GlassProfile.BODY_CLEAR) / (1f - GlassProfile.BODY_CLEAR));
        float touchGlow = 0f;
        if (grabbed) touchGlow = 1f;
        else if (touchReleasedMs >= 0) {
            long dt = SystemClock.uptimeMillis() - touchReleasedMs;
            touchGlow = Math.max(0f, 1f - dt / (float) GlassProfile.IOS27_TOUCH_FADE_MS);
            if (touchGlow == 0f) touchReleasedMs = -1;
        }
        touchUniform[2] = touchGlow;
        // The shader's island space is the un-jellied shape (the canvas carries jellyMatrix), so the
        // finger goes back through the jelly inverse before the island's origin is subtracted.
        float tx = touchPt[0], ty = touchPt[1];
        if (jellyOn) {
            tmpPt[0] = tx;
            tmpPt[1] = ty;
            jellyInverse.mapPoints(tmpPt);
            tx = tmpPt[0];
            ty = tmpPt[1];
        }
        touchUniform[0] = tx - lastL;
        touchUniform[1] = ty - lastT;
        s.setFloatUniform("uTouch", touchUniform);
    }

    /** iOS 27 glass: backdrop -> light diffusion -> ball lens (or the solid body without a backdrop). */
    private void drawIos27(Canvas canvas, float left, float top, float w, float h) {
        ensureIos27();
        if (live()) {
            recordBackdrop();
            configure(ios27Effect, backdropRect.left - left, backdropRect.top - top, w, h, true);
            configureIos27(ios27Effect);
            if (jellyOn) ios27Effect.setFloatUniform("uJelly", jellyA, jellyB, jellyTx, jellyTy);
            float blur = Math.round(GlassProfile.ios27BlurDp(progress, ios27ForcedFrost) * dp * 2f) / 2f;
            if (ios27Diffuse == null || blur != ios27DiffuseRadius) {
                ios27Diffuse = RenderEffect.createChainEffect(ios27Saturate, frostBlur.get(blur));
                ios27DiffuseRadius = blur;
            }
            glassNode.setRenderEffect(RenderEffect.createChainEffect(
                    RenderEffect.createRuntimeShaderEffect(ios27Effect, "content"), ios27Diffuse));
            canvas.save();
            canvas.clipPath(path);
            if (jellyOn) canvas.concat(jellyInverse);
            canvas.drawRenderNode(glassNode);
            canvas.restore();
        } else {
            configure(ios27Solid, -left, -top, w, h, false);
            configureIos27(ios27Solid);
            solidPaint.setShader(ios27Solid);
            canvas.drawPath(path, solidPaint);
        }
    }

    /** iOS 27's darkened edge: a hairline just outside the glass. */
    private void drawDarkEdge(Canvas canvas) {
        float wPx = GlassProfile.IOS27_EDGE_DP * dp;
        edgePaint.setStrokeWidth(wPx * 2f);
        edgePaint.setColor(Color.BLACK);
        edgePaint.setAlpha(Math.round(255 * Math.min(1f, intro) * lerp(GlassProfile.IOS27_EDGE_ALPHA_DARK,
                GlassProfile.IOS27_EDGE_ALPHA_LIGHT, light)));
        canvas.save();
        canvas.clipOutPath(path);
        canvas.drawPath(path, edgePaint);
        canvas.restore();
    }

    private void ensureFluid() {
        if (fluidEffect != null) return;
        fluidEffect = new RuntimeShader(FluidLensShader.SOURCE);
        fluidSolid = new RuntimeShader(FluidLensShader.SOURCE);
        fluidSolid.setInputShader("content", noContent);
    }

    private void runBudget(boolean use3d) {
        if (use3d && !budgetPosted) {
            budgetPosted = true;
            Choreographer.getInstance().postFrameCallback(budgetTick);
        }
    }

    /** Uniforms every Strands shader declares (StrandsLight + WaveStyles). */
    private void configure(RuntimeShader s, float offX, float offY, float w, float h, boolean hasBackdrop) {
        s.setFloatUniform("uOffset", offX, offY);
        s.setFloatUniform("uSize", w, h);
        s.setFloatUniform("uLevel", motion.level());
        s.setFloatUniform("uHasBackdrop", hasBackdrop ? 1f : 0f);
        s.setFloatUniform("uBody", body);
        s.setFloatUniform("uLight", light);
        s.setFloatUniform("uIntro", intro);
        s.setFloatUniform("uMotion", motionVec);
        s.setFloatUniform("uThink", thinkAmt);
        s.setFloatUniform("uThinkT", thinkClock);
        s.setFloatUniform("uColors", colors);
        s.setFloatUniform("uSGlow", glow / DEFAULT_GLOW);
        s.setFloatUniform("uStrands", strands ? 1f : 0f);
        s.setFloatUniform("uTime", motion.clock);
        s.setFloatUniform("uBands", bands);
        s.setFloatUniform("uStyle", style);
        s.setFloatUniform("uWavy", wavy);
        s.setFloatUniform("uSpectral", spectral);
        s.setFloatUniform("uGlow", glow);
        s.setFloatUniform("uCenter", orb ? 0.62f : 0.6f);
        s.setFloatUniform("uP0", theme[0], theme[1], theme[2]);
        s.setFloatUniform("uP1", theme[3], theme[4], theme[5]);
        s.setFloatUniform("uP2", theme[6], theme[7], theme[8]);
        s.setFloatUniform("uP3", theme[9], theme[10], theme[11]);
        s.setFloatUniform("uCount", sCount);
        s.setFloatUniform("uAmplitude", sAmplitude);
        s.setFloatUniform("uSpread", sSpread);
        s.setFloatUniform("uThickness", sThickness);
        s.setFloatUniform("uTaper", sTaper);
        s.setFloatUniform("uIntensity", sIntensity);
        s.setFloatUniform("uSaturation", sSaturation);
        s.setFloatUniform("uHueShift", sHue);
        s.setFloatUniform("uLean", lean);
        s.setFloatUniform("uStretch", stretch);
        // Pulling the jelly makes the glass catch more light and split more colour at the rim.
        s.setFloatUniform("uRim", rim * (1f + 0.6f * stretch));
        s.setFloatUniform("uDispersion", dispersion * (1f + 1.5f * stretch));
        s.setFloatUniform("uTintColor", tintColor);
        s.setFloatUniform("uTintK", tintK);
        s.setFloatUniform("uRimColor", rimColor);
        s.setFloatUniform("uLightRot", lightRot);
        s.setFloatUniform("uFill", strandsFill);
        s.setFloatUniform("uHaze", strandsHaze);
        s.setFloatUniform("uFrost", frost);
        s.setFloatUniform("uSpec7", Spectral.w7(clearPdfAberration));
        s.setFloatUniform("uSpec5", Spectral.w5(clearPdfAberration));
        s.setFloatUniform("uPrism", clearPdfAberration ? 1f : 0f);
        // Drawn under the canvas jelly matrix: no extra stretch in the shader (drawLive overrides).
        s.setFloatUniform("uJelly", 1f, 1f, 0f, 0f);
    }

    private void configureLens(RuntimeShader s, float n, boolean lightOnlyMode) {
        s.setFloatUniform("uN", n);
        s.setFloatUniform("uLightOnly", lightOnlyMode ? 1f : 0f);
        // ...and bend the light harder (Strands' refraction is capped at 1.8).
        s.setFloatUniform("uRefraction", Math.min(1.8f, refraction * (1f + 0.5f * stretch)));
        s.setFloatUniform("uEdge", edge);
        s.setFloatUniform("uCurve", strandsCurve);
    }

    private void configureFluid(RuntimeShader s, float h) {
        float edge = Math.min(0.3f, GlassProfile.FLUID_EDGE * this.edge * g3dThick) * h;
        s.setFloatUniform("uThick", edge);
        s.setFloatUniform("uZ", 2f * edge + GlassProfile.FLUID_GAP * h);
        // Fluid Glass's index of refraction is 1 + 0.5 x refraction (FLUID_IOR at the default); Glass
        // density scales the bending.
        s.setFloatUniform("uIor", 1f + 0.5f * Math.min(1.8f, refraction * g3dIor * (1f + 0.5f * stretch)));
        s.setFloatUniform("uReflect", g3dReflect);
    }

    private static final int SQUIRCLE_STEPS = 96;
    /** Soft dark patch hiding the camera lens; radius as a multiple of the punch-hole diameter. */
    private static final float CAMERA_PATCH_SCALE = 1.7f;
    /** On the light orb the patch only darkens the lens edge: smaller radius, slightly weaker centre. */
    private static final float CAMERA_PATCH_SCALE_LIGHT = 0.75f;
    private static final float CAMERA_PATCH_ALPHA_LIGHT = 0.85f;
    private final Paint cameraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix cameraMatrix = new Matrix();
    private android.graphics.RadialGradient cameraShader;

    private void drawCameraPatch(Canvas canvas) {
        if (!hasCamera) return;
        if (cameraShader == null) {
            cameraShader = new android.graphics.RadialGradient(0, 0, 1,
                    new int[]{0xF5000000, 0xE0000000, 0x00000000}, new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP);
            cameraPaint.setShader(cameraShader);
        }
        // The light-orb patch (small, darkens only the lens) goes on any glass whose body is light.
        float patchLight = smoothstep(0.35f, 0.6f, bodyLuminance());
        float radius = holeD * lerp(CAMERA_PATCH_SCALE, CAMERA_PATCH_SCALE_LIGHT, patchLight);
        cameraPaint.setAlpha(Math.round(255 * lerp(1f, CAMERA_PATCH_ALPHA_LIGHT, patchLight)));
        cameraMatrix.setScale(radius, radius);
        cameraMatrix.postTranslate(holeCx, holeCy);
        cameraShader.setLocalMatrix(cameraMatrix);
        canvas.save();
        canvas.clipPath(path);
        canvas.drawCircle(holeCx, holeCy, radius, cameraPaint);
        canvas.restore();
    }

    /** Superellipse |x/a|^n + |y/b|^n = 1 (n = 2 ellipse, ≈ 2.4 the island). */
    static void squircle(Path out, float left, float top, float w, float h, float n) {
        float a = w / 2f, b = h / 2f, cx = left + a, cy = top + b, e = 2f / n;
        for (int i = 0; i < SQUIRCLE_STEPS; i++) {
            double t = 2 * Math.PI * i / SQUIRCLE_STEPS;
            double c = Math.cos(t), s = Math.sin(t);
            float x = (float) (cx + a * Math.signum(c) * Math.pow(Math.abs(c), e));
            float y = (float) (cy + b * Math.signum(s) * Math.pow(Math.abs(s), e));
            if (i == 0) out.moveTo(x, y); else out.lineTo(x, y);
        }
        out.close();
    }

    /** Captured backdrop → optional frosted blur → Strands lens or 3D glass, clipped to the island. */
    private void drawLive(Canvas canvas, float left, float top, float w, float h, float n, boolean use3d) {
        recordBackdrop();
        RuntimeShader s = use3d ? fluidEffect : lensEffect;
        configure(s, backdropRect.left - left, backdropRect.top - top, w, h, true);
        if (use3d) configureFluid(s, h); else configureLens(s, n, false);
        // The wallpaper must stay where it is on screen while the jelly moves: draw the backdrop
        // without the jelly matrix and let the shader stretch the glass and refract in real time.
        if (jellyOn) s.setFloatUniform("uJelly", jellyA, jellyB, jellyTx, jellyTy);
        RenderEffect glassEffect = RenderEffect.createRuntimeShaderEffect(s, "content");
        float blur = GlassProfile.blurDp(frost) * dp;
        glassNode.setRenderEffect(blur > 0.01f
                ? RenderEffect.createChainEffect(glassEffect, frostBlur.get(blur))
                : glassEffect);
        canvas.save();
        canvas.clipPath(path);
        if (jellyOn) canvas.concat(jellyInverse);
        canvas.drawRenderNode(glassNode);
        canvas.restore();
    }

    private void recordBackdrop() {
        // The renderer frees a node's display list once a frame goes by without drawing it (the bubble
        // back in the camera, the preview hidden behind the setup guide), so record again then too.
        if (!backdropDirty && glassNode.hasDisplayList()) return;
        int cw = backdropRect.width(), ch = backdropRect.height();
        glassNode.setPosition(backdropRect);
        RecordingCanvas rc = glassNode.beginRecording(cw, ch);
        backdropDst.set(0, 0, cw, ch);
        rc.drawBitmap(backdrop, null, backdropDst, bitmapPaint);
        glassNode.endRecording();
        backdropDirty = false;
    }

    private void ensureClearPdf() {
        if (cpLens != null) return;
        cpLens = new RuntimeShader(ClearPdfGlass.ISLAND_LENS);
        cpHighlight = new RuntimeShader(ClearPdfGlass.HIGHLIGHT);
        cpVibrancy = RenderEffect.createColorFilterEffect(
                new android.graphics.ColorMatrixColorFilter(ClearPdfGlass.vibrancyMatrix()));
        cpLightPaint.setShader(lightOnly);
        cpHighlightPaint.setShader(cpHighlight);
        cpHighlightPaint.setBlendMode(BlendMode.PLUS);
    }

    /**
     * ClearPDF Glass: backdrop → vibrancy → blur → Kyant's lens with depth and colour split, then a
     * body tint, the strands light and Kyant's 45° specular rim on top. Without a backdrop the body
     * is drawn opaque, unless it sits over Android's blur ({@code overBlur}).
     */
    private void drawClearPdf(Canvas canvas, float left, float top, float w, float h, boolean overBlur) {
        ensureClearPdf();
        boolean live = live() && !overBlur;
        if (live) {
            recordBackdrop();
            cpLens.setFloatUniform("uSize", w, h);
            cpLens.setFloatUniform("uOffset", backdropRect.left - left, backdropRect.top - top);
            cpLens.setFloatUniform("uRefractionHeight", Math.min(h / 2f, ClearPdfGlass.refractionHeight(h) * edge * cpdfHeight));
            cpLens.setFloatUniform("uRefractionAmount",
                    ClearPdfGlass.refractionAmount(h, Math.min(1.8f, refraction * (1f + 0.5f * stretch))));
            cpLens.setFloatUniform("uDepthEffect", cpdfDepth);
            cpLens.setFloatUniform("uSpec7", Spectral.w7(clearPdfAberration));
            cpLens.setFloatUniform("uPrism", clearPdfAberration ? 1f : 0f);
            cpLens.setFloatUniform("uChromatic", ClearPdfGlass.CHROMATIC_ABERRATION * dispersion * (1f + 1.5f * stretch));
            if (jellyOn) cpLens.setFloatUniform("uJelly", jellyA, jellyB, jellyTx, jellyTy);
            else cpLens.setFloatUniform("uJelly", 1f, 1f, 0f, 0f);
            RenderEffect blurred = RenderEffect.createChainEffect(
                    cpBlur.get(ClearPdfGlass.blurPx(frost, dp)), cpVibrancy);
            glassNode.setRenderEffect(RenderEffect.createChainEffect(
                    RenderEffect.createRuntimeShaderEffect(cpLens, "content"), blurred));
            canvas.save();
            canvas.clipPath(path);
            if (jellyOn) canvas.concat(jellyInverse);
            canvas.drawRenderNode(glassNode);
            canvas.restore();
        }
        if (overBlur && ios27) {
            // iOS 27 over a blur: Clear <-> Tinted and Glass tint set the milk, like the live shader.
            ios27Milk(bodyRgbF);
            cpBodyPaint.setColor(Color.rgb(Math.round(255 * bodyRgbF[0]), Math.round(255 * bodyRgbF[1]), Math.round(255 * bodyRgbF[2])));
            float tintExtra = Math.max(0f, body - GlassProfile.BODY_CLEAR) / (1f - GlassProfile.BODY_CLEAR);
            cpBodyPaint.setAlpha(Math.round(255 * clamp(ios27Tinted * 0.92f + tintExtra, 0f, 1f)));
        } else {
            bodyColor(bodyRgbF);
            cpBodyPaint.setColor(Color.rgb(Math.round(255 * bodyRgbF[0]), Math.round(255 * bodyRgbF[1]), Math.round(255 * bodyRgbF[2])));
            cpBodyPaint.setAlpha(Math.round(255 * (live || overBlur ? cpBody : 1f)));
        }
        canvas.drawPath(path, cpBodyPaint);

        configure(lightOnly, -left, -top, w, h, false);
        configureLens(lightOnly, 2f, true);
        canvas.drawPath(path, cpLightPaint);

        float k = h / (ClearPdfGlass.BUTTON_HEIGHT_DP * dp);
        drawRimHighlight(canvas, left, top, w, h, Math.max(1f, ClearPdfGlass.HIGHLIGHT_WIDTH_DP * dp * k * cpdfWidth));
    }

    /** Kyant's 45° specular hairline (white or Rim colour, Rim slider, turned by the tilt light) round the island. */
    private void drawRimHighlight(Canvas canvas, float left, float top, float w, float h, float widthPx) {
        cpHighlight.setFloatUniform("uSize", w, h);
        cpHighlight.setFloatUniform("uAngle", (float) Math.toRadians(ClearPdfGlass.HIGHLIGHT_ANGLE_DEG) - lightRot);
        cpHighlight.setFloatUniform("uWidth", widthPx);
        cpHighlight.setFloatUniform("uColor", rimColor[3] > 0f ? rimColor[0] : 1f,
                rimColor[3] > 0f ? rimColor[1] : 1f, rimColor[3] > 0f ? rimColor[2] : 1f);
        cpHighlight.setFloatUniform("uAlpha", Math.min(1f, ClearPdfGlass.HIGHLIGHT_ALPHA * rim * (1f + 0.6f * stretch)));
        cpHighlightMatrix.setTranslate(left, top);
        cpHighlight.setLocalMatrix(cpHighlightMatrix);
        canvas.drawPath(path, cpHighlightPaint);
    }

    private void ensureTab() {
        ensureClearPdf();
        if (tabFinish != null) return;
        tabFinish = new RuntimeShader(ClearPdfGlass.TAB_FINISH);
        tabFinishPaint.setShader(tabFinish);
        buildTabGlow();
    }

    /** The light under the blob as a unit-radius gradient (white, {@code TAB_GLOW_ALPHA} x Glow under at the centre), scaled by a matrix. */
    private void buildTabGlow() {
        int a = Math.round(255 * Math.min(1f, ClearPdfGlass.TAB_GLOW_ALPHA * tabGlow));
        tabGlowShader = new android.graphics.RadialGradient(0f, 0f, 1f,
                new int[]{Color.argb(a, 255, 255, 255), Color.argb(a, 255, 255, 255), 0x00FFFFFF},
                new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP);
        tabGlowPaint.setShader(tabGlowShader);
    }

    /**
     * Tab glass: the island as the pressed blob of ClearPDF's sliding tab bar (GlassTabBar). The same lens
     * (refraction height 10/56 and amount 14/56 of the blob's short side, no depth effect, colour split)
     * over the wallpaper, the pill-grey surface tinted by Glass tint / Tint colour, the strands light, the
     * 4 % glint, the inner shadow (blurred 8/56 of the short side, shifted down by as much) and the 45°
     * highlight; the light under the blob is drawn around the island in {@link #drawTabGlow}. Squashing
     * along the motion is the island's jelly (uJelly bends the lens with it).
     */
    private void drawTab(Canvas canvas, float left, float top, float w, float h, boolean overBlur) {
        ensureTab();
        boolean live = live() && !overBlur;
        if (live) {
            recordBackdrop();
            cpLens.setFloatUniform("uSize", w, h);
            cpLens.setFloatUniform("uOffset", backdropRect.left - left, backdropRect.top - top);
            cpLens.setFloatUniform("uRefractionHeight", Math.min(h / 2f, h * ClearPdfGlass.TAB_LENS_HEIGHT * edge));
            cpLens.setFloatUniform("uRefractionAmount",
                    h * ClearPdfGlass.TAB_LENS_AMOUNT * Math.min(1.8f, refraction * (1f + 0.5f * stretch)) * tabLens);
            cpLens.setFloatUniform("uDepthEffect", 0f);
            cpLens.setFloatUniform("uSpec7", Spectral.w7(clearPdfAberration));
            cpLens.setFloatUniform("uPrism", clearPdfAberration ? 1f : 0f);
            cpLens.setFloatUniform("uChromatic", dispersion * (1f + 1.5f * stretch));
            if (jellyOn) cpLens.setFloatUniform("uJelly", jellyA, jellyB, jellyTx, jellyTy);
            else cpLens.setFloatUniform("uJelly", 1f, 1f, 0f, 0f);
            RenderEffect lensEffect = RenderEffect.createRuntimeShaderEffect(cpLens, "content");
            float blur = GlassProfile.blurDp(frost) * dp;
            glassNode.setRenderEffect(blur > 0.01f
                    ? RenderEffect.createChainEffect(lensEffect, frostBlur.get(blur)) : lensEffect);
            canvas.save();
            canvas.clipPath(path);
            if (jellyOn) canvas.concat(jellyInverse);
            canvas.drawRenderNode(glassNode);
            canvas.restore();
        }
        // The pill surface (GlassTabBar's hidden copy: grey, tinted toward the tint colour) fills the inside
        // and leaves the lens band at the rim clear, as the blob does; with the 4 % glint (white) and the
        // inner shadow (black 15 %). Without a backdrop the body is solid.
        tabBodyColor(bodyRgbF);
        float shadowR = Math.max(0.5f, h * ClearPdfGlass.TAB_SHADOW_SIZE * (0.6f + 0.4f * tabShadow));
        tabFinish.setFloatUniform("uSize", w, h);
        tabFinish.setFloatUniform("uBody", bodyRgbF[0], bodyRgbF[1], bodyRgbF[2]);
        tabFinish.setFloatUniform("uBodyAlpha", live || overBlur ? tabBodyA : 1f);
        tabFinish.setFloatUniform("uBand", Math.min(h / 2f, h * ClearPdfGlass.TAB_LENS_HEIGHT * edge) * ClearPdfGlass.TAB_BAND);
        tabFinish.setFloatUniform("uRimClear", live || overBlur ? ClearPdfGlass.TAB_RIM_CLEAR : 0f);
        tabFinish.setFloatUniform("uShadowR", shadowR);
        tabFinish.setFloatUniform("uShadowOff", shadowR);
        tabFinish.setFloatUniform("uShadowAlpha", Math.min(1f, ClearPdfGlass.TAB_SHADOW_ALPHA * tabShadow));
        tabFinish.setFloatUniform("uGlint", ClearPdfGlass.TAB_GLINT);
        cpHighlightMatrix.setTranslate(left, top);
        tabFinish.setLocalMatrix(cpHighlightMatrix);
        canvas.drawPath(path, tabFinishPaint);

        configure(lightOnly, -left, -top, w, h, false);
        configureLens(lightOnly, 2f, true);
        canvas.drawPath(path, cpLightPaint);

        drawRimHighlight(canvas, left, top, w, h, Math.max(1f, ClearPdfGlass.HIGHLIGHT_WIDTH_DP * dp * h / (ClearPdfGlass.TAB_BLOB_DP * dp)));
    }

    private void ensureGlint() {
        if (glintShader != null) return;
        glintShader = new android.graphics.RadialGradient(0f, 0f, 1f,
                new int[]{whiteAlpha(GLINT_ALPHA), whiteAlpha(GLINT_ALPHA * 0.45f), 0x00FFFFFF},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        glintRimShader = new android.graphics.RadialGradient(0f, 0f, 1f,
                new int[]{whiteAlpha(GLINT_RIM_ALPHA), whiteAlpha(GLINT_RIM_ALPHA * 0.4f), 0x00FFFFFF},
                new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP);
        glintPaint.setShader(glintShader);
        glintPaint.setBlendMode(BlendMode.PLUS);
        glintRimPaint.setShader(glintRimShader);
        glintRimPaint.setStyle(Paint.Style.STROKE);
        glintRimPaint.setStrokeWidth(GLINT_RIM_WIDTH_DP * dp);
    }

    private static int whiteAlpha(float a) { return Color.argb(Math.round(255 * a), 255, 255, 255); }

    /**
     * Finger glint: a soft white light centred on the finger, clipped to the island, with the rim nearest
     * the finger brightened. Drawn over any glass type, under the jelly matrix, so the finger goes back
     * through the jelly inverse like the iOS 27 touch light.
     */
    private void drawGlint(Canvas canvas, float h) {
        ensureGlint();
        float tx = touchPt[0], ty = touchPt[1];
        if (jellyOn) {
            tmpPt[0] = tx;
            tmpPt[1] = ty;
            jellyInverse.mapPoints(tmpPt);
            tx = tmpPt[0];
            ty = tmpPt[1];
        }
        int alpha = Math.round(255 * glintAmt * glintAmt * (3f - 2f * glintAmt));
        canvas.save();
        canvas.clipPath(path);
        float r = GLINT_RADIUS * h;
        glintMatrix.setScale(r, r);
        glintMatrix.postTranslate(tx, ty);
        glintShader.setLocalMatrix(glintMatrix);
        glintPaint.setAlpha(alpha);
        canvas.drawPath(path, glintPaint);
        float rr = GLINT_RIM_RADIUS * h;
        glintMatrix.setScale(rr, rr);
        glintMatrix.postTranslate(tx, ty);
        glintRimShader.setLocalMatrix(glintMatrix);
        glintRimPaint.setAlpha(alpha);
        canvas.drawPath(path, glintRimPaint);
        canvas.restore();
    }

    /** The soft light under the blob (white 15 %, radius 1.5 x the island's height), around the island. */
    private void drawTabGlow(Canvas canvas, float left, float top, float w, float h) {
        if (tabGlow <= 0.001f) return;
        ensureTab();
        float radius = ClearPdfGlass.TAB_GLOW_RADIUS * h;
        tabGlowMatrix.setScale(radius, radius);
        tabGlowMatrix.postTranslate(left + w / 2f, top + h / 2f);
        tabGlowShader.setLocalMatrix(tabGlowMatrix);
        tabGlowPaint.setAlpha(Math.round(255 * Math.min(1f, intro)));
        canvas.save();
        canvas.clipOutPath(path);
        canvas.drawCircle(left + w / 2f, top + h / 2f, radius, tabGlowPaint);
        canvas.restore();
    }

    /** The pill's grey (0x404044), or a light grey on the light orb, milky when Frosted, tinted toward the tint colour like bodyColor. */
    private void tabBodyColor(float[] out) {
        float a = tintColor[3] * tintK;
        float milk = lerp(0.6f, 0.97f, light);
        for (int i = 0; i < 3; i++) {
            float base = lerp(lerp(ClearPdfGlass.TAB_PILL[i], ClearPdfGlass.TAB_PILL_LIGHT, light), milk, ClearPdfGlass.TAB_FROST_MILK * frost);
            float target = lerp(tintColor[i] * 0.45f, lerp(1f, tintColor[i], 0.6f), light);
            out[i] = lerp(base, target, a);
        }
    }

    /** iOS 27 Regular glass shadow just below the island (outside it). */
    private void drawShadow(Canvas canvas) {
        // iOS 27 glass casts a deeper shadow as it grows (Apple: "thicker when larger").
        float strength = ios27Look ? intro * lerp(0.6f, 1.15f, Math.max(0f, Math.min(1f, progress))) : intro;
        if (strength <= 0.01f || shadowK <= 0f) return;
        shadowPaint.setAlpha(Math.round(255 * Math.min(1f, GlassProfile.shadowAlpha(light) * strength * shadowK)));
        canvas.save();
        canvas.clipOutPath(path);
        canvas.translate(0f, GlassProfile.SHADOW_OFFSET_DP * dp);
        canvas.drawPath(path, shadowPaint);
        canvas.restore();
    }

    /**
     * Glow: the strands light drawn again into a blurred layer and added back as light inside the
     * island and just below it. Ribbon glow sets the strength.
     */
    private void drawBloom(Canvas canvas, float left, float top, float w, float h, float n) {
        float strength = GlassProfile.BLOOM_STRENGTH * Math.min(1f, glow / DEFAULT_GLOW) * intro;
        if (strength <= 0.01f) return;
        configure(lightOnly, -left, -top, w, h, false);
        configureLens(lightOnly, n, true);
        float radius = GlassProfile.BLOOM_RADIUS * w;
        int pad = Math.round(radius * 2f);
        int nl = Math.round(left) - pad;
        int nt = Math.round(top) - pad;
        int nw = Math.round(w) + 2 * pad;
        int nh = Math.round(h) + 2 * pad;
        bloomNode.setPosition(nl, nt, nl + nw, nt + nh);
        RecordingCanvas rc = bloomNode.beginRecording(nw, nh);
        rc.translate(-nl, -nt);
        rc.drawPath(path, bloomPaint);
        bloomNode.endRecording();
        bloomNode.setRenderEffect(bloomBlur.get(radius));
        bloomLayerPaint.setAlpha(Math.round(255 * Math.min(1f, strength)));
        bloomNode.setUseCompositingLayer(true, bloomLayerPaint);
        canvas.save();
        canvas.clipPath(path);
        canvas.drawRenderNode(bloomNode);
        canvas.restore();

        float shift = GlassProfile.BLOOM_BELOW_SHIFT * h;
        float radiusBelow = GlassProfile.BLOOM_BELOW_RADIUS * w;
        int padBelow = Math.round(radiusBelow * 2f);
        int bl = Math.round(left) - padBelow;
        int bt = Math.round(top) - padBelow;
        int bw = Math.round(w) + 2 * padBelow;
        int bh = Math.round(h + shift) + 2 * padBelow;
        bloomBelowNode.setPosition(bl, bt, bl + bw, bt + bh);
        RecordingCanvas bc = bloomBelowNode.beginRecording(bw, bh);
        bc.translate(-bl, -bt + shift);
        bc.drawPath(path, bloomPaint);
        bloomBelowNode.endRecording();
        bloomBelowNode.setRenderEffect(bloomBelowBlur.get(radiusBelow));
        bloomBelowPaint.setAlpha(Math.round(255 * Math.min(1f, GlassProfile.BLOOM_BELOW_STRENGTH * strength)));
        bloomBelowNode.setUseCompositingLayer(true, bloomBelowPaint);
        canvas.save();
        canvas.clipOutPath(path);
        canvas.clipRect(left - padBelow, top + h * 0.5f, left + w + padBelow, top + h + shift + padBelow);
        canvas.drawRenderNode(bloomBelowNode);
        canvas.restore();
    }

    private final float[] bodyRgbF = new float[3];

    /**
     * The colour of the glass body (the dark orb's near-black, the light orb's white) tinted by the tint
     * colour: it tints, it never replaces. Same blend as StrandsLight.orbShade.
     */
    private void bodyColor(float[] out) {
        float a = tintColor[3] * tintK;
        for (int i = 0; i < 3; i++) {
            float dark = lerp(tintColor[3] > 0f ? 0.04f : 0f, tintColor[i] * 0.45f, a);
            float lit = lerp(1f, tintColor[i], a * 0.6f);
            out[i] = lerp(dark, lit, light);
        }
    }

    /** iOS 27's milk (Ios27GlassShader): white in light mode, near-black in dark mode, tinted by the tint colour. */
    private void ios27Milk(float[] out) {
        float a = tintColor[3] * tintK * lerp(1f, 0.6f, light);
        for (int i = 0; i < 3; i++) {
            out[i] = lerp(lerp(0.06f, 0.96f, light), lerp(tintColor[i] * 0.45f, tintColor[i], light), a);
        }
    }

    /** Blur radius of the glass over Android's blur: Clear <-> Frosted, or iOS 27's own light diffusion. */
    private float overBlurDp() {
        return ios27 ? GlassProfile.ios27BlurDp(progress, ios27ForcedFrost)
                : SYSTEM_BLUR_MIN_DP + (SYSTEM_BLUR_MAX_DP - SYSTEM_BLUR_MIN_DP) * frost;
    }

    private float bodyLuminance() {
        bodyColor(bodyRgbF);
        return 0.2126f * bodyRgbF[0] + 0.7152f * bodyRgbF[1] + 0.0722f * bodyRgbF[2];
    }

    static float smoothstep(float a, float b, float x) {
        float t = clamp((x - a) / (b - a), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private static void unpack(int argb, float[] out) {
        out[0] = Color.red(argb) / 255f;
        out[1] = Color.green(argb) / 255f;
        out[2] = Color.blue(argb) / 255f;
        out[3] = argb == 0 ? 0f : 1f;
    }

    /** Tilt light: the rim light's rotation in radians. Redraws only when it moved more than 0.5°. */
    void setLightRotation(float radians) {
        if (Math.abs(radians - lightRot) < 0.0087f) return;
        lightRot = radians;
        invalidate();
    }

    private static float clamp(float x, float lo, float hi) { return Math.max(lo, Math.min(hi, x)); }
}
