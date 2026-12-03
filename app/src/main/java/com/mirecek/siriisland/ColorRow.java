package com.mirecek.siriisland;

import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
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
    private static final int CUSTOM = SWATCHES.length;
    private static final int CUSTOM_GREY = 0xFF8E8E93;

    private final Ui ui;
    private final String key;
    private final LinearLayout root;
    private final View dot;
    private final GradientDrawable dotFill;
    private final Drawable dotAuto;
    private final TextView value;
    private final LinearLayout picker;
    private final LinearLayout custom;
    private final SeekBar hue, bright;
    private final View[] swatchViews = new View[SWATCHES.length + 1];
    private final Drawable[] plain = new Drawable[SWATCHES.length + 1];
    /** A Custom slider is being dragged: the saved colour is lossy, so it must not move the sliders. */
    private boolean dragging;
    private final Drawable[] ringed = new Drawable[SWATCHES.length + 1];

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
        dotFill = fill(0);
        dotAuto = autoDrawable();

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
            boolean isCustom = i == CUSTOM;
            int color = isCustom ? 0 : SWATCHES[i];
            boolean auto = !isCustom && color == 0;
            Drawable base = auto ? autoDrawable() : fill(isCustom ? CUSTOM_GREY : color);
            plain[i] = base;
            ringed[i] = ringed(auto ? autoDrawable() : fill(isCustom ? CUSTOM_GREY : color));
            View s = new View(ui.c);
            s.setBackground(base);
            ui.pressable(s);
            s.setContentDescription(isCustom ? "Custom" : NAMES[i]);
            s.setOnClickListener(v -> {
                if (isCustom) {
                    customView.setVisibility(View.VISIBLE);
                    openCustom();
                } else {
                    customView.setVisibility(View.GONE);
                    Prefs.get(ui.c).edit().putInt(key, color).apply();
                    refresh();
                }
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

    /** Re-reads the pref (after a preset, reset or a drag step): updates the row and swatches, and the Custom sliders unless one is being dragged. */
    void refresh() {
        showValue();
        if (!dragging) syncSliders();
    }

    /** Row label, dot and swatch selection from the stored colour; leaves the sliders alone. */
    private void showValue() {
        int c = Prefs.get(ui.c).getInt(key, 0);
        String name = "Custom";
        boolean known = false;
        for (int i = 0; i < SWATCHES.length; i++) if (SWATCHES[i] == c) { name = NAMES[i]; known = true; }
        value.setText(name);
        if (c == 0) dot.setBackground(dotAuto);
        else { dotFill.setColor(c); dot.setBackground(dotFill); }
        for (int i = 0; i < SWATCHES.length; i++) mark(i, SWATCHES[i] == c);
        mark(CUSTOM, !known);
    }

    private void mark(int i, boolean on) {
        if (swatchViews[i].isSelected() == on && swatchViews[i].getBackground() != null) return;
        swatchViews[i].setSelected(on);
        swatchViews[i].setBackground(on ? ringed[i] : plain[i]);
    }

    /** From Auto there is no colour to show: start at a blue, full brightness; nothing is stored until a drag. */
    private void openCustom() {
        if (Prefs.get(ui.c).getInt(key, 0) == 0) { hue.setProgress(210); bright.setProgress(100); }
        else syncSliders();
    }

    /** Moves the Hue / Brightness sliders to the stored colour (not while the user drags them). */
    private void syncSliders() {
        int c = Prefs.get(ui.c).getInt(key, 0);
        if (c == 0) return;
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        // Below ~15 % brightness the 8-bit channels can't tell the hue any more: keep the slider's own.
        if (hsv[2] >= 0.15f) hue.setProgress(Math.round(hsv[0]));
        bright.setProgress(Math.round(hsv[2] * 100));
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
                // HSVToColor is opaque and never 0 (that is Auto). The sliders keep the finger's value.
                int color = Color.HSVToColor(new float[]{hue.getProgress(), 0.8f, Math.max(0.02f, bright.getProgress() / 100f)});
                Prefs.get(ui.c).edit().putInt(key, color).apply();
                showValue();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; }
        });
        parent.addView(bar, new LinearLayout.LayoutParams(Ui.MATCH, ui.px(48)));
        return bar;
    }

    private GradientDrawable fill(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        d.setStroke(ui.px(1), 0x33FFFFFF);
        return d;
    }

    /** Selected look: a 2 dp white ring around the colour, which is inset so the ring stays visible on white. */
    private Drawable ringed(Drawable inner) {
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(ui.px(2), Color.WHITE);
        LayerDrawable l = new LayerDrawable(new Drawable[]{ring, inner});
        int in = ui.px(5);
        l.setLayerInset(1, in, in, in, in);
        return l;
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
