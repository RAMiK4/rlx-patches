/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.reels;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.shared.Utils;

/**
 * The icon of a Reels button: rounded corners in the size and line width of Instagram's icons in the action column.
 * Four corners for the fill button, which turn inwards while the video of its reel is filled, and two of them for the
 * clean screen.
 */
final class CornersDrawable extends Drawable {

    enum Kind { FILL, CLEAN_SCREEN }

    /**
     * The icons of the action column are drawn on a square of 44, of which they fill the middle half. These are a bit
     * smaller, as a square looks bigger than a round icon of the same size.
     */
    private static final float GRID = 44;
    private static final float EDGE = 13.2f;
    private static final float ARM = 5.8f;
    /** Longer, as there are only two of them. */
    private static final float CLEAN_SCREEN_ARM = 8;
    private static final float RADIUS = 2.7f;
    private static final float STROKE = 2.1f;
    /** The soft shadow that Instagram's icons have, which keeps them visible on a white video. */
    private static final float SHADOW_RADIUS = 3.2f;
    private static final float SHADOW_ALPHA = 0.2f;

    private final Kind kind;
    private final int size;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outwards;
    private final Path inwards;

    CornersDrawable(Kind kind, int size) {
        this.kind = kind;
        this.size = size > 0 ? size : (int) (GRID * Utils.getContext().getResources().getDisplayMetrics().density);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(Color.WHITE);
        setAlpha(255);

        boolean all = kind == Kind.FILL;
        float arm = all ? ARM : CLEAN_SCREEN_ARM;
        float near = EDGE;
        float far = GRID - EDGE;
        outwards = new Path();
        if (all) addCorner(outwards, near, near, 1, 1, arm);
        addCorner(outwards, far, near, -1, 1, arm);
        if (all) addCorner(outwards, far, far, -1, -1, arm);
        addCorner(outwards, near, far, 1, -1, arm);

        // The same corners with the tip towards the center.
        inwards = new Path();
        near += ARM;
        far -= ARM;
        addCorner(inwards, near, near, -1, -1, ARM);
        addCorner(inwards, far, near, 1, -1, ARM);
        addCorner(inwards, far, far, 1, 1, ARM);
        addCorner(inwards, near, far, -1, 1, ARM);
    }

    /**
     * @param x       Tip of the corner.
     * @param y       Tip of the corner.
     * @param right   1 if the arms go to the right of the tip, -1 if to the left.
     * @param down    1 if the arms go down from the tip, -1 if up.
     * @param arm     Length of the arms.
     */
    private static void addCorner(Path path, float x, float y, int right, int down, float arm) {
        path.moveTo(x, y + down * arm);
        path.lineTo(x, y + down * RADIUS);
        path.quadTo(x, y, x + right * RADIUS, y);
        path.lineTo(x + right * arm, y);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        RectF bounds = new RectF(getBounds());
        if (bounds.isEmpty()) return;
        float scale = Math.min(bounds.width(), bounds.height()) / GRID;

        int save = canvas.save();
        canvas.translate(bounds.centerX() - scale * GRID / 2, bounds.centerY() - scale * GRID / 2);
        canvas.scale(scale, scale);
        canvas.drawPath(kind == Kind.FILL && ReelFill.isFilledBehind(this) ? inwards : outwards, paint);
        canvas.restoreToCount(save);
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        paint.setShadowLayer(SHADOW_RADIUS, 0, 0, Math.round(SHADOW_ALPHA * alpha) << 24);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
