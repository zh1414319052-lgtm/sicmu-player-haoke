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
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;

import androidx.appcompat.widget.AppCompatSeekBar;

/**
 * Style D precision industrial hardware scrubber:
 * Draws crisp graduated ruler tick marks above a recessed track groove
 * and a tactile signal-orange rectangular slider thumb block.
 */
public class IndustrialSeekBar extends AppCompatSeekBar {
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint groovePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int accentColor = 0xFFFF521B;
    private int tickColor = 0xFFB8C0CC;
    private int grooveColor = 0xFFD2D8E0;
    private boolean industrialMode = true;

    public IndustrialSeekBar(Context context) {
        super(context);
        init();
    }

    public IndustrialSeekBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public IndustrialSeekBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        groovePaint.setStyle(Paint.Style.FILL);
        progressPaint.setStyle(Paint.Style.FILL);
        thumbShadowPaint.setStyle(Paint.Style.FILL);
        thumbFillPaint.setStyle(Paint.Style.FILL);
        thumbStrokePaint.setStyle(Paint.Style.STROKE);
        setBackground(null);
    }

    public void setStyleColors(boolean industrial, int accent, int tick, int groove) {
        this.industrialMode = industrial;
        this.accentColor = accent;
        this.tickColor = tick;
        this.grooveColor = groove;
        invalidate();
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        if (!industrialMode) {
            super.onDraw(canvas);
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float padL = dp(6);
        float padR = dp(6);
        float trackLeft = padL;
        float trackRight = Math.max(trackLeft + 1f, w - padR);
        float trackWidth = trackRight - trackLeft;

        // 1. Graduated precision ruler ticks above groove
        int tickCount = 24;
        float grooveY = h * 0.68f;
        float tickBaseY = grooveY - dp(4.5f);
        tickPaint.setColor(tickColor);
        tickPaint.setStrokeWidth(dp(1.0f));
        for (int i = 0; i <= tickCount; i++) {
            float tx = trackLeft + (trackWidth * i) / tickCount;
            boolean major = (i % 6 == 0);
            float len = major ? dp(7.0f) : dp(3.8f);
            tickPaint.setAlpha(major ? 220 : 140);
            canvas.drawLine(tx, tickBaseY - len, tx, tickBaseY, tickPaint);
        }

        // 2. Recessed horizontal track groove
        float grooveHalfH = dp(2.0f);
        groovePaint.setColor(grooveColor);
        rect.set(trackLeft, grooveY - grooveHalfH, trackRight, grooveY + grooveHalfH);
        canvas.drawRoundRect(rect, grooveHalfH, grooveHalfH, groovePaint);

        // 3. Active progress bar
        int max = getMax();
        float frac = max > 0 ? Math.max(0f, Math.min(1f, (float) getProgress() / (float) max)) : 0f;
        float thumbX = trackLeft + trackWidth * frac;
        if (thumbX > trackLeft + dp(1)) {
            progressPaint.setColor(accentColor);
            progressPaint.setAlpha(210);
            rect.set(trackLeft, grooveY - grooveHalfH, thumbX, grooveY + grooveHalfH);
            canvas.drawRoundRect(rect, grooveHalfH, grooveHalfH, progressPaint);
        }

        // 4. Tactile signal-orange physical slider block thumb
        float thumbW = dp(9.5f);
        float thumbH = dp(18.0f);
        float thumbR = dp(2.6f);
        float left = thumbX - thumbW / 2f;
        float top = grooveY - thumbH / 2f;

        thumbShadowPaint.setColor(0x40000000);
        rect.set(left, top + dp(1.2f), left + thumbW, top + thumbH + dp(1.2f));
        canvas.drawRoundRect(rect, thumbR, thumbR, thumbShadowPaint);

        thumbFillPaint.setColor(accentColor);
        rect.set(left, top, left + thumbW, top + thumbH);
        canvas.drawRoundRect(rect, thumbR, thumbR, thumbFillPaint);

        thumbStrokePaint.setColor(0xFFBF3409);
        thumbStrokePaint.setStrokeWidth(dp(0.8f));
        canvas.drawRoundRect(rect, thumbR, thumbR, thumbStrokePaint);
    }
}
