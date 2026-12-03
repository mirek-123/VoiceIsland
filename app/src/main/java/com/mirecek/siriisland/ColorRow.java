package com.mirecek.siriisland;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * A glass colour setting: a row showing the current colour; tapping it opens swatches (Auto, White,
 * Black, iOS colours, Custom). Custom shows Hue and Brightness sliders; the value is ARGB, 0 = Auto.
 */
final class ColorRow {
    /** iOS system colours (dark mode). */
    private static final int[] SWATCHES = {0, 0xFFFFFFFF, 0xFF000000, 0xFF0A84FF, 0xFFBF5AF2, 0xFFFF375F,
            0xFFFF453A, 0xFFFF9F0A, 0xFFFFD60A, 0xFF30D158, 0xFF40C8E0};
    private static final String[] NAMES = {"Auto", "White", "Black", "Blue", "Purple", "Pink", "Red",
            "Orange", "Yellow", "Green", "Teal"};

    private final Ui ui;
    private final String key;
    private final LinearLayout root;
    private final View dot;
    private final TextView value;
    private final LinearLayout picker;
    private final LinearLayout custom;
    private final SeekBar hue, bright;
    private final View[] swatchViews = new View[SWATCHES.length + 1];

    ColorRow(Ui ui, String label, String key) {
        this.ui = ui;
        this.key = key;
        root = new LinearLayout(ui.c);
        root.setOrientation(LinearLayout.VERTICAL);
        // Locals so the click lambdas below can capture them before the final fields are definitely assigned.
        LinearLayout pickerView = new LinearLayout(ui.c);
        LinearLayout customView = new LinearLayout(ui.c);
        picker = pickerView;
        custom = customView;

        LinearLayout row = new LinearLayout(ui.c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.px(52));
        row.setPadding(ui.px(16), 0, ui.px(16), 0);
        row.addView(ui.text(label, 17, Color.WHITE, false), new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
        value = ui.value("");
        row.addView(value);
        dot = new View(ui.c);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ui.px(22), ui.px(22));
        dlp.setMarginStart(ui.px(10));
        row.addView(dot, dlp);
        row.setBackground(ui.ripple());
        row.setOnClickListener(v -> pickerView.setVisibility(pickerView.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        root.addView(row);

        picker.setOrientation(LinearLayout.VERTICAL);
        picker.setVisibility(View.GONE);
        LinearLayout strip = new LinearLayout(ui.c);
        strip.setPadding(ui.px(12), ui.px(4), ui.px(12), ui.px(10));
        for (int i = 0; i <= SWATCHES.length; i++) {
            boolean isCustom = i == SWATCHES.length;
            int color = isCustom ? -2 : SWATCHES[i];
            View s = swatch(isCustom ? 0xFF8E8E93 : color, color == 0);
            s.setContentDescription(isCustom ? "Custom" : NAMES[i]);
            s.setOnClickListener(v -> {
                if (isCustom) customView.setVisibility(View.VISIBLE);
                else { customView.setVisibility(View.GONE); put(color); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.px(36), ui.px(36));
            lp.setMarginEnd(ui.px(8));
            strip.addView(s, lp);
            swatchViews[i] = s;
        }
        HorizontalScrollView hs = new HorizontalScrollView(ui.c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(strip);
        picker.addView(hs);

        custom.setOrientation(LinearLayout.VERTICAL);
        custom.setVisibility(View.GONE);
        hue = slider(custom, "Hue", 360);
        bright = slider(custom, "Brightness", 100);
        picker.addView(custom);
        root.addView(picker);
        refresh();
    }

    View view() { return root; }

    /** Re-reads the pref (after a preset or reset). */
    void refresh() {
        int c = Prefs.get(ui.c).getInt(key, 0);
        dot.setBackground(dotDrawable(c));
        String name = "Custom";
        for (int i = 0; i < SWATCHES.length; i++) if (SWATCHES[i] == c) name = NAMES[i];
        value.setText(name);
        for (int i = 0; i < SWATCHES.length; i++) swatchViews[i].setSelected(SWATCHES[i] == c);
        if (c != 0) {
            float[] hsv = new float[3];
            Color.colorToHSV(c, hsv);
            hue.setProgress(Math.round(hsv[0]));
            bright.setProgress(Math.round(hsv[2] * 100));
        }
    }

    private void put(int color) {
        Prefs.get(ui.c).edit().putInt(key, color).apply();
        refresh();
    }

    private SeekBar slider(LinearLayout parent, String label, int max) {
        TextView t = ui.text(label, 15, Ui.SECONDARY, false);
        t.setPadding(ui.px(16), ui.px(4), ui.px(16), 0);
        parent.addView(t);
        SeekBar bar = new GlassSlider(ui.c);
        bar.setPadding(ui.px(32), 0, ui.px(32), 0);
        bar.setMax(max);
        bar.setContentDescription(label);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (!user) return;
                // Never 0 (that is Auto): full alpha keeps the value non-zero.
                put(Color.HSVToColor(new float[]{hue.getProgress(), 0.8f, Math.max(0.02f, bright.getProgress() / 100f)}));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        parent.addView(bar, new LinearLayout.LayoutParams(Ui.MATCH, ui.px(48)));
        return bar;
    }

    private View swatch(int color, boolean auto) {
        View v = new View(ui.c);
        v.setBackground(auto ? autoDrawable() : dotDrawable(color));
        return ui.pressable(v);
    }

    private GradientDrawable dotDrawable(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        if (color == 0) return autoDrawable();
        d.setColor(color);
        d.setStroke(ui.px(1), 0x33FFFFFF);
        return d;
    }

    /** Auto: a rainbow ring (the theme's colours). */
    private GradientDrawable autoDrawable() {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0A84FF, 0xFFBF5AF2, 0xFFFF375F, 0xFFFF9F0A});
        d.setShape(GradientDrawable.OVAL);
        d.setGradientType(GradientDrawable.SWEEP_GRADIENT);
        d.setStroke(ui.px(1), 0x33FFFFFF);
        return d;
    }
}
