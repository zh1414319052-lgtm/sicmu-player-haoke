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

import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.Resources;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.support.v4.media.MediaMetadataCompat;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.Log;
import android.util.Size;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;

import java.io.File;
import java.io.FilenameFilter;
import java.util.Arrays;

public class RowSong extends Row {
    private long id;
    private long albumId;
    private String title;
    private String artist;
    private String album;
    private long durationMs;
    private int track;
    private int year;
    private String mime;
    public static final int RATING_NOT_INITIALIZED = -2;
    public static final int RATING_UNKNOWN = -1;
    private int rating;
    private String path;
    private String filename;
    private String folder;
    private long dateModifiedSec;

    private SongDAO songDAO;
    private Parameters params;

    protected static int textSize = 15;

    // Theme colors configured by Main
    public static int normalSongTextColor;
    public static int playingSongTextColor;
    public static int normalSongDurationTextColor;
    public static int backgroundSongColor;
    public static int backgroundPlayingSongColor;

    public RowSong(SongDAO songDAO, int pos, int level, long songID, String songTitle, String songArtist, String songAlbum,
                   long durationMs, int songTrack, String songPath, long albumId, int year, String mime, Parameters params) {
        this(songDAO, pos, level, songID, songTitle, songArtist, songAlbum, durationMs, songTrack, songPath,
                albumId, year, mime, 0L, params);
    }

    public RowSong(SongDAO songDAO, int pos, int level, long songID, String songTitle, String songArtist, String songAlbum,
                   long durationMs, int songTrack, String songPath, long albumId, int year, String mime,
                   long dateModifiedSec, Parameters params) {
        super(pos, level, Typeface.NORMAL);
        this.songDAO = songDAO;
        id = songID;
        title = songTitle;
        artist = songArtist;
        album = songAlbum;
        this.durationMs = durationMs;
        track = songTrack;
        path = songPath;
        filename = songPath != null ? new File(songPath).getName() : "";
        rating = RATING_NOT_INITIALIZED;
        this.albumId = albumId;
        this.year = year;
        this.mime = mime;
        this.dateModifiedSec = dateModifiedSec;
        folder = songPath != null ? Path.getFolder(songPath) : ".";
        this.params = params;
    }

    public long getID() { return id; }
    public String getTitle() { return title; }
    public int getYear() { return year; }
    public String getMime() { return mime; }
    public String getArtist() { return artist; }
    public String getAlbum() { return album; }
    public long getDurationMs() { return durationMs; }
    public int getTrack() { return track; }
    public String getPath() { return path; }
    public String getFolder() { return folder; }
    public String getParentFolderPath() {
        if (path == null || path.isEmpty()) return "";
        String parent = new File(path).getParent();
        return parent != null ? parent : "";
    }
    public long getDateModifiedSec() { return dateModifiedSec; }
    public long getAlbumId() { return albumId; }
    public String getFilename() { return filename; }

    public String getBackupId() { return title + "_" + artist + "_" + album + "_" + durationMs; }

    public void setView(RowViewHolder holder, Main main, int position) {
        super.setView(holder, main, position);

        MusicService srv = main != null ? main.getMusicSrv() : null;
        Rows rows = srv != null ? srv.getRows() : null;
        boolean isSearching = rows != null && rows.isSearching();
        boolean isFlatHistory = rows != null && (rows.getFilter() == Filter.RECENT_ADDED || rows.getFilter() == Filter.RECENT_PLAYED);
        boolean showSubtitleMode = isSearching || isFlatHistory;
        boolean isCurrent = rows != null && this == rows.getCurrSong();

        Resources res = holder.layout.getResources();
        if (showSubtitleMode) {
            int padH = convertDpToPixels(12, res);
            int padV = convertDpToPixels(4, res);
            holder.layout.setPadding(padH, padV, padH, padV);
            if (holder.branchLayout != null) {
                holder.branchLayout.setBranchSpec(0, false, treeLineColor);
            }
        }

        ViewGroup.LayoutParams lp = holder.layout.getLayoutParams();
        if (lp != null) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        }
        int minHeightDp = Math.max(42, (int) (textSize * 2.4f));
        if (rows != null && rows.isLastRow(position)) {
            minHeightDp += 16;
        }
        holder.layout.setMinimumHeight(convertDpToPixels(minHeightDp, res));

        setText(holder.text, isCurrent);
        if (holder.subtitle != null) {
            if (showSubtitleMode) {
                StringBuilder sub = new StringBuilder();
                if (artist != null && !artist.isEmpty() && !Rows.defaultStr.equals(artist) && !"<unknown>".equalsIgnoreCase(artist)) {
                    sub.append(artist);
                }
                if (folder != null && !folder.isEmpty() && !".".equals(folder)) {
                    if (sub.length() > 0) sub.append(" · ");
                    sub.append(folder);
                }
                if (sub.length() > 0) {
                    holder.subtitle.setText(sub.toString());
                    holder.subtitle.setTextColor(normalSongDurationTextColor);
                    holder.subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(11.5f, textSize * 0.78f));
                    holder.subtitle.setVisibility(View.VISIBLE);
                } else {
                    holder.subtitle.setVisibility(View.GONE);
                }
            } else {
                holder.subtitle.setVisibility(View.GONE);
            }
        }

        setDuration(holder.duration, isCurrent);
        setCurrIcon(holder.image, main, isCurrent);

        if (holder.playingBar != null) {
            holder.playingBar.setVisibility(isCurrent ? View.VISIBLE : View.GONE);
        }

        holder.ratingStar.setVisibility(View.GONE);
        if (holder.ratingStarsView != null) {
            if (MusicService.getEnableRating()) {
                holder.ratingStarsView.setVisibility(View.VISIBLE);
                int r = getRating();
                int displayRating = r > 0 ? r : 0;
                holder.ratingStarsView.setRating(displayRating, Row.accentColor, Row.ratingOffColor);
            } else {
                holder.ratingStarsView.setVisibility(View.GONE);
            }
        }

        setBackgroundColor(holder, backgroundSongColor);
        if (holder.cardContainer != null) {
            if (isCurrent) {
                if (Row.industrialStyle) {
                    holder.cardContainer.setBackgroundResource(R.drawable.bg_ind_playing_card);
                } else if (backgroundPlayingSongColor != 0) {
                    holder.cardContainer.setBackgroundColor(backgroundPlayingSongColor);
                }
                int padV = convertDpToPixels(8, res);
                holder.cardContainer.setPadding(convertDpToPixels(4, res), padV, convertDpToPixels(10, res), padV);
            } else {
                holder.cardContainer.setBackground(null);
                int padV = convertDpToPixels(6, res);
                holder.cardContainer.setPadding(convertDpToPixels(4, res), padV, convertDpToPixels(8, res), padV);
            }
        }
    }

    private void setText(TextView text, boolean isCurrent) {
        String label = getText();
        if (isCurrent && Row.industrialStyle) {
            String full = "●  " + label;
            SpannableString sp = new SpannableString(full);
            sp.setSpan(new ForegroundColorSpan(Row.accentColor), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sp.setSpan(new RelativeSizeSpan(0.58f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setText(sp);
            text.setTextColor(normalSongTextColor);
        } else {
            text.setText(label);
            text.setTextColor(isCurrent && playingSongTextColor != 0 ? playingSongTextColor : normalSongTextColor);
        }
        text.setTypeface(null, isCurrent ? Typeface.BOLD : typeface);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        if (params != null && params.getWrapTitles()) {
            text.setSingleLine(false);
            text.setMaxLines(2);
            text.setEllipsize(TextUtils.TruncateAt.END);
        } else {
            text.setSingleLine(true);
            text.setMaxLines(1);
            text.setEllipsize(TextUtils.TruncateAt.END);
        }
    }

    public String getText() {
        if (params != null && params.getShowFilename())
            return filename;
        else if (track > 0)
            return track + ". " + title;
        else
            return title;
    }

    private void setDuration(TextView duration, boolean isCurrent) {
        duration.setText(msToMinutesStripSecondIfLongDuration(getDurationMs()));
        duration.setTextColor(Row.industrialStyle
                ? normalSongTextColor
                : (isCurrent && playingSongTextColor != 0 ? playingSongTextColor : normalSongDurationTextColor));
        duration.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(12.5f, textSize * 0.84f));
        duration.setTypeface(Typeface.MONOSPACE, isCurrent ? Typeface.BOLD : typeface);
    }

    private void setCurrIcon(ImageView img, Main main, boolean isCurrent) {
        if (Row.industrialStyle) {
            img.setVisibility(View.GONE);
            return;
        }
        if (isCurrent && main != null && main.getMusicSrv() != null) {
            int currIcon = main.getMusicSrv().playingLaunched()
                    ? R.drawable.ic_curr_play : R.drawable.ic_curr_pause;
            img.setVisibility(View.VISIBLE);
            img.setImageResource(currIcon);
            img.setTag(currIcon);
        } else {
            img.setImageResource(android.R.color.transparent);
            img.setVisibility(View.GONE);
            img.setTag(android.R.color.transparent);
        }
    }

    public String toString() {
        return "title: " + title + " album: " + album + " artist: " + artist +
                " pos: " + genuinePos + " level: " + level + " ID: " + id +
                msToMinutes(durationMs) + " track:" + track + " path: " + path;
    }

    static public String msToMinutes(long durationMs, boolean showSeconds) {
        if (durationMs < 0) durationMs = 0;
        long seconds = durationMs / 1000;
        long minutes = seconds / 60;
        if (showSeconds) {
            seconds = seconds % 60;
            return minutes + (seconds < 10 ? ":0" : ":") + seconds;
        } else {
            return String.valueOf(minutes);
        }
    }

    static public String msToMinutes(long durationMs) {
        return msToMinutes(durationMs, true);
    }

    static public String msToMinutesStripSecondIfLongDuration(long durationMs) {
        return msToMinutes(durationMs, durationMs < 100L * 60L * 1000L);
    }

    public boolean deleteFile(Context context) {
        boolean deleted = false;
        if (path != null) {
            File file = new File(path);
            if (file.exists()) {
                deleted = file.delete();
            }
        }
        Uri uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
        if (deleted) {
            try {
                context.getContentResolver().delete(uri, null, null);
            } catch (Exception e) {
                Log.w("RowSong", "MediaStore delete failed: " + e.getMessage());
            }
            return true;
        } else {
            try {
                int rowsDeleted = context.getContentResolver().delete(uri, null, null);
                if (rowsDeleted > 0) {
                    return true;
                }
            } catch (Exception e) {
                Log.w("RowSong", "ContentResolver delete failed: " + e.getMessage());
            }
        }
        return false;
    }

    public boolean renameFile(Context context, String rawNewName) {
        if (context == null || path == null || rawNewName == null) return false;
        String cleanName = rawNewName.trim().replace('/', '_').replace('\\', '_');
        if (cleanName.isEmpty() || ".".equals(cleanName) || "..".equals(cleanName)) return false;

        File oldFile = new File(path);
        File parentDir = oldFile.getParentFile();
        if (parentDir == null || !oldFile.exists()) return false;

        // Preserve original file extension if user omitted it
        String oldName = oldFile.getName();
        int oldDot = oldName.lastIndexOf('.');
        if (oldDot > 0 && cleanName.indexOf('.') < 0) {
            cleanName = cleanName + oldName.substring(oldDot);
        }

        File newFile = new File(parentDir, cleanName);
        if (newFile.getAbsolutePath().equals(oldFile.getAbsolutePath())) return true;
        if (newFile.exists()) return false;

        boolean renamed = false;
        if (oldFile.renameTo(newFile)) {
            renamed = true;
            try {
                MediaScannerConnection.scanFile(
                        context.getApplicationContext(),
                        new String[]{oldFile.getAbsolutePath(), newFile.getAbsolutePath()},
                        null, null);
            } catch (Exception ignored) {
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName);
                int updated = context.getContentResolver().update(getExternalContentUri(), cv, null, null);
                renamed = updated > 0;
            } catch (Exception e) {
                Log.w("RowSong", "MediaStore rename failed: " + e.getMessage());
            }
        }

        if (renamed) {
            this.path = newFile.getAbsolutePath();
            this.filename = cleanName;
            this.folder = Path.getFolder(this.path);
            int dot = cleanName.lastIndexOf('.');
            if (this.title == null || this.title.isEmpty() || this.title.equals(oldName)
                    || (oldDot > 0 && this.title.equals(oldName.substring(0, oldDot)))) {
                this.title = dot > 0 ? cleanName.substring(0, dot) : cleanName;
            }
            return true;
        }
        return false;
    }

    private int getScreenWidth() {
        int width = Resources.getSystem().getDisplayMetrics().widthPixels;
        if (width < 512) width = 512;
        if (width > 1024) width = 1024;
        return width;
    }

    public int getRating() {
        return rating;
    }

    public boolean isRatingEnough() {
        final boolean uninitialized = rating == RATING_NOT_INITIALIZED || rating == RATING_UNKNOWN;
        final int minRating = params.getMinRating();
        return (uninitialized && params.getUninitializedDefaultRating() >= minRating) ||
                rating >= minRating;
    }

    public interface LoadRatingCallbackInterface {
        void ratingCallback(int rating, boolean ratingChanged);
    }

    public synchronized void loadRatingAsync(LoadRatingCallbackInterface ratingCallbackInterface) {
        if (rating != RowSong.RATING_NOT_INITIALIZED) {
            ratingCallbackInterface.ratingCallback(rating, false);
        } else {
            new Thread(() -> {
                boolean someRatingChanged = false;
                if (rating == RowSong.RATING_NOT_INITIALIZED && loadRating() > 0)
                    someRatingChanged = true;
                ratingCallbackInterface.ratingCallback(rating, someRatingChanged);
            }, "SicMuLoadRating").start();
        }
    }

    private void updateOrInsertSongOrm(SongORM songORM) {
        updateOrInsertSongOrm(songORM, true);
    }

    private void updateOrInsertSongOrm(SongORM songORM, boolean ratingSynchronized) {
        if (songDAO == null || path == null) return;
        try {
            if (songORM != null) {
                songORM.rating = rating;
                songORM.lastModifiedMs = new File(songORM.path).lastModified();
                songORM.ratingSynchronized = ratingSynchronized;
                songDAO.update(songORM);
            } else {
                songDAO.insert(new SongORM(path, rating, ratingSynchronized));
            }
        } catch (Exception e) {
            Log.w("RowSong", "Unable to update/insert songORM for path=" + path + " e=" + e);
        }
    }

    // ! must not be called from main thread !
    public synchronized int loadRating() {
        if (rating == RATING_NOT_INITIALIZED && path != null) {
            SongORM songORM = songDAO != null ? songDAO.findByPath(path) : null;
            if (songORM != null) {
                long fileLastModifiedMs = new File(songORM.path).lastModified();
                if (fileLastModifiedMs <= songORM.lastModifiedMs) {
                    rating = songORM.rating;
                }
            }

            if (rating == RATING_NOT_INITIALIZED) {
                try {
                    AudioFile audioFile = AudioFileIO.read(new File(path));
                    Tag tag = audioFile.getTag();
                    if (tag != null && tag.hasField(FieldKey.RATING)) {
                        rating = convertToRating0to5(tag.getFirst(FieldKey.RATING));
                    }
                    if (rating < 0) {
                        rating = RATING_UNKNOWN;
                    }
                    updateOrInsertSongOrm(songORM);
                } catch (Exception e) {
                    Log.w("RowSong", "Unable to get rating of song " + path + ": " + e.getMessage());
                }
            }
        }
        return rating;
    }

    public static boolean WriteRatingToFile(String path, int rating) {
        if (path == null) return false;
        try {
            AudioFile audioFile = AudioFileIO.read(new File(path));
            Tag tag = audioFile.getTagOrCreateAndSetDefault();
            if (tag.hasField(FieldKey.RATING))
                tag.setField(FieldKey.RATING, convertToRating0to255(rating));
            else
                tag.addField(FieldKey.RATING, convertToRating0to255(rating));
            audioFile.commit();
            Log.i("RowSong", "set file rating: " + path + " to " + rating);
            return true;
        } catch (Exception e) {
            Log.w("RowSong", "Unable to set rating for song: " + path + " - " + e.getMessage());
            return false;
        }
    }

    // ! must not be called from main thread !
    public synchronized boolean setRating(int rating, Context context) {
        this.rating = rating;
        boolean ok = WriteRatingToFile(path, rating);
        if (songDAO != null && path != null) {
            updateOrInsertSongOrm(songDAO.findByPath(path), ok);
        }
        return ok;
    }

    public synchronized void scheduleSetRating(int rating, boolean async) {
        this.rating = rating;
        if (songDAO == null || path == null) return;
        if (async) {
            new Thread(() -> updateOrInsertSongOrm(songDAO.findByPath(path), false), "SicMuScheduleRating").start();
        } else {
            updateOrInsertSongOrm(songDAO.findByPath(path), false);
        }
    }

    public static final int[] id3ConventionRating = {0, 1, 64, 128, 196, 255};

    public static String convertToRating0to255(int rating) {
        if (rating < 0) rating = 0;
        if (rating > 5) rating = 5;
        return String.valueOf(id3ConventionRating[rating]);
    }

    public int convertToRating0to5(String rating) {
        int note;
        try {
            note = Integer.parseInt(rating);
        } catch (Exception e) {
            note = 0;
        }
        for (int i = 0; i < id3ConventionRating.length; i++)
            if (note <= id3ConventionRating[i])
                return i;
        return id3ConventionRating.length - 1;
    }

    public int getDrawableStarFromRating() {
        switch (getRating()) {
            case 1: return R.drawable.ic_star_1;
            case 2: return R.drawable.ic_star_2;
            case 3: return R.drawable.ic_star_3;
            case 4: return R.drawable.ic_star_4;
            case 5: return R.drawable.ic_star_5;
            default: return R.drawable.ic_star_0;
        }
    }

    public interface AlbumBmpCallbackInterface {
        void albumBmpCallback(long rowSongId, int imageNum, Bitmap bitmap);
    }

    // Keyed by song ID (not albumId) to prevent wrong thumbnail bleed across tracks with albumId=0 / unknown album (GitLab #144)
    private static final Object cacheLock = new Object();
    private static long cachedSongId = -1L;
    private static Bitmap cachedAlbumBmp = null;

    public Bitmap getCachedAlbumBmp() {
        synchronized (cacheLock) {
            return cachedSongId == id ? cachedAlbumBmp : null;
        }
    }

    public void getAlbumBmpAsync(Context context, int imageNum,
                                 AlbumBmpCallbackInterface albumBmpCallbackInterface) {
        if (imageNum == 0) {
            synchronized (cacheLock) {
                if (cachedSongId == id) {
                    albumBmpCallbackInterface.albumBmpCallback(id, imageNum, cachedAlbumBmp);
                    return;
                }
            }
        }
        new Thread(() -> {
            Bitmap bitmap = getAlbumBmp(context, imageNum);
            albumBmpCallbackInterface.albumBmpCallback(id, imageNum, bitmap);
        }, "SicMuCoverArt").start();
    }

    public Bitmap getAlbumBmp(Context context) {
        return getAlbumBmp(context, 0);
    }

    private static int calculateInSampleSize(BitmapFactory.Options options, int reqSize) {
        int height = options.outHeight;
        int width = options.outWidth;
        int inSampleSize = 1;
        if (height > reqSize || width > reqSize) {
            int halfHeight = height / 2;
            int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqSize && (halfWidth / inSampleSize) >= reqSize) {
                inSampleSize *= 2;
            }
        }
        return inSampleSize;
    }

    private static Bitmap decodeSampledBitmapFromFile(String filePath, int maxSize) {
        if (filePath == null || filePath.isEmpty()) return null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(filePath, opts);
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
            opts.inSampleSize = calculateInSampleSize(opts, maxSize);
            opts.inJustDecodeBounds = false;
            return BitmapFactory.decodeFile(filePath, opts);
        } catch (OutOfMemoryError | Exception e) {
            Log.w("RowSong", "decodeSampledBitmapFromFile failed: " + e.getMessage());
            return null;
        }
    }

    private static Bitmap decodeSampledBitmapFromBytes(byte[] data, int maxSize) {
        if (data == null || data.length == 0) return null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
            opts.inSampleSize = calculateInSampleSize(opts, maxSize);
            opts.inJustDecodeBounds = false;
            return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        } catch (OutOfMemoryError | Exception e) {
            Log.w("RowSong", "decodeSampledBitmapFromBytes failed: " + e.getMessage());
            return null;
        }
    }

    /**
     * Loads album cover art (for imageNum == 0: embedded / MediaStore / folder image; for imageNum > 0: Nth image in folder).
     * Must be called off the UI thread.
     */
    public synchronized Bitmap getAlbumBmp(Context context, int imageNum) {
        if (imageNum == 0) {
            synchronized (cacheLock) {
                if (cachedSongId == id) {
                    return cachedAlbumBmp;
                }
            }
        }

        Bitmap bmp = null;
        final int maxThumbSize = getScreenWidth();
        try {
            // 1. For imageNum == 0, check embedded picture first so individual tracks in a mixed folder show their own artwork
            if (imageNum == 0 && path != null) {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    mmr.setDataSource(context, getExternalContentUri());
                    byte[] imgBytes = mmr.getEmbeddedPicture();
                    if (imgBytes != null) {
                        bmp = decodeSampledBitmapFromBytes(imgBytes, maxThumbSize);
                    }
                } catch (Exception ignored) {
                    try {
                        mmr.setDataSource(path);
                        byte[] imgBytes = mmr.getEmbeddedPicture();
                        if (imgBytes != null) {
                            bmp = decodeSampledBitmapFromBytes(imgBytes, maxThumbSize);
                        }
                    } catch (Exception ignored2) {
                    }
                } finally {
                    try {
                        mmr.release();
                    } catch (Exception ignored) {
                    }
                }
            }

            // 2. Folder images (always used for imageNum > 0, and fallback for imageNum == 0)
            if (bmp == null && path != null) {
                File dir = new File(path).getParentFile();
                if (dir != null && dir.exists() && dir.isDirectory()) {
                    File[] files = dir.listFiles(new FilenameFilter() {
                        public boolean accept(File d, String name) {
                            return Path.filenameIsImage(name);
                        }
                    });
                    if (files != null && files.length > 0) {
                        Arrays.sort(files);
                        int targetIdx = imageNum;
                        if (targetIdx >= 0 && targetIdx < files.length) {
                            bmp = decodeSampledBitmapFromFile(files[targetIdx].getAbsolutePath(), maxThumbSize);
                        }
                    }
                }
            }

            // 3. Android Q+ content thumbnail fallback
            if (imageNum == 0 && bmp == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    bmp = context.getContentResolver().loadThumbnail(
                            getExternalContentUri(), new Size(maxThumbSize, maxThumbSize), null);
                } catch (Exception ignored) {
                }
                if (bmp == null && path != null) {
                    try {
                        bmp = ThumbnailUtils.createAudioThumbnail(
                                new File(path), new Size(maxThumbSize, maxThumbSize), null);
                    } catch (Exception ignored) {
                    }
                }
            }

            // 4. Legacy MediaStore album art fallback (only for valid positive albumId)
            if (imageNum == 0 && bmp == null && albumId > 0) {
                try (Cursor cursor = context.getContentResolver().query(
                        MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.Audio.Albums._ID, MediaStore.Audio.Albums.ALBUM_ART},
                        MediaStore.Audio.Albums._ID + "=?",
                        new String[]{String.valueOf(albumId)},
                        null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int colIdx = cursor.getColumnIndex(MediaStore.Audio.Albums.ALBUM_ART);
                        if (colIdx >= 0) {
                            String artPath = cursor.getString(colIdx);
                            bmp = decodeSampledBitmapFromFile(artPath, maxThumbSize);
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            bmp = null;
        }

        if (imageNum == 0) {
            synchronized (cacheLock) {
                cachedSongId = id;
                cachedAlbumBmp = bmp;
            }
        }

        return bmp;
    }

    public Uri getExternalContentUri() {
        return ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
    }

    public MediaMetadataCompat getMediaMetadata(Context context, Bitmap artBitmap) {
        MediaMetadataCompat.Builder builder = new MediaMetadataCompat.Builder();
        builder.putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, String.valueOf(id));
        builder.putString(MediaMetadataCompat.METADATA_KEY_MEDIA_URI, getExternalContentUri().toString());
        builder.putString(MediaMetadataCompat.METADATA_KEY_TITLE, title);
        builder.putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist);
        builder.putString(MediaMetadataCompat.METADATA_KEY_ALBUM, album);
        builder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs);
        builder.putLong(MediaMetadataCompat.METADATA_KEY_TRACK_NUMBER, track);
        builder.putLong(MediaMetadataCompat.METADATA_KEY_YEAR, year);
        if (artBitmap != null) {
            builder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, artBitmap);
        }
        return builder.build();
    }

    public MediaMetadataCompat getMediaMetadata(Context context) {
        return getMediaMetadata(context, getCachedAlbumBmp());
    }
}
