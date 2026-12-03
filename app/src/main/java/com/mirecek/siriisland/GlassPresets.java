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

    /** The 12 values a preset sets. */
    static final String[] KEYS = {
            Prefs.GLASS_FROST, Prefs.TINT_PERCENT, Prefs.GLASS_REFRACTION, Prefs.GLASS_DISPERSION,
            Prefs.GLASS_RIM, Prefs.GLASS_VIBRANCY, Prefs.GLASS_BRIGHTNESS, Prefs.GLASS_EDGE,
            Prefs.GLASS_SHADOW, Prefs.BOUNCE, Prefs.GLASS_TINT_COLOR, Prefs.GLASS_RIM_COLOR,
    };
    /** Their defaults: the look before presets existed (= the Default preset). */
    static final int[] DEFAULTS = {0, 0, 100, 100, 100, 100, 0, 100, 100, 100, 0, 0};

    static final int MAX_NAME = 24;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;

    static final class Preset {
        final String name;
        final boolean builtIn;
        final int[] values;

        Preset(String name, boolean builtIn, int[] values) {
            this.name = name;
            this.builtIn = builtIn;
            this.values = values;
        }
    }

    /**
     * Starting values, tuned on the phone (spec §3.1). Order: frost, tint, refraction, dispersion,
     * rim, vibrancy, brightness, edge, shadow, bounce, tint colour, rim colour.
     */
    static final List<Preset> BUILT_IN = Collections.unmodifiableList(Arrays.asList(
            new Preset("Default", true, DEFAULTS.clone()),
            new Preset("Apple", true, new int[]{15, 10, 110, 60, 90, 140, 5, 110, 80, 100, 0, 0}),
            new Preset("Clear", true, new int[]{0, 0, 140, 120, 120, 100, 0, 120, 60, 80, 0, 0}),
            new Preset("Frosted", true, new int[]{85, 20, 70, 40, 80, 120, 10, 90, 100, 70, WHITE, 0}),
            new Preset("Dark", true, new int[]{40, 60, 90, 50, 70, 80, -25, 100, 140, 60, BLACK, 0}),
            new Preset("Vivid", true, new int[]{10, 15, 130, 220, 150, 190, 5, 120, 100, 140, 0, 0})));

    /** The first preset (built-ins first, then saved) whose 12 values equal {@code current}; null = Custom. */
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

    /** Saved presets from JSON; malformed or empty input gives an empty list. Missing keys use defaults. */
    static List<Preset> parse(String json) {
        List<Preset> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                JSONObject vals = o.optJSONObject("values");
                int[] v = DEFAULTS.clone();
                for (int k = 0; k < KEYS.length; k++) {
                    if (vals != null && vals.has(KEYS[k])) v[k] = vals.getInt(KEYS[k]);
                }
                out.add(new Preset(o.getString("name"), false, v));
            }
        } catch (JSONException e) {
            return new ArrayList<>();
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
