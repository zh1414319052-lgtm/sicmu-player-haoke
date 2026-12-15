/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2015  Mathieu Souchaud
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

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Resources;
import android.database.Cursor;
import android.graphics.Typeface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;

import kotlinx.serialization.InternalSerializationApi;
import souch.smp.backup.RowSongEntry;

public class Rows {
    Context context;

    private final Random random;
    private final ArrayList<Integer> shuffleSavedPos;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final ContentResolver musicResolver;
    private final Parameters params;

    private Filter filter;

    // id of the song at last exiting
    private long savedID;

    private ArrayList<Row> rows;
    private ArrayList<Row> rowsUnfolded;

    // Search state (GitLab #99)
    private String searchQuery = "";
    private final ArrayList<Row> searchRows = new ArrayList<>();

    // current selected position within rowsUnfolded
    // never assign this directly, instead use setCurrPos
    private int currPos;

    private final Database database;
    private final AtomicBoolean ratingsMustBeSynchronized, ratingsSynchronizing;

    private final Resources resources;

    static final public String defaultStr = "<null>";
    private RepeatMode repeatMode;

    private volatile boolean fileToOpenFound = false;

    public Rows(Context context, ContentResolver resolver, Parameters params, Resources resources,
                Database database) {
        this.context = context;
        this.resources = resources;
        this.params = params;
        this.database = database;
        musicResolver = resolver;
        currPos = -1;

        random = new Random();
        shuffleSavedPos = new ArrayList<>();

        rowsUnfolded = new ArrayList<>();
        rows = new ArrayList<>();

        ratingsMustBeSynchronized = new AtomicBoolean(false);
        ratingsSynchronizing = new AtomicBoolean(false);

        restore();
        init();
    }

    public boolean isSearching() {
        return searchQuery != null && !searchQuery.isEmpty();
    }

    public String getSearchQuery() {
        return searchQuery;
    }

    public void setSearchQuery(String query) {
        String normalized = query == null ? "" : query.trim();
        searchQuery = normalized;
        rebuildSearchResults();
    }

    public void clearSearch() {
        searchQuery = "";
        searchRows.clear();
    }

    public int getSearchResultCount() {
        return searchRows.size();
    }

    public int getTotalSongCount() {
        int count = 0;
        for (Row row : rowsUnfolded) {
            if (row instanceof RowSong) {
                count++;
            }
        }
        return count;
    }

    private void rebuildSearchResults() {
        searchRows.clear();
        if (!isSearching()) {
            return;
        }
        String[] tokens = searchQuery.toLowerCase(Locale.ROOT).split("\\s+");
        for (Row row : rowsUnfolded) {
            if (!(row instanceof RowSong)) {
                continue;
            }
            RowSong song = (RowSong) row;
            if (matchesAllTokens(song, tokens)) {
                searchRows.add(song);
            }
        }
    }

    private boolean matchesAllTokens(RowSong song, String[] tokens) {
        String title = song.getTitle() != null ? song.getTitle().toLowerCase(Locale.ROOT) : "";
        String filename = song.getFilename() != null ? song.getFilename().toLowerCase(Locale.ROOT) : "";
        String artist = song.getArtist() != null ? song.getArtist().toLowerCase(Locale.ROOT) : "";
        String album = song.getAlbum() != null ? song.getAlbum().toLowerCase(Locale.ROOT) : "";
        String folder = song.getFolder() != null ? song.getFolder().toLowerCase(Locale.ROOT) : "";
        for (String token : tokens) {
            if (token.isEmpty()) continue;
            boolean matched = title.contains(token)
                    || filename.contains(token)
                    || artist.contains(token)
                    || album.contains(token)
                    || folder.contains(token);
            if (!matched) {
                return false;
            }
        }
        return true;
    }

    private ArrayList<Row> activeRows() {
        return isSearching() ? searchRows : rows;
    }

    // size of the currently visible list (search results or foldable tree)
    public int size() {
        return activeRows().size();
    }

    // select first song encountered from visible pos
    public void selectNearestSong(int pos) {
        Row row = get(pos);
        if (row == null || rowsUnfolded.isEmpty()) {
            return;
        }
        if (row instanceof RowSong) {
            setCurrPos(row.getGenuinePos());
            return;
        }
        int idx = row.getGenuinePos();
        while (idx >= 0 && idx < rowsUnfolded.size() && !(rowsUnfolded.get(idx) instanceof RowSong)) {
            idx++;
        }
        if (idx >= 0 && idx < rowsUnfolded.size()) {
            setCurrPos(idx);
        }
    }

    public void selectSong(@NonNull RowSong song) {
        int pos = song.getGenuinePos();
        if (pos >= 0 && pos < rowsUnfolded.size() && rowsUnfolded.get(pos) == song) {
            setCurrPos(pos);
        }
    }

    public RowSong findSongById(long songId) {
        if (songId <= 0) return null;
        for (Row row : rowsUnfolded) {
            if (row instanceof RowSong && ((RowSong) row).getID() == songId) {
                return (RowSong) row;
            }
        }
        return null;
    }

    public boolean selectSongById(long songId) {
        RowSong song = findSongById(songId);
        if (song != null) {
            selectSong(song);
            return true;
        }
        return false;
    }

    public ArrayList<RowSong> getAllSongs() {
        ArrayList<RowSong> result = new ArrayList<>();
        for (Row row : rowsUnfolded) {
            if (row instanceof RowSong) {
                result.add((RowSong) row);
            }
        }
        return result;
    }

    public ArrayList<RowSong> getSongsInGroup(@NonNull RowGroup group) {
        ArrayList<RowSong> result = new ArrayList<>();
        int start = group.getGenuinePos() + 1;
        for (int i = start; i < rowsUnfolded.size(); i++) {
            Row child = rowsUnfolded.get(i);
            if (child.getLevel() <= group.getLevel()) {
                break;
            }
            if (child instanceof RowSong) {
                result.add((RowSong) child);
            }
        }
        return result;
    }

    public RowSong findFirstSongInFolder(String folderPath) {
        String target = LibraryStateStore.normalizeFolderKey(folderPath);
        if (target.isEmpty()) return null;
        for (Row row : rowsUnfolded) {
            if (row instanceof RowSong) {
                RowSong song = (RowSong) row;
                String songDir = LibraryStateStore.normalizeFolderKey(song.getParentFolderPath());
                if (songDir.equals(target) || songDir.startsWith(target + "/")) {
                    return song;
                }
            }
        }
        return null;
    }

    // get row from the visible array
    public Row get(int pos) {
        ArrayList<Row> list = activeRows();
        if (pos >= 0 && pos < list.size()) {
            return list.get(pos);
        }
        return null;
    }

    public boolean getAndSetFileToOpenFound() {
        boolean isFileToOpenFound = fileToOpenFound;
        fileToOpenFound = false;
        return isFileToOpenFound;
    }

    public static String intentExtraFileScanComplete = "SicMuFileScanned";
    private final MediaScannerConnection.OnScanCompletedListener scanFileCompletedCallback = (path, uri) -> {
        mainHandler.post(() -> {
            int pos = -1;
            if (uri != null) {
                Log.d("Rows", "onScanCompleted file " + path + " found");
                reinit();
                pos = getGenuinePosFromPath(path);
                if (pos != -1) {
                    setCurrPos(pos);
                    Log.d("Rows", "onScanCompleted file " + path + " pos set");
                    fileToOpenFound = true;
                }
            }
            if (pos == -1) {
                Context locCtx = AppLocaleHelper.wrapContext(context);
                String wrn = locCtx.getString(R.string.open_file_failed, path != null ? path : "");
                Log.i("Rows", wrn);
                Toast.makeText(locCtx, wrn, Toast.LENGTH_LONG).show();
            }
        });
    };

    public boolean setCurrPosFromUri(Context ctx, Uri uri) {
        boolean found = false;
        String path = Path.getSongPathFromUri(ctx, uri);
        if (path != null) {
            Log.d("MusicService", "getFilePathFromUri -> " + path);
            int pos = getGenuinePosFromPath(path);
            if (pos != -1) {
                setCurrPos(pos);
                found = true;
                Path.scanMediaFolder(ctx, path, null);
            } else {
                Log.d("Rows", "Launch scan file for file " + path);
                Path.scanMediaFolder(ctx, path, null);
                Path.scanMediaFile(ctx, path, scanFileCompletedCallback);
            }
        } else {
            Context locCtx = AppLocaleHelper.wrapContext(ctx);
            String wrn = locCtx.getString(R.string.open_file_failed, uri != null ? uri.toString() : "");
            Log.i("Rows", wrn);
            mainHandler.post(() -> Toast.makeText(locCtx, wrn, Toast.LENGTH_LONG).show());
        }
        return found;
    }

    private int getGenuinePosFromPath(String path) {
        if (path == null) return -1;
        for (int i = 0; i < rowsUnfolded.size(); i++) {
            Row row = rowsUnfolded.get(i);
            if (row instanceof RowSong) {
                if (path.equals(((RowSong) row).getPath())) {
                    return row.getGenuinePos();
                }
            }
        }
        return -1;
    }

    // get the song currently selected (playing or paused) from the unfoldable array
    public RowSong getCurrSong() {
        if (currPos >= 0 && currPos < rowsUnfolded.size()) {
            Row row = rowsUnfolded.get(currPos);
            if (row instanceof RowSong) {
                return (RowSong) row;
            }
        }
        return null;
    }

    // get the currently selected row (group or song) from the visible array
    public int getCurrPos() {
        ArrayList<Row> list = activeRows();
        Row song = getCurrSong();
        if (song == null) return -1;
        for (int i = 0; i < list.size(); i++) {
            Row row = list.get(i);
            if (row == song ||
                    (!isSearching() && row instanceof RowGroup &&
                            ((RowGroup) row).isSelected() &&
                            ((RowGroup) row).isFolded())) {
                return i;
            }
        }
        return -1;
    }

    private void setCurrPos(int pos) {
        setGroupSelectedState(currPos, false);
        currPos = pos;
        setGroupSelectedState(currPos, true);
    }

    private void setGroupSelectedState(int pos, boolean selected) {
        if (pos >= 0 && pos < rowsUnfolded.size()) {
            Row parent = rowsUnfolded.get(pos).getParent();
            while (parent instanceof RowGroup) {
                RowGroup group = (RowGroup) parent;
                group.setSelected(selected);
                parent = group.getParent();
            }
        }
    }

    public void moveToRandomSong() {
        if (rowsUnfolded.isEmpty())
            return;

        if (repeatMode == RepeatMode.REPEAT_GROUP) {
            if (currPos < 0 || currPos >= rowsUnfolded.size())
                return;
            int firstSongPos = getFirstSongPosInGroup(currPos);
            int lastSongPos = getLastSongPosInGroup(currPos);
            if (lastSongPos <= firstSongPos)
                return;
            int nbSongInCurGroup = (lastSongPos - firstSongPos) + 1;

            for (Iterator<Integer> iterator = shuffleSavedPos.iterator(); iterator.hasNext(); ) {
                int pos = iterator.next();
                if (pos < firstSongPos || pos > lastSongPos)
                    iterator.remove();
            }

            shuffleSavedPos.add(currPos);
            Collections.sort(shuffleSavedPos);

            if (shuffleSavedPos.size() >= nbSongInCurGroup) {
                shuffleSavedPos.clear();
                shuffleSavedPos.add(currPos);
                Log.d("Rows", "shuffleSavedPos.clear");
            }

            int remaining = nbSongInCurGroup - shuffleSavedPos.size();
            if (remaining <= 0) {
                return;
            }
            int randNum = random.nextInt(remaining);
            int nextPos = randNum + firstSongPos;
            for (int pos : shuffleSavedPos) {
                if (pos <= nextPos)
                    nextPos++;
            }
            if (nextPos >= firstSongPos && nextPos <= lastSongPos && rowsUnfolded.get(nextPos) instanceof RowSong) {
                setCurrPos(nextPos);
            }
        } else {
            // Guard against 0 or 1 song infinite loop!
            ArrayList<Integer> candidates = new ArrayList<>();
            for (int i = 0; i < rowsUnfolded.size(); i++) {
                if (i != currPos && rowsUnfolded.get(i) instanceof RowSong) {
                    RowSong candidate = (RowSong) rowsUnfolded.get(i);
                    if (!params.getEnableRating() || params.getMinRating() <= 1 || candidate.isRatingEnough()) {
                        candidates.add(i);
                    }
                }
            }
            if (candidates.isEmpty()) {
                // Fallback without rating filter if all other tracks filtered out
                for (int i = 0; i < rowsUnfolded.size(); i++) {
                    if (i != currPos && rowsUnfolded.get(i) instanceof RowSong) {
                        candidates.add(i);
                    }
                }
            }
            if (candidates.isEmpty()) {
                return;
            }
            if (currPos >= 0) {
                shuffleSavedPos.add(currPos);
            }
            int nextPos = candidates.get(random.nextInt(candidates.size()));
            setCurrPos(nextPos);
        }
    }

    int getLastSongPosInGroup(int songPos) {
        if (songPos < 0 || songPos >= rowsUnfolded.size()) return songPos;
        Row currParent = rowsUnfolded.get(songPos).parent;
        songPos++;
        while (songPos < rowsUnfolded.size() &&
                rowsUnfolded.get(songPos) instanceof RowSong &&
                rowsUnfolded.get(songPos).parent == currParent) {
            songPos++;
        }
        return songPos - 1;
    }

    int getFirstSongPosInGroup(int songPos) {
        if (songPos < 0 || songPos >= rowsUnfolded.size()) return songPos;
        Row currParent = rowsUnfolded.get(songPos).parent;
        songPos--;
        while (songPos >= 0 &&
                rowsUnfolded.get(songPos) instanceof RowSong &&
                rowsUnfolded.get(songPos).parent == currParent) {
            songPos--;
        }
        return songPos + 1;
    }

    boolean currPosIsLastSongInGroup() {
        RowSong song = getCurrSong();
        return song != null &&
                getLastSongPosInGroup(song.getGenuinePos()) == song.getGenuinePos();
    }

    public void moveToRandomSongBack() {
        if (rowsUnfolded.isEmpty())
            return;

        boolean backOk = false;
        while (!shuffleSavedPos.isEmpty()) {
            int pos = shuffleSavedPos.remove(shuffleSavedPos.size() - 1);
            if (pos >= 0 && pos < rowsUnfolded.size() && rowsUnfolded.get(pos) instanceof RowSong) {
                backOk = true;
                setCurrPos(pos);
                break;
            }
        }
        if (!backOk)
            moveToPrevSong();
    }

    public void moveToNextSong() {
        if (rowsUnfolded.isEmpty())
            return;
        if (currPos < 0 || currPos >= rowsUnfolded.size()) {
            selectFirstSong();
            return;
        }
        if (!params.getEnableRating() || params.getMinRating() <= 1)
            moveToNextSongNoRating();
        else
            moveToNextSongRatingEnabled();
    }

    private void selectFirstSong() {
        for (int idx = 0; idx < rowsUnfolded.size(); idx++) {
            if (rowsUnfolded.get(idx) instanceof RowSong) {
                setCurrPos(idx);
                break;
            }
        }
    }

    private void moveToNextSongRatingEnabled() {
        if (rowsUnfolded.isEmpty())
            return;

        if (repeatMode == RepeatMode.REPEAT_GROUP) {
            int lastSongPos = getLastSongPosInGroup(currPos);
            int firstSongPos = getFirstSongPosInGroup(currPos);
            if (lastSongPos <= firstSongPos)
                return;

            int lastCurrPos = currPos;
            RowSong rowSong;
            do {
                if (currPos == lastSongPos)
                    currPos = firstSongPos;
                else
                    currPos++;
                if (currPos == lastCurrPos) {
                    if (currPos == lastSongPos)
                        currPos = firstSongPos;
                    else
                        currPos++;
                    break;
                }
                rowSong = (RowSong) rowsUnfolded.get(currPos);
            } while (!rowSong.isRatingEnough());
        } else {
            int lastCurrPos = currPos;
            int guard = 0;
            RowSong rowSong;
            do {
                guard++;
                if (guard > rowsUnfolded.size() + 2) {
                    currPos = lastCurrPos;
                    moveToNextSongNoRating();
                    return;
                }
                currPos++;
                if (currPos >= rowsUnfolded.size())
                    currPos = 0;
                while (currPos < rowsUnfolded.size() &&
                        !(rowsUnfolded.get(currPos) instanceof RowSong)) {
                    currPos++;
                    if (currPos >= rowsUnfolded.size())
                        currPos = 0;
                    if (currPos == lastCurrPos)
                        break;
                }
                if (currPos == lastCurrPos || !(rowsUnfolded.get(currPos) instanceof RowSong)) {
                    currPos = lastCurrPos;
                    moveToNextSongNoRating();
                    return;
                }
                rowSong = (RowSong) rowsUnfolded.get(currPos);
            } while (!rowSong.isRatingEnough());

            setGroupSelectedState(lastCurrPos, false);
            setGroupSelectedState(currPos, true);
        }
    }

    private void moveToNextSongNoRating() {
        if (rowsUnfolded.isEmpty())
            return;

        if (repeatMode == RepeatMode.REPEAT_GROUP) {
            int lastSongPos = getLastSongPosInGroup(currPos);
            if (currPos == lastSongPos)
                currPos = getFirstSongPosInGroup(currPos);
            else
                currPos++;
        } else {
            setGroupSelectedState(currPos, false);

            int start = currPos;
            int candidate = currPos + 1;
            int steps = 0;
            while (steps < rowsUnfolded.size()) {
                if (candidate >= rowsUnfolded.size())
                    candidate = 0;
                if (rowsUnfolded.get(candidate) instanceof RowSong) {
                    currPos = candidate;
                    setGroupSelectedState(currPos, true);
                    return;
                }
                candidate++;
                steps++;
            }
            currPos = start;
            setGroupSelectedState(currPos, true);
        }
    }

    public void moveToPrevSong() {
        if (rowsUnfolded.isEmpty())
            return;
        if (currPos < 0 || currPos >= rowsUnfolded.size()) {
            selectFirstSong();
            return;
        }

        if (repeatMode == RepeatMode.REPEAT_GROUP) {
            int firstSongPos = getFirstSongPosInGroup(currPos);
            if (currPos == firstSongPos)
                currPos = getLastSongPosInGroup(currPos);
            else
                currPos--;
        } else {
            setGroupSelectedState(currPos, false);

            int candidate = currPos - 1;
            int steps = 0;
            while (steps < rowsUnfolded.size()) {
                if (candidate < 0)
                    candidate = rowsUnfolded.size() - 1;
                if (rowsUnfolded.get(candidate) instanceof RowSong) {
                    currPos = candidate;
                    setGroupSelectedState(currPos, true);
                    return;
                }
                candidate--;
                steps++;
            }
            setGroupSelectedState(currPos, true);
        }
    }

    public void moveToPrevGroup() {
        if (rowsUnfolded.isEmpty() || currPos < 0 || currPos >= rowsUnfolded.size())
            return;

        setGroupSelectedState(currPos, false);

        int candidate = getFirstSongPosInGroup(currPos) - 1;
        int steps = 0;
        while (steps < rowsUnfolded.size()) {
            if (candidate < 0)
                candidate = rowsUnfolded.size() - 1;
            if (rowsUnfolded.get(candidate) instanceof RowSong) {
                currPos = getFirstSongPosInGroup(candidate);
                setGroupSelectedState(currPos, true);
                return;
            }
            candidate--;
            steps++;
        }
        setGroupSelectedState(currPos, true);
    }

    public void moveToNextGroup() {
        if (rowsUnfolded.isEmpty() || currPos < 0 || currPos >= rowsUnfolded.size())
            return;

        setGroupSelectedState(currPos, false);

        int candidate = getLastSongPosInGroup(currPos) + 1;
        int steps = 0;
        while (steps < rowsUnfolded.size()) {
            if (candidate >= rowsUnfolded.size())
                candidate = 0;
            if (rowsUnfolded.get(candidate) instanceof RowSong) {
                currPos = candidate;
                setGroupSelectedState(currPos, true);
                return;
            }
            candidate++;
            steps++;
        }
        setGroupSelectedState(currPos, true);
    }

    public void fold() {
        if (rowsUnfolded.isEmpty())
            return;

        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row instanceof RowGroup)
                fold((RowGroup) row, i);
        }
    }

    @SuppressWarnings("unchecked")
    public void unfold() {
        if (rowsUnfolded.isEmpty())
            return;

        rows = (ArrayList<Row>) rowsUnfolded.clone();
        for (Row row : rows)
            if (row instanceof RowGroup)
                ((RowGroup) row).setFolded(false);
    }

    public void invertFold(int pos) {
        if (rowsUnfolded.isEmpty() || isSearching())
            return;

        if (pos < 0 || pos >= rows.size())
            return;
        if (!(rows.get(pos) instanceof RowGroup)) {
            Log.w("Rows", "invertFold called on non-RowGroup!");
            return;
        }
        RowGroup group = (RowGroup) rows.get(pos);

        if (group.isFolded()) {
            unfold(group, pos);
        } else {
            fold(group, pos);
        }
    }

    private void fold(RowGroup group, int pos) {
        pos++;
        while (pos < rows.size() && rows.get(pos).getLevel() > group.getLevel()) {
            rows.remove(pos);
        }
        group.setFolded(true);
    }

    public boolean unfoldCurrPos() {
        if (rowsUnfolded.isEmpty() || isSearching())
            return false;

        boolean changed = false;
        int pos = getCurrPos();
        if (pos < 0 || pos >= rows.size())
            return false;

        Row row = rows.get(pos);
        if (row instanceof RowGroup) {
            RowGroup group = (RowGroup) row;
            if (group.isFolded()) {
                unfold(group, pos);
                unfoldCurrPos();
                changed = true;
            }
        }
        return changed;
    }

    private boolean hasOneSubGroup(RowGroup group, int pos) {
        if (group.getLevel() != 0)
            return true;

        int nbSubGroup = 0;
        Row row;
        for (int i = 1;
             group.getGenuinePos() + i < rowsUnfolded.size() &&
                     (row = rowsUnfolded.get(group.getGenuinePos() + i)).getLevel() > group.getLevel();
             i++) {
            if (row instanceof RowGroup) {
                nbSubGroup++;
                if (nbSubGroup > 1)
                    return false;
            }
        }
        return true;
    }

    private void unfold(RowGroup group, int pos) {
        if (filter == Filter.TREE) {
            unfoldTree(group, pos);
            return;
        }

        Row row;
        final int autoUnfoldThreshold = params.getUnfoldSubGroupThreshold();
        if (params.getUnfoldSubGroup() ||
                group.getLevel() != 0 ||
                group.nbRowSong() < autoUnfoldThreshold ||
                hasOneSubGroup(group, pos)) {
            for (int i = 1;
                 group.getGenuinePos() + i < rowsUnfolded.size() &&
                         (row = rowsUnfolded.get(group.getGenuinePos() + i)).getLevel() > group.getLevel();
                 i++) {
                if (row instanceof RowGroup)
                    ((RowGroup) row).setFolded(false);

                rows.add(pos + i, row);
            }
        } else {
            for (int i = 1, j = 1;
                 group.getGenuinePos() + i < rowsUnfolded.size() &&
                         (row = rowsUnfolded.get(group.getGenuinePos() + i)).getLevel() > group.getLevel();
                 i++) {
                if (row instanceof RowGroup) {
                    ((RowGroup) row).setFolded(true);
                    rows.add(pos + j++, row);
                }
            }
        }
        group.setFolded(false);
    }

    private void unfoldTree(RowGroup group, int pos) {
        Row row;
        int nbRowGroupUnfold = 0;
        int nbRowSongUnfold = 0;
        for (int i = 1, j = 1;
             group.getGenuinePos() + i < rowsUnfolded.size() &&
                     (row = rowsUnfolded.get(group.getGenuinePos() + i)).getLevel() > group.getLevel();
             i++) {
            if (row.getLevel() == group.getLevel() + 1) {
                if (row instanceof RowGroup) {
                    ((RowGroup) row).setFolded(true);
                    nbRowGroupUnfold++;
                } else {
                    nbRowSongUnfold++;
                }
                rows.add(pos + j++, row);
            }
        }
        group.setFolded(false);

        if (nbRowGroupUnfold == 1 && nbRowSongUnfold == 0) {
            if (group.getGenuinePos() + 1 < rowsUnfolded.size()) {
                Row nextRow = rowsUnfolded.get(group.getGenuinePos() + 1);
                if (nextRow instanceof RowGroup) {
                    RowGroup subGroupSingle = (RowGroup) nextRow;
                    if (subGroupSingle.getLevel() == group.getLevel() + 1)
                        unfoldTree(subGroupSingle, pos + 1);
                }
            }
        }
    }

    public boolean isLastRow(int pos) {
        return pos == activeRows().size() - 1;
    }

    private boolean shouldIncludePath(String path) {
        if (!params.getRootFoldersFilter()) {
            return true;
        }
        return Path.isPathInRootFolders(path, Path.rootFolders);
    }

    @SuppressWarnings("unchecked")
    public void init() {
        rowsUnfolded.clear();
        rows.clear();
        currPos = -1;
        Path.rootFolders = params.getRootFolders();

        long startTime = System.currentTimeMillis();
        Uri musicUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        Cursor musicCursor;
        String[] projection = new String[]{
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.MediaColumns.DATA,
                MediaStore.Audio.Media.TRACK,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.YEAR,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.MediaColumns.DATE_MODIFIED
        };

        // Include recordings / podcasts / audiobooks when user enables Include All Audio (GitLab #142)
        String where = params.getIncludeAllAudio()
                ? MediaStore.Audio.Media.DURATION + " > 0"
                : MediaStore.Audio.Media.IS_MUSIC + "=1";

        String sortOrder;
        switch (filter) {
            case ARTIST:
            case TREE:
            case FOLDER:
                sortOrder = MediaStore.Audio.Media.ARTIST +
                        ", " + MediaStore.Audio.Media.ALBUM +
                        ", " + MediaStore.Audio.Media.TRACK +
                        ", " + MediaStore.Audio.Media.TITLE;
                break;
            case RECENT_ADDED:
            case RECENT_PLAYED:
                sortOrder = MediaStore.MediaColumns.DATE_MODIFIED + " DESC";
                break;
            default:
                return;
        }
        try {
            musicCursor = musicResolver.query(musicUri, projection, where, null, sortOrder);
        } catch (Exception e) {
            Log.e("Rows", "Unable to query audio library: " + e.getMessage());
            rebuildSearchResults();
            return;
        }

        try {
            switch (filter) {
                case ARTIST:
                    initByArtist(musicCursor);
                    break;
                case FOLDER:
                    initByPath(musicCursor);
                    break;
                case TREE:
                    initByTree(musicCursor);
                    break;
                case RECENT_ADDED:
                    initByRecentAdded(musicCursor);
                    break;
                case RECENT_PLAYED:
                    initByRecentPlayed(musicCursor);
                    break;
                default:
                    return;
            }
        } finally {
            if (musicCursor != null) {
                musicCursor.close();
            }
        }

        if (currPos == -1) {
            selectFirstSong();
        }

        if (filter == Filter.RECENT_ADDED || filter == Filter.RECENT_PLAYED) {
            rows = (ArrayList<Row>) rowsUnfolded.clone();
        } else {
            switch (params.getDefaultFold()) {
                case 0:
                    initRowsFolded();
                    break;
                default:
                    rows = (ArrayList<Row>) rowsUnfolded.clone();
                    break;
            }
        }

        rebuildSearchResults();

        Log.d("Rows", "songItems initialized in " + (System.currentTimeMillis() - startTime) + "ms, currPos=" + currPos);

        if (params.getEnableRating())
            preloadSongRatingAsync();
    }

    private void preloadSongRatingAsync() {
        new Thread(this::preloadSongsRatings, "SicMuPreloadRatings").start();
    }

    private void preloadSongsRatings() {
        Log.d("Rows", "preloadSongsRatings start");
        Date beg = new Date();
        int nbLoaded = 0;
        ArrayList<Row> snapshot = new ArrayList<>(rowsUnfolded);
        int startPos = currPos < 0 ? 0 : Math.min(currPos, snapshot.size());
        for (int i = startPos; i < snapshot.size(); i++) {
            Row row = snapshot.get(i);
            if (row instanceof RowSong) {
                ((RowSong) row).loadRating();
                nbLoaded++;
            }
        }
        for (int i = 0; i < startPos && i < snapshot.size(); i++) {
            Row row = snapshot.get(i);
            if (row instanceof RowSong) {
                ((RowSong) row).loadRating();
                nbLoaded++;
            }
        }
        Date end = new Date();
        Log.d("Rows", "preloadSongsRatings: " + nbLoaded + " songs loaded in " +
                (end.getTime() - beg.getTime()) + "ms");
    }

    private void initRowsFolded() {
        for (Row row : rowsUnfolded) {
            if (row instanceof RowGroup && row.getLevel() == 0) {
                rows.add(row);
                ((RowGroup) row).setFolded(true);
            }
        }
    }

    private void initByArtist(Cursor musicCursor) {
        RowGroup.rowType = Filter.ARTIST;
        if (musicCursor != null && musicCursor.moveToFirst()) {
            int titleCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
            int idCol = musicCursor.getColumnIndex(MediaStore.Audio.Media._ID);
            int artistCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int albumCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
            int durationCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
            int pathCol = musicCursor.getColumnIndex(MediaStore.MediaColumns.DATA);
            int trackCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.TRACK);
            int albumIdCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID);
            int yearCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.YEAR);
            int mimeCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE);
            int dateModCol = musicCursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);

            RowGroup prevArtistGroup = null;
            RowGroup prevAlbumGroup = null;
            do {
                String path = getDefaultStrIfNull(musicCursor.getString(pathCol));
                if (!shouldIncludePath(path)) {
                    continue;
                }
                long id = musicCursor.getLong(idCol);
                String title = getDefaultStrIfNull(musicCursor.getString(titleCol));
                String artist = getDefaultStrIfNull(musicCursor.getString(artistCol));
                String album = getDefaultStrIfNull(musicCursor.getString(albumCol));
                long durationMs = musicCursor.getLong(durationCol);
                int track = musicCursor.getInt(trackCol);
                long albumId = musicCursor.getLong(albumIdCol);
                int year = musicCursor.getInt(yearCol);
                String mime = musicCursor.getString(mimeCol);
                long dateMod = readDateModifiedSec(musicCursor, dateModCol, path);

                if (prevArtistGroup == null || artist.compareToIgnoreCase(prevArtistGroup.getName()) != 0) {
                    RowGroup artistGroup = new RowGroup(rowsUnfolded.size(), 0, artist,
                            path, Typeface.BOLD, false, params);
                    rowsUnfolded.add(artistGroup);
                    prevArtistGroup = artistGroup;
                    prevAlbumGroup = null;
                }

                if (prevAlbumGroup == null || album.compareToIgnoreCase(prevAlbumGroup.getName()) != 0) {
                    RowGroup albumGroup = new RowGroup(rowsUnfolded.size(), 1, album,
                            path, Typeface.ITALIC, true, params);
                    albumGroup.setParent(prevArtistGroup);
                    rowsUnfolded.add(albumGroup);
                    prevAlbumGroup = albumGroup;
                }

                RowSong rowSong = new RowSong(database.getSongDAO(), rowsUnfolded.size(), 2, id, title, artist, album,
                        durationMs, track, path, albumId, year, mime, dateMod, params);
                rowSong.setParent(prevAlbumGroup);

                if (id == savedID)
                    currPos = rowsUnfolded.size();

                rowsUnfolded.add(rowSong);
                prevArtistGroup.incNbRowSong();
                prevArtistGroup.incTotalDuration(rowSong.getDurationMs());
                prevAlbumGroup.incNbRowSong();
                prevAlbumGroup.incTotalDuration(rowSong.getDurationMs());
            } while (musicCursor.moveToNext());
            setGroupSelectedState(currPos, true);
        }
    }

    private void initByPath(Cursor musicCursor) {
        RowGroup.rowType = Filter.FOLDER;
        if (musicCursor != null && musicCursor.moveToFirst()) {
            int titleCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
            int idCol = musicCursor.getColumnIndex(MediaStore.Audio.Media._ID);
            int artistCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int albumCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
            int durationCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
            int pathCol = musicCursor.getColumnIndex(MediaStore.MediaColumns.DATA);
            int trackCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.TRACK);
            int albumIdCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID);
            int yearCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.YEAR);
            int mimeCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE);
            int dateModCol = musicCursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);

            do {
                String path = getDefaultStrIfNull(musicCursor.getString(pathCol));
                if (!shouldIncludePath(path)) {
                    continue;
                }
                long id = musicCursor.getLong(idCol);
                String title = getDefaultStrIfNull(musicCursor.getString(titleCol));
                String artist = getDefaultStrIfNull(musicCursor.getString(artistCol));
                String album = getDefaultStrIfNull(musicCursor.getString(albumCol));
                long durationMs = musicCursor.getLong(durationCol);
                int track = musicCursor.getInt(trackCol);
                long albumId = musicCursor.getLong(albumIdCol);
                int year = musicCursor.getInt(yearCol);
                String mime = musicCursor.getString(mimeCol);
                long dateMod = readDateModifiedSec(musicCursor, dateModCol, path);

                RowSong rowSong = new RowSong(database.getSongDAO(), -1, 2, id, title, artist, album,
                        durationMs, track, path, albumId, year, mime, dateMod, params);
                rowsUnfolded.add(rowSong);
            } while (musicCursor.moveToNext());
        }

        Set<String> pinnedFolders = LibraryStateStore.getPinnedFolders(context);
        Collections.sort(rowsUnfolded, new PathRowComparator(
                params.getShowFilename(), params.getSongSortOrder(), pinnedFolders));

        RowGroup prevFolderGroup = null;
        RowGroup prevArtistGroup = null;

        for (int idx = 0; idx < rowsUnfolded.size(); idx++) {
            RowSong rowSong = (RowSong) rowsUnfolded.get(idx);

            String curFolder = rowSong.getFolder();
            if (prevFolderGroup == null || curFolder.compareToIgnoreCase(prevFolderGroup.getName()) != 0) {
                RowGroup folderGroup = new RowGroup(idx, 0, curFolder,
                        rowSong.getPath(), Typeface.BOLD, false, params);
                if (pinnedFolders.contains(LibraryStateStore.normalizeFolderKey(folderGroup.getPath()))) {
                    folderGroup.setPinned(true);
                }
                rowsUnfolded.add(idx, folderGroup);
                idx++;
                prevFolderGroup = folderGroup;
                prevArtistGroup = null;
            }

            String curArtist = rowSong.getArtist();
            if (prevArtistGroup == null || curArtist.compareToIgnoreCase(prevArtistGroup.getName()) != 0) {
                RowGroup artistGroup = new RowGroup(idx, 1, curArtist,
                        rowSong.getPath(), Typeface.BOLD, true, params);
                artistGroup.setParent(prevFolderGroup);
                rowsUnfolded.add(idx, artistGroup);
                idx++;
                prevArtistGroup = artistGroup;
            }

            if (rowSong.getID() == savedID)
                currPos = idx;

            rowSong.setGenuinePos(idx);
            rowSong.setParent(prevArtistGroup);

            prevFolderGroup.incNbRowSong();
            prevFolderGroup.incTotalDuration(rowSong.getDurationMs());
            prevArtistGroup.incNbRowSong();
            prevArtistGroup.incTotalDuration(rowSong.getDurationMs());
        }
        setGroupSelectedState(currPos, true);
    }

    private void initByTree(Cursor musicCursor) {
        RowGroup.rowType = Filter.TREE;
        if (musicCursor != null && musicCursor.moveToFirst()) {
            int titleCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
            int idCol = musicCursor.getColumnIndex(MediaStore.Audio.Media._ID);
            int artistCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int albumCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
            int durationCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
            int pathCol = musicCursor.getColumnIndex(MediaStore.MediaColumns.DATA);
            int trackCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.TRACK);
            int albumIdCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID);
            int yearCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.YEAR);
            int mimeCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE);
            int dateModCol = musicCursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);

            do {
                String path = getDefaultStrIfNull(musicCursor.getString(pathCol));
                if (!shouldIncludePath(path)) {
                    continue;
                }
                long id = musicCursor.getLong(idCol);
                String title = getDefaultStrIfNull(musicCursor.getString(titleCol));
                String artist = getDefaultStrIfNull(musicCursor.getString(artistCol));
                String album = getDefaultStrIfNull(musicCursor.getString(albumCol));
                long durationMs = musicCursor.getLong(durationCol);
                int track = getTrackNumber(musicCursor.getString(trackCol), path);
                long albumId = musicCursor.getLong(albumIdCol);
                int year = musicCursor.getInt(yearCol);
                String mime = musicCursor.getString(mimeCol);
                long dateMod = readDateModifiedSec(musicCursor, dateModCol, path);

                RowSong rowSong = new RowSong(database.getSongDAO(), -1, 2, id, title, artist, album, durationMs,
                        track, path, albumId, year, mime, dateMod, params);
                rowsUnfolded.add(rowSong);
            } while (musicCursor.moveToNext());
        }

        Set<String> pinnedFolders = LibraryStateStore.getPinnedFolders(context);
        TreeRowComparator treeRowComparator = new TreeRowComparator(
                params.getShowFilename(), params.getSongSortOrder(), pinnedFolders);
        Collections.sort(rowsUnfolded, treeRowComparator);

        ArrayList<RowGroup> prevGroups = new ArrayList<>();
        for (int idx = 0; idx < rowsUnfolded.size(); idx++) {
            RowSong rowSong = (RowSong) rowsUnfolded.get(idx);
            ArrayList<String> folders = Path.tokenizeFolder(rowSong.getFolder());

            int commonLevel = 0;
            while (commonLevel < prevGroups.size() &&
                    commonLevel < folders.size() &&
                    prevGroups.get(commonLevel).getName().equalsIgnoreCase(folders.get(commonLevel)))
                commonLevel++;

            RowGroup commonGroup = commonLevel == 0 ? null : prevGroups.get(commonLevel - 1);

            RowGroup parentGroup = commonGroup;
            for (int level = commonLevel; level < folders.size(); level++) {
                int nbFolderBelow = folders.size() - level;
                String groupPath = rowSong.getPath();
                while (nbFolderBelow-- > 0) {
                    groupPath = new File(groupPath).getParent();
                    if (groupPath == null)
                        groupPath = "";
                }

                RowGroup aGroup = new RowGroup(idx, level, folders.get(level),
                        groupPath, Typeface.BOLD, false, params);
                if (pinnedFolders.contains(LibraryStateStore.normalizeFolderKey(aGroup.getPath()))) {
                    aGroup.setPinned(true);
                }
                aGroup.setParent(parentGroup);
                parentGroup = aGroup;
                rowsUnfolded.add(idx, aGroup);
                idx++;
            }

            prevGroups.clear();
            RowGroup groupIdx = parentGroup;
            while (groupIdx != null) {
                groupIdx.incNbRowSong();
                groupIdx.incTotalDuration(rowSong.getDurationMs());

                prevGroups.add(0, groupIdx);
                groupIdx = (RowGroup) groupIdx.getParent();
            }

            rowSong.setLevel(folders.size());
            rowSong.setGenuinePos(idx);
            rowSong.setParent(parentGroup);
            if (rowSong.getID() == savedID)
                currPos = idx;
        }

        setGroupSelectedState(currPos, true);
    }

    private void initByRecentAdded(Cursor musicCursor) {
        RowGroup.rowType = Filter.RECENT_ADDED;
        ArrayList<RowSong> collected = readAllSongsFromCursor(musicCursor);
        Collections.sort(collected, new Comparator<RowSong>() {
            @Override
            public int compare(RowSong a, RowSong b) {
                return Long.compare(b.getDateModifiedSec(), a.getDateModifiedSec());
            }
        });
        int limit = Math.min(100, collected.size());
        for (int i = 0; i < limit; i++) {
            RowSong s = collected.get(i);
            s.setLevel(0);
            s.setGenuinePos(i);
            if (s.getID() == savedID) {
                currPos = i;
            }
            rowsUnfolded.add(s);
        }
    }

    private void initByRecentPlayed(Cursor musicCursor) {
        RowGroup.rowType = Filter.RECENT_PLAYED;
        ArrayList<RowSong> collected = readAllSongsFromCursor(musicCursor);
        HashMap<Long, RowSong> byId = new HashMap<>();
        for (RowSong s : collected) {
            byId.put(s.getID(), s);
        }
        List<Long> history = LibraryStateStore.getRecentPlayedIds(context);
        int idx = 0;
        for (Long id : history) {
            RowSong s = byId.get(id);
            if (s != null) {
                s.setLevel(0);
                s.setGenuinePos(idx);
                if (s.getID() == savedID) {
                    currPos = idx;
                }
                rowsUnfolded.add(s);
                idx++;
            }
        }
    }

    private ArrayList<RowSong> readAllSongsFromCursor(Cursor musicCursor) {
        ArrayList<RowSong> list = new ArrayList<>();
        if (musicCursor == null || !musicCursor.moveToFirst()) {
            return list;
        }
        int titleCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
        int idCol = musicCursor.getColumnIndex(MediaStore.Audio.Media._ID);
        int artistCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
        int albumCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
        int durationCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
        int pathCol = musicCursor.getColumnIndex(MediaStore.MediaColumns.DATA);
        int trackCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.TRACK);
        int albumIdCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID);
        int yearCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.YEAR);
        int mimeCol = musicCursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE);
        int dateModCol = musicCursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);

        do {
            String path = getDefaultStrIfNull(musicCursor.getString(pathCol));
            if (!shouldIncludePath(path)) {
                continue;
            }
            long id = musicCursor.getLong(idCol);
            String title = getDefaultStrIfNull(musicCursor.getString(titleCol));
            String artist = getDefaultStrIfNull(musicCursor.getString(artistCol));
            String album = getDefaultStrIfNull(musicCursor.getString(albumCol));
            long durationMs = musicCursor.getLong(durationCol);
            int track = getTrackNumber(musicCursor.getString(trackCol), path);
            long albumId = musicCursor.getLong(albumIdCol);
            int year = musicCursor.getInt(yearCol);
            String mime = musicCursor.getString(mimeCol);
            long dateMod = readDateModifiedSec(musicCursor, dateModCol, path);

            list.add(new RowSong(database.getSongDAO(), -1, 0, id, title, artist, album,
                    durationMs, track, path, albumId, year, mime, dateMod, params));
        } while (musicCursor.moveToNext());
        return list;
    }

    private long readDateModifiedSec(Cursor cursor, int dateModCol, String path) {
        long val = dateModCol >= 0 ? cursor.getLong(dateModCol) : 0L;
        if (val <= 0 && path != null && !defaultStr.equals(path)) {
            long lastMod = new File(path).lastModified();
            if (lastMod > 0) val = lastMod / 1000L;
        }
        return val;
    }

    private String getDefaultStrIfNull(String str) { return str != null ? str : defaultStr; }

    private int getTrackNumber(String strTrack, String path) {
        if (strTrack == null) return 0;
        try {
            return Integer.parseInt(strTrack);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void restore() {
        savedID = params.getSongID();
        filter = params.getFilter();
        repeatMode = params.getRepeatMode();
        Path.rootFolders = params.getRootFolders();
    }

    public void save() {
        updateSavedId();
        params.setSongID(savedID);
        params.setFilter(filter);
        params.setRepeatMode(repeatMode);
    }

    public Filter getFilter() { return filter; }

    public void setFilter(Filter filter) {
        if (this.filter != filter) {
            this.filter = filter;
            reinit();
            params.setFilter(filter);
        }
    }

    public SongSortOrder getSongSortOrder() {
        return params.getSongSortOrder();
    }

    public void setSongSortOrder(SongSortOrder order) {
        if (order == null) return;
        if (params.getSongSortOrder() != order) {
            params.setSongSortOrder(order);
            reinit();
        }
    }

    public boolean renameSongFile(@NonNull RowSong song, String newName) {
        boolean ok = song.renameFile(context, newName);
        if (ok) {
            reinit();
        }
        return ok;
    }

    public void reinit() {
        updateSavedId();
        init();
    }

    public RepeatMode getRepeatMode() { return repeatMode; }

    public void setRepeatMode(RepeatMode repeatMode) {
        this.repeatMode = repeatMode;
        params.setRepeatMode(repeatMode);
    }

    public boolean setRootFolders(String rootFolders) {
        boolean reinited = false;
        String safe = rootFolders != null ? rootFolders : "";
        if (!Path.rootFolders.equals(safe)) {
            Path.rootFolders = safe;
            if (filter == Filter.FOLDER || filter == Filter.TREE || params.getRootFoldersFilter()) {
                updateSavedId();
                init();
                reinited = true;
            }
        }
        return reinited;
    }

    private void updateSavedId() {
        RowSong rowSong = getCurrSong();
        if (rowSong != null)
            savedID = rowSong.getID();
    }

    public interface RatingCallbackInterface {
        void ratingCallback(boolean someRatingChanged);
    }

    public synchronized void loadRatingsAsync(RatingCallbackInterface ratingCallbackInterface) {
        final ArrayList<Row> snapshot = new ArrayList<>(activeRows());
        new Thread(() -> {
            boolean someRatingChanged = false;
            for (Row row : snapshot) {
                if (row instanceof RowSong) {
                    RowSong rowSong = (RowSong) row;
                    if (rowSong.getRating() == RowSong.RATING_NOT_INITIALIZED &&
                            rowSong.loadRating() > 0)
                        someRatingChanged = true;
                }
            }
            ratingCallbackInterface.ratingCallback(someRatingChanged);
        }, "SicMuVisibleRatings").start();
    }

    public interface RateGroupCallbackInterface {
        void ratingCallback(int nbSongsChanged, String errorMsg);
    }

    public void rateSongs(int pos, int rating, boolean overwriteRating,
                          RateGroupCallbackInterface callback) {
        Log.d("Rows", "rateGroup " + pos + " to " + rating + " overwrite=" + overwriteRating);

        if (ratingsSynchronizing.getAndSet(true)) {
            Context locCtx = AppLocaleHelper.wrapContext(context);
            callback.ratingCallback(0, locCtx.getString(R.string.action_set_rating_song_failed));
        } else {
            final Row targetRow = get(pos);
            new Thread(() -> {
                int nbChanged = 0;
                try {
                    if (targetRow instanceof RowSong) {
                        if (rateSong((RowSong) targetRow, rating, overwriteRating))
                            nbChanged++;
                    } else if (targetRow instanceof RowGroup) {
                        RowGroup groupToRate = (RowGroup) targetRow;
                        int i = 1;
                        while (groupToRate.getGenuinePos() + i < rowsUnfolded.size()) {
                            Row child = rowsUnfolded.get(groupToRate.getGenuinePos() + i);
                            if (child.getLevel() <= groupToRate.getLevel()) {
                                break;
                            }
                            if (child instanceof RowSong) {
                                if (rateSong((RowSong) child, rating, overwriteRating))
                                    nbChanged++;
                            }
                            i++;
                        }
                    }
                } finally {
                    ratingsSynchronizing.set(false);
                }
                callback.ratingCallback(nbChanged, "");
            }, "SicMuRateSongs").start();
        }
    }

    private boolean rateSong(RowSong rowSong, int rating, boolean overwriteRating) {
        boolean changed = false;
        if (rowSong.getRating() == rating) {
            Log.d("Rows", "song " + rowSong.getTitle() + " rating already set to " + rating);
        } else if (overwriteRating || rowSong.getRating() <= 0) {
            RowSong currSong = getCurrSong();
            if (currSong == null || (rowSong.getGenuinePos() != currSong.getGenuinePos())) {
                rowSong.setRating(rating, context);
            } else {
                rowSong.scheduleSetRating(rating, false);
                ratingsMustBeSynchronized.set(true);
            }
            changed = true;
        }
        return changed;
    }

    public void rateCurrSong(int rating) {
        RowSong rowSong = getCurrSong();
        if (rowSong != null) {
            rowSong.scheduleSetRating(rating, true);
            ratingsMustBeSynchronized.set(true);
        }
    }

    public void synchronizeFailedRatings() {
        if (ratingsMustBeSynchronized.getAndSet(false)) {
            database.trySyncronizeRatingsAsync((succeed, msg) -> {
                if (!succeed)
                    ratingsMustBeSynchronized.set(true);
                Log.d("Rows", msg);
            });
        }
    }

    public boolean deleteSongFile(@NonNull RowSong song) {
        boolean succeed = song.deleteFile(context);
        if (succeed && song != getCurrSong()) {
            reinit();
        }
        return succeed;
    }

    public ArrayList<RowSong> getRowsSongToBackup() {
        ArrayList<RowSong> rowsSongToBackup = new ArrayList<>();
        for (Row row : rowsUnfolded) {
            if (row instanceof RowSong) {
                rowsSongToBackup.add((RowSong) row);
            }
        }
        return rowsSongToBackup;
    }

    @OptIn(markerClass = InternalSerializationApi.class)
    public int applyBackupedRatings(List<RowSongEntry> rowSongEntries) {
        if (rowSongEntries == null || rowSongEntries.isEmpty())
            return 0;

        HashMap<String, RowSongEntry> rowSongEntriesMap = new HashMap<>();
        for (RowSongEntry entry : rowSongEntries) {
            if (entry.getRating() > 0)
                rowSongEntriesMap.put(entry.getId(), entry);
        }

        int numApplied = 0;
        for (Row row : rowsUnfolded) {
            if (row instanceof RowSong) {
                RowSong rowSong = (RowSong) row;
                RowSongEntry entry = rowSongEntriesMap.get(rowSong.getBackupId());
                if (entry != null && rowSong.getRating() <= 0) {
                    rowSong.setRating(entry.getRating(), context);
                    numApplied++;
                }
            }
        }
        return numApplied;
    }
}
