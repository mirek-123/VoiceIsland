package com.mirecek.siriisland;

import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The first-start setup guide, full screen: four steps with large check marks that turn green as
 * each one is done (the ticker keeps {@link #refresh} running, and it runs again when the user comes
 * back from system settings). The steps reuse {@link SetupPage} (accessibility, Shizuku) and
 * {@link AssistantsPage}; leaving the guide, by Done, Skip or Back, is handled by {@link MainActivity}.
 */
final class SetupGuide implements SettingsNav.Page {
    private final MainActivity a;
    private final SetupPage setup;
    private final View root;
    private final Step accessibility, shizuku, assistant, tryIt;
    private final TextView shizukuLog;
    private final TextView skipShizuku;
    private final TextView done;
    private final TextView skip;
    private boolean shizukuSkipped;
    private boolean tried;

    SetupGuide(MainActivity a) {
        this.a = a;
        this.setup = a.setupPage();
        Ui ui = a.ui();
        LinearLayout col = ui.column();

        TextView title = ui.text("Welcome to Voice Island", 30, Color.WHITE, true);
        title.setPadding(ui.px(24), ui.px(28), ui.px(24), ui.px(6));
        col.addView(title);
        TextView sub = ui.text("Four quick steps. Everything can be changed later in Settings.", 15, Ui.SECONDARY, false);
        sub.setPadding(ui.px(24), 0, ui.px(24), ui.px(4));
        sub.setLineSpacing(0, 1.15f);
        col.addView(sub);

        accessibility = new Step(ui, col, 1, "Turn on the accessibility service",
                "Lets Voice Island see when your assistant opens. Find “Voice Island” in the list and switch it on.",
                "Open Accessibility settings", setup::enableAccessibility);
        shizuku = new Step(ui, col, 2, "Shizuku (optional)",
                "Enables the live liquid glass: the island bends the wallpaper behind it. Without it you get Android's blur.",
                "Set up", setup::onShizukuClicked);
        shizukuLog = ui.text("", 12, 0xFFD1D1D6, false);
        shizukuLog.setTypeface(Typeface.MONOSPACE);
        shizukuLog.setVisibility(View.GONE);
        shizuku.card.addView(shizukuLog, inset(ui, 0, 0, 16));
        skipShizuku = ui.text("Skip", 15, Ui.ACCENT, true);
        skipShizuku.setGravity(Gravity.CENTER);
        skipShizuku.setMinHeight(ui.px(44));
        skipShizuku.setOnClickListener(v -> {
            shizukuSkipped = true;
            refresh();
        });
        ui.pressable(skipShizuku);
        shizuku.card.addView(skipShizuku, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        assistant = new Step(ui, col, 3, "Choose your assistants",
                "", "Choose assistants", () -> a.open(a.assistantsPage()));
        tryIt = new Step(ui, col, 4, "Try it",
                "Opens the island on your screen so you can see it.", "Try it", this::tryIt);

        done = ui.button("Done", Ui.ACCENT, a::closeSetupGuide);
        col.addView(done, ui.fullWidth(26));
        skip = ui.text("Skip setup", 17, Ui.SECONDARY, true);
        skip.setGravity(Gravity.CENTER);
        skip.setMinHeight(ui.px(50));
        skip.setOnClickListener(v -> a.closeSetupGuide());
        ui.pressable(skip);
        col.addView(skip, ui.fullWidth(26));
        ui.footnote(col, "You can open this guide again from Setup or Advanced.");

        root = ui.scroll(col);
        setup.setLogSink(line -> {
            shizukuLog.append((shizukuLog.length() > 0 ? "\n" : "") + line);
            shizukuLog.setVisibility(View.VISIBLE);
        });
        refresh();
    }

    @Override public String title() { return "Setup guide"; }

    @Override public View view() { return root; }

    /** The guide was left: stop listening to the Shizuku setup. */
    void dismissed() { setup.setLogSink(null); }

    private void tryIt() {
        tried = SiriAccessibilityService.running() != null;
        a.previewOnScreen();
        refresh();
    }

    @Override public void refresh() {
        boolean service = SiriAccessibilityService.running() != null;
        accessibility.set(service ? StepMark.DONE : StepMark.OPEN, service ? null : "Open Accessibility settings");
        accessibility.desc.setText(service ? "Voice Island is running."
                : "Lets Voice Island see when your assistant opens. Find “Voice Island” in the list and switch it on.");

        boolean secured = AccessibilityToggle.canSelfEnable(a);
        boolean working = setup.setupRunning();
        ShizukuSetup.State state = ShizukuSetup.state();
        String label;
        if (working) label = "Working…";
        else if (secured) label = state == ShizukuSetup.State.READY ? "Run again" : null;
        else label = state == ShizukuSetup.State.NOT_RUNNING ? "Open Shizuku"
                : state == ShizukuSetup.State.NEEDS_PERMISSION ? "Allow" : "Set up";
        shizuku.set(secured ? StepMark.DONE : shizukuSkipped ? StepMark.SKIPPED : StepMark.OPEN, label);
        shizuku.button.setEnabled(!working);
        shizuku.desc.setText(secured ? "Shizuku is set up: the live liquid glass can run."
                : shizukuSkipped ? "Skipped. Voice Island uses Android's blur; you can set Shizuku up later."
                : "Enables the live liquid glass: the island bends the wallpaper behind it. Without it you get Android's blur.");
        skipShizuku.setVisibility(secured || shizukuSkipped || working ? View.GONE : View.VISIBLE);

        boolean any = !Prefs.triggerApps(a).isEmpty();
        assistant.set(any ? StepMark.DONE : StepMark.OPEN, "Choose assistants");
        assistant.desc.setText(any ? "Voice Island opens over: " + AssistantsPage.summary(a) + "."
                : "No assistant is on yet. Pick the apps that should open the island.");

        tryIt.set(tried ? StepMark.DONE : StepMark.OPEN, tried ? "Try again" : "Try it");
        tryIt.button.setAlpha(service ? 1f : 0.45f);

        done.setVisibility(service ? View.VISIBLE : View.GONE);
        skip.setVisibility(service ? View.GONE : View.VISIBLE);
    }

    private static LinearLayout.LayoutParams inset(Ui ui, int topDp, int sideDp, int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
        lp.setMargins(ui.px(16 + sideDp), ui.px(topDp), ui.px(16 + sideDp), ui.px(bottomDp));
        return lp;
    }

    /** One step: a card with the marker, title, description and an action button. */
    private static final class Step {
        final LinearLayout card;
        final StepMark mark;
        final TextView desc;
        final TextView button;

        Step(Ui ui, LinearLayout col, int number, String title, String description, String action, Runnable onClick) {
            card = ui.section(col, null);
            LinearLayout top = new LinearLayout(ui.c);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.TOP);
            top.setPadding(ui.px(16), ui.px(16), ui.px(16), ui.px(12));
            mark = new StepMark(ui.c, number);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ui.px(44), ui.px(44));
            mlp.setMarginEnd(ui.px(14));
            top.addView(mark, mlp);
            LinearLayout texts = new LinearLayout(ui.c);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(ui.text(title, 18, Color.WHITE, true));
            desc = ui.text(description, 14, Ui.SECONDARY, false);
            desc.setLineSpacing(0, 1.15f);
            desc.setPadding(0, ui.px(3), 0, 0);
            texts.addView(desc);
            top.addView(texts, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
            card.addView(top);
            button = ui.button(action, Ui.ACCENT, onClick);
            card.addView(button, inset(ui, 0, 0, 16));
        }

        /** Marker state and button label (null hides the button). */
        void set(int state, String buttonLabel) {
            mark.setState(state);
            button.setVisibility(buttonLabel == null ? View.GONE : View.VISIBLE);
            if (buttonLabel != null) button.setText(buttonLabel);
        }
    }
}
