/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.shared.ui.Dim;

/**
 * The line of the seek bar, without a thumb. It gets thicker while it is touched.
 */
final class IslandSeekLine extends Drawable {
    private static final int TRACK_COLOR = 0x33FFFFFF;
    private static final int PLAYED_COLOR = 0xFFE0E0E0;
    private static final int MAX_LEVEL = 10000;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean pressed;

    @Override
    public void draw(@NonNull Canvas canvas) {
        final float left = getBounds().left, right = getBounds().right;
        final float played = Dim.dp4 * (pressed ? 2 : 1), track = Dim.dp(3) * (pressed ? 2 : 1);
        final float position = left + (right - left) * getLevel() / MAX_LEVEL;
        drawLine(canvas, left, right, track, TRACK_COLOR);
        // Never shorter than it is high, so its ends stay round.
        if (getLevel() > 0) drawLine(canvas, left, Math.max(position, left + played), played, PLAYED_COLOR);
    }

    private void drawLine(Canvas canvas, float left, float right, float height, int color) {
        final float centerY = getBounds().exactCenterY();
        paint.setColor(color);
        canvas.drawRoundRect(left, centerY - height / 2, right, centerY + height / 2, height / 2, height / 2, paint);
    }

    @Override
    protected boolean onLevelChange(int level) {
        invalidateSelf();
        return true;
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(@NonNull int[] state) {
        boolean nowPressed = false;
        for (int value : state) nowPressed |= value == android.R.attr.state_pressed;
        if (pressed == nowPressed) return false;
        pressed = nowPressed;
        invalidateSelf();
        return true;
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
