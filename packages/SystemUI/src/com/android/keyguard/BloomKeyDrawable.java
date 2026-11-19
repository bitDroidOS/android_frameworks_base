/*
 * SPDX-FileCopyrightText: bitDroid
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.keyguard;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;

/**
 * bitDroid: PIN pad keys are scalloped cookies. It stays a GradientDrawable, so the stock press
 * animation (color + size changes) keeps working; it only draws a cookie instead of a rectangle.
 */
public class BloomKeyDrawable extends GradientDrawable {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();

    public BloomKeyDrawable(GradientDrawable from) {
        super();
        ColorStateList c = from.getColor();
        if (c != null) setColor(c);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        ColorStateList csl = getColor();
        int color = csl != null ? csl.getColorForState(getState(), csl.getDefaultColor()) : 0;
        if (color == 0) return;
        mPaint.setColor(color);
        mPaint.setAlpha(Math.round(android.graphics.Color.alpha(color) * (getAlpha() / 255f)));
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        float r = Math.min(b.width(), b.height()) / 2f;
        int lobes = 8;
        float depth = 0.08f;
        int steps = lobes * 16;
        mPath.reset();
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps * 2 * Math.PI;
            double rr = r * (1 + depth * Math.cos(lobes * t)) / (1 + depth);
            float x = (float) (cx + rr * Math.cos(t));
            float y = (float) (cy + rr * Math.sin(t));
            if (i == 0) mPath.moveTo(x, y); else mPath.lineTo(x, y);
        }
        mPath.close();
        canvas.drawPath(mPath, mPaint);
    }
}
