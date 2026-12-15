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

import java.util.Collections;
import java.util.Comparator;
import java.util.Set;

public class PathRowComparator implements Comparator<Row> {
    private final boolean showFilename;
    private final SongSortOrder sortOrder;
    private final Set<String> pinnedFolders;
    AlphaNumComparator alphaNumComparator;

    public PathRowComparator(boolean showFilename) {
        this(showFilename, SongSortOrder.DEFAULT, Collections.emptySet());
    }

    public PathRowComparator(boolean showFilename, SongSortOrder sortOrder, Set<String> pinnedFolders) {
        this.showFilename = showFilename;
        this.sortOrder = sortOrder != null ? sortOrder : SongSortOrder.DEFAULT;
        this.pinnedFolders = pinnedFolders != null ? pinnedFolders : Collections.emptySet();
        alphaNumComparator = new AlphaNumComparator();
    }

    public int compare(Row first, Row second) {
        RowSong a = (RowSong) first;
        RowSong b = (RowSong) second;

        if (!pinnedFolders.isEmpty()) {
            boolean aPinned = LibraryStateStore.isPathUnderAnyPinnedFolder(a.getParentFolderPath(), pinnedFolders);
            boolean bPinned = LibraryStateStore.isPathUnderAnyPinnedFolder(b.getParentFolderPath(), pinnedFolders);
            if (aPinned != bPinned) {
                return aPinned ? -1 : 1;
            }
        }

        int cmp = a.getFolder().compareToIgnoreCase(b.getFolder());
        if (cmp == 0) {
            if (sortOrder == SongSortOrder.NEWEST_FIRST) {
                cmp = Long.compare(b.getDateModifiedSec(), a.getDateModifiedSec());
                return cmp != 0 ? cmp : alphaNumComparator.compare(a.getFilename(), b.getFilename());
            } else if (sortOrder == SongSortOrder.DURATION_DESC) {
                cmp = Long.compare(b.getDurationMs(), a.getDurationMs());
                return cmp != 0 ? cmp : alphaNumComparator.compare(a.getFilename(), b.getFilename());
            } else if (sortOrder == SongSortOrder.FILENAME) {
                return alphaNumComparator.compare(a.getFilename(), b.getFilename());
            }

            cmp = a.getArtist().compareToIgnoreCase(b.getArtist());
            if (cmp == 0) {
                if (!showFilename || sortOrder == SongSortOrder.TRACK) {
                    cmp = a.getAlbum().compareToIgnoreCase(b.getAlbum());
                    if (cmp == 0) {
                        cmp = a.getTrack() - b.getTrack();
                    }
                    if (cmp == 0) {
                        cmp = a.getTitle().compareToIgnoreCase(b.getTitle());
                    }
                } else {
                    cmp = alphaNumComparator.compare(a.getFilename(), b.getFilename());
                }
            }
        }
        return cmp;
    }
}
