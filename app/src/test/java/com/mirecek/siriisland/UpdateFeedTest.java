package com.mirecek.siriisland;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class UpdateFeedTest {
    @Test
    public void versionsCompareAsNumbers() {
        assertTrue(UpdateFeed.isNewer("v1.60", "1.59"));
        assertTrue(UpdateFeed.isNewer("1.10", "1.9"));
        assertTrue(UpdateFeed.isNewer("2.0", "1.99"));
        assertTrue(UpdateFeed.isNewer("1.59.1", "1.59"));
        assertFalse(UpdateFeed.isNewer("v1.59", "1.59"));
        assertFalse(UpdateFeed.isNewer("1.58", "1.59"));
    }

    @Test
    public void preReleaseComesBeforeTheRelease() {
        assertTrue(UpdateFeed.isNewer("1.60", "1.60-rc2"));
        assertFalse(UpdateFeed.isNewer("1.60-rc2", "1.60"));
        assertTrue(UpdateFeed.isNewer("1.60-rc10", "1.60-rc2"));
        assertTrue(UpdateFeed.isNewer("1.60-rc1", "1.59"));
    }

    @Test
    public void parsePicksTheApk() throws Exception {
        UpdateFeed.Release r = UpdateFeed.parse("{\"tag_name\":\"v1.60\",\"body\":\"notes\",\"assets\":["
                + "{\"name\":\"bounce.gif\",\"browser_download_url\":\"https://x/bounce.gif\",\"size\":5},"
                + "{\"name\":\"VoiceIsland-1.60.apk\",\"browser_download_url\":\"https://x/v.apk\",\"size\":3032440}]}");
        assertEquals("1.60", r.version);
        assertEquals("https://x/v.apk", r.apkUrl);
        assertEquals(3032440, r.apkSize);
        assertEquals("notes", r.notes);
    }

    @Test
    public void parseIgnoresDraftsPreReleasesAndReleasesWithoutApk() throws Exception {
        String apk = "\"assets\":[{\"name\":\"a.apk\",\"browser_download_url\":\"https://x/a.apk\",\"size\":1}]";
        assertNull(UpdateFeed.parse("{\"tag_name\":\"v2\",\"prerelease\":true," + apk + "}"));
        assertNull(UpdateFeed.parse("{\"tag_name\":\"v2\",\"draft\":true," + apk + "}"));
        assertNull(UpdateFeed.parse("{\"tag_name\":\"v2\",\"assets\":[]}"));
    }

    @Test
    public void notesDropMarkdownAndKeepEmphasis() {
        List<UpdateFeed.NoteLine> n = UpdateFeed.notes("## What's new\r\n\r\n\r\n- **Bounce style**: `Original` or ClearPDF\n\nInstall it.\n\n");
        assertEquals(5, n.size());
        assertEquals("What's new", n.get(0).text);
        assertTrue(n.get(0).heading);
        assertEquals("", n.get(1).text);
        assertEquals("Bounce style: Original or ClearPDF", n.get(2).text);
        assertTrue(n.get(2).bullet);
        assertArrayEquals(new int[]{0, 12}, n.get(2).bold);
        assertEquals("", n.get(3).text);
        assertEquals("Install it.", n.get(4).text);
    }
}
