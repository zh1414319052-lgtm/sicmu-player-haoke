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
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Formatter;
import java.util.HashSet;
import java.util.Locale;
import java.util.Vector;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class Path {
    public final static char separatorChar = System.getProperty("file.separator", "/").charAt(0);
    public static String rootFolders = "";

    /*
     @param path must not be null
     rootFolders is removed from the beginning of the path
     if rootFolders = "" and path = /mnt/sdcard/toto/tata.mp3 -> return /mnt/sdcard/toto
     if rootFolders = "/mnt/sdcard" and path = /mnt/sdcard/toto/tata.mp3 -> return toto
     if rootFolders = "/mnt/sdcard/" and path = /mnt/sdcard/toto/tata.mp3 -> return toto
    */
    static public String getFolder(String path) {
        if (path == null) {
            return ".";
        }
        String folder = null;

        // remove rootFolders
        if (rootFolders != null && !rootFolders.isEmpty()) {
            String[] rootFoldersArray = rootFolders.split(";");
            for (String rawRoot : rootFoldersArray) {
                String rootFolder = rawRoot.trim();
                if (rootFolder.isEmpty()) {
                    continue;
                }
                if (rootFolder.length() <= path.length() &&
                        rootFolder.equals(path.substring(0, rootFolder.length()))) {
                    int rootFolderSize = rootFolder.length();
                    // remove / remaining at the beginning of path
                    if (path.length() > rootFolderSize && path.charAt(rootFolderSize) == separatorChar)
                        rootFolderSize++;

                    folder = path.substring(rootFolderSize);
                }
            }
        }
        if (folder == null) {
            folder = path;
        }

        // remove filename
        int index = folder.lastIndexOf(separatorChar);
        if (index == -1) // no folder: remove everything
            index = 0;
        folder = folder.substring(0, index);

        // no folder get the name "."
        if (folder.isEmpty())
            folder = ".";

        return folder;
    }

    /**
     * Checks whether a given absolute file path lies inside one of the configured
     * semicolon-separated root folders (using exact directory boundary matching).
     */
    static public boolean isPathInRootFolders(@Nullable String filePath, @Nullable String rootFoldersSpec) {
        if (rootFoldersSpec == null || rootFoldersSpec.trim().isEmpty()) {
            return true;
        }
        if (filePath == null || filePath.isEmpty()) {
            return false;
        }
        String normalizedPath = filePath.replace('\\', '/');
        String lowerPath = normalizedPath.toLowerCase(Locale.ROOT);
        String[] roots = rootFoldersSpec.split(";");
        boolean hasAnyNonEmptyRoot = false;
        for (String rawRoot : roots) {
            String root = rawRoot.trim().replace('\\', '/');
            if (root.isEmpty()) {
                continue;
            }
            hasAnyNonEmptyRoot = true;
            while (root.length() > 1 && root.endsWith("/")) {
                root = root.substring(0, root.length() - 1);
            }
            String lowerRoot = root.toLowerCase(Locale.ROOT);
            if ("/".equals(lowerRoot)) {
                return true;
            }
            if (lowerPath.equals(lowerRoot) || lowerPath.startsWith(lowerRoot + "/")) {
                return true;
            }
        }
        return !hasAnyNonEmptyRoot;
    }

    /*
     path = "toto/tata" -> return {"toto", "tata"}
     */
    static public ArrayList<String> tokenizeFolder(String path) {
        ArrayList<String> folders = new ArrayList<>();
        if (path == null) {
            return folders;
        }
        int beg = 0;
        boolean folderFound = false;
        for (int i = 0; i < path.length(); i++) {
            if (path.charAt(i) == separatorChar) {
                if (folderFound) {
                    folders.add(path.substring(beg, i));
                    folderFound = false;
                }
                beg = i + 1;
            } else {
                folderFound = true;
            }
        }
        // path do not finish by /
        if (folderFound) {
            folders.add(path.substring(beg));
        }

        return folders;
    }

    /*
     up "toto/tata" down "toto"  -> tata
     up "toto/tata" down ""      -> toto/tata
     up "toto/tata" toto/down "" -> ''
     */
    static public String cutFolder(String up, String down) {
        int i = 0;
        while (i < down.length() && i < up.length() && up.charAt(i) == down.charAt(i))
            i++;
        return up.substring(i);
    }

    public static int compareToIgnoreCaseShorterFolderLast(String string1, String string2) {
        int o1 = 0, o2 = 0, result;
        int end = Math.min(string1.length(), string2.length());
        char c1, c2;
        while (o1 < end) {
            if ((c1 = string1.charAt(o1++)) == (c2 = string2.charAt(o2++))) {
                continue;
            }
            c1 = foldCase(c1);
            c2 = foldCase(c2);
            if ((result = c1 - c2) != 0) {
                return result;
            }
        }
        return string2.length() - string1.length();
    }

    private static char foldCase(char ch) {
        if (ch < 128) {
            if ('A' <= ch && ch <= 'Z') {
                return (char) (ch + ('a' - 'A'));
            }
            return ch;
        }
        return Character.toLowerCase(Character.toUpperCase(ch));
    }

    public static String getMusicStoragesStr(Context context) {
        StringBuilder dirsStr = new StringBuilder();
        Collection<File> dirs = getMusicStorages(context);
        if (dirs != null) {
            for (File dir : dirs) {
                if (dirsStr.length() > 0) {
                    dirsStr.append(';');
                }
                dirsStr.append(dir.getAbsolutePath());
            }
        }
        return dirsStr.toString();
    }

    public static Collection<File> getMusicStorages(Context context) {
        ArrayList<File> musicDirs = new ArrayList<>();
        Collection<File> dirs = getStorages(context);
        if (dirs != null) {
            for (File dir : dirs) {
                musicDirs.add(new File(dir, "Music"));
            }
        }
        return musicDirs;
    }

    public static Collection<File> getStorages(Context context) {
        HashSet<File> dirsToScan = new HashSet<>();

        File extRoot = Environment.getExternalStorageDirectory();
        if (extRoot != null) {
            dirsToScan.add(extRoot);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT && context != null) {
            String userPathToRemove = "Android/data/" + context.getPackageName() + "/files";
            File[] files = context.getExternalFilesDirs(null);
            if (files != null) {
                for (File dir : files) {
                    if (dir != null && dir.getAbsolutePath().endsWith(userPathToRemove)) {
                        File p1 = dir.getParentFile();
                        File p2 = p1 != null ? p1.getParentFile() : null;
                        File p3 = p2 != null ? p2.getParentFile() : null;
                        File p4 = p3 != null ? p3.getParentFile() : null;
                        if (p4 != null) {
                            dirsToScan.add(p4);
                        }
                    }
                }
            }
        }

        for (File dir : dirsToScan) {
            Log.d("Settings", "userDir: " + dir.getAbsolutePath());
        }
        return dirsToScan;
    }

    public static void listFiles(File directory, ArrayList<File> files) {
        if (directory == null || !directory.exists()) {
            return;
        }
        File[] fList = directory.listFiles();
        if (fList != null) {
            for (File file : fList) {
                if (file.isFile()) {
                    files.add(file);
                } else if (file.isDirectory() && !file.getName().startsWith(".")) {
                    listFiles(file, files);
                }
            }
        }
    }

    public static void rescanWhole(Context context) {
        rescanWholeAsync(context, null);
    }

    public static void rescanWholeAsync(Context context, @Nullable Runnable onFinished) {
        final Context appCtx = AppLocaleHelper.wrapContext(context.getApplicationContext());
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            mainHandler.post(() -> Toast.makeText(appCtx,
                    appCtx.getString(R.string.settings_rescan_triggered),
                    Toast.LENGTH_SHORT).show());

            new Thread(() -> {
                Collection<File> dirsToScan = Path.getStorages(appCtx);
                if (dirsToScan != null) {
                    for (File dir : dirsToScan) {
                        File musicDir = new File(dir, "Music");
                        rescanDir(appCtx, musicDir);
                        File recordingsDir = new File(dir, "Recordings");
                        rescanDir(appCtx, recordingsDir);
                        File downloadDir = new File(dir, "Download");
                        rescanDir(appCtx, downloadDir);
                    }
                    for (File dir : dirsToScan) {
                        rescanDir(appCtx, dir);
                    }
                }
                mainHandler.post(() -> {
                    Toast.makeText(appCtx,
                            appCtx.getString(R.string.settings_rescan_finished),
                            Toast.LENGTH_SHORT).show();
                    if (onFinished != null) {
                        onFinished.run();
                    }
                });
            }, "SicMuRescan").start();
        } else {
            if (Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
                appCtx.sendBroadcast(new Intent(Intent.ACTION_MEDIA_MOUNTED,
                        Uri.parse("file://" + Environment.getExternalStorageDirectory())));
            }
            mainHandler.post(() -> {
                Toast.makeText(appCtx,
                        appCtx.getString(R.string.settings_rescan_triggered),
                        Toast.LENGTH_SHORT).show();
                if (onFinished != null) {
                    onFinished.run();
                }
            });
        }
    }

    public static boolean rescanDir(Context context, File dir) {
        if (dir == null || !dir.exists())
            return false;
        Log.d("Settings", "fileToScan: " + dir.getAbsolutePath());
        ArrayList<File> filesToScan = new ArrayList<>();
        Path.listFiles(dir, filesToScan);
        scanMediaFiles(context, filesToScan, null);
        return true;
    }

    public static void purgeFiles(Context context) {
        final String[] projection = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA};
        Uri playlistUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        try (Cursor cursor = context.getContentResolver().query(playlistUri, projection, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) {
                return;
            }
            for (int r = 0; r < cursor.getCount(); r++, cursor.moveToNext()) {
                int id = cursor.getInt(0);
                String filePath = cursor.getString(1);
                boolean delIt = true;
                if (filePath != null && !filePath.isEmpty()) {
                    File file = new File(filePath);
                    if (file.exists())
                        delIt = false;
                }
                if (delIt) {
                    Toast.makeText(context,
                            new Formatter().format(context.getResources()
                                    .getString(R.string.settings_rescan_purge), filePath)
                                    .toString(),
                            Toast.LENGTH_SHORT).show();
                    Uri uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
                    context.getContentResolver().delete(uri, null, null);
                }
            }
        } catch (Exception e) {
            Log.w("Path", "purgeFiles failed: " + e.getMessage());
        }
    }

    public static void scanMediaFiles(Context context, Collection<File> filesToScan,
                                      MediaScannerConnection.OnScanCompletedListener mediaScannerCallback) {
        if (filesToScan == null || filesToScan.isEmpty()) {
            Log.d("Settings", "Media scan requested when nothing to scan");
            return;
        }
        ArrayList<String> paths = new ArrayList<>(filesToScan.size());
        for (File file : filesToScan) {
            if (file != null) {
                paths.add(file.getAbsolutePath());
            }
        }
        if (!paths.isEmpty()) {
            MediaScannerConnection.scanFile(context, paths.toArray(new String[0]), null, mediaScannerCallback);
        }
    }

    public static void scanMediaFolder(Context context, String path,
                                       MediaScannerConnection.OnScanCompletedListener mediaScannerCallback) {
        if (path == null || path.isEmpty())
            return;
        File file = new File(path);
        if (!file.exists())
            return;
        Vector<File> files = new Vector<>();
        if (file.isDirectory()) {
            files.add(file);
        } else {
            File parent = file.getParentFile();
            if (parent != null) {
                files.add(parent);
            }
        }
        scanMediaFiles(context, files, mediaScannerCallback);
    }

    public static void scanMediaFile(Context context, String path,
                                     MediaScannerConnection.OnScanCompletedListener mediaScannerCallback) {
        if (path == null || path.isEmpty())
            return;
        File file = new File(path);
        Vector<File> files = new Vector<>();
        files.add(file);
        scanMediaFiles(context, files, mediaScannerCallback);
    }

    static private final String[] imageFileExtensions = new String[]{".jpg", ".png", ".gif", ".jpeg", ".webp"};

    static public boolean filenameIsImage(String filename) {
        if (filename == null) return false;
        String lower = filename.toLowerCase(Locale.ROOT);
        for (String extension : imageFileExtensions)
            if (lower.endsWith(extension))
                return true;
        return false;
    }

    static public boolean isImage(File file) {
        return file != null && file.isFile() && filenameIsImage(file.getName());
    }

    public static String getSongPathFromUri(Context context, Uri uri) {
        if (uri == null) return null;
        String songPath = null;
        File songFile = null;
        if ("com.android.externalstorage.documents".equals(uri.getAuthority()) && uri.getPath() != null) {
            String[] parts = uri.getPath().split(":", 2);
            if (parts.length == 2) {
                songFile = new File(Environment.getExternalStorageDirectory(), parts[1]);
            }
        }
        if (songFile == null) {
            String path = getFilePathFromUri(context, uri);
            if (path != null)
                songFile = new File(path);
        }
        if (songFile == null && uri.getPath() != null) {
            songFile = new File(uri.getPath());
        }
        if (songFile != null) {
            songPath = songFile.getAbsolutePath();
        }
        return songPath;
    }

    @Nullable
    private static String getFilePathFromUri(Context context, Uri uri) {
        final String column = "_data";
        final String[] projection = { column };
        try (Cursor cursor = context.getContentResolver().query(uri, projection, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                final int columnIndex = cursor.getColumnIndex(column);
                if (columnIndex >= 0) {
                    return cursor.getString(columnIndex);
                }
            }
        } catch (Exception e) {
            Log.e("Rows", "getFilePathFromUri: " + e.getMessage());
        }
        return null;
    }

    public static String getFilename(@NonNull String path) {
        File f = new File(path);
        return f.getName();
    }
}
