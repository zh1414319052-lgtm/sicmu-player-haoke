/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2022  Mathieu Souchaud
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

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Set;

public class TreeRowComparator implements Comparator<Row> {
    private final boolean showFilename;
    private final SongSortOrder sortOrder;
    private final Set<String> pinnedFolders;
    AlphaNumComparator alphaNumComparator;

    public TreeRowComparator(boolean showFilename) {
        this(showFilename, SongSortOrder.DEFAULT, Collections.emptySet());
    }

    public TreeRowComparator(boolean showFilename, SongSortOrder sortOrder, Set<String> pinnedFolders) {
        this.showFilename = showFilename;
        this.sortOrder = sortOrder != null ? sortOrder : SongSortOrder.DEFAULT;
        this.pinnedFolders = pinnedFolders != null ? pinnedFolders : Collections.emptySet();
        alphaNumComparator = new AlphaNumComparator();
    }

    public int compare(Row first, Row second) {
        RowSong a = (RowSong) first;
        RowSong b = (RowSong) second;

        int cmp;
        if (pinnedFolders.isEmpty()) {
            cmp = Path.compareToIgnoreCaseShorterFolderLast(a.getFolder(), b.getFolder());
        } else {
            cmp = compareFoldersWithPinned(a, b);
        }
        if (cmp == 0) {
            cmp = compareWithinFolder(a, b);
        }
        return cmp;
    }

    private int compareFoldersWithPinned(RowSong a, RowSong b) {
        ArrayList<String> fa = Path.tokenizeFolder(a.getFolder());
        ArrayList<String> fb = Path.tokenizeFolder(b.getFolder());
        int minLen = Math.min(fa.size(), fb.size());
        for (int i = 0; i < minLen; i++) {
            String sa = fa.get(i);
            String sb = fb.get(i);
            if (!sa.equalsIgnoreCase(sb)) {
                String dirA = ancestorDir(a.getParentFolderPath(), fa.size() - 1 - i);
                String dirB = ancestorDir(b.getParentFolderPath(), fb.size() - 1 - i);
                boolean pinA = LibraryStateStore.hasPinnedAtOrBelow(dirA, pinnedFolders);
                boolean pinB = LibraryStateStore.hasPinnedAtOrBelow(dirB, pinnedFolders);
                if (pinA != pinB) {
                    return pinA ? -1 : 1;
                }
                return sa.compareToIgnoreCase(sb);
            }
        }
        // Keep subfolders before loose tracks in parent folder (shorter folder last)
        return fb.size() - fa.size();
    }

    private static String ancestorDir(String dirPath, int levelsUp) {
        if (dirPath == null || dirPath.isEmpty()) return "";
        String cur = dirPath;
        for (int i = 0; i < levelsUp; i++) {
            String parent = new File(cur).getParent();
            if (parent == null) return "";
            cur = parent;
        }
        return cur;
    }

    private int compareWithinFolder(RowSong a, RowSong b) {
        switch (sortOrder) {
            case NEWEST_FIRST: {
                int c = Long.compare(b.getDateModifiedSec(), a.getDateModifiedSec());
                return c != 0 ? c : alphaNumComparator.compare(a.getFilename(), b.getFilename());
            }
            case FILENAME:
                return alphaNumComparator.compare(a.getFilename(), b.getFilename());
            case TRACK: {
                int c = a.getAlbum().compareToIgnoreCase(b.getAlbum());
                if (c == 0) c = a.getTrack() - b.getTrack();
                if (c == 0) c = a.getTitle().compareToIgnoreCase(b.getTitle());
                return c;
            }
            case DURATION_DESC: {
                int c = Long.compare(b.getDurationMs(), a.getDurationMs());
                return c != 0 ? c : alphaNumComparator.compare(a.getFilename(), b.getFilename());
            }
            case DEFAULT:
            default: {
                if (!showFilename) {
                    int c = a.getAlbum().compareToIgnoreCase(b.getAlbum());
                    if (c == 0) c = a.getTrack() - b.getTrack();
                    if (c == 0) c = a.getTitle().compareToIgnoreCase(b.getTitle());
                    return c;
                } else {
                    return alphaNumComparator.compare(a.getFilename(), b.getFilename());
                }
            }
        }
    }
}
