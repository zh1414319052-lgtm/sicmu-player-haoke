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

public interface Parameters {
    boolean getNoLock();
    void setNoLock(boolean noLock);

    boolean getFollowSong();

    void setChooseTextSize(boolean big);
    boolean getChoosedTextSize();
    int getBigTextSize();
    int getNormalTextSize();
    float getTextSizeRatio();

    long getSongID();
    void setSongID(long songID);

    boolean getSaveSongPos();
    boolean getSaveFolderPos();

    int getSongPos();
    void setSongPos(int songPos);
    int getSongPosId();
    void setSongPosId(int songPosId);
    long getSongPosSongId();
    void setSongPosSongId(long songId);

    Filter getFilter();
    void setFilter(Filter filter);

    SongSortOrder getSongSortOrder();
    void setSongSortOrder(SongSortOrder order);

    RepeatMode getRepeatMode();
    void setRepeatMode(RepeatMode repeatMode);

    String getRootFolders();
    boolean getRootFoldersFilter();
    boolean getIncludeAllAudio();
    void setIncludeAllAudio(boolean includeAll);
    boolean getWrapTitles();

    int getDefaultFold();

    boolean getUnfoldSubGroup();
    int getUnfoldSubGroupThreshold();

    boolean getEnableShake();
    void setEnableShake(boolean shakeEnabled);

    boolean getEnableRating();
    void setEnableRating(boolean ratingEnabled);

    int getMinRating();
    void setMinRating(int rating);

    float getShakeThreshold();

    boolean getMediaButtonStartAppShake();
    boolean getAutoPlayOnOpen();
    boolean getAutoPlayOnHeadset();
    boolean getVolumeKeySkip();

    boolean getVibrate();

    void setShuffle(boolean shuffle);
    boolean getShuffle();

    boolean getScrobble();

    int getSleepDelayM();

    boolean getShowFilename();
    boolean getShowRemainingTime();

    Integer getTheme();

    int getUninitializedDefaultRating();

    boolean getHideNavigationBar();

    boolean getShowGroupTotalTime();
}
