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

import android.content.Context;
import android.net.Uri;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight Play Next / Up Next queue with standard M3U / M3U8 import & export (GitLab #113).
 */
public class PlayQueueManager {
    private final ArrayList<Long> queuedSongIds = new ArrayList<>();

    public synchronized void playNext(long songId) {
        if (songId <= 0) return;
        queuedSongIds.remove(songId);
        queuedSongIds.add(0, songId);
    }

    public synchronized void addToQueue(long songId) {
        if (songId <= 0) return;
        queuedSongIds.add(songId);
    }

    public synchronized void addAllToQueue(List<RowSong> songs) {
        if (songs == null) return;
        for (RowSong song : songs) {
            if (song != null && song.getID() > 0) {
                queuedSongIds.add(song.getID());
            }
        }
    }

    public synchronized Long pollNextSongId() {
        if (queuedSongIds.isEmpty()) return null;
        return queuedSongIds.remove(0);
    }

    public synchronized int size() {
        return queuedSongIds.size();
    }

    public synchronized boolean isEmpty() {
        return queuedSongIds.isEmpty();
    }

    public synchronized void removeAt(int index) {
        if (index >= 0 && index < queuedSongIds.size()) {
            queuedSongIds.remove(index);
        }
    }

    public synchronized void clear() {
        queuedSongIds.clear();
    }

    public synchronized List<RowSong> resolveSongs(Rows rows) {
        ArrayList<RowSong> result = new ArrayList<>();
        if (rows == null || queuedSongIds.isEmpty()) return result;
        for (Long id : queuedSongIds) {
            RowSong song = rows.findSongById(id);
            if (song != null) {
                result.add(song);
            }
        }
        return result;
    }

    /**
     * Exports the given songs to standard UTF-8 Extended M3U (#EXTM3U / #EXTINF).
     */
    public static boolean exportM3u(Context context, Uri uri, List<RowSong> songs) {
        if (context == null || uri == null || songs == null) return false;
        try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
            if (os == null) return false;
            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(os, StandardCharsets.UTF_8))) {
                writer.write("#EXTM3U\n");
                for (RowSong song : songs) {
                    if (song == null || song.getPath() == null) continue;
                    long secs = Math.max(0L, song.getDurationMs() / 1000L);
                    String artist = song.getArtist() != null ? song.getArtist() : "";
                    String title = song.getTitle() != null ? song.getTitle() : song.getFilename();
                    writer.write("#EXTINF:" + secs + "," + artist + " - " + title + "\n");
                    writer.write(song.getPath() + "\n");
                }
                writer.flush();
                return true;
            }
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Imports songs from an M3U/M3U8 URI and matches them against the current library by full path or filename.
     */
    public synchronized int importM3u(Context context, Uri uri, Rows rows) {
        if (context == null || uri == null || rows == null) return 0;
        List<RowSong> library = rows.getAllSongs();
        if (library.isEmpty()) return 0;

        HashMap<String, RowSong> byLowerPath = new HashMap<>();
        HashMap<String, RowSong> byLowerFilename = new HashMap<>();
        for (RowSong s : library) {
            if (s.getPath() != null) {
                byLowerPath.put(s.getPath().replace('\\', '/').toLowerCase(Locale.ROOT), s);
            }
            if (s.getFilename() != null) {
                byLowerFilename.putIfAbsent(s.getFilename().toLowerCase(Locale.ROOT), s);
            }
        }

        int added = 0;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return 0;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                    String normalized = trimmed.replace('\\', '/').toLowerCase(Locale.ROOT);
                    RowSong match = byLowerPath.get(normalized);
                    if (match == null) {
                        String name = new File(trimmed.replace('\\', '/')).getName().toLowerCase(Locale.ROOT);
                        match = byLowerFilename.get(name);
                    }
                    if (match != null) {
                        queuedSongIds.add(match.getID());
                        added++;
                    }
                }
            }
        } catch (Exception e) {
            return added;
        }
        return added;
    }
}
