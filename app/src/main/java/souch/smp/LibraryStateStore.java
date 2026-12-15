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
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lightweight SharedPreferences persistence for:
 *  1. Pinned / favorite folders
 *  2. Per-folder playback progress checkpoints (audiobooks / podcasts / multi-folder listening)
 *  3. Recent played song history
 */
public final class LibraryStateStore {
    private static final String KEY_PINNED_FOLDERS = "HAOKE_PINNED_FOLDERS_JSON";
    private static final String KEY_FOLDER_PROGRESS = "HAOKE_FOLDER_PROGRESS_JSON";
    private static final String KEY_RECENT_PLAYED = "HAOKE_RECENT_PLAYED_JSON";

    private static final int MAX_FOLDER_PROGRESS_ENTRIES = 200;
    private static final int MAX_RECENT_PLAYED = 100;

    public static final class FolderCheckpoint {
        public final long songId;
        public final int positionMs;
        public final long updatedAtMs;

        public FolderCheckpoint(long songId, int positionMs, long updatedAtMs) {
            this.songId = songId;
            this.positionMs = positionMs;
            this.updatedAtMs = updatedAtMs;
        }
    }

    private LibraryStateStore() {}

    @SuppressWarnings("deprecation")
    private static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }

    public static String normalizeFolderKey(String folderPath) {
        if (folderPath == null) return "";
        String norm = folderPath.trim().replace('\\', '/');
        while (norm.length() > 1 && norm.endsWith("/")) {
            norm = norm.substring(0, norm.length() - 1);
        }
        return norm.toLowerCase(Locale.ROOT);
    }

    // === 1. Pinned Folders ===

    public static Set<String> getPinnedFolders(Context context) {
        HashSet<String> set = new HashSet<>();
        if (context == null) return set;
        String raw = prefs(context).getString(KEY_PINNED_FOLDERS, null);
        if (raw == null || raw.isEmpty()) return set;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String v = arr.optString(i, "");
                if (!v.isEmpty()) set.add(v);
            }
        } catch (Exception ignored) {
        }
        return set;
    }

    public static boolean isFolderPinned(Context context, String folderPath) {
        String key = normalizeFolderKey(folderPath);
        return !key.isEmpty() && getPinnedFolders(context).contains(key);
    }

    public static boolean togglePinFolder(Context context, String folderPath) {
        String key = normalizeFolderKey(folderPath);
        if (key.isEmpty() || context == null) return false;
        Set<String> pinned = getPinnedFolders(context);
        boolean nowPinned;
        if (pinned.contains(key)) {
            pinned.remove(key);
            nowPinned = false;
        } else {
            pinned.add(key);
            nowPinned = true;
        }
        JSONArray arr = new JSONArray();
        for (String item : pinned) arr.put(item);
        prefs(context).edit().putString(KEY_PINNED_FOLDERS, arr.toString()).apply();
        return nowPinned;
    }

    public static boolean isPathUnderAnyPinnedFolder(String fileOrFolderPath, Set<String> pinnedKeys) {
        if (fileOrFolderPath == null || pinnedKeys == null || pinnedKeys.isEmpty()) return false;
        String norm = normalizeFolderKey(fileOrFolderPath);
        for (String pin : pinnedKeys) {
            if (norm.equals(pin) || norm.startsWith(pin + "/")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if {@code dirPath} itself is pinned OR contains a pinned subfolder.
     * Used for level-by-level folder-tree sorting so pinned branches float cleanly to the top
     * without ever splitting a parent directory node.
     */
    public static boolean hasPinnedAtOrBelow(String dirPath, Set<String> pinnedKeys) {
        if (dirPath == null || pinnedKeys == null || pinnedKeys.isEmpty()) return false;
        String norm = normalizeFolderKey(dirPath);
        if (norm.isEmpty()) return false;
        String prefix = norm + "/";
        for (String pin : pinnedKeys) {
            if (pin.equals(norm) || pin.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    // === 2. Per-Folder Playback Progress ===

    public static void saveFolderCheckpoint(Context context, String folderPath, long songId, int positionMs) {
        String key = normalizeFolderKey(folderPath);
        if (context == null || key.isEmpty() || songId <= 0 || positionMs < 0) return;
        try {
            String raw = prefs(context).getString(KEY_FOLDER_PROGRESS, "{}");
            JSONObject root = new JSONObject(raw != null ? raw : "{}");
            JSONObject entry = new JSONObject();
            entry.put("songId", songId);
            entry.put("pos", positionMs);
            entry.put("ts", System.currentTimeMillis());
            root.put(key, entry);

            if (root.length() > MAX_FOLDER_PROGRESS_ENTRIES) {
                pruneOldestCheckpoints(root, MAX_FOLDER_PROGRESS_ENTRIES);
            }
            prefs(context).edit().putString(KEY_FOLDER_PROGRESS, root.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static FolderCheckpoint getFolderCheckpoint(Context context, String folderPath) {
        String key = normalizeFolderKey(folderPath);
        if (context == null || key.isEmpty()) return null;
        try {
            String raw = prefs(context).getString(KEY_FOLDER_PROGRESS, null);
            if (raw == null || raw.isEmpty()) return null;
            JSONObject root = new JSONObject(raw);
            JSONObject entry = root.optJSONObject(key);
            if (entry == null) return null;
            long songId = entry.optLong("songId", -1L);
            int pos = entry.optInt("pos", 0);
            long ts = entry.optLong("ts", 0L);
            return songId > 0 ? new FolderCheckpoint(songId, pos, ts) : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void pruneOldestCheckpoints(JSONObject root, int maxEntries) {
        ArrayList<String> keys = new ArrayList<>();
        Iterator<String> it = root.keys();
        while (it.hasNext()) keys.add(it.next());
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                JSONObject oa = root.optJSONObject(a);
                JSONObject ob = root.optJSONObject(b);
                long ta = oa != null ? oa.optLong("ts", 0L) : 0L;
                long tb = ob != null ? ob.optLong("ts", 0L) : 0L;
                return Long.compare(tb, ta);
            }
        });
        for (int i = maxEntries; i < keys.size(); i++) {
            root.remove(keys.get(i));
        }
    }

    // === 3. Recent Played History ===

    public static void recordPlayedSong(Context context, long songId) {
        if (context == null || songId <= 0) return;
        List<Long> history = getRecentPlayedIds(context);
        history.remove(songId);
        history.add(0, songId);
        while (history.size() > MAX_RECENT_PLAYED) {
            history.remove(history.size() - 1);
        }
        JSONArray arr = new JSONArray();
        for (Long id : history) arr.put(id);
        prefs(context).edit().putString(KEY_RECENT_PLAYED, arr.toString()).apply();
    }

    public static List<Long> getRecentPlayedIds(Context context) {
        ArrayList<Long> list = new ArrayList<>();
        if (context == null) return list;
        String raw = prefs(context).getString(KEY_RECENT_PLAYED, null);
        if (raw == null || raw.isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                long id = arr.optLong(i, -1L);
                if (id > 0) list.add(id);
            }
        } catch (Exception ignored) {
        }
        return list;
    }
}
