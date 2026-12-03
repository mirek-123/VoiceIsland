package com.mirecek.siriisland;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Strands lens, 3D glass or ClearPDF Glass, live wallpaper on/off, Clear ↔ Frosted, tint, light,
 * the wallpaper's colour through the glass, edge and shadow, bounce, and how switches and sliders feel.
 */
final class GlassPage implements SettingsNav.Page {
    private final MainActivity a;
    private final View root;
    private final Ui.Choice kind;
    private final Ui.Choice mode;
    private final TextView note;

    GlassPage(MainActivity a) {
        this.a = a;
        Ui ui = a.ui();
        LinearLayout col = ui.column();
        LinearLayout behind = ui.section(col, "Behind the island");
        mode = ui.segmented(Prefs.GLASS_MODE, new String[]{Prefs.MODE_LIQUID, Prefs.MODE_BLUR, Prefs.MODE_OFF},
                new String[]{"Liquid glass", "Android blur", "Off"}, Prefs.glassMode(a));
        behind.addView(mode.view());
        ui.footnote(col, "Liquid glass bends what's behind the island through a lens (needs Shizuku; Android blur stands in until it runs). "
                + "Android blur only blurs it, without bending, and needs no Shizuku. Off: the island's own body.");
        LinearLayout k = ui.section(col, "Glass");
        kind = ui.segmented(Prefs.GLASS_KIND, new String[]{Prefs.GLASS_STRANDS, Prefs.GLASS_3D, Prefs.GLASS_CLEARPDF},
                new String[]{"Strands lens", "3D glass", "ClearPDF Glass"}, Prefs.glassKind(a));
        k.addView(kind.view());
        ui.footnote(col, "ClearPDF Glass is the glass of ClearPDF's buttons: a clear lens with a rainbow edge and a bright rim. 3D glass switches back to the Strands lens on its own if your phone can't keep up.");
        LinearLayout g = ui.section(col, null);
        ui.add(g, ui.sliderRow("Clear ↔ Frosted", Prefs.GLASS_FROST, 0, 100, 0,
                v -> v == 0 ? "Clear" : v == 100 ? "Frosted" : v + " %", a::previewQuietly));
        ui.add(g, ui.sliderRow("Glass tint", Prefs.TINT_PERCENT, 0, 90, 0, v -> v + " %", a::previewQuietly));
        note = ui.footnote(col, "");
        LinearLayout lens = ui.section(col, "Glass light");
        ui.add(lens, ui.sliderRow("Refraction", Prefs.GLASS_REFRACTION, 0, 180, 100, v -> v + " %", a::previewQuietly));
        ui.add(lens, ui.sliderRow("Chromatic aberration", Prefs.GLASS_DISPERSION, 0, 300, 100, v -> v == 0 ? "Off" : v + " %", a::previewQuietly));
        ui.add(lens, ui.sliderRow("Rim", Prefs.GLASS_RIM, 0, 200, 100, v -> v + " %", a::previewQuietly));
        ui.add(lens, ui.switchRow("React to stretch", Prefs.STRETCH_REACT, true));
        ui.footnote(col, "Refraction bends the light around the rim; chromatic aberration splits it into a rainbow edge. With React to stretch on, pulling the bubble tilts the strands toward your finger and makes the rim catch more light.");
        LinearLayout look = ui.section(col, "Glass body");
        ui.add(look, ui.sliderRow("Vibrancy", Prefs.GLASS_VIBRANCY, 0, 200, 100,
                v -> v == 0 ? "Grey" : v + " %", a::previewQuietly));
        ui.add(look, ui.sliderRow("Brightness", Prefs.GLASS_BRIGHTNESS, -50, 50, 0,
                v -> v == 0 ? "Default" : (v > 0 ? "+" : "") + v + " %", a::previewQuietly));
        ui.add(look, ui.sliderRow("Edge depth", Prefs.GLASS_EDGE, 40, 200, 100, v -> v + " %", a::previewQuietly));
        ui.add(look, ui.sliderRow("Shadow", Prefs.GLASS_SHADOW, 0, 200, 100,
                v -> v == 0 ? "Off" : v + " %", a::previewQuietly));
        ui.footnote(col, "Vibrancy and brightness change the wallpaper seen through the glass. Edge depth is how wide the bent band around the rim is. Shadow is the soft shadow under the bubble.");
        LinearLayout motion = ui.section(col, "Motion");
        ui.add(motion, ui.sliderRow("Bounce", Prefs.BOUNCE, 0, 200, 100,
                v -> v == 0 ? "None" : v == 100 ? "Default" : v + " %", () -> a.header().island.jiggle()));
        ui.footnote(col, "How much the bubble and the buttons wobble when they spring back. None stops without any wobble; higher is springier. Let go of the slider to see it on the preview.");
        LinearLayout ctrl = ui.section(col, "Switches, sliders and tabs");
        ui.add(ctrl, ui.sliderRow("Lens refraction", Prefs.CTRL_LENS, 0, 200, 100,
                v -> v == 0 ? "Flat" : v + " %", null));
        ui.add(ctrl, ui.sliderRow("Press size", Prefs.CTRL_PRESS, 0, 160, 100, v -> v + " %", null));
        ui.add(ctrl, ui.sliderRow("Drag stretch", Prefs.CTRL_STRETCH, 0, 200, 100,
                v -> v == 0 ? "Off" : v + " %", null));
        ui.add(ctrl, ui.sliderRow("Speed", Prefs.CTRL_SPEED, 50, 200, 100,
                v -> v == 100 ? "Default" : v + " %", null));
        ui.add(ctrl, ui.sliderRow("Chromatic aberration", Prefs.CTRL_CHROMA, 0, 300, 100,
                v -> v == 0 ? "Off" : v + " %", null));
        ui.add(ctrl, ui.sliderRow("Highlight", Prefs.CTRL_HIGHLIGHT, 0, 200, 100,
                v -> v == 0 ? "Off" : v + " %", null));
        ui.add(ctrl, ui.switchRow("Try it here", "ctrl_try", true));
        Ui.Choice tryTabs = ui.segmented("ctrl_try_tab", new String[]{"a", "b", "c"},
                new String[]{"Home", "Apps", "Settings"}, Prefs.get(a).getString("ctrl_try_tab", "a"));
        ctrl.addView(tryTabs.view());
        ui.footnote(col, "How the glass of every switch, slider and tab bar looks and feels while you hold it: how much the lens bends what's under it, how big it grows, how far it stretches past an end, how quick it springs, how strong its rainbow edge is and how bright its rim catches the light. Bounce above applies too. Try the switch, the tabs and these sliders.");
        root = ui.scroll(col);
        refresh();
    }

    @Override public String title() { return "Glass"; }

    @Override public View view() { return root; }

    @Override public void refresh() {
        kind.select(Prefs.glassKind(a));
        mode.select(Prefs.glassMode(a));
        String s;
        String m = Prefs.glassMode(a);
        boolean androidBlur = a.getSystemService(android.view.WindowManager.class).isCrossWindowBlurEnabled();
        if (Prefs.MODE_OFF.equals(m)) s = "Glass is off: the island shows its own body.";
        else if (Prefs.highContrastText(a)) s = "Frosted is forced while High contrast text is on.";
        else if (Prefs.MODE_BLUR.equals(m)) s = androidBlur
                ? "Android blur: what's behind the island is blurred live; Clear ↔ Frosted sets how much."
                : "Android's blur is off (battery saver?): the island shows its own body until it's back.";
        else if (ShizukuSetup.state() != ShizukuSetup.State.READY) s = androidBlur
                ? "Shizuku off: Android blur stands in, without the lens bending the wallpaper."
                : "Shizuku off and Android's blur is off (battery saver?): the island shows its own body.";
        else s = "Clear shows the wallpaper bent through the island; Frosted blurs it.";
        note.setText(s);
    }
}
