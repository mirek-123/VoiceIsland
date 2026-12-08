package com.mirecek.siriisland;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Crashes and caught failures recorded by {@link ErrorLog}: device facts on top, newest entry first, Copy / Share / Clear. */
final class ErrorLogPage implements SettingsNav.Page {
    private final MainActivity a;
    private final View root;
    private final TextView device;
    private final TextView log;
    private final TextView empty;
    private final TextView clear;
    /** What the log view currently shows, so a refresh that finds the same log leaves its text (and selection) alone. */
    private String shownLog;

    ErrorLogPage(MainActivity a) {
        this.a = a;
        Ui ui = a.ui();
        LinearLayout col = ui.column();

        LinearLayout info = ui.section(col, "Device");
        device = ui.text("", 15, Color.WHITE, false);
        device.setPadding(ui.px(16), ui.px(14), ui.px(16), ui.px(14));
        device.setLineSpacing(0, 1.2f);
        device.setTextIsSelectable(true);
        info.addView(device);

        LinearLayout buttons = new LinearLayout(a);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        addButton(ui, buttons, ui.button("Copy", Ui.ACCENT, this::copy));
        addButton(ui, buttons, ui.button("Share", Ui.ACCENT, this::share));
        clear = ui.button("Clear", Ui.DESTRUCTIVE, this::confirmClear);
        addButton(ui, buttons, clear);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
        blp.setMargins(ui.px(10), ui.px(20), ui.px(10), 0);
        col.addView(buttons, blp);

        LinearLayout g = ui.section(col, "Log");
        empty = ui.text("No errors recorded", 15, Ui.SECONDARY, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(ui.px(16), ui.px(24), ui.px(16), ui.px(24));
        g.addView(empty);
        log = ui.text("", 11, 0xFFD1D1D6, false);
        log.setTypeface(Typeface.MONOSPACE);
        log.setPadding(ui.px(16), ui.px(14), ui.px(16), ui.px(14));
        log.setTextIsSelectable(true);
        g.addView(log);
        ui.footnote(col, "Crashes and failures the app recovered from (glass capture, Shizuku setup). Only the last 64 KB are kept, on this phone.");
        root = ui.scroll(col);
        refresh();
    }

    private static void addButton(Ui ui, LinearLayout row, View b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.WRAP, 1f);
        lp.setMargins(ui.px(6), 0, ui.px(6), 0);
        row.addView(b, lp);
    }

    @Override public String title() { return "Error log"; }

    @Override public View view() { return root; }

    @Override public void refresh() {
        String head = ErrorLog.header(a);
        if (!head.contentEquals(device.getText())) device.setText(head);
        String raw = ErrorLog.read(a);
        if (raw.equals(shownLog)) return;
        shownLog = raw;
        boolean none = raw.isEmpty();
        empty.setVisibility(none ? View.VISIBLE : View.GONE);
        log.setVisibility(none ? View.GONE : View.VISIBLE);
        clear.setVisibility(none ? View.GONE : View.VISIBLE);
        log.setText(ErrorLogText.newestFirst(raw));
    }

    /** The text Copy and Share hand out: device facts, then the log newest first. */
    private String report() {
        String raw = ErrorLog.read(a);
        return ErrorLog.header(a) + "\n\n" + (raw.isEmpty() ? "No errors recorded" : ErrorLogText.newestFirst(raw));
    }

    private void copy() {
        a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Voice Island error log", report()));
        Toast.makeText(a, "Copied", Toast.LENGTH_SHORT).show();
    }

    private void share() {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Voice Island error log")
                .putExtra(Intent.EXTRA_TEXT, report());
        a.startActivity(Intent.createChooser(send, "Share error log"));
    }

    private void confirmClear() {
        new AlertDialog.Builder(a)
                .setTitle("Clear the error log?")
                .setMessage("All recorded errors are deleted.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear", (d, w) -> {
                    ErrorLog.clear(a);
                    refresh();
                })
                .show();
    }
}
