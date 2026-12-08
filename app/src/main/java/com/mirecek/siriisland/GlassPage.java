package com.mirecek.siriisland;

import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Glass presets (built-in and saved), Strands lens, 3D glass or ClearPDF Glass, Clear ↔ Frosted, tint,
 * glass colours (tint and rim), the selected type's own options, light, the wallpaper's colour through the glass,
 * edge and shadow, bounce, and how switches and sliders feel.
 */
final class GlassPage implements SettingsNav.Page {
    private final MainActivity a;
    private final LinearLayout col;
    private final View root;
    private final Ui.Choice kind;
    private final Ui.Choice mode;
    private final TextView note;
    private final LinearLayout presetsHolder;
    private final TextView presetsLabel;
    private Ui.Choice presets;
    private String presetSig = "";
    /** The saved-presets JSON last parsed, and its parse: slider steps must not re-parse it. */
    private String savedJson;
    private List<GlassPresets.Preset> savedCache = new ArrayList<>();
    private final ColorRow tintColor, rimColor;
    private final View frostRow, tintedRow;
    private final LinearLayout typeOptions;
    private String typeShown = "";

    GlassPage(MainActivity a) {
        this.a = a;
        Ui ui = a.ui();
        col = ui.column();
        presetsLabel = ui.footnote(col, "");
        LinearLayout ps = ui.section(col, "Presets");
        presetsHolder = new LinearLayout(a);
        presetsHolder.setOrientation(LinearLayout.VERTICAL);
        ps.addView(presetsHolder);
        LinearLayout behind = ui.section(col, "Behind the island");
        mode = ui.segmented(Prefs.GLASS_MODE, new String[]{Prefs.MODE_LIQUID, Prefs.MODE_BLUR, Prefs.MODE_OFF},
                new String[]{"Liquid glass", "Android blur", "Off"}, Prefs.glassMode(a));
        behind.addView(mode.view());
        ui.footnote(col, "Liquid glass bends what's behind the island through a lens (needs Shizuku; Android blur stands in until it runs). "
                + "Android blur only blurs it, without bending, and needs no Shizuku. Off: the island's own body.");
        LinearLayout k = ui.section(col, "Glass");
        kind = ui.segmented(Prefs.GLASS_KIND,
                new String[]{Prefs.GLASS_STRANDS, Prefs.GLASS_3D, Prefs.GLASS_CLEARPDF, Prefs.GLASS_IOS27, Prefs.GLASS_TAB},
                new String[]{"Strands", "3D glass", "ClearPDF", "iOS 27", "Tab glass"}, Prefs.glassKind(a));
        k.addView(kind.view());
        ui.footnote(col, "ClearPDF Glass is the glass of ClearPDF's buttons: a clear lens with a rainbow edge and a bright rim. iOS 27 copies Apple's Liquid Glass: a ball lens with a darkened edge and bright highlights. Tab glass is the blob that slides along ClearPDF's tab bar while you hold it, with the same lens, inner shadow and light under it. 3D glass, iOS 27 and Tab glass switch back to the Strands lens on their own if your phone can't keep up.");
        LinearLayout g = ui.section(col, null);
        // One row slot, so the hairline above it stays whichever of the two sliders shows.
        LinearLayout clearRow = new LinearLayout(a);
        clearRow.setOrientation(LinearLayout.VERTICAL);
        frostRow = ui.sliderRow("Clear ↔ Frosted", Prefs.GLASS_FROST, 0, 100, 0,
                v -> v == 0 ? "Clear" : v == 100 ? "Frosted" : v + " %", a::previewQuietly);
        tintedRow = ui.sliderRow("Clear ↔ Tinted", Prefs.IOS27_TINTED, 0, 100, GlassPresets.IOS27_TINTED_DEFAULT,
                v -> v == 0 ? "Clear" : v == 100 ? "Tinted" : v + " %", a::previewQuietly);
        clearRow.addView(frostRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        clearRow.addView(tintedRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        ui.add(g, clearRow);
        ui.add(g, ui.sliderRow("Glass tint", Prefs.TINT_PERCENT, 0, 90, 0, v -> v + " %", a::previewQuietly));
        note = ui.footnote(col, "");

        LinearLayout tilt = ui.section(col, null);
        ui.add(tilt, ui.sliderRow("Light follows tilt", Prefs.GLASS_TILT_STRENGTH, 0, 200, Prefs.tiltStrengthPct(a),
                v -> v == 0 ? "Off" : v + " %", a::previewQuietly));
        ui.footnote(col, "The light on the rim slides around the edge as you tilt the phone, in every glass type; the slider sets how far it moves (Off at 0). Off while Remove animations is on.");

        LinearLayout colours = ui.section(col, "Glass colours");
        tintColor = new ColorRow(ui, "Tint colour", Prefs.GLASS_TINT_COLOR);
        rimColor = new ColorRow(ui, "Rim colour", Prefs.GLASS_RIM_COLOR);
        ui.add(colours, tintColor.view());
        ui.add(colours, rimColor.view());
        ui.footnote(col, "Tint colour is the colour of the glass body; Glass tint sets how strong it is. Rim colour is the light on its edge; Rim sets how bright. Auto keeps the theme's look.");

        typeOptions = new LinearLayout(a);
        typeOptions.setOrientation(LinearLayout.VERTICAL);
        col.addView(typeOptions);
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
        ui.add(motion, ui.sliderRow("Open bounce", Prefs.OPEN_BOUNCE, 0, 200, 0,
                v -> v == 0 ? "Off" : v + " %", () -> a.header().island.replayOpen()));
        ui.add(motion, ui.switchRow("Finger glint", Prefs.ISLAND_GLINT, false));
        ui.footnote(col, "How much the bubble and the buttons wobble when they spring back. None stops without any wobble; higher is springier. Open bounce makes the bubble grow a little past its size when it opens out of the camera and settle back; let go of the slider to see it on the preview. Finger glint adds a soft light under your finger while you drag the bubble. Both are off by default and stay off while Remove animations is on.");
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

    private static final String SAVE_ID = "\u0000save";

    private static GlassPresets.Preset find(List<GlassPresets.Preset> all, String name) {
        for (GlassPresets.Preset p : all) if (p.name.equals(name)) return p;
        throw new IllegalArgumentException(name);
    }

    /** Rebuilds the preset cards when the saved presets or the wallpaper changed; otherwise only re-selects. */
    private void refreshPresets() {
        String json = PresetStore.savedJson(a);
        if (!java.util.Objects.equals(json, savedJson)) {
            savedJson = json;
            savedCache = GlassPresets.parse(json);
        }
        List<GlassPresets.Preset> saved = savedCache;
        android.graphics.Bitmap wall = a.header().wallpaper();
        android.graphics.Bitmap art = a.header().artWallpaper();
        // The cards depend on the saved presets, the wallpaper and what the island looks like around the glass.
        String sig = savedJson + "|" + (wall == null ? 0 : wall.getGenerationId())
                + "|" + Prefs.theme(a).id + "|" + Prefs.orb(a) + "|" + Prefs.night(a);
        GlassPresets.Preset now = GlassPresets.match(PresetStore.current(a), saved);
        if (!sig.equals(presetSig)) {
            presetSig = sig;
            List<GlassPresets.Preset> all = new ArrayList<>(GlassPresets.BUILT_IN);
            all.addAll(saved);
            String[] ids = new String[all.size() + 1];
            String[] names = new String[ids.length];
            for (int i = 0; i < all.size(); i++) { ids[i] = all.get(i).name; names[i] = all.get(i).name; }
            ids[ids.length - 1] = SAVE_ID;
            names[ids.length - 1] = "+ Save";
            int aw = Math.round(88 * a.getResources().getDisplayMetrics().density);
            int ah = Math.round(56 * a.getResources().getDisplayMetrics().density);
            presets = a.ui().cardRow(ids, names, null, id -> {
                ImageView iv = new ImageView(a);
                iv.setScaleType(SAVE_ID.equals(id) ? ImageView.ScaleType.CENTER_INSIDE : ImageView.ScaleType.CENTER_CROP);
                if (SAVE_ID.equals(id)) iv.setImageResource(R.drawable.ic_add);
                else iv.setImageBitmap(PresetArt.render(a, art, find(all, id).values(), aw, ah));
                return iv;
            }, id -> {
                if (SAVE_ID.equals(id)) {
                    askSave();
                    root.post(GlassPage.this::refreshPresets); // the card row selects the tapped card after this callback
                } else {
                    PresetStore.apply(a, find(all, id));
                    a.ui().resyncSliders(root);
                    typeShown = ""; // the Depth effect switch doesn't follow a preset: rebuild the options with the stored state
                    refreshTypeOptions();
                }
            }, id -> {
                if (!SAVE_ID.equals(id) && !find(all, id).builtIn) askEdit(id);
            });
            presetsHolder.removeAllViews();
            presetsHolder.addView(presets.view());
        }
        presets.select(now == null ? null : now.name);
        presetsLabel.setText(now == null ? "Custom: your current look matches no preset." : "");
        presetsLabel.setVisibility(now == null ? View.VISIBLE : View.GONE);
    }

    private void askSave() {
        nameDialog("Save preset", "Save", "", name -> {
            if (PresetStore.exists(a, name)) confirmReplace(name, () -> PresetStore.save(a, name));
            else {
                PresetStore.save(a, name);
                refreshPresets();
            }
        });
    }

    private void askEdit(String name) {
        new android.app.AlertDialog.Builder(a)
                .setTitle(name)
                .setItems(new String[]{"Rename", "Delete"}, (d, which) -> {
                    if (which == 0) nameDialog("Rename preset", "Rename", name, n -> {
                        if (!n.equalsIgnoreCase(name) && PresetStore.exists(a, n)) confirmReplace(n, () -> PresetStore.rename(a, name, n));
                        else { PresetStore.rename(a, name, n); refreshPresets(); }
                    });
                    else { PresetStore.delete(a, name); refreshPresets(); }
                })
                .show();
    }

    /** Asks before a save or rename overwrites the saved preset called {@code name}. */
    private void confirmReplace(String name, Runnable replace) {
        new android.app.AlertDialog.Builder(a)
                .setTitle("Replace \u201c" + name + "\u201d?")
                .setMessage("A preset with this name already exists.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Replace", (d, w) -> replace.run())
                .setOnDismissListener(d -> refreshPresets())
                .show();
    }

    /** Asks for a preset name; calls back only with a valid one (GlassPresets.validateName). */
    private void nameDialog(String title, String positive, String start, java.util.function.Consumer<String> onName) {
        android.widget.EditText in = new android.widget.EditText(a);
        in.setSingleLine(true);
        in.setText(start);
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(GlassPresets.MAX_NAME)});
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(a)
                .setTitle(title)
                .setView(in)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(positive, null)
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = GlassPresets.validateName(in.getText().toString());
            if (n == null) { in.setError("1\u2013" + GlassPresets.MAX_NAME + " characters, not a built-in preset's name"); return; }
            dlg.dismiss();
            onName.accept(n);
        }));
        dlg.setOnDismissListener(x -> refreshPresets());
        dlg.show();
    }

    /** The selected type's own options (Strands lens, 3D glass, ClearPDF Glass, iOS 27, Tab glass). */
    private void refreshTypeOptions() {
        String kind = Prefs.glassKind(a);
        if (kind.equals(typeShown)) return;
        typeShown = kind;
        typeOptions.removeAllViews();
        Ui ui = a.ui();
        if (Prefs.GLASS_STRANDS.equals(kind)) {
            LinearLayout s = ui.section(typeOptions, "Strands lens");
            ui.add(s, ui.sliderRow("Lens curve", Prefs.STRANDS_CURVE, 0, 100, 50,
                    v -> v < 34 ? "Soft dome" : v > 66 ? "Flat, sharp edge" : v == 50 ? "Default" : v + " %", a::previewQuietly));
            ui.add(s, ui.sliderRow("Light inside the glass", Prefs.STRANDS_FILL, 0, 200, 100, v -> v + " %", a::previewQuietly));
            ui.add(s, ui.sliderRow("Haze", Prefs.STRANDS_HAZE, 0, 200, 100, v -> v == 0 ? "Off" : v + " %", a::previewQuietly));
            ui.footnote(typeOptions, "Lens curve: a soft dome bends light across the whole bubble; a flat top keeps the middle clear and bends only at a sharp edge. Light inside the glass is how much of the strands' colour fills it (Ribbon glow on the Waves page is the glow around them). Haze is the milky light near the rim.");
        } else if (Prefs.GLASS_3D.equals(kind)) {
            LinearLayout s = ui.section(typeOptions, "3D glass");
            ui.add(s, ui.sliderRow("Glass density", Prefs.G3D_IOR, 50, 200, 100, v -> v + " %", a::previewQuietly));
            ui.add(s, ui.sliderRow("Thickness", Prefs.G3D_THICK, 50, 200, 100, v -> v + " %", a::previewQuietly));
            ui.add(s, ui.sliderRow("Reflection", Prefs.G3D_REFLECTION, 0, 200, 100, v -> v == 0 ? "Off" : v + " %", a::previewQuietly));
            ui.footnote(typeOptions, "Glass density is how strongly the glass bends light, from water to diamond, on top of Refraction. Thickness turns a thin pane into a thick slab. Reflection is the studio light reflected on its surface.");
        } else if (Prefs.GLASS_CLEARPDF.equals(kind)) {
            LinearLayout s = ui.section(typeOptions, "ClearPDF Glass");
            ui.add(s, ui.sliderRow("Lens height", Prefs.CPDF_HEIGHT, 50, 200, 100, v -> v + " %", a::previewQuietly));
            ui.add(s, ui.switchRow("Depth effect", Prefs.CPDF_DEPTH, true));
            ui.add(s, ui.sliderRow("Highlight width", Prefs.CPDF_WIDTH, 50, 400, 100, v -> v + " %", a::previewQuietly));
            ui.footnote(typeOptions, "Lens height is how wide the bent band at the edge is. Depth effect pushes the edge out in 3D. Highlight width goes from a hairline to a broad shine.");
        } else if (Prefs.GLASS_TAB.equals(kind)) {
            LinearLayout s = ui.section(typeOptions, "Tab glass");
            ui.add(s, ui.sliderRow("Lens strength", Prefs.TAB_LENS, 0, 200, 100, v -> v == 0 ? "Flat" : v + " %", a::previewQuietly));
            ui.add(s, ui.sliderRow("Inner shadow", Prefs.TAB_SHADOW, 0, 200, 100, v -> v == 0 ? "Off" : v + " %", a::previewQuietly));
            ui.add(s, ui.sliderRow("Glow under", Prefs.TAB_GLOW, 0, 200, 100, v -> v == 0 ? "Off" : v + " %", a::previewQuietly));
            ui.footnote(typeOptions, "Lens strength is how much the pressed blob bends the wallpaper. Inner shadow darkens the inside of its top edge. Glow under is the soft light around the island.");
        }
    }

    @Override public String title() { return "Glass"; }

    @Override public View view() { return root; }

    @Override public void refresh() {
        refreshPresets();
        tintColor.refresh();
        boolean isIos27 = Prefs.glassIos27(a);
        frostRow.setVisibility(isIos27 ? View.GONE : View.VISIBLE);
        tintedRow.setVisibility(isIos27 ? View.VISIBLE : View.GONE);
        rimColor.refresh();
        refreshTypeOptions();
        kind.select(Prefs.glassKind(a));
        mode.select(Prefs.glassMode(a));
        String s;
        String m = Prefs.glassMode(a);
        boolean androidBlur = a.getSystemService(android.view.WindowManager.class).isCrossWindowBlurEnabled();
        if (Prefs.MODE_OFF.equals(m)) s = "Glass is off: the island shows its own body.";
        else if (Prefs.highContrastText(a)) s = isIos27 ? "A strong blur is forced while High contrast text is on."
                : "Frosted is forced while High contrast text is on.";
        else if (Prefs.MODE_BLUR.equals(m)) s = androidBlur
                ? (isIos27 ? "Android blur: what's behind the island is blurred live; Clear ↔ Tinted sets how milky the glass is."
                        : "Android blur: what's behind the island is blurred live; Clear ↔ Frosted sets how much.")
                : "Android's blur is off (battery saver?): the island shows its own body until it's back.";
        else if (ShizukuSetup.state() != ShizukuSetup.State.READY) s = androidBlur
                ? "Shizuku off: Android blur stands in, without the lens bending the wallpaper."
                : "Shizuku off and Android's blur is off (battery saver?): the island shows its own body.";
        else s = isIos27 ? "Clear ↔ Tinted sets how milky the glass is; the lens bends the wallpaper at its edge."
                : "Clear shows the wallpaper bent through the island; Frosted blurs it.";
        note.setText(s);
    }
}
