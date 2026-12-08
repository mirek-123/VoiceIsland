package com.mirecek.siriisland;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Edit look: every glass setting a preset covers on one page, with the live preview above, so a look
 * can be built (or a saved one changed) without hopping between the Glass page's sections. Changes
 * apply live like on the Glass page. At the bottom the look is saved as a new preset, written back
 * over the saved preset being edited, or shared.
 */
final class PresetEditPage implements SettingsNav.Page {
    private final MainActivity a;
    private final LinearLayout col;
    private final View root;
    /** The saved preset this page writes back to ("Update"), or null when it was opened on a look that isn't one. */
    private String editing;
    private TextView status;
    private Ui.Choice kind;
    private ColorRow tintColor, rimColor;
    private TextView update;
    /** The saved-presets JSON last parsed, and its parse: slider steps and the ticker must not re-parse it. */
    private String savedJson;
    private List<GlassPresets.Preset> savedCache = new ArrayList<>();

    /** @param editing the saved preset being edited, or null */
    PresetEditPage(MainActivity a, String editing) {
        this.a = a;
        this.editing = editing;
        col = a.ui().column();
        root = a.ui().scroll(col);
        build();
    }

    private void build() {
        Ui ui = a.ui();
        col.removeAllViews();
        Runnable live = a::previewQuietly;

        status = ui.footnote(col, "");
        LinearLayout k = ui.section(col, "Preview on");
        kind = ui.segmented(Prefs.GLASS_KIND,
                new String[]{Prefs.GLASS_STRANDS, Prefs.GLASS_3D, Prefs.GLASS_CLEARPDF, Prefs.GLASS_IOS27, Prefs.GLASS_TAB},
                new String[]{"Strands", "3D glass", "ClearPDF", "iOS 27", "Tab glass"}, Prefs.glassKind(a));
        k.addView(kind.view());
        ui.footnote(col, "A look stores the options of every glass type but not which one is in use. This switches the type the preview shows, as on the Glass page.");

        LinearLayout g = ui.section(col, "Glass");
        ui.add(g, GlassRows.slider(ui, Prefs.GLASS_FROST, live));
        ui.add(g, GlassRows.slider(ui, Prefs.TINT_PERCENT, live));
        ui.footnote(col, "Clear \u2194 Frosted is for every type but iOS 27, which has its own Clear \u2194 Tinted below.");

        LinearLayout colours = ui.section(col, "Glass colours");
        tintColor = new ColorRow(ui, "Tint colour", Prefs.GLASS_TINT_COLOR);
        rimColor = new ColorRow(ui, "Rim colour", Prefs.GLASS_RIM_COLOR);
        ui.add(colours, tintColor.view());
        ui.add(colours, rimColor.view());

        LinearLayout lens = ui.section(col, "Glass light");
        ui.add(lens, GlassRows.slider(ui, Prefs.GLASS_REFRACTION, live));
        ui.add(lens, GlassRows.slider(ui, Prefs.GLASS_DISPERSION, live));
        ui.add(lens, GlassRows.slider(ui, Prefs.GLASS_RIM, live));

        LinearLayout look = ui.section(col, "Glass body");
        ui.add(look, GlassRows.slider(ui, Prefs.GLASS_VIBRANCY, live));
        ui.add(look, GlassRows.slider(ui, Prefs.GLASS_BRIGHTNESS, live));
        ui.add(look, GlassRows.slider(ui, Prefs.GLASS_EDGE, live));
        ui.add(look, GlassRows.slider(ui, Prefs.GLASS_SHADOW, live));

        LinearLayout motion = ui.section(col, "Motion");
        ui.add(motion, GlassRows.slider(ui, Prefs.BOUNCE, () -> a.header().island.jiggle()));

        GlassRows.typeSection(ui, col, Prefs.GLASS_STRANDS, live, false);
        GlassRows.typeSection(ui, col, Prefs.GLASS_3D, live, false);
        GlassRows.typeSection(ui, col, Prefs.GLASS_CLEARPDF, live, false);
        LinearLayout ios = ui.section(col, "iOS 27");
        ui.add(ios, GlassRows.slider(ui, Prefs.IOS27_TINTED, live));
        GlassRows.typeSection(ui, col, Prefs.GLASS_TAB, live, false);

        col.addView(ui.button("Save as preset\u2026", Ui.ACCENT, this::save), ui.fullWidth(26));
        update = ui.button("", Ui.SUCCESS, this::update);
        col.addView(update, ui.fullWidth(10));
        col.addView(ui.button("Share", Ui.RAISED, this::share), ui.fullWidth(10));
        ui.footnote(col, "Save as preset adds the look to the Glass page's presets. Update writes the changes over the preset you are editing. Share shows a QR code and a link for the look.");
        refresh();
    }

    /** Rebuilds the page from the stored settings (after a look was applied from outside, e.g. an import). */
    void resync() { build(); }

    private void save() {
        PresetDialogs.askSave(a, name -> {
            editing = name;
            refresh();
        }, this::refresh);
    }

    private void update() {
        if (editing == null || !PresetStore.exists(a, editing)) return;
        PresetStore.save(a, editing);
        Toast.makeText(a, "Updated \u201c" + editing + "\u201d", Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void share() {
        int[] now = PresetStore.current(a);
        GlassPresets.Preset p = GlassPresets.match(now, saved());
        PresetShare.share(a, p != null ? p.name : editing != null ? editing : PresetCode.FALLBACK_NAME, now);
    }

    @Override public String title() { return "Edit look"; }

    @Override public View view() { return root; }

    private List<GlassPresets.Preset> saved() {
        String json = PresetStore.savedJson(a);
        if (!Objects.equals(json, savedJson)) {
            savedJson = json;
            savedCache = GlassPresets.parse(json);
        }
        return savedCache;
    }

    /** The saved preset called {@code name} (any case, like PresetStore), or null. */
    private GlassPresets.Preset savedNamed(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        for (GlassPresets.Preset p : saved()) if (p.name.toLowerCase(Locale.ROOT).equals(low)) return p;
        return null;
    }

    @Override public void refresh() {
        GlassPresets.Preset editedPreset = editing == null ? null : savedNamed(editing);
        if (editing != null && editedPreset == null) editing = null;
        tintColor.refresh();
        rimColor.refresh();
        kind.select(Prefs.glassKind(a));
        int[] now = PresetStore.current(a);
        GlassPresets.Preset match = GlassPresets.match(now, saved());
        String s;
        if (editing != null) {
            s = Arrays.equals(editedPreset.values(), now) ? "Editing \u201c" + editing + "\u201d."
                    : "Editing \u201c" + editing + "\u201d: you have unsaved changes.";
        } else s = match != null ? "This look is the preset \u201c" + match.name + "\u201d. Change anything, then save it as your own."
                : "A custom look. Save it as a preset to keep it.";
        status.setText(s);
        update.setVisibility(editing != null ? View.VISIBLE : View.GONE);
        if (editing != null) update.setText("Update \u201c" + editing + "\u201d");
    }
}
