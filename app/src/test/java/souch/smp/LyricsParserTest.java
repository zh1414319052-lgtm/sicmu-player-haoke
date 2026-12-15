/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2026  Haoke Community Optimization
 */
package souch.smp;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LyricsParserTest {

    @Test
    public void parsesSyncedMultiTimestampLrcAndFindsActiveLine() {
        String lrc = "[ti:午夜爵士]\n"
                + "[ar:Bill Evans]\n"
                + "[00:05.50]第一句歌词\n"
                + "[00:12.00][01:02.25]重复副歌\n"
                + "[00:25.100]尾声轻响\n";

        LyricsParser.LyricsDocument doc = LyricsParser.parse(lrc);
        assertFalse(doc.isEmpty());
        assertTrue(doc.synced);
        assertEquals(4, doc.lines.size());
        assertEquals(5500L, doc.lines.get(0).timeMs);
        assertEquals("第一句歌词", doc.lines.get(0).text);
        assertEquals(12000L, doc.lines.get(1).timeMs);
        assertEquals("重复副歌", doc.lines.get(1).text);
        assertEquals(25100L, doc.lines.get(2).timeMs);
        assertEquals(62250L, doc.lines.get(3).timeMs);

        assertEquals(-1, doc.findActiveIndex(3000L));
        assertEquals(0, doc.findActiveIndex(5500L));
        assertEquals(1, doc.findActiveIndex(18000L));
        assertEquals(2, doc.findActiveIndex(30000L));
        assertEquals(3, doc.findActiveIndex(70000L));
    }

    @Test
    public void parsesUnsyncedPlainLyricsFallback() {
        String plain = "Line One\n\nLine Two\n";
        LyricsParser.LyricsDocument doc = LyricsParser.parse(plain);
        assertFalse(doc.isEmpty());
        assertFalse(doc.synced);
        assertEquals(2, doc.lines.size());
        assertEquals("Line One", doc.lines.get(0).text);
        assertEquals(-1, doc.findActiveIndex(1000L));
    }
}
