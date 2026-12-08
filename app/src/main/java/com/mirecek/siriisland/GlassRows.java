package com.mirecek.siriisland;

import android.view.View;
import android.widget.LinearLayout;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * The sliders of the glass settings a preset covers, built once for both places that show them: the
 * Glass page and the preset editor. Label, range (GlassPresets.MIN / MAX) and how the value reads
 * live here, so the two pages can't drift apart.
 */
final class GlassRows {
    private GlassRows() {}

    private record Spec(String label, IntFunction<String> format) {}

    private static final Map<String, Spec> SPECS = new HashMap<>();

    private static void spec(String key, String label, IntFunction<String> format) { SPECS.put(key, new Spec(label, format)); }

    private static final IntFunction<String> PERCENT = v -> v + " %";
    private static final IntFunction<String> OFF = v -> v == 0 ? "Off" : v + " %";
    private static final IntFunction<String> FLAT = v -> v == 0 ? "Flat" : v + " %";

    static {
        spec(Prefs.GLASS_FROST, "Clear \u2194 Frosted", v -> v == 0 ? "Clear" : v == 100 ? "Frosted" : v + " %");
        spec(Prefs.IOS27_TINTED, "Clear \u2194 Tinted", v -> v == 0 ? "Clear" : v == 100 ? "Tinted" : v + " %");
        spec(Prefs.TINT_PERCENT, "Glass tint", PERCENT);
        spec(Prefs.GLASS_REFRACTION, "Refraction", PERCENT);
        spec(Prefs.GLASS_DISPERSION, "Chromatic aberration", OFF);
        spec(Prefs.GLASS_RIM, "Rim", PERCENT);
        spec(Prefs.GLASS_VIBRANCY, "Vibrancy", v -> v == 0 ? "Grey" : v + " %");
        spec(Prefs.GLASS_BRIGHTNESS, "Brightness", v -> v == 0 ? "Default" : (v > 0 ? "+" : "") + v + " %");
        spec(Prefs.GLASS_EDGE, "Edge depth", PERCENT);
        spec(Prefs.GLASS_SHADOW, "Shadow", OFF);
        spec(Prefs.BOUNCE, "Bounce", v -> v == 0 ? "None" : v == 100 ? "Default" : v + " %");
        spec(Prefs.STRANDS_CURVE, "Lens curve",
                v -> v < 34 ? "Soft dome" : v > 66 ? "Flat, sharp edge" : v == 50 ? "Default" : v + " %");
        spec(Prefs.STRANDS_FILL, "Light inside the glass", PERCENT);
        spec(Prefs.STRANDS_HAZE, "Haze", OFF);
        spec(Prefs.G3D_IOR, "Glass density", PERCENT);
        spec(Prefs.G3D_THICK, "Thickness", PERCENT);
        spec(Prefs.G3D_REFLECTION, "Reflection", OFF);
        spec(Prefs.CPDF_HEIGHT, "Lens height", PERCENT);
        spec(Prefs.CPDF_WIDTH, "Highlight width", PERCENT);
        spec(Prefs.TAB_LENS, "Lens strength", FLAT);
        spec(Prefs.TAB_SHADOW, "Inner shadow", OFF);
        spec(Prefs.TAB_GLOW, "Glow under", OFF);
    }

    /** The slider for preset key {@code key}; {@code onRelease} runs when the finger lifts (null for none). */
    static View slider(Ui ui, String key, Runnable onRelease) {
        Spec s = SPECS.get(key);
        int i = GlassPresets.indexOf(key);
        // The built-in Clear's 3D thickness (30) sits below the slider's 50, which stays as it always was.
        int min = Prefs.G3D_THICK.equals(key) ? 50 : GlassPresets.MIN[i];
        return ui.sliderRow(s.label, key, min, GlassPresets.MAX[i], GlassPresets.DEFAULTS[i], s.format, onRelease);
    }

    /** What the user sees as the Depth effect switch: ClearPDF's, stored as a boolean. */
    static View depthSwitch(Ui ui) { return ui.switchRow("Depth effect", Prefs.CPDF_DEPTH, true); }

    /**
     * The options of one glass type as a section in {@code holder} (Strands, 3D glass, ClearPDF or Tab
     * glass; iOS 27 has only the Clear \u2194 Tinted slider, which the pages place themselves), with the
     * explanation under it when {@code notes} is set.
     */
    static void typeSection(Ui ui, LinearLayout holder, String kind, Runnable onRelease, boolean notes) {
        if (Prefs.GLASS_STRANDS.equals(kind)) {
            LinearLayout s = ui.section(holder, "Strands lens");
            ui.add(s, slider(ui, Prefs.STRANDS_CURVE, onRelease));
            ui.add(s, slider(ui, Prefs.STRANDS_FILL, onRelease));
            ui.add(s, slider(ui, Prefs.STRANDS_HAZE, onRelease));
            if (notes) ui.footnote(holder, "Lens curve: a soft dome bends light across the whole bubble; a flat top keeps the middle clear and bends only at a sharp edge. Light inside the glass is how much of the strands' colour fills it (Ribbon glow on the Waves page is the glow around them). Haze is the milky light near the rim.");
        } else if (Prefs.GLASS_3D.equals(kind)) {
            LinearLayout s = ui.section(holder, "3D glass");
            ui.add(s, slider(ui, Prefs.G3D_IOR, onRelease));
            ui.add(s, slider(ui, Prefs.G3D_THICK, onRelease));
            ui.add(s, slider(ui, Prefs.G3D_REFLECTION, onRelease));
            if (notes) ui.footnote(holder, "Glass density is how strongly the glass bends light, from water to diamond, on top of Refraction. Thickness turns a thin pane into a thick slab. Reflection is the studio light reflected on its surface.");
        } else if (Prefs.GLASS_CLEARPDF.equals(kind)) {
            LinearLayout s = ui.section(holder, "ClearPDF Glass");
            ui.add(s, slider(ui, Prefs.CPDF_HEIGHT, onRelease));
            ui.add(s, depthSwitch(ui));
            ui.add(s, slider(ui, Prefs.CPDF_WIDTH, onRelease));
            if (notes) ui.footnote(holder, "Lens height is how wide the bent band at the edge is. Depth effect pushes the edge out in 3D. Highlight width goes from a hairline to a broad shine.");
        } else if (Prefs.GLASS_TAB.equals(kind)) {
            LinearLayout s = ui.section(holder, "Tab glass");
            ui.add(s, slider(ui, Prefs.TAB_LENS, onRelease));
            ui.add(s, slider(ui, Prefs.TAB_SHADOW, onRelease));
            ui.add(s, slider(ui, Prefs.TAB_GLOW, onRelease));
            if (notes) ui.footnote(holder, "Lens strength is how much the pressed blob bends the wallpaper. Inner shadow darkens the inside of its top edge. Glow under is the soft light around the island.");
        }
    }
}
