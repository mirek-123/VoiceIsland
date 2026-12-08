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
    private final Ui.Choice bounceStyle;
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
        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(ui.px(12), 0, ui.px(12), ui.px(4));
        actions.addView(ui.pill("Edit look", this::editLook));
        LinearLayout.LayoutParams importLp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        importLp.setMarginStart(ui.px(8));
        actions.addView(ui.pill("Import look\u2026", () -> PresetShare.importLook(a)), importLp);
        ps.addView(actions);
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
        frostRow = GlassRows.slider(ui, Prefs.GLASS_FROST, a::previewQuietly);
        tintedRow = GlassRows.slider(ui, Prefs.IOS27_TINTED, a::previewQuietly);
        clearRow.addView(frostRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        clearRow.addView(tintedRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        ui.add(g, clearRow);
        ui.add(g, GlassRows.slider(ui, Prefs.TINT_PERCENT, a::previewQuietly));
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
        ui.add(lens, GlassRows.slider(ui, Prefs.GLASS_REFRACTION, a::previewQuietly));
        ui.add(lens, GlassRows.slider(ui, Prefs.GLASS_DISPERSION, a::previewQuietly));
        ui.add(lens, GlassRows.slider(ui, Prefs.GLASS_RIM, a::previewQuietly));
        ui.add(lens, ui.switchRow("ClearPDF colour aberration", Prefs.CLEARPDF_ABERRATION, false));
        ui.add(lens, ui.switchRow("React to stretch", Prefs.STRETCH_REACT, true));
        ui.footnote(col, "Refraction bends the light around the rim; chromatic aberration splits it into a soft rainbow edge wherever the glass bends the picture. ClearPDF colour aberration makes that split wider, in vivid prism bands, as on ClearPDF's tab bar. With React to stretch on, pulling the bubble tilts the strands toward your finger and makes the rim catch more light.");
        LinearLayout look = ui.section(col, "Glass body");
        ui.add(look, GlassRows.slider(ui, Prefs.GLASS_VIBRANCY, a::previewQuietly));
        ui.add(look, GlassRows.slider(ui, Prefs.GLASS_BRIGHTNESS, a::previewQuietly));
        ui.add(look, GlassRows.slider(ui, Prefs.GLASS_EDGE, a::previewQuietly));
        ui.add(look, GlassRows.slider(ui, Prefs.GLASS_SHADOW, a::previewQuietly));
        ui.footnote(col, "Vibrancy and brightness change the wallpaper seen through the glass. Edge depth is how wide the bent band around the rim is. Shadow is the soft shadow under the bubble.");
        LinearLayout motion = ui.section(col, "Motion");
        bounceStyle = ui.segmented(Prefs.BOUNCE_STYLE,
                new String[]{Prefs.BOUNCE_CLASSIC, Prefs.BOUNCE_CLEARPDF}, new String[]{"Original", "ClearPDF"},
                Prefs.get(a).getString(Prefs.BOUNCE_STYLE, Prefs.BOUNCE_CLEARPDF));
        motion.addView(bounceStyle.view());
        ui.add(motion, GlassRows.slider(ui, Prefs.BOUNCE, () -> a.header().island.jiggle()));
        ui.add(motion, ui.sliderRow("Open bounce", Prefs.OPEN_BOUNCE, 0, 200, 0,
                v -> v == 0 ? "Off" : v + " %", () -> a.header().island.replayOpen()));
        ui.add(motion, ui.switchRow("Finger glint", Prefs.ISLAND_GLINT, false));
        ui.footnote(col, "Original bounce: the bubble stretches as you pull it and wobbles back. ClearPDF also swells it while you hold it and stretches it the way you fling it. Bounce sets how much it wobbles; None stops without any wobble. Open bounce makes the bubble grow a little past its size when it opens out of the camera and settle back; let go of the slider to see it on the preview. Finger glint adds a soft light under your finger while you drag the bubble. Both are off by default and stay off while Remove animations is on.");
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
                + "|" + Prefs.theme(a).id + "|" + Prefs.orb(a) + "|" + Prefs.night(a) + "|" + Prefs.clearPdfAberration(a);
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
                    resync();
                }
            }, id -> {
                if (!SAVE_ID.equals(id)) askMenu(find(all, id));
            });
            presetsHolder.removeAllViews();
            presetsHolder.addView(presets.view());
        }
        presets.select(now == null ? null : now.name);
        presetsLabel.setText(now == null ? "Custom: your current look matches no preset." : "");
        presetsLabel.setVisibility(now == null ? View.VISIBLE : View.GONE);
    }

    /** Moves everything on the page to the stored settings after a look was applied (a preset, an import). */
    void resync() {
        a.ui().resyncSliders(root);
        tintColor.refresh();
        rimColor.refresh();
        typeShown = ""; // the Depth effect switch doesn't follow a preset: rebuild the options with the stored state
        refreshTypeOptions();
    }

    private void askSave() {
        PresetDialogs.askSave(a, name -> refreshPresets(), this::refreshPresets);
    }

    /** Opens the editor on the current look; "Update" is offered when a saved preset has exactly these values. */
    private void editLook() {
        GlassPresets.Preset saved = PresetStore.savedWith(a, PresetStore.current(a));
        a.open(new PresetEditPage(a, saved == null ? null : saved.name));
    }

    /** Long press on a preset card: edit, share, and for the user's own presets rename and delete. */
    private void askMenu(GlassPresets.Preset p) {
        String[] items = p.builtIn ? new String[]{"Edit", "Share"} : new String[]{"Edit", "Share", "Rename", "Delete"};
        new android.app.AlertDialog.Builder(a)
                .setTitle(p.name)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        PresetStore.apply(a, p);
                        resync();
                        a.open(new PresetEditPage(a, p.builtIn ? null : p.name));
                    } else if (which == 1) {
                        PresetShare.share(a, p.name, p.values());
                    } else if (which == 2) {
                        PresetDialogs.nameDialog(a, "Rename preset", "Rename", p.name, n -> {
                            if (!n.equalsIgnoreCase(p.name) && PresetStore.exists(a, n)) {
                                PresetDialogs.confirmReplace(a, n, () -> PresetStore.rename(a, p.name, n), this::refreshPresets);
                            } else {
                                PresetStore.rename(a, p.name, n);
                                refreshPresets();
                            }
                        }, this::refreshPresets);
                    } else {
                        PresetStore.delete(a, p.name);
                        refreshPresets();
                    }
                })
                .show();
    }

    /** The selected type's own options (Strands lens, 3D glass, ClearPDF Glass or Tab glass; iOS 27 has only Clear ↔ Tinted, above). */
    private void refreshTypeOptions() {
        String kind = Prefs.glassKind(a);
        if (kind.equals(typeShown)) return;
        typeShown = kind;
        typeOptions.removeAllViews();
        Ui ui = a.ui();
        if (!Prefs.GLASS_IOS27.equals(kind)) GlassRows.typeSection(ui, typeOptions, kind, a::previewQuietly, true);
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
        bounceStyle.select(Prefs.clearPdfBounce(a) ? Prefs.BOUNCE_CLEARPDF : Prefs.BOUNCE_CLASSIC);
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
