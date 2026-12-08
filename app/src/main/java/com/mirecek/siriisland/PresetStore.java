package com.mirecek.siriisland;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Glass presets against the real settings: read, apply and edit the user's saved presets. */
final class PresetStore {
    private PresetStore() {}

    static int[] current(Context c) {
        SharedPreferences p = Prefs.get(c);
        int[] v = new int[GlassPresets.KEYS.length];
        for (int i = 0; i < v.length; i++) {
            String key = GlassPresets.KEYS[i];
            v[i] = GlassPresets.isBoolean(key)
                    ? (p.getBoolean(key, GlassPresets.DEFAULTS[i] != 0) ? 1 : 0)
                    : p.getInt(key, GlassPresets.DEFAULTS[i]);
        }
        return v;
    }

    static List<GlassPresets.Preset> saved(Context c) {
        return GlassPresets.parse(Prefs.get(c).getString(Prefs.GLASS_PRESETS_USER, null));
    }

    /** The saved presets exactly as stored (JSON), for callers that cache by it. */
    static String savedJson(Context c) {
        return Prefs.get(c).getString(Prefs.GLASS_PRESETS_USER, null);
    }

    /** Writes all values in one commit, so the island and preview redraw once. */
    static void apply(Context c, GlassPresets.Preset preset) {
        SharedPreferences.Editor e = Prefs.get(c).edit();
        int[] values = preset.values();
        for (int i = 0; i < GlassPresets.KEYS.length; i++) {
            String key = GlassPresets.KEYS[i];
            if (GlassPresets.isBoolean(key)) e.putBoolean(key, values[i] != 0);
            else e.putInt(key, values[i]);
        }
        e.commit();
    }

    /** The first saved preset whose values equal {@code values}, or null. */
    static GlassPresets.Preset savedWith(Context c, int[] values) {
        for (GlassPresets.Preset p : saved(c)) if (java.util.Arrays.equals(p.values(), values)) return p;
        return null;
    }

    /** Saves {@code values} under {@code name} (already validated), replacing a preset of that name. */
    static void add(Context c, String name, int[] values) {
        List<GlassPresets.Preset> list = new ArrayList<>(saved(c));
        GlassPresets.Preset p = new GlassPresets.Preset(name, false, values);
        int i = indexOf(list, name);
        if (i >= 0) list.set(i, p); else list.add(p);
        store(c, list);
    }

    static boolean exists(Context c, String name) { return indexOf(saved(c), name) >= 0; }

    /** Saves the current look under {@code name} (already validated), replacing a preset of that name. */
    static void save(Context c, String name) {
        List<GlassPresets.Preset> list = new ArrayList<>(saved(c));
        GlassPresets.Preset p = new GlassPresets.Preset(name, false, current(c));
        int i = indexOf(list, name);
        if (i >= 0) list.set(i, p); else list.add(p);
        store(c, list);
    }

    static void rename(Context c, String oldName, String newName) {
        List<GlassPresets.Preset> list = new ArrayList<>(saved(c));
        int i = indexOf(list, oldName);
        if (i < 0) return;
        int clash = indexOf(list, newName);
        if (clash >= 0 && clash != i) list.remove(clash);
        i = indexOf(list, oldName);
        list.set(i, new GlassPresets.Preset(newName, false, list.get(i).values()));
        store(c, list);
    }

    static void delete(Context c, String name) {
        List<GlassPresets.Preset> list = new ArrayList<>(saved(c));
        int i = indexOf(list, name);
        if (i < 0) return;
        list.remove(i);
        store(c, list);
    }

    private static int indexOf(List<GlassPresets.Preset> list, String name) {
        String low = name.toLowerCase(Locale.ROOT);
        for (int i = 0; i < list.size(); i++) if (list.get(i).name.toLowerCase(Locale.ROOT).equals(low)) return i;
        return -1;
    }

    private static void store(Context c, List<GlassPresets.Preset> list) {
        Prefs.get(c).edit().putString(Prefs.GLASS_PRESETS_USER, GlassPresets.serialize(list)).apply();
    }
}
