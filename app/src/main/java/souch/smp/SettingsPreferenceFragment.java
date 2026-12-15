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

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.IBinder;
import android.preference.CheckBoxPreference;
import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceScreen;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Formatter;
import java.util.Locale;

import kotlin.OptIn;
import kotlinx.serialization.InternalSerializationApi;
import souch.smp.backup.BackupManager;
import souch.smp.update.HaokeUpdateDialog;
import souch.smp.update.HaokeUpdateManager;
import souch.smp.update.HaokeUpdateModels;

@SuppressWarnings("deprecation")
public class SettingsPreferenceFragment extends PreferenceFragment
        implements SharedPreferences.OnSharedPreferenceChangeListener,
        Preference.OnPreferenceClickListener {

    private Parameters params;
    private MusicService musicSrv;
    private Intent playIntent;

    private boolean serviceBound = false;
    private static final String RESCAN_KEY = "RESCAN";
    private static final String DONATE_KEY = "DONATE";
    private static final String SAVE_BACKUP_KEY = "SAVE_BACKUP";
    private static final String LOAD_BACKUP_KEY = "LOAD_BACKUP";
    private static final String START_SLEEP_TIMER_KEY = "START_SLEEP_TIMER";
    private static final String CHANGELOGS_KEY = "CHANGELOGS";
    private static final String RATINGS_NOT_WRITTEN_KEY = "RATINGS_NOT_WRITTEN_KEY";
    private static final String ALL_FILES_ACCESS_KEY = "ALL_FILES_ACCESS";
    private static final String HAOKE_TOOLS_KEY = "HAOKE_TOOLS";
    private static final String UPSTREAM_SOURCE_KEY = "UPSTREAM_SOURCE";
    private static final String CHECK_HAOKE_UPDATES_KEY = "CHECK_HAOKE_UPDATES";
    private static final String CHECK_HAOKE_UPDATES_ABOUT_KEY = "CHECK_HAOKE_UPDATES_ABOUT";

    private static final String HAOKE_TOOLS_URL = "https://haoke.org";
    private static final String UPSTREAM_SOURCE_URL = "https://gitlab.com/souch/SMP";

    static public final int CHANGE_TEXT_SIZE = 1;
    static public final int CHANGE_THEME = 2;

    private static final int SAVE_BACKUP_REQUEST_CODE = 3;
    private static final int LOAD_BACKUP_REQUEST_CODE = 4;
    private BackupManager backupManager;

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.preferences);

        Activity act = getActivity();
        params = new ParametersImpl(act);

        playIntent = new Intent(act, MusicService.class);
        act.bindService(playIntent, musicConnection, Context.BIND_AUTO_CREATE);

        SharedPreferences sharedPreferences = getPreferenceScreen().getSharedPreferences();

        String thresholdKeys = PrefKeys.SHAKE_THRESHOLD.name();
        EditTextPreference prefShakeThreshold = (EditTextPreference) findPreference(thresholdKeys);
        CheckBoxPreference prefEnableShake = (CheckBoxPreference) findPreference(PrefKeys.ENABLE_SHAKE.name());
        if (act.getPackageManager().hasSystemFeature(PackageManager.FEATURE_SENSOR_ACCELEROMETER)) {
            prefShakeThreshold.setSummary(String.valueOf(params.getShakeThreshold()));
            prefEnableShake.setChecked(params.getEnableShake());
        } else {
            prefShakeThreshold.setEnabled(false);
            prefEnableShake.setEnabled(false);
            Toast.makeText(act, getString(R.string.settings_no_accelerometer), Toast.LENGTH_LONG).show();
        }
        CheckBoxPreference prefEnableRating = (CheckBoxPreference) findPreference(PrefKeys.ENABLE_RATING.name());
        prefEnableRating.setChecked(params.getEnableRating());

        findPreference(PrefKeys.TEXT_SIZE_NORMAL.name()).setSummary(String.valueOf(params.getNormalTextSize()));
        findPreference(PrefKeys.TEXT_SIZE_BIG.name()).setSummary(String.valueOf(params.getBigTextSize()));
        findPreference(PrefKeys.TEXT_SIZE_RATIO.name()).setSummary(String.valueOf(params.getTextSizeRatio()));

        bindClick(RESCAN_KEY);
        bindClick(SAVE_BACKUP_KEY);
        bindClick(LOAD_BACKUP_KEY);
        bindClick(CHANGELOGS_KEY);
        bindClick(RATINGS_NOT_WRITTEN_KEY);
        bindClick(START_SLEEP_TIMER_KEY);
        bindClick(HAOKE_TOOLS_KEY);
        bindClick(UPSTREAM_SOURCE_KEY);
        bindClick(CHECK_HAOKE_UPDATES_KEY);
        bindClick(CHECK_HAOKE_UPDATES_ABOUT_KEY);

        Preference donate = findPreference(DONATE_KEY);
        if (donate != null) {
            donate.setOnPreferenceClickListener(this);
            if (Flavor.isFlavorPro(act)) {
                donate.setEnabled(false);
            }
        }

        Preference allFilesPref = findPreference(ALL_FILES_ACCESS_KEY);
        if (allFilesPref != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                allFilesPref.setOnPreferenceClickListener(this);
                updateAllFilesAccessSummary();
            } else {
                allFilesPref.setEnabled(false);
                allFilesPref.setSummary(R.string.permission_all_files_summary_granted);
            }
        }

        ListPreference theme = (ListPreference) findPreference(PrefKeys.THEME.name());
        if (theme != null && Flavor.isFlavorFreeware(act)) {
            theme.setEnabled(false);
            theme.setTitle(R.string.settings_theme_title_free);
        }

        setUnfoldSubgroup();
        setUnfoldThresholdSummary();

        String rootFoldersKey = PrefKeys.ROOT_FOLDERS.name();
        EditTextPreference prefRootFolders = (EditTextPreference) findPreference(rootFoldersKey);
        if (prefRootFolders != null) {
            prefRootFolders.setSummary(params.getRootFolders());
            if (!sharedPreferences.contains(rootFoldersKey)) {
                prefRootFolders.setText(Path.getMusicStoragesStr(act));
            }
        }

        Preference sleepDelayPref = findPreference(PrefKeys.SLEEP_DELAY_M.name());
        if (sleepDelayPref != null) {
            sleepDelayPref.setSummary(String.valueOf(params.getSleepDelayM()));
        }

        setFoldSummary();
        setSongSortOrderSummary();
        setThemeSummary();
        setUninitializedDefaultRatingSummary();

        backupManager = new BackupManager(act);
    }

    private void bindClick(String key) {
        Preference pref = findPreference(key);
        if (pref != null) {
            pref.setOnPreferenceClickListener(this);
        }
    }

    private void updateAllFilesAccessSummary() {
        Preference allFilesPref = findPreference(ALL_FILES_ACCESS_KEY);
        if (allFilesPref != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            boolean granted = Environment.isExternalStorageManager();
            allFilesPref.setSummary(granted
                    ? R.string.permission_all_files_summary_granted
                    : R.string.permission_all_files_summary_denied);
        }
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        Activity act = getActivity();
        if (act == null || key == null) return;
        Log.d("Settings", "onSharedPreferenceChanged: " + key);

        if (key.equals(PrefKeys.DEFAULT_FOLD.name())) {
            setFoldSummary();
        } else if (key.equals(PrefKeys.TEXT_SIZE_NORMAL.name())) {
            findPreference(key).setSummary(String.valueOf(params.getNormalTextSize()));
            act.setResult(CHANGE_TEXT_SIZE);
        } else if (key.equals(PrefKeys.TEXT_SIZE_BIG.name())) {
            findPreference(key).setSummary(String.valueOf(params.getBigTextSize()));
            act.setResult(CHANGE_TEXT_SIZE);
        } else if (key.equals(PrefKeys.TEXT_SIZE_RATIO.name())) {
            findPreference(key).setSummary(String.valueOf(params.getTextSizeRatio()));
            act.setResult(CHANGE_TEXT_SIZE);
        } else if (key.equals(PrefKeys.WRAP_TITLES.name())) {
            act.setResult(CHANGE_TEXT_SIZE);
        } else if (key.equals(PrefKeys.ENABLE_SHAKE.name())) {
            if (serviceBound && musicSrv != null) {
                musicSrv.setEnableShake(params.getEnableShake());
            }
        } else if (key.equals(PrefKeys.THEME.name())) {
            setThemeSummary();
            act.setResult(CHANGE_THEME);
            act.recreate();
        } else if (key.equals(PrefKeys.ENABLE_RATING.name())) {
            if (serviceBound && musicSrv != null) {
                musicSrv.setEnableRating(params.getEnableRating());
            }
        } else if (key.equals(PrefKeys.SHAKE_THRESHOLD.name())) {
            final float threshold = params.getShakeThreshold();
            if (serviceBound && musicSrv != null) {
                musicSrv.setShakeThreshold(threshold);
            }
            findPreference(key).setSummary(String.valueOf(threshold));
        } else if (key.equals(PrefKeys.UNFOLD_SUBGROUP.name())) {
            setUnfoldSubgroup();
        } else if (key.equals(PrefKeys.UNFOLD_SUBGROUP_THRESHOLD.name())) {
            setUnfoldThresholdSummary();
        } else if (key.equals(PrefKeys.ROOT_FOLDERS.name())) {
            final String rootFolder = params.getRootFolders();
            findPreference(key).setSummary(rootFolder);
            validateRootFolders(act, rootFolder);
            if (serviceBound && musicSrv != null) {
                boolean reinited = musicSrv.getRows().setRootFolders(rootFolder);
                if (reinited) musicSrv.setChanged();
            }
        } else if (key.equals(PrefKeys.ROOT_FOLDERS_FILTER.name())
                || key.equals(PrefKeys.INCLUDE_ALL_AUDIO.name())
                || key.equals(PrefKeys.SHOW_FILENAME.name())
                || key.equals(PrefKeys.SONG_SORT_ORDER.name())) {
            if (key.equals(PrefKeys.SONG_SORT_ORDER.name())) {
                setSongSortOrderSummary();
            }
            if (serviceBound && musicSrv != null) {
                musicSrv.getRows().reinit();
                musicSrv.setChanged();
            }
        } else if (key.equals(PrefKeys.SLEEP_DELAY_M.name())) {
            final int sleepDelayMinutes = params.getSleepDelayM();
            if (sleepDelayMinutes > 0) {
                findPreference(key).setSummary(String.valueOf(sleepDelayMinutes));
            } else {
                Toast.makeText(act, getString(R.string.settings_sleep_timer_delay_wrong), Toast.LENGTH_LONG).show();
            }
        } else if (key.equals(PrefKeys.UNINITIALIZED_DEFAULT_RATING.name())) {
            setUninitializedDefaultRatingSummary();
        }
    }

    private void validateRootFolders(Activity act, String rootFoldersSpec) {
        if (rootFoldersSpec == null || rootFoldersSpec.trim().isEmpty()) return;
        for (String raw : rootFoldersSpec.split(";")) {
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) continue;
            if (!new File(trimmed).exists()) {
                Toast.makeText(act,
                        getString(R.string.settings_root_folder_summary, trimmed),
                        Toast.LENGTH_LONG).show();
                break;
            }
        }
    }

    private void setUnfoldSubgroup() {
        Preference pref = findPreference(PrefKeys.UNFOLD_SUBGROUP_THRESHOLD.name());
        if (pref != null) {
            pref.setEnabled(!params.getUnfoldSubGroup());
        }
    }

    private void setUnfoldThresholdSummary() {
        Preference pref = findPreference(PrefKeys.UNFOLD_SUBGROUP_THRESHOLD.name());
        if (pref != null) {
            Formatter formatter = new Formatter();
            formatter.format(getString(R.string.settings_unfold_subgroup_threshold_summary),
                    params.getUnfoldSubGroupThreshold());
            pref.setSummary(formatter.toString());
        }
    }

    private void setFoldSummary() {
        int idx = params.getDefaultFold();
        ListPreference prefFold = (ListPreference) findPreference(PrefKeys.DEFAULT_FOLD.name());
        if (prefFold == null) return;
        String[] foldEntries = getResources().getStringArray(R.array.settings_fold_entries);
        if (idx >= foldEntries.length) idx = foldEntries.length - 1;
        if (idx >= 0) prefFold.setSummary(foldEntries[idx]);
    }

    private void setSongSortOrderSummary() {
        SongSortOrder order = params.getSongSortOrder();
        ListPreference pref = (ListPreference) findPreference(PrefKeys.SONG_SORT_ORDER.name());
        if (pref == null) return;
        String[] entries = getResources().getStringArray(R.array.song_sort_order_entries);
        int idx = order.ordinal();
        if (idx >= 0 && idx < entries.length) {
            pref.setSummary(entries[idx]);
        }
    }

    private void setUninitializedDefaultRatingSummary() {
        int idx = params.getUninitializedDefaultRating() - 1;
        ListPreference pref = (ListPreference) findPreference(PrefKeys.UNINITIALIZED_DEFAULT_RATING.name());
        if (pref == null) return;
        String[] entries = getResources().getStringArray(R.array.uninitialized_default_rating_entries);
        if (idx >= entries.length) idx = entries.length - 1;
        if (idx >= 0) pref.setSummary(entries[idx]);
    }

    private void setThemeSummary() {
        int idx = params.getTheme();
        ListPreference pref = (ListPreference) findPreference(PrefKeys.THEME.name());
        if (pref == null) return;
        String[] entries = getResources().getStringArray(R.array.settings_theme_entries);
        if (idx >= entries.length) idx = entries.length - 1;
        if (idx >= 0) pref.setSummary(entries[idx]);
    }

    static public Intent GetDonateWebsiteIntent() {
        Intent webIntent = new Intent(Intent.ACTION_VIEW);
        webIntent.setData(Uri.parse("https://www.paypal.com/donate/?hosted_button_id=QAPVFX7NZ8BTE"));
        return webIntent;
    }

    static public Intent GetProWebsiteIntent() {
        Intent webIntent = new Intent(Intent.ACTION_VIEW);
        webIntent.setData(Uri.parse("https://play.google.com/store/apps/details?id=souch.smp.pro"));
        return webIntent;
    }

    private void openExternalUrl(String url) {
        Activity act = getActivity();
        if (act == null) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(act, R.string.open_browser_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void showChangelogs() {
        Activity act = getActivity();
        if (act != null) {
            startActivity(new Intent(act, ChangelogsActivity.class));
        }
    }

    private final ServiceConnection musicConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            MusicService.MusicBinder binder = (MusicService.MusicBinder) service;
            musicSrv = binder.getService();
            serviceBound = true;
            setSleepTimerTitle();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            serviceBound = false;
            musicSrv = null;
        }
    };

    @Override
    public void onDestroy() {
        Activity act = getActivity();
        if (serviceBound && act != null) {
            try {
                act.unbindService(musicConnection);
            } catch (IllegalArgumentException ignored) {
            }
        }
        serviceBound = false;
        musicSrv = null;
        super.onDestroy();
    }

    @Override
    public void onResume() {
        super.onResume();
        getPreferenceScreen().getSharedPreferences()
                .registerOnSharedPreferenceChangeListener(this);
        updateAllFilesAccessSummary();
        if (serviceBound && musicSrv != null) {
            setSleepTimerTitle();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        getPreferenceScreen().getSharedPreferences()
                .unregisterOnSharedPreferenceChangeListener(this);
    }

    private int nbDonateClick = 0;

    @Override
    public boolean onPreferenceTreeClick(PreferenceScreen preferenceScreen, Preference preference) {
        boolean handled = super.onPreferenceTreeClick(preferenceScreen, preference);
        if (preference instanceof PreferenceScreen) {
            Dialog dlg = ((PreferenceScreen) preference).getDialog();
            Activity act = getActivity();
            if (dlg != null && dlg.getWindow() != null && act != null) {
                Window win = dlg.getWindow();
                boolean light = Theme.isLightTheme(act, params.getTheme());
                int barColor = light ? ContextCompat.getColor(act, R.color.IndCanvas)
                        : ContextCompat.getColor(act, R.color.VinylDarkBar);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    win.setStatusBarColor(barColor);
                    win.setNavigationBarColor(barColor);
                }
                View decor = win.getDecorView();
                WindowInsetsControllerCompat controller = ViewCompat.getWindowInsetsController(decor);
                if (controller != null) {
                    controller.setAppearanceLightStatusBars(light);
                    controller.setAppearanceLightNavigationBars(light);
                }
                View content = win.findViewById(android.R.id.content);
                if (content != null) {
                    content.setBackgroundColor(barColor);
                    ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
                        Insets bars = insets.getInsets(
                                WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                        v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                        return WindowInsetsCompat.CONSUMED;
                    });
                    ViewCompat.requestApplyInsets(content);
                }
            }
        }
        return handled;
    }

    @Override
    public boolean onPreferenceClick(Preference preference) {
        Activity act = getActivity();
        if (act == null || preference.getKey() == null) return false;
        String key = preference.getKey();

        if (RESCAN_KEY.equals(key)) {
            rescan();
            return true;
        } else if (SAVE_BACKUP_KEY.equals(key)) {
            startSaveBackup();
            return true;
        } else if (LOAD_BACKUP_KEY.equals(key)) {
            startLoadBackup();
            return true;
        } else if (DONATE_KEY.equals(key)) {
            openExternalUrl("https://www.paypal.com/donate/?hosted_button_id=QAPVFX7NZ8BTE");
            nbDonateClick++;
            if (nbDonateClick >= 3 && serviceBound && musicSrv != null) {
                musicSrv.getDatabase().disableShowDonate();
                Toast.makeText(act, getString(R.string.show_donate_disabled), Toast.LENGTH_SHORT).show();
            }
            return true;
        } else if (START_SLEEP_TIMER_KEY.equals(key)) {
            if (serviceBound && musicSrv != null) {
                if (musicSrv.getSleepTimerScheduleMs() > 0) {
                    musicSrv.stopSleepTimer();
                } else {
                    musicSrv.startSleepTimer(params.getSleepDelayM());
                }
                setSleepTimerTitle();
            }
            return true;
        } else if (CHANGELOGS_KEY.equals(key)) {
            showChangelogs();
            return true;
        } else if (RATINGS_NOT_WRITTEN_KEY.equals(key)) {
            if (serviceBound && musicSrv != null) {
                musicSrv.getDatabase().getRatingsToSynchronizeAsync(songs -> {
                    final String msg = (songs == null || songs.isEmpty())
                            ? getString(R.string.settings_ratings_are_in_sync)
                            : songs;
                    Activity curAct = getActivity();
                    if (curAct != null) {
                        curAct.runOnUiThread(() -> Toast.makeText(curAct, msg, Toast.LENGTH_LONG).show());
                    }
                });
            }
            return true;
        } else if (ALL_FILES_ACCESS_KEY.equals(key)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    intent.setData(Uri.parse("package:" + act.getPackageName()));
                    startActivity(intent);
                } catch (Exception e) {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                    } catch (Exception ignored) {
                    }
                }
            }
            return true;
        } else if (HAOKE_TOOLS_KEY.equals(key)) {
            openExternalUrl(HAOKE_TOOLS_URL);
            return true;
        } else if (UPSTREAM_SOURCE_KEY.equals(key)) {
            openExternalUrl(UPSTREAM_SOURCE_URL);
            return true;
        } else if (CHECK_HAOKE_UPDATES_KEY.equals(key) || CHECK_HAOKE_UPDATES_ABOUT_KEY.equals(key)) {
            triggerManualUpdateCheck(act);
            return true;
        }
        return false;
    }

    private void triggerManualUpdateCheck(Activity act) {
        Toast.makeText(act, R.string.update_checking, Toast.LENGTH_SHORT).show();
        HaokeUpdateManager mgr = SicMuApplication.getUpdateManager(act);
        mgr.checkManually(outcome -> {
            Activity cur = getActivity();
            if (cur == null || cur.isFinishing()) return;
            if (outcome.errorCode != null) {
                Toast.makeText(cur, R.string.update_failed, Toast.LENGTH_LONG).show();
                return;
            }
            if (outcome.availability == HaokeUpdateModels.Availability.AVAILABLE && outcome.release != null) {
                HaokeUpdateDialog.show(cur, outcome.release, mgr, null);
            } else if (outcome.availability == HaokeUpdateModels.Availability.INCOMPATIBLE) {
                Toast.makeText(cur, R.string.update_incompatible, Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(cur, R.string.update_up_to_date, Toast.LENGTH_SHORT).show();
            }
        });
    }

    public void rescan() {
        Activity act = getActivity();
        if (act == null) return;
        Path.rescanWholeAsync(act, () -> {
            if (serviceBound && musicSrv != null) {
                musicSrv.getRows().reinit();
                musicSrv.setChanged();
            }
        });
    }

    private void setSleepTimerTitle() {
        Preference pref = findPreference(START_SLEEP_TIMER_KEY);
        if (pref == null || musicSrv == null || !isAdded()) return;
        long stopTimerScheduleMs = musicSrv.getSleepTimerScheduleMs();
        if (stopTimerScheduleMs > 0) {
            pref.setTitle(getString(R.string.settings_sleep_timer_stop));
            Date schedule = new Date(stopTimerScheduleMs);
            SimpleDateFormat formatter = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
            pref.setSummary(getString(R.string.settings_sleep_timer_remaining, formatter.format(schedule)));
        } else {
            pref.setTitle(getString(R.string.settings_sleep_timer_start));
            pref.setSummary("");
        }
    }

    private static final String BACKUP_MIME = "application/zip";

    public void startSaveBackup() {
        if (!serviceBound || musicSrv == null) return;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(BACKUP_MIME);
        String fileName = "sicmu-player_backup_"
                + new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date()) + ".zip";
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        startActivityForResult(intent, SAVE_BACKUP_REQUEST_CODE);
    }

    public void startLoadBackup() {
        if (!serviceBound || musicSrv == null) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(BACKUP_MIME);
        startActivityForResult(intent, LOAD_BACKUP_REQUEST_CODE);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SAVE_BACKUP_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            if (data != null && data.getData() != null) {
                performSaveBackup(data.getData());
            }
        } else if (requestCode == LOAD_BACKUP_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            if (data != null && data.getData() != null) {
                performLoadBackup(data.getData());
            }
        }
    }

    @OptIn(markerClass = InternalSerializationApi.class)
    private void performSaveBackup(Uri uri) {
        if (!serviceBound || musicSrv == null) return;
        final Activity act = getActivity();
        if (act == null) return;
        final java.util.List<RowSong> songs = musicSrv.getRows().getRowsSongToBackup();
        new Thread(() -> {
            boolean ok = backupManager.saveData(uri, songs);
            act.runOnUiThread(() -> Toast.makeText(act,
                    ok ? R.string.backup_save_success : R.string.backup_save_failed,
                    Toast.LENGTH_SHORT).show());
        }, "SicMuSaveBackup").start();
    }

    @OptIn(markerClass = InternalSerializationApi.class)
    private void performLoadBackup(Uri uri) {
        if (!serviceBound || musicSrv == null) return;
        final Activity act = getActivity();
        if (act == null) return;
        musicSrv.pause();

        new Thread(() -> {
            souch.smp.backup.BackupData backupData = backupManager.loadData(uri);
            if (backupData != null && musicSrv != null) {
                int numSongsModified = musicSrv.getRows().applyBackupedRatings(backupData.getRowSongs());
                // Dispatched to UI thread (fixes upstream background-thread Toast crash!)
                act.runOnUiThread(() -> Toast.makeText(act,
                        act.getString(R.string.backup_restore_success, numSongsModified),
                        Toast.LENGTH_SHORT).show());
            } else {
                act.runOnUiThread(() -> Toast.makeText(act,
                        R.string.backup_restore_failed,
                        Toast.LENGTH_LONG).show());
            }
        }, "SicMuLoadBackup").start();
    }
}
