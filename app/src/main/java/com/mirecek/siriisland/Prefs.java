package com.mirecek.siriisland;

import android.content.Context;
import android.content.SharedPreferences;

/** User settings, shared by the settings screen and the accessibility service (same process). */
final class Prefs {
    static final String FILE = "siri_island";
    static final String ENABLED = "enabled";
    static final String SIZE_PERCENT = "size_percent";
    static final String OFFSET_DP = "offset_dp";
    /**
     * What is behind the island: MODE_LIQUID (the lens bends it; needs Shizuku, Android's blur stands
     * in until it runs), MODE_BLUR (Android's blur only, no Shizuku) or MODE_OFF (the island's own body).
     */
    static final String GLASS_MODE = "glass_mode";
    static final String MODE_LIQUID = "liquid";
    static final String MODE_BLUR = "blur";
    static final String MODE_OFF = "off";
    /** Before 1.56: the Liquid glass switch, read once to pick the first glass mode. */
    private static final String OLD_LIQUID_GLASS = "liquid_glass";
    static final String TINT_PERCENT = "tint_percent_v3";
    static final String GLASS_FROST = "glass_frost";
    static final String THEME = "theme";
    static final String WAVE_STYLE = "wave_style";
    static final String SHAPE = "shape";
    static final String AUDIO_SOURCE = "audio_source";
    static final String SENSITIVITY = "sensitivity";
    static final String WAVINESS = "waviness";
    static final String STRANDS_REACTION = "strands_reaction";
    // React Bits Strands props (sliders store percent; 100 = the React Bits default).
    static final String STRANDS_COUNT = "strands_count";
    static final String STRANDS_AMPLITUDE = "strands_amplitude";
    static final String STRANDS_SPREAD = "strands_spread";
    static final String STRANDS_THICKNESS = "strands_thickness";
    static final String STRANDS_TAPER = "strands_taper";
    static final String STRANDS_INTENSITY = "strands_intensity";
    static final String STRANDS_SATURATION = "strands_saturation";
    static final String STRANDS_HUE = "strands_hue";
    static final String STRANDS_SPEED = "strands_speed";
    static final String STRANDS_ENERGY = "strands_energy";
    static final String GLASS_REFRACTION = "glass_refraction";
    static final String GLASS_DISPERSION = "glass_dispersion";
    static final String GLASS_RIM = "glass_rim";
    static final String STRETCH_REACT = "stretch_react";
    static final String LAUNCH_SOUND = "launch_sound";
    static final String SOUND_STYLE = "sound_style";
    static final String SOUND_VOLUME = "sound_volume";
    /** Packages whose windows open the island (string set). */
    static final String TRIGGER_APPS = "trigger_apps";
    /** Home-screen widgets: idle loop (off by default) and the theme-change pop. */
    static final String WIDGET_IDLE = "widget_idle";
    static final String WIDGET_THEME_ANIM = "widget_theme_anim";
    /** Widgets bend the real wallpaper behind them (needs Shizuku on HyperOS); off: frosted art. */
    static final String WIDGET_GLASS = "widget_glass";
    /** Live widget glass: redrawn while the widgets' page is on screen, WIDGET_LIVE_RATE times a second. */
    static final String WIDGET_LIVE = "widget_live";
    static final String WIDGET_LIVE_RATE = "widget_live_rate";
    /** Switch widget glass: 0 clear … 100 fully frosted (default 70, the theme widget's look). */
    static final String WIDGET_SWITCH_BLUR = "widget_switch_blur";

    static final String STYLE_PRISM = "prism";
    static final String STYLE_CLASSIC = "classic";
    static final String STYLE_BUBBLE = "bubble";
    static final String STYLE_IOS27 = "ios27";
    static final String CUSTOM_SOUND_URI = "custom_sound_uri";
    static final String GLOW = "glow_percent";
    static final String THINKING_ANIM = "thinking_animation";
    static final String GLASS_KIND = "glass_kind";
    static final String GLASS_STRANDS = "strands";
    static final String GLASS_3D = "3d";
    /** Kyant's AndroidLiquidGlass lens as in ClearPDF's buttons (ClearPdfGlass). */
    static final String GLASS_CLEARPDF = "clearpdf";
    /** iOS 27 Liquid Glass (a ball lens with a darkened edge and two-sided speculars). */
    static final String GLASS_IOS27 = "ios27";
    /** ClearPDF's sliding menu-bar glass: the pressed tab-bar blob (GlassTabBar), drawn as the island. */
    static final String GLASS_TAB = "tab";
    /** iOS 27 glass: 0 Clear .. 100 Tinted. */
    static final String IOS27_TINTED = "ios27_tinted";
    /** Island glass colours, ARGB; 0 = Auto (today's colours). */
    static final String GLASS_TINT_COLOR = "glass_tint_color";
    static final String GLASS_RIM_COLOR = "glass_rim_color";
    /** Light follows tilt strength, percent: 0 = off, 100 = a ±30° tilt turns the light ±60°, 200 = twice that. */
    static final String GLASS_TILT_STRENGTH = "glass_tilt_strength";
    /** The on/off switch before the strength slider; read only when no strength is stored yet (on = 100 %). */
    private static final String OLD_TILT_LIGHT = "glass_tilt_light";
    /** Strands lens options (percent; curve 50 = today). */
    static final String STRANDS_CURVE = "strands_curve";
    static final String STRANDS_FILL = "strands_fill";
    static final String STRANDS_HAZE = "strands_haze";
    /** 3D glass options (percent, 100 = today). */
    static final String G3D_IOR = "g3d_ior";
    static final String G3D_THICK = "g3d_thick";
    static final String G3D_REFLECTION = "g3d_reflection";
    /** ClearPDF Glass options (percent, 100 = today; depth effect on = today). */
    static final String CPDF_HEIGHT = "cpdf_height";
    static final String CPDF_DEPTH = "cpdf_depth";
    static final String CPDF_WIDTH = "cpdf_width";
    /** Tab glass options (percent, 100 = today). */
    static final String TAB_LENS = "tab_lens";
    static final String TAB_SHADOW = "tab_shadow";
    static final String TAB_GLOW = "tab_glow";
    /** The user's saved glass presets, JSON (see GlassPresets). Kept by Reset to defaults. */
    static final String GLASS_PRESETS_USER = "glass_presets_user";
    /** The first-start setup guide was seen (or the app was already set up). Kept by Reset to defaults. */
    static final String ONBOARDED = "onboarded";
    /** Bounce / jiggle strength for every glass style, 0..200 % (100 = the original feel). */
    static final String BOUNCE = "bounce_percent";
    static final String STYLE_STRANDS = "strands";
    static final String SHAPE_ISLAND = "island";
    static final String SHAPE_ORB = "orb";

    static final int SIZE_MIN = 70;
    static final int SIZE_MAX = 140;
    static final int OFFSET_MIN = -20;
    static final int OFFSET_MAX = 40;

    private Prefs() {}

    static SharedPreferences get(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) { return get(c).getBoolean(ENABLED, true); }

    static boolean onboarded(Context c) { return get(c).getBoolean(ONBOARDED, false); }

    static java.util.Set<String> triggerApps(Context c) {
        return java.util.Set.copyOf(get(c).getStringSet(TRIGGER_APPS, Assistants.DEFAULT));
    }

    static void setTrigger(Context c, String pkg, boolean on) {
        java.util.Set<String> s = new java.util.HashSet<>(triggerApps(c));
        if (on) s.add(pkg);
        else s.remove(pkg);
        get(c).edit().putStringSet(TRIGGER_APPS, s).apply();
    }

    static boolean widgetIdle(Context c) { return get(c).getBoolean(WIDGET_IDLE, false); }

    static boolean widgetThemeAnim(Context c) { return get(c).getBoolean(WIDGET_THEME_ANIM, true); }

    /** Island size multiplier, 0.7–1.4. */
    static float scale(Context c) { return get(c).getInt(SIZE_PERCENT, 100) / 100f; }

    /** Extra vertical shift of the expanded island in dp; the collapsed state always sits on the camera. */
    static int offsetDp(Context c) { return get(c).getInt(OFFSET_DP, 0); }

    
    static String glassMode(Context c) {
        String mode = get(c).getString(GLASS_MODE, null);
        if (mode != null) return mode;
        return get(c).getBoolean(OLD_LIQUID_GLASS, true) ? MODE_LIQUID : MODE_OFF;
    }

    /** Any glass (lens or Android's blur) instead of the island's own solid body. */
    static boolean liquidGlass(Context c) { return !MODE_OFF.equals(glassMode(c)); }

    /** The lens over a captured backdrop (Shizuku), not just Android's blur. */
    static boolean glassLens(Context c) { return MODE_LIQUID.equals(glassMode(c)); }
    static boolean widgetGlass(Context c) { return get(c).getBoolean(WIDGET_GLASS, true); }
    static boolean widgetLive(Context c) { return get(c).getBoolean(WIDGET_LIVE, false); }
    static int widgetLiveRate(Context c) { return Math.max(1, Math.min(5, get(c).getInt(WIDGET_LIVE_RATE, 3))); }

    static Themes.Theme theme(Context c) { return Themes.byId(get(c).getString(THEME, "rainbow")); }

    static String waveStyle(Context c) { return get(c).getString(WAVE_STYLE, STYLE_STRANDS); }

    /** Audio file picked by the user for the launch sound, or null. */
    static String customSound(Context c) { return get(c).getString(CUSTOM_SOUND_URI, null); }

    /** Orb: a round iPad/Mac-style drop instead of the iPhone island capsule. */
    static boolean orb(Context c) { return SHAPE_ORB.equals(get(c).getString(SHAPE, SHAPE_ISLAND)); }

    static String audioSource(Context c) { return get(c).getString(AUDIO_SOURCE, VoiceActivity.SOURCE_MIC); }

    /** Sound gain; the default 54 maps to 1.0 (same default point as 超级岛 PRO's 0.54). */
    static float sensitivity(Context c) { return get(c).getInt(SENSITIVITY, 54) / 54f; }

    /** Wave frequency multiplier; default 82 maps to 1.0. */
    static float waviness(Context c) { return get(c).getInt(WAVINESS, 82) / 82f; }

    /** How strongly the voice drives the Strands wave, 0.25..3 (100 % on the slider = 1). */
    static float strandsReaction(Context c) { return get(c).getInt(STRANDS_REACTION, 100) / 100f; }

    /** Integer slider value / 100 (Strands props: 100 % = React Bits default). */
    static float pct(Context c, String key, int def) { return get(c).getInt(key, def) / 100f; }

    static float widgetSwitchBlur(Context c) { return pct(c, WIDGET_SWITCH_BLUR, 70); }

    /** Strands shown inside the bulge, 1..3. */
    static int strandsCount(Context c) { return Math.max(1, Math.min(3, get(c).getInt(STRANDS_COUNT, 3))); }

    /** Idle energy while listening in silence, 0..1 (Strands' energy; 0 rests as a calm white line). */
    static float strandsEnergy(Context c) { return pct(c, STRANDS_ENERGY, Math.round(StrandsMotion.REST * 100)); }

    /** Glass and light react to the jelly stretch (lean, refraction, rim). */
    static boolean stretchReact(Context c) { return get(c).getBoolean(STRETCH_REACT, true); }

    static boolean launchSound(Context c) { return get(c).getBoolean(LAUNCH_SOUND, true); }

    static String soundStyle(Context c) { return get(c).getString(SOUND_STYLE, LaunchSound.STYLES[0]); }

    /** Launch sound volume, 1..10. */
    static int soundVolume(Context c) { return get(c).getInt(SOUND_VOLUME, 7); }

    /** Strength of the light the ribbon throws onto the island, 0..2 (50% on the slider = original). */
    static float glow(Context c) { return get(c).getInt(GLOW, 35) / 50f; }

    /** While Xiao Ai thinks: calm, pulsing strands (on) or keep listening (off). */
    static boolean thinkingAnimation(Context c) { return get(c).getBoolean(THINKING_ANIM, true); }

    /** Extra darkness of the clear glass, 0..1. Default 0: Apple's clear iOS 27 glass. */
    static float tint(Context c) { return get(c).getInt(TINT_PERCENT, 0) / 100f; }

    /**
     * Clear (0, Apple's lens) to frosted (1, blurred). Forced to 1 while Android's High contrast
     * text is on, so text behind the island stays readable.
     */
    static float frost(Context c) {
        if (highContrastText(c)) return 1f;
        return get(c).getInt(GLASS_FROST, 0) / 100f;
    }

    /** 3D glass (React Bits Fluid Glass) instead of the Strands lens. */
    static boolean glass3d(Context c) { return GLASS_3D.equals(glassKind(c)); }

    static boolean glassClearPdf(Context c) { return GLASS_CLEARPDF.equals(glassKind(c)); }

    static boolean glassIos27(Context c) { return GLASS_IOS27.equals(glassKind(c)); }

    static boolean glassTab(Context c) { return GLASS_TAB.equals(glassKind(c)); }

    /** Off under Reduce Motion: the light stays put. */
    static boolean tiltLight(Context c) { return tiltStrengthPct(c) > 0 && !reduceMotion(c); }

    static int tiltStrengthPct(Context c) {
        SharedPreferences p = get(c);
        if (p.contains(GLASS_TILT_STRENGTH)) return p.getInt(GLASS_TILT_STRENGTH, 0);
        return p.getBoolean(OLD_TILT_LIGHT, false) ? 100 : 0;
    }

    static String glassKind(Context c) { return get(c).getString(GLASS_KIND, GLASS_STRANDS); }

    /** Bounce strength 0 (none) .. 1 (original) .. 2 (very springy). */
    static float bounce(Context c) { return get(c).getInt(BOUNCE, 100) / 100f; }

    /** Soft glint under the finger while the island is dragged (not part of a glass preset). */
    static final String ISLAND_GLINT = "island_glint";
    /** Overshoot of the opening out of the camera, 0..200 % (0 = no overshoot; not part of a glass preset). */
    static final String OPEN_BOUNCE = "open_bounce_percent";

    /** Finger glint on; off under Reduce Motion. */
    static boolean islandGlint(Context c) { return get(c).getBoolean(ISLAND_GLINT, false) && !reduceMotion(c); }

    /** Open bounce 0 (none) .. 1 (a clear overshoot) .. 2 (very springy); 0 under Reduce Motion. */
    static float openBounce(Context c) { return reduceMotion(c) ? 0f : get(c).getInt(OPEN_BOUNCE, 0) / 100f; }

    /** ClearPDF colour aberration: wider, vivid prism bands wherever the glass bends the picture, instead of the soft fringe (not part of a glass preset). */
    static final String CLEARPDF_ABERRATION = "clearpdf_aberration";

    static boolean clearPdfAberration(Context c) { return get(c).getBoolean(CLEARPDF_ABERRATION, false); }

    /** How the bubble springs when held and let go (not part of a glass preset). */
    static final String BOUNCE_STYLE = "bounce_style";
    /** The jelly pull and its release spring only, as before 1.59. */
    static final String BOUNCE_CLASSIC = "classic";
    /** Plus ClearPDF's press swell and velocity squash. */
    static final String BOUNCE_CLEARPDF = "clearpdf";

    static boolean clearPdfBounce(Context c) {
        return BOUNCE_CLEARPDF.equals(get(c).getString(BOUNCE_STYLE, BOUNCE_CLEARPDF));
    }

    /** Updates from the GitHub releases (not part of a glass preset). */
    static final String UPDATE_MODE = "update_mode";
    /** Check daily and install new versions on their own. */
    static final String UPDATE_AUTO = "auto";
    /** Check daily and ask before installing. */
    static final String UPDATE_ASK = "ask";
    static final String UPDATE_OFF = "off";
    /** The version being installed, until the new copy starts (it then says it updated). */
    static final String UPDATE_INSTALLING = "update_installing";
    static final String UPDATE_LAST_CHECK = "update_last_check";
    static final String ASKED_NOTIFY = "asked_notify";

    static String updateMode(Context c) { return get(c).getString(UPDATE_MODE, UPDATE_AUTO); }

    /** Bubble glass extras (percent; 100 = the look before these settings existed, brightness 0). */
    static final String GLASS_VIBRANCY = "glass_vibrancy";
    static final String GLASS_BRIGHTNESS = "glass_brightness";
    static final String GLASS_EDGE = "glass_edge";
    static final String GLASS_SHADOW = "glass_shadow";
    /** Switches and sliders (percent; 100 = the 1.51 feel). */
    static final String CTRL_LENS = "ctrl_lens";
    static final String CTRL_PRESS = "ctrl_press";
    static final String CTRL_STRETCH = "ctrl_stretch";
    static final String CTRL_CHROMA = "ctrl_chroma";
    static final String CTRL_HIGHLIGHT = "ctrl_highlight";
    static final String CTRL_SPEED = "ctrl_speed";

    /**
     * How the glass switches, sliders and tab bars look and feel, read when a touch starts. All 1 =
     * default: lens refraction, press swell, drag stretch, spring speed (0.5..2), bounce strength,
     * chromatic aberration (colour fringes at the lens edge) and highlight (rim and glint light).
     */
    record Feel(float lens, float press, float stretch, float speed, float bounce, float chroma, float highlight) {}

    static Feel feel(Context c) {
        SharedPreferences p = get(c);
        return new Feel(p.getInt(CTRL_LENS, 100) / 100f, p.getInt(CTRL_PRESS, 100) / 100f,
                p.getInt(CTRL_STRETCH, 100) / 100f, Math.max(0.5f, p.getInt(CTRL_SPEED, 100) / 100f), bounce(c),
                p.getInt(CTRL_CHROMA, 100) / 100f, p.getInt(CTRL_HIGHLIGHT, 100) / 100f);
    }

    /** The system is in dark mode: dark orb; otherwise the light frosted orb. */
    static boolean night(Context c) {
        int mode = c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** Android's "Remove animations" (animator duration scale 0). */
    static boolean reduceMotion(Context c) {
        return android.provider.Settings.Global.getFloat(c.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
    }

    static boolean highContrastText(Context c) {
        try {
            return android.provider.Settings.Secure.getInt(
                    c.getContentResolver(), "high_text_contrast_enabled", 0) == 1;
        } catch (SecurityException e) {
            // Not readable on this build: the user's slider applies.
            return false;
        }
    }
}
