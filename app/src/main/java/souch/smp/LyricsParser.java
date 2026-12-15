/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2026  Haoke Community Optimization
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package souch.smp;

import android.util.Log;

import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure offline LRC and embedded audio tag lyrics parser (GitLab #130).
 * Supports UTF-8 (with or without BOM) and GB18030/GBK fallback for local Chinese .lrc files.
 */
public final class LyricsParser {

    public static final class LyricLine {
        public final long timeMs; // -1 for unsynced plain lyrics
        public final String text;

        public LyricLine(long timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text;
        }
    }

    public static final class LyricsDocument {
        public final List<LyricLine> lines;
        public final boolean synced;

        public LyricsDocument(List<LyricLine> lines, boolean synced) {
            this.lines = lines;
            this.synced = synced;
        }

        public boolean isEmpty() {
            return lines == null || lines.isEmpty();
        }

        public int findActiveIndex(long positionMs) {
            if (!synced || lines == null || lines.isEmpty()) return -1;
            int low = 0;
            int high = lines.size() - 1;
            int ans = -1;
            while (low <= high) {
                int mid = (low + high) >>> 1;
                if (lines.get(mid).timeMs <= positionMs) {
                    ans = mid;
                    low = mid + 1;
                } else {
                    high = mid - 1;
                }
            }
            return ans;
        }
    }

    private static final Pattern TIMESTAMP_PATTERN =
            Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]");
    private static final Pattern OFFSET_PATTERN =
            Pattern.compile("\\[offset:\\s*(-?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
    private static final Pattern META_TAG_PATTERN =
            Pattern.compile("^\\[(ti|ar|al|au|by|re|ve|length|offset):.*]$", Pattern.CASE_INSENSITIVE);

    private LyricsParser() {}

    public static LyricsDocument loadForSong(String audioPath) {
        if (audioPath == null || audioPath.isEmpty()) {
            return new LyricsDocument(Collections.emptyList(), false);
        }

        // 1. Check sibling .lrc file first
        File lrcFile = findSiblingLrcFile(audioPath);
        if (lrcFile != null && lrcFile.isFile() && lrcFile.canRead()) {
            String raw = readTextSmartCharset(lrcFile);
            if (raw != null && !raw.trim().isEmpty()) {
                LyricsDocument doc = parse(raw);
                if (!doc.isEmpty()) {
                    return doc;
                }
            }
        }

        // 2. Fallback to embedded tag lyrics via jaudiotagger
        try {
            File audio = new File(audioPath);
            if (audio.isFile() && audio.canRead()) {
                AudioFile af = AudioFileIO.read(audio);
                Tag tag = af != null ? af.getTag() : null;
                if (tag != null) {
                    String embedded = tag.getFirst(FieldKey.LYRICS);
                    if (embedded != null && !embedded.trim().isEmpty()) {
                        LyricsDocument doc = parse(embedded);
                        if (!doc.isEmpty()) {
                            return doc;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.d("LyricsParser", "No embedded lyrics for " + audioPath + ": " + e.getMessage());
        }

        return new LyricsDocument(Collections.emptyList(), false);
    }

    private static File findSiblingLrcFile(String audioPath) {
        int dotIdx = audioPath.lastIndexOf('.');
        String base = dotIdx > 0 ? audioPath.substring(0, dotIdx) : audioPath;
        File lower = new File(base + ".lrc");
        if (lower.exists()) return lower;
        File upper = new File(base + ".LRC");
        if (upper.exists()) return upper;
        File txt = new File(base + ".txt");
        if (txt.exists() && txt.length() < 256 * 1024) return txt;
        return null;
    }

    private static String readTextSmartCharset(File file) {
        if (file.length() > 2 * 1024 * 1024) {
            return null; // Guard against accidentally opening giant files
        }
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            byte[] bytes = bos.toByteArray();
            if (bytes.length == 0) return "";

            // UTF-8 BOM
            if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF
                    && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
                return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
            }
            // UTF-16 BOM
            if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
                return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
            }
            if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
                return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
            }

            // Try strict UTF-8 first
            try {
                CharsetDecoder utf8 = StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT);
                return utf8.decode(ByteBuffer.wrap(bytes)).toString();
            } catch (CharacterCodingException e) {
                // Fallback to GB18030 (common for Chinese .lrc files)
                try {
                    return new String(bytes, Charset.forName("GB18030"));
                } catch (Exception e2) {
                    return new String(bytes, StandardCharsets.UTF_8);
                }
            }
        } catch (IOException e) {
            return null;
        }
    }

    public static LyricsDocument parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new LyricsDocument(Collections.emptyList(), false);
        }

        long offsetMs = 0L;
        Matcher offsetMatcher = OFFSET_PATTERN.matcher(raw);
        if (offsetMatcher.find()) {
            try {
                offsetMs = Long.parseLong(offsetMatcher.group(1));
            } catch (NumberFormatException ignored) {
            }
        }

        ArrayList<LyricLine> syncedLines = new ArrayList<>();
        ArrayList<LyricLine> plainLines = new ArrayList<>();

        String[] rawLines = raw.split("\\r?\\n");
        for (String line : rawLines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;

            Matcher m = TIMESTAMP_PATTERN.matcher(trimmed);
            ArrayList<Long> timestamps = new ArrayList<>();
            int lastEnd = 0;
            while (m.find()) {
                long minutes = parseLongSafe(m.group(1));
                long seconds = parseLongSafe(m.group(2));
                String frac = m.group(3);
                long millis = 0L;
                if (frac != null && !frac.isEmpty()) {
                    if (frac.length() == 1) millis = parseLongSafe(frac) * 100L;
                    else if (frac.length() == 2) millis = parseLongSafe(frac) * 10L;
                    else millis = parseLongSafe(frac.substring(0, 3));
                }
                long ts = Math.max(0L, minutes * 60_000L + seconds * 1000L + millis + offsetMs);
                timestamps.add(ts);
                lastEnd = m.end();
            }

            if (!timestamps.isEmpty()) {
                String content = trimmed.substring(lastEnd).trim();
                if (!content.isEmpty()) {
                    for (Long ts : timestamps) {
                        syncedLines.add(new LyricLine(ts, content));
                    }
                }
            } else if (!META_TAG_PATTERN.matcher(trimmed).matches()) {
                plainLines.add(new LyricLine(-1L, trimmed));
            }
        }

        if (!syncedLines.isEmpty()) {
            Collections.sort(syncedLines, new Comparator<LyricLine>() {
                @Override
                public int compare(LyricLine a, LyricLine b) {
                    return Long.compare(a.timeMs, b.timeMs);
                }
            });
            return new LyricsDocument(syncedLines, true);
        }
        return new LyricsDocument(plainLines, false);
    }

    private static long parseLongSafe(String s) {
        if (s == null) return 0L;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
