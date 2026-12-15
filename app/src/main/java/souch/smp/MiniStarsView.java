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
import android.graphics.Path;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

/**
 * Crisp density-independent 5-star row matching Style D's right-aligned orange/slate star pips.
 */
public class MiniStarsView extends View {
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path starPath = new Path();
    private int rating = 0;
    private int activeColor = 0xFFFF521B;
    private int inactiveColor = 0xFFB8C0CC;

    public MiniStarsView(Context context) {
        super(context);
        init();
    }

    public MiniStarsView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public MiniStarsView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(0.9f));
    }

    public void setRating(int rating, int activeColor, int inactiveColor) {
        this.rating = Math.max(0, Math.min(5, rating));
        this.activeColor = activeColor;
        this.inactiveColor = inactiveColor;
        invalidate();
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float starD = dp(9.2f);
        float gap = dp(1.8f);
        float totalW = 5 * starD + 4 * gap;
        float startX = Math.max(0f, getWidth() - totalW);
        float cy = getHeight() * 0.5f;
        float outerR = starD * 0.5f;
        float innerR = outerR * 0.44f;

        for (int i = 0; i < 5; i++) {
            float cx = startX + i * (starD + gap) + outerR;
            buildStar(starPath, cx, cy, outerR, innerR);
            if (i < rating) {
                fillPaint.setColor(activeColor);
                canvas.drawPath(starPath, fillPaint);
            } else {
                strokePaint.setColor(inactiveColor);
                canvas.drawPath(starPath, strokePaint);
            }
        }
    }

    private static void buildStar(Path path, float cx, float cy, float outerR, float innerR) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double angle = Math.toRadians(-90 + i * 36);
            float r = (i % 2 == 0) ? outerR : innerR;
            float x = cx + (float) (Math.cos(angle) * r);
            float y = cy + (float) (Math.sin(angle) * r);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
    }
}
