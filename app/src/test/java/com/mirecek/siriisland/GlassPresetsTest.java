package com.mirecek.siriisland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class GlassPresetsTest {
    private static final List<GlassPresets.Preset> NONE = new ArrayList<>();

    @Test
    public void defaultsMatchDefaultPreset() {
        assertSame(GlassPresets.BUILT_IN.get(0), GlassPresets.match(GlassPresets.DEFAULTS.clone(), NONE));
        assertEquals("Default", GlassPresets.BUILT_IN.get(0).name);
    }

    @Test
    public void everyBuiltInMatchesItself() {
        for (GlassPresets.Preset p : GlassPresets.BUILT_IN) {
            assertSame(p.name, p, GlassPresets.match(p.values(), NONE));
        }
    }

    @Test
    public void anyChangedValueIsCustom() {
        for (int i = 0; i < GlassPresets.KEYS.length; i++) {
            int[] v = GlassPresets.DEFAULTS.clone();
            v[i] += 1;
            assertNull(GlassPresets.KEYS[i], GlassPresets.match(v, NONE));
        }
    }

    @Test
    public void savedPresetMatchesAfterBuiltIns() {
        int[] v = GlassPresets.DEFAULTS.clone();
        v[0] = 42;
        List<GlassPresets.Preset> saved = List.of(new GlassPresets.Preset("Mine", false, v));
        assertEquals("Mine", GlassPresets.match(v.clone(), saved).name);
        // A saved copy of Default still shows Default: built-ins come first.
        List<GlassPresets.Preset> copy = List.of(new GlassPresets.Preset("Copy", false, GlassPresets.DEFAULTS.clone()));
        assertEquals("Default", GlassPresets.match(GlassPresets.DEFAULTS.clone(), copy).name);
    }

    @Test
    public void jsonRoundTrips() {
        int[] v = GlassPresets.DEFAULTS.clone();
        v[10] = 0xFF3366FF;
        List<GlassPresets.Preset> in = List.of(new GlassPresets.Preset("Blue ice", false, v));
        List<GlassPresets.Preset> out = GlassPresets.parse(GlassPresets.serialize(in));
        assertEquals(1, out.size());
        assertEquals("Blue ice", out.get(0).name);
        for (int i = 0; i < v.length; i++) assertEquals(GlassPresets.KEYS[i], v[i], out.get(0).values()[i]);
    }

    @Test
    public void missingKeyUsesDefault() {
        String json = "[{\"name\":\"Old\",\"values\":{\"" + GlassPresets.KEYS[0] + "\":30}}]";
        GlassPresets.Preset p = GlassPresets.parse(json).get(0);
        assertEquals(30, p.values()[0]);
        for (int i = 1; i < p.values().length; i++) assertEquals(GlassPresets.DEFAULTS[i], p.values()[i]);
    }

    @Test
    public void malformedJsonIsEmpty() {
        assertTrue(GlassPresets.parse("{not json").isEmpty());
        assertTrue(GlassPresets.parse(null).isEmpty());
        assertTrue(GlassPresets.parse("").isEmpty());
    }

    @Test
    public void badEntriesAreSkippedNotTheWholeList() {
        String good = "{\"name\":\"Good\",\"values\":{\"" + GlassPresets.KEYS[0] + "\":42}}";
        String json = "[{\"values\":{}}," + good + ",\"oops\",{\"name\":\"Default\"},{\"name\":\"good\"}]";
        List<GlassPresets.Preset> out = GlassPresets.parse(json);
        assertEquals(1, out.size());
        assertEquals("Good", out.get(0).name);
        assertEquals(42, out.get(0).values()[0]);
    }

    @Test
    public void namesAreValidated() {
        assertEquals("Ice", GlassPresets.validateName("  Ice "));
        assertNull(GlassPresets.validateName("   "));
        assertNull(GlassPresets.validateName("default"));
        assertNull(GlassPresets.validateName("VIVID"));
        assertNull(GlassPresets.validateName("x".repeat(25)));
        assertEquals("x".repeat(24), GlassPresets.validateName("x".repeat(24)));
    }

    @Test
    public void booleanDepthSurvivesJsonAndMatching() {
        int depth = java.util.Arrays.asList(GlassPresets.KEYS).indexOf(Prefs.CPDF_DEPTH);
        assertTrue(GlassPresets.isBoolean(Prefs.CPDF_DEPTH));
        int[] off = GlassPresets.DEFAULTS.clone();
        off[depth] = 0;
        List<GlassPresets.Preset> saved = GlassPresets.parse(GlassPresets.serialize(
                List.of(new GlassPresets.Preset("Flat", false, off))));
        assertEquals(0, saved.get(0).values()[depth]);
        assertEquals("Flat", GlassPresets.match(off.clone(), saved).name);
        // The same look with the depth effect on is Default, not "Flat".
        assertEquals("Default", GlassPresets.match(GlassPresets.DEFAULTS.clone(), saved).name);
    }
}
