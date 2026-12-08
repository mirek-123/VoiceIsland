package com.mirecek.siriisland;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.widget.EditText;

import java.util.function.Consumer;

/** The name and replace dialogs shared by every place that saves a preset (the Glass page and the preset editor). */
final class PresetDialogs {
    private PresetDialogs() {}

    /**
     * Asks for a name and saves the current look under it, asking first before it replaces a saved preset.
     * {@code saved} gets the name once it is stored; {@code onDismiss} runs whenever a dialog closes.
     */
    static void askSave(Activity a, Consumer<String> saved, Runnable onDismiss) {
        nameDialog(a, "Save preset", "Save", "", name -> {
            if (PresetStore.exists(a, name)) {
                confirmReplace(a, name, () -> {
                    PresetStore.save(a, name);
                    saved.accept(name);
                }, onDismiss);
            } else {
                PresetStore.save(a, name);
                saved.accept(name);
            }
        }, onDismiss);
    }

    /** Asks before a save or rename overwrites the saved preset called {@code name}. */
    static void confirmReplace(Activity a, String name, Runnable replace, Runnable onDismiss) {
        new AlertDialog.Builder(a)
                .setTitle("Replace \u201c" + name + "\u201d?")
                .setMessage("A preset with this name already exists.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Replace", (d, w) -> replace.run())
                .setOnDismissListener(d -> onDismiss.run())
                .show();
    }

    /** Asks for a preset name; calls back only with a valid one (GlassPresets.validateName). */
    static void nameDialog(Activity a, String title, String positive, String start, Consumer<String> onName, Runnable onDismiss) {
        EditText in = new EditText(a);
        in.setSingleLine(true);
        in.setText(start);
        in.setFilters(new InputFilter[]{new InputFilter.LengthFilter(GlassPresets.MAX_NAME)});
        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle(title)
                .setView(in)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(positive, null)
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = GlassPresets.validateName(in.getText().toString());
            if (n == null) { in.setError("1\u2013" + GlassPresets.MAX_NAME + " characters, not a built-in preset's name"); return; }
            dlg.dismiss();
            onName.accept(n);
        }));
        dlg.setOnDismissListener(x -> onDismiss.run());
        dlg.show();
    }
}
