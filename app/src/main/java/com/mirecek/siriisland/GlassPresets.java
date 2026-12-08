package com.mirecek.siriisland;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Island glass presets: the built-in looks, matching the current settings by value (no "selected
 * preset" is stored, so Custom can never be wrong), and the user's saved presets as JSON.
 * Pure Java: the Android side is {@link PresetStore}.
 */
final class GlassPresets {
    private GlassPresets() {}

    /**
     * The 25 values a preset sets: the shared glass sliders and colours, then every per-type option
     * and iOS 27's Clear <-> Tinted. Never the glass mode or type, React to stretch, the controls
     * section or the tilt light.
     */
    static final String[] KEYS = {
            Prefs.GLASS_FROST, Prefs.TINT_PERCENT, Prefs.GLASS_REFRACTION, Prefs.GLASS_DISPERSION,
            Prefs.GLASS_RIM, Prefs.GLASS_VIBRANCY, Prefs.GLASS_BRIGHTNESS, Prefs.GLASS_EDGE,
            Prefs.GLASS_SHADOW, Prefs.BOUNCE, Prefs.GLASS_TINT_COLOR, Prefs.GLASS_RIM_COLOR,
            Prefs.STRANDS_CURVE, Prefs.STRANDS_FILL, Prefs.STRANDS_HAZE,
            Prefs.G3D_IOR, Prefs.G3D_THICK, Prefs.G3D_REFLECTION,
            Prefs.CPDF_HEIGHT, Prefs.CPDF_DEPTH, Prefs.CPDF_WIDTH, Prefs.IOS27_TINTED,
            Prefs.TAB_LENS, Prefs.TAB_SHADOW, Prefs.TAB_GLOW,
    };
    /** iOS 27's Clear <-> Tinted at its default. */
    static final int IOS27_TINTED_DEFAULT = 15;
    /** Their defaults: the look before presets existed (= the Default preset). */
    static final int[] DEFAULTS = {0, 0, 100, 100, 100, 100, 0, 100, 100, 100, 0, 0,
            50, 100, 100, 100, 100, 100, 100, 1, 100, IOS27_TINTED_DEFAULT, 100, 100, 100};

    /** Keys stored as booleans in the settings (a preset holds them as 1 / 0); every other key is an int. */
    static boolean isBoolean(String key) { return Prefs.CPDF_DEPTH.equals(key); }

    static final int MAX_NAME = 24;

    static final class Preset {
        final String name;
        final boolean builtIn;
        private final int[] values;

        Preset(String name, boolean builtIn, int[] values) {
            this.name = name;
            this.builtIn = builtIn;
            this.values = values.clone();
        }

        /** A copy of the values, in KEYS order. */
        int[] values() { return values.clone(); }
    }

    /**
     * The valid range of each value, in KEYS order, which is also its slider's range (colours and the
     * switch are never read from here). 3D glass thickness reaches below its slider (50): the built-in Clear sits at 30.
     */
    static final int[] MIN = {0, 0, 0, 0, 0, 0, -50, 40, 0, 0, 0, 0,
            0, 0, 0, 50, 30, 0, 50, 0, 50, 0, 0, 0, 0};
    static final int[] MAX = {100, 90, 180, 300, 200, 200, 50, 200, 200, 200, 0, 0,
            100, 200, 200, 200, 200, 200, 200, 1, 400, 100, 200, 200, 200};

    /** Index of {@code key} in KEYS. */
    static int indexOf(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        throw new IllegalArgumentException(key);
    }

    /** Keys holding an ARGB colour (0 = Auto). */
    static boolean isColour(String key) { return Prefs.GLASS_TINT_COLOR.equals(key) || Prefs.GLASS_RIM_COLOR.equals(key); }

    /** {@code value} forced into the valid range of KEYS[index]: sliders clamp, the switch is 0 / 1, colours are Auto or opaque. */
    static int clamp(int index, int value) {
        if (isColour(KEYS[index])) return value == 0 ? 0 : value | 0xFF000000;
        return Math.max(MIN[index], Math.min(MAX[index], value));
    }

    /**
     * Built-in looks, tuned on the phone on the Strands type (the default) and checked on the others.
     * Order: KEYS. Frost, tint, refraction, colour split, rim, vibrancy, brightness, edge depth, shadow,
     * bounce, tint colour, rim colour | Strands: curve, light inside, haze | 3D: density, thickness,
     * reflection | ClearPDF: lens height, depth effect, highlight width | iOS 27: Clear-Tinted |
     * Tab glass: lens strength, inner shadow, glow under.
     */
    static final List<Preset> BUILT_IN = Collections.unmodifiableList(Arrays.asList(
            new Preset("Default", true, DEFAULTS.clone()),
            // Clean and bright: a crisp rim, slightly vivid, little frost.
            new Preset("Apple", true, new int[]{15, 10, 105, 60, 140, 140, 5, 105, 80, 100, 0, 0,
                    50, 100, 100, 110, 100, 120, 100, 1, 100, 15, 100, 100, 110}),
            // Crisp clear glass: the text behind stays readable (a gentle lens that never folds at the rim),
            // a thin bright edge.
            new Preset("Clear", true, new int[]{0, 0, 35, 40, 130, 110, 0, 100, 50, 80, 0, 0,
                    15, 70, 40, 100, 30, 130, 80, 1, 60, 0, 70, 60, 80}),
            // Soft milky blur of the wallpaper with a light cool cast and hazy edges.
            new Preset("Frosted", true, new int[]{100, 30, 60, 30, 80, 115, 15, 90, 100, 70, 0xFFE6EAF2, 0,
                    35, 70, 200, 100, 130, 60, 120, 1, 150, 55, 80, 70, 130}),
            // Smoky dark glass; the strands stay bright inside it.
            new Preset("Dark", true, new int[]{40, 10, 90, 40, 70, 70, -25, 100, 150, 60, 0, 0,
                    50, 130, 60, 110, 120, 70, 100, 1, 80, 80, 90, 130, 60}),
            // Saturated and bright, with a clean colour split on the rim.
            new Preset("Vivid", true, new int[]{10, 10, 110, 150, 150, 190, 5, 105, 100, 140, 0, 0,
                    50, 140, 100, 120, 100, 170, 130, 1, 160, 8, 130, 100, 160})));

    /** The first preset (built-ins first, then saved) whose values equal {@code current}; null = Custom. */
    static Preset match(int[] current, List<Preset> saved) {
        for (Preset p : BUILT_IN) if (Arrays.equals(p.values, current)) return p;
        for (Preset p : saved) if (Arrays.equals(p.values, current)) return p;
        return null;
    }

    /** Trimmed name, or null if empty, longer than MAX_NAME or a built-in's name (any case). */
    static String validateName(String raw) {
        if (raw == null) return null;
        String n = raw.trim();
        if (n.isEmpty() || n.length() > MAX_NAME) return null;
        String low = n.toLowerCase(Locale.ROOT);
        for (Preset p : BUILT_IN) if (p.name.toLowerCase(Locale.ROOT).equals(low)) return null;
        return n;
    }

    /**
     * Saved presets from JSON; malformed or empty input gives an empty list. A malformed entry, one
     * with an invalid name or a duplicate name (any case) is skipped; the rest still load. Missing keys use defaults.
     */
    static List<Preset> parse(String json) {
        List<Preset> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        JSONArray arr;
        try {
            arr = new JSONArray(json);
        } catch (JSONException e) {
            return out;
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < arr.length(); i++) {
            try {
                JSONObject o = arr.getJSONObject(i);
                String name = validateName(o.getString("name"));
                if (name == null || !seen.add(name.toLowerCase(Locale.ROOT))) continue;
                JSONObject vals = o.optJSONObject("values");
                int[] v = DEFAULTS.clone();
                for (int k = 0; k < KEYS.length; k++) {
                    if (vals != null && vals.has(KEYS[k])) v[k] = vals.getInt(KEYS[k]);
                }
                out.add(new Preset(name, false, v));
            } catch (JSONException e) {
                // this entry only
            }
        }
        return out;
    }

    static String serialize(List<Preset> saved) {
        JSONArray arr = new JSONArray();
        try {
            for (Preset p : saved) {
                JSONObject vals = new JSONObject();
                for (int k = 0; k < KEYS.length; k++) vals.put(KEYS[k], p.values[k]);
                arr.put(new JSONObject().put("name", p.name).put("values", vals));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e); // only thrown for NaN/Infinity, which ints can't be
        }
        return arr.toString();
    }
}
