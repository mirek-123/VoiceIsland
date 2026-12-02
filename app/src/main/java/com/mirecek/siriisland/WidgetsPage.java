package com.mirecek.siriisland;

import android.view.View;
import android.widget.LinearLayout;

/** Home-screen widgets: liquid glass, how frosted the switch is, and the animations. */
final class WidgetsPage implements SettingsNav.Page {
    private final View root;

    WidgetsPage(MainActivity a) {
        Ui ui = a.ui();
        LinearLayout col = ui.column();

        LinearLayout glass = ui.section(col, "Glass");
        ui.add(glass, ui.switchRow("Liquid glass", Prefs.WIDGET_GLASS, true));
        ui.add(glass, ui.switchRow("Live", Prefs.WIDGET_LIVE, false));
        ui.add(glass, ui.sliderRow("Live updates", Prefs.WIDGET_LIVE_RATE, 1, 5, 3, v -> v + " per second", null));
        ui.add(glass, ui.sliderRow("Switch widget blur", Prefs.WIDGET_SWITCH_BLUR, 0, 100, 70,
                v -> v == 0 ? "Clear" : v + " %", () -> IslandWidgets.updateAll(a, null)));
        ui.footnote(col, "Liquid glass: the widgets bend and blur your real wallpaper, like the island. It needs Shizuku "
                + "and is picked up the next time you go to the home screen. Off: frosted glass. "
                + "Live: while the page with the widgets is open, the glass follows the wallpaper as it moves "
                + "(animated wallpapers, swiping between pages) in steps, as often as Live updates says; it stops as "
                + "soon as you leave the home screen. Uses some battery while it runs. "
                + "Switch widget blur: how frosted its glass is and how soft its glow is; the widget updates when you let go.");

        LinearLayout anim = ui.section(col, "Animations");
        ui.add(anim, ui.switchRow("Idle animation", Prefs.WIDGET_IDLE, false));
        ui.add(anim, ui.switchRow("Theme change animation", Prefs.WIDGET_THEME_ANIM, true));
        ui.footnote(col, "Idle: the strands drift and the glow breathes. Theme change: the old theme pops out and the new one pops in.");

        ui.footnote(col, "Add them from your home screen: long-press it → Widgets → Voice Island.");
        root = ui.scroll(col);
    }

    @Override public String title() { return "Widgets"; }

    @Override public View view() { return root; }

    @Override public void refresh() {}
}
