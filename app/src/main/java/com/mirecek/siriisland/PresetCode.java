package com.mirecek.siriisland;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collection;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * A glass preset as a short text code to share: {@code VI1.} and then the URL-safe base64 of
 * {@code [value count][name length][name, UTF-8][one zigzag varint per value][CRC-32]}. The version
 * in the prefix changes whenever KEYS does, so an old app rejects a newer code instead of misreading it.
 * Pure Java; the Android side (share sheet, QR, import dialog) is {@link PresetShare}.
 */
final class PresetCode {
    private PresetCode() {}

    /** The link a code travels in, for the QR code and the share text. */
    static final String LINK_PREFIX = "voiceisland://preset/";
    private static final String VERSION = "VI1.";
    private static final Pattern CODE = Pattern.compile("VI\\d+\\.[A-Za-z0-9_-]+");
    /** Name given to a code that carries none. */
    static final String FALLBACK_NAME = "Shared look";

    /** A code that can't be turned into a preset; the message says why, in words for the user. */
    static final class BadCode extends Exception {
        BadCode(String message) { super(message); }
    }

    static final class Decoded {
        /** Already clean (see {@link #cleanName}), but may clash with a built-in or saved name: use {@link #uniqueName}. */
        final String name;
        /** In GlassPresets.KEYS order, every value inside its valid range. */
        final int[] values;

        Decoded(String name, int[] values) {
            this.name = name;
            this.values = values;
        }
    }

    /** The code for {@code name} (cleaned the same way as on import) and its values (KEYS order). */
    static String encode(String name, int[] values) {
        if (values.length != GlassPresets.KEYS.length) throw new IllegalArgumentException("values");
        byte[] nameBytes = cleanName(name).getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(GlassPresets.KEYS.length);
        out.write(nameBytes.length);
        out.write(nameBytes, 0, nameBytes.length);
        for (int i = 0; i < values.length; i++) writeVarint(out, zigzag(pack(i, GlassPresets.clamp(i, values[i]))));
        byte[] body = out.toByteArray();
        CRC32 crc = new CRC32();
        crc.update(body, 0, body.length);
        long sum = crc.getValue();
        byte[] all = new byte[body.length + 4];
        System.arraycopy(body, 0, all, 0, body.length);
        for (int i = 0; i < 4; i++) all[body.length + i] = (byte) (sum >>> (24 - 8 * i));
        return VERSION + Base64.getUrlEncoder().withoutPadding().encodeToString(all);
    }

    /** {@link #LINK_PREFIX} plus the code. */
    static String link(String name, int[] values) { return LINK_PREFIX + encode(name, values); }

    /**
     * The last code in {@code text} (a bare code, a link or the whole share message), or null if
     * there is none. Last, so a preset named like a code can't hide the real one after it.
     */
    static String extract(String text) {
        if (text == null) return null;
        Matcher m = CODE.matcher(text);
        String found = null;
        while (m.find()) found = m.group();
        return found;
    }

    /** Decodes a code from {@link #extract}; throws {@link BadCode} for anything that isn't an intact code of this version. */
    static Decoded decode(String code) throws BadCode {
        if (code == null || !code.startsWith("VI")) throw new BadCode("That isn't a Voice Island look code.");
        if (!code.startsWith(VERSION)) {
            throw new BadCode(CODE.matcher(code).matches()
                    ? "This look comes from a different version of Voice Island. Update the app and try again."
                    : "That isn't a Voice Island look code.");
        }
        byte[] all;
        try {
            all = Base64.getUrlDecoder().decode(code.substring(VERSION.length()));
        } catch (IllegalArgumentException e) {
            throw new BadCode("The look code is damaged.");
        }
        if (all.length < 2 + 4) throw new BadCode("The look code is too short.");
        int bodyLen = all.length - 4;
        CRC32 crc = new CRC32();
        crc.update(all, 0, bodyLen);
        long want = 0;
        for (int i = 0; i < 4; i++) want = (want << 8) | (all[bodyLen + i] & 0xFF);
        if (want != crc.getValue()) throw new BadCode("The look code is damaged (it doesn't add up).");
        int[] pos = {0};
        int count = all[pos[0]++] & 0xFF;
        if (count != GlassPresets.KEYS.length) throw new BadCode("The look code is from a different version of Voice Island.");
        int nameLen = all[pos[0]++] & 0xFF;
        if (pos[0] + nameLen > bodyLen) throw new BadCode("The look code is too short.");
        String name = new String(all, pos[0], nameLen, StandardCharsets.UTF_8);
        pos[0] += nameLen;
        int[] v = new int[count];
        for (int i = 0; i < count; i++) {
            long z = readVarint(all, pos, bodyLen);
            v[i] = GlassPresets.clamp(i, unpack(i, unzigzag(z)));
        }
        if (pos[0] != bodyLen) throw new BadCode("The look code has extra data.");
        return new Decoded(cleanName(name), v);
    }

    /** Name without control characters, trimmed, cut to GlassPresets.MAX_NAME characters; never empty. */
    static String cleanName(String raw) {
        StringBuilder sb = new StringBuilder();
        if (raw != null) {
            for (int i = 0; i < raw.length(); i++) {
                char ch = raw.charAt(i);
                if (!Character.isISOControl(ch)) sb.append(ch);
            }
        }
        String n = sb.toString().trim();
        if (n.length() > GlassPresets.MAX_NAME) {
            int end = GlassPresets.MAX_NAME;
            if (Character.isHighSurrogate(n.charAt(end - 1))) end--; // never cut an emoji in half
            n = n.substring(0, end).trim();
        }
        return n.isEmpty() ? FALLBACK_NAME : n;
    }

    /**
     * {@code raw} cleaned, and if it clashes (any case) with a built-in preset or one of {@code taken},
     * numbered: "Name 2", "Name 3" ... (the base is shortened so the result still fits).
     */
    static String uniqueName(String raw, Collection<String> taken) {
        String base = cleanName(raw);
        String name = base;
        for (int n = 2; clashes(name, taken); n++) {
            String suffix = " " + n;
            name = fit(base, suffix) + suffix;
        }
        return name;
    }

    /** {@code base} cut so that it and {@code suffix} fit in MAX_NAME, not through an emoji. */
    private static String fit(String base, String suffix) {
        int end = GlassPresets.MAX_NAME - suffix.length();
        if (base.length() <= end) return base;
        if (end > 0 && Character.isHighSurrogate(base.charAt(end - 1))) end--;
        return base.substring(0, end).trim();
    }

    private static boolean clashes(String name, Collection<String> taken) {
        String low = name.toLowerCase(Locale.ROOT);
        for (GlassPresets.Preset p : GlassPresets.BUILT_IN) if (p.name.toLowerCase(Locale.ROOT).equals(low)) return true;
        for (String t : taken) if (t.toLowerCase(Locale.ROOT).equals(low)) return true;
        return false;
    }

    /**
     * What goes on the wire for KEYS[i]: a colour as 0 (Auto) or 1 + its 24-bit RGB (it is always opaque),
     * anything else as is.
     */
    private static int pack(int i, int v) {
        return GlassPresets.isColour(GlassPresets.KEYS[i]) ? (v == 0 ? 0 : 1 + (v & 0xFFFFFF)) : v;
    }

    private static int unpack(int i, long v) {
        if (GlassPresets.isColour(GlassPresets.KEYS[i])) return v <= 0 || v > 0x1000000 ? 0 : 0xFF000000 | (int) (v - 1);
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, v));
    }

    private static long zigzag(int v) { return ((long) v << 1) ^ ((long) v >> 63); }

    private static long unzigzag(long z) { return (z >>> 1) ^ -(z & 1); }

    private static void writeVarint(ByteArrayOutputStream out, long v) {
        while ((v & ~0x7FL) != 0) {
            out.write((int) ((v & 0x7F) | 0x80));
            v >>>= 7;
        }
        out.write((int) v);
    }

    /** One varint from {@code b} at {@code pos[0]}, stopping before {@code end}; at most 5 bytes (values are 32-bit). */
    private static long readVarint(byte[] b, int[] pos, int end) throws BadCode {
        long v = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            if (pos[0] >= end) throw new BadCode("The look code is too short.");
            int x = b[pos[0]++] & 0xFF;
            v |= (long) (x & 0x7F) << shift;
            if ((x & 0x80) == 0) return v;
        }
        throw new BadCode("The look code is damaged.");
    }
}
