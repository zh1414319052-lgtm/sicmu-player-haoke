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

import android.content.res.Resources;
import android.graphics.Typeface;
import android.support.v4.media.MediaMetadataCompat;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;

public class RowGroup extends Row {
    protected String name;
    protected boolean folded;
    protected boolean selected;
    protected boolean pinned;
    private boolean overrideBackgroundColor;
    private int nbRowSong;
    private String path;
    private long totalDurationMs = 0;
    public static Filter rowType;
    protected static int textSize = 16;
    private Parameters params;

    // must be set outside before calling setText
    public static int normalTextColor;
    public static int secondaryTextColor;
    public static int playingTextColor;
    public static int backgroundOverrideColor;

    public RowGroup(int pos, int level, String name, String path, int typeface,
                    boolean overrideBackgroundColor, Parameters params) {
        super(pos, level, typeface);
        this.name = name;
        setPath(path);
        folded = false;
        selected = false;
        this.overrideBackgroundColor = overrideBackgroundColor;
        this.params = params;
    }

    public String getName() { return name; }
    public String getPath() { return path; }

    private void setPath(String path) {
        this.path = "";
        if (path != null && !path.isEmpty()) {
            File f = new File(path);
            if (f.exists()) {
                if (f.isDirectory()) {
                    this.path = f.getAbsolutePath();
                } else {
                    File parent = f.getParentFile();
                    if (parent != null) {
                        this.path = parent.getAbsolutePath();
                    }
                }
            }
        }
    }

    public boolean isFolded() { return folded; }
    public void setFolded(boolean fold) { folded = fold; }

    public void setSelected(boolean selected) { this.selected = selected; }
    public boolean isSelected() { return selected; }

    public void setPinned(boolean pinned) { this.pinned = pinned; }
    public boolean isPinned() { return pinned; }

    // get number of songs (excluding RowGroup) inside this group
    public int nbRowSong() { return nbRowSong; }
    public void incNbRowSong() { nbRowSong++; }

    public void incTotalDuration(long totalDurationMs) { this.totalDurationMs += totalDurationMs; }
    public long getTotalDuration() { return totalDurationMs; }

    public void setView(RowViewHolder holder, Main main, int position) {
        super.setView(holder, main, position);

        Resources res = holder.layout.getResources();
        ViewGroup.LayoutParams lp = holder.layout.getLayoutParams();
        if (lp != null) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        }
        int minHeightDp = Math.max(38, (int) (textSize * 2.15f));
        if (main != null && main.getMusicSrv() != null && main.getMusicSrv().getRows() != null
                && main.getMusicSrv().getRows().isLastRow(position)) {
            minHeightDp += 18;
        }
        holder.layout.setMinimumHeight(convertDpToPixels(minHeightDp, res));

        setText(holder.text);
        setDuration(holder.duration);
        holder.image.setImageDrawable(null);
        holder.image.setVisibility(View.GONE);
        holder.ratingStar.setVisibility(View.GONE);
        if (holder.ratingStarsView != null) {
            holder.ratingStarsView.setVisibility(View.GONE);
        }

        if (holder.playingBar != null) {
            holder.playingBar.setVisibility(isFolded() && isSelected() ? View.VISIBLE : View.GONE);
        }

        if (overrideBackgroundColor && backgroundOverrideColor != 0) {
            setBackgroundColor(holder, backgroundOverrideColor);
        } else {
            setBackgroundColor(holder, backgroundColor);
        }
    }

    private void setText(TextView text) {
        String arrow = isFolded() ? "▸ " : "▾ ";
        if (pinned) {
            String full = arrow + "★ " + name;
            SpannableString sp = new SpannableString(full);
            int starIdx = arrow.length();
            sp.setSpan(new ForegroundColorSpan(Row.accentColor), starIdx, starIdx + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setText(sp);
        } else {
            text.setText(arrow + name);
        }

        if (isFolded() && isSelected()) {
            text.setTextColor(playingTextColor);
        } else {
            text.setTextColor(normalTextColor);
        }

        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        text.setTypeface(null, level == 0 ? Typeface.BOLD : Typeface.NORMAL);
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

    static public String msToTime(long durationMs) {
        if (durationMs < 0) durationMs = 0;
        long seconds = durationMs / 1000;
        long minutes = seconds / 60;
        long hours = seconds / 3600;
        if (seconds < 60) {
            return (seconds < 10 ? "0:0" : "0:") + seconds;
        } else if (minutes < 60) {
            seconds %= 60;
            return minutes + (seconds < 10 ? ":0" : ":") + seconds;
        } else {
            seconds %= 60;
            minutes %= 60;
            return hours + (minutes < 10 ? ":0" : ":") + minutes +
                    (seconds < 10 ? ":0" : ":") + seconds;
        }
    }

    private void setDuration(TextView duration) {
        String value;
        if (params != null && params.getShowGroupTotalTime()) {
            value = msToTime(totalDurationMs);
        } else {
            value = Row.industrialStyle ? ("[" + nbRowSong + "]") : String.valueOf(nbRowSong);
        }
        duration.setText(value);
        if (isFolded() && isSelected()) {
            duration.setTextColor(playingTextColor);
        } else {
            duration.setTextColor(secondaryTextColor != 0 ? secondaryTextColor : normalTextColor);
        }

        float badgeSp = Math.max(12.5f, textSize * 0.84f);
        duration.setTextSize(TypedValue.COMPLEX_UNIT_SP, badgeSp);
        duration.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
    }

    public String toString() {
        return "Group pos: " + genuinePos + " level: " + level + " name: " + name;
    }

    public MediaMetadataCompat getMediaMetadata() {
        MediaMetadataCompat.Builder builder = new MediaMetadataCompat.Builder();
        builder.putString(MediaMetadataCompat.METADATA_KEY_TITLE, name);
        return builder.build();
    }
}
