package com.mirecek.siriisland;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The error log's text format, with no Android in it: entry layout, keeping the file under its size
 * cap by dropping the oldest entries, and reading it back newest first. Each entry is a header line
 * starting with {@code "### "} followed by its body; see {@link ErrorLog} for where it is stored.
 */
final class ErrorLogText {
    /** The file is kept at or under this many characters. */
    static final int MAX_CHARS = 64 * 1024;
    private static final String MARK = "### ";
    private static final String CUT = "\n… (cut: the entry is longer than the log's size limit)\n";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US);

    private ErrorLogText() {}

    /** One entry: a header with time, app version, thread and tag, then the body (always ends with a newline). */
    static String entry(long timeMs, ZoneId zone, String version, String thread, String tag, String body) {
        String head = MARK + TIME.format(Instant.ofEpochMilli(timeMs).atZone(zone))
                + " · v" + version + " · " + thread + " · " + tag + "\n";
        // A body line that looked like a header would split this entry in two when read back.
        String safe = (body.startsWith(MARK) ? " " + body : body).replace("\n" + MARK, "\n " + MARK).stripTrailing();
        return head + safe + "\n";
    }

    /**
     * {@code log} with {@code entry} added at the end, at most {@code maxChars} long: oldest whole
     * entries go first; an entry that alone exceeds the cap is cut at its end (its top lines stay).
     */
    static String append(String log, String entry, int maxChars) {
        return fit(log.isEmpty() || log.endsWith("\n") ? log + entry : log + "\n" + entry, maxChars);
    }

    /** {@code entry} with " · ×N" after its header for a failure that happened {@code times} times; unchanged below 2. */
    static String repeated(String entry, int times) {
        if (times < 2) return entry;
        int nl = entry.indexOf('\n');
        return entry.substring(0, nl) + " · \u00d7" + times + entry.substring(nl);
    }

    /**
     * {@code log} with the last occurrence of {@code old} replaced by {@code replacement}, kept under
     * {@code maxChars} like {@link #append}. If {@code old} is gone (pushed out of the log or cleared),
     * {@code replacement} is appended instead.
     */
    static String replaceLast(String log, String old, String replacement, int maxChars) {
        int i = log.lastIndexOf(old);
        if (i < 0) return append(log, replacement, maxChars);
        return fit(log.substring(0, i) + replacement + log.substring(i + old.length()), maxChars);
    }

    private static String fit(String s, int maxChars) {
        while (s.length() > maxChars) {
            int next = s.indexOf("\n" + MARK);
            if (next < 0) break;
            s = s.substring(next + 1);
        }
        if (s.length() > maxChars) s = s.substring(0, Math.max(0, maxChars - CUT.length())) + CUT;
        return s;
    }

    /** Number of entries in {@code log}. */
    static int count(String log) {
        int n = log.startsWith(MARK) ? 1 : 0;
        for (int i = log.indexOf("\n" + MARK); i >= 0; i = log.indexOf("\n" + MARK, i + 1)) n++;
        return n;
    }

    /** The entries of {@code log} in reverse order (newest first), each kept intact. */
    static String newestFirst(String log) {
        List<String> entries = new ArrayList<>();
        int start = 0;
        for (int i = log.indexOf("\n" + MARK); i >= 0; i = log.indexOf("\n" + MARK, i + 1)) {
            entries.add(log.substring(start, i + 1));
            start = i + 1;
        }
        entries.add(log.substring(start));
        StringBuilder out = new StringBuilder(log.length() + entries.size());
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (out.length() > 0) out.append('\n');
            out.append(entries.get(i));
        }
        return out.toString();
    }

    /** The throwable's stack trace, causes included. */
    static String describe(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }
}
