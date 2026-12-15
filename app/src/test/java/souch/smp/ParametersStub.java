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

public class ParametersStub implements Parameters {
    public ParametersStub() {}

    public boolean getNoLock() { return true; }
    public void setNoLock(boolean noLock) {}

    public boolean getFollowSong() {
        return true;
    }

    public void setChooseTextSize(boolean big) {}
    public boolean getChoosedTextSize() {
        return true;
    }
    public int getBigTextSize() {
        return 17;
    }
    public int getNormalTextSize() {
        return 15;
    }
    public float getTextSizeRatio() {
        return 1.1f;
    }

    public long getSongID() {
        return -1;
    }
    public void setSongID(long songID) {}

    public boolean getSaveSongPos() {
        return false;
    }

    @Override
    public boolean getSaveFolderPos() {
        return true;
    }

    public int getSongPos() {
        return -1;
    }
    public void setSongPos(int songPos) {}

    @Override
    public int getSongPosId() {
        return 0;
    }

    @Override
    public void setSongPosId(int songPosId) {}

    @Override
    public long getSongPosSongId() {
        return -1L;
    }

    @Override
    public void setSongPosSongId(long songId) {}

    public Filter getFilter() {
        return Filter.FOLDER;
    }
    public void setFilter(Filter filter) {}

    @Override
    public SongSortOrder getSongSortOrder() {
        return SongSortOrder.DEFAULT;
    }

    @Override
    public void setSongSortOrder(SongSortOrder order) {}

    public RepeatMode getRepeatMode() {
        return RepeatMode.REPEAT_ALL;
    }
    public void setRepeatMode(RepeatMode repeatMode) {}

    public String getRootFolders() {
        return "";
    }

    @Override
    public boolean getRootFoldersFilter() {
        return false;
    }

    @Override
    public boolean getIncludeAllAudio() {
        return false;
    }

    @Override
    public void setIncludeAllAudio(boolean includeAll) {}

    @Override
    public boolean getWrapTitles() {
        return true;
    }

    public int getDefaultFold() {
        return 0;
    }

    public boolean getUnfoldSubGroup() {
        return true;
    }

    public int getUnfoldSubGroupThreshold() {
        return 20;
    }

    public boolean getEnableShake() {
        return false;
    }

    public void setEnableShake(boolean shakeEnabled) {}

    public float getShakeThreshold() {
        return 100;
    }

    public boolean getMediaButtonStartAppShake() { return true; }
    @Override
    public boolean getAutoPlayOnOpen() { return false; }
    @Override
    public boolean getAutoPlayOnHeadset() { return false; }
    @Override
    public boolean getVolumeKeySkip() { return false; }

    public boolean getVibrate() { return true; }

    public void setShuffle(boolean shuffle) {}
    public boolean getShuffle() { return false; }

    public boolean getScrobble() { return false; }

    public boolean getEnableRating() { return false; }
    public void setEnableRating(boolean ratingEnabled) {}
    public int getMinRating() { return 0; }
    public void setMinRating(int rating) {}

    public int getSleepDelayM() { return 60; }

    public boolean getShowFilename() { return false; }
    public boolean getShowRemainingTime() { return false; }

    public Integer getTheme() { return 0; }

    public int getUninitializedDefaultRating() { return 0; }

    public boolean getHideNavigationBar() { return true; }

    public boolean getShowGroupTotalTime() { return true; }
}
