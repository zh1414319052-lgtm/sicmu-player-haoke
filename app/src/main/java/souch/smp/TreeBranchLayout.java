/*
 * SicMu Player - Lightweight music player for Android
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
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.widget.LinearLayout;

/**
 * Draws crisp 1dp engineering vertical & right-angle tree branch lines
 * matching Style D's precision folder hierarchy.
 */
public class TreeBranchLayout extends LinearLayout {
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int branchLevel = 0;
    private boolean drawBranches = true;
    private int branchColor = 0xFFB8C1CD;
    private float stepDp = 16f;
    private float baseDp = 14f;

    public TreeBranchLayout(Context context) {
        super(context);
        init();
    }

    public TreeBranchLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public TreeBranchLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setWillNotDraw(false);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(1f));
        linePaint.setColor(branchColor);
    }

    public void setBranchSpec(int level, boolean enabled, int color) {
        this.branchLevel = Math.max(0, Math.min(level, 6));
        this.drawBranches = enabled;
        this.branchColor = color;
        linePaint.setColor(color);
        invalidate();
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!drawBranches || branchLevel <= 0) return;

        float h = getHeight();
        float midY = h * 0.5f;
        float baseX = dp(baseDp);
        float stepX = dp(stepDp);

        // Draw continuous vertical rails for ancestor levels 0..branchLevel-1
        for (int lvl = 0; lvl < branchLevel; lvl++) {
            float x = baseX + lvl * stepX;
            canvas.drawLine(x, 0f, x, h, linePaint);
        }
        // Horizontal connector from immediate parent rail into this row
        float parentX = baseX + (branchLevel - 1) * stepX;
        canvas.drawLine(parentX, midY, parentX + dp(10f), midY, linePaint);
    }
}
