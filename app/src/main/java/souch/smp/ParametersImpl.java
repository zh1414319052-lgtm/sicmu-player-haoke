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

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

public class ParametersImpl implements Parameters {
    private final Context context;

    public ParametersImpl(Context context) {
        this.context = context;
    }

    @SuppressWarnings("deprecation")
    private SharedPreferences getPref() {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    private SharedPreferences.Editor getEditor() {
        return getPref().edit();
    }

    private int parseIntSafe(String raw, int fallback, int min, int max) {
        if (raw == null) return fallback;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return fallback;
        try {
            int val = Integer.parseInt(trimmed);
            if (val < min) return min;
            if (val > max) return max;
            return val;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private float parseFloatSafe(String raw, float fallback, float min, float max) {
        if (raw == null) return fallback;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return fallback;
        try {
            float val = Float.parseFloat(trimmed);
            if (Float.isNaN(val) || Float.isInfinite(val)) return fallback;
            if (val < min) return min;
            if (val > max) return max;
            return val;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean getNoLock() {
        return getPref().getBoolean(PrefKeys.NO_LOCK.name(), false);
    }

    public void setNoLock(boolean noLock) {
        getEditor().putBoolean(PrefKeys.NO_LOCK.name(), noLock).apply();
    }

    public boolean getFollowSong() {
        return getPref().getBoolean(PrefKeys.FOLLOW_SONG.name(), true);
    }

    public void setChooseTextSize(boolean big) {
        getEditor().putBoolean(PrefKeys.TEXT_SIZE_CHOOSED.name(), big).apply();
    }

    public boolean getChoosedTextSize() {
        return getPref().getBoolean(PrefKeys.TEXT_SIZE_CHOOSED.name(),
                Boolean.parseBoolean(context.getString(R.string.settings_text_size_choosed_default)));
    }

    public int getBigTextSize() {
        int fallback = parseIntSafe(context.getString(R.string.settings_text_size_big_default), 19, 10, 36);
        return parseIntSafe(getPref().getString(PrefKeys.TEXT_SIZE_BIG.name(), null), fallback, 10, 36);
    }

    public int getNormalTextSize() {
        int fallback = parseIntSafe(context.getString(R.string.settings_text_size_regular_default), 15, 10, 36);
        return parseIntSafe(getPref().getString(PrefKeys.TEXT_SIZE_NORMAL.name(), null), fallback, 10, 36);
    }

    public float getTextSizeRatio() {
        float fallback = parseFloatSafe(context.getString(R.string.settings_text_size_ratio_default), 1.1f, 0.8f, 2.0f);
        return parseFloatSafe(getPref().getString(PrefKeys.TEXT_SIZE_RATIO.name(), null), fallback, 0.8f, 2.0f);
    }

    public long getSongID() {
        return getPref().getLong(PrefKeys.SONG_ID.name(), -1);
    }

    public void setSongID(long songID) {
        getEditor().putLong(PrefKeys.SONG_ID.name(), songID).apply();
    }

    public boolean getSaveSongPos() {
        return getPref().getBoolean(PrefKeys.SAVE_SONG_POS.name(), false);
    }

    public boolean getSaveFolderPos() {
        return getPref().getBoolean(PrefKeys.SAVE_FOLDER_POS.name(), true);
    }

    public int getSongPos() {
        return getPref().getInt(PrefKeys.SONG_POS.name(), -1);
    }

    public void setSongPos(int songPos) {
        getEditor().putInt(PrefKeys.SONG_POS.name(), songPos).apply();
    }

    public int getSongPosId() {
        return getPref().getInt(PrefKeys.SONG_POS_ID.name(), -1);
    }

    public void setSongPosId(int songPos) {
        getEditor().putInt(PrefKeys.SONG_POS_ID.name(), songPos).apply();
    }

    public long getSongPosSongId() {
        return getPref().getLong(PrefKeys.SONG_POS_SONG_ID.name(), -1L);
    }

    public void setSongPosSongId(long songId) {
        getEditor().putLong(PrefKeys.SONG_POS_SONG_ID.name(), songId).apply();
    }

    public Filter getFilter() {
        String raw = getPref().getString(PrefKeys.FILTER.name(), Filter.TREE.name());
        try {
            return Filter.valueOf(raw);
        } catch (Exception e) {
            return Filter.TREE;
        }
    }

    public void setFilter(Filter filter) {
        getEditor().putString(PrefKeys.FILTER.name(), filter.name()).apply();
    }

    public SongSortOrder getSongSortOrder() {
        String raw = getPref().getString(PrefKeys.SONG_SORT_ORDER.name(), "0");
        if (raw == null || raw.isEmpty()) return SongSortOrder.DEFAULT;
        try {
            return SongSortOrder.fromOrdinal(Integer.parseInt(raw.trim()));
        } catch (NumberFormatException ignored) {
        }
        try {
            return SongSortOrder.valueOf(raw);
        } catch (Exception e) {
            return SongSortOrder.DEFAULT;
        }
    }

    public void setSongSortOrder(SongSortOrder order) {
        SongSortOrder safe = order != null ? order : SongSortOrder.DEFAULT;
        getEditor().putString(PrefKeys.SONG_SORT_ORDER.name(), String.valueOf(safe.ordinal())).apply();
    }

    public RepeatMode getRepeatMode() {
        String raw = getPref().getString(PrefKeys.REPEAT_MODE.name(), RepeatMode.REPEAT_ALL.name());
        try {
            return RepeatMode.valueOf(raw);
        } catch (Exception e) {
            return RepeatMode.REPEAT_ALL;
        }
    }

    public void setRepeatMode(RepeatMode repeatMode) {
        getEditor().putString(PrefKeys.REPEAT_MODE.name(), repeatMode.name()).apply();
    }

    public String getRootFolders() {
        return getPref().getString(PrefKeys.ROOT_FOLDERS.name(), Path.getMusicStoragesStr(context));
    }

    public boolean getRootFoldersFilter() {
        return getPref().getBoolean(PrefKeys.ROOT_FOLDERS_FILTER.name(), false);
    }

    public boolean getIncludeAllAudio() {
        return getPref().getBoolean(PrefKeys.INCLUDE_ALL_AUDIO.name(), false);
    }

    public void setIncludeAllAudio(boolean includeAll) {
        getEditor().putBoolean(PrefKeys.INCLUDE_ALL_AUDIO.name(), includeAll).apply();
    }

    public boolean getWrapTitles() {
        return getPref().getBoolean(PrefKeys.WRAP_TITLES.name(), true);
    }

    public int getDefaultFold() {
        return parseIntSafe(getPref().getString(PrefKeys.DEFAULT_FOLD.name(), "0"), 0, 0, 1);
    }

    public boolean getUnfoldSubGroup() {
        return getPref().getBoolean(PrefKeys.UNFOLD_SUBGROUP.name(), false);
    }

    public int getUnfoldSubGroupThreshold() {
        int fallback = parseIntSafe(context.getString(R.string.settings_unfold_subgroup_threshold_default), 18, 1, 500);
        return parseIntSafe(getPref().getString(PrefKeys.UNFOLD_SUBGROUP_THRESHOLD.name(), null), fallback, 1, 500);
    }

    public boolean getEnableShake() {
        return getPref().getBoolean(PrefKeys.ENABLE_SHAKE.name(), false);
    }

    public void setEnableShake(boolean shakeEnabled) {
        getEditor().putBoolean(PrefKeys.ENABLE_SHAKE.name(), shakeEnabled).apply();
    }

    public boolean getEnableRating() {
        return getPref().getBoolean(PrefKeys.ENABLE_RATING.name(), true);
    }

    public void setEnableRating(boolean ratingEnabled) {
        getEditor().putBoolean(PrefKeys.ENABLE_RATING.name(), ratingEnabled).apply();
    }

    public int getMinRating() {
        int val = getPref().getInt(PrefKeys.MIN_RATING.name(), 1);
        return Math.max(1, Math.min(5, val));
    }

    public void setMinRating(int rating) {
        getEditor().putInt(PrefKeys.MIN_RATING.name(), Math.max(1, Math.min(5, rating))).apply();
    }

    public float getShakeThreshold() {
        float fallback = parseFloatSafe(context.getString(R.string.settings_default_shake_threshold), 100f, 20f, 500f);
        return parseFloatSafe(getPref().getString(PrefKeys.SHAKE_THRESHOLD.name(), null), fallback, 20f, 500f);
    }

    public boolean getMediaButtonStartAppShake() {
        return getPref().getBoolean(PrefKeys.MEDIA_BUTTON_START_APP.name(), true);
    }

    public boolean getAutoPlayOnOpen() {
        return getPref().getBoolean(PrefKeys.AUTO_PLAY_ON_OPEN.name(), false);
    }

    public boolean getAutoPlayOnHeadset() {
        return getPref().getBoolean(PrefKeys.AUTO_PLAY_ON_HEADSET.name(), false);
    }

    public boolean getVolumeKeySkip() {
        return getPref().getBoolean(PrefKeys.VOLUME_KEY_SKIP.name(), false);
    }

    public boolean getVibrate() {
        return getPref().getBoolean(PrefKeys.VIBRATE.name(), true);
    }

    public boolean getShuffle() {
        return getPref().getBoolean(PrefKeys.SHUFFLE.name(), false);
    }

    public void setShuffle(boolean shuffle) {
        getEditor().putBoolean(PrefKeys.SHUFFLE.name(), shuffle).apply();
    }

    public boolean getScrobble() {
        return getPref().getBoolean(PrefKeys.SCROBBLE.name(), false);
    }

    public int getSleepDelayM() {
        return parseIntSafe(getPref().getString(PrefKeys.SLEEP_DELAY_M.name(), "60"), 60, 0, 1440);
    }

    public boolean getShowFilename() {
        return getPref().getBoolean(PrefKeys.SHOW_FILENAME.name(), false);
    }

    public boolean getShowRemainingTime() {
        return getPref().getBoolean(PrefKeys.SHOW_REMAINING_TIME.name(), false);
    }

    public Integer getTheme() {
        return parseIntSafe(getPref().getString(PrefKeys.THEME.name(), String.valueOf(Theme.INDUSTRIAL)),
                Theme.INDUSTRIAL, 0, Theme.INDUSTRIAL);
    }

    public int getUninitializedDefaultRating() {
        return parseIntSafe(getPref().getString(PrefKeys.UNINITIALIZED_DEFAULT_RATING.name(), "3"), 3, 1, 5);
    }

    public boolean getHideNavigationBar() {
        return getPref().getBoolean(PrefKeys.HIDE_NAVIGATION_BAR.name(), false);
    }

    public boolean getShowGroupTotalTime() {
        return getPref().getBoolean(PrefKeys.SHOW_GROUP_TOTAL_TIME.name(), false);
    }
}
