package com.mirecek.siriisland;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The newest GitHub release (the releases/latest API answer), and how version names compare. */
final class UpdateFeed {
    private UpdateFeed() {}

    /** A published release with an APK attached. */
    static final class Release {
        /** Version name without the tag's leading "v", e.g. "1.60". */
        final String version;
        final String notes;
        final String apkUrl;
        final long apkSize;

        Release(String version, String notes, String apkUrl, long apkSize) {
            this.version = version;
            this.notes = notes;
            this.apkUrl = apkUrl;
            this.apkSize = apkSize;
        }
    }

    /** The release in {@code json}, or null for a draft, a pre-release or one without an .apk asset. */
    static Release parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null;
        String version = stripV(o.getString("tag_name"));
        JSONArray assets = o.optJSONArray("assets");
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            String url = a.optString("browser_download_url", "");
            if (a.optString("name", "").toLowerCase(java.util.Locale.ROOT).endsWith(".apk") && !url.isEmpty()) {
                return new Release(version, o.optString("body", ""), url, a.optLong("size", -1));
            }
        }
        return null;
    }

    /** True when {@code candidate} is a later version than {@code installed}. */
    static boolean isNewer(String candidate, String installed) { return compare(candidate, installed) > 0; }

    /**
     * Compares "1.60", "v1.60", "1.60-rc2": the dotted numbers first (1.9 < 1.10), then a version with a
     * suffix comes before the same one without ("1.60-rc2" < "1.60"), and suffixes compare with their numbers
     * as numbers ("rc2" < "rc10").
     */
    static int compare(String a, String b) {
        a = stripV(a);
        b = stripV(b);
        String[] sa = a.split("-", 2);
        String[] sb = b.split("-", 2);
        String[] na = sa[0].split("\\.");
        String[] nb = sb[0].split("\\.");
        for (int i = 0; i < Math.max(na.length, nb.length); i++) {
            int c = Long.compare(number(na, i), number(nb, i));
            if (c != 0) return c;
        }
        boolean hasA = sa.length > 1;
        boolean hasB = sb.length > 1;
        if (hasA != hasB) return hasA ? -1 : 1;
        return hasA ? natural(sa[1], sb[1]) : 0;
    }

    /** One line of the release notes, without its Markdown marks. */
    static final class NoteLine {
        final String text;
        final boolean heading;
        final boolean bullet;
        /** Start/end pairs of the **bold** runs in {@link #text}. */
        final int[] bold;

        NoteLine(String text, boolean heading, boolean bullet, int[] bold) {
            this.text = text;
            this.heading = heading;
            this.bullet = bullet;
            this.bold = bold;
        }
    }

    /**
     * The release notes as lines to show: headings and bullets marked, **bold** runs found, code ticks
     * dropped; one empty line (text "") between paragraphs, never a run of them, none at either end.
     */
    static java.util.List<NoteLine> notes(String markdown) {
        java.util.List<NoteLine> out = new java.util.ArrayList<>();
        for (String raw : markdown.replace("\r", "").split("\n")) {
            String l = raw.strip();
            if (l.isEmpty()) {
                if (!out.isEmpty() && !out.get(out.size() - 1).text.isEmpty()) out.add(new NoteLine("", false, false, new int[0]));
                continue;
            }
            boolean heading = l.startsWith("#");
            boolean bullet = !heading && (l.startsWith("- ") || l.startsWith("* "));
            if (heading) l = l.replaceFirst("^#+\\s*", "");
            else if (bullet) l = l.substring(2);
            l = l.replace("`", "");
            StringBuilder text = new StringBuilder();
            java.util.List<Integer> bold = new java.util.ArrayList<>();
            int at = 0;
            while (true) {
                int open = l.indexOf("**", at);
                int close = open < 0 ? -1 : l.indexOf("**", open + 2);
                if (close < 0) break;
                text.append(l, at, open);
                bold.add(text.length());
                text.append(l, open + 2, close);
                bold.add(text.length());
                at = close + 2;
            }
            text.append(l.substring(at));
            out.add(new NoteLine(text.toString(), heading, bullet, bold.stream().mapToInt(Integer::intValue).toArray()));
        }
        while (!out.isEmpty() && out.get(out.size() - 1).text.isEmpty()) out.remove(out.size() - 1);
        return out;
    }

    private static String stripV(String s) {
        s = s.strip();
        return s.startsWith("v") || s.startsWith("V") ? s.substring(1) : s;
    }

    private static long number(String[] parts, int i) {
        if (i >= parts.length) return 0;
        try {
            return Long.parseLong(parts[i].strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Text runs compare as text, digit runs as numbers. */
    private static int natural(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char ca = a.charAt(i), cb = b.charAt(j);
            if (Character.isDigit(ca) && Character.isDigit(cb)) {
                int si = i, sj = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
                while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
                int c = new java.math.BigInteger(a.substring(si, i)).compareTo(new java.math.BigInteger(b.substring(sj, j)));
                if (c != 0) return c;
            } else {
                if (ca != cb) return Character.compare(ca, cb);
                i++;
                j++;
            }
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }
}
