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
import android.util.TypedValue;
import android.view.View;

public class Row {
    // level from the left
    protected int level;
    // position of the row within the unfolded rows array
    protected int genuinePos;
    protected int typeface;
    // null if no parent
    protected Row parent;

    // must be set outside before calling setText
    public static int backgroundColor;
    public static int levelOffset = 14;

    public Row(int position, int theLevel, int theTypeface) {
        genuinePos = position;
        level = theLevel;
        typeface = theTypeface;
        parent = null;
    }

    public void setGenuinePos(int position) { genuinePos = position; }
    public int getGenuinePos() { return genuinePos; }

    public Row getParent() { return parent; }
    public void setParent(Row parent) { this.parent = parent; }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public void setView(RowViewHolder holder, Main main, int position) {
        Resources res = holder.layout.getResources();
        int clampedLevel = Math.min(Math.max(level, 0), 6);
        int leftIndentPx = convertDpToPixels(8 + clampedLevel * levelOffset, res);
        int vertPadPx = convertDpToPixels(8, res);
        int rightPadPx = convertDpToPixels(12, res);
        holder.layout.setPadding(leftIndentPx, vertPadPx, rightPadPx, vertPadPx);
        holder.text.setTypeface(null, typeface);
        holder.text.setPadding(0, 0, 0, 0);
        if (holder.subtitle != null) {
            holder.subtitle.setVisibility(View.GONE);
        }
        if (holder.playingBar != null) {
            holder.playingBar.setVisibility(View.INVISIBLE);
        }
    }

    public void setBackgroundColor(RowViewHolder holder, int backgroundColor) {
        holder.layout.setBackgroundColor(backgroundColor);
    }

    protected String getStringOffset() {
        return "";
    }

    public static int convertDpToPixels(int dp, Resources resources) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, resources.getDisplayMetrics()));
    }
}
