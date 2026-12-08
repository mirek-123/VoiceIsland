package com.mirecek.siriisland;

import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Detection status, updates, the setup guide and error log, Reset to defaults. */
final class AdvancedPage implements SettingsNav.Page {
    private final View root;
    private final TextView detection;
    private final TextView errorCount;
    private final MainActivity a;

    AdvancedPage(MainActivity a) {
        this.a = a;
        Ui ui = a.ui();
        LinearLayout col = ui.column();
        LinearLayout g = ui.section(col, "Detection");
        detection = ui.text("", 15, Color.WHITE, false);
        detection.setPadding(ui.px(16), ui.px(14), ui.px(16), ui.px(14));
        detection.setLineSpacing(0, 1.2f);
        g.addView(detection);

        LinearLayout updates = ui.section(col, "Updates");
        Ui.Choice mode = ui.segmented(Prefs.UPDATE_MODE, new String[]{Prefs.UPDATE_AUTO, Prefs.UPDATE_ASK, Prefs.UPDATE_OFF},
                new String[]{"Automatic", "Ask first", "Off"}, Prefs.updateMode(a));
        updates.addView(mode.view());
        ui.add(updates, ui.navRow(R.drawable.ic_setup, Ui.SUCCESS, "Check for updates", ui.value(Updater.installedVersion(a)), () -> {
            a.askNotificationsOnce();
            UpdateSheet.check(a, true);
        }), 60);
        ui.footnote(col, "Voice Island looks for a new version on GitHub once a day and when you open it. Automatic "
                + "downloads the update while you are not using Voice Island; with Shizuku it installs on its own, "
                + "without Shizuku HyperOS asks you to confirm it in the system installer. Ask first shows a "
                + "notification and lets you decide.");

        LinearLayout support = ui.section(col, "Support");
        ui.add(support, ui.navRow(R.drawable.ic_setup, Ui.ACCENT, "Show setup guide", null, a::openSetupGuide), 60);
        errorCount = ui.value("");
        ui.add(support, ui.navRow(R.drawable.ic_advanced, Ui.WARNING, "Error log", errorCount, () -> a.open(a.errorLogPage())), 60);

        col.addView(ui.button("Reset to defaults", Ui.DESTRUCTIVE, a::confirmReset), ui.fullWidth(24));
        ui.footnote(col, "Resets every Voice Island setting. Setup (accessibility, Shizuku) is not affected.");

        LinearLayout credits = ui.section(col, "Credits");
        TextView ct = ui.text("Strands light after React Bits Strands by David Haz (MIT + Commons Clause).\n"
                + "Switch and press feel after Kyant's AndroidLiquidGlass (Apache 2.0).\n"
                + "Glass tab bar and ClearPDF Glass after Chethan616's ClearPDF (Apache 2.0).\n"
                + "Shizuku API by RikkaApps (Apache 2.0).\n"
                + "HiddenApiBypass by LSPosed (Apache 2.0).\n"
                + "QR codes by ZXing (Apache 2.0).", 15, Color.WHITE, false);
        ct.setPadding(ui.px(16), ui.px(14), ui.px(16), ui.px(14));
        ct.setLineSpacing(0, 1.2f);
        credits.addView(ct);
        ui.footnote(col, "Not affiliated with Apple, Xiaomi or Google. Siri is a trademark of Apple Inc.");
        root = ui.scroll(col);
        refresh();
    }

    @Override public String title() { return "Advanced"; }

    @Override public View view() { return root; }

    @Override public void refresh() {
        String last = SiriAccessibilityService.lastDetection;
        String glass = SiriAccessibilityService.glassStatus;
        detection.setText((last.isEmpty() ? "Waiting for an assistant…" : last) + (glass.isEmpty() ? "" : "\n" + glass));
        int errors = ErrorLogText.count(ErrorLog.read(a));
        errorCount.setText(errors == 0 ? "None" : Integer.toString(errors));
    }
}
