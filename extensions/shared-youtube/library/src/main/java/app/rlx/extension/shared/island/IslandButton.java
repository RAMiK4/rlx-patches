/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.ui.Dim;

/**
 * A round button of the expanded island. Its own icons are drawn, so the island needs no resources of the app.
 */
@SuppressLint("ViewConstructor")
final class IslandButton extends View {

    enum Icon {
        PLAY, PAUSE, NEXT, PREVIOUS, CLOSE
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float iconSize;
    private Icon icon;
    /** Shown instead of the icon, such as the icon of the app. */
    @Nullable
    private Drawable picture;

    /**
     * @param iconSize Size of the icon in pixels.
     */
    IslandButton(Context context, Icon icon, String description, int iconSize, Runnable onClick) {
        super(context);
        this.icon = icon;
        this.iconSize = iconSize;
        setContentDescription(description);
        setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), null, null));
        setOnClickListener(view -> onClick.run());
    }

    void setIcon(Icon icon, String description) {
        if (this.icon == icon && picture == null) return;
        this.icon = icon;
        picture = null;
        setContentDescription(description);
        invalidate();
    }

    void setPicture(Drawable picture, String description) {
        this.picture = picture;
        setContentDescription(description);
        invalidate();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1 : 0.35f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (picture != null) {
            final int left = Math.round((getWidth() - iconSize) / 2), top = Math.round((getHeight() - iconSize) / 2);
            picture.setBounds(left, top, left + Math.round(iconSize), top + Math.round(iconSize));
            picture.draw(canvas);
            return;
        }
        paint.setColor(Color.WHITE);
        drawIcon(canvas, icon, getWidth() / 2f, getHeight() / 2f, iconSize, paint, path);
    }

    /**
     * @param size Width and height of the icon.
     */
    static void drawIcon(Canvas canvas, Icon icon, float centerX, float centerY, float size, Paint paint, Path path) {
        final float half = size / 2;
        path.reset();
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        // Rounds the corners of the shapes.
        paint.setStrokeWidth(size * 0.1f);

        switch (icon) {
            case PLAY -> addTriangle(path, centerX - half * 0.62f, centerX + half * 0.88f, centerY, half * 0.88f);
            case PAUSE -> {
                addBar(path, centerX - half * 0.48f, centerY, half * 0.15f, half * 0.8f);
                addBar(path, centerX + half * 0.48f, centerY, half * 0.15f, half * 0.8f);
            }
            case NEXT -> {
                addTriangle(path, centerX - half * 0.8f, centerX + half * 0.4f, centerY, half * 0.72f);
                addBar(path, centerX + half * 0.78f, centerY, half * 0.05f, half * 0.72f);
            }
            case PREVIOUS -> {
                addTriangle(path, centerX + half * 0.8f, centerX - half * 0.4f, centerY, half * 0.72f);
                addBar(path, centerX - half * 0.78f, centerY, half * 0.05f, half * 0.72f);
            }
            case CLOSE -> {
                asLines(paint);
                path.moveTo(centerX - half * 0.6f, centerY - half * 0.6f);
                path.lineTo(centerX + half * 0.6f, centerY + half * 0.6f);
                path.moveTo(centerX + half * 0.6f, centerY - half * 0.6f);
                path.lineTo(centerX - half * 0.6f, centerY + half * 0.6f);
            }
        }
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static void asLines(Paint paint) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Dim.dp2);
    }

    private static void addTriangle(Path path, float baseX, float tipX, float centerY, float halfHeight) {
        // Always clockwise, as the bars and the outline are, or the shapes cut each other out.
        final float side = tipX > baseX ? halfHeight : -halfHeight;
        path.moveTo(baseX, centerY - side);
        path.lineTo(tipX, centerY);
        path.lineTo(baseX, centerY + side);
        path.close();
    }

    private static void addBar(Path path, float centerX, float centerY, float halfWidth, float halfHeight) {
        path.addRect(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight,
                Path.Direction.CW);
    }
}
