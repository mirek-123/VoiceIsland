package com.mirecek.siriisland;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Sharing a glass preset and importing one: the QR / share dialog, the Android share sheet, and the
 * confirm dialog that shows a received look before it is saved or applied. The code itself is {@link PresetCode}.
 */
final class PresetShare {
    private PresetShare() {}

    /** The share or import dialog on screen, if any: a new one replaces it instead of stacking on top. */
    private static AlertDialog open;

    private static void present(AlertDialog dlg) {
        dismissOpen();
        open = dlg;
        dlg.setOnDismissListener(x -> { if (open == dlg) open = null; });
        dlg.show();
    }

    /** Closes the share or import dialog that is showing (when its activity goes away, or another one is about to show). */
    static void dismissOpen() {
        AlertDialog d = open;
        open = null;
        if (d != null && d.isShowing()) d.dismiss();
    }

    // ---- sharing ----

    /** A dialog with the QR code of the preset's link and Share / Copy code buttons. */
    static void share(MainActivity a, String name, int[] values) {
        String link = PresetCode.link(name, values);
        String code = PresetCode.extract(link);
        Ui ui = a.ui();
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(ui.px(20), ui.px(8), ui.px(20), 0);
        ImageView qr = new ImageView(a);
        qr.setImageBitmap(qr(link, ui.px(260)));
        qr.setContentDescription("QR code of the look " + name);
        body.addView(qr, new LinearLayout.LayoutParams(ui.px(260), ui.px(260)));
        TextView hint = ui.text("Point a camera at this to open the look in Voice Island.", 13, Ui.SECONDARY, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, ui.px(10), 0, 0);
        body.addView(hint);
        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle(name)
                .setView(body)
                .setPositiveButton("Share", null)
                .setNeutralButton("Copy code", null)
                .setNegativeButton("Close", null)
                .create();
        // Neither button closes the dialog: the QR code stays up for someone to scan after Copy or Share.
        dlg.setOnShowListener(x -> {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> sheet(a, name, link));
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                ClipboardManager cm = a.getSystemService(ClipboardManager.class);
                cm.setPrimaryClip(ClipData.newPlainText("Voice Island look", code));
                Toast.makeText(a, "Code copied", Toast.LENGTH_SHORT).show();
            });
        });
        present(dlg);
    }

    /** The Android share sheet with the look's link in a short message. */
    private static void sheet(MainActivity a, String name, String link) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, "Voice Island look '" + name + "': " + link);
        a.startActivity(Intent.createChooser(send, "Share look"));
    }

    /** {@code text} as a QR code: dark modules on a white rounded card with the standard four-module quiet zone, about {@code sizePx} wide. */
    static Bitmap qr(String text, int sizePx) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 0);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        BitMatrix m;
        try {
            m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
        } catch (WriterException e) {
            throw new IllegalStateException(e); // a look link is far below the QR capacity
        }
        int quiet = 4, cells = m.getWidth() + 2 * quiet;
        int scale = Math.max(1, sizePx / cells);
        int size = cells * scale;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        cv.drawRoundRect(new RectF(0, 0, size, size), 2f * scale * quiet, 2f * scale * quiet, p);
        p.setAntiAlias(false);
        p.setColor(0xFF0B0B10);
        for (int y = 0; y < m.getHeight(); y++) {
            for (int x = 0; x < m.getWidth(); x++) {
                if (!m.get(x, y)) continue;
                cv.drawRect((x + quiet) * scale, (y + quiet) * scale, (x + quiet + 1) * scale, (y + quiet + 1) * scale, p);
            }
        }
        return bmp;
    }

    // ---- importing ----

    /**
     * Import look: if the clipboard holds a look code, goes straight to the confirm dialog; otherwise
     * asks for one to be pasted.
     */
    static void importLook(MainActivity a) {
        String clip = clipboard(a);
        if (decodeOrNull(clip) != null) { // anything else on the clipboard (a newer or damaged code too) goes to the paste box
            confirmImport(a, clip);
            return;
        }
        EditText in = new EditText(a);
        in.setHint("Paste a look code or link");
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setMinLines(2);
        in.setMaxLines(5);
        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("Import look")
                .setView(in)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Import", null)
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = in.getText().toString();
            if (PresetCode.extract(text) == null) { in.setError("That isn't a Voice Island look code."); return; }
            dlg.dismiss();
            confirmImport(a, text);
        }));
        present(dlg);
    }

    /** The look in {@code text} (a code, a link or a share message), or null if there is none or it is unusable. */
    private static PresetCode.Decoded decodeOrNull(String text) {
        String code = PresetCode.extract(text);
        if (code == null) return null;
        try {
            return PresetCode.decode(code);
        } catch (PresetCode.BadCode e) {
            return null;
        }
    }

    private static String clipboard(MainActivity a) {
        ClipboardManager cm = a.getSystemService(ClipboardManager.class);
        ClipData d = cm.getPrimaryClip();
        if (d == null || d.getItemCount() == 0) return null;
        CharSequence t = d.getItemAt(0).coerceToText(a);
        return t == null ? null : t.toString();
    }

    /**
     * Shows the look in {@code text} (a code, a link or a share message) with its card picture, and
     * Save (adds it to the saved presets under a free name and applies it) or Apply (only applies it).
     */
    static void confirmImport(MainActivity a, String text) {
        String code = PresetCode.extract(text);
        PresetCode.Decoded d;
        try {
            if (code == null) throw new PresetCode.BadCode("That isn't a Voice Island look code.");
            d = PresetCode.decode(code);
        } catch (PresetCode.BadCode e) {
            present(new AlertDialog.Builder(a).setTitle("Can't import this look").setMessage(e.getMessage())
                    .setPositiveButton("OK", null).create());
            return;
        }
        List<GlassPresets.Preset> saved = PresetStore.saved(a);
        GlassPresets.Preset same = GlassPresets.match(d.values, saved); // a built-in look counts too
        List<String> taken = new ArrayList<>();
        for (GlassPresets.Preset p : saved) taken.add(p.name);
        String name = same != null ? same.name : PresetCode.uniqueName(d.name, taken);
        GlassPresets.Preset look = new GlassPresets.Preset(name, false, d.values);

        Ui ui = a.ui();
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(ui.px(20), ui.px(8), ui.px(20), 0);
        ImageView art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        int w = ui.px(240), h = ui.px(150);
        art.setImageBitmap(PresetArt.render(a, a.header().artWallpaper(), d.values, w, h));
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), ui.px(16)); }
        });
        art.setClipToOutline(true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(w, h);
        alp.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(art, alp);
        String note = same != null ? "You already have this look as \u201c" + same.name + "\u201d."
                : !name.equals(d.name) ? "\u201c" + d.name + "\u201d is taken, so it is saved as \u201c" + name + "\u201d."
                : "Save adds it to your presets and applies it; Apply only tries it on.";
        TextView hint = ui.text(note, 13, Ui.SECONDARY, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, ui.px(10), 0, 0);
        body.addView(hint);

        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(name).setView(body).setNegativeButton("Cancel", null);
        if (same == null) {
            b.setPositiveButton("Save", (x, k) -> {
                PresetStore.add(a, name, look.values());
                PresetStore.apply(a, look);
                a.presetImported();
                Toast.makeText(a, "Saved \u201c" + name + "\u201d", Toast.LENGTH_SHORT).show();
            });
            b.setNeutralButton("Apply", (x, k) -> {
                PresetStore.apply(a, look);
                a.presetImported();
            });
        } else {
            b.setPositiveButton("Apply", (x, k) -> {
                PresetStore.apply(a, look);
                a.presetImported();
            });
        }
        present(b.create());
    }
}
