package com.mirecek.siriisland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.ZoneOffset;

import org.junit.Test;

public class ErrorLogTextTest {
    private static String entry(int n, String body) {
        return ErrorLogText.entry(1_000_000_000_000L + n * 1000L, ZoneOffset.UTC, "1.58", "main", "tag" + n, body);
    }

    @Test public void entryHasHeaderWithTimeVersionThreadAndTag() {
        String e = ErrorLogText.entry(1_000_000_000_000L, ZoneOffset.UTC, "1.58", "glass-capture", "glass.capture", "boom\n\n");
        assertEquals("### 2001-09-09 01:46:40 · v1.58 · glass-capture · glass.capture\nboom\n", e);
    }

    @Test public void appendKeepsEverythingUnderTheCap() {
        String log = ErrorLogText.append("", entry(1, "a"), 1000);
        log = ErrorLogText.append(log, entry(2, "b"), 1000);
        assertEquals(entry(1, "a") + entry(2, "b"), log);
    }

    @Test public void appendDropsOldestWholeEntriesFirst() {
        String body = "x".repeat(100);
        String log = "";
        for (int i = 1; i <= 5; i++) log = ErrorLogText.append(log, entry(i, body), 400);
        assertTrue(log.length() <= 400);
        assertFalse(log.contains("tag1"));
        assertTrue(log.startsWith("### "));
        assertTrue(log.endsWith(entry(5, body)));
        assertEquals(ErrorLogText.count(log), 2);
    }

    @Test public void anEntryLargerThanTheCapIsCutAtItsEndAndKeepsItsHeader() {
        String log = ErrorLogText.append(entry(1, "old"), entry(2, "line\n".repeat(500)), 300);
        assertTrue(log.length() <= 300);
        assertTrue(log.startsWith("### 2001-09-09 01:46:42"));
        assertFalse(log.contains("tag1"));
    }

    @Test public void newestFirstReversesEntriesAndKeepsEachIntact() {
        String log = entry(1, "first\nsecond line") + entry(2, "other");
        String shown = ErrorLogText.newestFirst(log);
        assertTrue(shown.startsWith("### 2001-09-09 01:46:42"));
        assertTrue(shown.indexOf("tag2") < shown.indexOf("tag1"));
        assertTrue(shown.contains("first\nsecond line\n"));
    }

    @Test public void aBodyLineThatLooksLikeAHeaderDoesNotSplitTheEntry() {
        String log = entry(1, "### fake\ntext\n### another") + entry(2, "b");
        assertEquals(2, ErrorLogText.count(log));
        String shown = ErrorLogText.newestFirst(log);
        assertTrue(shown.indexOf("tag2") < shown.indexOf("fake"));
        assertTrue(shown.contains("fake"));
        assertTrue(shown.contains("another"));
    }

    @Test public void emptyLogHasNoEntries() {
        assertEquals(0, ErrorLogText.count(""));
        assertEquals("", ErrorLogText.newestFirst(""));
    }

    @Test public void describeIncludesTheCauses() {
        String s = ErrorLogText.describe(new IllegalStateException("outer", new RuntimeException("inner")));
        assertTrue(s.contains("IllegalStateException: outer"));
        assertTrue(s.contains("Caused by: java.lang.RuntimeException: inner"));
    }

    @Test public void aRepeatedEntryShowsItsCountInTheHeaderOnly() {
        String e = entry(1, "boom\nmore");
        assertEquals(e, ErrorLogText.repeated(e, 1));
        String r = ErrorLogText.repeated(e, 12);
        assertTrue(r.startsWith("### 2001-09-09 01:46:41 \u00b7 v1.58 \u00b7 main \u00b7 tag1 \u00b7 \u00d712\nboom\nmore\n"));
        assertEquals(1, ErrorLogText.count(r));
    }

    @Test public void replacingAnEntryKeepsTheOthersAndTheOrder() {
        String a = entry(1, "a"), b = entry(2, "b"), c = entry(3, "c");
        String log = a + b + c;
        String twice = ErrorLogText.repeated(b, 2);
        String log2 = ErrorLogText.replaceLast(log, b, twice, 1000);
        assertEquals(a + twice + c, log2);
        // The counted form is found again on the next update.
        assertEquals(a + ErrorLogText.repeated(b, 4) + c,
                ErrorLogText.replaceLast(log2, twice, ErrorLogText.repeated(b, 4), 1000));
    }

    @Test public void anEntryPushedOutOfTheLogIsAppendedAgainWithItsCount() {
        String a = entry(1, "a"), b = entry(2, "b");
        String log = ErrorLogText.replaceLast(b, a, ErrorLogText.repeated(a, 3), 1000);
        assertEquals(b + ErrorLogText.repeated(a, 3), log);
    }
}
