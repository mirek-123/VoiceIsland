package com.mirecek.siriisland;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class PresetCodeTest {
    private static PresetCode.Decoded decode(String code) {
        try {
            return PresetCode.decode(code);
        } catch (PresetCode.BadCode e) {
            throw new AssertionError(e.getMessage(), e);
        }
    }

    private static String rejection(String code) {
        try {
            PresetCode.decode(code);
        } catch (PresetCode.BadCode e) {
            return e.getMessage();
        }
        fail("accepted: " + code);
        return null;
    }

    @Test
    public void everyBuiltInRoundTrips() {
        for (GlassPresets.Preset p : GlassPresets.BUILT_IN) {
            PresetCode.Decoded d = decode(PresetCode.encode(p.name, p.values()));
            assertEquals(p.name, d.name);
            assertArrayEquals(p.name, p.values(), d.values);
        }
    }

    @Test
    public void extremesAndColoursRoundTrip() {
        int[] v = new int[GlassPresets.KEYS.length];
        for (int i = 0; i < v.length; i++) v[i] = GlassPresets.isColour(GlassPresets.KEYS[i]) ? 0xFF0A84FF : GlassPresets.MAX[i];
        assertArrayEquals(v, decode(PresetCode.encode("Max \u00e9\u4e2d", v)).values);
        for (int i = 0; i < v.length; i++) if (!GlassPresets.isColour(GlassPresets.KEYS[i])) v[i] = GlassPresets.MIN[i];
        assertArrayEquals(v, decode(PresetCode.encode("Min", v)).values);
        assertEquals("Max \u00e9\u4e2d", decode(PresetCode.encode("Max \u00e9\u4e2d", v)).name);
    }

    @Test
    public void codeIsShortAndUrlSafe() {
        String code = PresetCode.encode("Dark", GlassPresets.BUILT_IN.get(4).values());
        assertTrue(code, code.startsWith("VI1."));
        assertTrue(code, code.matches("VI1\\.[A-Za-z0-9_-]+"));
        assertTrue(code, code.length() < 120);
    }

    @Test
    public void everyChangedCharacterIsRejected() {
        String code = PresetCode.encode("Vivid", GlassPresets.BUILT_IN.get(5).values());
        int head = "VI1.".length();
        // Not the last character: its unused low bits carry no data, so changing them changes nothing.
        for (int i = head; i < code.length() - 1; i++) {
            char c = code.charAt(i);
            char other = c == 'A' ? 'B' : 'A';
            String bad = code.substring(0, i) + other + code.substring(i + 1);
            try {
                PresetCode.decode(bad);
                fail("accepted a change at " + i);
            } catch (PresetCode.BadCode expected) {
                // rejected
            }
        }
    }

    @Test
    public void truncatedAndExtendedCodesAreRejected() {
        String code = PresetCode.encode("Dark", GlassPresets.BUILT_IN.get(4).values());
        for (int cut : new int[]{1, 2, 5, 40}) rejection(code.substring(0, code.length() - cut));
        rejection(code + "AAAA");
        rejection("VI1.");
        rejection("VI1.AAAA");
    }

    @Test
    public void oldAndForeignPayloadsAreRejected() {
        assertTrue(rejection("VI2.AAAAAAAAAAAA").contains("different version"));
        assertTrue(rejection("VI0.AAAAAAAAAAAA").contains("different version"));
        assertTrue(rejection("hello").contains("isn't a Voice Island"));
        assertTrue(rejection("").contains("isn't a Voice Island"));
        rejection("VI1.%%%%%%%%");
        rejection("VI1.[]");
    }

    @Test
    public void payloadWithFewerValuesIsRejectedEvenWithAValidChecksum() throws Exception {
        // 24 values instead of 25, with a correct checksum: what an older build's code would look like.
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(24);
        out.write(1);
        out.write('x');
        for (int i = 0; i < 24; i++) out.write(0);
        byte[] body = out.toByteArray();
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(body, 0, body.length);
        byte[] all = Arrays.copyOf(body, body.length + 4);
        for (int i = 0; i < 4; i++) all[body.length + i] = (byte) (crc.getValue() >>> (24 - 8 * i));
        String code = "VI1." + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(all);
        assertTrue(rejection(code).contains("different version"));
    }

    @Test
    public void outOfRangeValuesAreClamped() throws Exception {
        // Hand-built with a valid checksum: every value huge, a colour with a stray alpha, the switch at 7.
        int[] v = new int[GlassPresets.KEYS.length];
        Arrays.fill(v, 100000);
        int depth = GlassPresets.indexOf(Prefs.CPDF_DEPTH);
        v[depth] = 7;
        // encode() clamps itself, so go through the wire format directly.
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(v.length);
        out.write(1);
        out.write('x');
        for (int i = 0; i < v.length; i++) {
            long packed = GlassPresets.isColour(GlassPresets.KEYS[i]) ? 0x1000000L : v[i];
            long z = packed << 1;
            while ((z & ~0x7FL) != 0) { out.write((int) ((z & 0x7F) | 0x80)); z >>>= 7; }
            out.write((int) z);
        }
        byte[] body = out.toByteArray();
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(body, 0, body.length);
        byte[] all = Arrays.copyOf(body, body.length + 4);
        for (int i = 0; i < 4; i++) all[body.length + i] = (byte) (crc.getValue() >>> (24 - 8 * i));
        int[] got = decode("VI1." + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(all)).values;
        for (int i = 0; i < got.length; i++) {
            if (GlassPresets.isColour(GlassPresets.KEYS[i])) assertEquals(0xFFFFFFFF, got[i]);
            else assertEquals(GlassPresets.KEYS[i], GlassPresets.MAX[i], got[i]);
        }
        assertEquals(1, got[depth]);
    }

    @Test
    public void encodeClampsToo() {
        int[] v = GlassPresets.DEFAULTS.clone();
        v[GlassPresets.indexOf(Prefs.GLASS_FROST)] = 5000;
        v[GlassPresets.indexOf(Prefs.GLASS_BRIGHTNESS)] = -5000;
        int[] got = decode(PresetCode.encode("x", v)).values;
        assertEquals(100, got[GlassPresets.indexOf(Prefs.GLASS_FROST)]);
        assertEquals(-50, got[GlassPresets.indexOf(Prefs.GLASS_BRIGHTNESS)]);
    }

    @Test
    public void extractFindsTheCodeInALinkOrAMessage() {
        String code = PresetCode.encode("Dark", GlassPresets.BUILT_IN.get(4).values());
        assertEquals(code, PresetCode.extract(code));
        assertEquals(code, PresetCode.extract("  " + code + "\n"));
        assertEquals(code, PresetCode.extract("voiceisland://preset/" + code));
        assertEquals(code, PresetCode.extract("Voice Island look 'VI1.fake': voiceisland://preset/" + code));
        assertNull(PresetCode.extract("nothing to see"));
        assertNull(PresetCode.extract(null));
    }

    @Test
    public void namesAreCleanedAndCut() {
        assertEquals("Neon", PresetCode.cleanName("  Neon \n"));
        assertEquals("AB", PresetCode.cleanName("A\u0000B"));
        assertEquals(PresetCode.FALLBACK_NAME, PresetCode.cleanName("   "));
        assertEquals(PresetCode.FALLBACK_NAME, PresetCode.cleanName(null));
        String cut = PresetCode.cleanName("123456789012345678901234567890");
        assertEquals("123456789012345678901234", cut);
        // An emoji (two chars) straddling the limit is dropped whole, not split.
        String emoji = PresetCode.cleanName("12345678901234567890123\uD83D\uDE00");
        assertEquals("12345678901234567890123", emoji);
        assertEquals(cut, decode(PresetCode.encode("123456789012345678901234567890", GlassPresets.DEFAULTS)).name);
    }

    @Test
    public void clashingNamesAreNumbered() {
        assertEquals("Neon", PresetCode.uniqueName("Neon", Collections.emptyList()));
        assertEquals("apple 2", PresetCode.uniqueName("apple", Collections.emptyList()));
        assertEquals("Neon 2", PresetCode.uniqueName("Neon", Arrays.asList("neon")));
        assertEquals("Neon 3", PresetCode.uniqueName("Neon", Arrays.asList("Neon", "Neon 2")));
        assertEquals("Default 2", PresetCode.uniqueName("Default", Collections.emptyList()));
        String longName = "123456789012345678901234";
        String u = PresetCode.uniqueName(longName, Arrays.asList(longName));
        assertEquals("1234567890123456789012 2", u);
        assertTrue(u.length() <= GlassPresets.MAX_NAME);
        assertEquals(PresetCode.FALLBACK_NAME + " 2", PresetCode.uniqueName("", Arrays.asList(PresetCode.FALLBACK_NAME)));
    }

    @Test
    public void everyUniqueNameIsAValidPresetName() {
        for (String n : new String[]{"Clear", "Dark", "x", "  y  ", "123456789012345678901234"}) {
            assertEquals(PresetCode.uniqueName(n, Collections.emptyList()),
                    GlassPresets.validateName(PresetCode.uniqueName(n, Collections.emptyList())));
        }
    }
}
